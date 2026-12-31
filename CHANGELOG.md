# Changelog — سجل التغييرات

## 0.45.5

- Server cost guardrails for public launch: free plan 30k
  tokens/day (was 100k), smart/deep weights 8/16 (team mode
  multiplies model calls), global daily ceiling on by default
  (20M weighted tokens, pauses only the free plan;
  GLOBAL_DAILY_TOKEN_CAP=0 disables).
- حماية تكلفة للإطلاق العام: حدود أضبط وسقف يومي افتراضي.

## 0.45.4

- Server: team mode for smart/deep plain chat — several configured
  models answer in parallel and a fast synthesizer merges them.
  Free-tier providers Cerebras and SambaNova added (optional keys),
  plus OpenRouter free models in the open chain. TEAM_MODE=off
  disables team mode.
- السيرفر: وضع الفريق، نماذج متوازية تدمج في رد واحد.

## 0.45.3

- Server: Anthropic (Claude) added as a direct provider via its
  native Messages API (ANTHROPIC_API_KEY). Smart tier leads with
  Claude Sonnet, deep with Claude Opus, balanced falls back to
  Claude Haiku; providers without a key are skipped as before.
- السيرفر: إضافة Claude مباشرة من Anthropic للمستويات العالية.

## 0.45.2

- Diagnostics: crash logger installs at attachBaseContext, also
  writes to the external files folder, and the next launch shows the
  last crash trace in a dialog.
- تشخيص: تسجيل الكراش من أول لحظة وعرضه عند الفتح التالي.

## 0.45.1

- Fix: startup crash — theme preference was read in a field
  initializer, before attachBaseContext; it now loads in onCreate.
- إصلاح: كراش عند فتح التطبيق بسبب قراءة الثيم قبل تجهيز السياق.

## 0.45.0

- Final release build after all 20 tasks (15 product + 5 coding):
  delivered as a normal release APK (minified, resource-shrunk),
  not a debug build.
- النسخة الأخيرة بعد العشرين مهمة: APK عادي release مش ديبج.

## 0.44.0

- Coding: build hygiene — Gradle version catalog
  (gradle/libs.versions.toml) is the single source for plugin and
  dependency versions; both build files use catalog aliases.
  Dependencies reviewed: all in use, no duplicates, test-only
  libraries stay test-only.
- كود: كتالوج إصدارات Gradle كمصدر واحد لكل الاعتماديات ومراجعة
  الاعتماديات بلا تكرار.

## 0.43.0

- Coding: consistent errors and logging — typed Outcome/AppError with
  outcomeOf mapping failures instead of broad catches, one AppLog entry
  point (consistent tag, error classes only, never message content or
  tokens); update check logs through it.
- كود: نتائج وأخطاء مكتوبة الأنواع ونقطة لوج واحدة من غير محتوى
  رسايل أو توكنات.

## 0.42.0

- Coding: static quality gates — lint treats HardcodedText,
  ContentDescription and MissingDefaultResource as fatal (bilingual
  strings and TalkBack labels are requirements), dependency checks and
  text/html reports on, .editorconfig for consistent formatting.
  Remaining lint warnings are non-blocking and reviewed per release.
- كود: بوابات جودة ثابتة تجعل النصوص الثابتة والأيقونات بلا وصف
  أخطاء قاتلة، مع إعدادات تنسيق موحدة.

## 0.41.0

- Coding: architecture cleanup — TaskRepository owns multi-step data
  operations (retry, decide, stop-all, delete conversation), UiPrefs
  owns the zerkso_ui preference keys with typed access; call sites in
  MainActivity and WakeWordService use them, raw key strings removed.
- كود: طبقة مستودع للعمليات متعددة الخطوات وتفضيلات مكتوبة الأنواع
  بدل مفاتيح نصية مكررة.

## 0.40.0

- Coding: split MainActivity (2110 -> ~1816 lines) into Theme.kt,
  Components.kt and Format.kt with no behaviour change; extracted
  composables take callbacks instead of reaching into activity state.
- كود: تقسيم MainActivity لملفات Theme وComponents وFormat من غير
  أي تغيير في السلوك.

## 0.39.0

- Documentation: current README (English) and docs/README_AR.md
  (Arabic), docs/architecture.md, docs/privacy.md data-flow,
  docs/operations.md with common failures, alongside CHANGELOG,
  docs/CI.md and docs/RELEASING.md.
