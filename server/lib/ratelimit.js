// Fixed-window rate limits per user and per IP, backed by the same store
// as plans (Upstash in production, memory in tests). Fail-open on store
// errors: a broken counter must not take the whole service down; plan
// budgets still apply.
const store = require("./store");

async function hit(key, limit, windowSec) {
  try {
    const count = await store.incrBy(key, 1, windowSec);
    return count <= limit;
  } catch (e) {
    return true;
  }
}

function clientIp(req) {
  const forwarded = String((req.headers && req.headers["x-forwarded-for"]) || "");
  return forwarded.split(",")[0].trim() || "unknown";
}

/** True when the request may proceed. Limits are per minute. */
async function allow(req, route, userId, perUser, perIp) {
  const minute = Math.floor(Date.now() / 60000);
  const userOk = await hit(`rl:${route}:u:${userId}:${minute}`, perUser, 70);
  if (!userOk) return false;
  return hit(`rl:${route}:ip:${clientIp(req)}:${minute}`, perIp, 70);
}

module.exports = { allow, clientIp, hit };
