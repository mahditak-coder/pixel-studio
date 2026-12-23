package ir.pixelstudio.app.core

/** Token limit parameter style for OpenAI-compatible providers. */
enum class TokenParam(val jsonName: String) {
    MAX_TOKENS("max_tokens"),
    MAX_COMPLETION_TOKENS("max_completion_tokens"),
}

/**
 * Supported LLM providers. Gemini uses its own generateContent API.
 * All other providers use the OpenAI-compatible chat/completions API.
 * Default models are only fallbacks: the settings screen can fetch the live model list.
 */
enum class Provider(
    val id: String,
    val displayName: String,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val suggestedModels: List<String>,
    val defaultMaxTokens: Int,
    val keyHint: String,
    val tokenParam: TokenParam = TokenParam.MAX_TOKENS,
) {
    GEMINI(
        id = "gemini",
        displayName = "Google Gemini (سهمیه رایگان)",
        defaultBaseUrl = "https://generativelanguage.googleapis.com",
        defaultModel = "gemini-2.5-flash",
        suggestedModels = listOf("gemini-2.5-flash", "gemini-2.5-flash-lite", "gemini-2.5-pro"),
        defaultMaxTokens = 16384,
        keyHint = "کلید از Google AI Studio",
    ),
    OPENROUTER(
        id = "openrouter",
        displayName = "OpenRouter (مدل‌های free)",
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        defaultModel = "",
        suggestedModels = emptyList(),
        defaultMaxTokens = 16384,
        keyHint = "مدل باید به ‎:free تمام شود. فهرست زنده با دکمه «دریافت مدل‌ها» می‌آید.",
    ),
    GROQ(
        id = "groq",
        displayName = "Groq (سهمیه رایگان)",
        defaultBaseUrl = "https://api.groq.com/openai/v1",
        defaultModel = "llama-3.3-70b-versatile",
        suggestedModels = listOf("llama-3.3-70b-versatile", "llama-3.1-8b-instant"),
        defaultMaxTokens = 16384,
        keyHint = "کلید از Groq Console",
    ),
    MISTRAL(
        id = "mistral",
        displayName = "Mistral (سهمیه رایگان)",
        defaultBaseUrl = "https://api.mistral.ai/v1",
        defaultModel = "mistral-small-latest",
        suggestedModels = listOf("mistral-small-latest", "open-mistral-nemo"),
        defaultMaxTokens = 16384,
        keyHint = "کلید از Mistral La Plateforme",
    ),
    CEREBRAS(
        id = "cerebras",
        displayName = "Cerebras (سهمیه رایگان)",
        defaultBaseUrl = "https://api.cerebras.ai/v1",
        defaultModel = "llama-3.3-70b",
        suggestedModels = listOf("llama-3.3-70b", "llama3.1-8b"),
        defaultMaxTokens = 16384,
        keyHint = "کلید از Cerebras Cloud",
    ),
    CUSTOM(
        id = "custom",
        displayName = "OpenAI-compatible سفارشی",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4.1-mini",
        suggestedModels = emptyList(),
        defaultMaxTokens = 16384,
        keyHint = "کلید سرویس دلخواه",
        tokenParam = TokenParam.MAX_COMPLETION_TOKENS,
    );

    val isGemini: Boolean get() = this == GEMINI

    companion object {
        fun fromId(id: String?): Provider = entries.firstOrNull { it.id == id } ?: GEMINI
    }
}

/**
 * Output sizes use exact integer upscaling from the logical canvas:
 * 16:9 320x180 -> 1920x1080 (6x), 9:16 180x320 -> 1080x1920 (6x), 1:1 270x270 -> 1080x1080 (4x).
 */
data class AspectRatio(val id: String, val label: String, val logicalWidth: Int, val logicalHeight: Int) {
    val outputWidth: Int get() = if (logicalWidth == logicalHeight) 1080 else if (logicalWidth > logicalHeight) 1920 else 1080
    val outputHeight: Int get() = if (logicalWidth == logicalHeight) 1080 else if (logicalWidth > logicalHeight) 1080 else 1920
    val integerScale: Int get() = outputWidth / logicalWidth

    companion object {
        val WIDE = AspectRatio("16:9", "۱۶:۹ افقی", 320, 180)
        val TALL = AspectRatio("9:16", "۹:۱۶ عمودی", 180, 320)
        val SQUARE = AspectRatio("1:1", "۱:۱ مربع", 270, 270)
        val ALL = listOf(WIDE, TALL, SQUARE)
        fun fromId(id: String?): AspectRatio = ALL.firstOrNull { it.id == id } ?: TALL
    }
}

data class VideoSpec(
    val aspect: AspectRatio = AspectRatio.TALL,
    val durationSeconds: Int = 30,
    val fps: Int = 30,
) {
    init {
        require(durationSeconds in 10..60) { "Duration must be 10..60 seconds" }
        require(fps == 30) { "Only 30 fps is supported" }
    }
    val totalFrames: Int get() = durationSeconds * fps
    val width: Int get() = aspect.outputWidth
    val height: Int get() = aspect.outputHeight
}
