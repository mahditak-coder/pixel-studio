# Pixel Studio v2 — Progress

Branch: `v2`. Target version: `2.0.0` (versionCode 4). Base: `v1.0.2` on `main`.

## How to resume

1. Read this file and `git log --oneline -10` on branch `v2`.
2. Run tests: `JAVA_HOME=$HOME/toolchain/jdk ANDROID_HOME=$HOME/Android/Sdk $HOME/toolchain/gradle/gradle-8.9/bin/gradle testDebugUnitTest --no-daemon`
3. Run JS checks: `node tools/test_subtitle_overlay.mjs`, `node tools/test_pixel_engine.mjs`
4. Continue with the first unchecked item below and commit after each working step.

## Phase 0 — Build

- [x] Baseline tests run on v1.0.2 (109 JVM tests pass).
- [x] Clean clone builds: release signing falls back safely when `keystore/` is missing; local old key is still used when present.
- [x] GitHub Actions: unit tests, lint, APK build.

## Phase 1 — Critical bugs

- [x] Manifest `<queries>` for `android.intent.action.TTS_SERVICE`.
- [x] LLM client: no hardcoded temperature; `max_tokens` vs `max_completion_tokens` with one retry; no GitHub Models; live model list; streaming; longer timeouts; finish_reason truncation detection; configurable output limit.
- [x] Up to 3 automatic repair rounds with `repairPrompt`; generated code is never discarded.
- [x] App owns the clock: page `requestAnimationFrame` loop is disabled in preview and export.
- [x] Renderer surfaces JS errors from `__seek`, has timeouts, detects blank/stale frames, waits for real paint before capture.
- [x] Renderer validates `window.__duration` equals the project duration.
- [x] Narration scheduler: no overlap, no cut-off; fit check against video duration.
- [x] Export/generation survive navigation and background: application scope + foreground service with progress and cancel notification.
- [x] Code history coalescing; project store writes off the main thread.

## Phase 2 — Production pipeline

- [x] Script stage: LLM writes structured script JSON (scenes, narration, visual brief, claims with confidence); user reviews/edits; uncertain claims flagged.
- [x] Per-scene regenerate.
- [x] TTS measurement stage: real WAV durations + word timings before animation generation; animation prompt uses measured timings.
- [x] Narration editor; preview with audio; preview uses the same renderer/overlay/scaling as export.
- [x] Prompt stops asking the model to draw Persian text with a hand-made bitmap font.
- [x] Pixel engine (`assets/pixel-engine.js`): sprites, palettes, backgrounds, particles, transitions, camera; tested with Node.

## Persian G2P and neural TTS runtime

- [x] Pure-Kotlin Persian G2P limited to the tokens of `fa_IR-amir-medium.onnx` (`app/src/main/java/ir/pixelstudio/app/tts/PersianG2p.kt`).
  - Output alphabet: short vowels `a e o`, long vowels `ɑ i u`, consonants `p b t d k ɡ f v s z ʃ ʒ x h q1 tʃ dʒ m n l r j ʔ`, stress `ˈ`. No length mark `ː`.
  - `ق`/`غ` -> `q1`; `گ` -> `ɡ` (U+0261, token id 66); `ج` -> `dʒ`; `چ` -> `tʃ`; `ش` -> `ʃ`; `ژ` -> `ʒ`; `ع`/`ء` -> `ʔ`.
  - Word-final `ه` after a consonant -> `e`, otherwise `h`. Initial `ای` + more -> `i`; initial `ا` before a consonant -> short `a`; `خوا` -> `xɑ`.
  - Epenthetic `a` between two consecutive consonants when the second is not the last unit of the word; a final two-consonant cluster is kept.
  - Stress `ˈ` before the last vowel of each word or ZWNJ part (documented approximation: espeak places stress differently in some words). Every exception value carries exactly one `ˈ`.
  - ZWNJ tokens: whole-token exception first, otherwise split on ZWNJ and phonemize each part.
  - Exception map `EXCEPTIONS` is a plain Kotlin map; add new words as `"word" to "phonˈemes"`.
