# Changelog

## v2.1.0 (branch `feature/pixel-studio-2.1.0-no-tts-motion-graphics`)

### حذف گفتار و TTS
- موتور صوت عصبی فارسی (sherpa-onnx AAR، ONNX Runtime، مدل `vits-piper-fa_IR-amir-medium`)، فایل‌های `NarrationEngines`، `NarrationMeasurer`، `NeuralTtsEngine`، `TtsEngine`، `NeuralVoiceModel`، `PersianG2p`، `Narration`، `NarrationTiming`، `PcmMixer`، `WavPcm` و تست‌ها و نمونه‌های مربوطه حذف شدند.
- فونت `Noqte` (`noqte.ttf` و `noqte.woff2`) حذف شد.
- `TextToSpeech`، پخش WAV (`PreviewAudioPlayer.playWav`) و پرس‌وجوی `TTS_SERVICE` در منیفست حذف شدند.
- زیرنویس دیگر به گفتار وابسته نیست: متن از سناریو می‌آید و زمان‌بندی از مدت صحنه‌ها ساخته می‌شود.
- فونت وزیرمتن (Vazirmatn) در `app/src/main/assets/fonts/` قرار گرفت تا زیرنویس سوخته بدون فونت اضافه کار کند.

### افزودن موتور موشن‌گرافیک
- `MotionGraphicsEngine.kt` با آبجکت جهانی `window.PS`: `PS.init`، پالت‌های `ember/ocean/forest/violet/sunset/mono`، پس‌زمینه‌های `gradient/dark/orbs/grid/dots/waves/aurora/solid`، تبدیل ابتدایی‌ها، نمودارها، دوربین، ذرات، انتقال و لایه‌بندی. مرز کد تزریقی: `// <motion-engine-js>` و `// </motion-engine-js>`.
- `VideoStyle.kt` با دو سبک `pixel_art` («پیکسل آرت») و `motion_graphics` («موشن گرافیک»).
- `ContractValidator` موتور مناسب هر سبک را بررسی می‌کند (`window.PX` برای پیکسل‌آرت و `window.PS` برای موشن‌گرافیک).
- `render/SceneRenderer.kt` برای رندر یکپارچه صحنه‌ها.

### زیرنویس تازه
- `Subtitles.kt`: ۴ سبک `bar` («نوار مشکی»)، `bold` («درشت با حاشیه»)، `minimal` («مینیمال»)، `accent` («زمینه رنگی»)؛ ۳ اندازه `sm/md/lg`؛ ۳ جایگاه `top/center/bottom`؛ شفافیت زمینه (پیش‌فرض `0.55`)؛ هایلایت کلمه‌به‌کلمه؛ ناحیه امن برای هر نسبت تصویر؛ فاصله محو شدن `0.18` ثانیه؛ کلاس‌های `ps-style-*`، `ps-size-*`، `ps-pos-*` و `ps-long` برای متن‌های بلند؛ خروجی `.srt` راست‌به‌چپ.
- مقدار قدیمی سبک `pixel` به `bar` نگاشت می‌شود.

### میکسر مستقل موسیقی و افکت صوتی
- `MusicSfx.kt`: `MusicSfx.renderMusic` (چیپ‌تون برای پیکسل‌آرت و موسیقی نرم برای موشن‌گرافیک)، `MusicSfx.renderSfx` (افکت‌های `start`، `scene`، `end`)، `AudioProduction.mix` (میکس با محدودکننده نرم و نرمال‌سازی بلندی صدا به `−14 LUFS` با `Loudness.normalize`)، `AudioMixdown.build` (ساخت کل صدای نهایی مونو ۴۴٬۱۰۰ هرتز).
- موسیقی و افکت صوتی جداگانه روشن/خاموش می‌شوند و حجم موسیقی قابل تنظیم است.
- کدگذاری AAC با `AudioPcmEncoder` (۱۲۸ کیلوبیت بر ثانیه) و ادغام با ویدیو با `Mp4Muxer`؛ در صورت خطا ویدیو بی‌صدا ساخته می‌شود و هشدار نمایش داده می‌شود.

### جریان ۷ گامی تازه
- `ConversationStep` با ۷ مقدار: `style` («سبک»)، `script` («سناریو»)، `animation` («انیمیشن»)، `preview` («بازبینی انیمیشن»)، `settings` («زیرنویس و صدا»)، `final_preview` («پیش‌نمایش نهایی»)، `done` («خروجی»). مرحله اول (موضوع، مدت، نسبت) در صفحه خانه و در دیالوگ «مدت و نسبت ویدیوی تازه» است.
- `ConversationFlow.kt` برای محاسبه گام جاری و برچسب «گام N از 7».
- صفحه ویرایش (`EditorScreen.kt`) بازنویسی شد: انتخاب سبک، سناریو با «تأیید سناریو»، ساخت/بازبینی انیمیشن با «تأیید انیمیشن» و «ساخت دوباره انیمیشن»، تنظیمات «زیرنویس و صدا»، «پیش‌نمایش نهایی» و «ساخت خروجی MP4» و کارت «ویدیو آماده شد».

