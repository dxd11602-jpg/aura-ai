// GET -> top players by rankPoints. POST { profile } -> submit score + return board.
const game = require("../lib/game");
module.exports = async (req, res) => {
  if (game.cors(req, res)) return;
  if (req.method === "GET") return res.status(200).json({ leaderboard: await game.leaderboard(50), persistent: game.persistent });
  if (req.method === "POST") {
    const u = await game.user(req);
    if (!u) return res.status(401).json({ error: "sign in required" });
    const body = typeof req.body === "string" ? JSON.parse(req.body || "{}") : (req.body || {});
    await game.saveProfile(u.sub, body.profile || body);
    return res.status(200).json({ ok: true, leaderboard: await game.leaderboard(50), persistent: game.persistent });
  }
  res.status(405).json({ error: "method not allowed" });
};
