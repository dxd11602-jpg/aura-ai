const test = require("node:test");
const assert = require("node:assert");
const CID = "743336532115-c56it1bkak636rgnkhggh1c03n83oktt.apps.googleusercontent.com";
global.fetch = async (u) => {
  if (u.includes("tokeninfo")) return { ok: true, json: async () => ({ aud: CID, email_verified: "true", sub: "game1", email: "g@x.com" }) };
  return { ok: false, status: 500 };
};
const auth = require("../api/game-auth.js");
const profile = require("../api/game-profile.js");
const board = require("../api/game-leaderboard.js");
const res = () => { const r = { h: {} }; r.status = (c) => { r.code = c; return r; }; r.setHeader = (k, v) => { r.h[k] = v; return r; }; r.json = (b) => { r.body = b; return r; }; r.end = () => {}; return r; };
const call = async (fn, method, body, token) => { const r = res(); await fn({ method, headers: token ? { authorization: "Bearer a.b.c" } : {}, body }, r); return r; };

test("game auth rejects without token, accepts verified", async () => {
  assert.equal((await call(auth, "POST", {})).code, 401);
  const r = await call(auth, "POST", {}, true);
  assert.equal(r.code, 200); assert.equal(r.body.email, "g@x.com");
});
test("profile save/load whitelists fields", async () => {
  const r = await call(profile, "POST", { profile: { name: "Adam", level: 5, rankPoints: 432, evil: "x" } }, true);
  assert.equal(r.body.profile.level, 5); assert.equal(r.body.profile.evil, undefined);
  const g = await call(profile, "GET", null, true);
  assert.equal(g.body.profile.name, "Adam");
});
test("leaderboard lists submitted player", async () => {
  const r = await call(board, "GET");
  assert.equal(r.code, 200);
  assert.ok(r.body.leaderboard.some((x) => x.name === "Adam" && x.rankPoints === 432));
});