- [x] JVM unit tests: `app/src/test/java/ir/pixelstudio/app/tts/PersianG2pTest.kt` (10 tests), checked against the exact 157-token list in `app/src/test/resources/fa_IR-amir-medium.tokens.txt`.
- [x] ONNX proof script: `tools/persian_g2p_tts_proof.py` mirrors the Kotlin rules, checks every phoneme is in the model `tokens.txt`/`phoneme_id_map`, builds the piper id sequence (`^`=1, `_`=0, `$`=2), runs the real ONNX model with onnxruntime `CPUExecutionProvider`, and writes 22,050 Hz mono 16-bit WAVs.
- [x] sherpa-onnx 2.0.4 Android AAR added from `app/libs/sherpa-onnx-2.0.4.aar`; `assembleDebug` and `assembleRelease` pass.
- [ ] Running the G2P or sherpa-onnx on a real Android device: UNVERIFIED (no device or emulator).
- [x] Bundling the `fa_IR-amir-medium` voice model into the APK: done. The CC0 model is in `app/src/main/assets/tts/fa_IR-amir-medium/` (`fa_IR-amir-medium.onnx`, `tokens.txt`, `fa_IR-amir-medium.onnx.json`) and read by sherpa-onnx directly from assets. `espeak-ng-data` is not bundled. See THIRD_PARTY.md.

## Offline neural narration (sherpa-onnx + bundled model)

- [x] `NeuralTtsEngine` (`app/src/main/java/ir/pixelstudio/app/audio/NeuralTtsEngine.kt`): `PersianG2p.phonemize` -> Unicode codepoints in `GenerationConfig.phonemeCodepoints` -> `OfflineTts.generateWithConfig` -> float samples -> `WavPcm.pcm16` / `WavPcm.encode` -> mono 16-bit WAV -> existing `TtsClip` (empty ranges, so `NarrationTiming.splitWordsProportional` is used unchanged).
- [x] `NeuralVoiceModel` (`app/src/main/java/ir/pixelstudio/app/tts/NeuralVoiceModel.kt`): asset paths, sizes, SHA-256 and model scales; `isAvailable` checks `AssetManager.openFd` lengths (63,152,970 and 940 bytes).
- [x] `NarrationEngines` / `NarrationVoices` (`app/src/main/java/ir/pixelstudio/app/audio/NarrationEngines.kt`): shared engine selection for measurement, export and the audio sheet.
  - `""` (project default) = bundled neural voice when available, otherwise Android `fa-IR` default with the warning `مدل صدای آفلاین در دسترس نبود؛ روایت با موتور صدای گوشی ساخته می‌شود.`
  - `"neural:fa_IR-amir-medium"` = neural voice explicitly; throws `NEURAL_ENGINE_UNAVAILABLE_HELP` if unavailable (no silent fallback).
  - `"system:default"` = phone default `fa-IR` voice; any other string = existing Android voice name.
- [x] `AndroidTtsEngine` implements the same `NarrationSynth` interface; `NarrationMeasurer` and `ExportManager` use `NarrationEngines.open` and `engine.synthesize`.
- [x] Audio sheet (`EditorScreen.kt`): same controls (narration/subtitles toggles, voice list, speed slider, sample playback). The neural voice row appears when the model is ready; the phone voice rows appear when Android TTS is ready; the error card appears only when neither engine works. Sample playback uses `PreviewAudioPlayer.playWav` for the neural voice and shows `در حال ساخت نمونه صدا…` while synthesizing. No screen redesign; `PersianG2p.EXCEPTIONS`, context rules and preview playback UI were not changed.
- [ ] Phone behavior UNVERIFIED: neural synthesis on a device, sample playback, measured timings, subtitle timing and export with the neural voice. No device or emulator in this environment.

## Phase 3 — Audio, subtitles, video

