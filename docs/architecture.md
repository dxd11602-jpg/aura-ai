# Architecture

## Android (`android-app/`, package `com.aura.ai`)

- `ui/` Compose screens: chat, voice, approvals, settings, onboarding
  setup guide, owner dashboard. Window size classes drive phone vs
  two-pane tablet/fold layouts; themes follow the system or a manual
  choice; all user-visible text comes from `strings.xml` (ar + en).
- `agent/` the loop: `AgentEngine` → tools (`Tools`, `PhoneTools`,
  `ScreenControl`, `TermuxBridge`, `WebTools`, `VideoEdit`) → `Guard`
  → `ApprovalNotifier`. Big tasks: `propose_plan`, user approval, then
  execution (max 60 steps, retry keeps state). Reply assistant:
  `read_screen`, then `send_reply` only with approval of the exact text.
- `data/` Room database (conversations, tasks, messages, notes,
  approvals, audit) and `Backup` (JSON export/import, optional
  AES-256-GCM + PBKDF2 password encryption).
- `service/` `AgentService` (bounded tasks), `WakeWordService`
  (optional wake phrase, foreground, permanent notification).
- Safety is on-device: Guard rules never depend on a server flag.

## Server (`server/`, Node on Vercel, no external libraries)

- Routes: `/api/chat`, `/api/tts`, `/api/usage`, `/api/owner`,
  `/api/account`, `/api/terms`, `/api/health`, `/api/admin`.
  New routes require Google authentication except terms/health.
- `/api/chat` verifies the Google ID token, applies per-user/per-IP
  rate limits and plan budgets, then walks a provider chain per tier
  (Gemini, OpenAI, Groq, OpenRouter, DeepSeek, Mistral) with fallback.
- `/api/tts` streams 24 kHz PCM with provider fallback.
- Plans `free/cloud/sky/orbit`; tiers `fast/balanced/open/smart/deep`.
  The server alone decides plan and model.
- `lib/store.js`: Upstash Redis via REST, in-memory fallback for tests.
- `public/`: the PWA (chat + voice, GIS sign-in, offline shell, CSP).

## Data flow

Phone → server (ID token + messages) → AI provider → reply. The server
stores email, plan, usage and last activity only; conversations stay on
the phone. Details in `docs/privacy.md`.