- توثيق محدّث بالعربي والإنجليزي: README ومعمارية وخصوصية وتشغيل
  والأعطال الشائعة.

## 0.38.0

- CI/quality: Android lint gate (abort on error) in the verification
  build, Dependabot weekly updates for Gradle/npm/Actions, docs/CI.md
  with the exact branch-protection setup so failed builds cannot merge.
  Release workflow already publishes only the signed release APK.
- جودة وCI: بوابة Lint، تحديثات Dependabot أسبوعية، وتوثيق حماية
  الفرع الرئيسي حتى لا يندمج بناء فاشل.

## 0.37.0

- Kotlin tests: Guard blocklists (destructive shell, USSD, card
  numbers, always-manual plan/reply), PlanClient reply parsing,
  UpdateChecker.isNewer, CrashLogger format cap, plus an emulator
  smoke test (androidTest) that launches MainActivity; the cloud build
  compiles the androidTest APK every time.
- اختبارات Kotlin للحارس وتحليل الخطة والتحديثات وسجل الأعطال،
  واختبار دخان للمحاكي يفتح الشاشة الرئيسية.

## 0.36.0

- Manual subscriptions: expiry reminder in the app when a plan ends
  within 7 days (server also reports daysLeft/expiringSoon), activation
  history recorded per user (owner API action "history"), expiring-soon
  count in the owner overview, and CSV export of subscribers from the
  owner dashboard. Payments stay manual InstaPay.
- اشتراكات يدوية: تذكير قبل الانتهاء بـ7 أيام، سجل تفعيل لكل مستخدم،
  عدد القرب ينتهي في لوحة المالك، وتصدير CSV للمشتركين.

## 0.35.0

- Server hardening: per-user and per-IP rate limits on /api/chat
  (60/min per user) and /api/tts (40/min), structured JSON logs with
  hashed user ids and no personal data, 5s timeouts on Google and
  store calls, expanded server tests (16 passing).
- تقوية السيرفر: حدود معدل لكل مستخدم وIP على الشات والصوت، لوجات
  منظمة من غير بيانات شخصية، مهلات 5 ثوانٍ، واختبارات أوسع.

## 0.34.0

- Optional video tool via Termux/ffmpeg: trim, speed, merge clips, add
  music, burn text. Files stay inside ~/zerkso-media (names are reduced
  to safe base names), and every command needs user approval first.
  Needs one-time `pkg install ffmpeg` in Termux.
- أداة فيديو اختيارية عبر Termux وffmpeg: قص، سرعة، دمج، موسيقى، نص.
  الملفات داخل ~/zerkso-media فقط وكل أمر يحتاج موافقتك قبل التنفيذ.

## 0.33.0

- Web PWA in server/public: Arabic RTL chat and voice (Web Speech API
  recognition, /api/tts natural voice with browser fallback), Google
  sign-in via GIS sending the ID token to the existing API, installable
  manifest, offline shell service worker, strict CSP and security
  headers. Chat and voice only, no device control from the browser.
- نسخة ويب PWA: شات وصوت بالعربي RTL، تسجيل جوجل، قابلة للتثبيت،
  هيكل يعمل أوفلاين، وهيدرز أمان صارمة. شات وصوت بس من غير تحكم.

## 0.32.0

- "Hey Zerkso" wake phrase, optional and off by default (Settings ->
  Hey Zerkso). On-device speech recognition in a foreground service with
  a permanent visible notification and stop action; saying the phrase
  opens voice mode, and saying it again interrupts and restarts.
  Nothing is recorded or sent.
- كلمة تنبيه "يا زيركسو"، اختيارية ومقفولة افتراضيًا من الإعدادات.
  تعرف صوتي على الجهاز في خدمة أمامية بإشعار دائم وزرار إيقاف،
  وقول الكلمة يفتح وضع الصوت وقولها تاني يقاطع ويعيد البدء.

## 0.31.0

- Performance: Baseline Profile shipped with ProfileInstaller for faster
  startup, release builds now minified and resource-shrunk (R8) for a
  smaller APK, memoised drawer filtering, stable list keys throughout.
  Startup work stays off the main path (terms/update checks are async).
