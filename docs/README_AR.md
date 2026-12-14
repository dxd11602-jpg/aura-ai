# AURA AI v0.1

مساعد شخصي لأندرويد يضع الأمان أولًا (نسخة أولية تجريبية).

## التشغيل
1. ارفع المشروع على GitHub.
2. من تبويب Actions افتح Android CI ونزّل `aura-debug-apk`.
3. ثبّت الـ APK، ثم من الإعدادات أدخل مفتاح API واسم النموذج.
4. جرّب: «احفظ ملاحظة: اشتري لبن» ثم «احذف الملاحظة» وستظهر الموافقة في تبويبها.

## الرفع من Termux
أنشئ مستودعًا فارغًا على GitHub ثم:

```sh
pkg install git unzip
unzip aura-ai-v0.1.zip && cd aura-ai
git init -b main && git add . && git commit -m "AURA AI v0.1"
git remote add origin https://github.com/USERNAME/aura-ai.git
git push -u origin main
```

GitHub لا يقبل كلمة المرور: استخدم Personal Access Token بصلاحيتي `repo` و`workflow`.
