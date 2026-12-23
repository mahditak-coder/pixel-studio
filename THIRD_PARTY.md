# Pixel Studio — Third-party dependencies and licenses

این فایل وابستگی‌ها و مجوزهای Pixel Studio نسخه ۲.۱.۰ را ثبت می‌کند.
اپ ممکن است فروخته شود، پس مجوز کد، مدل و فونت جداگانه بررسی شده است.
در نسخه ۲.۱.۰ هیچ موتور گفتار، مدل صوت یا کتابخانه TTS در اپ نیست.

## Bundled dependencies

### Vazirmatn (فونت)
- URL: https://github.com/rastikerdar/vazirmatn
- Version: v33.003 (release assets `vazirmatn-regular.ttf`, `vazirmatn-bold.ttf`)
- License: SIL Open Font License 1.1 (OFL-1.1) — commercial use, embedding and modification allowed.
- Bundled files:
  - `app/src/main/res/font/vazirmatn_regular.ttf` و `app/src/main/res/font/vazirmatn_bold.ttf` (فونت رابط Compose)
  - `app/src/main/assets/fonts/vazirmatn_regular.ttf` (122,752 bytes) و `app/src/main/assets/fonts/vazirmatn_bold.ttf` (123,036 bytes) — برای تزریق به WebView و زیرنویس سوخته به صورت `@font-face` داخلی
- APK impact: about +0.5 MB in total for both locations and both weights.
- Why: Persian UI and burned subtitles.
- Note: فایل متن مجوز OFL در APK نیست (`assets/licenses/` وجود ندارد). هنگام توزیع تجاری نسخه کپی مجوز OFL-1.1 و اعلان حق نشر Vazirmatn باید همراه باشد.
- Font check: cmap has 811 entries, 142 Arabic/Persian code points (U+0600..U+06FF), with GSUB/GPOS for joining.

## Removed in v2.1.0 (not bundled anymore)
- `Noqte` فونت پیکسلی فارسی (OFL-1.1): فایل‌های `noqte.ttf` و `noqte.woff2` حذف شدند.
- `sherpa-onnx` 2.0.4 AAR (Apache-2.0) و `ONNX Runtime` (MIT) داخل آن: AAR در `app/libs/sherpa-onnx-2.0.4.aar` حذف شد.
- مدل صوت عصبی فارسی `vits-piper-fa_IR-amir-medium` (CC0): پوشه `app/src/main/assets/tts/` حذف شد.
- هیچ کد یا داده جایگزینی از این پروژه‌ها در اپ نمانده است.

## Evaluated but NOT bundled

### espeak-ng (phonemizer behind Piper)
- URL: https://github.com/espeak-ng/espeak-ng
- License: GPL-3.0
- Why not bundled: GPL-3 is incompatible with a closed commercial app. Never bundle.

### Persian Piper / VITS voices
- URL: https://github.com/rhasspy/piper
- License: mixed (CC BY-SA 4.0, non-commercial, research-only in different voices).
- Why not bundled: share-alike and non-commercial terms conflict with selling the app; also not needed since v2.1.0 has no speech.

## Evaluated, used as reference only

### KilledByAPixel/ZzFX
- URL: https://github.com/KilledByAPixel/ZzFX
- Version checked: current `main` (MIT)
- License: MIT (permits commercial use)
- APK impact: 0 (not bundled)
- Why: studied for sound-effect design. The app ships its own deterministic Kotlin generator (`MusicSfx.kt`) for chiptune music and SFX (`start`, `scene`, `end`), so exported audio needs no JS runtime or web audio.

### androidx/media (Media3 Transformer)
- URL: https://developer.android.com/media/media3
- Version checked: 1.4.x
- License: Apache-2.0
- APK impact if adopted: +3 MB to +8 MB
- Why: evaluated for the video pipeline. The current pipeline keeps `MediaCodec` + `MediaMuxer` + `MediaExtractor` to stay small and to allow frame-by-frame capture from a WebView. Media3 Transformer is a candidate for a later refactor if encoding speed becomes a problem.

## System libraries (not third-party code)
- AndroidX (core, appcompat, activity, lifecycle, compose, material3), Kotlin stdlib, coroutines, kotlinx.serialization, OkHttp, EncryptedSharedPreferences.
- Licenses: Apache-2.0 (AndroidX, OkHttp, Kotlin). These are declared by Gradle and are not duplicated here.

## License check summary
- Bundled fonts: Vazirmatn, OFL-1.1 — commercial use and embedding allowed.
- Bundled TTS runtime, ONNX Runtime, voice model and pixel font: none (all removed in v2.1.0).
- No GPL or non-commercial parts are bundled.
- `ZzFX` and `Media3` are reference/evaluation only and add 0 bytes to the APK.
