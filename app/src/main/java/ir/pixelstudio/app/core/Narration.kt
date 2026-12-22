package ir.pixelstudio.app.core

/** One narration sentence and the time (seconds) when it starts in the animation. */
data class NarrationCue(val start: Double, val text: String)

sealed interface NarrationParse {
    /** The page has no window.__narration at all. The video stays silent. */
    data object Absent : NarrationParse
    data class Invalid(val reason: String) : NarrationParse
    data class Ok(val cues: List<NarrationCue>) : NarrationParse
}

/**
 * Extracts window.__narration from generated HTML.
 * The model writes it as a JavaScript array of objects: [{start: 0, text: "..."}, ...].
 * This parser accepts JS style (single quotes, unquoted keys) as well as strict JSON.
 */
object NarrationParser {
    private val narrationRegex = Regex("""window\s*\.\s*__narration\s*=""")
    private val durationRegex = Regex("""window\s*\.\s*__duration\s*=\s*([0-9]+(?:\.[0-9]+)?)""")
    private val numberRegex = Regex("""-?(?:[0-9]+(?:\.[0-9]*)?|\.[0-9]+)(?:[eE][+-]?[0-9]+)?""")

    private class ParseErr(message: String) : Exception(message)

    fun extractDurationSeconds(html: String): Double? =
        durationRegex.find(html)?.groupValues?.get(1)?.toDoubleOrNull()

    fun parse(html: String): NarrationParse {
        val m = narrationRegex.find(html) ?: return NarrationParse.Absent
        val after = html.substring(m.range.last + 1)
        val trimmed = after.trimStart()
        if (trimmed.isEmpty() || trimmed[0] != '[') {
            return NarrationParse.Invalid("window.__narration باید یک آرایه باشد (مثلاً [{start: 0, text: \"...\"}]).")
        }
        val open = after.length - trimmed.length
        val close = findMatching(after, open)
            ?: return NarrationParse.Invalid("آرایه window.__narration درست بسته نشده است.")
        val body = after.substring(open + 1, close)
        return parseArrayBody(body)
    }

    private fun parseArrayBody(body: String): NarrationParse {
        val cues = ArrayList<NarrationCue>()
        return try {
            var i = 0
            var itemIndex = 0
            while (i < body.length) {
                while (i < body.length && (body[i].isWhitespace() || body[i] == ',')) i++
                if (i >= body.length) break
                if (body[i] != '{') {
                    throw ParseErr("آیتم ${itemIndex + 1} آرایه __narration باید یک شیء {start, text} باشد.")
                }
                val end = findMatching(body, i)
                    ?: throw ParseErr("آیتم ${itemIndex + 1} آرایه __narration درست بسته نشده است.")
                cues += parseObject(body.substring(i + 1, end), itemIndex)
                itemIndex++
                i = end + 1
            }
            NarrationParse.Ok(cues)
        } catch (e: ParseErr) {
            NarrationParse.Invalid(e.message ?: "ساختار window.__narration نامعتبر است.")
        }
    }

    private fun parseObject(obj: String, itemIndex: Int): NarrationCue {
        val label = "آیتم ${itemIndex + 1}"
        var i = 0
        var start: Double? = null
        var text: String? = null
        while (i < obj.length) {
            while (i < obj.length && (obj[i].isWhitespace() || obj[i] == ',')) i++
            if (i >= obj.length) break
            val key: String
            if (obj[i] == '"' || obj[i] == '\'' || obj[i] == '`') {
                val (value, next) = readQuoted(obj, i)
                key = value
                i = next
            } else {
                val sb = StringBuilder()
                while (i < obj.length && (obj[i].isLetterOrDigit() || obj[i] == '_' || obj[i] == '$')) {
                    sb.append(obj[i]); i++
                }
                key = sb.toString()
                if (key.isEmpty()) throw ParseErr("$label: ساختار شیء نامعتبر است.")
            }
            while (i < obj.length && obj[i].isWhitespace()) i++
            if (i >= obj.length || obj[i] != ':') throw ParseErr("$label: بعد از «$key» علامت : پیدا نشد.")
            i++
            while (i < obj.length && obj[i].isWhitespace()) i++
            if (i >= obj.length) throw ParseErr("$label: مقدار «$key» خالی است.")
            when (key) {
                "start" -> {
                    val match = numberRegex.matchAt(obj, i)
                        ?: throw ParseErr("$label: مقدار start باید عدد باشد.")
                    start = match.value.toDoubleOrNull()
                        ?: throw ParseErr("$label: مقدار start عدد معتبر نیست.")
                    i = match.range.last + 1
                }
                "text" -> {
                    if (obj[i] != '"' && obj[i] != '\'' && obj[i] != '`') {
                        throw ParseErr("$label: مقدار text باید رشته متنی باشد.")
                    }
                    val (value, next) = readQuoted(obj, i)
                    text = value
                    i = next
                }
                else -> i = skipValue(obj, i)
            }
        }
        val s = start ?: throw ParseErr("$label: فیلد start پیدا نشد.")
        val t = text ?: throw ParseErr("$label: فیلد text پیدا نشد.")
        if (t.isBlank()) throw ParseErr("$label: متن روایت خالی است.")
        return NarrationCue(s, t)
    }

    private fun readQuoted(s: String, open: Int): Pair<String, Int> {
        val quote = s[open]
        val sb = StringBuilder()
        var i = open + 1
        while (i < s.length) {
            val c = s[i]
            if (c == '\\') {
                if (i + 1 >= s.length) throw ParseErr("رشته متنی درست بسته نشده است.")
                when (val n = s[i + 1]) {
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    '\\' -> sb.append('\\')
                    '\'' -> sb.append('\'')
                    '"' -> sb.append('"')
                    '`' -> sb.append('`')
                    'u' -> {
                        if (i + 5 >= s.length) throw ParseErr("کد یونیکد در رشته ناقص است.")
                        val code = s.substring(i + 2, i + 6).toIntOrNull(16)
                            ?: throw ParseErr("کد یونیکد «${s.substring(i + 2, i + 6)}» نامعتبر است.")
                        sb.append(code.toChar())
                        i += 4
                    }
                    else -> sb.append(n)
                }
                i += 2
            } else if (c == quote) {
                return sb.toString() to (i + 1)
            } else {
                sb.append(c)
                i++
            }
        }
        throw ParseErr("رشته متنی درست بسته نشده است.")
    }

    private fun skipValue(s: String, from: Int): Int {
        var i = from
        if (i >= s.length) return i
        val c = s[i]
        if (c == '"' || c == '\'' || c == '`') return readQuoted(s, i).second
        if (c == '{' || c == '[') {
            val end = findMatching(s, i) ?: throw ParseErr("مقدار داخل شیء درست بسته نشده است.")
            return end + 1
        }
        while (i < s.length && s[i] != ',' && !s[i].isWhitespace()) i++
        return i
    }

    /** Finds the matching closing bracket/brace for the opening one at [open], quote aware. */
    private fun findMatching(s: String, open: Int): Int? {
        val openCh = s[open]
        val closeCh = if (openCh == '{') '}' else ']'
        var depth = 0
        var quote = '\u0000'
        var i = open
        while (i < s.length) {
            val c = s[i]
            if (quote != '\u0000') {
                if (c == '\\') {
                    i += 2
                    continue
                }
                if (c == quote) quote = '\u0000'
            } else {
                when (c) {
                    '"', '\'', '`' -> quote = c
                    openCh -> depth++
                    closeCh -> {
                        depth--
                        if (depth == 0) return i
                    }
                }
            }
            i++
        }
        return null
    }
}
