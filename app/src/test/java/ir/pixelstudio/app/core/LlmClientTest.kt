package ir.pixelstudio.app.core

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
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

    @Test
    fun gemini_generateHtml_success() = runBlocking {
        val geminiBody = """
            {"candidates":[{"content":{"parts":[{"text":"```html\n${sampleHtml.replace("\"", "\\\"").replace("\n", "\\n")}\n```"}]}}]}
        """.trimIndent()
        server.enqueue(MockResponse().setResponseCode(200).setBody(geminiBody))

        val cfg = LlmConfig(Provider.GEMINI, "test-key-123", "gemini-2.0-flash", baseUrl())
        val result = client.generateHtml(cfg, "چرا آتش‌فشان فوران می‌کند", AspectRatio.TALL, 30)

        assertTrue(result.toString(), result is LlmResult.Success)
        val html = (result as LlmResult.Success).value
        assertTrue(ContractValidator.validate(html).valid)

        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertTrue(req.path!!.contains("/v1beta/models/gemini-2.0-flash:generateContent"))
        assertTrue("key must not be in URL", !req.path!!.contains("test-key-123"))
        assertEquals("test-key-123", req.getHeader("x-goog-api-key"))
        val body = req.body.readUtf8()
        assertTrue(body.contains("systemInstruction"))
        assertTrue(body.contains("چرا آتش‌فشان فوران می‌کند"))
        assertTrue(body.contains("180x320"))
        assertTrue(body.contains("maxOutputTokens"))
    }

    @Test
    fun openAiCompatible_generateHtml_success() = runBlocking {
        val content = sampleHtml.replace("\"", "\\\"").replace("\n", "\\n")
        val body = """{"choices":[{"message":{"role":"assistant","content":"$content"}}]}"""
        server.enqueue(MockResponse().setResponseCode(200).setBody(body))

        val cfg = LlmConfig(Provider.GROQ, "groq-key-999", "llama-3.3-70b-versatile", baseUrl())
        val result = client.generateHtml(cfg, "فتوسنتز", AspectRatio.WIDE, 20)

        assertTrue(result.toString(), result is LlmResult.Success)
        val html = (result as LlmResult.Success).value
        assertTrue(ContractValidator.validate(html).valid)

        val req = server.takeRequest()
        assertEquals("/chat/completions", req.path)
        assertEquals("Bearer groq-key-999", req.getHeader("Authorization"))
        val sent = req.body.readUtf8()
        assertTrue(sent.contains("\"model\":\"llama-3.3-70b-versatile\""))
        assertTrue(sent.contains("\"role\":\"system\""))
        assertTrue(sent.contains("320x180"))
        assertTrue(sent.contains("20-second"))
    }

    @Test
    fun openRouter_sendsAttributionHeadersAndModel() = runBlocking {
        val body = """{"choices":[{"message":{"content":"OK"}}]}"""
        server.enqueue(MockResponse().setResponseCode(200).setBody(body))
        val cfg = LlmConfig(Provider.OPENROUTER, "or-key", "google/gemma-2-9b-it:free", baseUrl())
        val r = client.testConnection(cfg)
        assertTrue(r is LlmResult.Success)
        val req = server.takeRequest()
        assertEquals("Pixel Studio", req.getHeader("X-Title"))
        assertEquals("Bearer or-key", req.getHeader("Authorization"))
        val sent = req.body.readUtf8()
        assertTrue(sent.contains("google/gemma-2-9b-it:free"))
    }

    @Test
    fun rateLimit429_givesQuotaMessage() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(429)
                .setBody("""{"error":{"message":"You exceeded your current quota"}}"""),
        )
        val cfg = LlmConfig(Provider.OPENROUTER, "or-key", "model:free", baseUrl())
        val r = client.generateHtml(cfg, "موضوع", AspectRatio.TALL, 30)
        assertTrue(r is LlmResult.Failure)
        val f = r as LlmResult.Failure
        assertEquals(429, f.httpCode)
        assertTrue(f.message.contains("سهمیه رایگان"))
        assertTrue(f.message.contains("You exceeded your current quota"))
    }

    @Test
    fun gemini429_givesQuotaMessage() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(429).setBody("""{"error":{"message":"Resource exhausted"}}"""))
        val cfg = LlmConfig(Provider.GEMINI, "k", "gemini-2.0-flash", baseUrl())
        val r = client.testConnection(cfg)
        assertTrue(r is LlmResult.Failure)
        assertTrue((r as LlmResult.Failure).message.contains("سهمیه رایگان"))
    }

    @Test
    fun badKey401_givesKeyMessage() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"Invalid API key"}}"""))
        val cfg = LlmConfig(Provider.MISTRAL, "wrong", "mistral-small-latest", baseUrl())
        val r = client.generateHtml(cfg, "موضوع", AspectRatio.TALL, 30)
        assertTrue(r is LlmResult.Failure)
        val f = r as LlmResult.Failure
        assertEquals(401, f.httpCode)
        assertTrue(f.message.contains("کلید API اشتباه"))
        assertTrue(f.message.contains("کد 401"))
    }

    @Test
    fun serverError500_givesReadableMessage() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(503).setBody("Service Unavailable"))
        val cfg = LlmConfig(Provider.CEREBRAS, "k", "llama-3.3-70b", baseUrl())
        val r = client.testConnection(cfg)
        assertTrue(r is LlmResult.Failure)
        assertTrue((r as LlmResult.Failure).message.contains("سرور"))
        assertEquals(503, (r as LlmResult.Failure).httpCode)
    }

    @Test
    fun networkError_givesNetworkMessage() = runBlocking {
        val cfg = LlmConfig(Provider.CUSTOM, "k", "m", baseUrl())
        server.shutdown()
        val r = client.testConnection(cfg)
        assertTrue(r is LlmResult.Failure)
        assertTrue((r as LlmResult.Failure).message.contains("خطای شبکه"))
    }

    @Test
    fun emptyKey_failsWithoutRequest() = runBlocking {
        val cfg = LlmConfig(Provider.GEMINI, "  ", "gemini-2.0-flash", baseUrl())
        val r = client.testConnection(cfg)
        assertTrue(r is LlmResult.Failure)
        assertTrue((r as LlmResult.Failure).message.contains("کلید API خالی"))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun testConnection_successMessage() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"choices":[{"message":{"content":"OK"}}]}"""))
        val cfg = LlmConfig(Provider.GITHUB, "ghp_x", "gpt-4o-mini", baseUrl())
        val r = client.testConnection(cfg)
        assertTrue(r is LlmResult.Success)
        assertTrue((r as LlmResult.Success).value.contains("اتصال برقرار شد"))
        val req = server.takeRequest()
        assertEquals("/chat/completions", req.path)
        assertTrue(req.body.readUtf8().contains("\"max_tokens\":16"))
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
    fun geminiParse_handlesMultipleParts() {
        val body = """{"candidates":[{"content":{"parts":[{"text":"<html>"},{"text":"</html>"}]}}]}"""
        assertEquals("<html></html>", client.parseGemini(body))
    }
}
