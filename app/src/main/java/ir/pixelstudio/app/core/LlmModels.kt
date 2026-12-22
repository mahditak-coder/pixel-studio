package ir.pixelstudio.app.core

/**
 * Supported free-tier LLM providers. Gemini uses its own generateContent API.
 * All other providers use the OpenAI-compatible chat/completions API.
 */
enum class Provider(
    val id: String,
    val displayName: String,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val suggestedModels: List<String>,
    val defaultMaxTokens: Int,
    val keyHint: String,
) {
    GEMINI(
        id = "gemini",
        displayName = "Google Gemini (سهمیه رایگان)",
        defaultBaseUrl = "https://generativelanguage.googleapis.com",
        defaultModel = "gemini-2.0-flash",
        suggestedModels = listOf("gemini-2.0-flash", "gemini-2.0-flash-lite", "gemini-2.5-flash"),
        defaultMaxTokens = 8192,
        keyHint = "کلید از Google AI Studio",
    ),
    OPENROUTER(
        id = "openrouter",
        displayName = "OpenRouter (مدل‌های free)",
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        defaultModel = "google/gemma-2-9b-it:free",
        suggestedModels = listOf(
            "google/gemma-2-9b-it:free",
            "meta-llama/llama-3.3-70b-instruct:free",
            "qwen/qwen-2.5-coder-32b-instruct:free",
        ),
        defaultMaxTokens = 8192,
        keyHint = "مدل باید به :free تمام شود",
    ),
    GROQ(
        id = "groq",
        displayName = "Groq (سهمیه رایگان)",
        defaultBaseUrl = "https://api.groq.com/openai/v1",
        defaultModel = "llama-3.3-70b-versatile",
        suggestedModels = listOf("llama-3.3-70b-versatile", "llama-3.1-8b-instant", "qwen-qwq-32b"),
        defaultMaxTokens = 8192,
        keyHint = "کلید از Groq Console",
    ),
    MISTRAL(
        id = "mistral",
        displayName = "Mistral (سهمیه رایگان)",
        defaultBaseUrl = "https://api.mistral.ai/v1",
        defaultModel = "mistral-small-latest",
        suggestedModels = listOf("mistral-small-latest", "open-mistral-nemo", "codestral-latest"),
        defaultMaxTokens = 8192,
        keyHint = "کلید از Mistral La Plateforme",
    ),
    CEREBRAS(
        id = "cerebras",
        displayName = "Cerebras (سهمیه رایگان)",
        defaultBaseUrl = "https://api.cerebras.ai/v1",
        defaultModel = "llama-3.3-70b",
        suggestedModels = listOf("llama-3.3-70b", "llama3.1-8b", "qwen-3-32b"),
        defaultMaxTokens = 8192,
        keyHint = "کلید از Cerebras Cloud",
    ),
    GITHUB(
        id = "github",
        displayName = "GitHub Models",
        defaultBaseUrl = "https://models.inference.ai.azure.com",
        defaultModel = "gpt-4o-mini",
        suggestedModels = listOf("gpt-4o-mini", "gpt-4o", "Meta-Llama-3.1-8B-Instruct"),
        defaultMaxTokens = 8192,
        keyHint = "یک GitHub PAT با دسترسی models:read",
    ),
    CUSTOM(
        id = "custom",
        displayName = "OpenAI-compatible سفارشی",
        defaultBaseUrl = "https://example.com/v1",
        defaultModel = "model-name",
        suggestedModels = emptyList(),
        defaultMaxTokens = 8192,
        keyHint = "کلید سرویس دلخواه",
    );

    val isGemini: Boolean get() = this == GEMINI

    companion object {
        fun fromId(id: String?): Provider = entries.firstOrNull { it.id == id } ?: GEMINI
    }
}

data class AspectRatio(val id: String, val label: String, val logicalWidth: Int, val logicalHeight: Int) {
    val outputWidth: Int get() = if (logicalWidth == logicalHeight) 720 else if (logicalWidth > logicalHeight) 1280 else 720
    val outputHeight: Int get() = if (logicalWidth == logicalHeight) 720 else if (logicalWidth > logicalHeight) 720 else 1280

    companion object {
        val WIDE = AspectRatio("16:9", "۱۶:۹ افقی", 320, 180)
        val TALL = AspectRatio("9:16", "۹:۱۶ عمودی", 180, 320)
        val SQUARE = AspectRatio("1:1", "۱:۱ مربع", 240, 240)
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
