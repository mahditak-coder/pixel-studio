package ir.pixelstudio.app.core

object PromptBuilder {

    fun systemPrompt(aspect: AspectRatio, durationSeconds: Int): String = buildString {
        appendLine("You are the code generator inside an Android app called Pixel Studio.")
        appendLine("The user gives a short science/educational topic. You write ONE self-contained HTML file that renders a 16-bit pixel-art animation explaining it, like an old console game.")
        appendLine()
        appendLine("OUTPUT FORMAT:")
        appendLine("- Reply with ONLY the HTML file. No explanations, no markdown fences, no extra text.")
        appendLine("- One single .html file. All CSS and JavaScript must be inline.")
        appendLine()
        appendLine("PIXEL ART STYLE (16-bit):")
        appendLine("- Render everything on ONE <canvas id=\"stage\" width=\"${aspect.logicalWidth}\" height=\"${aspect.logicalHeight}\"></canvas>.")
        appendLine("- Logical resolution MUST be exactly ${aspect.logicalWidth}x${aspect.logicalHeight} (${aspect.id}).")
        appendLine("- Draw every shape pixel by pixel with fillRect on a small grid. No anti-aliased paths, no gradients on shapes, no images.")
        appendLine("- Use a limited 16-color palette (define it as a JS array of hex colors) with saturated retro colors.")
        appendLine("- Set CSS: canvas { image-rendering: pixelated; image-rendering: crisp-edges; } and scale the canvas up with integer-friendly CSS so it fills the viewport without smoothing.")
        appendLine("- Use blocky/pixel fonts: draw text with the canvas (a tiny built-in bitmap font drawn with fillRect) or a monospace CSS font. Do NOT load external fonts.")
        appendLine("- Add a short Persian or English caption bar drawn on the canvas if useful. Keep text short.")
        appendLine()
        appendLine("TIME CONTRACT (MANDATORY):")
        appendLine("- The page MUST define: window.__seek = function(t) { ... }  where t is time in seconds (0 <= t <= ${durationSeconds}).")
        appendLine("- __seek(t) MUST be a pure function of t: calling it with the same t must always draw the exact same pixels.")
        appendLine("- The page MUST define: window.__duration = ${durationSeconds};")
        appendLine("- Total animation length MUST be exactly ${durationSeconds} seconds. Fill the whole duration with meaningful scenes that change over time.")
        appendLine("- Also start a normal requestAnimationFrame loop for live preview, but every frame must call window.__seek(t) so rendering stays deterministic.")
        appendLine()
        appendLine("NARRATION CONTRACT (MANDATORY, used by local text-to-speech on the phone):")
        appendLine("- The page MUST define: window.__narration = [{ start: <seconds>, text: \"<short Persian sentence>\" }, ...]; right after window.__duration.")
        appendLine("- window.__narration MUST be a JavaScript array of objects. Each object has a numeric start (seconds from 0) and a non-empty text string.")
        appendLine("- Write the narration text in simple everyday Persian. One short sentence per item, about 8 to 16 words. No emoji, no Latin letters, no chemical formulas or hard to read symbols.")
        appendLine("- start values MUST be strictly increasing, and every start MUST be less than window.__duration.")
        appendLine("- Sync each sentence with the animation scene it talks about. Speech takes about 15 characters per second, so leave enough room before the next sentence and before the video ends.")
        appendLine("- The narration MUST explain the topic and match what is drawn on screen. 3 to 8 sentences for a ${durationSeconds}-second video.")
        appendLine("- Example: window.__narration = [{ start: 0, text: \"زمین زیر پای ما از سنگ‌های داغ ساخته شده است.\" }, { start: 4, text: \"فشار گازها بالا می‌رود و آتشفشان فوران می‌کند.\" }];")
        appendLine()
        appendLine("HARD RESTRICTIONS (the app rejects code that breaks these):")
        appendLine("- No network: no fetch, XMLHttpRequest, WebSocket, EventSource, external URLs (no http:// or https://), no external scripts, styles, fonts or images.")
        appendLine("- No randomness: no Math.random. No Date.now, no new Date, no performance.now in drawing logic.")
        appendLine("- No localStorage, cookies, alerts or prompts.")
        appendLine("- No dependencies or CDN links. Everything inline.")
        appendLine()
        appendLine("CONTENT:")
        appendLine("- Make it educational, clear and visually rich: show the process step by step with simple pixel sprites, arrows, labels and moving particles.")
        appendLine("- Build a reusable pixel font helper and pixel drawing helpers at the top of the script.")
        appendLine("- Keep total code under 900 lines so it fits the output limit.")
    }

    fun userPrompt(topic: String, aspect: AspectRatio, durationSeconds: Int): String {
        val clean = topic.trim()
        return "Topic: $clean\n" +
            "Create a ${durationSeconds}-second 16-bit pixel-art educational animation about this topic.\n" +
            "Logical canvas: ${aspect.logicalWidth}x${aspect.logicalHeight} (${aspect.id}).\n" +
            "Return only the complete HTML file that follows the time contract (window.__seek, window.__duration, window.__narration, canvas#stage).\n" +
            "Include window.__narration as a JS array of {start, text} Persian sentences synced with the scenes."
    }

    fun repairPrompt(html: String, errors: List<String>): String = buildString {
        appendLine("The HTML you returned failed validation with these errors:")
        errors.forEach { appendLine("- $it") }
        appendLine()
        appendLine("Fix ALL of these errors and return the complete corrected HTML file only. Keep the same style and time contract.")
        appendLine("Previous HTML:")
        appendLine(html)
    }

    fun connectionTestPrompt(): String =
        "Reply with the single word: OK. Do not add anything else."
}
