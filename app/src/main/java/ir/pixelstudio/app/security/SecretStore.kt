package ir.pixelstudio.app.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import ir.pixelstudio.app.core.Provider

/**
 * Stores API keys in EncryptedSharedPreferences (AES-256-GCM, key kept in Android Keystore).
 * Keys are never logged and never written to project files.
 */
class SecretStore(context: Context) {
    private val prefs: SharedPreferences by lazy {
        val masterKey = MasterKey.Builder(context.applicationContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context.applicationContext,
            "pixel_studio_secrets",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    fun getKey(provider: Provider): String = prefs.getString(keyName(provider), "").orEmpty()

    fun setKey(provider: Provider, key: String) {
        prefs.edit().putString(keyName(provider), key.trim()).apply()
    }

    fun hasKey(provider: Provider): Boolean = getKey(provider).isNotBlank()

    private fun keyName(provider: Provider) = "api_key_${provider.id}"

    companion object {
        /** Masks a key for display; never reveals more than the last 4 characters. */
        fun mask(key: String): String {
            if (key.isBlank()) return ""
            if (key.length <= 4) return "••••"
            return "••••" + key.takeLast(4)
        }
    }
}

/** Non-secret UI settings: last selected provider, per-provider model and base URL. */
class SettingsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("pixel_studio_settings", Context.MODE_PRIVATE)

    var providerId: String
        get() = prefs.getString("provider_id", Provider.GEMINI.id) ?: Provider.GEMINI.id
        set(v) = prefs.edit().putString("provider_id", v).apply()

    fun model(provider: Provider): String = prefs.getString("model_${provider.id}", null) ?: provider.defaultModel
    fun setModel(provider: Provider, model: String) {
        prefs.edit().putString("model_${provider.id}", model.trim()).apply()
    }

    fun baseUrl(provider: Provider): String = prefs.getString("base_${provider.id}", null) ?: provider.defaultBaseUrl
    fun setBaseUrl(provider: Provider, url: String) {
        prefs.edit().putString("base_${provider.id}", url.trim()).apply()
    }

    /** Output token limit; higher values help long animations finish without truncation. */
    var maxOutputTokens: Int
        get() = prefs.getInt("max_output_tokens", 16384).coerceIn(1024, 32768)
        set(v) = prefs.edit().putInt("max_output_tokens", v.coerceIn(1024, 32768)).apply()

    fun clearModel(provider: Provider) {
        prefs.edit().remove("model_${provider.id}").apply()
    }

    private fun prefsString(key: String): String? = prefs.getString(key, null)
}
