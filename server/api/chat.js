// Zerkso AI proxy: the Gemini key lives only here, as an environment variable.
const GEMINI_URL = "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions";
const MODEL = process.env.GEMINI_MODEL || "gemini-3.5-flash-lite";
const GOOGLE_CLIENT_ID = process.env.GOOGLE_CLIENT_ID || "743336532115-c56it1bkak636rgnkhggh1c03n83oktt.apps.googleusercontent.com"; // public identifier, not a secret
const REASONING_EFFORT = process.env.REASONING_EFFORT || "low"; // faster replies; set to "medium" for deeper thinking
const DAILY_LIMIT = Number(process.env.DAILY_LIMIT || 50);
const MAX_BODY = 3000000;

// Basic per-user daily counter (per server instance; replace with a database before real scale).
const usage = new Map();

const verified = new Map(); // token -> { sub, until }: skips a network round trip on repeat calls
let reasoningRejected = false;

async function verifyGoogleToken(idToken) {
  const hit = verified.get(idToken);
  if (hit && hit.until > Date.now()) return hit.sub;
  const sub = await verifyRemote(idToken);
  if (sub) {
    if (verified.size > 500) verified.clear();
    verified.set(idToken, { sub, until: Date.now() + 10 * 60 * 1000 });
  }
  return sub;
}

const crypto = require("crypto");
let certs = { keys: [], until: 0 };

async function googleKeys() {
  if (certs.until > Date.now()) return certs.keys;
  const r = await fetch("https://www.googleapis.com/oauth2/v3/certs");
  if (!r.ok) throw new Error("certs");
  certs = { keys: (await r.json()).keys, until: Date.now() + 3600 * 1000 };
  return certs.keys;
}

// Checks the Google ID token signature locally (no per-request network call).
// Returns sub, null when definitely invalid, undefined when inconclusive.
async function verifyLocal(idToken) {
  const [h, p, sig] = idToken.split(".");
  if (!sig) return null;
  const b64 = (x) => Buffer.from(x, "base64url");
  const header = JSON.parse(b64(h));
  const payload = JSON.parse(b64(p));
  if (header.alg !== "RS256") return null;
  const key = (await googleKeys()).find((k) => k.kid === header.kid);
  if (!key) return undefined;
  const valid = crypto.verify("RSA-SHA256", Buffer.from(h + "." + p), crypto.createPublicKey({ key, format: "jwk" }), b64(sig));
  if (!valid) return null;
  if (!["accounts.google.com", "https://accounts.google.com"].includes(payload.iss)) return null;
  if (payload.aud !== GOOGLE_CLIENT_ID) return null;
  if (!(payload.exp * 1000 > Date.now())) return null;
  if (String(payload.email_verified) !== "true") return null;
  return payload.sub;
}

async function verifyRemote(idToken) {
  try {
    const local = await verifyLocal(idToken);
    if (local !== undefined) return local;
  } catch (e) { /* fall back to tokeninfo */ }
  return verifyTokeninfo(idToken);
}

async function verifyTokeninfo(idToken) {
  const r = await fetch("https://oauth2.googleapis.com/tokeninfo?id_token=" + encodeURIComponent(idToken));
  if (!r.ok) return null;
  const t = await r.json();
  if (t.aud !== GOOGLE_CLIENT_ID) return null;
  if (String(t.email_verified) !== "true") return null;
  return t.sub;
}

function underLimit(user) {
  const day = new Date().toISOString().slice(0, 10);
  const entry = usage.get(user);
  const count = entry && entry.day === day ? entry.count : 0;
  if (count >= DAILY_LIMIT) return false;
  usage.set(user, { day, count: count + 1 });
  return true;
}

module.exports = async (req, res) => {
  const t0 = Date.now();
  if (req.method !== "POST") return res.status(405).json({ error: "method not allowed" });

  const auth = req.headers.authorization || "";
  const user = auth.startsWith("Bearer ") ? await verifyGoogleToken(auth.slice(7)) : null;
  if (!user) return res.status(401).json({ error: "sign in required" });
  const verifyMs = Date.now() - t0;

  const body = req.body;
  if (!body || !Array.isArray(body.messages)) return res.status(400).json({ error: "bad request" });
  if (JSON.stringify(body).length > MAX_BODY) return res.status(413).json({ error: "too large" });
  if (!underLimit(user)) return res.status(429).json({ error: "daily limit reached" });

  // The model is chosen by the server, never by the client.
  const payload = { model: MODEL, messages: body.messages };
  if (Array.isArray(body.tools) && body.tools.length) payload.tools = body.tools;
  // Voice chat asks for the fastest answer: almost no thinking time.
  const voice = body.voice === true;
  if (voice) payload.reasoning_effort = "minimal";
  else if (REASONING_EFFORT !== "off" && !reasoningRejected) payload.reasoning_effort = REASONING_EFFORT;

  // Give up after 25s so the app gets a fast, clear error instead of hanging.
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 25000);
  const tUp = Date.now();
  const call = (p) =>
    fetch(GEMINI_URL, {
      method: "POST",
      headers: { Authorization: "Bearer " + process.env.GEMINI_API_KEY, "Content-Type": "application/json" },
      body: JSON.stringify(p),
      signal: controller.signal,
    });

  try {
    let upstream = await call(payload);
    // Some models reject reasoning_effort: retry once without it.
    if (upstream.status === 400 && payload.reasoning_effort) {
      delete payload.reasoning_effort;
      upstream = await call(payload);
      if (upstream.ok && !voice) reasoningRejected = true; // remember, so later calls skip the wasted first try
    }
    const text = await upstream.text();
    res.setHeader("x-zerkso-timing", `verify=${verifyMs};upstream=${Date.now() - tUp}`);
    res.status(upstream.status).setHeader("Content-Type", "application/json").send(text);
  } catch (e) {
    res.setHeader("x-zerkso-timing", `verify=${verifyMs};upstream=${Date.now() - tUp}`);
    res.status(504).json({ error: { message: "AI timed out" } });
  } finally {
    clearTimeout(timer);
  }
};

module.exports.verifyGoogleToken = verifyGoogleToken;
module.exports.__test = { verifyLocal, setKeys: (k) => { certs = { keys: k, until: Date.now() + 1e6 }; } };
