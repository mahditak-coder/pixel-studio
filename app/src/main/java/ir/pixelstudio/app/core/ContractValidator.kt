package ir.pixelstudio.app.core

data class ContractResult(val valid: Boolean, val errors: List<String>) {
    val message: String get() = errors.joinToString("\n")
}

/** Validates that model output is ONE self-contained, deterministic HTML file that follows the time contract. */
object ContractValidator {

    const val MAX_HTML_CHARS = 500_000
    const val DURATION_TOLERANCE_SECONDS = 0.05

    private val canvasStageRegex = Regex("""<canvas\b[^>]*\bid\s*=\s*["']stage["']""", RegexOption.IGNORE_CASE)
    private val seekRegex = Regex("""window\.__seek\s*=""")
    private val durationRegex = Regex("""window\.__duration\s*=""")

    private data class Forbidden(val label: String, val pattern: Regex)

    private val forbidden = listOf(
        Forbidden("آدرس شبکه‌ای (http/https)", Regex("""https?://""", RegexOption.IGNORE_CASE)),
        Forbidden("آدرس پروتکل-نسبی (//)", Regex("""(?:src|href)\s*=\s*["']//""", RegexOption.IGNORE_CASE)),
        Forbidden("تگ script با src خارجی", Regex("""<script\b[^>]*\bsrc\s*=""", RegexOption.IGNORE_CASE)),
        Forbidden("تگ link خارجی", Regex("""<link\b""", RegexOption.IGNORE_CASE)),
        Forbidden("تگ img یا تصویر خارجی", Regex("""<img\b""", RegexOption.IGNORE_CASE)),
        Forbidden("@import در CSS", Regex("""@import\b""", RegexOption.IGNORE_CASE)),
        Forbidden("fetch یا درخواست شبکه", Regex("""\bfetch\s*\(""")),
        Forbidden("XMLHttpRequest", Regex("""XMLHttpRequest""")),
        Forbidden("WebSocket", Regex("""WebSocket""")),
        Forbidden("EventSource", Regex("""EventSource""")),
        Forbidden("sendBeacon", Regex("""sendBeacon""")),
        Forbidden("Math.random (تصادفی‌بودن)", Regex("""Math\.random""")),
        Forbidden("Date.now یا new Date (وابستگی به زمان واقعی)", Regex("""Date\.now|new\s+Date\b""")),
        Forbidden("performance.now (وابستگی به زمان واقعی)", Regex("""performance\.now""")),
        Forbidden("localStorage/sessionStorage", Regex("""localStorage|sessionStorage""")),
        Forbidden("document.cookie", Regex("""document\.cookie""")),
        Forbidden("alert/confirm/prompt", Regex("""\b(?:window\.)?(?:alert|confirm|prompt)\s*\(""")),
        Forbidden("import خارجی", Regex("""\bimport\s*\(|\bimportScripts\s*\(""")),
    )

    /** XML namespace URIs are identifiers, not network requests. */
    private val xmlNamespace = Regex("""https?://www\.w3\.org/[\w./#-]*""")

    fun validate(html: String, expectedDurationSeconds: Double? = null): ContractResult {
        val errors = mutableListOf<String>()
        val code = html.trim()
        if (code.isEmpty()) {
            return ContractResult(false, listOf("خروجی خالی است."))
        }
        if (code.length > MAX_HTML_CHARS) {
            errors += "کد خیلی بزرگ است (${code.length} کاراکتر، حد مجاز $MAX_HTML_CHARS)."
        }
        if (!code.contains("<html", ignoreCase = true) || !code.contains("</html>", ignoreCase = true)) {
            errors += "خروجی یک فایل HTML کامل نیست (تگ <html> یا </html> پیدا نشد)."
        }
        if (!code.contains("<script", ignoreCase = true)) {
            errors += "تگ <script> پیدا نشد."
        }
        if (!canvasStageRegex.containsMatchIn(code)) {
            errors += "عنصر <canvas id=\"stage\"> پیدا نشد."
        }
        if (!seekRegex.containsMatchIn(code)) {
            errors += "قرارداد زمان رعایت نشده: window.__seek = function(t) تعریف نشده است."
        }
        if (!durationRegex.containsMatchIn(code)) {
            errors += "قرارداد زمان رعایت نشده: window.__duration تعریف نشده است."
        } else {
            val duration = NarrationParser.extractDurationSeconds(code)
            if (duration == null) {
                errors += "مقدار window.__duration باید یک عدد ثابت باشد (مثلاً window.__duration = 30;)."
            } else {
                if (duration <= 0.0) {
                    errors += "مقدار window.__duration باید بزرگ‌تر از صفر باشد."
                }
                if (expectedDurationSeconds != null && kotlin.math.abs(duration - expectedDurationSeconds) > DURATION_TOLERANCE_SECONDS) {
                    errors += "مدت انیمیشن (${fmt(duration)} ثانیه) با مدت پروژه (${fmt(expectedDurationSeconds)} ثانیه) یکی نیست."
                }
            }
        }
        val scan = xmlNamespace.replace(code, "")
        for (f in forbidden) {
            if (f.pattern.containsMatchIn(scan)) {
                errors += "موارد ممنوع: ${f.label} پیدا شد."
            }
        }
        validateNarration(code, errors)
        return ContractResult(errors.isEmpty(), errors)
    }

    /**
     * window.__narration is optional: without it the video stays silent.
     * When it is present it must be an array of {start, text} with strictly increasing numeric starts,
     * non-empty text, and start < window.__duration.
     */
    private fun validateNarration(code: String, errors: MutableList<String>) {
        when (val parsed = NarrationParser.parse(code)) {
            is NarrationParse.Absent -> Unit
            is NarrationParse.Invalid -> {
                errors += "قرارداد روایت رعایت نشده: ${parsed.reason}"
            }
            is NarrationParse.Ok -> {
                val duration = NarrationParser.extractDurationSeconds(code) ?: return
                var previous = Double.NEGATIVE_INFINITY
                for ((index, cue) in parsed.cues.withIndex()) {
                    val label = "آیتم ${index + 1} روایت"
                    if (cue.text.isBlank()) {
                        errors += "$label: متن روایت خالی است."
                    }
                    if (cue.start < 0.0) {
                        errors += "$label: start منفی است (${fmt(cue.start)})."
                    }
                    if (cue.start >= duration) {
                        errors += "$label: start (${fmt(cue.start)}) باید کمتر از window.__duration (${fmt(duration)}) باشد."
                    }
                    if (cue.start <= previous) {
                        errors += "$label: start باید اکیداً صعودی باشد (${fmt(cue.start)} بعد از ${fmt(previous)})."
                    }
                    previous = cue.start
                }
            }
        }
    }

    private fun fmt(v: Double): String =
        if (!v.isInfinite() && v == Math.floor(v)) v.toLong().toString() else v.toString()

    /** Extracts the HTML document from model text (removes markdown fences and surrounding prose). */
    fun extractHtml(raw: String): String {
        var s = raw.trim()
        val fence = Regex("""```(?:html|HTML)?\s*\n([\s\S]*?)```""")
        val m = fence.find(s)
        if (m != null) s = m.groupValues[1].trim()
        val lower = s.lowercase()
        val starts = listOf(lower.indexOf("<!doctype html"), lower.indexOf("<html")).filter { it >= 0 }
        val start = starts.minOrNull()
        val end = lower.lastIndexOf("</html>")
        if (start != null && end > start) {
            s = s.substring(start, end + "</html>".length)
        }
        return s.trim()
    }
}
