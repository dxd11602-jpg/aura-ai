# Changelog — سجل التغييرات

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
