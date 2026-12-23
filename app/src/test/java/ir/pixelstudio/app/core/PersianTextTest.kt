package ir.pixelstudio.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PersianTextTest {

    @Test
    fun digits_convertBetweenPersianArabicAndAscii() {
        assertEquals("0123456789", PersianText.toAsciiDigits("۰۱۲۳۴۵۶۷۸۹"))
        assertEquals("0123456789", PersianText.toAsciiDigits("٠١٢٣٤٥٦٧٨٩"))
        assertEquals("۱۲۳", PersianText.toPersianDigits("123"))
    }

    @Test
    fun normalizeCharacters_fixesArabicLettersAndRemovesDiacriticsAndBidiMarks() {
        val input = "علي كريم\u200F \u0640سَلام\u200C\u200Cدنیا"
        assertEquals("علی کریم سلام\u200Cدنیا", PersianText.normalizeCharacters(input))
    }

    @Test
    fun normalizeCharacters_keepsZwnjButRemovesSpacesAroundIt() {
        assertEquals("می\u200Cرود", PersianText.normalizeDisplay("می \u200C رود"))
        assertEquals("می\u200Cرود", PersianText.normalizeDisplay("می\u200C\u200Cرود"))
    }

    @Test
    fun numberToPersianWords_handlesUnitsTensHundredsAndScales() {
        assertEquals("صفر", PersianText.numberToPersianWords(0))
        assertEquals("یک", PersianText.numberToPersianWords(1))
        assertEquals("یازده", PersianText.numberToPersianWords(11))
        assertEquals("بیست", PersianText.numberToPersianWords(20))
        assertEquals("بیست و سه", PersianText.numberToPersianWords(23))
        assertEquals("صد", PersianText.numberToPersianWords(100))
        assertEquals("صد و پنج", PersianText.numberToPersianWords(105))
        assertEquals("یک هزار و دویست و سی و چهار", PersianText.numberToPersianWords(1234))
        assertEquals("دو میلیون", PersianText.numberToPersianWords(2_000_000))
        assertEquals("منهای پنج", PersianText.numberToPersianWords(-5))
    }

    @Test
    fun digitsToWords_handlesDecimalsAndThousands() {
        assertEquals("دو نقطه پنج", "دو نقطه پنج") // sanity for literal
        assertEquals("دو ممیز پنج", PersianText.digitsToWords("2.5"))
        assertEquals("یک هزار و دویست", PersianText.digitsToWords("1,200"))
        assertEquals("قیمت دو هزار و پانصد تومان", PersianText.digitsToWords("قیمت ۲۵۰۰ تومان"))
    }

    @Test
    fun expandUnitsAndAbbreviations_readsUnitsAndLatinAbbreviations() {
        assertTrue(PersianText.expandUnitsAndAbbreviations("دمای ۱۰۰ °C").contains("درجه سانتی‌گراد"))
        assertEquals("50 درصد", PersianText.expandUnitsAndAbbreviations("50%"))
        assertEquals("دی ان ای", PersianText.expandUnitsAndAbbreviations("DNA"))
        assertEquals("سی او دو", PersianText.expandUnitsAndAbbreviations("CO2"))
        assertEquals("اچ دو او", PersianText.expandUnitsAndAbbreviations("H2O"))
        assertEquals("پی اچ", PersianText.expandUnitsAndAbbreviations("pH"))
        assertEquals("5km", PersianText.expandUnitsAndAbbreviations("5km"))
    }

    @Test
    fun normalizeForSpeech_expandsNumbersUnitsAndAbbreviations() {
        val out = PersianText.normalizeForSpeech("دما به ۱۰۰ °C رسید و 25% بالا رفت.")
        assertTrue(out, out.contains("صد"))
        assertTrue(out, out.contains("درجه سانتی‌گراد"))
        assertTrue(out, out.contains("بیست و پنج"))
        assertTrue(out, out.contains("درصد"))
        assertFalse(out, out.any { it in '0'..'9' })
        assertFalse(out, out.contains("°"))
        assertFalse(out, out.contains("%"))
    }

    @Test
    fun normalizeForSpeech_keepsZwnjWordsIntact() {
        val out = PersianText.normalizeForSpeech("می‌خواهم بدانم")
        assertEquals("می‌خواهم بدانم", out)
    }

    @Test
    fun subtitleTokens_neverSplitInsideWordsOrZwnj() {
        val tokens = PersianText.subtitleTokens("می‌خواهم  سه  بخش")
        assertEquals(listOf("می‌خواهم", "سه", "بخش"), tokens)
        assertTrue(tokens[0].contains('\u200C'))
    }

    @Test
    fun persianLetterRatio_distinguishesPersianAndLatin() {
        assertTrue(PersianText.persianLetterRatio("سلام دنیا") > 0.9)
        assertEquals(0.0, PersianText.persianLetterRatio("Hello world"), 1e-9)
        assertEquals(0.0, PersianText.persianLetterRatio("12345"), 1e-9)
    }
}
