package ir.pixelstudio.app.tts

import ir.pixelstudio.app.core.PersianText

/**
 * Pure-Kotlin Persian grapheme-to-phoneme converter.
 *
 * Output only contains characters accepted by the vits-piper
 * fa_IR-amir-medium model (`tokens.txt`, 157 tokens). The notation
 * follows the espeak-ng `fa` IPA output the model was trained on:
 * short vowels a e o, long vowels ɑ i u, consonants
 * p b t d k ɡ f v s z ʃ ʒ x h q1 tʃ dʒ m n l r j ʔ,
 * and the primary stress mark ˈ (U+02C8).
 *
 * ق and غ map to "q1" (q plus the default tone symbol "1"), as
 * espeak-ng `dictsource/fa_rules` emits them; both q and 1 are tokens.
 */
object PersianG2p {
    /** BOS token of the model (`^`, id 1). */
    const val BOS = "^"

    /** EOS token of the model (`$`, id 2). */
    const val EOS = "$"

    /** Padding token inserted between phonemes (id 0). */
    const val PAD = "_"

    /** Space token (id 3), used between words. */
    const val SPACE = " "

    /** Primary stress mark (id 120). */
    const val STRESS = "ˈ"

    private const val GH = "q1"
    private const val GAF = 'ɡ'
    private const val ZWNJ = '\u200C'

    /**
     * Every character this G2P can emit. Each one exists in `tokens.txt`
     * and `phoneme_id_map` of fa_IR-amir-medium.
     */
    val MODEL_PHONEMES: Set<Char> = setOf(
        'a', 'e', 'o',
        'ɑ', 'i', 'u',
        'p', 'b', 't', 'd', 'k', GAF, 'f', 'v', 's', 'z', 'ʃ', 'ʒ', 'x', 'h', 'q', '1',
        'm', 'n', 'l', 'r', 'j', 'ʔ', 'ˈ',
    )

    /**
     * Data-driven exception map: normalized Persian word -> exact phoneme string.
     * To extend, add `"word" to "phonemes"`. Keys are normalized Persian text
     * with no diacritics; values use only [MODEL_PHONEMES].
     */
    val EXCEPTIONS: Map<String, String> = mapOf(
        // Closed-class and function words
        "و" to "ˈo",
        "از" to "ˈaz",
        "است" to "ˈast",
        "اگر" to "ˈaɡar",
        "اما" to "ɑmˈɑ",
        "این" to "ˈin",
        "آن" to "ˈɑn",
        "او" to "ˈu",
        "ای" to "ˈej",
        "یک" to "jˈek",
        "به" to "bˈe",
        "که" to "kˈe",
        "چه" to "tʃˈe",
        "نه" to "nˈa",
        "ده" to "dˈe",
        "هم" to "hˈam",
        "من" to "mˈan",
        "تو" to "tˈo",
        "ما" to "mˈɑ",
        "را" to "rˈɑ",
        "با" to "bˈɑ",
        "تا" to "tˈɑ",
        "در" to "dˈar",
        "بر" to "bˈar",
        "می" to "mˈi",
        "نمی" to "nemˈi",
        "دو" to "dˈo",
        "نو" to "nˈow",
        "بی" to "bˈi",
        "سی" to "sˈi",
        "فی" to "fˈi",
        "چی" to "tʃˈi",
        // Common short-vowel words (unwritten vowels in Persian script)
        "گل" to "ɡˈol",
        "دل" to "dˈel",
        "شیر" to "ʃˈir",
        "روز" to "rˈuz",
        "کتاب" to "ketˈɑb",
        "ساده" to "sɑdˈe",
        "سلام" to "salˈɑm",
        "دنیا" to "donjˈɑ",
        "شما" to "ʃomˈɑ",
        "چطور" to "tʃetˈor",
        "خوب" to "xˈub",
        "خوش" to "xˈoʃ",
        "خود" to "xˈod",
        "خون" to "xˈun",
        "خوردن" to "xordˈan",
        "خورد" to "xˈord",
        "خواهر" to "xɑhˈar",
        "خواب" to "xˈɑb",
        "خویش" to "xˈiʃ",
        "خواهم" to "xɑhˈam",
        "خواهی" to "xɑhˈi",
        "خواهد" to "xɑhˈad",
        "تهران" to "tehrˈɑn",
        "پدر" to "pedˈar",
        "مادر" to "mɑdˈar",
        "برادر" to "barɑdˈar",
        "دختر" to "doxtˈar",
        "درخت" to "derˈaxt",
        "امروز" to "emrˈuz",
        "اسم" to "ˈesm",
        "آزمایش" to "ɑzmɑjˈeʃ",
        "ساعت" to "sɑʔˈat",
        "پژوهش" to "paʒuhˈeʃ",
        "دانش" to "dɑnˈeʃ",
        "دانشگاه" to "dɑneʃɡˈɑh",
        "قرمز" to "q1ermˈez",
        "مرغ" to "mˈorq1",
        "مردم" to "mardˈom",
        "بزرگ" to "bozˈorɡ",
        "قشنگ" to "q1aʃˈanɡ",
        "مدرسه" to "madresˈe",
        "میوه" to "mivˈe",
        "خیلی" to "xejlˈi",
        "میدان" to "mejdˈɑn",
        "علی" to "ʔalˈi",
        "میمون" to "mejmˈun",
        "کیک" to "kˈejk",
        "پایه" to "pɑjˈe",
        "سایه" to "sɑjˈe",
        "مایه" to "mɑjˈe",
        "آفتاب" to "ɑftˈɑb",
        "هوانوردی" to "havɑnvardˈi",
        // Common verb forms (می‌ / نمی‌ prefixes and irregular stems)
        "می‌رود" to "mirˈɑvad",
        "می‌روم" to "mirˈɑvam",
        "می‌آید" to "miʔɑjˈad",
        "می‌شود" to "miʃˈavad",
        "می‌کند" to "mikˈonad",
        "می‌گوید" to "miɡujˈad",
        "می‌خواهد" to "mixɑhˈad",
        "می‌تواند" to "mitɑvˈɑnad",
        "می‌بینم" to "mibinˈam",
        "نمی‌رود" to "nemirˈɑvad",
        "نمی‌شود" to "nemiʃˈavad",
        "نمی‌کند" to "nemikˈonad",
        "نمی‌توانم" to "nemitɑvˈɑnam",
        "می‌توانم" to "mitɑvˈɑnam",
        "شود" to "ʃˈavad",
        "رود" to "rˈud",
        "بود" to "bˈud",
        "کند" to "kˈonad",
        "گفت" to "ɡˈoft",
        "رفت" to "rˈaft",
        "داد" to "dˈɑd",
        "دید" to "dˈid",
        "آمد" to "ʔɑmˈad",
    )

