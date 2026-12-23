package ir.pixelstudio.app.core

import java.util.Locale

/**
 * Persian text normalization for speech, subtitles and prompts.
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

    /** Abbreviations and symbols that Persian TTS engines read badly. */
    private val pronunciation = linkedMapOf(
        "DNA" to "دی ان ای",
        "RNA" to "آر ان ای",
        "ATP" to "ای تی پی",
        "ADP" to "ای دی پی",
        "PH" to "پی اچ",
        "CPU" to "سی پی یو",
        "GPU" to "جی پی یو",
        "AI" to "ای آی",
        "H2O" to "اچ دو او",
        "CO2" to "سی او دو",
        "O2" to "او دو",
        "N2" to "ان دو",
        "H2" to "اچ دو",
        "UVA" to "یو وی ای",
        "UVB" to "یو وی بی",
        "NASA" to "ناسا",
        "LCD" to "ال سی دی",
        "LED" to "ال ای دی",
        "HDMI" to "اچ دی ام آی",
        "USB" to "یو اس بی",
    ).mapKeys { it.key.lowercase(Locale.US) }

    /** Symbol and unit expansions applied before reading digits. Order matters. */
    private val symbolUnits = listOf(
        "°C" to " درجه سانتی‌گراد",
        "℃" to " درجه سانتی‌گراد",
        "°F" to " درجه فارنهایت",
        "°" to " درجه",
        "%" to " درصد",
        " km/h" to " کیلومتر بر ساعت",
        "km/h" to " کیلومتر بر ساعت",
        "m/s" to " متر بر ثانیه",
        "×" to " ضربدر ",
        "÷" to " تقسیم بر ",
        "+" to " به اضافه ",
        "=" to " مساوی است با ",
        "→" to " به ",
        "→" to " به ",
        "≤" to " کمتر یا مساوی ",
        "≥" to " بیشتر یا مساوی ",
    )

    private val unitWords = listOf(
        "کیلومتر بر ساعت", "کیلومتر", "متر", "سانتی‌متر", "میلی‌متر", "میکرومتر", "نانومتر",
        "کیلوگرم", "میلی‌گرم", "میکروگرم", "گرم", "تن",
        "میلی‌لیتر", "لیتر", "دسی‌لیتر",
        "میلی‌ثانیه", "ثانیه", "دقیقه", "ساعت", "روز", "سال", "سال نوری",
        "درجه سانتی‌گراد", "درجه فارنهایت", "درجه", "درصد", "هکتار", "متر مربع", "کیلومتر مربع",
        "ژول", "کیلوژول", "وات", "کیلووات", "ولت", "آمپر", "اهم", "نیوتن", "پاسکال", "هرتز", "کیلوهرتز",
    ).sortedByDescending { it.length }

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

    /** Expands unit symbols after a number and known Latin abbreviations. */
    fun expandUnitsAndAbbreviations(input: String): String {
        var s = input
        for ((symbol, replacement) in symbolUnits) {
            s = s.replace(symbol, replacement)
        }
        // "5km" or "5 km" -> number words + unit name
        val unitRegex = Regex(
            """(\d+(?:[.,]\d+)?)\s*(""" + unitWords.joinToString("|") { Regex.escape(it) } + """)""",
        )
        s = unitRegex.replace(s) { m -> "${m.groupValues[1]} ${m.groupValues[2]}" }
        // Latin abbreviations as whole words (case-insensitive), with optional plural s.
        val wordRegex = Regex("""[A-Za-z][A-Za-z0-9]*""")
        s = wordRegex.replace(s) { m ->
            val lower = m.value.lowercase(Locale.US)
            pronunciation[lower]
                ?: pronunciation[lower.removeSuffix("s")]
                ?: m.value
        }
        return s
    }

    /**
     * Full normalization used before TTS synthesis.
     * Persian words stay Persian; numbers become Persian words; units and abbreviations are spoken.
     */
    fun normalizeForSpeech(input: String): String {
        var s = normalizeCharacters(input)
        s = expandUnitsAndAbbreviations(s)
        s = digitsToWords(s)
        s = s.replace(Regex("[ \\t]+"), " ").trim()
        return s
    }

    /** Splits subtitle text into visual word tokens. Tokens never break inside a word (ZWNJ safe). */
    fun subtitleTokens(input: String): List<String> {
        val clean = normalizeCharacters(input)
        if (clean.isEmpty()) return emptyList()
        return clean.split(Regex("\\s+")).filter { it.isNotEmpty() }
    }

    /** Characters allowed in a "mostly Persian" narration sentence (for script checks). */
    fun persianLetterRatio(input: String): Double {
        val letters = input.filter { it.isLetter() }
        if (letters.isEmpty()) return 0.0
        val fa = letters.count { it.code in 0x0600..0x06FF }
        return fa.toDouble() / letters.length
    }
}
