// GET -> my profile. POST { profile } -> save (whitelisted fields only).
const game = require("../lib/game");
module.exports = async (req, res) => {
  if (game.cors(req, res)) return;
  const u = await game.user(req);
  if (!u) return res.status(401).json({ error: "sign in required" });
  if (req.method === "GET") return res.status(200).json({ profile: await game.loadProfile(u.sub), persistent: game.persistent });
  if (req.method === "POST") {
    const body = typeof req.body === "string" ? JSON.parse(req.body || "{}") : (req.body || {});
    const profile = await game.saveProfile(u.sub, body.profile || body);
    return res.status(200).json({ ok: true, profile, persistent: game.persistent });
  }
  res.status(405).json({ error: "method not allowed" });
};
