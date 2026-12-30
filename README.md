<div align="center">

# ماسح الجداول — TableScan

**تطبيق أندرويد لتحويل صور الجداول والقوائم المطبوعة إلى ملفات Excel (`.xlsx`) احترافية ومنسّقة**

*Android OCR-to-Excel app supporting Arabic, French & English with Hybrid Offline (Tesseract) + Gemini AI engines.*

[![Version](https://img.shields.io/badge/version-1.0.0-0F766E?style=flat-square)](https://github.com/zeocore07/TableScan/releases/tag/v1.0.0)
[![Android](https://img.shields.io/badge/Android-7.0%2B%20(API%2024%E2%80%9335)-107C41?style=flat-square)](https://github.com/zeocore07/TableScan/releases/tag/v1.0.0)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?style=flat-square)](https://kotlinlang.org/)
[![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=flat-square)](https://developer.android.com/compose)
[![OCR](https://img.shields.io/badge/OCR-Tesseract%20%2B%20Gemini%20AI-D97706?style=flat-square)](#محرك-الاستخراج-الهجين-hybrid-ocr)

**[📥 تحميل APK مباشر (v1.0.0)](https://raw.githubusercontent.com/zeocore07/TableScan/apk-release/TableScan-v1.0.0.apk)** · **[صفحة الإصدار](https://github.com/zeocore07/TableScan/releases/tag/v1.0.0)** · **[English Summary](#english-summary)**

</div>

---

## نظرة عامة

**ماسح الجداول (TableScan)** هو تطبيق أندرويد أصلي (Kotlin + Jetpack Compose) يتيح لك التقاط صورة لجدول مطبوع أو استيراد عدة صور من المعرض، ثم قصّها وتحسين وضوحها، واستخراج البيانات بدقة عالية إلى جدول قابل للتعديل داخل التطبيق، وتصديرها مباشرة كملف **Excel (`.xlsx`)** منسّق باحترافية وجاهز للمشاركة أو الحسابات.

---

## التحميل والتثبيت (APK)

| البند | التفاصيل |
| --- | --- |
| **الإصدار** | `v1.0.0` |
| **الرابط المباشر** | [TableScan-v1.0.0.apk](https://raw.githubusercontent.com/zeocore07/TableScan/apk-release/TableScan-v1.0.0.apk) |
| **صفحة الملف على GitHub** | [blob/apk-release/TableScan-v1.0.0.apk](https://github.com/zeocore07/TableScan/blob/apk-release/TableScan-v1.0.0.apk) |
| **الحجم** | `31,475,904` بايت (~30.0 MB، يضم حزم OCR المحلية ومكتبات C++) |
| **الأنظمة المدعومة** | Android 7.0 (API 24) إلى Android 15 (API 35) |
| **المعماريات** | `arm64-v8a` و `armeabi-v7a` |
| **التوقيع** | APK Signature Scheme `v2` + `v3` |
| **SHA-256** | `cb6e44e3f6dfc265729c582734b2992eac48e37895f5ba81c2b9423a0d60bb10` |

### خطوات التثبيت
1. حمّل ملف `TableScan-v1.0.0.apk` من الرابط المباشر أعلاه.
2. افتح الملف على هاتفك الأندرويد.
3. إذا ظهر تنبيه «مصدر غير معروف»، فعّل خيار **السماح بالتثبيت من هذا المصدر** ثم أكمل التثبيت.
4. يعمل التطبيق مباشرة **بدون إنترنت** دون الحاجة لأي إعدادات إضافية.

---

## الميزات الرئيسية

### محرك الاستخراج الهجين (Hybrid OCR)
- **دعم اللغات:** العربية، الفرنسية، والإنجليزية (بما فيها النصوص المختلطة داخل نفس الجدول).
- **الوضع بدون إنترنت (Tesseract4Android 4.8.0):**
  - حزم لغات مدمجة داخل التطبيق (`ara.traineddata` و `fra.traineddata` و `eng.traineddata` من `tessdata_fast`).
  - اختيار مجموعة اللغات من الإعدادات: **العربية + الفرنسية + الإنجليزية** / **العربية فقط** / **الفرنسية + الإنجليزية**.
  - إعادة بناء الصفوف والأعمدة من إحداثيات الكلمات (`RIL_WORD`) مع دعم اتجاه النص RTL/LTR.
- **الوضع عبر الإنترنت (Gemini AI):**
  - يستخدم **Gemini Interactions API** (`POST https://generativelanguage.googleapis.com/v1/interactions`) مع مخرجات JSON مهيكلة للجداول.
  - النموذج الافتراضي: `gemini-helium` (مع خيار التبديل إلى `gemini-3.5-flash-lite` أو `gemini-4-neon`).
  - زر **اختبار الاتصال** داخل الإعدادات للتأكد من صلاحية المفتاح.
- **الوضع الهجين (تلقائي):** يستخدم Gemini AI عند توفر الإنترنت ومفتاح الـ API، وينتقل تلقائياً إلى Tesseract المحلي عند عدم توفرهما أو عند حدوث خطأ.

### التقاط الصور واستوديو القص والتحسين
- التقاط صور عبر الكاميرا أو استيراد **صورة أو عدة صور** من المعرض (حتى 20 صورة في الدفعة الواحدة).
- تصحيح تلقائي لاتجاه الصور عبر بيانات `EXIF`.
- أداة قص تفاعلية بسحب الزوايا الأربع أو تحريك الإطار، وتدوير 90° يمين/يسار.
- فلاتر تحسين للورق والنص: **أصلي**، **محسّن**، **رمادي**، و**أبيض وأسود (Otsu)** مع أشرطة تحكم في التباين والسطوع وحد الوضوح.

### محرر الجداول التفاعلي وتصدير Excel (`.xlsx`)
- تعديل أي خلية أو عنوان عمود مباشرة، مع تراجع/إعادة (Undo/Redo) وبحث وتظليل داخل الجدول.
- إضافة وحذف الصفوف والأعمدة، وإدراج صف أعلى أو أسفل أي صف.
- إدارة أوراق متعددة (إضافة، إعادة تسمية، حذف، دمج كل الأوراق في ورقة واحدة، وتبديل اتجاه RTL/LTR لكل ورقة).
- **طريقتان لدمج الصور المتعددة:**
  - **ورقة واحدة متصلة** (تجميع صفوف كل الصور مع تخطي العناوين المكررة).
  - **ورقة مستقلة لكل صورة** (تبويبات متعددة داخل نفس ملف Excel).
- **ملفات `.xlsx` حقيقية (OOXML) بدون مكتبات ثقيلة:**
  - صف عناوين ملوّن باللون الزمردي (`#0F766E`) بخط أبيض عريض وحدود خفيفة.
  - تلوين متناوب للصفوف (Zebra striping) وتجميد صف العناوين في الأعلى.
  - ضبط تلقائي لعرض الأعمدة (مع مراعاة عرض الحروف العربية).
  - دعم اتجاه الورقة من اليمين إلى اليسار (`rightToLeft="1"`).
  - اكتشاف تلقائي للأرقام (بما فيها الأرقام العربية الهندية `٠–٩`) لتعمل معادلات Excel مباشرة، مع الحفاظ على الأرقام التي تبدأ بصفر كـ نصوص (مثل أرقام الهواتف).
- خيارات فورية بعد التصدير: **مشاركة** (واتساب، Google Drive، البريد...)، **حفظ في التنزيلات** (`Downloads/TableScan`)، أو **فتح بـ Excel**.

### الأرشيف والواجهة والإعدادات
- **أرشيف محلي (SQLite):** حفظ الجداول تلقائياً مع صور مصغّرة، التاريخ، عدد الأوراق والصفوف، وشارة المحرك المستخدم، مع البحث والنسخ والمشاركة السريعة والحذف.
- **تعدد لغات الواجهة:** تبديل فوري بين **العربية (RTL)**، **الفرنسية (LTR)**، و**الإنجليزية (LTR)** دون إعادة تشغيل التطبيق.
- **المظهر:** تلقائي حسب النظام / فاتح / داكن.

---

## تفعيل وضع Gemini AI (اختياري)

1. افتح تبويب **الإعدادات** داخل التطبيق.
2. تحت قسم **Gemini AI (عبر الإنترنت)**، أدخل مفتاح API الخاص بك (يبدأ عادة بـ `AIza...`).
3. اختر النموذج المناسب (`gemini-helium` افتراضياً).
4. اضغط **اختبار الاتصال** للتأكد من عمل المفتاح.

> **الخصوصية والأمان:** يُحفظ مفتاح Gemini API مشفّراً محلياً على جهازك فقط باستخدام `EncryptedSharedPreferences` (`AES-256`)، ولا يُرسل لأي جهة سوى Google Gemini API مع ضبط `store: false` في الطلبات.

---

## هيكل المشروع

```text
TableScan/
├── app/src/main/
│   ├── AndroidManifest.xml
│   ├── assets/tessdata/          # ara.traineddata, fra.traineddata, eng.traineddata
│   ├── res/                      # الأيقونات، الألوان، file_paths.xml
│   └── java/com/tablescan/ocr/
│       ├── MainActivity.kt       # نقطة الدخول، التنقل، الكاميرا/المعرض، المشاركة
│       ├── data/                 # Models, SettingsRepository, ArchiveRepository (SQLite)
│       ├── ocr/                  # TesseractOcrEngine, GeminiOcrEngine, HybridOcrManager
│       ├── image/                # ImageProcessor (EXIF، قص، تدوير، فلاتر Otsu)
│       ├── excel/                # ExcelExporter (مولّد OOXML .xlsx مخصص)
│       ├── i18n/                 # AppStrings (AR / FR / EN)
│       └── ui/
│           ├── MainViewModel.kt
│           ├── theme/Theme.kt
│           ├── components/CommonComponents.kt
│           └── screens/          # ScanHome, ImageEditor, TableEditor, Archive, Settings
├── build.gradle.kts
├── settings.gradle.kts
└── gradle.properties
```

---

## التقنيات والمكتبات

- **اللغة والواجهة:** Kotlin `2.0.21` · Jetpack Compose (`BOM 2024.12.01`) · Material 3
- **OCR المحلي:** `com.github.adaptech-cz.Tesseract4Android:tesseract4android:4.8.0` (`tessdata_fast`: `ara`, `fra`, `eng`)
- **OCR السحابي:** Gemini Interactions API (`POST /v1/interactions`) عبر `HttpURLConnection` ومخطط JSON صارم
- **التخزين والأمان:** SQLite (`SQLiteOpenHelper`) · `EncryptedSharedPreferences` (`androidx.security:security-crypto`)
- **الصور:** `androidx.exifinterface:exifinterface:1.3.7` · معالجة Bitmap مخصصة
- **التصدير:** مولّد OOXML `.xlsx` مكتوب بالكامل بـ Kotlin باستخدام `ZipOutputStream`
- **البناء:** Android Gradle Plugin `8.6.1` · Gradle `8.8` · JDK `17` / `21`

---

## البناء من المصدر (Build from Source)

### المتطلبات
- JDK 17 أو أحدث
- Android SDK (API 35 و Build-Tools 35.0.0)
- Gradle 8.8 (أو Android Studio)

### الخطوات
```bash
git clone https://github.com/zeocore07/TableScan.git
cd TableScan
```

تأكد من وجود ملف `local.properties` يشير إلى مسار Android SDK على جهازك:
```properties
sdk.dir=/path/to/Android/Sdk
```

ثم شغّل أمر البناء:
```bash
gradle assembleRelease
```

سيظهر ملف الـ APK الناتج في:
```text
app/build/outputs/apk/release/app-release.apk
```

---

## الصلاحيات المستخدمة

| الصلاحية | السبب |
| --- | --- |
| `CAMERA` | التقاط صور الجداول مباشرة من التطبيق |
| `INTERNET` & `ACCESS_NETWORK_STATE` | الاتصال بـ Gemini AI والتحقق من توفر الإنترنت في الوضع الهجين |
| `WRITE_EXTERNAL_STORAGE` (حتى Android 9 فقط) | حفظ ملفات Excel داخل مجلد `Downloads/TableScan` |

---

## نصائح لأفضل دقة

- صوّر الجدول بإضاءة متوازنة وبشكل مباشر من الأعلى لتجنب الظلال والميلان.
- استخدم أداة **القص** لعزل حدود الجدول وجرّب فلتر **محسّن** أو **أبيض وأسود** قبل المسح المحلي.
- للجداول المعقدة أو المختلطة (عربي/فرنسي/إنجليزي)، يوصى بتفعيل وضع **Gemini AI** أو **الهجين**.

---

## English Summary

**TableScan (ماسح الجداول)** is a native Android app (Kotlin + Jetpack Compose + Material 3) that converts photos of printed tables into styled **Excel (`.xlsx`)** workbooks.

- **Hybrid OCR:** Bundled offline **Tesseract4Android 4.8.0** (`ara`, `fra`, `eng` from `tessdata_fast`) with bounding-box table reconstruction, plus optional online **Gemini AI** (`POST /v1/interactions`, default `gemini-helium`, API key stored encrypted locally with `EncryptedSharedPreferences`).
- **Capture & Preprocess:** Camera + multi-image gallery import, EXIF orientation fix, interactive corner crop, rotation, and Original / Enhanced / Grayscale / Otsu B&W filters.
- **Interactive Editor & OOXML Export:** Cell/header editing, row/column CRUD, undo/redo, search, multi-sheet tabs, single-sheet or per-image-sheet merging, RTL support, styled emerald headers, borders, zebra rows, auto column widths, frozen header row, Arabic-Indic & Latin numeric detection, Share / Save to Downloads / Open.
- **Direct APK Download (v1.0.0, Android 7.0–15):** [TableScan-v1.0.0.apk](https://raw.githubusercontent.com/zeocore07/TableScan/apk-release/TableScan-v1.0.0.apk)