- [x] Persian text normalization (digits, units, ZWNJ) + pronunciation dictionary.
- [x] Offline neural Persian voice: sherpa-onnx 2.0.4 runtime (AAR, `accfb16`) and `vits-piper-fa_IR-amir-medium` (CC0) are bundled; the neural voice is used by default when available, with Android system TTS as fallback — see THIRD_PARTY.md.
- [x] Original chiptune music and SFX, ducking, loudness target about -14 LUFS.
- [x] Word-by-word highlighted subtitles, no letter-spacing (Persian joining intact), RTL, clamp-safe lines, Reels/Shorts safe area, styles, SRT.
- [x] 1080x1920 / 1920x1080 / 1080x1080, integer nearest-neighbor scaling, color metadata, faster encoding.
- [x] Cover image, title, description, hashtags.
- [x] Save/import/export projects (SAF JSON bundle).
- [x] Fonts bundled: Vazirmatn (OFL-1.1), Noqte (OFL-1.1) — license files included.
- [x] THIRD_PARTY.md with URL, version, license, APK impact, reason for each dependency.

## Release

- [x] Unit + integration tests pass; JS checks pass; CI green.
- [x] Emulator/device run: check what is possible; mark the rest UNVERIFIED.
- [x] Remove `dist/` from the branch; publish APKs in GitHub Releases.
- [x] README, CHANGELOG updated; pull request to `main` opened (not merged).

## Persian G2P verification results (measured on 2026-12-23)

- Commits before this documentation update: `e466b5f` (G2P + tests), `0e3a2dc` (ONNX proof script), `accfb16` (sherpa-onnx 2.0.4 AAR).
- JVM tests: `./gradlew testDebugUnitTest` -> 178 tests, 0 failures, 0 errors, 0 skipped (167 old + 10 `PersianG2pTest` + 1 `SherpaOnnxDependencyTest`).
- ONNX model: `fa_IR-amir-medium.onnx`, 157 model tokens, sample rate 22,050 Hz, scales `[0.667, 1.0, 0.8]`, providers `['CPUExecutionProvider']`.
- Proof command: `/tmp/venv/bin/python tools/persian_g2p_tts_proof.py --model-dir /tmp/model/vits-piper-fa_IR-amir-medium` -> exit 0.
  - `سلام دنیا، حال شما چطور است؟` -> `salˈɑm donjˈɑ hˈɑl ʃomˈɑ tʃetˈor ˈast`; 37 phonemes, 76 ids; all phonemes are model tokens: True; 48,384 samples = 2.194286 s; peak 0.555948; `build/tts-proof/sentence_1.wav`.
  - `این یک آزمایش ساده است.` -> `ˈin jˈek ɑzmɑjˈeʃ sɑdˈe ˈast`; 28 phonemes, 58 ids; all phonemes are model tokens: True; 29,696 samples = 1.346757 s; peak 0.858914; `build/tts-proof/sentence_2.wav`.
- WAV check: mono, 16-bit PCM, 22,050 Hz, 48,384 and 29,696 frames. WAVs are in `build/` (gitignored) and not committed.
- Python and Kotlin G2P outputs were identical on 60 word/sentence cases (0 mismatches).
- sherpa-onnx 2.0.4 AAR: `assembleDebug` and `assembleRelease` pass. APK sizes: debug 177,024,926 bytes (was 27,818,384), release 171,047,381 bytes (was 22,589,353). `SherpaOnnxDependencyTest` passes.

## Verified results on `v2` (code commit `f3d00f7`, head `c172216`)

