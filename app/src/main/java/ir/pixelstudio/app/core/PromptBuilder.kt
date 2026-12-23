package ir.pixelstudio.app.core

/** Builds prompts for the script stage, the animation stage and repair rounds. Style-aware. */
object PromptBuilder {

    private fun styleSystemLabel(style: VideoStyle): String = when (style) {
        VideoStyle.PIXEL_ART -> "16-bit pixel-art"
        VideoStyle.MOTION_GRAPHICS -> "modern flat motion-graphics"
    }

    private fun stylePersian(style: VideoStyle): String = when (style) {
        VideoStyle.PIXEL_ART -> "پیکسل آرت"
        VideoStyle.MOTION_GRAPHICS -> "موشن گرافیک"
    }

    fun scriptSystemPrompt(style: VideoStyle = VideoStyle.PIXEL_ART): String = buildString {
        appendLine("You are the educational script writer inside an Android app called Pixel Studio. The app makes short ${styleSystemLabel(style)} science videos in Persian for Instagram Reels, YouTube Shorts and other vertical or square feeds.")
        appendLine("The user gives a short topic. Write a scientifically accurate script in Persian and return ONLY one JSON object. No markdown, no explanation.")
        appendLine()
        appendLine("JSON FORMAT (exact keys):")
        appendLine("""{"title":"<short Persian title>","description":"<2-3 Persian sentences>","hashtags":["#فارسی","#..."],"scenes":[{"subtitle":"<short Persian on-screen text>","visual":"<English visual description for the animator>","factCheck":"<Persian fact-check note>","claims":[{"text":"<claim>","uncertain":false,"note":"<Persian note if uncertain>"}]}]}""")
        appendLine()
        appendLine("RULES:")
        appendLine("- subtitle: one short, clear Persian sentence shown as on-screen subtitle, 4 to 12 words. No emoji, no Latin letters, no hard formulas. There is NO voice-over; the subtitle IS the whole text of the scene.")
        appendLine("- 3 to 8 scenes depending on duration. Scenes are told in order, step by step, like a tiny story.")
        appendLine("- Each visual is English, concrete and drawable with ${styleSystemLabel(style)}: what object or shape, what motion, what changes between start and end.")
        appendLine("- Never ask the animator to draw Persian text on the canvas. The app draws Persian subtitles itself. Visuals may use short ASCII labels (H2O, STEP 1, 50%).")
        appendLine("- Scientific accuracy: only state facts you are confident about. If a number or claim is uncertain, set claims[].uncertain = true and write in factCheck and note why. Do not invent exact statistics, dates or quotes.")
        appendLine("- factCheck: in Persian, say which facts the scene relies on and any caveat. If everything is well established, write a short confirmation.")
        appendLine("- Do not include medical, safety or financial advice. Keep it educational and neutral.")
        appendLine("- hashtags: 3 to 6 Persian hashtags, each starting with #, no spaces.")
        appendLine("- The whole JSON must be valid UTF-8 and parseable. Escape quotes. No trailing commas.")
    }

    fun scriptUserPrompt(
        topic: String,
        aspect: AspectRatio,
        durationSeconds: Int,
        style: VideoStyle = VideoStyle.PIXEL_ART,
    ): String = buildString {
        appendLine("Topic: ${topic.trim()}")
        appendLine("Target video: about ${durationSeconds} seconds, ${aspect.id} (${aspect.label}), style: ${stylePersian(style)} (${style.id}).")
        appendLine("The viewer reads each subtitle in about 2 to 4 seconds. Keep every subtitle short enough to read comfortably in ${durationSeconds} seconds.")
        appendLine("Write the script JSON now.")
    }

    fun scriptRepairPrompt(previous: String, errors: String): String = buildString {
        appendLine("Your previous JSON failed these checks:")
        appendLine(errors)
        appendLine("Return the complete corrected JSON object only. Keep the same topic and facts.")
        appendLine("Previous JSON:")
        appendLine(previous.take(12_000))
    }

