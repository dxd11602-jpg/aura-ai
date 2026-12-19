# AI providers, backups and servers

Every model tier is a chain of providers. If the first one is down or rejects the request, the next answers (max 4 tries, 45 s).
Providers without an API key are skipped, so nothing changes until you add keys in Vercel.

| Provider | Environment variable |
|---|---|
| Google Gemini | `GEMINI_API_KEY` |
| OpenAI | `OPENAI_API_KEY` |
| Groq (open models, fast) | `GROQ_API_KEY` |
| OpenRouter (many models, incl. Claude) | `OPENROUTER_API_KEY` |
| DeepSeek | `DEEPSEEK_API_KEY` |
| Mistral | `MISTRAL_API_KEY` |

Default chains live in `server/lib/providers.js`. Model ids change over time: override any chain without code by setting
`TIER_CHAINS` in Vercel, for example `{"smart":["openai:gpt-5","gemini:gemini-3.8-flash"]}`.
`/api/health` lists which providers are configured (names only).

Voice: Gemini TTS first, then OpenAI speech (`OPENAI_API_KEY`, optional `OPENAI_TTS_MODEL`, `OPENAI_TTS_VOICE`), then the phone's own voice.

Backup servers: deploy this same `server` folder as a second Vercel project (same environment variables, and the SAME Upstash Redis
so plans and usage are shared). Add its https address in the app: Settings > Advanced > Backup servers.

Privacy: every provider you enable receives users' messages. List them all in the privacy policy.
