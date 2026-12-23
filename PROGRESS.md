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

## Phase 3 — Audio, subtitles, video

- [x] Persian text normalization (digits, units, ZWNJ) + pronunciation dictionary.
- [x] Optional offline neural Persian voice: evaluated, not bundled (license/size) — see THIRD_PARTY.md.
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

## Verified results on `v2` (code commit `f3d00f7`, head `c172216`)

- Local: 167 JVM tests pass; lint 0 errors; debug and release APKs build; Node checks (`test_subtitle_overlay.mjs`, `test_pixel_engine.mjs`) print `ALL CHECKS PASSED`.
- GitHub Actions: on `f3d00f7` runs `51255829265` (push) and `51255877709` (pull_request) completed with success; on `c172216` runs `51257115694` (push) and `51257126355` (pull_request) completed with success. Each run has 3 jobs: `Unit tests and JS checks`, `Android lint`, `Build APKs`.
- Pull request #1: https://github.com/mahditak-coder/pixel-studio/pull/1 (open, not merged).
- GitHub Release `v2.0.0` (tag points at `f3d00f7`, the commit the APKs were built from): https://github.com/mahditak-coder/pixel-studio/releases/tag/v2.0.0
  - `PixelStudio-v2.0.0-debug.apk` (27,785,557 bytes)
  - `PixelStudio-v2.0.0-release.apk` (22,589,353 bytes) — signed with the local old key `Pixel Studio Debug` (SHA-256 `ecee22deceb918ef0c30767af741007603b90d99f8912b3b2ae02f5cc094f9b6`), so it can update v1.0.2 installs in place.
  - APKs built by CI without the keystore secrets are debug-signed and cannot update a v1.0.2 install made with the old key.

## Decisions

- Android TTS stays the default voice. sherpa-onnx runtime is Apache-2.0, but Persian Piper voices carry their own model licenses and add large native libs/models. Not bundled without explicit approval; recorded in THIRD_PARTY.md.
- Existing local key `keystore/debugsigned.jks` is reused when present so v1.0.2 installs upgrade in place. A clean clone/CI without the key builds a debug-signed release; such an APK cannot update over a v1.0.2 install made with the old key (package signature mismatch). CI accepts a base64 keystore secret to keep the same key.
- Vazirmatn (OFL-1.1) bundled for UI and subtitle text; Noqte (OFL-1.1) used for pixel-style subtitle option. Both allow commercial use and embedding.
- ZzFX (MIT) evaluated as reference only; the app ships its own deterministic Kotlin SFX/music generator so exported audio needs no JS runtime audio.

## Blocked / needs the user

- No Android device or emulator in this environment: device-only behavior is UNVERIFIED.
- Actual API keys are not available: live provider calls are tested against a local mock server only.
- Neural Persian voice (Piper/sherpa-onnx) needs the user's approval of the voice model license and acceptance of the model download size.

## Next step

Release candidate built; tests, lint, CI and APK build pass. Device-only items remain UNVERIFIED; they need a run on a real Android phone (see the checklist in the final report / PR #1).
