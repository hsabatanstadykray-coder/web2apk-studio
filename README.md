# Web2APK Studio

واجهة عربية لإنشاء مشاريع Android WebView من رابط موقع أو ملفات HTML/CSS/JavaScript والصور. تحفظ المشاريع محلياً في المتصفح، وتجهز مشروع Gradle ZIP يحتوي سير عمل GitHub Actions لبناء APK وAAB.

## تشغيل واجهة الويب

```sh
npm install
npm run start
```

## بناء تطبيق Web2APK Studio نفسه

```sh
npm ci
npm run build
mkdir -p android/app/src/main/assets/web
cp -R dist/. android/app/src/main/assets/web/
gradle -p android assembleDebug bundleDebug
```

سير عمل GitHub Actions يبني التطبيق ويُرفق APK وAAB، وينشر نسخة الويب إلى GitHub Pages. بعد أول نشر فعّل Pages من إعدادات المستودع واختر GitHub Actions كمصدر.

## بناء التطبيق الذي أنشأته

من تبويب البناءات نزّل مشروع Android ZIP، فكّه، وارفعه إلى مستودع GitHub جديد. سير العمل المضمّن يبني الصيغ التي اخترتها ويرفعها كـ workflow artifacts. رابط البناء يظهر في تبويب Actions بالمستودع.

### ملاحظات التوقيع

مخرجات GitHub Actions الافتراضية موقعة بمفتاح debug للاختبار. لإصدار تطبيق للمستخدمين، أضف keystore خاصاً في GitHub Secrets وحدّث إعداد التوقيع في Gradle. رابط الموقع يحتاج اتصال إنترنت. ملفات HTML المحلية تُضمّن ضمن APK وتعمل دون اتصال. لا يوجد بناء APK محلي على الهاتف.
