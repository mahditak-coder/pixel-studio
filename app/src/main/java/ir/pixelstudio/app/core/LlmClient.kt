package ir.pixelstudio.app.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

sealed class LlmResult<out T> {
    data class Success<T>(val value: T) : LlmResult<T>()
    data class Failure(val message: String, val httpCode: Int? = null) : LlmResult<Nothing>()
}

data class LlmConfig(
    val provider: Provider,
    val apiKey: String,
    val model: String,
    val baseUrl: String = provider.defaultBaseUrl,
)

/** Small client for free-tier LLM providers. No key is ever logged or put into URLs. */
class LlmClient(
    private val http: OkHttpClient = defaultHttpClient(),
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun generateHtml(config: LlmConfig, topic: String, aspect: AspectRatio, durationSeconds: Int): LlmResult<String> =
        withContext(Dispatchers.IO) {
            val system = PromptBuilder.systemPrompt(aspect, durationSeconds)
            val user = PromptBuilder.userPrompt(topic, aspect, durationSeconds)
            when (val r = complete(config, system, user)) {
                is LlmResult.Failure -> r
                is LlmResult.Success -> LlmResult.Success(ContractValidator.extractHtml(r.value))
            }
        }

    /** Sends one tiny real request to verify key, base URL, model and connectivity. */
    suspend fun testConnection(config: LlmConfig): LlmResult<String> = withContext(Dispatchers.IO) {
        when (val r = complete(config, null, PromptBuilder.connectionTestPrompt(), maxTokensOverride = 16)) {
            is LlmResult.Failure -> r
            is LlmResult.Success -> LlmResult.Success("اتصال برقرار شد. پاسخ مدل: ${r.value.trim().take(60)}")
        }
    }

    suspend fun complete(
        config: LlmConfig,
        system: String?,
        user: String,
        maxTokensOverride: Int? = null,
    ): LlmResult<String> = withContext(Dispatchers.IO) {
        if (config.apiKey.isBlank()) {
            return@withContext LlmResult.Failure("کلید API خالی است. در صفحه تنظیمات کلید را وارد کنید.")
        }
        if (config.model.isBlank()) {
            return@withContext LlmResult.Failure("نام مدل خالی است. در صفحه تنظیمات یا صفحه ساخت، مدل را وارد کنید.")
        }
        if (config.baseUrl.isBlank()) {
            return@withContext LlmResult.Failure("آدرس Base URL خالی است.")
        }
        val request = if (config.provider.isGemini) {
            buildGeminiRequest(config, system, user, maxTokensOverride)
        } else {
            buildOpenAiRequest(config, system, user, maxTokensOverride)
        }
        try {
            http.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext LlmResult.Failure(humanError(resp.code, body), resp.code)
                }
                val text = if (config.provider.isGemini) parseGemini(body) else parseOpenAi(body)
                if (text.isNullOrBlank()) {
                    LlmResult.Failure("پاسخ مدل خالی یا نامعتبر بود. متن پاسخ: ${body.take(160)}", resp.code)
                } else {
                    LlmResult.Success(text)
                }
            }
        } catch (e: IOException) {
            LlmResult.Failure("خطای شبکه: اتصال به سرور برقرار نشد. اینترنت را بررسی کنید. (${e.javaClass.simpleName})")
        } catch (e: Exception) {
            LlmResult.Failure("خطای غیرمنتظره: ${e.javaClass.simpleName}: ${e.message?.take(120)}")
        }
    }

    internal fun buildGeminiRequest(config: LlmConfig, system: String?, user: String, maxTokens: Int?): Request {
        val base = config.baseUrl.trimEnd('/')
        val url = "$base/v1beta/models/${config.model.trim()}:generateContent"
        val body = buildJsonObject {
            if (!system.isNullOrBlank()) {
                put("systemInstruction", buildJsonObject {
                    put("parts", buildJsonArray { add(buildJsonObject { put("text", system) }) })
                })
            }
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("parts", buildJsonArray { add(buildJsonObject { put("text", user) }) })
                })
            })
            put("generationConfig", buildJsonObject {
                put("temperature", 0.6)
                put("maxOutputTokens", maxTokens ?: config.provider.defaultMaxTokens)
            })
        }
        return Request.Builder()
            .url(url)
            .header("x-goog-api-key", config.apiKey)
            .header("Content-Type", "application/json")
            .post(json.encodeToString(JsonObject.serializer(), body).toRequestBody(JSON_MEDIA))
            .build()
    }

    internal fun buildOpenAiRequest(config: LlmConfig, system: String?, user: String, maxTokens: Int?): Request {
        val base = config.baseUrl.trimEnd('/')
        val url = "$base/chat/completions"
        val body = buildJsonObject {
            put("model", config.model.trim())
            put("temperature", 0.6)
            put("max_tokens", maxTokens ?: config.provider.defaultMaxTokens)
            put("stream", false)
            put("messages", buildJsonArray {
                if (!system.isNullOrBlank()) {
                    add(buildJsonObject { put("role", "system"); put("content", system) })
                }
                add(buildJsonObject { put("role", "user"); put("content", user) })
            })
        }
        val builder = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${config.apiKey}")
            .header("Content-Type", "application/json")
            .post(json.encodeToString(JsonObject.serializer(), body).toRequestBody(JSON_MEDIA))
        if (config.provider == Provider.OPENROUTER) {
            builder.header("HTTP-Referer", "https://pixelstudio.local")
            builder.header("X-Title", "Pixel Studio")
        }
        return builder.build()
    }

    internal fun parseGemini(body: String): String? {
        return try {
            val root = json.parseToJsonElement(body).jsonObject
            val candidates = root["candidates"]?.jsonArray ?: return null
            val parts = candidates.firstOrNull()?.jsonObject?.get("content")?.jsonObject?.get("parts")?.jsonArray
                ?: return null
            parts.joinToString("") { it.jsonObject["text"]?.jsonPrimitive?.content.orEmpty() }.ifBlank { null }
        } catch (e: Exception) {
            null
        }
    }

    internal fun parseOpenAi(body: String): String? {
        return try {
            val root = json.parseToJsonElement(body).jsonObject
            val choices = root["choices"]?.jsonArray ?: return null
            val message = choices.firstOrNull()?.jsonObject?.get("message")?.jsonObject
            val content = message?.get("content")
            when (content) {
                is JsonPrimitive -> content.content.ifBlank { null }
                is JsonArray -> content.joinToString("") { it.jsonObject["text"]?.jsonPrimitive?.content.orEmpty() }.ifBlank { null }
                else -> null
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun extractServerMessage(body: String): String {
        return try {
            val root = json.parseToJsonElement(body).jsonObject
            val err = root["error"]
            when (err) {
                is JsonObject -> err["message"]?.jsonPrimitive?.content.orEmpty()
                is JsonPrimitive -> err.content
                else -> ""
            }
        } catch (e: Exception) {
            ""
        }
    }

    internal fun humanError(code: Int, body: String): String {
        val detail = extractServerMessage(body).take(200).ifBlank { body.take(160) }
        val base = when (code) {
            400 -> "درخواست نامعتبر است. نام مدل یا تنظیمات را بررسی کنید."
            401, 403 -> "کلید API اشتباه است یا مجوز دسترسی ندارد."
            404 -> "مدل یا آدرس سرویس پیدا نشد. نام مدل و Base URL را بررسی کنید."
            429 -> "سهمیه رایگان تمام شده یا محدودیت نرخ فعال است. کمی بعد دوباره تلاش کنید یا مدل/ارائه‌دهنده دیگری انتخاب کنید."
            in 500..599 -> "سرور ارائه‌دهنده خطا داد. کمی بعد دوباره تلاش کنید."
            else -> "درخواست با خطا مواجه شد."
        }
        return "$base (کد $code)" + if (detail.isNotBlank()) "\nجزئیات سرور: $detail" else ""
    }

    companion object {
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(150, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}