- Local: 167 JVM tests pass; lint 0 errors; debug and release APKs build; Node checks (`test_subtitle_overlay.mjs`, `test_pixel_engine.mjs`) print `ALL CHECKS PASSED`.
- GitHub Actions: on `f3d00f7` runs `51255829265` (push) and `51255877709` (pull_request) completed with success; on `c172216` runs `51257115694` (push) and `51257126355` (pull_request) completed with success. Each run has 3 jobs: `Unit tests and JS checks`, `Android lint`, `Build APKs`.
- Pull request #1: https://github.com/mahditak-coder/pixel-studio/pull/1 (open, not merged).
- GitHub Release `v2.0.0` (tag points at `f3d00f7`, the commit the APKs were built from): https://github.com/mahditak-coder/pixel-studio/releases/tag/v2.0.0
  - `PixelStudio-v2.0.0-debug.apk` (27,785,557 bytes)
  - `PixelStudio-v2.0.0-release.apk` (22,589,353 bytes) — signed with the local old key `Pixel Studio Debug` (SHA-256 `ecee22deceb918ef0c30767af741007603b90d99f8912b3b2ae02f5cc094f9b6`), so it can update v1.0.2 installs in place.
  - APKs built by CI without the keystore secrets are debug-signed and cannot update a v1.0.2 install made with the old key.

## Decisions

- Voice model delivery: the model is bundled in the APK under `app/src/main/assets/tts/fa_IR-amir-medium/`, read directly by sherpa-onnx with `AssetManager` (`AAsset_getBuffer`), so `.onnx` and `.txt` assets are stored uncompressed (`androidResources { noCompress += listOf("onnx", "txt") }`). No download or runtime copy is needed. `espeak-ng-data` is not bundled because the app passes phoneme codepoints.
- Default voice: an empty `Project.voiceName` (default of new and old projects) uses the bundled neural voice when the model is available, otherwise Android system TTS (`fa-IR`). Explicit `neural:fa_IR-amir-medium` forces neural and fails with a help message if unavailable; `system:default` or another Android voice name uses Android TTS. Android TTS is the fallback, not the default.
- The Persian Piper voice model is CC0 and bundled; no GPL or non-commercial parts are included. sherpa-onnx 2.0.4 runtime (Apache-2.0, AAR in `app/libs/`) has no Maven Central coordinates, so it is stored as a file. See THIRD_PARTY.md.
- The neural engine returns no word ranges, so word-level subtitle timings use the existing proportional fallback (`NarrationTiming.splitWordsProportional`).
- Persian G2P is pure Kotlin (no espeak-ng, no GPL code). It outputs only tokens accepted by the `fa_IR-amir-medium` model. Stress placement and short-vowel insertion are approximations compared with espeak-ng.
- Existing local key `keystore/debugsigned.jks` is reused when present so v1.0.2 installs upgrade in place. A clean clone/CI without the key builds a debug-signed release; such an APK cannot update over a v1.0.2 install made with the old key (package signature mismatch). CI accepts a base64 keystore secret to keep the same key.
- Vazirmatn (OFL-1.1) bundled for UI and subtitle text; Noqte (OFL-1.1) used for pixel-style subtitle option. Both allow commercial use and embedding.
- ZzFX (MIT) evaluated as reference only; the app ships its own deterministic Kotlin SFX/music generator so exported audio needs no JS runtime audio.

## Blocked / needs the user

- No Android device or emulator in this environment: device-only behavior is UNVERIFIED.
- Actual API keys are not available: live provider calls are tested against a local mock server only.
- sherpa-onnx AAR adds about 148 MB to each APK because all 4 ABIs are packaged uncompressed; the bundled voice model adds about 63 MB more. Reducing it (ABI filters or compressed native libs) needs user approval.

## Offline neural narration verification results (measured on 2026-12-23)

- Voice samples: `samples/tts/{water,moon,plants,sound,heart}.wav`, 5 files, 623,482 bytes total, all mono 16-bit PCM at 22,050 Hz.
  - `water.wav`: 144,266 bytes, 72,111 frames, 3.270 s, peak 0.5645, clipped 0
  - `moon.wav`: 119,664 bytes, 59,810 frames, 2.712 s, peak 0.6481, clipped 0
  - `plants.wav`: 134,188 bytes, 67,072 frames, 3.042 s, peak 0.5777, clipped 0
  - `sound.wav`: 92,716 bytes, 46,336 frames, 2.101 s, peak 0.6227, clipped 0
  - `heart.wav`: 132,648 bytes, 66,302 frames, 3.007 s, peak 0.7439, clipped 0
