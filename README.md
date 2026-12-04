# Web2APK Studio

تطبيق Android أصلي بواجهات Jetpack Compose، مع شاشة بدء وأيقونة مخصصتين. ينشئ مشاريع Android من رابط أو ملفات HTML/CSS/JavaScript والصور، ويحفظها على الجهاز، ثم يصدّر مشروع Gradle ZIP للبناء إلى APK وAAB عبر GitHub Actions. توجد أيضاً نسخة ويب قابلة للتثبيت.

## تشغيل واجهة الويب

```sh
npm install
npm run start
```

## بناء تطبيق Web2APK Studio الأصلي

```sh
npm ci
npm run build
mkdir -p android/app/src/main/assets/web
cp -R dist/. android/app/src/main/assets/web/
gradle -p android assembleDebug bundleDebug
```

سير عمل GitHub Actions يبني التطبيق الأصلي ويُرفق APK وAAB، وينشر نسخة الويب إلى GitHub Pages.

## بناء التطبيق الذي أنشأته

من تبويب البناءات نزّل مشروع Android ZIP، فكّه، وارفعه إلى مستودع GitHub جديد. سير العمل المضمّن يبني الصيغ التي اخترتها ويرفعها كـ workflow artifacts. رابط البناء يظهر في تبويب Actions بالمستودع.

### ملاحظات التوقيع

مخرجات GitHub Actions الافتراضية موقعة بمفتاح debug للاختبار. لإصدار تطبيق للمستخدمين، أضف keystore خاصاً في GitHub Secrets وحدّث إعداد التوقيع في Gradle. رابط الموقع يحتاج اتصال إنترنت. ملفات HTML المحلية تُضمّن ضمن APK وتعمل دون اتصال. لا يوجد بناء APK محلي على الهاتف.
