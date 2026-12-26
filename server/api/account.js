// "Delete my data": removes what the server keeps about the signed-in person.
// Chats are never stored here. By default the paid plan is kept (so a subscriber does not lose what they paid for).
const chat = require("./chat.js");
const plans = require("../lib/plans");

module.exports = async (req, res) => {
  if (req.method !== "POST") return res.status(405).json({ error: "method not allowed" });
  const auth = req.headers.authorization || "";
  const user = auth.startsWith("Bearer ") ? await chat.verifyGoogleToken(auth.slice(7)) : null;
  if (!user) return res.status(401).json({ error: "sign in required" });
  const id = chat.emailOf(user) || user;
  const body = req.body || {};
  if (body.action !== "delete") return res.status(400).json({ error: "unknown action" });
  const plan = await plans.getPlan(id);
  const removed = await plans.forget(id, plan, body.alsoPlan === true);
  res.status(200).json({ ok: true, removed, keptPlan: body.alsoPlan !== true && plan.key !== "free" });
};