### مهاجرت پروژه‌های قدیمی
- `ProjectMigration.CURRENT_VERSION = 3`:
  - حذف `narrationMode`، `voiceName`، `speechRate`، `sampleApproved`، `framesApproved`، `sampleAudioPath`، `fullAudioPath`، `framePaths`.
  - انتقال `scenes[].narration` به `scenes[].subtitle`.
  - پیش‌فرض زیرنویس/موسیقی/افکت برای حالت قدیمی: `both` → زیرنویس، موسیقی و افکت روشن؛ `narration` → زیرنویس خاموش، موسیقی و افکت روشن؛ `silent` → هر سه خاموش. مقدارهای ذخیره‌شده موجود حفظ می‌شوند.
  - زمان‌بندی گفتار قدیمی حذف و زمان‌بندی زیرنویس از سناریو بازسازی می‌شود.
  - اگر سبک انیمیشن ذخیره نشده باشد `pixel_art` و اگر سبک زیرنویس `pixel` باشد `bar` در نظر گرفته می‌شود؛ مقدار گام مکالمه به گام جدید نگاشت می‌شود.
- `ProjectOps.kt` قواعد ویرایش خالص سناریو، زیرنویس، موسیقی و افکت صوتی را دارد.

### تست‌ها و خروجی
- تست‌های TTS حذف و تست‌های تازه اضافه شدند: `SubtitleTimingAndSrtTest.kt`، `VideoStyleAndEngineTest.kt` و `tools/test_motion_engine.mjs`. تست‌های `ConversationFlowTest`، `ProjectStoreTest`، `ProjectOpsTest`، `SubtitleOverlayTest`، `PromptBuilderTest` و `ContractValidatorTest` برای جریان و زیرنویس و دو موتور به‌روزرسانی شدند.
- نتیجه آخرین اجرا: ۲۰۷ تست JVM، ۰ شکست، ۰ خطا، ۰ رد شده؛ سه اسکریپت Node موفق: موتور پیکسلی (۴۳ بررسی)، زیرنویس (۵۲ بررسی)، موتور موشن‌گرافیک (۷۲ بررسی).
- اندازه APK:
  - دیباگ: `27,916,472` بایت در برابر `239,446,636` بایت نسخه ۲.۰.۱ (کاهش ۸۸٫۳٪)
  - ریلیز: `22,698,280` بایت در برابر `234,217,665` بایت نسخه ۲.۰.۱ (کاهش ۹۰٫۳٪)
- APKها در GitHub Release با برچسب `v2.1.0` و در پوشه `dist/` قرار دارند؛ در تاریخچه گیت کامیت نشده‌اند.
- جزئیات کامل در `TEST_REPORT.md` آمده است.

### نبود تأیید روی دستگاه
- دستگاه اندروید واقعی یا شبیه‌ساز در این محیط نبود؛ رندر WebView، MediaCodec/MediaMuxer، MediaStore، پخش صدا، ذخیره `.srt`، شکل‌دهی متن فارسی و اشتراک‌گذاری ویدیو روی گوشی **NOT TESTED / BLOCKED** هستند.

## v2.0.0 (branch `v2`)

### Phase 0 — Build
- Release signing now falls back to debug signing when `keystore/` is missing; the local old key is still used when present so v1.0.2 installs can upgrade.
- GitHub Actions workflow runs unit tests, lint and APK build on every push.

### Phase 1 — Critical bugs
- Manifest `<queries>` for `android.intent.action.TTS_SERVICE` (removed in v2.1.0).
- LLM client: no hardcoded temperature; `max_tokens` vs `max_completion_tokens` with one retry; GitHub Models removed; dead `gemini-2.0-*` defaults replaced with `gemini-2.5-flash`; live model list; streaming; longer timeouts; `finish_reason` truncation detection; configurable output limit.
- Up to 3 automatic repair rounds using `repairPrompt`; generated code is never discarded.
- The app owns the clock: the page `requestAnimationFrame` loop is disabled in preview and export.
- Renderer surfaces JS errors from `__seek`, has timeouts, detects blank/stale frames, waits for real paint, validates `window.__duration` against the project duration.
- Narration scheduler: no overlap, no cut-off, fit check against video duration, word timings (removed in v2.1.0).
- Export and generation survive navigation and background: application scope and a foreground service with progress and cancel.
- Code history coalescing; project store writes off the main thread.

### Phase 2 — Production pipeline
- Structured script stage (scenes, narration, visual brief, claims with confidence), user review/edit, per-scene regenerate, uncertain claims flagged.
- TTS measurement stage: real WAV durations and word timings before animation generation; animation prompt uses measured timings (removed in v2.1.0).
- Narration editor, preview with audio, preview uses the same renderer, overlay and scaling as export.
- Prompt no longer asks the model to draw Persian text with a hand-made bitmap font.
- Tested pixel engine (`PixelEngine.kt`) with sprites, palettes, backgrounds, particles, transitions and camera.

### Phase 3 — Audio, subtitles, video
- Persian text normalization (digits, units, ZWNJ) and pronunciation dictionary.
- Offline neural Persian voice evaluated but not bundled; see `THIRD_PARTY.md` (removed in v2.1.0).
- Original chiptune music and SFX, ducking, loudness target about -14 LUFS.
- Word-by-word highlighted subtitles with no letter-spacing, RTL, safe areas, styles and SRT.
- 1080x1920 / 1920x1080 / 1080x1080, integer nearest-neighbor scaling, color metadata, faster encoding.
- Cover image, title, description, hashtags.
- Save/import/export projects as a SAF JSON bundle.
- Bundled fonts: Vazirmatn and Noqte (both OFL-1.1) — Noqte removed in v2.1.0.

## v1.0.2
- Last release on `main`. See `TEST_REPORT.md` and `HANDOFF.md`.
