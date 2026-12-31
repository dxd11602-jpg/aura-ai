// Server tests: no network, no real keys. Run with `npm test` inside /server (also runs in CI on every push).
process.env.OWNER_EMAILS = "owner@x.com";
process.env.GEMINI_API_KEY = "g";
process.env.GROQ_API_KEY = "q";
process.env.OPENAI_API_KEY = "o";
process.env.OWNER_NAME = "Test Owner";
process.env.CONTACT_EMAIL = "help@x.com";
process.env.PAY_INSTRUCTIONS = "pay here";

const test = require("node:test");
const assert = require("node:assert");
const CID = "743336532115-c56it1bkak636rgnkhggh1c03n83oktt.apps.googleusercontent.com";
const chat = require("../api/chat.js");
const usage = require("../api/usage.js");
const tts = require("../api/tts.js");
const owner = require("../api/owner.js");
const account = require("../api/account.js");
const terms = require("../api/terms.js");
const plans = require("../lib/plans");
const store = require("../lib/store");

const res = () => {
  const r = { h: {}, w: [] };
  r.status = (c) => { r.code = c; return r; };
  r.setHeader = (k, v) => { r.h[k] = v; return r; };
  r.json = (b) => { r.body = b; return r; };
  r.send = (b) => { r.body = b; return r; };
  r.write = (b) => { r.w.push(b.length); };
  r.end = () => {};
  return r;
};
const call = async (fn, who, body, method = "POST") => {
  const r = res();
  await fn({ method, headers: who ? { authorization: "Bearer x.y." + who } : {}, body }, r);
  return r;
};
const msgs = { messages: [{ role: "user", content: "hi" }] };

let calls = [];
let behaviour = () => ({ ok: true });
const okChat = (tokens = 1000) => ({ ok: true, status: 200, text: async () => JSON.stringify({ choices: [{ message: { content: "hi" } }], usage: { total_tokens: tokens } }) });
const fail = (status, message = "boom") => ({ ok: false, status, text: async () => JSON.stringify({ error: { message } }) });
const audio = (n = 100) => new ReadableStream({ start(c) { c.enqueue(new TextEncoder().encode("data: " + JSON.stringify({ candidates: [{ content: { parts: [{ inlineData: { data: Buffer.alloc(n).toString("base64") } }] } }] }) + "\n\n")); c.close(); } });

global.fetch = async (u, o) => {
  if (u.includes("tokeninfo")) {
    const t = u.split("id_token=")[1].split(".")[2];
    return { ok: true, status: 200, json: async () => ({ aud: CID, email_verified: "true", sub: "s" + t, email: t + "@x.com" }) };
  }
  if (u.includes("oauth2/v3/certs")) return { ok: false, status: 500 };
  const body = o && o.body ? JSON.parse(o.body) : {};
  const host = new URL(u).hostname.split(".")[0];
  calls.push({ host, url: u, model: body.model, effort: body.reasoning_effort, format: body.response_format });
  return behaviour({ host, url: u, body });
};
const fresh = () => { calls = []; behaviour = () => okChat(); };

test("chat: free user is answered and charged", async () => {
  fresh();
  const r = await call(chat, "free1", msgs);
  assert.strictEqual(r.code, 200);
  assert.match(r.h["x-zerkso-plan"], /^free;history=10/);
  const u = await call(usage, "free1", null, "GET");
  assert.strictEqual(u.body.used, 1000);
});

test("chat: a failing provider falls over to the next one", async () => {
  fresh();
  behaviour = ({ host }) => (host === "generativelanguage" ? fail(500) : okChat());
  const r = await call(chat, "free2", msgs);
  assert.strictEqual(r.code, 200);
  assert.match(r.h["x-zerkso-served"], /^groq:/);
});

test("chat: a missing smart model falls back to the fast one even with one provider", async () => {
  fresh();
  await plans.setPlan("sky1@x.com", "sky", 1);
  behaviour = ({ body }) => (body.model === "gemini-3.5-flash-lite" || body.model === "llama-3.3-70b-versatile" ? okChat() : fail(404, "model not found"));
  const r = await call(chat, "sky1", { ...msgs, tier: "smart" });
  assert.strictEqual(r.code, 200);
});

