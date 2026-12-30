// Structured logs without personal data: user ids are hashed, message
// content and emails are never logged.
const crypto = require("crypto");

function userTag(userId) {
  if (!userId) return "anon";
  return crypto.createHash("sha256").update(String(userId)).digest("hex").slice(0, 10);
}

function log(event, fields) {
  const safe = { t: new Date().toISOString(), event };
  for (const [key, value] of Object.entries(fields || {})) {
    if (key === "user") safe.user = userTag(value);
    else if (["route", "plan", "tier", "status", "ms", "served", "reason"].includes(key)) {
      safe[key] = typeof value === "string" ? value.slice(0, 120) : value;
    }
  }
  console.log(JSON.stringify(safe));
}

module.exports = { log, userTag };