- JVM tests: `./gradlew testDebugUnitTest --no-daemon` -> 190 tests, 0 failures, 0 errors, 0 skipped (178 previous + 8 `NarrationEnginesTest` + 4 `WavPcmEncodeTest`).
- Lint: `./gradlew lintDebug --no-daemon` -> 0 errors, 15 warnings (all pre-existing; no new warning in the changed files).
- Builds: `./gradlew assembleDebug assembleRelease --no-daemon` -> BUILD SUCCESSFUL.
- APK sizes (bytes): debug 239,464,784 (was 177,024,926, +62,439,858); release 234,235,665 (was 171,047,381, +63,188,284).
- APK assets (`unzip -lv`): `assets/tts/fa_IR-amir-medium/fa_IR-amir-medium.onnx` Stored 63,152,970 bytes and `tokens.txt` Stored 940 bytes in both APKs; `.onnx.json` deflated (1,171 bytes debug, 1,080 bytes release).
- Model constants: sample rate 22,050 Hz, 1 speaker, `noise_scale` 0.667, `noise_scale_w` 0.8, `length_scale` 1.0, `silence_scale` 0.2.
- UNVERIFIED on phone: neural engine load and synthesis, sample playback, measured timings, subtitle timing and export with the neural voice, Android fallback path.
- Commits: `77ada01` (bundle voice model assets), `0225cc0` (offline neural narration engine and fallback).

## Conversation editor verification results (measured on 2026-12-23)

- The three editor tabs (سناریو / کد / پیش‌نمایش) were replaced by one conversation page (`app/src/main/java/ir/pixelstudio/app/ui/EditorScreen.kt`): scenario card with inline edit and «تأیید سناریو» → first-sentence voice sample with «تأیید صدا» / «نمونه دیگر» → full narration card → generated code link «نمایش کد» and three real-canvas frames (ابتدا، وسط، انتها) with «تأیید نماها» / «بازسازی» → inline preview with «تأیید و ساخت MP4» → final card with save/share/open.
- Flow state is persisted on `Project` (`conversationStep`, `scenarioApproved`, `sampleApproved`, `framesApproved`, `sampleAudioPath`, `fullAudioPath`, `framePaths`, `lastExportUri`, `lastExportDisplayPath`); the pure resolver is `app/src/main/java/ir/pixelstudio/app/core/ConversationFlow.kt`. Media files live under `conversation/<projectId>/` (`sample.wav`, `full.wav`, `frame_start.png`, `frame_middle.png`, `frame_end.png`).
- JVM tests: `./gradlew testDebugUnitTest --no-daemon` -> 202 tests, 0 failures, 0 errors, 0 skipped (190 previous + 12 `ConversationFlowTest`).
- Lint: `./gradlew lintDebug --no-daemon` -> BUILD SUCCESSFUL, 0 errors, 15 warnings (all pre-existing).
- Builds: `./gradlew assembleDebug --no-daemon` and `./gradlew assembleRelease --no-daemon` -> BUILD SUCCESSFUL.
- APK sizes (bytes): debug 239,880,990; release 234,217,665.
- Released APKs: GitHub Release `v2.0.1` (`PixelStudio-v2.0.1-debug.apk` and `PixelStudio-v2.0.1-release.apk`).
- Commits: `97dec02` (conversation state, pure step resolver and tests), `5414eb4` (single conversation flow page).
- UNVERIFIED on a real phone: conversation layout and RTL rendering, inline scenario editing, neural/system TTS runtime for the sample and full narration, audio playback, WebView frame capture, inline video preview, export/MP4 playback and save/share/open intents, and resuming after the app process is killed. No Android device or emulator is available in this environment.

## Next step

The single-page conversation editor, persisted flow state, tests, lint (0 errors) and both APK builds are in place; 202 tests pass. Device-only items remain UNVERIFIED; they need a run on a real Android phone (see the checklist in the final report / PR #1).