test("voice always uses the fast tier and steps the reasoning level down", async () => {
  fresh();
  await plans.setPlan("orb1@x.com", "orbit", 1);
  behaviour = ({ body }) => (body.reasoning_effort === "minimal" ? fail(400) : okChat());
  const r = await call(chat, "orb1", { ...msgs, tier: "deep", voice: true });
  assert.strictEqual(r.code, 200);
  assert.strictEqual(calls[0].model, "gemini-3.5-flash-lite");
  assert.deepStrictEqual(calls.slice(0, 2).map((c) => c.effort), ["minimal", "low"]);
});

test("chat: other providers never receive reasoning_effort", async () => {
  fresh();
  behaviour = ({ host }) => (host === "generativelanguage" ? fail(500) : okChat());
  await call(chat, "free3", msgs);
  assert.ok(calls.filter((c) => c.host === "api").every((c) => c.effort === undefined));
});

test("chat: when every provider fails the user sees why", async () => {
  fresh();
  behaviour = () => fail(429, "quota");
  const r = await call(chat, "free4", msgs);
  assert.strictEqual(r.code, 503);
  assert.match(r.body.error.message, /gemini 429: quota/);
});

test("chat: the plan budget stops further answers", async () => {
  fresh();
  await store.set("use:cap1@x.com:d:" + new Date().toISOString().slice(0, 10), "100000", 1000);
  const r = await call(chat, "cap1", msgs);
  assert.strictEqual(r.code, 429);
  assert.strictEqual(r.body.plan, "free");
});

test("a tier the plan does not include is replaced by the plan's first", async () => {
  assert.strictEqual(plans.pickTier({ tiers: ["fast", "balanced"] }, "deep", false), "fast");
  assert.strictEqual(plans.pickTier({ tiers: ["fast", "balanced"] }, "balanced", false), "balanced");
});

test("voice: natural voice is paid, with a streamed answer and an OpenAI fallback", async () => {
  fresh();
  let r = await call(tts, "free5", { text: "hi" });
  assert.strictEqual(r.code, 403);
  await plans.setPlan("cl1@x.com", "cloud", 1);
  behaviour = ({ url }) => (url.includes("stream") ? { ok: true, status: 200, body: audio(500) } : okChat());
  r = await call(tts, "cl1", { text: "مرحبا", voice: "Puck" });
  assert.deepStrictEqual(r.w, [500]);
  fresh();
  behaviour = ({ url }) => (url.includes("audio/speech") ? { ok: true, status: 200, body: new ReadableStream({ start(c) { c.enqueue(new Uint8Array(300)); c.close(); } }) } : fail(500));
  r = await call(tts, "cl1", { text: "hello" });
  assert.deepStrictEqual(r.w, [300]);
  assert.ok(calls.some((c) => c.format === "pcm"));
});

test("owner area: only the owner gets in and can activate a plan", async () => {
  fresh();
  assert.strictEqual((await call(owner, "nobody", { action: "overview" })).code, 403);
  const set = await call(owner, "owner", { action: "set", email: "Buyer@X.com", plan: "sky", months: 6 });
  assert.strictEqual(set.code, 200);
  const view = await call(owner, "owner", { action: "overview" });
  assert.ok(view.body.list.some((u) => u.email === "buyer@x.com" && u.plan === "sky"));
  assert.strictEqual((await call(owner, "owner", { action: "set", email: "bad", plan: "sky", months: 1 })).code, 400);
});

test("delete my data removes usage and the user entry but keeps a paid plan by default", async () => {
  fresh();
  await call(chat, "del1", msgs);
  await plans.setPlan("del1@x.com", "cloud", 1);
  const r = await call(account, "del1", { action: "delete" });
  assert.strictEqual(r.body.ok, true);
  assert.strictEqual(r.body.keptPlan, true);
  assert.strictEqual(await store.get("last:del1@x.com"), null);
  const u = await call(usage, "del1", null, "GET");
  assert.strictEqual(u.body.plan, "cloud");
});

test("global ceiling pauses only the free plan", async () => {
  fresh();
  process.env.GLOBAL_DAILY_TOKEN_CAP = "1";
  await plans.chargeGlobal(5);
  assert.strictEqual((await call(chat, "free6", msgs)).code, 503);
  await plans.setPlan("paid1@x.com", "cloud", 1);
  assert.strictEqual((await call(chat, "paid1", msgs)).code, 200);
  delete process.env.GLOBAL_DAILY_TOKEN_CAP;
});

test("usage shows the catalog and payment text; terms fill in the contact", async () => {
  const u = await call(usage, "free7", null, "GET");
  assert.strictEqual(u.body.catalog.length, 4);
  assert.strictEqual(u.body.pay, "pay here");
  const t = await call(terms, null, null, "GET");
  const text = JSON.stringify(t.body);
  assert.ok(text.includes("Test Owner") && text.includes("help@x.com") && !text.includes("{OWNER}"));
});

