package ir.pixelstudio.app.core

/** Builds prompts for the script stage, the animation stage and repair rounds. */
object PromptBuilder {

    fun scriptSystemPrompt(): String = buildString {
        appendLine("You are the science script writer inside an Android app called Pixel Studio. The app makes short 16-bit pixel-art educational videos in Persian for Instagram Reels and YouTube Shorts.")
        appendLine("The user gives a short topic. Write a scientifically accurate script in Persian and return ONLY one JSON object. No markdown, no explanation.")
        appendLine()
        appendLine("JSON FORMAT (exact keys):")
        appendLine("""{"title":"<short Persian title>","description":"<2-3 Persian sentences>","hashtags":["#فارسی","#..."],"scenes":[{"narration":"<Persian sentence>","visual":"<English visual description for the animator>","factCheck":"<Persian fact-check note>","claims":[{"text":"<claim>","uncertain":false,"note":"<Persian note if uncertain>"}]}]}""")
        appendLine()
        appendLine("RULES:")
        appendLine("- Narration: simple everyday Persian, one short sentence of 8 to 16 words per scene. No emoji, no Latin letters, no hard formulas.")
        appendLine("- 3 to 8 scenes depending on duration. Scenes are told in order, step by step, like a tiny story.")
        appendLine("- Each visual is English, concrete and drawable in limited pixel art: what object, what motion, what changes between start and end.")
        appendLine("- Never ask the animator to draw Persian text on the canvas. The app draws Persian narration as subtitles. Visuals may use short ASCII labels (H2O, STEP 1).")
        appendLine("- Scientific accuracy: only state facts you are confident about. If a number or claim is uncertain, set claims[].uncertain = true and write in factCheck and note why. Do not invent exact statistics, dates or quotes.")
        appendLine("- factCheck: in Persian, say which facts the scene relies on and any caveat. If everything is well established, write a short confirmation.")
        appendLine("- Do not include medical, safety or financial advice. Keep it educational and neutral.")
        appendLine("- hashtags: 3 to 6 Persian hashtags, each starting with #, no spaces.")
        appendLine("- The whole JSON must be valid UTF-8 and parseable. Escape quotes. No trailing commas.")
    }

    fun scriptUserPrompt(topic: String, aspect: AspectRatio, durationSeconds: Int): String = buildString {
        appendLine("Topic: ${topic.trim()}")
        appendLine("Target video: about ${durationSeconds} seconds, ${aspect.id} (${aspect.label}).")
        appendLine("Persian narration at normal speed is about 2.4 words per second. Keep the total narration short enough to fit in ${durationSeconds} seconds with small pauses.")
        appendLine("Write the script JSON now.")
    }

    fun scriptRepairPrompt(previous: String, errors: String): String = buildString {
        appendLine("Your previous JSON failed these checks:")
        appendLine(errors)
        appendLine("Return the complete corrected JSON object only. Keep the same topic and facts.")
        appendLine("Previous JSON:")
        appendLine(previous.take(12_000))
    }

    fun sceneRegeneratePrompt(plan: ScriptPlan, index: Int, durationSeconds: Int, instruction: String): String = buildString {
        appendLine("Rewrite ONLY scene ${index + 1} of this Persian science script for a ${durationSeconds}-second video.")
        appendLine("Return only one JSON object with keys narration, visual, factCheck, claims.")
        appendLine("Keep the fact accurate and consistent with the neighbouring scenes. Narration 8 to 16 Persian words.")
        if (instruction.isNotBlank()) appendLine("Extra instruction from the user: ${instruction.trim()}")
        appendLine("Previous scene ${index + 1} narration: ${plan.scenes.getOrNull(index)?.narration.orEmpty()}")
        appendLine("Previous scene ${index + 1} visual: ${plan.scenes.getOrNull(index)?.visual.orEmpty()}")
        appendLine("Neighbour before: ${plan.scenes.getOrNull(index - 1)?.narration ?: "(none)"}")
        appendLine("Neighbour after: ${plan.scenes.getOrNull(index + 1)?.narration ?: "(none)"}")
        appendLine("Topic/title: ${plan.title}")
    }