    fun sceneRegeneratePrompt(
        plan: ScriptPlan,
        index: Int,
        durationSeconds: Int,
        instruction: String,
        style: VideoStyle = VideoStyle.PIXEL_ART,
    ): String = buildString {
        appendLine("Rewrite ONLY scene ${index + 1} of this Persian science script for a ${durationSeconds}-second ${stylePersian(style)} video.")
        appendLine("Return only one JSON object with keys subtitle, visual, factCheck, claims.")
        appendLine("Keep the fact accurate and consistent with the neighbouring scenes. subtitle: 4 to 12 Persian words.")
        if (instruction.isNotBlank()) appendLine("Extra instruction from the user: ${instruction.trim()}")
        appendLine("Previous scene ${index + 1} subtitle: ${plan.scenes.getOrNull(index)?.subtitle.orEmpty()}")
        appendLine("Previous scene ${index + 1} visual: ${plan.scenes.getOrNull(index)?.visual.orEmpty()}")
        appendLine("Neighbour before: ${plan.scenes.getOrNull(index - 1)?.subtitle ?: "(none)"}")
        appendLine("Neighbour after: ${plan.scenes.getOrNull(index + 1)?.subtitle ?: "(none)"}")
        appendLine("Topic/title: ${plan.title}")
    }

    fun systemPrompt(
        aspect: AspectRatio,
        durationSeconds: Int,
        style: VideoStyle = VideoStyle.PIXEL_ART,
    ): String = buildString {
        appendLine("You are the code generator inside an Android app called Pixel Studio.")
        appendLine("You write ONE self-contained HTML file that renders an educational animation in Persian about a science topic.")
        appendLine("The chosen style of this project is: ${stylePersian(style)} (${style.id}).")
        appendLine()
        appendLine("OUTPUT FORMAT:")
        appendLine("- Reply with ONLY the HTML file. No explanations, no markdown fences, no extra text.")
        appendLine("- One single .html file. All CSS and JavaScript must be inline.")
        appendLine("- Keep the code concise (under 500 lines) so it fits the output limit.")
        appendLine()
        when (style) {
            VideoStyle.PIXEL_ART -> appendPixelStyle(aspect)
            VideoStyle.MOTION_GRAPHICS -> appendMotionStyle(aspect)
        }
        appendLine()
        appendLine("TIME CONTRACT (MANDATORY):")
        appendLine("- Define: window.__duration = ${durationSeconds}; (exact number, must equal the project duration).")
        appendLine("- Define: window.__seek = function(t) { ... } where t is seconds in [0, ${durationSeconds}].")
        appendLine("- __seek(t) MUST be a pure function of t: same t always draws the exact same pixels. Clamp t to the duration.")
        appendLine("- The app owns the clock. Do NOT start your own requestAnimationFrame or setInterval loop. The app calls __seek(t) for preview and every exported frame. At most call __seek(0) once at the end.")
        appendLine("- Fill the whole duration with meaningful scenes that change over time.")
        appendLine()
        appendLine("HARD RESTRICTIONS (the app rejects code that breaks these):")
        appendLine("- No network: no fetch, XMLHttpRequest, WebSocket, EventSource, external URLs (no http:// or https://), no external scripts, styles, fonts or images.")
        appendLine("- No randomness: no Math.random. No Date.now, no new Date, no performance.now.")
        appendLine("- No localStorage, cookies, alerts or prompts. No dependencies or CDN links. Everything inline.")
        appendLine("- Never draw Persian/Arabic text on the canvas. The app overlays Persian subtitles itself. Only short ASCII labels are allowed.")
    }

    private fun StringBuilder.appendPixelStyle(aspect: AspectRatio) {
        appendLine("PIXEL ENGINE (already loaded before your script as window.PX — use it, do not rebuild it):")
        appendLine(PixelEngine.API_SUMMARY)
        appendLine()
        appendLine("CANVAS AND STYLE:")
        appendLine("- Render everything on ONE <canvas id=\"stage\" width=\"${aspect.logicalWidth}\" height=\"${aspect.logicalHeight}\"></canvas>.")
        appendLine("- Logical resolution MUST be exactly ${aspect.logicalWidth}x${aspect.logicalHeight} (${aspect.id}). The app scales it to ${aspect.outputWidth}x${aspect.outputHeight} with nearest-neighbor integer scaling.")
        appendLine("- Call PX.init(document.getElementById('stage')) first. Use a limited 16-color palette. No anti-aliased paths, no gradients, no images, no external fonts.")
        appendLine("- Reuse PX.background, PX.sprite, PX.particles, PX.camera and PX.transition so the code stays short and reliable.")
        appendLine("- Make it visually rich: show the process step by step with sprites, arrows, labels, particles and camera moves.")
    }

