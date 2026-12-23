package ir.pixelstudio.app.core

import java.util.Locale

/**
 * Persian text normalization helpers for subtitles, prompts and display.
 * Pure Kotlin, deterministic, no Android dependencies.
 */
object PersianText {
    private val persianDigits = charArrayOf('۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹')
    private val arabicDigits = charArrayOf('٠', '١', '٢', '٣', '٤', '٥', '٦', '٧', '٨', '٩')
    private val zwnj = '\u200C'

    private val ones = arrayOf(
        "صفر", "یک", "دو", "سه", "چهار", "پنج", "شش", "هفت", "هشت", "نه",
        "ده", "یازده", "دوازده", "سیزده", "چهارده", "پانزده", "شانزده", "هفده", "هجده", "نوزده",
    )
    private val tens = arrayOf("", "", "بیست", "سی", "چهل", "پنجاه", "شصت", "هفتاد", "هشتاد", "نود")
    private val hundreds = arrayOf("", "صد", "دویست", "سیصد", "چهارصد", "پانصد", "ششصد", "هفتصد", "هشتصد", "نهصد")
    private val scales = arrayOf("", "هزار", "میلیون", "میلیارد", "تریلیون")

    /** Converts Persian and Arabic digits to ASCII digits. */
    fun toAsciiDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (c in input) {
            val p = persianDigits.indexOf(c)
            val a = arabicDigits.indexOf(c)
            sb.append(
                when {
                    p >= 0 -> ('0' + p)
                    a >= 0 -> ('0' + a)
                    else -> c
                },
            )
        }
        return sb.toString()
    }

    /** Converts ASCII digits to Persian digits for display. */
    fun toPersianDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (c in input) sb.append(if (c in '0'..'9') persianDigits[c - '0'] else c)
        return sb.toString()
    }

    /** Character normalization: Arabic letters, diacritics, spaces and ZWNJ spacing. */
    fun normalizeCharacters(input: String): String {
        val sb = StringBuilder(input.length)
        for (raw in input) {
            val c = when (raw) {
                'ي', 'ى', 'ئ' -> if (raw == 'ئ') 'ئ' else 'ی'
                'ك' -> 'ک'
                'ة' -> 'ه'
                'أ', 'إ', 'ٱ' -> 'ا'
                'ؤ' -> 'و'
                'ك' -> 'ک'
                '\u0640' -> null // tatweel
                '\u200D' -> null // zero width joiner
                '\u200E', '\u200F', '\u202A', '\u202B', '\u202C', '\u202D', '\u202E' -> null
                '\u00A0' -> ' '
                else -> raw
            } ?: continue
            // Arabic diacritics (harakat) are kept only if the caller asks; remove by default.
            if (c.code in 0x064B..0x065F || c.code == 0x0670) continue
            sb.append(c)
        }
        var s = sb.toString()
        // ZWNJ must never have spaces around it, and never repeat.
        s = s.replace(Regex("\\s*\\u200C\\s*"), zwnj.toString())
        s = s.replace(Regex("\\u200C{2,}"), zwnj.toString())
        s = s.replace(Regex("[ \\t]+"), " ")
        s = s.replace(Regex(" ?\\n ?"), "\n")
        return s.trim()
    }

    /** Keeps ZWNJ for subtitles and display: normalized characters, no digit changes. */
    fun normalizeDisplay(input: String): String = normalizeCharacters(input)

    fun numberToPersianWords(value: Long): String {
        if (value == 0L) return ones[0]
        val negative = value < 0
        var n = if (negative) -value else value
        val parts = ArrayList<String>()
        var scaleIndex = 0
        while (n > 0 && scaleIndex < scales.size) {
            val group = (n % 1000).toInt()
            if (group > 0) {
                val words = threeDigitWords(group)
                val scale = scales[scaleIndex]
                parts.add(0, if (scale.isEmpty()) words else "$words $scale")
            }
            n /= 1000
            scaleIndex++
        }
        val body = parts.joinToString(" و ")
        return if (negative) "منهای $body" else body
    }

    private fun threeDigitWords(group: Int): String {
        val h = group / 100
        val rem = group % 100
        val parts = ArrayList<String>()
        if (h > 0) parts.add(hundreds[h])
        if (rem > 0) {
            if (rem < 20) {
                parts.add(ones[rem])
            } else {
                val t = rem / 10
                val o = rem % 10
                parts.add(if (o == 0) tens[t] else "${tens[t]} و ${ones[o]}")
            }
        }
        return parts.joinToString(" و ")
    }

    /** Converts ASCII digit runs (including decimals and thousands separators) to Persian words. */
    fun digitsToWords(input: String): String {
        val ascii = toAsciiDigits(input)
        val regex = Regex("""\d{1,3}(?:[,٬]\d{3})+(?:\.\d+)?|\d+(?:\.\d+)?""")
        return regex.replace(ascii) { m ->
            val token = m.value.replace(",", "").replace("٬", "")
            if (token.contains('.')) {
                val (intPart, fracPart) = token.split('.', limit = 2)
                val intValue = intPart.toLongOrNull() ?: return@replace m.value
                val fracWords = fracPart.map { ones[it - '0'] }.joinToString(" ")
                "${numberToPersianWords(intValue)} ممیز $fracWords"
            } else {
                token.toLongOrNull()?.let { numberToPersianWords(it) } ?: token
            }
        }
    }

    /** Splits subtitle text into visual word tokens. Tokens never break inside a word (ZWNJ safe). */
    fun subtitleTokens(input: String): List<String> {
        val clean = normalizeCharacters(input)
        if (clean.isEmpty()) return emptyList()
        return clean.split(Regex("\\s+")).filter { it.isNotEmpty() }
    }

    /** Ratio of Persian letters in the input text (for script checks and display). */
    fun persianLetterRatio(input: String): Double {
        val letters = input.filter { it.isLetter() }
        if (letters.isEmpty()) return 0.0
        val fa = letters.count { it.code in 0x0600..0x06FF }
        return fa.toDouble() / letters.length
    }
}
