// Tiny key-value store. Uses Upstash Redis (Vercel Storage) when configured, otherwise memory
// (memory is lost whenever the server restarts, so it is only good for testing).
const URL_ = (process.env.UPSTASH_REDIS_REST_URL || process.env.KV_REST_API_URL || "").replace(/\/$/, "");
const TOKEN = process.env.UPSTASH_REDIS_REST_TOKEN || process.env.KV_REST_API_TOKEN || "";
const persistent = Boolean(URL_ && TOKEN);
const mem = new Map(); // key -> { value, until }

async function redis(commands) {
  const r = await fetch(URL_ + "/pipeline", {
    method: "POST",
    signal: AbortSignal.timeout(5000),
    headers: { Authorization: "Bearer " + TOKEN, "Content-Type": "application/json" },
    body: JSON.stringify(commands),
  });
  if (!r.ok) throw new Error("store " + r.status);
  return (await r.json()).map((x) => x.result);
}

async function get(key) {
  if (persistent) return (await redis([["GET", key]]))[0];
  const e = mem.get(key);
  if (!e || (e.until && e.until < Date.now())) return null;
  return e.value;
}

async function set(key, value, ttlSec) {
  if (persistent) {
    await redis([ttlSec ? ["SET", key, String(value), "EX", String(ttlSec)] : ["SET", key, String(value)]]);
    return;
  }
  mem.set(key, { value: String(value), until: ttlSec ? Date.now() + ttlSec * 1000 : 0 });
}

async function incrBy(key, n, ttlSec) {
  if (persistent) return Number((await redis([["INCRBY", key, String(n)], ["EXPIRE", key, String(ttlSec)]]))[0]);
  const cur = Number((await get(key)) || 0) + n;
  mem.set(key, { value: String(cur), until: Date.now() + ttlSec * 1000 });
  return cur;
}

async function del(key) {
  if (persistent) { await redis([["DEL", key]]); return; }
  mem.delete(key);
}

const sets = new Map();

async function srem(key, member) {
  if (persistent) { await redis([["SREM", key, member]]); return; }
  if (sets.has(key)) sets.get(key).delete(member);
}

async function sadd(key, member) {
  if (persistent) { await redis([["SADD", key, member]]); return; }
  if (!sets.has(key)) sets.set(key, new Set());
  sets.get(key).add(member);
}

async function smembers(key) {
  if (persistent) return (await redis([["SMEMBERS", key]]))[0] || [];
  return [...(sets.get(key) || [])];
}

async function mget(keys) {
  if (!keys.length) return [];
  if (persistent) return (await redis([["MGET", ...keys]]))[0] || [];
  return Promise.all(keys.map((k) => get(k)));
}

module.exports = { get, set, del, incrBy, sadd, srem, smembers, mget, persistent };
