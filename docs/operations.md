# Operations guide

## Everyday checks

- `/api/health` answers when the server is up.
- Owner dashboard (in the app) shows users, paid plans, active today,
  expiring soon, and CSV export.
- Vercel logs: structured JSON events (`chat_ok`, `rate_limited`) with
  hashed user ids. Provider failures log provider, model and status.

## Common failures

| Symptom | Likely cause | Fix |
|---|---|---|
| "AI unavailable" with provider list | Provider keys missing/expired or all providers down | Check `*_API_KEY` env vars in Vercel; the message names each provider's status |
| Free plan paused | `GLOBAL_DAILY_TOKEN_CAP` reached | Wait for the daily reset or raise the cap |
| 429 too many requests | Per-user/IP rate limit (chat 60/min, tts 40/min) | Slow down; limits are in `server/lib/ratelimit.js` |
| Voice falls back to phone voice | Plan has no natural voice, or TTS provider failed | Expected on free; check TTS env vars for paid |
| Termux tool errors | Termux missing, permission off, or `allow-external-apps` not set | Follow the in-app setup guide |
| ffmpeg missing | Not installed in Termux | `pkg install ffmpeg` once |
| Wake phrase not heard | Mic permission, recognizer unavailable, battery restrictions | Check Settings → Hey Zerkso; allow background activity |
| Update not offered | Release not published or version not higher | See `docs/RELEASING.md` |
| GitHub Actions stuck queued | Runner outage | Verification falls back to the Vercel cloud build (`docs/CI.md`) |

## Secrets

API keys, payment instructions and owner contacts live only in Vercel
environment variables (`GEMINI_API_KEY`, `PAY_INSTRUCTIONS`,
`OWNER_NAME`, `CONTACT_EMAIL`, …), never in the repo. Release signing
secrets live in GitHub Secrets (`RELEASE_*`).
