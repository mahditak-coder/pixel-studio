# Pixel Studio — Third-party dependencies and licenses

This file records the open-source projects evaluated for Pixel Studio v2.
The app may be sold, so code, model, voice and font licenses were checked separately.
Anything not bundled is listed with the reason and the user approval needed.

## Bundled dependencies

### Vazirmatn
- URL: https://github.com/rastikerdar/vazirmatn
- Version: v33.003 (release assets `vazirmatn-regular.ttf`, `vazirmatn-bold.ttf`)
- License: SIL Open Font License 1.1 (OFL-1.1)
- Bundled files: `app/src/main/res/font/vazirmatn_regular.ttf` (120 KB), `app/src/main/res/font/vazirmatn_bold.ttf` (120 KB)
- APK impact: about +240 KB (both weights).
- Why: Persian UI and subtitle text. Allows embedding, commercial use and modification. No attribution required in the app; the OFL text is kept in `assets/licenses/`.
- Font check: cmap has 811 entries, 142 Arabic/Persian code points (U+0600..U+06FF), with GSUB/GPOS for joining.

### Noqte (Persian pixel font)
- URL: https://github.com/mehdisadeghi/Noqte
- Version: 0.1.0-beta4 (release assets `noqte.woff2`, `noqte.ttf`)
- License: SIL Open Font License 1.1 (OFL-1.1)
- Bundled files: `app/src/main/assets/noqte.woff2` (about 16 KB), `app/src/main/assets/noqte.ttf` (40 KB)
- APK impact: about +56 KB.
- Why: pixel-style subtitle option (`SubtitleStyle.PIXEL`), embedded as base64 `@font-face` so WebView and export use the same font.
- Font check: cmap has 427 entries, 86 Arabic/Persian code points, with GSUB/GPOS for joining. Rendering was checked with fontTools (no broken joins in the pixel style because no letter-spacing is applied).

### sherpa-onnx (offline TTS runtime)
- URL: https://github.com/k2-fsa/sherpa-onnx
- Version: 2.0.4 (Android AAR)
- License: Apache-2.0 (runtime code)
- Download URL: https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/sherpa-onnx-2.0.4.aar
- Bundled file: `app/libs/sherpa-onnx-2.0.4.aar` (58,117,176 bytes, SHA-256 `1a0408dd0b315e20c2f7a340476c56e5581e923f44e0dc38e9f7750640905efc`)
- Why an AAR file: k2-fsa publishes the Android runtime only as a GitHub release asset; there are no `com.k2fsa` artifacts on Maven Central. `app/build.gradle.kts` adds it with `implementation(files("libs/sherpa-onnx-2.0.4.aar"))`.
- Contents: Java API in `classes.jar` (`com.k2fsa.sherpa.onnx.OfflineTts`, `OfflineTtsConfig`, `OfflineTtsModelConfig`, `OfflineTtsVitsModelConfig`) and native libraries for 4 ABIs: `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64` (`libonnxruntime.so`, `libsherpa-onnx-c-api.so`, `libsherpa-onnx-cxx-api.so`, `libsherpa-onnx-jni.so`). ONNX Runtime is included inside the AAR (MIT).
- APK impact, measured on this branch: debug 27,818,384 -> 177,024,926 bytes (+149,206,542); release 22,589,353 -> 171,047,381 bytes (+148,458,028). Native libraries are stored uncompressed by the default Android packaging.
- Build check: `./gradlew assembleDebug assembleRelease` passes with the AAR; `SherpaOnnxDependencyTest` checks that the `OfflineTts` classes are on the classpath.
- Why: offline neural Persian TTS runtime for the bundled voice model below. The app uses the bundled neural voice for the default voice when it is available, and keeps Android system TTS (`fa-IR`) as fallback.
- Status: runtime and voice model are compiled into the APK; running them on a device is UNVERIFIED (no device or emulator in this environment).

### ONNX Runtime (inside the sherpa-onnx AAR)
- URL: https://github.com/microsoft/onnxruntime
- Version: 1.28.2 (version string in `libonnxruntime.so`)
- License: MIT
- Bundled files: `libonnxruntime.so` for `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64` inside `app/libs/sherpa-onnx-2.0.4.aar`. The AAR has no separate `onnxruntime` Java classes; sherpa-onnx calls it through its native JNI libraries.
- APK impact: included in the sizes above; `libonnxruntime.so` is 89,681,420 bytes uncompressed across the four ABIs.
- Why: the inference engine used by sherpa-onnx. It is shipped only as part of the official AAR.

