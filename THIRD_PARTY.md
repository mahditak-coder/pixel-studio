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

## Evaluated but NOT bundled (need user approval)

### sherpa-onnx (offline TTS runtime)
- URL: https://github.com/k2-fsa/sherpa-onnx
- Version checked: latest stable (2025.x series)
- License: Apache-2.0 (runtime code)
- APK impact if bundled: +15 MB or more for native libraries, plus model files.
- Why not bundled: the runtime license is fine, but Persian voice models are separate downloads with their own licenses and large sizes. Not bundled without explicit approval of the voice model license and acceptance of the download size.
- Status: UNVERIFIED on device. Android TTS (`fa-IR`) stays the default voice.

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
- No GPL-3 (espeak-ng) or non-commercial model parts are bundled.
- Neural voice and Piper models: require user approval before bundling.
