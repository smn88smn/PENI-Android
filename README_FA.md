# PENI Android — V0.1.0

نسخهٔ اول اسکلت اندرویدی PENI برای Redmi Note 12S / HyperOS 2 / Android 15.

## قابلیت‌های این نسخه
- رابط اولیه Dark Glass با Jetpack Compose
- شناسهٔ برنامه: `com.smn88smn.peni`
- حداقل Android API: 29
- هدف ساخت: Android API 35
- تعریف `VoiceInteractionService` و `VoiceInteractionSessionService`
- درخواست انتخاب PENI به‌عنوان دستیار پیش‌فرض از طریق Android RoleManager
- Workflow گیت‌هاب برای ساخت APK آزمایشی

## مواردی که هنوز در این نسخه فعال نیستند
- مدل هوش مصنوعی محلی و فایل GGUF
- تشخیص گفتار و تبدیل متن به گفتار
- تشخیص بیدارباش Hey Peni
- اجرای فرمان‌های سیستمی
- حافظهٔ مکالمه

این‌ها عمداً به مراحل بعدی موکول شده‌اند تا هر بخش جداگانه روی دستگاه واقعی آزمایش شود.

## ساخت
پروژه را با Android Studio باز کن و اجازه بده Gradle Sync انجام شود.
سپس از مسیر Build > Build APK(s) خروجی Debug بگیر.

یا مخزن را به GitHub بفرست؛ Workflow موجود با هر Push به شاخهٔ `main` و نیز اجرای دستی، APK را به‌صورت Artifact منتشر می‌کند.

## تنظیمات فنی
- Android Gradle Plugin: 8.13.2
- Gradle: 8.13
- Kotlin: 2.2.20
- Compose BOM: 2026.09.00
- JDK: 17
- Compile SDK: 36
- Target SDK: 35

نسخهٔ اولیه یک اسکلت توسعه است، نه نسخهٔ نهایی دستیار. در اولین آزمایش باید مشخص شود رام Global گوشی نقش دستیار را برای PENI ارائه می‌کند یا خیر.