    /** Returns true when [c] is a phoneme character accepted by the model. */
    fun isModelPhoneme(c: Char): Boolean = c in MODEL_PHONEMES

    /** Returns true when every character of [phonemes] is a model token (spaces allowed). */
    fun isValidPhonemeString(phonemes: String): Boolean =
        phonemes.all { it == ' ' || it in MODEL_PHONEMES }

    /**
     * Converts normalized Persian text to a model phoneme string.
     * Words are separated by a single space; punctuation is dropped.
     * Returns an empty string when the input has no Persian letters.
     */
    fun phonemize(text: String): String {
        val normalized = PersianText.normalizeForSpeech(text)
        val words = normalized.split(Regex("\\s+"))
            .map { stripPunctuation(it) }
            .filter { it.isNotEmpty() }
        return words.map { phonemizeToken(it) }.filter { it.isNotEmpty() }.joinToString(SPACE)
    }

    /** Converts one Persian word (no spaces) to phonemes. Arabic letters are normalized first. */
    fun phonemizeWord(word: String): String =
        phonemizeToken(stripPunctuation(PersianText.normalizeCharacters(word)))

    /** Builds the model id sequence: BOS, then each phoneme id + PAD, then EOS. */
    fun toModelIds(phonemes: String, phonemeIds: Map<Char, Int>, padId: Int = 0): List<Long> {
        val ids = ArrayList<Long>(phonemes.length * 2 + 2)
        ids.add(phonemeIds.getValue(BOS.first()).toLong())
        for (c in phonemes) {
            val id = phonemeIds[c] ?: throw IllegalArgumentException("Unknown phoneme: $c")
            ids.add(id.toLong())
            ids.add(padId.toLong())
        }
        ids.add(phonemeIds.getValue(EOS.first()).toLong())
        return ids
    }

    private fun phonemizeToken(token: String): String {
        if (token.isEmpty()) return ""
        EXCEPTIONS[token]?.let { return it }
        if (token.indexOf(ZWNJ) >= 0) {
            val parts = token.split(ZWNJ).filter { it.isNotEmpty() }
            return parts.joinToString("") { part -> EXCEPTIONS[part] ?: rules(part) }
        }
        return rules(token)
    }

    /** Strips punctuation and any character that is not a Persian letter or ZWNJ. */
    private fun stripPunctuation(input: String): String {
        val sb = StringBuilder(input.length)
        for (c in input) {
            if (isPersianLetter(c) || c == ZWNJ) sb.append(c)
        }
        return sb.toString()
    }

    private fun isPersianLetter(c: Char): Boolean = c in '\u0621'..'\u063A' || c in '\u0641'..'\u064A' || c == '\u0671' || c == '\u067E' || c == '\u0686' || c == '\u0698' || c == '\u06A9' || c == '\u06AF' || c == '\u06CC' || c == '\u0629' || c == '\u06C0'

