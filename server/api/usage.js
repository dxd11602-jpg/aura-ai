// What plan the signed-in user has and how much of the budget is used.
const chat = require("./chat.js");
const plans = require("../lib/plans");
const store = require("../lib/store");

module.exports = async (req, res) => {
  const auth = req.headers.authorization || "";
  const user = auth.startsWith("Bearer ") ? await chat.verifyGoogleToken(auth.slice(7)) : null;
  if (!user) return res.status(401).json({ error: "sign in required" });
  const id = chat.emailOf(user) || user;
  const plan = await plans.getPlan(id);
  await plans.touch(id);
  res.setHeader("Cache-Control", "no-store");
  res.status(200).json({
    plan: plan.key,
    name: plan.name,
    period: plan.period,
    used: await plans.usedTokens(id, plan),
    budget: plan.budget,
    until: plan.until,
    daysLeft: plans.daysLeft(plan.until),
    expiringSoon: plans.daysLeft(plan.until) >= 0 && plans.daysLeft(plan.until) <= 7,
    resets: plans.periodInfo(plan).resets,
    history: plan.history,
    persistent: store.persistent,
    owner: plans.isOwner(id),
    unlimited: plan.unlimited === true,
    me: id.includes("@") ? id : "",
    catalog: plans.catalog(),
    pay: String(process.env.PAY_INSTRUCTIONS || "").slice(0, 600), // how to pay: set in Vercel, never stored in the app or the repo
    tiers: Object.entries(plans.TIERS).map(([key, t]) => ({ key, name: t.name, weight: t.weight, allowed: plan.tiers.includes(key) })),
    voices: Object.entries(plans.VOICES).map(([vid, style]) => ({ id: vid, style, allowed: plan.voices.includes(vid) })),
  });
};
