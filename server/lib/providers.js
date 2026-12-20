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
};

const REASONING = process.env.REASONING_EFFORT || "low"; // "off" skips it
const configured = (name) => Boolean(process.env[PROVIDERS[name].key]);

// Defaults. Change any of them without touching code: set TIER_CHAINS in Vercel, for example
// {"smart":["openai:gpt-5","gemini:gemini-3.8-flash"]}. Providers without a key are skipped.
const DEFAULT_CHAINS = {
  fast: [`gemini:${TIERS.fast.model}`, "groq:llama-3.3-70b-versatile", "mistral:mistral-small-latest", "deepseek:deepseek-chat"],
  balanced: [`gemini:${TIERS.balanced.model}`, "openai:gpt-4.1-mini", "openrouter:google/gemini-2.5-flash", "groq:llama-3.3-70b-versatile"],
  smart: [`gemini:${TIERS.smart.model}`, "openai:gpt-4.1", "openrouter:anthropic/claude-sonnet-4.5", "deepseek:deepseek-chat"],
  deep: [`gemini:${TIERS.deep.model}`, "openrouter:anthropic/claude-opus-4.1", "openai:gpt-4.1", "deepseek:deepseek-reasoner"],
  open: ["groq:llama-3.3-70b-versatile", "openrouter:meta-llama/llama-3.3-70b-instruct", "deepseek:deepseek-chat", "mistral:mistral-small-latest"],
};

function chainFor(tier) {
  let custom = {};
  try { custom = JSON.parse(process.env.TIER_CHAINS || "{}"); } catch (e) { /* ignore a broken override */ }
  return (custom[tier] || DEFAULT_CHAINS[tier] || DEFAULT_CHAINS.fast)
    .map((s) => ({ provider: String(s).split(":")[0], model: String(s).slice(String(s).indexOf(":") + 1) }))
    .filter((e) => PROVIDERS[e.provider] && e.model);
}

/** Tries the tier's chain in order (max 4 attempts, 45 s total). Returns { ok, text, served } or { ok: false }. */
async function complete(tier, payload, voice) {
  const started = Date.now();
  const failures = []; // "provider status: reason", shown to the caller so a failure is never a mystery
  const chain = chainFor(tier).filter((e) => configured(e.provider)).slice(0, 4);
  for (const entry of chain) {
    const left = 45000 - (Date.now() - started);
    if (left < 4000) break;
    const p = PROVIDERS[entry.provider];
    const attempt = async (withReasoning) => {
      const body = { ...payload, model: entry.model };
      delete body.reasoning_effort;
      if (p.reasoning && withReasoning) body.reasoning_effort = voice ? "minimal" : REASONING;
      const controller = new AbortController();
      const timer = setTimeout(() => controller.abort(), Math.min(left, 25000));
      try {
        const r = await fetch(p.url, {
          method: "POST",
          headers: { Authorization: "Bearer " + process.env[p.key], "Content-Type": "application/json" },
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
    let r = await attempt(REASONING !== "off" || voice);
    if (r.status === 400 && p.reasoning) r = await attempt(false); // some Gemini models reject reasoning_effort
    if (r.ok) return { ok: true, text: r.text, served: entry.provider + ":" + entry.model };
    let why = r.error || "";
    try { const j = JSON.parse(r.text); why = String((Array.isArray(j) ? j[0] : j).error.message || why).slice(0, 110); } catch (e) { /* keep the short reason */ }
    failures.push(`${entry.provider} ${r.status}${why ? ": " + why : ""}`);
    console.error("provider failed", entry.provider, entry.model, r.status, why);
  }
  if (!chain.length) failures.push("no AI provider key is set on the server");
  return { ok: false, reason: failures.join(" | ") };
}

module.exports = { PROVIDERS, configured, chainFor, complete };