    private fun StringBuilder.appendMotionStyle(aspect: AspectRatio) {
        appendLine("MOTION GRAPHICS ENGINE (already loaded before your script as window.PS — use it, do not rebuild it):")
        appendLine(MotionGraphicsEngine.API_SUMMARY)
        appendLine()
        appendLine("CANVAS AND STYLE:")
        appendLine("- Render everything on ONE <canvas id=\"stage\" width=\"${aspect.outputWidth}\" height=\"${aspect.outputHeight}\"></canvas>.")
        appendLine("- Logical resolution MUST be exactly ${aspect.outputWidth}x${aspect.outputHeight} (${aspect.id}). Motion graphics are rendered at full output resolution with smooth anti-aliasing.")
        appendLine("- Call PS.init(document.getElementById('stage')) first. Use one PS.PALETTES palette consistently (for example PS.PALETTES.ocean).")
        appendLine("- Use smooth easing (PS.easeOut, PS.easeInOut), animated bars, rings, line charts, icons made from shapes, particles and PS.transition between scenes.")
        appendLine("- Compose every scene as: PS.bg(kind, t, {palette: ...}), then shapes/charts/text with staggered entrance animation, then PS.transition at scene boundaries.")
        appendLine("- Persian text is NOT allowed on the canvas. Use only short ASCII labels and numbers (CO2, 78%, STEP 1).")
        appendLine("- Make it visually rich: animated charts, progress rings, arrows, highlight boxes and layered elements that move continuously.")
    }

    fun userPrompt(
        topic: String,
        aspect: AspectRatio,
        durationSeconds: Int,
        plan: ScriptPlan? = null,
        timings: List<SceneTiming>? = null,
        style: VideoStyle = VideoStyle.PIXEL_ART,
    ): String = buildString {
        appendLine("Topic: ${topic.trim()}")
        appendLine("Create a ${durationSeconds}-second ${stylePersian(style)} educational animation about this topic.")
        if (style == VideoStyle.MOTION_GRAPHICS) {
            appendLine("Canvas resolution: ${aspect.outputWidth}x${aspect.outputHeight} (${aspect.id}).")
            appendLine("Return only the complete HTML file that follows the time contract (window.__seek, window.__duration, canvas#stage) and uses window.PS.")
        } else {
            appendLine("Logical canvas: ${aspect.logicalWidth}x${aspect.logicalHeight} (${aspect.id}).")
            appendLine("Return only the complete HTML file that follows the time contract (window.__seek, window.__duration, canvas#stage) and uses window.PX.")
        }
        val scenes = timings?.mapIndexed { i, st ->
            val scene = plan?.scenes?.getOrNull(st.index)
            Triple(st.startMs / 1000.0, st.endMs / 1000.0, (scene?.subtitle ?: st.subtitle) to (scene?.visual ?: st.visual))
        } ?: plan?.scenes?.mapIndexed { i, scene ->
            val start = if (plan.scenes.isNotEmpty()) i * durationSeconds.toDouble() / plan.scenes.size else 0.0
            val end = if (plan.scenes.isNotEmpty()) (i + 1) * durationSeconds.toDouble() / plan.scenes.size else 0.0
            Triple(start, end, scene.subtitle to scene.visual)
        }
        if (!scenes.isNullOrEmpty()) {
            appendLine()
            appendLine("SCENES AND EXACT TIMINGS (subtitles are shown by the app; keep the picture in sync with them):")
            scenes.forEachIndexed { i, (start, end, texts) ->
                val (subtitle, visual) = texts
                appendLine(
                    "Scene ${i + 1}: start=${fmt(start)}s end=${fmt(end)}s " +
                        "| subtitle: \"$subtitle\" | visual: ${visual.ifBlank { "match the subtitle" }}",
                )
            }
        }
    }

    fun repairPrompt(html: String, errors: List<String>): String = buildString {
        appendLine("The HTML you returned failed validation with these errors:")
        errors.forEach { appendLine("- $it") }
        appendLine()
        appendLine("Fix ALL of these errors and return the complete corrected HTML file only. Keep the same style, engine usage and time contract.")
        appendLine("Previous HTML:")
        appendLine(html)
    }

    fun connectionTestPrompt(): String =
        "Reply with the single word: OK. Do not add anything else."

    private fun fmt(v: Double): String = String.format(java.util.Locale.US, "%.2f", v)
}
