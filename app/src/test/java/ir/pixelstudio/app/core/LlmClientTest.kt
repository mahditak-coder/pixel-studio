package ir.pixelstudio.app.core

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class LlmClientTest {

    private lateinit var server: MockWebServer
    private lateinit var client: LlmClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = LlmClient(
            OkHttpClient.Builder()
                .connectTimeout(2, TimeUnit.SECONDS)
                .readTimeout(5, TimeUnit.SECONDS)
                .build(),
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun baseUrl(): String = server.url("/").toString().trimEnd('/')

    private val sampleHtml = ContractValidatorTest.VALID_HTML

    private fun sse(body: String): MockResponse =
        MockResponse().setResponseCode(200).setHeader("Content-Type", "text/event-stream").setBody(body)

    private fun openAiStream(content: String, finishReason: String = "stop"): String = buildString {
        appendLine("data: {\"choices\":[{\"delta\":{\"content\":${JsonPrimitive(content)}},\"finish_reason\":null}]}")
        appendLine()
        appendLine("data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"$finishReason\"}]}")
        appendLine()
        appendLine("data: [DONE]")
    }

    private fun geminiStream(content: String, finishReason: String = "STOP"): String = buildString {
        appendLine("data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":${JsonPrimitive(content)}}]}}]}")
        appendLine()
        appendLine("data: {\"candidates\":[{\"content\":{\"parts\":[]},\"finishReason\":\"$finishReason\"}]}")
    }

    private fun openAiJson(content: String): String =
        """{"choices":[{"message":{"role":"assistant","content":${JsonPrimitive(content)}},"finish_reason":"stop"}]}"""

    @Test
    fun noHardcodedTemperature_isSentInRequests() = runBlocking {
        server.enqueue(sse(openAiStream(sampleHtml)))
        val cfg = LlmConfig(Provider.GROQ, "groq-key-999", "llama-3.3-70b-versatile", baseUrl())
        val r = client.generateHtml(cfg, "فتوسنتز", AspectRatio.WIDE, 30)
        assertTrue(r.toString(), r is LlmResult.Success)
        assertTrue((r as LlmResult.Success).value.valid)
        val req = server.takeRequest()
        assertEquals("/chat/completions", req.path)
        assertEquals("Bearer groq-key-999", req.getHeader("Authorization"))
        val sent = req.body.readUtf8()
        assertFalse("temperature must not be hardcoded", sent.contains("\"temperature\":"))
        assertTrue(sent.contains("\"stream\":true"))
        assertTrue(sent.contains("\"max_tokens\":"))
        assertTrue(sent.contains("320x180"))
    }

    @Test
    fun explicitTemperature_isSentWhenSet() = runBlocking {
        server.enqueue(sse(openAiStream(sampleHtml)))
        val cfg = LlmConfig(Provider.GROQ, "k", "m", baseUrl(), temperature = 0.2)
        val r = client.generateHtml(cfg, "فتوسنتز", AspectRatio.WIDE, 30)
        assertTrue(r is LlmResult.Success)
        val sent = server.takeRequest().body.readUtf8()
        assertTrue(sent.contains("\"temperature\":0.2"))
    }

    @Test
    fun gemini_generateHtml_streamsOverSseAndKeepsKeyInHeader() = runBlocking {
        server.enqueue(sse(geminiStream("```html\n$sampleHtml\n```")))
        val cfg = LlmConfig(Provider.GEMINI, "test-key-123", "gemini-2.5-flash", baseUrl())
        val result = client.generateHtml(cfg, "چرا آتشفشان فوران می‌کند", AspectRatio.TALL, 30)
        assertTrue(result.toString(), result is LlmResult.Success)
        val outcome = (result as LlmResult.Success).value
        assertTrue(outcome.valid)
        assertTrue(outcome.html.contains("__seek"))
        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertTrue(req.path!!.contains("/v1beta/models/gemini-2.5-flash:streamGenerateContent?alt=sse"))
        assertFalse("key must not be in URL", req.path!!.contains("test-key-123"))
        assertEquals("test-key-123", req.getHeader("x-goog-api-key"))
        val body = req.body.readUtf8()
        assertTrue(body.contains("systemInstruction"))
        assertTrue(body.contains("چرا آتشفشان فوران می‌کند"))
        assertTrue(body.contains("maxOutputTokens"))
        assertFalse(body.contains("\"temperature\":"))
        assertTrue(body.contains("window.PX"))
    }

    @Test
    fun openAi_generateHtml_streamedWithoutFences() = runBlocking {
        server.enqueue(sse(openAiStream(sampleHtml)))
        val cfg = LlmConfig(Provider.GROQ, "groq-key-999", "llama-3.3-70b-versatile", baseUrl())
        val result = client.generateHtml(cfg, "فتوسنتز", AspectRatio.WIDE, 30)
        val outcome = (result as LlmResult.Success).value
        assertTrue(outcome.valid)
        assertEquals(0, outcome.repairRounds)
    }

    @Test
    fun unsupportedMaxCompletionTokens_retriesOnceWithMaxTokensAndNoTemperature() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(400)
                .setBody("""{"error":{"message":"Unsupported parameter: 'max_completion_tokens' is not supported with this model."}}"""),
        )
        server.enqueue(MockResponse().setResponseCode(200).setBody(openAiJson(sampleHtml)))
        val cfg = LlmConfig(Provider.CUSTOM, "key", "gpt-4.1-mini", baseUrl(), temperature = 0.5)
        val r = client.generateHtml(cfg, "موضوع", AspectRatio.TALL, 30)
        assertTrue(r.toString(), r is LlmResult.Success)
        assertEquals(2, server.requestCount)
        val first = server.takeRequest().body.readUtf8()
        assertTrue(first.contains("\"max_completion_tokens\":"))
        assertTrue(first.contains("\"stream\":true"))
        val second = server.takeRequest().body.readUtf8()
        assertTrue(second.contains("\"max_tokens\":"))
        assertFalse(second.contains("max_completion_tokens"))
        assertFalse(second.contains("\"temperature\":"))
        assertTrue(second.contains("\"stream\":true"))
    }

    @Test
    fun truncatedOutput_raisesOutputLimitAndRetries() = runBlocking {
        val partial = "<!DOCTYPE html><html><body><canvas id=\"stage\"></canvas>"
        server.enqueue(sse(openAiStream(partial, finishReason = "length")))
        server.enqueue(sse(openAiStream(sampleHtml)))
        val cfg = LlmConfig(Provider.GROQ, "k", "m", baseUrl(), maxOutputTokens = 4096)
        val r = client.generateHtml(cfg, "موضوع", AspectRatio.TALL, 30)
        val outcome = (r as LlmResult.Success).value
        assertTrue(outcome.valid)
        assertFalse(outcome.truncated)
        assertEquals(2, server.requestCount)
        val firstBody = server.takeRequest().body.readUtf8()
        val secondBody = server.takeRequest().body.readUtf8()
        assertTrue(firstBody.contains("\"max_tokens\":4096"))
        assertTrue(secondBody.contains("\"max_tokens\":8192"))
    }

    @Test
    fun invalidCode_isRepairedWithRepairPrompt() = runBlocking {
        val invalid = sampleHtml.replace("window.__duration = 30;", "")
        server.enqueue(sse(openAiStream(invalid)))
        server.enqueue(sse(openAiStream(sampleHtml)))
        val cfg = LlmConfig(Provider.GROQ, "k", "m", baseUrl())
        val r = client.generateHtml(cfg, "موضوع", AspectRatio.TALL, 30)
        val outcome = (r as LlmResult.Success).value
        assertTrue(outcome.valid)
        assertEquals(1, outcome.repairRounds)
        server.takeRequest()
        val repairBody = server.takeRequest().body.readUtf8()
        assertTrue(repairBody.contains("failed validation"))
        assertTrue(repairBody.contains("__duration"))
        assertTrue(repairBody.contains("Previous HTML"))
    }

    @Test
    fun invalidCodeAfterThreeRepairRounds_isKeptNotDiscarded() = runBlocking {
        val invalid = sampleHtml.replace("window.__seek = function(t)", "window.__other = function(t)")
        repeat(4) { server.enqueue(sse(openAiStream(invalid))) }
        val cfg = LlmConfig(Provider.GROQ, "k", "m", baseUrl())
        val r = client.generateHtml(cfg, "موضوع", AspectRatio.TALL, 30)
        assertTrue(r is LlmResult.Success)
        val outcome = (r as LlmResult.Success).value
        assertFalse(outcome.valid)
        assertEquals(3, outcome.repairRounds)
        assertEquals(4, server.requestCount)
        assertEquals(invalid.trim(), outcome.html)
        assertTrue(outcome.errors.any { it.contains("__seek") })
    }

    @Test
    fun wrongDuration_isCaughtByContract() = runBlocking {
        server.enqueue(sse(openAiStream(sampleHtml)))
        val cfg = LlmConfig(Provider.GROQ, "k", "m", baseUrl())
        val r = client.generateHtml(cfg, "موضوع", AspectRatio.TALL, 45, expectedDurationSeconds = 45.0)
        val outcome = (r as LlmResult.Success).value
        // sample HTML has __duration = 30, project is 45 -> invalid and kept
        assertFalse(outcome.valid)
        assertTrue(outcome.errors.any { it.contains("مدت") })
    }

    @Test
    fun finishReasonLengthAtMaxBudget_isReportedAsTruncated() = runBlocking {
        val partial = "<html><body>partial</body></html>"
        val cfg = LlmConfig(Provider.CUSTOM, "k", "m", baseUrl())
        // CUSTOM flips token param on 400 only; here all responses are truncated at max budget.
        val big = partial
        repeat(3) { server.enqueue(sse(openAiStream(big, finishReason = "length"))) }
        // Plus repair rounds also see truncated replies; the outcome must keep the code and set truncated.
        repeat(8) { server.enqueue(sse(openAiStream(big, finishReason = "length"))) }
        val r = client.generateHtml(cfg, "موضوع", AspectRatio.TALL, 30)
        assertTrue(r is LlmResult.Success)
        val outcome = (r as LlmResult.Success).value
        assertTrue(outcome.truncated)
        assertFalse(outcome.valid)
        assertTrue(outcome.html.isNotBlank())
    }

    @Test
    fun listModels_geminiFiltersGenerateContent() = runBlocking {
        val body = """{"models":[
            {"name":"models/gemini-2.5-flash","supportedGenerationMethods":["generateContent"]},
            {"name":"models/gemini-embedding-001","supportedGenerationMethods":["embedContent"]},
            {"name":"models/gemini-2.5-pro","supportedGenerationMethods":["generateContent"]}
        ]}"""
        server.enqueue(MockResponse().setResponseCode(200).setBody(body))
        val cfg = LlmConfig(Provider.GEMINI, "k", "", baseUrl())
        val r = client.listModels(cfg)
        assertEquals(listOf("gemini-2.5-flash", "gemini-2.5-pro"), (r as LlmResult.Success).value)
        val req = server.takeRequest()
        assertEquals("/v1beta/models", req.path)
        assertEquals("k", req.getHeader("x-goog-api-key"))
    }

    @Test
    fun listModels_openRouterPrefersFreeModels() = runBlocking {
        val body = """{"data":[{"id":"paid/model"},{"id":"google/gemma-3-27b-it:free"},{"id":"qwen/qwen3:free"}]}"""
        server.enqueue(MockResponse().setResponseCode(200).setBody(body))
        val cfg = LlmConfig(Provider.OPENROUTER, "k", "", baseUrl())
        val r = client.listModels(cfg)
        val models = (r as LlmResult.Success).value
        assertEquals(listOf("google/gemma-3-27b-it:free", "qwen/qwen3:free"), models)
        assertEquals("/models", server.takeRequest().path)
    }

    @Test
    fun generateScript_parsesPlanAndRepairsInvalidJson() = runBlocking {
        val scriptJson = """
            {"title":"چرا آتشفشان فوران می‌کند","description":"توضیح کوتاه","hashtags":["#آتشفشان","#علوم"],
             "scenes":[
               {"narration":"زیر زمین سنگ مذاب جمع می‌شود و فشار بالا می‌رود.","visual":"Magma chamber glows under a mountain","factCheck":"شناخته‌شده است.","claims":[{"text":"فشار گاز بالا می‌رود","uncertain":false,"note":""}]},
               {"narration":"دریچه باز می‌شود و گدازه از دهانه بیرون می‌ریزد.","visual":"Crater opens and lava flows down the cone","factCheck":"جزئیات دقیق فوران نامطمئن است.","claims":[{"text":"همه فوران‌ها یک شکل هستند","uncertain":true,"note":"به نوع آتشفشان بستگی دارد"}]}
             ]}
        """.trimIndent()
        server.enqueue(sse(openAiStream("not json at all")))
        server.enqueue(sse(openAiStream("```json\n$scriptJson\n```")))
        val cfg = LlmConfig(Provider.GROQ, "k", "m", baseUrl())
        val r = client.generateScript(cfg, "آتشفشان", AspectRatio.TALL, 30)
        assertTrue(r.toString(), r is LlmResult.Success)
        val plan = (r as LlmResult.Success).value
        assertEquals(2, plan.scenes.size)
        assertTrue(plan.scenes.flatMap { it.claims }.any { it.uncertain })
        assertEquals("#آتشفشان", plan.hashtags.first())
        server.takeRequest()
        assertTrue(server.takeRequest().body.readUtf8().contains("failed these checks"))
    }

    @Test
    fun regenerateScene_parsesSingleScene() = runBlocking {
        val scene = """{"narration":"گاز و بخار فشار داخل مخزن را بالا می‌برند.","visual":"Bubbles rise inside the chamber","factCheck":"شناخته‌شده است.","claims":[]}"""
        server.enqueue(sse(openAiStream(scene)))
        val plan = ScriptPlan(title = "t", scenes = listOf(ScriptScene("الف", "a"), ScriptScene("ب", "b")))
        val cfg = LlmConfig(Provider.GROQ, "k", "m", baseUrl())
        val r = client.regenerateScene(cfg, plan, 0, 30, "کوتاه‌تر")
        assertTrue(r is LlmResult.Success)
        assertTrue((r as LlmResult.Success).value.subtitle.contains("فشار"))
        assertTrue(server.takeRequest().body.readUtf8().contains("کوتاه‌تر"))
    }

    @Test
    fun rateLimit429_givesQuotaMessage() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(429).setBody("""{"error":{"message":"You exceeded your current quota"}}"""))
        val cfg = LlmConfig(Provider.OPENROUTER, "or-key", "model:free", baseUrl())
        val r = client.generateHtml(cfg, "موضوع", AspectRatio.TALL, 30)
        val f = r as LlmResult.Failure
        assertEquals(429, f.httpCode)
        assertTrue(f.message.contains("سهمیه رایگان"))
        assertTrue(f.message.contains("You exceeded your current quota"))
    }

    @Test
    fun badKey401_givesKeyMessage() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"Invalid API key"}}"""))
        val cfg = LlmConfig(Provider.MISTRAL, "wrong", "mistral-small-latest", baseUrl())
        val r = client.testConnection(cfg)
        val f = r as LlmResult.Failure
        assertEquals(401, f.httpCode)
        assertTrue(f.message.contains("کلید API اشتباه"))
        assertTrue(f.message.contains("کد 401"))
    }

    @Test
    fun networkError_givesNetworkMessage() = runBlocking {
        val cfg = LlmConfig(Provider.CUSTOM, "k", "m", baseUrl())
        server.shutdown()
        val r = client.testConnection(cfg)
        assertTrue((r as LlmResult.Failure).message.contains("خطای شبکه"))
    }

    @Test
    fun emptyKey_failsWithoutRequest() = runBlocking {
        val cfg = LlmConfig(Provider.GEMINI, "  ", "gemini-2.5-flash", baseUrl())
        val r = client.testConnection(cfg)
        assertTrue((r as LlmResult.Failure).message.contains("کلید API خالی"))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun testConnection_usesNonStreamSmallBudget() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody(openAiJson("OK")))
        val cfg = LlmConfig(Provider.GROQ, "k", "llama-3.3-70b-versatile", baseUrl())
        val r = client.testConnection(cfg)
        assertTrue(r.toString(), r is LlmResult.Success)
        assertTrue((r as LlmResult.Success).value.contains("اتصال برقرار شد"))
        val req = server.takeRequest()
        assertEquals("/chat/completions", req.path)
        val sent = req.body.readUtf8()
        assertTrue(sent.contains("\"max_tokens\":32"))
        assertTrue(sent.contains("\"stream\":false"))
    }

    @Test
    fun emptyModelResponse_isFailure() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"choices":[]}"""))
        val cfg = LlmConfig(Provider.GROQ, "k", "m", baseUrl())
        val r = client.generateHtml(cfg, "x", AspectRatio.TALL, 30)
        assertTrue(r is LlmResult.Failure)
        assertTrue((r as LlmResult.Failure).message.contains("خالی یا نامعتبر"))
    }

    @Test
    fun parseCompletion_readsGeminiSseBody() {
        val body = geminiStream("```html\n$sampleHtml\n```")
        val parsed = client.parseCompletion(Provider.GEMINI, body)
        assertEquals("STOP", parsed.finishReason)
        assertTrue(parsed.text.isNotBlank())
        assertTrue(parsed.text.contains("<!DOCTYPE html>"))
        assertTrue(parsed.streamed)
        assertFalse(parsed.truncated)
        assertTrue(body.contains("gemini-2.5") || body.isNotBlank())
    }

    @Test
    fun githubModelsProvider_isRemoved() {
        assertTrue(Provider.entries.none { it.id == "github" })
        assertTrue(Provider.GEMINI.defaultModel.startsWith("gemini-2.5"))
        assertTrue(Provider.entries.none { it.defaultModel.startsWith("gemini-2.0") })
    }

    @Test
    fun geminiParse_handlesMultiplePartsAndFinishReason() {
        val body = """{"candidates":[{"content":{"parts":[{"text":"<html>"},{"text":"</html>"}]},"finishReason":"STOP"}]}"""
        val parsed = client.parseCompletion(Provider.GEMINI, body)
        assertEquals("<html></html>", parsed.text)
        assertEquals("STOP", parsed.finishReason)
        assertFalse(parsed.truncated)
    }
}
