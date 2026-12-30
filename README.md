# Zerkso AI

A security-first personal AI assistant for Android, with a companion web
PWA. Arabic (RTL) and English throughout. The phone does the acting; the
server only decides plan and model and relays to AI providers.

## What it does

- Chat and voice (natural server voice on paid plans, phone voice on free)
- Agent tasks on the phone: apps, screen control, notifications, Termux,
  web reading — every sensitive step needs human approval, big tasks run
  from an approved plan with step progress and state-preserving retry
- Reply assistant for messaging apps, approval of the exact text first
- Optional "Hey Zerkso" wake phrase, off by default, visible notification
- Optional ffmpeg video editing in Termux, confined to `~/zerkso-media`
- Backup export/import (JSON, optional password encryption)
- Responsive layouts (phone, tablet, foldable), light/dark themes,
  TalkBack labels, reduced-motion support
- Web PWA: chat and voice in the browser, no device control

## Safety rules (never weakened)

- Guard blocklists: destructive shell commands, USSD codes, card numbers
- Every sensitive tool requires human approval; plans and replies always
- Reply assistant: messaging apps only, one reply per request, rate
  limited, never denies being AI, never handles money/codes/meetups
- Server stores no conversations: email, plan, usage, last activity only
- 18+ only; manual InstaPay subscriptions, no payment gateways

## Layout

- `android-app/` Kotlin + Jetpack Compose + Room (`com.aura.ai`)
- `server/` Node on Vercel: `api/` routes, `lib/` plans/providers/store,
  `public/` the PWA
- `agent-core/` Python reference of the safety logic + tests
- `docs/` architecture, privacy, operations, CI, releasing

## Build and test

```bash
cd android-app && ./gradlew testDebugUnitTest lintDebug assembleDebug
cd server && npm test
cd agent-core && python3 -m unittest discover -s tests
```

Releases are signed `assembleRelease` builds only — see
`docs/RELEASING.md`. CI and branch protection: `docs/CI.md`.

## Privacy

See `docs/privacy.md` for the exact data flow. Short version: chats live
on your phone; the server keeps email, plan, usage counters and last
activity, and relays messages to the AI provider for the reply.

## License

Apache-2.0
