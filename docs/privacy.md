# Privacy and data flow

## What stays on your phone

Conversations, tasks, notes, memory, approvals, audit log, crash log,
backup files you export. Deleting the app deletes them.

## What the server stores

- Your email (from Google sign-in) and your plan with its expiry
- Token usage counters per period, and last-activity time
- Activation history (plan, months, date) for manual subscriptions

The server does **not** store conversations, messages, voice audio, or
screen content. Logs are structured JSON with hashed user ids and no
message content.

## What leaves the server

Your messages (and tool results inside a task) go to the AI provider
that answers: Gemini, OpenAI, Groq, OpenRouter, DeepSeek or Mistral,
depending on plan tier and fallback. Voice text goes to the TTS
provider. Any new provider must be added to the terms text
(`server/lib/terms.js`) before it is used.

## Controls

- Delete-my-data in the app removes usage and account records
- Wake phrase is off by default; recognition is on-device
- No tracking, no ads, no automated payments; manual InstaPay only
- 18+ only
