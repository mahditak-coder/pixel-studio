# TEST_REPORT — Pixel Studio 1.0.2

تاریخ: 2026-12-22 (محیط لینوکس، بدون دستگاه اندروید و بدون کلید API واقعی).

## محیط

ابزارها در `$HOME` نصب شده‌اند:
- JDK 17 (Eclipse Temurin) در `$HOME/toolchain/jdk`
- Gradle 8.9 در `$HOME/toolchain/gradle`
- Android SDK cmdline-tools، `platforms;android-35`، `build-tools;35.0.0`، `platform-tools` در `$HOME/Android/Sdk`
- Node.js v24.22.1 (برای تست اسکریپت زیرنویس تزریقی)

## تست‌های JVM

فرمان:

```bash
cd pixel-studio
export JAVA_HOME=$HOME/toolchain/jdk
export ANDROID_HOME=$HOME/Android/Sdk
$HOME/toolchain/gradle/gradle-8.9/bin/gradle testDebugUnitTest assembleDebug assembleRelease --no-daemon
```

نتیجه نهایی: **BUILD SUCCESSFUL** و **۱۰۹ تست، ۰ خطا، ۰ رد شده** (`app/build/test-results/testDebugUnitTest/*.xml`).

| کلاس تست | تعداد | نتیجه | چه چیزی را پوشش می‌دهد |
|---|---|---|---|
| `PromptBuilderTest` | 5 | PASS | رزولوشن منطقی هر نسبت، قرارداد زمان + قرارداد روایت در پرامپت، پرامپت کاربر/تعمیر، اندازه خروجی |
| `ContractValidatorTest` | 27 | PASS | HTML معتبر، نبود canvas/seek/duration، خروجی خالی، URL شبکه‌ای، `Math.random`، `Date.now`، `performance.now`، `fetch`، namespace مجاز، استخراج HTML، اعتبار نمونه `samples/sample-volcano.html`، و اعتبارسنجی کامل `__narration` |
| `LlmClientTest` (MockWebServer) | 12 | PASS | Gemini success و هدر `x-goog-api-key`، OpenAI-compatible و هدر Authorization، هدرهای OpenRouter، خطای ۴۲۹/۴۰۱/۵۰۳، خطای شبکه، کلید خالی، تست اتصال، پاسخ خالی، چند part |
| `ProjectOpsTest` (جدید) | 13 | PASS | **تاریخچه کد**: افزودن نسخه قبلی در `setHtml`، عدم افزودن برای کد یکسان، آرشیو‌نشدن کد خالی، سقف ۱۰ نسخه با جدیدترین اول؛ **برگشت**: جابه‌جایی کد فعلی با نسخه انتخابی، ایندکس نامعتبر، برگشت دوباره به نسخه بعدی؛ **تغییر نام**: trim و رد خالی و سقف ۶۰ کاراکتر؛ **کپی پروژه**: شناسه نو، «(کپی)» در نام، تاریخچه/خروجی پاک؛ **چیپ‌ها**: نگاشت دو چیپ روایت/زیرنویس به سه حالت؛ **ثبت خروجی**: نام/زمان/`hasExport`؛ **جست‌وجو**: نام و موضوع، خالی، ناموجود، لاتین بی‌توجه به بزرگی/کوچکی؛ اعتبار فهرست موضوع‌های پیشنهادی |
| `ProjectStoreTest` | 6 | PASS | ذخیره و بازیابی بین نمونه‌های جدید، به‌روزرسانی بدون تکرار، حذف، ۲۵۰ پروژه، ذخیره تنظیمات روایت/صدا/سرعت، فایل خراب بدون کرش |
| `TimebaseAndNamingAndYuvTest` | 13 | PASS | تعداد فریم، PTS، زمان seek، درصد پیشرفت، نام فایل، عنوان، تبدیل YUV، اندازه‌ها، VideoSpec |
| `NarrationTimingAndSrtTest` | 16 | PASS | تقسیم نسبی کلمات، `onRangeStart`، مدت واقعی WAV، هم‌پوشانی سبک، برش در پایان ویدیو، حذف جمله‌های نامعتبر، تخمین، قالب و ساخت SRT، نام فایل `.srt` |
| `WavAndPcmMixerTest` | 11 | PASS | خواندن WAV PCM 16-bit، استریو به مونو، رد داده نامعتبر، Resample، چیدن PCM همگام، برش، جمع/Clamp، خروجی little-endian |
| `SubtitleOverlayTest` | 6 | PASS | cueها، اتصال به `__seek`، سبک پیکسلی/RTL/دو خط، فیلتر cue خالی، Escaping امن، مارکرهای قالب |

تست‌هایی که اجرا **نشدند**:
- تست روی دستگاه/امولاتور و تست Compose UI اجرا نشد؛ دستگاه اندروید در دسترس نبود.
- هیچ تستی با API واقعی اجرا نشد؛ فقط MockWebServer.
- کدک H.264، کدک AAC، `Mp4Muxer`، MediaStore، WebView rendering، `TextToSpeech`، Intentهای اشتراک/باز کردن و `EncryptedSharedPreferences` تست JVM ندارند و روی دستگاه نیاز به بررسی دارند (در `HANDOFF.md`).

