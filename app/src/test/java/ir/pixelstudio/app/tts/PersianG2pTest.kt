package ir.pixelstudio.app.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [PersianG2p].
 *
 * The expected phoneme strings are checked against the exact token list of
 * fa_IR-amir-medium (`app/src/test/resources/fa_IR-amir-medium.tokens.txt`,
 * a copy of the model's `tokens.txt`, 157 tokens).
 */
class PersianG2pTest {
    private val tokens: Map<String, Int> by lazy {
        val stream = javaClass.getResourceAsStream("/fa_IR-amir-medium.tokens.txt")
            ?: error("missing tokens resource")
        stream.bufferedReader(Charsets.UTF_8).readLines()
            .map { it.trimEnd('\r') }
            .filter { it.isNotEmpty() }
            .associate { line ->
                val idx = line.lastIndexOf(' ')
                line.substring(0, idx) to line.substring(idx + 1).toInt()
            }
    }

    private fun assertAllModelTokens(phonemes: String) {
        for (c in phonemes) {
            assertTrue("character '$c' is not a model token", tokens.containsKey(c.toString()))
        }
    }

    @Test
    fun `model token list has 157 entries and G2P alphabet is a subset`() {
        assertEquals(157, tokens.size)
        for (c in PersianG2p.MODEL_PHONEMES) {
            assertTrue("missing model token: $c", tokens.containsKey(c.toString()))
        }
        assertTrue(PersianG2p.isModelPhoneme('ˈ'))
        assertTrue(PersianG2p.isModelPhoneme('q'))
        assertTrue(PersianG2p.isModelPhoneme('1'))
        assertTrue(PersianG2p.isModelPhoneme('ɡ'))
        // The model also has ASCII g (id 154), but espeak IPA uses U+0261 ɡ.
        assertTrue(tokens.containsKey("g"))
        assertTrue(!PersianG2p.isModelPhoneme('g'))
    }

    @Test
    fun `exceptions are model valid and carry one stress mark`() {
        for ((word, phonemes) in PersianG2p.EXCEPTIONS) {
            assertTrue("empty value for $word", phonemes.isNotEmpty())
            assertAllModelTokens(phonemes)
            assertEquals("stress count for $word", 1, phonemes.count { it == 'ˈ' })
        }
    }

    @Test
    fun `outputs of sentences only use model tokens`() {
        val s1 = PersianG2p.phonemize("سلام دنیا، حال شما چطور است؟")
        val s2 = PersianG2p.phonemize("این یک آزمایش ساده است.")
        assertTrue(s1.isNotEmpty())
        assertTrue(s2.isNotEmpty())
        assertAllModelTokens(s1)
        assertAllModelTokens(s2)
    }

    @Test
    fun `consonants`() {
        val expected = linkedMapOf(
            "بابا" to "bɑbˈɑ",
            "پدر" to "pedˈar",
            "مادر" to "mɑdˈar",
            "دختر" to "doxtˈar",
            "کتاب" to "ketˈɑb",
            "خانه" to "xɑnˈe",
            "شیر" to "ʃˈir",
            "شهر" to "ʃˈahr",
            "درخت" to "derˈaxt",
            "گل" to "ɡˈol",
            "قشنگ" to "q1aʃˈanɡ",
            "مرغ" to "mˈorq1",
            "قرمز" to "q1ermˈez",
            "غذا" to "q1azˈɑ",
            "چای" to "tʃˈɑj",
            "ژاله" to "ʒɑlˈe",
            "پژوهش" to "paʒuhˈeʃ",
            "دانشگاه" to "dɑneʃɡˈɑh",
            "کتاب" to "ketˈɑb",
        )
        for ((word, phonemes) in expected) {
            assertEquals(word, phonemes, PersianG2p.phonemizeWord(word))
            assertAllModelTokens(phonemes)
        }
    }

    @Test
    fun `short and long vowels`() {
        val expected = linkedMapOf(
            "آب" to "ˈɑb",
            "ابر" to "ˈabr",
            "اسم" to "ˈesm",
            "ایران" to "irˈɑn",
            "این" to "ˈin",
            "امروز" to "emrˈuz",
            "شیر" to "ʃˈir",
            "روز" to "rˈuz",
            "خوب" to "xˈub",
            "خانه" to "xɑnˈe",
            "ساده" to "sɑdˈe",
            "سیاه" to "sijˈɑh",
            "آفتاب" to "ɑftˈɑb",
        )
        for ((word, phonemes) in expected) {
            assertEquals(word, phonemes, PersianG2p.phonemizeWord(word))
            assertAllModelTokens(phonemes)
        }
    }

    @Test
    fun `diphthongs and glides`() {
        val expected = linkedMapOf(
            "کی" to "kˈej",
            "پی" to "pˈej",
            "نی" to "nˈej",
            "نو" to "nˈow",
            "پایان" to "pɑjˈɑn",
            "بیا" to "bijˈɑ",
            "روی" to "rˈuj",
            "جوی" to "dʒˈuj",
            "پایه" to "pɑjˈe",
            "سایه" to "sɑjˈe",
            "میدان" to "mejdˈɑn",
            "خیلی" to "xejlˈi",
            "میوه" to "mivˈe",
        )
        for ((word, phonemes) in expected) {
            assertEquals(word, phonemes, PersianG2p.phonemizeWord(word))
            assertAllModelTokens(phonemes)
        }
    }

    @Test
    fun `final forms`() {
        val expected = linkedMapOf(
            "نامه" to "nɑmˈe",
            "خانه" to "xɑnˈe",
            "ماه" to "mˈɑh",
            "راه" to "rˈɑh",
            "کوه" to "kˈuh",
            "سیاه" to "sijˈɑh",
            "بزرگ" to "bozˈorɡ",
            "کتاب‌ها" to "ketˈɑbhˈɑ",
            "دانش‌آموز" to "dɑnˈeʃɑmˈuz",
            "می‌رود" to "mirˈɑvad",
        )
        for ((word, phonemes) in expected) {
            assertEquals(word, phonemes, PersianG2p.phonemizeWord(word))
            assertAllModelTokens(phonemes)
        }
    }

    @Test
    fun `common exceptions and normalization`() {
        assertEquals("salˈɑm donjˈɑ", PersianG2p.phonemize("سلام دنیا"))
        assertEquals("xɑhˈar", PersianG2p.phonemizeWord("خواهر"))
        assertEquals("xˈɑb", PersianG2p.phonemizeWord("خواب"))
        assertEquals("xˈiʃ", PersianG2p.phonemizeWord("خویش"))
        assertEquals("ʔalˈi", PersianG2p.phonemizeWord("علی"))
        assertEquals("sɑʔˈat", PersianG2p.phonemizeWord("ساعت"))
        assertEquals("madresˈe", PersianG2p.phonemizeWord("مدرسه"))
        assertEquals("nemitɑvˈɑnam", PersianG2p.phonemizeWord("نمی‌توانم"))
        // Arabic yeh and kaf are normalized before phonemization.
        assertEquals("ketˈɑb", PersianG2p.phonemizeWord("كتاب"))
        // Digits are expanded to Persian words by PersianText.normalizeForSpeech.
        assertEquals(PersianG2p.phonemize("یک"), PersianG2p.phonemize("۱"))
    }

    @Test
    fun `sentences drop punctuation and separate words with one space`() {
        assertEquals(
            "salˈɑm donjˈɑ hˈɑl ʃomˈɑ tʃetˈor ˈast",
            PersianG2p.phonemize("سلام دنیا، حال شما چطور است؟"),
        )
        assertEquals(
            "ˈin jˈek ɑzmɑjˈeʃ sɑdˈe ˈast",
            PersianG2p.phonemize("این یک آزمایش ساده است."),
        )
        assertEquals("", PersianG2p.phonemize("..."))
        assertEquals("", PersianG2p.phonemize(""))
    }

    @Test
    fun `toModelIds builds BOS phoneme pad and EOS ids`() {
        val ids = PersianG2p.toModelIds("ˈɑb", tokens.mapKeys { it.key.first() }, padId = 0)
        assertEquals(listOf(1L, 120L, 0L, 51L, 0L, 15L, 0L, 2L), ids)
    }
}