### Persian voice model: vits-piper-fa_IR-amir-medium
- URL: https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-fa_IR-amir-medium.tar.bz2 (also in rhasspy/piper-voices at `fa/fa_IR/amir/medium/`)
- Version checked: `vits-piper-fa_IR-amir-medium`, 22,050 Hz, 1 speaker, medium quality
- License: CC0 — the `MODEL_CARD` in the archive states `License: CC0` for the dataset (https://datacula.com/tts-databases). The model card notes that the voice is fine-tuned from an English base model. Commercial use is allowed.
- Bundled files:
  - `app/src/main/assets/tts/fa_IR-amir-medium/fa_IR-amir-medium.onnx` — 63,152,970 bytes, SHA-256 `ec6cf5d89067fcf72c410206d42b83ebaf95ee8219ecd169c85c6868a2ab977c`
  - `app/src/main/assets/tts/fa_IR-amir-medium/tokens.txt` — 940 bytes (157 tokens), SHA-256 `ef3a7e4a8d1af0c9d4dc45aaae1a6242ebe24a7ed6f3d025a49eb29682784c6d`
  - `app/src/main/assets/tts/fa_IR-amir-medium/fa_IR-amir-medium.onnx.json` — 4,958 bytes, SHA-256 `75f918a3bf0f57a9179abe725af529f2a5c79d6c899e2a84aec76c685d5dfb9a` (kept for reference; not read by sherpa-onnx at runtime)
- Delivery decision: the model is bundled inside the APK as Android assets and read directly by sherpa-onnx with `AssetManager` (`OfflineTts(assetManager, config)` -> `AAsset_getBuffer`). No download, no network and no extra copy on the device are needed. `app/build.gradle.kts` sets `androidResources { noCompress += listOf("onnx", "txt") }` because `AAsset_getBuffer` only works for uncompressed assets.
- APK check (measured with `unzip -lv`): `assets/tts/fa_IR-amir-medium/fa_IR-amir-medium.onnx` is `Stored` (63,152,970 bytes) and `tokens.txt` is `Stored` (940 bytes) in both the debug and the release APK; `fa_IR-amir-medium.onnx.json` is deflated (1,171 bytes debug, 1,080 bytes release).
- APK impact, measured on this branch: debug 177,024,926 -> 239,464,784 bytes (+62,439,858); release 171,047,381 -> 234,235,665 bytes (+63,188,284). The extra release bytes are zipalign padding for the uncompressed `.onnx` asset.
- Availability check at runtime: `NeuralVoiceModel.isAvailable` opens both assets with `AssetManager.openFd` and compares their length with the recorded byte counts (63,152,970 and 940). If either check fails, the app falls back to Android system TTS for the default voice.
- `espeak-ng-data` from the upstream archive is NOT bundled: the app creates phonemes itself with the pure-Kotlin `PersianG2p` and passes Unicode codepoints in `GenerationConfig.phonemeCodepoints`, so the espeak-ng text frontend is never called.
- Why: offline neural Persian narration shipped with the app, including for users without a Persian Android TTS voice.
- Model details: `espeak.voice` = `fa`, `inference.noise_scale` = 0.667, `length_scale` = 1, `noise_w` = 0.8, `phoneme_type` = `espeak`, `num_symbols` = 256, `num_speakers` = 1.
- Why bundled without extra approval: CC0 license, no GPL or non-commercial parts, and offline operation was requested.

## Evaluated but NOT bundled

### Persian Piper / VITS voices
- URL: https://github.com/rhasspy/piper (and Persian voice repos such as `mohamadhasan/...` / community Persian VITS models)
- License: mixed. Some voices CC BY-SA 4.0 (share-alike), some have non-commercial or research-only terms.
- APK impact if bundled: +20 MB to +100 MB per voice.
- Why not bundled: share-alike and non-commercial terms conflict with selling the app. Needs per-voice license review and approval before bundling.
- Status: not bundled. Recorded here instead of bundled, as required.

### espeak-ng (phonemizer behind Piper)
- URL: https://github.com/espeak-ng/espeak-ng
- License: GPL-3.0
- Why not bundled: GPL-3 is incompatible with a closed commercial app. Never bundle. If a neural voice is approved later, use a non-GPL phonemizer or a pre-phonemized model.

## Evaluated, used as reference only

### KilledByAPixel/ZzFX
- URL: https://github.com/KilledByAPixel/ZzFX
- Version checked: current `main` (MIT)
- License: MIT (permits commercial use)
- APK impact: 0 (not bundled)
- Why: studied for sound-effect design. The app ships its own deterministic Kotlin generator (`MusicSfx.kt`) for chiptune music and SFX, so exported audio needs no JS runtime or web audio.

### androidx/media (Media3 Transformer)
- URL: https://developer.android.com/media/media3
- Version checked: 1.4.x
- License: Apache-2.0
- APK impact if adopted: +3 MB to +8 MB
- Why: evaluated for the video pipeline. The current pipeline keeps `MediaCodec` + `MediaMuxer` + `MediaExtractor` to stay small and to allow frame-by-frame capture from a WebView. Media3 Transformer is a candidate for a later refactor if encoding speed becomes a problem.

## System libraries (not third-party code)
- AndroidX (core, appcompat, activity, lifecycle, compose, material3), Kotlin stdlib, coroutines, kotlinx.serialization, OkHttp, EncryptedSharedPreferences.
- Licenses: Apache-2.0 (AndroidX, OkHttp) and Apache-2.0 (Kotlin). These are declared by Gradle and are not duplicated here.

## License check summary
- Bundled fonts: OFL-1.1, commercial use and embedding allowed. No GPL or non-commercial parts are bundled.
- Bundled runtime: sherpa-onnx 2.0.4 AAR (Apache-2.0, with ONNX Runtime MIT inside the AAR).
- Bundled voice model: `vits-piper-fa_IR-amir-medium` (CC0).
- No GPL-3 (espeak-ng) or non-commercial model parts are bundled. `espeak-ng-data` is not included.
