// Many AI providers behind one door. Every provider here speaks the OpenAI chat-completions format,
// so one code path serves them all. A tier is a chain: if the first model fails, the next one answers.
const { TIERS } = require("./plans");

const PROVIDERS = {
  gemini: { url: "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions", key: "GEMINI_API_KEY", reasoning: true },
  openai: { url: "https://api.openai.com/v1/chat/completions", key: "OPENAI_API_KEY" },
  groq: { url: "https://api.groq.com/openai/v1/chat/completions", key: "GROQ_API_KEY" },
  openrouter: { url: "https://openrouter.ai/api/v1/chat/completions", key: "OPENROUTER_API_KEY" },
  deepseek: { url: "https://api.deepseek.com/chat/completions", key: "DEEPSEEK_API_KEY" },
  mistral: { url: "https://api.mistral.ai/v1/chat/completions", key: "MISTRAL_API_KEY" },
  // Anthropic's native Messages API; requests/responses are translated below.
  anthropic: { url: "https://api.anthropic.com/v1/messages", key: "ANTHROPIC_API_KEY", native: "anthropic" },
  // Free-tier providers (optional keys; skipped when unset).
  cerebras: { url: "https://api.cerebras.ai/v1/chat/completions", key: "CEREBRAS_API_KEY" },
  sambanova: { url: "https://api.sambanova.ai/v1/chat/completions", key: "SAMBANOVA_API_KEY" },
};

const REASONING = process.env.REASONING_EFFORT || "low"; // "off" skips it
const configured = (name) => Boolean(process.env[PROVIDERS[name].key]);

// Defaults. Change any of them without touching code: set TIER_CHAINS in Vercel, for example
// {"smart":["openai:gpt-5","gemini:gemini-3.8-flash"]}. Providers without a key are skipped.
const DEFAULT_CHAINS = {
  fast: [`gemini:${TIERS.fast.model}`, "groq:llama-3.3-70b-versatile", "mistral:mistral-small-latest", "deepseek:deepseek-chat"],
  balanced: [`gemini:${TIERS.balanced.model}`, "anthropic:claude-haiku-4-5", "openai:gpt-4.1-mini", "groq:llama-3.3-70b-versatile"],
  smart: ["anthropic:claude-sonnet-4-5", `gemini:${TIERS.smart.model}`, "openai:gpt-4.1", "deepseek:deepseek-chat"],
  deep: ["anthropic:claude-opus-4-5", `gemini:${TIERS.deep.model}`, "openai:gpt-4.1", "deepseek:deepseek-reasoner"],
  open: ["groq:llama-3.3-70b-versatile", "cerebras:llama-3.3-70b", "sambanova:Meta-Llama-3.3-70B-Instruct", "openrouter:meta-llama/llama-3.3-70b-instruct:free", "mistral:mistral-small-latest"],
};

function chainFor(tier) {
  let custom = {};
  try { custom = JSON.parse(process.env.TIER_CHAINS || "{}"); } catch (e) { /* ignore a broken override */ }
  return (custom[tier] || DEFAULT_CHAINS[tier] || DEFAULT_CHAINS.fast)
    .map((s) => ({ provider: String(s).split(":")[0], model: String(s).slice(String(s).indexOf(":") + 1) }))
    .filter((e) => PROVIDERS[e.provider] && e.model);
}

// How long one attempt may take. Voice must be quick, so a slow model is dropped fast.
const ATTEMPT_MS = { fast: 15000, open: 15000, balanced: 18000, smart: 22000, deep: 28000 };

// --- Anthropic translation: OpenAI-shaped payload in, OpenAI-shaped answer out. ---
function toAnthropic(payload, model) {
  const system = [];
  const messages = [];
  for (const m of payload.messages || []) {
    if (m.role === "system" || m.role === "developer") { system.push(String(m.content || "")); continue; }
    if (m.role === "tool") {
      messages.push({ role: "user", content: [{ type: "tool_result", tool_use_id: m.tool_call_id, content: String(m.content || "") }] });
      continue;
    }
    if (m.role === "assistant" && Array.isArray(m.tool_calls) && m.tool_calls.length) {
      const content = [];
      if (m.content) content.push({ type: "text", text: String(m.content) });
      for (const tc of m.tool_calls) {
        let input = {};
        try { input = JSON.parse(tc.function.arguments || "{}"); } catch (e) { /* keep empty */ }
        content.push({ type: "tool_use", id: tc.id, name: tc.function.name, input });
      }
      messages.push({ role: "assistant", content });
      continue;
    }
    messages.push({ role: m.role === "assistant" ? "assistant" : "user", content: String(m.content || "") });
  }
  const body = { model, max_tokens: 4096, messages };
  if (system.length) body.system = system.join("\n\n");
  if (Array.isArray(payload.tools) && payload.tools.length) {
    body.tools = payload.tools.map((t) => ({
      name: t.function.name,
      description: t.function.description || "",
      input_schema: t.function.parameters || { type: "object", properties: {} },
    }));
  }
  return body;
}

function fromAnthropic(text) {
  const j = JSON.parse(text);
  const blocks = Array.isArray(j.content) ? j.content : [];
  const content = blocks.filter((b) => b.type === "text").map((b) => b.text).join("");
  const toolCalls = blocks.filter((b) => b.type === "tool_use").map((b) => ({
    id: b.id, type: "function",
    function: { name: b.name, arguments: JSON.stringify(b.input || {}) },
  }));
  const message = { role: "assistant", content: content || null };
  if (toolCalls.length) message.tool_calls = toolCalls;
  const usage = j.usage || {};
  return JSON.stringify({
    choices: [{ message, finish_reason: toolCalls.length ? "tool_calls" : "stop" }],
    usage: { total_tokens: (usage.input_tokens || 0) + (usage.output_tokens || 0) },
  });
}