- الأداء: Baseline Profile مع ProfileInstaller لبدء أسرع، وبناء الإصدار
  مصغّر ومقلّص الموارد (R8) لحجم APK أصغر، وفلترة درج محفوظة النتيجة.

## 0.30.0

- Accessibility: content descriptions for every actionable icon (menu,
  more, attach, send, voice sample, pinned), TalkBack headings on main
  screens, a spoken "thinking" state for the typing indicator, minimum
  48dp touch targets, and verified contrast (all text pairs above
  4.5:1 in both themes; body text above 16:1). Decorative icons beside
  text stay unlabelled so TalkBack does not repeat itself.
- إمكانية الوصول: وصف لكل أيقونة قابلة للضغط، عناوين TalkBack للشاشات
  الرئيسية، حالة "بيفكر" منطوقة لمؤشر الكتابة، أهداف لمس 48dp على
  الأقل، وتباين متحقق منه فوق 4.5:1 في الوضعين.

## 0.29.0

- Responsive design with window size classes: on expanded screens
  (tablets, unfolded foldables) conversations stay in a permanent side
  pane beside the chat; medium screens keep a centred reading width.
- Light and dark themes: follows the system by default, with a manual
  choice in Settings -> Appearance.
- Chat bubbles use a fraction of the screen width so text wraps cleanly
  at 200% font scaling and in landscape; full RTL throughout.
- تصميم متجاوب بفئات حجم النافذة: على الشاشات الواسعة (تابلت وفولد
  مفتوح) المحادثات تبقى في جزء جانبي ثابت بجانب الشات.
- وضع فاتح وغامق: يتبع النظام افتراضيًا مع اختيار يدوي في الإعدادات.
- فقاعات الشات بعرض نسبي من الشاشة حتى يلتف النص نظيفًا عند خط 200%.

## 0.28.0

- Big tasks show progress: "Step x of y" with a progress bar, derived from
  the approved plan and the steps already finished.
- Retry now keeps the task state: the plan, finished steps and tool
  results are preserved and the task continues from where it stopped,
  instead of starting over from the prompt.
- المهام الكبيرة تعرض التقدم: "الخطوة x من y" مع شريط تقدم، محسوب من
  الخطة المعتمدة والخطوات المنتهية.
- إعادة المحاولة تحافظ على حالة المهمة: الخطة والخطوات المنتهية ونتائج
  الأدوات تبقى، والمهمة تكمل من حيث وقفت بدل البدء من الصفر.

## 0.27.0

- Professional motion: slide/fade page transitions, staggered cards and
  settings rows, press feedback on tappable cards, skeleton loading lines
  instead of spinners, animated list items, and a calmer typing indicator.
  All of it respects the system reduced-motion setting (animator duration
  scale 0 makes transitions instant and loops static).
- حركات احترافية: انتقالات صفحات منزلقة، بطاقات وصفوف إعدادات تظهر
  بالتتابع، إحساس بالضغط على البطاقات، هيكل تحميل بدل مؤشرات الدوران،
  وحركة قوائم ناعمة. كل ذلك يحترم إعداد تقليل الحركة في النظام.

## 0.26.0

- Backup in Settings: export conversations, notes and memory to a JSON
  file you choose (Storage Access Framework), optionally encrypted with a
  password (AES-256-GCM, PBKDF2). Import restores by adding to existing
  data with remapped IDs; covered by unit tests including a full
  export/import round trip and wrong-password rejection.
- نسخة احتياطية في الإعدادات: تصدير المحادثات والملحوظات والذاكرة إلى
  ملف JSON تختار مكانه، مع تشفير اختياري بكلمة سر (AES-256-GCM).
  الاستيراد يضيف على البيانات الموجودة مع إعادة ترقيم المعرفات،
  ومغطى باختبارات تشمل دورة تصدير واستيراد كاملة ورفض كلمة السر الخاطئة.

## 0.25.0

- First-run setup guide for accessibility, notifications, microphone and
  Termux, reopenable from Settings. Each step detects its real state and
  opens the matching system settings screen.
- دليل إعداد عند أول تشغيل لخدمة إمكانية الوصول والإشعارات والميكروفون
  وTermux، ويمكن فتحه مرة أخرى من الإعدادات. كل خطوة تكتشف حالتها
  الحقيقية وتفتح شاشة إعدادات النظام المناسبة.
