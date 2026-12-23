# Changelog

## v2.0.0 (unreleased, branch `v2`)

### Phase 0 — Build
- Release signing now falls back to debug signing when `keystore/` is missing; the local old key is still used when present so v1.0.2 installs can upgrade.
- GitHub Actions workflow runs unit tests, lint and APK build on every push.

### Phase 1 — Critical bugs
- Manifest `<queries>` for `android.intent.action.TTS_SERVICE`.
- LLM client: no hardcoded temperature; `max_tokens` vs `max_completion_tokens` with one retry; GitHub Models removed; dead `gemini-2.0-*` defaults replaced with `gemini-2.5-flash`; live model list; streaming; longer timeouts; `finish_reason` truncation detection; configurable output limit.
- Up to 3 automatic repair rounds using `repairPrompt`; generated code is never discarded.
- The app owns the clock: the page `requestAnimationFrame` loop is disabled in preview and export.
- Renderer surfaces JS errors from `__seek`, has timeouts, detects blank/stale frames, waits for real paint, validates `window.__duration` against the project duration.
- Narration scheduler: no overlap, no cut-off, fit check against video duration, word timings.
- Export and generation survive navigation and background: application scope and a foreground service with progress and cancel.
- Code history coalescing; project store writes off the main thread.

### Phase 2 — Production pipeline
- Structured script stage (scenes, narration, visual brief, claims with confidence), user review/edit, per-scene regenerate, uncertain claims flagged.
- TTS measurement stage: real WAV durations and word timings before animation generation; animation prompt uses measured timings.
- Narration editor, preview with audio, preview uses the same renderer, overlay and scaling as export.
- Prompt no longer asks the model to draw Persian text with a hand-made bitmap font.
- Tested pixel engine (`PixelEngine.kt`) with sprites, palettes, backgrounds, particles, transitions and camera.

### Phase 3 — Audio, subtitles, video
- Persian text normalization (digits, units, ZWNJ) and pronunciation dictionary.
- Offline neural Persian voice evaluated but not bundled (license/size); see `THIRD_PARTY.md`.
- Original chiptune music and SFX, ducking, loudness target about -14 LUFS.
- Word-by-word highlighted subtitles with no letter-spacing, RTL, safe areas, styles and SRT.
- 1080x1920 / 1920x1080 / 1080x1080, integer nearest-neighbor scaling, color metadata, faster encoding.
- Cover image, title, description, hashtags.
- Save/import/export projects as a SAF JSON bundle.
- Bundled fonts: Vazirmatn and Noqte (both OFL-1.1).

### Conversation editor
- Replaced the three editor tabs (سناریو / کد / پیش‌نمایش) with one ChatGPT/Claude-style conversation thread: scenario card with inline edit and «تأیید سناریو», first-sentence voice sample with «تأیید صدا» / «نمونه دیگر», full narration card, code link «نمایش کد» and three real-canvas frames (ابتدا، وسط، انتها) with «تأیید نماها» / «بازسازی», inline video preview with «تأیید و ساخت MP4», and a final card with share/open/copy actions.
- Completed steps collapse to a compact summary line with a check mark; the current step stays open, with progress and cancel inside the card.
- Flow state and media paths are persisted on the project (`conversationStep`, approvals, sample/full audio paths, frame paths, last export), so reopening resumes at the right step without redoing approved work.
- Pure `ConversationFlow` rules (first sentence, frame times, step resolver) with 12 new JVM tests (202 total).

## v1.0.2
- Last release on `main`. See `TEST_REPORT.md` and `HANDOFF.md`.
