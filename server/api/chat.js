// Zerkso AI proxy: the Gemini key lives only here, as an environment variable.
const GEMINI_URL = "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions";
const MODEL = process.env.GEMINI_MODEL || "gemini-3.5-flash-lite";
const GOOGLE_CLIENT_ID = process.env.GOOGLE_CLIENT_ID || "743336532115-c56it1bkak636rgnkhggh1c03n83oktt.apps.googleusercontent.com"; // public identifier, not a secret
const REASONING_EFFORT = process.env.REASONING_EFFORT || "low"; // faster replies; set to "medium" for deeper thinking
const FALLBACK_MODEL = process.env.MODEL_FALLBACK || "";
const plans = require("../lib/plans");
const MAX_BODY = 3000000;

const emails = new Map(); // sub -> email, learned while verifying tokens (plans are keyed by email)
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
  if (payload.email) { if (emails.size > 2000) emails.clear(); emails.set(payload.sub, String(payload.email).toLowerCase()); }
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
  if (t.email) { if (emails.size > 2000) emails.clear(); emails.set(t.sub, String(t.email).toLowerCase()); }
  return t.sub;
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
  const id = emails.get(user) || user;
  const plan = await plans.getPlan(id);
  const used = await plans.usedTokens(id, plan);
  res.setHeader("x-zerkso-plan", `${plan.key};history=${plan.history};owner=${plans.isOwner(id) ? 1 : 0}`);
  plans.touch(id);
  if (used >= plan.budget) {
    return res.status(429).json({ error: { message: "plan limit reached" }, plan: plan.key, used, budget: plan.budget, resets: plans.periodInfo(plan).resets });
  }

  // The model is chosen by the server, never by the client.
  const payload = { model: plan.model, messages: body.messages };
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
    // Paid plans get one automatic retry on a backup model, so fewer errors reach the user.
    if (plan.key !== "free" && FALLBACK_MODEL && FALLBACK_MODEL !== payload.model && (upstream.status >= 500 || upstream.status === 429)) {
      payload.model = FALLBACK_MODEL;
      upstream = await call(payload);
    }
    const text = await upstream.text();
    if (upstream.ok) {
      try { await plans.charge(id, plan, JSON.parse(text).usage.total_tokens); } catch (e) { /* no usage info: nothing to charge */ }
    }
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
module.exports.emailOf = (sub) => emails.get(sub);
module.exports.__test = { verifyLocal, setKeys: (k) => { certs = { keys: k, until: Date.now() + 1e6 }; } };