test("the developer account is always an owner with no usage limits", async () => {
  fresh();
  assert.ok(plans.isOwner("dxd11602@gmail.com"));
  assert.ok(!plans.isOwner("someone@x.com"));
  const p = await plans.getPlan("dxd11602@gmail.com");
  assert.strictEqual(p.key, "orbit");
  assert.strictEqual(p.unlimited, true);
  // even with a huge amount already used, an owner is never stopped by the budget or the free-plan ceiling
  await store.set("use:owner@x.com:m:" + new Date().toISOString().slice(0, 7), "999999999", 1000);
  process.env.GLOBAL_DAILY_TOKEN_CAP = "1";
  await plans.chargeGlobal(5);
  const r = await call(chat, "owner", msgs);
  assert.strictEqual(r.code, 200);
  delete process.env.GLOBAL_DAILY_TOKEN_CAP;
});

test("rate limit stops a flood from one user", async () => {
  const ratelimit = require("../lib/ratelimit");
  const req = { headers: { "x-forwarded-for": "203.0.113.9" } };
  const user = "flood-" + Date.now();
  assert.equal(await ratelimit.allow(req, "test", user, 3, 100), true);
  assert.equal(await ratelimit.allow(req, "test", user, 3, 100), true);
  assert.equal(await ratelimit.allow(req, "test", user, 3, 100), true);
  assert.equal(await ratelimit.allow(req, "test", user, 3, 100), false);
  assert.equal(ratelimit.clientIp(req), "203.0.113.9");
});

test("logs hash user ids and drop unknown fields", async () => {
  const { userTag } = require("../lib/log");
  const tag = userTag("someone@example.com");
  assert.equal(tag.length, 10);
  assert.ok(!tag.includes("@"));
  assert.equal(userTag("someone@example.com"), tag);
});

test("activation history, days left and CSV export", async () => {
  const email = "sub-" + Date.now() + "@x.com";
  await plans.setPlan(email, "cloud", 1);
  const history = await plans.activationHistory(email);
  assert.equal(history.length, 1);
  assert.equal(history[0].plan, "cloud");
  assert.ok(plans.daysLeft(history[0].until) >= 27);
  assert.equal(plans.daysLeft(0), -1);
});

test("anthropic: payload and answer translate to and from the native API", () => {
  const providers = require("../lib/providers");
  const body = providers.toAnthropic({
    messages: [
      { role: "system", content: "be brief" },
      { role: "user", content: "hi" },
      { role: "assistant", content: null, tool_calls: [{ id: "t1", type: "function", function: { name: "open_app", arguments: "{\"app\":\"x\"}" } }] },
      { role: "tool", tool_call_id: "t1", content: "done" },
    ],
    tools: [{ type: "function", function: { name: "open_app", description: "open", parameters: { type: "object", properties: {} } } }],
  }, "claude-sonnet-4-5");
  assert.strictEqual(body.system, "be brief");
  assert.strictEqual(body.messages[1].content[0].type, "tool_use");
  assert.strictEqual(body.messages[2].content[0].type, "tool_result");
  assert.strictEqual(body.tools[0].input_schema.type, "object");
  const out = JSON.parse(providers.fromAnthropic(JSON.stringify({
    content: [{ type: "text", text: "ok" }, { type: "tool_use", id: "t2", name: "open_app", input: { app: "y" } }],
    usage: { input_tokens: 10, output_tokens: 5 },
  })));
  assert.strictEqual(out.choices[0].message.content, "ok");
  assert.strictEqual(out.choices[0].message.tool_calls[0].function.name, "open_app");
  assert.strictEqual(out.usage.total_tokens, 15);
  assert.strictEqual(providers.chainFor("smart")[0].provider, "anthropic");
});

test("team mode: smart chat merges parallel answers", async () => {
  fresh();
  await plans.setPlan("team1@x.com", "sky", 1);
  let n = 0;
  behaviour = () => ({ ok: true, status: 200, text: async () => JSON.stringify({ choices: [{ message: { content: "draft" + (++n) } }], usage: { total_tokens: 100 } }) });
  const r = await call(chat, "team1", { ...msgs, tier: "smart" });
  assert.strictEqual(r.code, 200);
  assert.match(r.h["x-zerkso-served"], /^team:/);
  assert.ok(n >= 3);
});
