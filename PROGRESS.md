# Pixel Studio 2.1.0 — Progress

- Branch: `feature/pixel-studio-2.1.0-no-tts-motion-graphics`
- Base: tag `v2.0.1` (`5414eb4a55a335c5b7c7e79db0b172e91dbc0968`) on branch `v2`. Tag `v2.0.1` is not changed.
- Version: `2.1.0`, versionCode 5, applicationId `ir.pixelstudio.app`, minSdk 29, targetSdk 35, compileSdk 35.

## How to resume
1. Read this file and `git log --oneline -8`.
2. JS checks on the host: `node tools/test_pixel_engine.mjs`, `node tools/test_subtitle_overlay.mjs`, `node tools/test_motion_engine.mjs`.
3. Android build and JVM tests: `./gradlew testDebugUnitTest assembleDebug assembleRelease` (JDK 17, Android SDK platform 35, build-tools 35.0.0).
4. Devices: follow `HANDOFF.md`.

## Commits
- `8ba0ac0` Remove speech/TTS and add Motion Graphics engine, new subtitle and mixer core
- `aa01ac1` Clean leftover TTS helpers and WAV utilities; tighten subtitle and motion tests
- `4ab0681` Update docs for v2.1.0: motion graphics, subtitles, mixer and phone checklist (`README.md`, `CHANGELOG.md`, `TEST_REPORT.md`, `THIRD_PARTY.md`, `HANDOFF.md`, `PROGRESS.md`)

## Done
- [x] All speech/TTS removed: sherpa-onnx, ONNX voice model, Noqte font, `TtsEngine`, `TtsScheduler`, `PersianG2p`, `TextToSpeech`, narration step and assets. UI, code and docs contain no TTS controls.
- [x] `VideoStyle` with `PIXEL_ART` (`پیکسل آرت`) and `MOTION_GRAPHICS` (`موشن گرافیک`).
- [x] Motion Graphics engine: `app/src/main/assets/motion-engine.js` with global `window.PS` (init, palettes, backgrounds, shapes, particles, camera, charts, transitions, layers, `PS.API_SUMMARY`, `PS.TEMPLATE`). `ContractValidator` checks `PS.`/`window.PS` for motion graphics and `PX.`/`window.PX` for pixel art.
- [x] Prompts for both styles; animation prompts and script prompts follow the selected style.
- [x] Subtitles: `SubtitleOverlay` (styles `bar`/`bold`/`minimal`/`accent`, sizes `sm`/`md`/`lg`, positions `top`/`center`/`bottom`, background opacity, keyword highlight, fade 0.18s). Persian text uses embedded Vazirmatn (`assets/fonts/vazirmatn_regular.ttf`, `vazirmatn_bold.ttf`). SRT export keeps RTL mark.
- [x] Independent music/SFX: `MusicSfx` (start, scene, end), `AudioMixdown` (music volume, SFX at scene starts and end), `AudioProduction` (soft limiter 0.85/ceiling 0.97, loudness target -14 LUFS), `AudioPcmEncoder` (AAC 44.1 kHz mono 128 kbps) + `Mp4Muxer`. No audio track when both are off; export continues silently with a warning when mixing fails.
- [x] Subtitle text comes from `Script.scenes[].subtitle`; `SceneTimeline` builds cues from scene timings or an equal split; no audio analysis.
- [x] 7-step flow: `STYLE`, `SCRIPT`, `ANIMATION`, `PREVIEW`, `SETTINGS`, `FINAL_PREVIEW`, `DONE`. Home dialog «مدت و نسبت ویدیوی تازه» picks duration and aspect before the script.
- [x] Project migration v3 (`ProjectStore.kt`, `ProjectMigration`): removes narration/voice/audio fields, `narration` -> `subtitle`, defaults by old mode (`both`, `narration`, `silent`), missing style -> `pixel_art`, old subtitle style `pixel` -> `bar`, old TTS timings discarded.
- [x] README, CHANGELOG, TEST_REPORT, THIRD_PARTY, HANDOFF, PROGRESS rewritten for 2.1.0.
- [ ] CI workflow: `.github/workflows/android.yml` still runs only `test_subtitle_overlay.mjs` and `test_pixel_engine.mjs`. Adding `test_motion_engine.mjs` was blocked because the GitHub token has no `workflow` scope (`refusing to allow a Personal Access Token to create or update workflow`). Add this line manually:
  ```yaml
  node tools/test_motion_engine.mjs
  ```

## Test and build results (this environment, no Android device)
- `node tools/test_pixel_engine.mjs`: exit 0, `ALL PIXEL ENGINE CHECKS PASSED` (43 PASS).
- `node tools/test_subtitle_overlay.mjs`: exit 0, `ALL OVERLAY CHECKS PASSED` (52 PASS).
- `node tools/test_motion_engine.mjs`: exit 0, `ALL MOTION ENGINE CHECKS PASSED` (72 PASS).
- `./gradlew testDebugUnitTest assembleDebug assembleRelease`: exit 0, `BUILD SUCCESSFUL`. JVM tests: 207 tests, 0 failures, 0 errors, 0 skipped.
- Debug APK: 27,916,472 bytes, SHA-256 `b81ab222c546a5057d64696b034e3e47ce8f5d3dea8ddc9196d45a3958091c61`.
- Release APK: 22,698,280 bytes, SHA-256 `537d2cbba2a72e9ac11074fbb80da804bff28a8e9431c6deee2b515a0a1cb55d`.
- Baselines v2.0.1: debug 239,446,636 bytes, release 234,217,665 bytes.

## Not tested on a device (see HANDOFF.md)
- [ ] Install debug and release APKs; first launch; RTL and dark/light theme.
- [ ] Live LLM calls with a real API key and live model list.
- [ ] Script generation, editing and per-scene rewrite.
- [ ] Animation generation for both styles and the real WebView preview.
- [ ] Subtitle rendering in WebView with real Persian shaping, all 4 styles, 3 sizes, 3 positions.
- [ ] Final preview with subtitles, music and SFX.
- [ ] MP4 export with audio (AAC + mux), silent export, SRT file, MediaStore output, open/share/folder.
- [ ] Playback of exported videos on the device and in another player.
- [ ] Migration of real old projects stored on a device.
- [ ] Backup export/import and project search.
- [ ] Release APK is debug-signed in this environment (no production keystore).