## تست Node اسکریپت زیرنویس تزریقی

فرمان:

```bash
cd pixel-studio
node tools/test_subtitle_overlay.mjs
```

نتیجه: **ALL OVERLAY CHECKS PASSED** (۲۶ بررسی PASS، exit code 0). اسکریپت از `Subtitles.kt` استخراج و با DOM/window ساختگی در Node اجرا شد.

## ساخت APK

- `assembleDebug`: موفق
- `assembleRelease`: موفق (با `lint.checkReleaseBuilds = false` چون اجرای lint در این VM حافظه‌کم آورد و بیلد را قطع کرد)

| فایل | اندازه (بایت) | SHA-256 |
|---|---|---|
| `dist/PixelStudio-v1.0.2-debug.apk` | 27,192,887 | `3bae0044e45d29f11c1024381bf11d11b54b70766395349177a523b7e87ebaa5` |
| `dist/PixelStudio-v1.0.2-release-debugsigned.apk` | 22,081,041 | `6e365f6ff344cc9d1508fe1d26cbd5ea74a2773fa28aa728a11fad1dff5bedf5` |

فایل‌های نسخه‌های ۱.۰.۱ و ۱.۰.۰ در `dist/` دست‌نخورده باقی مانده‌اند.

apksigner (`build-tools/35.0.0/apksigner verify --verbose --print-certs`):
- debug: `Verifies`، v2 = true؛ certificate DN: `C=US, O=Android, CN=Android Debug`؛ SHA-256 گواهی: `10131d0f19be7c514c067d7fca8c9f7117fdcd73f94fbce358338a962b516366`؛ SHA-256 کلید عمومی: `6f0a7ad644cec3be81fd286b51428bdcd840348d72853ea3554a983b1a0b8026`
- release-debugsigned: `Verifies`، v2 = true؛ certificate DN: `CN=Pixel Studio Debug, O=PixelStudio, C=IR`؛ SHA-256 گواهی: `ecee22deceb918ef0c30767af741007603b90d99f8912b3b2ae02f5cc094f9b6`؛ SHA-256 کلید عمومی: `fa0b9c38cb7e7354701c31951581baef2f428ccefda2eceb45c3c90bc4f3bb97`

aapt2 (`aapt2 dump badging`) برای هر دو:
- `package: name='ir.pixelstudio.app' versionCode='3' versionName='1.0.2' compileSdkVersion='35'`
- `minSdkVersion:'29'`, `targetSdkVersion:'35'`
- `uses-permission: name='android.permission.INTERNET'`
- `uses-permission: name='ir.pixelstudio.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'` (مجوز داخلی خودکار کتابخانه‌ها؛ مجوز جدیدی اضافه نشده)
- `application-label:'Pixel Studio'`

## نمونه MP4 دسکتاپ

- `samples/sample-volcano.mp4` (۶۷,۹۳۷ بایت، SHA-256 `d973780bb5cf8566a6f885663f1daf271d0562ea0091c9219ee23bf25d0582fb`) از نسخه قبل بدون تغییر؛ بی‌صدا و خروجی خود اپ نیست.
- `samples/sample-volcano.html` با `window.__narration` و توسط تست JVM اعتبارسنجی می‌شود.

## تأییدنشده‌ها

- کل رابط جدید روی گوشی: NavBar، صفحه خانه و کارت‌ها، ورودی پایین و شیت‌ها، منوی سه‌نقطه، دیالوگ‌ها، جست‌وجو، صفحه پروژه، سگمنت، چیپ‌ها، شیت صدا، شیت تاریخچه، دکمه اصلی چندحالته، RTL و لمس ۴۸dp، دارک/لایت.
- رندر واقعی فریم‌ها از WebView با `View.draw(Canvas)` و زیرنویس سوخته در فریم‌های ضبط‌شده.
- `TextToSpeech`، صدای `fa-IR`، `synthesizeToFile`، `onRangeStart`، `setSpeechRate`، پخش نمونه.
- `MediaCodec` (ویدیو و AAC)، `Mp4Muxer.merge`، هم‌زمانی صدا و تصویر، fallback بی‌صدا.
- MediaStore برای MP4 و SRT؛ Intentهای اشتراک‌گذاری، باز کردن ویدیو و باز کردن پوشه `Movies/PixelStudio`.
- ذخیره خودکار ویرایش کد و تنظیمات، بازیابی پس از force stop، ذخیره کلید با Keystore.
- تست واقعی اتصال به ارائه‌دهنده‌ها و کیفیت کد و روایت تولیدی مدل‌ها.
- پروژه قبلی AI Video Studio در این پوشه نبود؛ فایل‌های آن خوانده یا تغییر داده نشد. هیچ push به GitHub انجام نشد.