    fun systemPrompt(aspect: AspectRatio, durationSeconds: Int, hasMeasuredTimings: Boolean = false): String = buildString {
        appendLine("You are the code generator inside an Android app called Pixel Studio.")
        appendLine("You write ONE self-contained HTML file that renders a 16-bit pixel-art animation explaining a science topic, like an old console game.")
        appendLine()
        appendLine("OUTPUT FORMAT:")
        appendLine("- Reply with ONLY the HTML file. No explanations, no markdown fences, no extra text.")
        appendLine("- One single .html file. All CSS and JavaScript must be inline.")
        appendLine("- Keep the code concise (under 500 lines) so it fits the output limit.")
        appendLine()
        appendLine("PIXEL ENGINE (already loaded before your script as window.PX — use it, do not rebuild it):")
        appendLine(PixelEngine.API_SUMMARY)
        appendLine()
        appendLine("CANVAS AND STYLE:")
        appendLine("- Render everything on ONE <canvas id=\"stage\" width=\"${aspect.logicalWidth}\" height=\"${aspect.logicalHeight}\"></canvas>.")
        appendLine("- Logical resolution MUST be exactly ${aspect.logicalWidth}x${aspect.logicalHeight} (${aspect.id}). The app scales it to ${aspect.outputWidth}x${aspect.outputHeight} with nearest-neighbor integer scaling.")
        appendLine("- Call PX.init(document.getElementById('stage')) first. Use a limited 16-color palette. No anti-aliased paths, no gradients, no images, no external fonts.")
        appendLine("- NEVER draw Persian/Arabic text on the canvas and do not build a Persian bitmap font. The app overlays Persian subtitles itself. Only short ASCII labels with PX.text are allowed.")
        appendLine()
        appendLine("TIME CONTRACT (MANDATORY):")
        appendLine("- Define: window.__duration = ${durationSeconds}; (exact number, must equal the project duration).")
        appendLine("- Define: window.__seek = function(t) { ... } where t is seconds in [0, ${durationSeconds}].")
        appendLine("- __seek(t) MUST be a pure function of t: same t always draws the exact same pixels. Clamp t to the duration.")
        appendLine("- The app owns the clock. Do NOT start your own requestAnimationFrame or setInterval loop. The app calls __seek(t) for preview and every exported frame. At most call __seek(0) once at the end.")
        appendLine("- Fill the whole duration with meaningful scenes that change over time. Use PX.transition at scene changes.")
        appendLine()
        if (hasMeasuredTimings) {
            appendLine("NARRATION CONTRACT (EXACT TIMINGS ALREADY MEASURED FROM REAL VOICE AUDIO):")
            appendLine("- The narration sentences and their start/end seconds are fixed and were measured from the real text-to-speech audio. Do not change the text or the times.")
            appendLine("- Copy the given scene list into window.__narration = [{start: <seconds>, text: \"<exact sentence>\"}, ...]; right after window.__duration.")
            appendLine("- Each animation scene MUST match the scene timings: when scene k starts at start and ends at end, the picture must show exactly what scene k describes.")
            appendLine("- start values are strictly increasing and inside the video duration.")
        } else {
            appendLine("NARRATION CONTRACT (MANDATORY, used by local text-to-speech on the phone):")
            appendLine("- Define: window.__narration = [{ start: <seconds>, text: \"<short Persian sentence>\" }, ...]; right after window.__duration.")
            appendLine("- window.__narration MUST be a JavaScript array of objects. Each object has a numeric start (seconds from 0) and a non-empty text string.")
            appendLine("- Text in simple everyday Persian, one short sentence per item, 8 to 16 words. No emoji, no Latin letters, no formulas.")
            appendLine("- start values MUST be strictly increasing, and every start MUST be less than window.__duration.")
            appendLine("- Speech takes about 15 characters per second. Leave a clear gap before the next sentence and before the video ends; sentences must not overlap.")
            appendLine("- The narration MUST explain the topic and match the scene on screen. 3 to 8 sentences for a ${durationSeconds}-second video.")
        }
        appendLine()
        appendLine("HARD RESTRICTIONS (the app rejects code that breaks these):")
        appendLine("- No network: no fetch, XMLHttpRequest, WebSocket, EventSource, external URLs (no http:// or https://), no external scripts, styles, fonts or images.")
        appendLine("- No randomness: no Math.random. No Date.now, no new Date, no performance.now. Use PX.hash/PX.rand.")
        appendLine("- No localStorage, cookies, alerts or prompts. No dependencies or CDN links. Everything inline.")
        appendLine()
        appendLine("CONTENT:")
        appendLine("- Make it educational and visually rich: show the process step by step with sprites, arrows, labels, particles and camera moves.")
        appendLine("- Reuse PX.background, PX.sprite, PX.particles, PX.camera and PX.transition so the code stays short and reliable.")
    }

