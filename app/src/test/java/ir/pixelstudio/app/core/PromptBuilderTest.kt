package ir.pixelstudio.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptBuilderTest {

    @Test
    fun systemPrompt_usesLogicalResolutionPerAspect() {
        val wide = PromptBuilder.systemPrompt(AspectRatio.WIDE, 30)
        assertTrue(wide.contains("320x180"))
        val tall = PromptBuilder.systemPrompt(AspectRatio.TALL, 30)
        assertTrue(tall.contains("180x320"))
        val square = PromptBuilder.systemPrompt(AspectRatio.SQUARE, 30)
        assertTrue(square.contains("240x240"))
    }

    @Test
    fun systemPrompt_containsTimeContractAndStyleRules() {
        val p = PromptBuilder.systemPrompt(AspectRatio.TALL, 45)
        assertTrue(p.contains("<canvas id=\"stage\""))
        assertTrue(p.contains("window.__seek"))
        assertTrue(p.contains("window.__duration = 45"))
        assertTrue(p.contains("image-rendering: pixelated"))
        assertTrue(p.contains("16-color palette"))
        assertTrue(p.contains("No network"))
        assertTrue(p.contains("Math.random"))
        assertTrue(p.contains("Date.now"))
        assertTrue(p.contains("performance.now"))
        assertTrue(p.contains("HARD RESTRICTIONS"))
        // Narration contract
        assertTrue(p.contains("NARRATION CONTRACT"))
        assertTrue(p.contains("window.__narration = [{ start:"))
        assertTrue(p.contains("strictly increasing"))
        assertTrue(p.contains("Persian"))
    }

    @Test
    fun userPrompt_containsTopicAspectDuration() {
        val u = PromptBuilder.userPrompt("  فتوسنتز در ۳۰ ثانیه  ", AspectRatio.SQUARE, 60)
        assertTrue(u.contains("Topic: فتوسنتز در ۳۰ ثانیه"))
        assertTrue(u.contains("60-second"))
        assertTrue(u.contains("240x240"))
        assertTrue(u.contains("1:1"))
        assertTrue(u.contains("window.__narration"))
        assertFalse(u.contains("Topic:  "))
    }

    @Test
    fun repairPrompt_listsErrorsAndHtml() {
        val r = PromptBuilder.repairPrompt("<html></html>", listOf("خطای اول", "خطای دوم"))
        assertTrue(r.contains("خطای اول"))
        assertTrue(r.contains("خطای دوم"))
        assertTrue(r.contains("<html></html>"))
    }

    @Test
    fun aspectRatios_reportExpectedOutputSizes() {
        assertEquals(1280, AspectRatio.WIDE.outputWidth)
        assertEquals(720, AspectRatio.WIDE.outputHeight)
        assertEquals(720, AspectRatio.TALL.outputWidth)
        assertEquals(1280, AspectRatio.TALL.outputHeight)
        assertEquals(720, AspectRatio.SQUARE.outputWidth)
        assertEquals(720, AspectRatio.SQUARE.outputHeight)
    }
}
