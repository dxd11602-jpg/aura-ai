# Changelog — سجل التغييرات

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
