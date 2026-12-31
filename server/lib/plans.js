// Plans, budgets and usage. Limits are counted in tokens, not messages.
const store = require("./store");

const MODEL = process.env.GEMINI_MODEL || "gemini-3.5-flash-lite";
const num = (name, fallback) => Number(process.env[name] || fallback);

// Model tiers: what the user picks. A smarter tier uses more of the budget per token (weight).
const TIERS = {
  fast: { name: "سريع", model: MODEL, weight: 1 },
  balanced: { name: "متوازن", model: process.env.MODEL_BALANCED || "gemini-3.5-flash", weight: 3 },
  smart: { name: "ذكي", model: process.env.MODEL_SMART || "gemini-3.8-flash", weight: 8 },
  deep: { name: "عميق", model: process.env.MODEL_DEEP || "gemini-3.1-pro-preview", weight: 16 },
  open: { name: "مفتوح المصدر", model: "llama-3.3-70b-versatile", weight: 1 },
};

// Gemini prebuilt voices, with a short style note.
const VOICES = {
  Kore: "هادي وواثق", Puck: "حيوي ومرح", Aoede: "خفيف ومريح", Charon: "رصين ومعلوماتي", Leda: "شبابي",
  Zephyr: "مشرق", Sulafat: "دافئ", Achird: "ودود", Fenrir: "متحمس", Orus: "قوي وثابت",
};

// Budgets are tokens per period. Models default to MODEL until MODEL_<PLAN> is set in Vercel.
const PLANS = {
  free: { name: "مجاني", period: "day", budget: num("BUDGET_FREE", 30000), history: 10, voice: "system", model: MODEL, tiers: ["fast"], voices: [] },
  cloud: { name: "سحابة", period: "month", budget: num("BUDGET_CLOUD", 3000000), history: 40, voice: "natural", model: process.env.MODEL_CLOUD || MODEL, ttsModel: process.env.TTS_MODEL_CLOUD, tiers: ["fast", "balanced", "open"], voices: ["Kore", "Puck", "Aoede"] },
  sky: { name: "سماء", period: "month", budget: num("BUDGET_SKY", 8000000), history: 60, voice: "natural", model: process.env.MODEL_SKY || MODEL, ttsModel: process.env.TTS_MODEL_SKY, tiers: ["fast", "balanced", "open", "smart"], voices: ["Kore", "Puck", "Aoede", "Charon", "Leda", "Zephyr", "Sulafat"] },
  orbit: { name: "مدار", period: "month", budget: num("BUDGET_ORBIT", 20000000), history: 80, voice: "natural", model: process.env.MODEL_ORBIT || MODEL, ttsModel: process.env.TTS_MODEL_ORBIT, tiers: ["fast", "balanced", "open", "smart", "deep"], voices: Object.keys(VOICES) },
};

// Owners always get the top plan with NO usage limits. The developer's own account is built in so it needs no setup;
// OWNER_EMAILS in Vercel can add more owners (it never removes this one).
const ALWAYS_OWNERS = ["dxd11602@gmail.com"];
const UNLIMITED = 1e12;
const owners = new Set([...ALWAYS_OWNERS, ...(process.env.OWNER_EMAILS || "").toLowerCase().split(",").map((s) => s.trim()).filter(Boolean)]);

// Prices in EGP for 1, 6 and 12 months (10% and 20% off the longer ones).
const PRICES = {
  cloud: { 1: 400, 6: 2160, 12: 3840 },
  sky: { 1: 800, 6: 4320, 12: 7680 },
  orbit: { 1: 1200, 6: 6480, 12: 11520 },
};

/** Plain-language feature list for a plan. Only things the app really does are listed. */
function features(key) {
  const p = PLANS[key];
  const out = [
    p.period === "day" ? `${Math.round(p.budget / 1000)} ألف توكن في اليوم` : `${p.budget / 1e6} ${p.budget / 1e6 <= 10 ? "ملايين" : "مليون"} توكن في الشهر`,
    `النماذج: ${p.tiers.map((t) => TIERS[t].name).join("، ")}`,
    p.voices.length ? `${p.voices.length} ${p.voices.length > 10 ? "صوت" : "أصوات"} طبيعية عالية الجودة` : "صوت الموبايل العادي",
    `ذاكرة محادثة حتى ${p.history} رد`,
  ];
  if (key !== "free") out.push("مهام كبيرة بخطة تنفيذ خطوة بخطوة", "بدائل تلقائية لو أي خدمة ذكاء وقعت");
  return out;
}

