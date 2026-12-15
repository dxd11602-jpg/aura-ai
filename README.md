# Zerkso AI v0.2

Security-first personal AI agent for Android (experimental prototype).

## What works in v0.2
- Arabic / English dark chat UI with bubbles, conversation history and memory inside each chat.
- Defaults preset for Gemini (URL + model); only the API key is entered once.
- Automatic retries when the AI service is busy (503/429/timeouts).
- Fixed signing key, so new builds install over old ones.
- Kotlin agent loop with tool calling against any OpenAI-compatible endpoint (runs on the phone, no server).
- Tools: time, save/list notes, delete note (requires approval).
- Persisted, single-use, expiring approvals; audit table; "Stop all" button.
- API key encrypted with Android Keystore.
- Foreground service for active tasks. GitHub Actions builds the debug APK.

## Not yet
Gmail, WhatsApp, voice, WorkManager scheduling, code sandbox, conversation memory between tasks,
audit log screen. `agent-core/` is a standalone reference of the safety logic; the app does not call it.

## Build
Push to GitHub, open **Actions → Android CI**, download the `aura-debug-apk` artifact.

Locally: `cd android-app && ./gradlew assembleDebug` (JDK 17, Android SDK 35).

## Test the safety core
`cd agent-core && python -m unittest discover -s tests -v`

## Privacy
Prompts and tool results (including note contents) are sent to the LLM endpoint you configure.

## License
Apache-2.0