    private class Unit(@JvmField val text: String, @JvmField val vowel: Boolean)

    private fun isVowelLetter(c: Char): Boolean = c == 'ا' || c == 'آ' || c == 'و' || c == 'ی' || c == 'ه'

    /** Rule-based fallback for words that are not in [EXCEPTIONS]. */
    private fun rules(word: String): String {
        val letters = word.toCharArray()
        val n = letters.size
        val units = ArrayList<Unit>(n * 2)
        fun vowel(v: String) = units.add(Unit(v, true))
        fun cons(c: String) = units.add(Unit(c, false))

        var i = 0
        while (i < n) {
            val c = letters[i]
            val prev = if (i > 0) letters[i - 1] else null
            val next = if (i + 1 < n) letters[i + 1] else null
            when (c) {
                'آ' -> vowel("ɑ")
                'ا' -> {
                    if (i == 0 && next == 'ی' && n > 2) {
                        // Word-initial "ای" is the long vowel i (ایران, ایمان).
                        vowel("i")
                        i += 2
                        continue
                    }
                    if (i == 0 && next != null && !isVowelLetter(next)) {
                        // Word-initial alef without madd is a short vowel (ابر, اصل).
                        vowel("a")
                    } else {
                        vowel("ɑ")
                    }
                }
                'و' -> {
                    if (prev == 'خ' && next == 'ا') {
                        // Silent vav in خوا (خواب, خواهر, خواستن).
                    } else if (i == 0) {
                        cons("v")
                    } else if (next == 'ا' || next == 'آ') {
                        cons("v")
                    } else {
                        vowel("u")
                    }
                }
                'ی' -> {
                    if (isConsonantYah(i == 0, prev)) {
                        cons("j")
                    } else if (i == n - 1 && prev != null && !isVowelLetter(prev) && n <= 3) {
                        // Short word-final ی is the diphthong ey (کی, پی, نی).
                        vowel("e")
                        cons("j")
                    } else if (next == 'ا' || next == 'آ' || next == 'ی') {
                        // ی before another vowel is a long i plus a glide j.
                        vowel("i")
                        cons("j")
                    } else {
                        vowel("i")
                    }
                }
                'ه' -> {
                    if (i == n - 1 && prev != null && !isVowelLetter(prev)) {
                        vowel("e") // final ه after a consonant: خانه, نامه, ساده
                    } else {
                        cons("h") // ماه, راه, کوه, شهر, بهار
                    }
                }
                'ع', 'ء' -> cons("ʔ")
                'غ', 'ق' -> cons(GH)
                'ج' -> cons("dʒ")
                'چ' -> cons("tʃ")
                'گ' -> cons(GAF.toString())
                else -> {
                    val p = consonant(c)
                    if (p != null) cons(p)
                }
            }
            i++
        }

        val withShortVowels = insertShortVowels(units)
        return applyStress(withShortVowels)
    }

    /**
     * ی is the consonant j at word start, after a vowel letter (روی, پایان),
     * or as the second element of a vowel-plus-y glide.
     */
    private fun isConsonantYah(start: Boolean, prev: Char?): Boolean {
        if (start) return true
        return prev == 'ا' || prev == 'آ' || prev == 'و'
    }

    private fun consonant(c: Char): String? = when (c) {
        'ب' -> "b"
        'پ' -> "p"
        'ت', 'ط' -> "t"
        'ث', 'س', 'ص' -> "s"
        'ح' -> "h"
        'خ' -> "x"
        'د' -> "d"
        'ذ', 'ز', 'ض', 'ظ' -> "z"
        'ر' -> "r"
        'ژ' -> "ʒ"
        'ش' -> "ʃ"
        'ف' -> "f"
        'ک' -> "k"
        'ل' -> "l"
        'م' -> "m"
        'ن' -> "n"
        else -> null
    }

    /**
     * Inserts the unwritten short vowel 'a' between two consonants when the
     * second consonant is not the last unit of the word. A final cluster of
     * two consonants is kept (درد -> dard, شهر -> shahr). Every inserted vowel
     * is a model token.
     */
    private fun insertShortVowels(input: List<Unit>): List<Unit> {
        val out = ArrayList<Unit>(input.size * 2)
        var prevConsonant = false
        for ((index, unit) in input.withIndex()) {
            if (!unit.vowel && prevConsonant) {
                val isLast = index == input.size - 1
                if (!isLast) out.add(Unit("a", true))
            }
            out.add(unit)
            prevConsonant = !unit.vowel
        }
        return out
    }

    /** Places the primary stress mark before the last vowel of the word. */
    private fun applyStress(units: List<Unit>): String {
        val stressIndex = units.indexOfLast { it.vowel }
        val sb = StringBuilder()
        for ((index, unit) in units.withIndex()) {
            if (index == stressIndex) sb.append(STRESS)
            sb.append(unit.text)
        }
        return sb.toString()
    }
}
