package ir.pixelstudio.app.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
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
    val maxOutputTokens: Int = provider.defaultMaxTokens,
    /** No temperature is sent unless the caller sets it explicitly. */
    val temperature: Double? = null,
)

/** Parsed model reply with its finish reason, so truncated output can be detected. */
data class LlmCompletion(
    val text: String,
    val finishReason: String? = null,
    val truncated: Boolean = false,
    val streamed: Boolean = false,
)

/** Result of the animation generation stage. Generated code is always returned, even when invalid. */
data class GenerationOutcome(
    val html: String,
    val raw: String,
    val valid: Boolean,
    val errors: List<String>,
    val truncated: Boolean,
    val repairRounds: Int,
)

/**
 * Client for free-tier LLM providers. No key is ever logged or put into URLs.
 * Uses streaming, detects truncated output, retries once without unsupported parameters,
 * and can fetch each provider's live model list.
 */
class LlmClient(
    private val http: OkHttpClient = defaultHttpClient(),
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    internal data class Attempt(
        val tokenParam: TokenParam,
        val stream: Boolean,
        val includeTemperature: Boolean,
    )

    suspend fun generateHtml(
        config: LlmConfig,
        topic: String,
        aspect: AspectRatio,
        durationSeconds: Int,
        plan: ScriptPlan? = null,
        timings: List<SceneTiming>? = null,
        expectedDurationSeconds: Double = durationSeconds.toDouble(),
        style: VideoStyle = VideoStyle.PIXEL_ART,
    ): LlmResult<GenerationOutcome> = withContext(Dispatchers.IO) {
        val system = PromptBuilder.systemPrompt(aspect, durationSeconds, style)
        val user = PromptBuilder.userPrompt(topic, aspect, durationSeconds, plan, timings, style)
        val first = completeWithBudget(config, system, user, config.maxOutputTokens.coerceAtLeast(MIN_OUTPUT_TOKENS))
        val completion = when (first) {
            is LlmResult.Failure -> return@withContext first
            is LlmResult.Success -> first.value
        }
        val firstHtml = ContractValidator.extractHtml(completion.text)
        if (firstHtml.isBlank()) {
            return@withContext LlmResult.Failure("پاسخ مدل کد HTML نداشت. متن پاسخ: ${completion.text.take(160)}")
        }
        var raw = completion.text
        var html = firstHtml
        var truncated = completion.truncated
        var check = ContractValidator.validate(html, expectedDurationSeconds, style)
        var rounds = 0
        while (!check.valid && rounds < MAX_REPAIR_ROUNDS) {
            rounds++
            val repairUser = PromptBuilder.repairPrompt(html, check.errors)
            val repaired = completeWithBudget(config, system, repairUser, config.maxOutputTokens.coerceAtLeast(MIN_OUTPUT_TOKENS))
            if (repaired is LlmResult.Failure) break
            val repairedValue = (repaired as LlmResult.Success).value
            val candidate = ContractValidator.extractHtml(repairedValue.text)
            if (candidate.isBlank()) break
            raw = repairedValue.text
            html = candidate
            truncated = repairedValue.truncated
            check = ContractValidator.validate(html, expectedDurationSeconds)
        }
        return@withContext LlmResult.Success(
            GenerationOutcome(
                html = html,
                raw = raw,
                valid = check.valid,
                errors = check.errors,
                truncated = truncated,
                repairRounds = rounds,
            ),
        )
    }

    suspend fun generateScript(
        config: LlmConfig,
        topic: String,
        aspect: AspectRatio,
        durationSeconds: Int,
        style: VideoStyle = VideoStyle.PIXEL_ART,
    ): LlmResult<ScriptPlan> = withContext(Dispatchers.IO) {
        val system = PromptBuilder.scriptSystemPrompt(style)
        val user = PromptBuilder.scriptUserPrompt(topic, aspect, durationSeconds, style)
        var lastErrors = ""
        var raw = ""
        for (round in 0..MAX_REPAIR_ROUNDS) {
            val prompt = if (round == 0) user else PromptBuilder.scriptRepairPrompt(raw, lastErrors)
            when (val res = completeWithBudget(config, system, prompt, config.maxOutputTokens.coerceAtLeast(MIN_OUTPUT_TOKENS))) {
                is LlmResult.Failure -> return@withContext res
                is LlmResult.Success -> {
                    raw = res.value.text
                    val parsed = ScriptValidator.parse(raw)
                    if (parsed != null) {
                        val errors = ScriptValidator.validate(parsed)
                        if (errors.isEmpty()) return@withContext LlmResult.Success(parsed)
                        lastErrors = errors.joinToString("\n")
                    } else {
                        lastErrors = "ساختار سناریو نامعتبر است."
                    }
                }
            }
        }
        LlmResult.Failure("سناریو بعد از ${MAX_REPAIR_ROUNDS + 1} تلاش معتبر نشد:\n$lastErrors")
    }

    suspend fun regenerateScene(
        config: LlmConfig,
        plan: ScriptPlan,
        index: Int,
        durationSeconds: Int,
        instruction: String = "",
        style: VideoStyle = VideoStyle.PIXEL_ART,
    ): LlmResult<ScriptScene> = withContext(Dispatchers.IO) {
        val system = PromptBuilder.scriptSystemPrompt(style)
        val user = PromptBuilder.sceneRegeneratePrompt(plan, index, durationSeconds, instruction, style)
        var raw = ""
        var lastErrors = ""
        for (round in 0..1) {
            val prompt = if (round == 0) user else "Fix this scene JSON. Errors:\n$lastErrors\nPrevious:\n${raw.take(4000)}\nReturn only one JSON object."
            when (val res = completeWithBudget(config, system, prompt, config.maxOutputTokens.coerceAtLeast(2048))) {
                is LlmResult.Failure -> return@withContext res
                is LlmResult.Success -> {
                    raw = res.value.text
                    val parsed = ScriptValidator.parseScene(raw)
                    if (parsed != null) {
                        val errors = ScriptValidator.validateScene(parsed)
                        if (errors.isEmpty()) return@withContext LlmResult.Success(parsed)
                        lastErrors = errors.joinToString("\n")
                    } else {
                        lastErrors = "ساختار صحنه نامعتبر است."
                    }
                }
            }
        }
        LlmResult.Failure("صحنه جدید معتبر نشد:\n$lastErrors")
    }

    /** Fetches the live model list from the provider. */
    suspend fun listModels(config: LlmConfig): LlmResult<List<String>> = withContext(Dispatchers.IO) {
        if (config.apiKey.isBlank()) {
            return@withContext LlmResult.Failure("کلید API خالی است. در صفحه تنظیمات کلید را وارد کنید.")
        }
        if (config.baseUrl.isBlank()) return@withContext LlmResult.Failure("آدرس Base URL خالی است.")
        val base = config.baseUrl.trimEnd('/')
        val request = if (config.provider.isGemini) {
            Request.Builder()
                .url("$base/v1beta/models")
                .header("x-goog-api-key", config.apiKey)
                .get()
                .build()
        } else {
            Request.Builder()
                .url("$base/models")
                .header("Authorization", "Bearer ${config.apiKey}")
                .get()
                .build()
        }
        try {
            http.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext LlmResult.Failure(humanError(resp.code, body), resp.code)
                val models = if (config.provider.isGemini) parseGeminiModels(body) else parseOpenAiModels(body)
                val filtered = when (config.provider) {
                    Provider.OPENROUTER -> {
                        val free = models.filter { it.endsWith(":free") }
                        if (free.isNotEmpty()) free else models
                    }
                    else -> models
                }.distinct().sorted()
                if (filtered.isEmpty()) {
                    LlmResult.Failure("فهرست مدل‌ها خالی بود یا قابل خواندن نبود. متن پاسخ: ${body.take(160)}")
                } else {
                    LlmResult.Success(filtered)
                }
            }
        } catch (e: IOException) {
            LlmResult.Failure("خطای شبکه: اتصال به سرور برقرار نشد. اینترنت را بررسی کنید. (${e.javaClass.simpleName})")
        } catch (e: Exception) {
            LlmResult.Failure("خطای غیرمنتظره: ${e.javaClass.simpleName}: ${e.message?.take(120)}")
        }
    }

    internal fun parseGeminiModels(body: String): List<String> = try {
        val root = json.parseToJsonElement(body).jsonObject
        val models = root["models"]?.jsonArray ?: return emptyList()
        models.mapNotNull { el ->
            val obj = el.jsonObject
            val name = obj["name"]?.jsonPrimitive?.content?.removePrefix("models/") ?: return@mapNotNull null
            val methods = obj["supportedGenerationMethods"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }
            if (methods != null && "generateContent" !in methods) null else name
        }
    } catch (e: Exception) {
        emptyList()
    }

    internal fun parseOpenAiModels(body: String): List<String> = try {
        val root = json.parseToJsonElement(body).jsonObject
        val data = root["data"]?.jsonArray ?: root["models"]?.jsonArray ?: return emptyList()
        data.mapNotNull { el -> el.jsonObject["id"]?.jsonPrimitive?.contentOrNull }
    } catch (e: Exception) {
        emptyList()
    }

    /** Sends one tiny real request to verify key, base URL, model and connectivity. */
    suspend fun testConnection(config: LlmConfig): LlmResult<String> = withContext(Dispatchers.IO) {
        when (val r = complete(config, null, PromptBuilder.connectionTestPrompt(), maxTokensOverride = 32, forceNonStream = true)) {
            is LlmResult.Failure -> r
            is LlmResult.Success -> LlmResult.Success("اتصال برقرار شد. پاسخ مدل: ${r.value.text.trim().take(60)}")
        }
    }

    suspend fun complete(
        config: LlmConfig,
        system: String?,
        user: String,
        maxTokensOverride: Int? = null,
        forceNonStream: Boolean = false,
    ): LlmResult<LlmCompletion> = withContext(Dispatchers.IO) {
        if (config.apiKey.isBlank()) {
            return@withContext LlmResult.Failure("کلید API خالی است. در صفحه تنظیمات کلید را وارد کنید.")
        }
        if (config.model.isBlank()) {
            return@withContext LlmResult.Failure("نام مدل خالی است. در صفحه تنظیمات یا صفحه ساخت، مدل را وارد کنید.")
        }
        if (config.baseUrl.isBlank()) {
            return@withContext LlmResult.Failure("آدرس Base URL خالی است.")
        }
        val maxTokens = maxTokensOverride ?: config.maxOutputTokens
        var attempt = Attempt(
            tokenParam = config.provider.tokenParam,
            stream = !forceNonStream,
            includeTemperature = config.temperature != null,
        )
        var retried = false
        var lastFailure: LlmResult.Failure? = null
        while (true) {
            val request = if (config.provider.isGemini) {
                buildGeminiRequest(config, system, user, maxTokens, attempt)
            } else {
                buildOpenAiRequest(config, system, user, maxTokens, attempt)
            }
            try {
                http.newCall(request).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val errorText = extractServerMessage(body).ifBlank { body }
                        val alternate = if ((resp.code == 400 || resp.code == 422) && !retried) retryAttempt(attempt, errorText) else null
                        if (alternate != null) {
                            attempt = alternate
                            retried = true
                            lastFailure = null
                            return@use
                        }
                        lastFailure = LlmResult.Failure(humanError(resp.code, body), resp.code)
                        return@use
                    }
                    val completion = parseCompletion(config.provider, body)
                    if (completion.text.isBlank()) {
                        lastFailure = LlmResult.Failure("پاسخ مدل خالی یا نامعتبر بود. متن پاسخ: ${body.take(160)}", resp.code)
                        return@use
                    }
                    return@withContext LlmResult.Success(completion)
                }
                if (lastFailure != null) return@withContext lastFailure!!
                // Loop again only when a retry without unsupported parameters was scheduled.
            } catch (e: IOException) {
                return@withContext LlmResult.Failure("خطای شبکه: اتصال به سرور برقرار نشد. اینترنت را بررسی کنید. (${e.javaClass.simpleName})")
            } catch (e: Exception) {
                return@withContext LlmResult.Failure("خطای غیرمنتظره: ${e.javaClass.simpleName}: ${e.message?.take(120)}")
            }
        }
        @Suppress("UNREACHABLE_CODE")
        LlmResult.Failure("درخواست ناموفق بود.")
    }

    /** Retries once without the parameter the server complained about. */
    private fun retryAttempt(current: Attempt, errorText: String): Attempt? {
        val lower = errorText.lowercase()
        var tokenParam = current.tokenParam
        if (lower.contains("max_completion_tokens")) tokenParam = TokenParam.MAX_TOKENS
        else if (lower.contains("max_tokens")) tokenParam = TokenParam.MAX_COMPLETION_TOKENS
        else if (lower.contains("temperature")) {
            // temperature can simply be dropped; keep the rest unless something else is wrong.
        } else if (lower.contains("stream")) {
            // handled below
        } else {
            // Unknown 400: switch the token parameter as the most common cause.
            tokenParam = if (current.tokenParam == TokenParam.MAX_TOKENS) TokenParam.MAX_COMPLETION_TOKENS else TokenParam.MAX_TOKENS
        }
        val stream = if (lower.contains("stream")) false else current.stream
        val next = Attempt(tokenParam = tokenParam, stream = stream, includeTemperature = false)
        return if (next == current) null else next
    }

    /** Retries with a larger output limit when the model stopped because of the limit. */
    private suspend fun completeWithBudget(
        config: LlmConfig,
        system: String?,
        user: String,
        initialMaxTokens: Int,
    ): LlmResult<LlmCompletion> {
        var budget = initialMaxTokens.coerceIn(256, MAX_OUTPUT_TOKENS)
        var last: LlmResult<LlmCompletion>? = null
        for (tryIndex in 0..MAX_BUDGET_ESCALATIONS) {
            val res = complete(config, system, user, maxTokensOverride = budget)
            last = res
            if (res !is LlmResult.Success) return res
            if (!res.value.truncated) return res
            if (budget >= MAX_OUTPUT_TOKENS || tryIndex == MAX_BUDGET_ESCALATIONS) return res
            budget = (budget * 2).coerceAtMost(MAX_OUTPUT_TOKENS)
        }
        return last ?: LlmResult.Failure("درخواست ناموفق بود.")
    }

    internal fun buildGeminiRequest(config: LlmConfig, system: String?, user: String, maxTokens: Int, attempt: Attempt): Request {
        val base = config.baseUrl.trimEnd('/')
        val streamQuery = if (attempt.stream) ":streamGenerateContent?alt=sse" else ":generateContent"
        val url = "$base/v1beta/models/${config.model.trim()}$streamQuery"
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
                put("maxOutputTokens", maxTokens)
                if (attempt.includeTemperature && config.temperature != null) put("temperature", config.temperature)
            })
        }
        return Request.Builder()
            .url(url)
            .header("x-goog-api-key", config.apiKey)
            .header("Content-Type", "application/json")
            .post(json.encodeToString(JsonObject.serializer(), body).toRequestBody(JSON_MEDIA))
            .build()
    }

    internal fun buildOpenAiRequest(config: LlmConfig, system: String?, user: String, maxTokens: Int, attempt: Attempt): Request {
        val base = config.baseUrl.trimEnd('/')
        val url = "$base/chat/completions"
        val body = buildJsonObject {
            put("model", config.model.trim())
            put(attempt.tokenParam.jsonName, maxTokens)
            put("stream", attempt.stream)
            if (attempt.includeTemperature && config.temperature != null) put("temperature", config.temperature)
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
        if (attempt.stream) builder.header("Accept", "text/event-stream")
        if (config.provider == Provider.OPENROUTER) {
            builder.header("HTTP-Referer", "https://pixelstudio.local")
            builder.header("X-Title", "Pixel Studio")
        }
        return builder.build()
    }

    /** Parses SSE or plain JSON replies for both provider families. */
    internal fun parseCompletion(provider: Provider, body: String): LlmCompletion {
        val trimmed = body.trim()
        val looksLikeSse = trimmed.startsWith("data:") || trimmed.contains("\ndata:")
        if (!looksLikeSse) {
            return parseSingle(provider, trimmed, streamed = false)
        }
        val text = StringBuilder()
        var finish: String? = null
        var sawChunk = false
        for (line in body.lineSequence()) {
            val l = line.trim()
            if (!l.startsWith("data:")) continue
            val payload = l.removePrefix("data:").trim()
            if (payload.isEmpty() || payload == "[DONE]") continue
            val part = parseSingle(provider, payload, streamed = true)
            sawChunk = true
            if (part.text.isNotEmpty()) text.append(part.text)
            if (!part.finishReason.isNullOrBlank()) finish = part.finishReason
        }
        if (!sawChunk) return parseSingle(provider, trimmed, streamed = false)
        return LlmCompletion(text.toString(), finish, isTruncated(finish), streamed = true)
    }

    private fun parseSingle(provider: Provider, body: String, streamed: Boolean): LlmCompletion {
        return try {
            val root = json.parseToJsonElement(body).jsonObject
            if (provider.isGemini) {
                val candidate = root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
                val parts = candidate?.get("content")?.jsonObject?.get("parts")?.jsonArray
                val text = parts?.joinToString("") { it.jsonObject["text"]?.jsonPrimitive?.content.orEmpty() }.orEmpty()
                val finish = candidate?.get("finishReason")?.jsonPrimitive?.contentOrNull
                LlmCompletion(text, finish, isTruncated(finish), streamed)
            } else {
                val choice = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                val message = choice?.get("message")?.jsonObject
                val delta = choice?.get("delta")?.jsonObject
                val contentObj = delta?.get("content") ?: message?.get("content")
                val text = when (contentObj) {
                    is JsonPrimitive -> contentObj.contentOrNull.orEmpty()
                    is JsonArray -> contentObj.joinToString("") {
                        it.jsonObject["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    }
                    else -> ""
                }
                val finish = choice?.get("finish_reason")?.jsonPrimitive?.contentOrNull
                LlmCompletion(text, finish, isTruncated(finish), streamed)
            }
        } catch (e: Exception) {
            LlmCompletion("", null, false, streamed)
        }
    }

    private fun isTruncated(reason: String?): Boolean {
        val r = reason?.trim()?.lowercase() ?: return false
        return r == "length" || r == "max_tokens" || r == "max_output_tokens" || r == "max_completion_tokens" || r == "model_length"
    }

    internal fun parseGemini(body: String): String? = parseCompletion(Provider.GEMINI, body).text.ifBlank { null }

    internal fun parseOpenAi(body: String): String? = parseCompletion(Provider.GROQ, body).text.ifBlank { null }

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

    private fun JsonPrimitive.contentOrEmpty(): String = contentOrNull.orEmpty()

    companion object {
        const val MAX_REPAIR_ROUNDS = 3
        const val MAX_BUDGET_ESCALATIONS = 2
        const val MAX_OUTPUT_TOKENS = 32768
        const val MIN_OUTPUT_TOKENS = 1024
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(300, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(600, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}
