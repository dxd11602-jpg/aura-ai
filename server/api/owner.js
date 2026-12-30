// Owner dashboard API: the app's private dashboard talks to this. Only a verified Google account
// whose email is in OWNER_EMAILS gets in (same sign-in the app already uses, no extra password).
const chat = require("./chat.js");
const plans = require("../lib/plans");
const store = require("../lib/store");

module.exports = async (req, res) => {
  if (req.method !== "POST") return res.status(405).json({ error: "method not allowed" });
  const auth = req.headers.authorization || "";
  const user = auth.startsWith("Bearer ") ? await chat.verifyGoogleToken(auth.slice(7)) : null;
  if (!user) return res.status(401).json({ error: "sign in required" });
  const me = chat.emailOf(user) || user;
  if (!plans.isOwner(me)) return res.status(403).json({ error: "owner only" });
  res.setHeader("Cache-Control", "no-store");

  const body = req.body || {};
  if (body.action === "set") {
    const email = String(body.email || "").trim().toLowerCase();
    if (!/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email)) return res.status(400).json({ error: "bad email" });
    if (!plans.PLANS[body.plan]) return res.status(400).json({ error: "bad plan" });
    const months = Math.floor(Number(body.months));
    if (body.plan !== "free" && ![1, 6, 12].includes(months)) return res.status(400).json({ error: "months must be 1, 6 or 12" });
    await store.sadd("users", email); // so the person shows up in the list even before first use
    const until = await plans.setPlan(email, body.plan, body.plan === "free" ? 0 : months);
    return res.status(200).json({ email, plan: body.plan, until });
  }

  if (body.action === "history") {
    const email = String(body.email || "").trim().toLowerCase();
    return res.status(200).json({ email, history: await plans.activationHistory(email) });
  }

  if (body.action === "export_csv") {
    const ids = ((await store.smembers("users")) || []).slice(0, 1000);
    const raws = await store.mget(ids.flatMap((id) => ["plan:" + id, "last:" + id]));
    const esc = (v) => '"' + String(v).replace(/"/g, '""') + '"';
    const rows = [["email", "plan", "until", "days_left", "last_active"]];
    ids.forEach((id, i) => {
      const plan = plans.planOf(id, raws[2 * i]);
      rows.push([id, plan.key,
        plan.until ? new Date(plan.until).toISOString() : "",
        plans.daysLeft(plan.until),
        Number(raws[2 * i + 1] || 0) ? new Date(Number(raws[2 * i + 1])).toISOString() : ""]);
    });
    res.setHeader("Content-Type", "text/csv; charset=utf-8");
    res.setHeader("Content-Disposition", 'attachment; filename="zerkso-users.csv"');
    return res.status(200).send(rows.map((r) => r.map(esc).join(",")).join("\n"));
  }

  if (body.action === "overview") {
    const ids = ((await store.smembers("users")) || []).slice(0, 300);
    const first = await store.mget(ids.flatMap((id) => ["plan:" + id, "last:" + id]));
    const found = ids.map((id, i) => ({ id, plan: plans.planOf(id, first[2 * i]), last: Number(first[2 * i + 1] || 0) }));
    const used = await store.mget(found.map((u) => `use:${u.id}:${plans.periodInfo(u.plan).key}`));
    const list = found
      .map((u, i) => ({
        email: u.id,
        plan: u.plan.key,
        name: u.plan.name,
        until: u.plan.until,
        daysLeft: plans.daysLeft(u.plan.until),
        used: Number(used[i] || 0),
        budget: u.plan.budget,
        last: u.last,
      }))
      .sort((a, b) => b.last - a.last);
    const dayAgo = Date.now() - 86400000;
    return res.status(200).json({
      persistent: store.persistent,
      users: list.length,
      paid: list.filter((u) => u.plan !== "free" && !plans.isOwner(u.email)).length,
      activeToday: list.filter((u) => u.last > dayAgo).length,
      expiringSoon: list.filter((u) => u.daysLeft >= 0 && u.daysLeft <= 7).length,
      list,
    });
  }
  res.status(400).json({ error: "unknown action" });
};