/**
 * Tries the tier's chain in order, then always the fast chain as a last resort, so a slow or retired
 * model never leaves the user without an answer. Returns { ok, text, served } or { ok: false, reason }.
 */
async function complete(tier, payload, voice) {
  const started = Date.now();
  const total = voice ? 22000 : 55000;
  const perAttempt = voice ? 9000 : (ATTEMPT_MS[tier] || 25000);
  const failures = []; // "provider status: reason", shown to the caller so a failure is never a mystery
  const seen = new Set();
  const chain = [...chainFor(tier), ...chainFor("fast")]
    .filter((e) => configured(e.provider) && !seen.has(e.provider + e.model) && seen.add(e.provider + e.model))
    .slice(0, voice ? 3 : 5);
  for (const entry of chain) {
    const left = total - (Date.now() - started);
    if (left < 3000) break;
    const p = PROVIDERS[entry.provider];
    const limit = Math.min(left, perAttempt);
    const attempt = async (effort) => {
      let body = { ...payload, model: entry.model };
      delete body.reasoning_effort;
      if (effort) body.reasoning_effort = effort;
      if (p.native === "anthropic") body = toAnthropic(payload, entry.model);
      const controller = new AbortController();
      const timer = setTimeout(() => controller.abort(), limit);
      try {
        const r = await fetch(p.url, {
          method: "POST",
          headers: p.native === "anthropic"
            ? { "x-api-key": process.env[p.key], "anthropic-version": "2023-06-01", "Content-Type": "application/json" }
            : { Authorization: "Bearer " + process.env[p.key], "Content-Type": "application/json" },
          body: JSON.stringify(body),
          signal: controller.signal,
        });
        return { status: r.status, ok: r.ok, text: await r.text() };
      } catch (e) {
        return { status: 0, ok: false, text: "", error: e && e.name === "AbortError" ? "timeout" : "network" };
      } finally {
        clearTimeout(timer);
      }
    };
    // Some Gemini models reject some reasoning levels: step down instead of falling into slow default thinking.
    const efforts = !p.reasoning ? [null] : voice ? ["minimal", "low", null] : REASONING === "off" ? [null] : [REASONING, null];
    let r;
    for (const effort of efforts) {
      r = await attempt(effort);
      if (r.status !== 400) break;
    }
    if (r.ok) {
      let text = r.text;
      if (p.native === "anthropic") { try { text = fromAnthropic(r.text); } catch (e) { /* pass raw */ } }
      return { ok: true, text, served: entry.provider + ":" + entry.model };
    }
    let why = r.error || "";
    try { const j = JSON.parse(r.text); why = String((Array.isArray(j) ? j[0] : j).error.message || why).slice(0, 110); } catch (e) { /* keep the short reason */ }
    failures.push(`${entry.provider} ${r.status}${why ? ": " + why : ""}`);
    console.error("provider failed", entry.provider, entry.model, r.status, why);
  }
  if (!chain.length) failures.push("no AI provider key is set on the server");
  return { ok: false, reason: failures.join(" | ") };
}

/**
 * Team mode: several configured models answer the same request in parallel, then a fast
 * synthesizer merges them into one answer. Used for plain chat (no tools) on smart/deep.
 * Free-tier providers join automatically when their keys are set. Falls back to a single
 * answer when fewer than two models respond.
 */
async function completeTeam(tier, payload) {
  const lanes = [tier, "open", "balanced"];
  const results = await Promise.all(lanes.map((t) => complete(t, payload, false).catch(() => ({ ok: false }))));
  const answers = [];
  const seen = new Set();
  let tokens = 0;
  for (const r of results) {
    if (!r.ok || seen.has(r.served)) continue;
    try {
      const j = JSON.parse(r.text);
      const text = j.choices && j.choices[0] && j.choices[0].message && j.choices[0].message.content;
      if (!text) continue;
      seen.add(r.served);
      answers.push({ served: r.served, text });
      tokens += (j.usage && j.usage.total_tokens) || 0;
    } catch (e) { /* skip unparsable */ }
  }
  if (!answers.length) return results[0] && results[0].ok ? results[0] : { ok: false, reason: "team: no model answered" };
  if (answers.length === 1) return { ok: true, text: results.find((r) => r.ok && r.served === answers[0].served).text, served: answers[0].served };
  const lastUser = [...(payload.messages || [])].reverse().find((m) => m.role === "user");
  const synthPayload = {
    messages: [
      { role: "system", content: "You merge several AI drafts into one final answer. Keep the best facts and wording, fix disagreements by choosing the most accurate version, do not mention the drafts or that you merged anything. Reply in the same language as the user request." },
      { role: "user", content: "User request:\n" + String((lastUser && lastUser.content) || "") + "\n\n" + answers.map((a, i) => "Draft " + (i + 1) + ":\n" + a.text).join("\n\n") },
    ],
  };
  const synth = await complete("fast", synthPayload, false).catch(() => ({ ok: false }));
  if (!synth.ok) return { ok: true, text: results.find((r) => r.ok && r.served === answers[0].served).text, served: answers[0].served };
  try {
    const j = JSON.parse(synth.text);
    tokens += (j.usage && j.usage.total_tokens) || 0;
    j.usage = { total_tokens: tokens };
    return { ok: true, text: JSON.stringify(j), served: "team:" + answers.map((a) => a.served).join("+") };
  } catch (e) {
    return { ok: true, text: synth.text, served: "team:" + answers.map((a) => a.served).join("+") };
  }
}

module.exports = { PROVIDERS, configured, chainFor, complete, completeTeam, toAnthropic, fromAnthropic };
