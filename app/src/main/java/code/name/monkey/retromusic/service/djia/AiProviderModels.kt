package code.name.monkey.retromusic.service.djia

import android.content.Context

enum class AiProviderId(
    val id: String,
    val displayName: String,
    val defaultModel: String,
    val requiresAccountId: Boolean = false
) {
    NVIDIA("nvidia", "NVIDIA AI", "nvidia/nemotron-3.5-bolt-e4b"),
    GEMINI("gemini", "Google Gemini", "gemini-2.0-flash"),
    OPENROUTER("openrouter", "OpenRouter", "openrouter/auto:free"),
    HUGGING_FACE("huggingface", "Hugging Face", "HuggingFaceH4/zephyr-7b-beta"),
    CLOUDFLARE("cloudflare", "Cloudflare Workers AI", "@cf/meta/llama-3.1-8b-instruct", true)
}

data class AiProviderSettings(
    val provider: AiProviderId = AiProviderId.NVIDIA,
    val enabled: Boolean = false,
    val consent: Boolean = false,
    val model: String = "",
    val accountId: String = ""
)

class AiProviderSettingsStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    fun snapshot(): AiProviderSettings {
        val provider = selectedProvider()
        return settingsFor(provider).copy(
            enabled = preferences.getBoolean(KEY_ENABLED, false),
            consent = preferences.getBoolean(KEY_CONSENT, false)
        )
    }

    fun settingsFor(provider: AiProviderId): AiProviderSettings {
        val selected = selectedProvider()
        return AiProviderSettings(
            provider = provider,
            enabled = provider == selected && preferences.getBoolean(KEY_ENABLED, false),
            consent = provider != AiProviderId.NVIDIA && preferences.getBoolean(consentKey(provider), false),
            model = preferences.getString(
                modelKey(provider),
                if (provider == selected) preferences.getString(KEY_MODEL, "") else ""
            ).orEmpty(),
            accountId = preferences.getString(
                accountKey(provider),
                if (provider == selected) preferences.getString(KEY_ACCOUNT_ID, "") else ""
            ).orEmpty()
        )
    }

    fun fallbackProviders(): List<AiProviderId> {
        val selected = selectedProvider()
        return AiProviderId.entries.filter { provider ->
            provider != AiProviderId.NVIDIA && provider != selected &&
                preferences.getBoolean(consentKey(provider), false)
        }
    }

    fun select(provider: AiProviderId) {
        preferences.edit()
            .putString(KEY_PROVIDER, provider.id)
            .putBoolean(KEY_ENABLED, false)
            .putBoolean(KEY_CONSENT, false)
            .apply()
        if (provider != AiProviderId.NVIDIA) {
            preferences.edit().remove(consentKey(provider)).apply()
        }
    }

    fun configure(provider: AiProviderId, model: String, accountId: String) {
        preferences.edit()
            .putString(KEY_PROVIDER, provider.id)
            .putString(KEY_MODEL, model.trim())
            .putString(KEY_ACCOUNT_ID, accountId.trim())
            .putString(modelKey(provider), model.trim())
            .putString(accountKey(provider), accountId.trim())
            .putBoolean(KEY_ENABLED, false)
            .putBoolean(KEY_CONSENT, false)
            .apply()
        if (provider != AiProviderId.NVIDIA) {
            preferences.edit().remove(consentKey(provider)).apply()
        }
    }

    fun setEnabled(enabled: Boolean, consent: Boolean = false) {
        preferences.edit()
            .putBoolean(KEY_ENABLED, enabled)
            .putBoolean(KEY_CONSENT, enabled && consent)
            .apply()
        val provider = selectedProvider()
        if (provider != AiProviderId.NVIDIA) {
            if (enabled && consent) {
                preferences.edit().putBoolean(consentKey(provider), true).apply()
            } else {
                preferences.edit().remove(consentKey(provider)).apply()
            }
        }
    }

    private fun selectedProvider(): AiProviderId =
        AiProviderId.entries.firstOrNull { it.id == preferences.getString(KEY_PROVIDER, AiProviderId.NVIDIA.id) }
            ?: AiProviderId.NVIDIA

    private fun consentKey(provider: AiProviderId) = "consent_${provider.id}"
    private fun modelKey(provider: AiProviderId) = "model_${provider.id}"
    private fun accountKey(provider: AiProviderId) = "account_${provider.id}"

    companion object {
        const val PREFERENCES = "cloud_ai_provider"
        private const val KEY_PROVIDER = "provider"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_CONSENT = "consent"
        private const val KEY_MODEL = "model"
        private const val KEY_ACCOUNT_ID = "account_id"
    }
}
