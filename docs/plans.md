# Plans and token budgets

Limits are counted in tokens. The server (`server/lib/plans.js`) decides the plan, model and budget; the app only shows them.

| Plan | Key | Period | Budget (tokens) | History | Natural voice |
|---|---|---|---|---|---|
| مجاني | free | day | 100,000 | 10 | no (phone voice) |
| سحابة | cloud | month | 3,000,000 | 40 | yes |
| سماء | sky | month | 8,000,000 | 60 | yes |
| مدار | orbit | month | 20,000,000 | 80 | yes |

Vercel environment variables:
- `OWNER_EMAILS`: comma-separated emails of the owner(s). They always get the top plan and see the private dashboard in the app (Settings > Owner dashboard). Defaults to the developer's email if not set.
- `ADMIN_KEY` (optional, 16+ characters): enables the backup web page `/api/admin` for activating plans without the app.
- Storage: add an Upstash Redis store from Vercel Storage so plans and usage survive restarts (`KV_REST_API_URL` / `KV_REST_API_TOKEN` are added automatically).
- `PAY_INSTRUCTIONS`: the text shown in the subscribe dialog (how to pay and where to send the proof). Kept in Vercel on purpose, never in the repo or the app.
- Optional: `MODEL_CLOUD`, `MODEL_SKY`, `MODEL_ORBIT`, `MODEL_FALLBACK`, `TTS_MODEL_CLOUD/SKY/ORBIT`, `BUDGET_FREE/CLOUD/SKY/ORBIT`.