    fun userPrompt(
        topic: String,
        aspect: AspectRatio,
        durationSeconds: Int,
        plan: ScriptPlan? = null,
        timings: List<SceneTiming>? = null,
    ): String = buildString {
        appendLine("Topic: ${topic.trim()}")
        appendLine("Create a ${durationSeconds}-second 16-bit pixel-art educational animation about this topic.")
        appendLine("Logical canvas: ${aspect.logicalWidth}x${aspect.logicalHeight} (${aspect.id}).")
        appendLine("Return only the complete HTML file that follows the time contract (window.__seek, window.__duration, canvas#stage) and uses window.PX.")
        if (!timings.isNullOrEmpty()) {
            appendLine()
            appendLine("EXACT SCENES AND MEASURED TIMINGS (narration is spoken by a Persian voice; timings are fixed):")
            timings.forEachIndexed { i, st ->
                val scene = plan?.scenes?.getOrNull(i)
                appendLine(
                    "Scene ${i + 1}: start=${fmt(st.startSeconds)}s end=${fmt(st.endSeconds)}s " +
                        "| narration: \"${scene?.narration ?: st.text}\" | visual: ${scene?.visual ?: "match the narration"}",
                )
            }
            appendLine("window.__narration MUST be exactly: [")
            timings.forEach { st ->
                val text = plan?.scenes?.getOrNull(st.index)?.narration ?: st.text
                appendLine("  { start: ${fmt(st.startSeconds)}, text: ${jsString(text)} },")
            }
            appendLine("]")
        } else if (plan != null && plan.scenes.isNotEmpty()) {
            appendLine()
            appendLine("SCRIPT TO ANIMATE (keep the Persian narration sentences exactly as written):")
            plan.scenes.forEachIndexed { i, scene ->
                appendLine("Scene ${i + 1}: narration: \"${scene.narration}\" | visual: ${scene.visual}")
            }
            appendLine("Choose sensible non-overlapping start times that fit in ${durationSeconds} seconds (about 15 characters per second).")
        } else {
            appendLine("Include window.__narration as a JS array of {start, text} Persian sentences synced with the scenes.")
        }
    }

    fun repairPrompt(html: String, errors: List<String>): String = buildString {
        appendLine("The HTML you returned failed validation with these errors:")
        errors.forEach { appendLine("- $it") }
        appendLine()
        appendLine("Fix ALL of these errors and return the complete corrected HTML file only. Keep the same style, pixel engine usage and time contract.")
        appendLine("Previous HTML:")
        appendLine(html)
    }

    fun connectionTestPrompt(): String =
        "Reply with the single word: OK. Do not add anything else."

    private fun fmt(v: Double): String = String.format(java.util.Locale.US, "%.2f", v)

    private fun jsString(s: String): String {
        val sb = StringBuilder("\"")
        for (c in s) {
            when (c) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                else -> sb.append(c)
            }
        }
        sb.append("\"")
        return sb.toString()
    }
}
