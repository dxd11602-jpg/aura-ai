// Plans, budgets and usage. Limits are counted in tokens, not messages.
const store = require("./store");

const MODEL = process.env.GEMINI_MODEL || "gemini-3.5-flash-lite";
const num = (name, fallback) => Number(process.env[name] || fallback);

// Budgets are tokens per period. Models default to MODEL until MODEL_<PLAN> is set in Vercel.
const PLANS = {
  free: { name: "مجاني", period: "day", budget: num("BUDGET_FREE", 100000), history: 10, voice: "system", model: MODEL },
  cloud: { name: "سحابة", period: "month", budget: num("BUDGET_CLOUD", 3000000), history: 40, voice: "natural", model: process.env.MODEL_CLOUD || MODEL, ttsModel: process.env.TTS_MODEL_CLOUD },
  sky: { name: "سماء", period: "month", budget: num("BUDGET_SKY", 8000000), history: 60, voice: "natural", model: process.env.MODEL_SKY || MODEL, ttsModel: process.env.TTS_MODEL_SKY },
  orbit: { name: "مدار", period: "month", budget: num("BUDGET_ORBIT", 20000000), history: 80, voice: "natural", model: process.env.MODEL_ORBIT || MODEL, ttsModel: process.env.TTS_MODEL_ORBIT },
};

const owners = new Set((process.env.OWNER_EMAILS || "dxd11602@gmail.com").toLowerCase().split(",").map((s) => s.trim()).filter(Boolean));

/** Turns a stored plan record (or null) into the plan the user has right now. */
function planOf(id, raw) {
  if (owners.has(id)) return { key: "orbit", ...PLANS.orbit, until: 0 };
  try {
    const rec = raw && JSON.parse(raw);
    if (rec && PLANS[rec.plan] && rec.until > Date.now()) return { key: rec.plan, ...PLANS[rec.plan], until: rec.until };
  } catch (e) { /* fall through to free */ }
  return { key: "free", ...PLANS.free, until: 0 };
}

/** The plan of a user (id = email when known). Any storage error means the free plan, never a crash. */
async function getPlan(id) {
  let raw = null;
  try { raw = await store.get("plan:" + id); } catch (e) { /* free */ }
  return planOf(id, raw);
}

const isOwner = (id) => owners.has(id);

const seen = new Map(); // id -> when we last wrote its "last active" time
/** Remembers that this user exists and when they were last active (throttled to protect the database). */
async function touch(id) {
  const now = Date.now();
  if ((seen.get(id) || 0) > now - 10 * 60 * 1000) return;
  if (seen.size > 5000) seen.clear();
  seen.set(id, now);
  try { await store.sadd("users", id); await store.set("last:" + id, now, 120 * 86400); } catch (e) { /* not critical */ }
}

function periodInfo(plan, now = new Date()) {
  const iso = now.toISOString();
  if (plan.period === "day") {
    const next = Date.UTC(now.getUTCFullYear(), now.getUTCMonth(), now.getUTCDate() + 1);
    return { key: "d:" + iso.slice(0, 10), ttl: 3 * 86400, resets: new Date(next).toISOString() };
  }
  const next = Date.UTC(now.getUTCFullYear(), now.getUTCMonth() + 1, 1);
  return { key: "m:" + iso.slice(0, 7), ttl: 45 * 86400, resets: new Date(next).toISOString() };
}

async function usedTokens(id, plan) {
  try { return Number((await store.get(`use:${id}:${periodInfo(plan).key}`)) || 0); } catch (e) { return 0; }
}

async function charge(id, plan, tokens) {
  if (!(tokens > 0)) return;
  try { await store.incrBy(`use:${id}:${periodInfo(plan).key}`, Math.ceil(tokens), periodInfo(plan).ttl); } catch (e) { /* never block a reply */ }
}

async function setPlan(id, key, months) {
  const now = Date.now();
  let base = now;
  try {
    const raw = await store.get("plan:" + id);
    const rec = raw && JSON.parse(raw);
    if (rec && rec.plan === key && rec.until > now) base = rec.until; // renewing the same plan extends it
  } catch (e) { /* start from now */ }
  const d = new Date(base);
  d.setUTCMonth(d.getUTCMonth() + months);
  const until = months > 0 ? d.getTime() : 0;
  await store.set("plan:" + id, JSON.stringify({ plan: key, until }));
  return until;
}

module.exports = { PLANS, planOf, getPlan, isOwner, touch, periodInfo, usedTokens, charge, setPlan };
