// POST { } with Authorization: Bearer <Google ID token> -> verified player identity.
const game = require("../lib/game");
module.exports = async (req, res) => {
  if (game.cors(req, res)) return;
  if (req.method !== "POST") return res.status(405).json({ error: "method not allowed" });
  const u = await game.user(req);
  if (!u) return res.status(401).json({ error: "sign in required" });
  const profile = await game.loadProfile(u.sub);
  res.status(200).json({ ok: true, email: u.email, profile, persistent: game.persistent });
};