function catalog() {
  return ["free", "cloud", "sky", "orbit"].map((key) => ({ key, name: PLANS[key].name, prices: PRICES[key] || {}, features: features(key) }));
}

/** Turns a stored plan record (or null) into the plan the user has right now. */
function planOf(id, raw) {
  if (owners.has(id)) return { key: "orbit", ...PLANS.orbit, name: "مدار (مالك، بلا حدود)", budget: UNLIMITED, unlimited: true, until: 0 };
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

/** The tier to use: the user's choice if their plan allows it, else the plan's first. Voice chat always uses the fast tier (or open) for speed. */
function pickTier(plan, wanted, forVoice) {
  let tier = plan.tiers.includes(wanted) ? wanted : plan.tiers[0];
  // Talking out loud needs a quick answer: voice always uses the fast engines (or the open model if chosen).
  if (forVoice && tier !== "open") tier = "fast";
  return tier;
}

function pickVoice(plan, wanted) {
  return plan.voices.includes(wanted) ? wanted : plan.voices[0] || "Kore";
}

async function charge(id, plan, tokens) {
  if (!(tokens > 0)) return;
  try { await store.incrBy(`use:${id}:${periodInfo(plan).key}`, Math.ceil(tokens), periodInfo(plan).ttl); } catch (e) { /* never block a reply */ }
}

// A global daily ceiling on tokens, so a runaway or abuse can never produce a surprise bill.
// Default cap protects a public launch from abuse and surprise bills; set GLOBAL_DAILY_TOKEN_CAP=0 to disable.
// When it is reached, only the free plan is paused; paying users and owners are never stopped.
const globalKey = () => "global:d:" + new Date().toISOString().slice(0, 10);

async function globalUsed() {
  try { return Number((await store.get(globalKey())) || 0); } catch (e) { return 0; }
}

async function chargeGlobal(tokens) {
  if (!(tokens > 0)) return;
  try { await store.incrBy(globalKey(), Math.ceil(tokens), 3 * 86400); } catch (e) { /* never block a reply */ }
}

async function freeServiceFull() {
  const cap = process.env.GLOBAL_DAILY_TOKEN_CAP === undefined ? 20000000 : Number(process.env.GLOBAL_DAILY_TOKEN_CAP);
  return cap > 0 && (await globalUsed()) >= cap;
}

/** Removes what the server keeps about one person (not their paid plan unless asked). */
async function forget(id, plan, alsoPlan) {
  const periods = [periodInfo(PLANS.free).key, periodInfo(PLANS.cloud).key];
  const keys = ["last:" + id, ...periods.map((k) => `use:${id}:${k}`)];
  if (alsoPlan) keys.push("plan:" + id);
  for (const k of keys) { try { await store.del(k); } catch (e) { /* keep going */ } }
  try { await store.srem("users", id); } catch (e) { /* keep going */ }
  return keys.length;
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
  await recordActivation(id, key, months, until);
  return until;
}

/** Simple activation history per user, newest first, capped at 50 entries. */
async function recordActivation(id, key, months, until) {
  try {
    const raw = await store.get("history:" + id);
    const list = raw ? JSON.parse(raw) : [];
    list.unshift({ plan: key, months, at: Date.now(), until });
    await store.set("history:" + id, JSON.stringify(list.slice(0, 50)));
  } catch (e) { /* history is a convenience, never block activation */ }
}

async function activationHistory(id) {
  try {
    const raw = await store.get("history:" + id);
    return raw ? JSON.parse(raw) : [];
  } catch (e) { return []; }
}

/** Days until expiry, or -1 when there is no expiry. */
function daysLeft(until, now = Date.now()) {
  return until > 0 ? Math.ceil((until - now) / 86400000) : -1;
}

module.exports = { activationHistory, daysLeft, globalUsed, chargeGlobal, freeServiceFull, forget, catalog, PLANS, TIERS, VOICES, pickTier, pickVoice, planOf, getPlan, isOwner, touch, periodInfo, usedTokens, charge, setPlan };
