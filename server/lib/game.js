// Anime dungeon game backend helpers: CORS, auth, profile/leaderboard storage.
// Auth reuses chat.verifyGoogleToken (Google ID token, aud = GOOGLE_CLIENT_ID env).
// Storage uses Upstash Redis when configured, else in-memory (lost on restart).
const chat = require("../api/chat.js");
const store = require("./store");

function cors(req, res) {
  res.setHeader("Access-Control-Allow-Origin", "*");
  res.setHeader("Access-Control-Allow-Methods", "GET,POST,OPTIONS");
  res.setHeader("Access-Control-Allow-Headers", "Authorization,Content-Type");
  res.setHeader("Cache-Control", "no-store");
  if (req.method === "OPTIONS") { res.status(204).end(); return true; }
  return false;
}

async function user(req) {
  const auth = (req.headers && req.headers.authorization) || "";
  if (!auth.startsWith("Bearer ")) return null;
  const sub = await chat.verifyGoogleToken(auth.slice(7));
  return sub ? { sub, email: chat.emailOf(sub) || "" } : null;
}

const num = (v, max) => Math.max(0, Math.min(max, Math.floor(Number(v) || 0)));
const str = (v, n) => String(v || "").slice(0, n);

// Whitelist profile fields so clients can't store arbitrary blobs.
function cleanProfile(p) {
  p = p && typeof p === "object" ? p : {};
  return {
    name: str(p.name, 40), level: num(p.level, 999), xp: num(p.xp, 1e9),
    gold: num(p.gold, 1e9), rankPoints: num(p.rankPoints, 1e9),
    wins: num(p.wins, 1e6), losses: num(p.losses, 1e6),
    hero: str(p.hero, 30),
    unlocked: Array.isArray(p.unlocked) ? p.unlocked.slice(0, 64).map((x) => str(x, 30)) : [],
    updatedAt: Date.now(),
  };
}

const profileKey = (sub) => "game:profile:" + sub;
const LB_KEY = "game:leaderboard"; // set of subs; scores read from profiles

async function saveProfile(sub, profile) {
  const clean = cleanProfile(profile);
  await store.set(profileKey(sub), JSON.stringify(clean));
  await store.sadd(LB_KEY, sub);
  return clean;
}

async function loadProfile(sub) {
  const raw = await store.get(profileKey(sub));
  try { return raw ? JSON.parse(raw) : null; } catch { return null; }
}

async function leaderboard(limit = 50) {
  const subs = (await store.smembers(LB_KEY)).slice(0, 500);
  const rows = [];
  for (const sub of subs) {
    const p = await loadProfile(sub);
    if (p) rows.push({ name: p.name || "لاعب", level: p.level, rankPoints: p.rankPoints, wins: p.wins });
  }
  return rows.sort((a, b) => b.rankPoints - a.rankPoints).slice(0, limit);
}

module.exports = { cors, user, cleanProfile, saveProfile, loadProfile, leaderboard, persistent: store.persistent };
