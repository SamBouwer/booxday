package com.boox.day.api

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.boox.day.security.UserApiKeyStore
import com.boox.day.security.UserOpenRouterKey

/** Where AI requests go (Dec 2026): OpenRouter, or the user's own OpenAI-compatible endpoint. */
enum class AiProvider { OPENROUTER, CUSTOM }

/**
 * The user's own endpoint (Dec 2026): any server that speaks OpenAI's `chat/completions`, such as
 * OpenAI itself, a LiteLLM proxy or a hosted Ollama. One [model] for every job, which a job's own
 * model in [jobModels] replaces. The key is kept apart, encrypted ([UserApiKeyStore]).
 */
data class AiEndpointSettings(
    val provider: AiProvider = AiProvider.OPENROUTER,
    val baseUrl: String = "",
    val model: String = "",
    val jobModels: Map<AiJob, String> = emptyMap(),
) {
    /** The job's model: its own, else the one for every job. */
    fun modelFor(job: AiJob): String = jobModels[job]?.trim()?.takeIf { it.isNotEmpty() } ?: model.trim()

    /** A usable base URL and a model: requests can go out (a key is optional, as for a local server). */
    val customReady: Boolean get() = chatUrl(baseUrl) != null && model.isNotBlank()

    companion object {
        /**
         * The `chat/completions` address for a base URL as users copy it ("https://api.openai.com/v1",
         * with or without "/" or the "/chat/completions" itself), or null when it isn't https.
         * Plain http is refused: Android blocks it, and the key would travel unencrypted.
         */
        fun chatUrl(baseUrl: String): String? {
            val base = baseUrl.trim().trimEnd('/').removeSuffix("/chat/completions").trimEnd('/')
            if (!base.startsWith("https://", ignoreCase = true) || base.length <= "https://".length) return null
            if (base.any { it.isWhitespace() }) return null
            return "$base/chat/completions"
        }
    }
}

/**
 * The AI provider in use (Dec 2026). Every AI request and every "can AI run" check goes through
 * here: with OpenRouter it is the user's OpenRouter key ([UserOpenRouterKey]), with a custom
 * endpoint [AiEndpointSettings.customReady]. Compose state, so settings and gates update at once.
 */
object AiEndpoint {
    private const val PREFS = "ai_endpoint"

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var keyLoaded = false

    var settings: AiEndpointSettings by mutableStateOf(AiEndpointSettings())
        private set

    /** The custom endpoint's key, or null (none, or not loaded yet). */
    var customKey: String? by mutableStateOf(null)
        private set

    val isCustom: Boolean get() = settings.provider == AiProvider.CUSTOM

    /** AI requests can go out: an OpenRouter key, or a usable custom endpoint. */
    val ready: Boolean get() = if (isCustom) settings.customReady else UserOpenRouterKey.hasKey

    /** The key to send ("" = none). */
    fun apiKey(): String = if (isCustom) customKey.orEmpty() else UserOpenRouterKey.value.orEmpty()

    /** Call from Application.onCreate: the settings now (small plain prefs), the key with [ensureLoaded]. */
    fun init(context: Context) {
        appContext = context.applicationContext
        settings = read(context)
    }

    /** Reads the custom key from encrypted storage if that has not happened yet. Off the main thread. */
    fun ensureLoaded() {
        UserOpenRouterKey.ensureLoaded()
        if (keyLoaded) return
        val context = appContext ?: return
        synchronized(this) {
            if (keyLoaded) return
            customKey = UserApiKeyStore.getCustomEndpointKey(context)?.trim()?.takeIf { it.isNotEmpty() }
            keyLoaded = true
        }
    }

    fun save(context: Context, new: AiEndpointSettings) {
        settings = new
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            putString("provider", new.provider.name)
            putString("base_url", new.baseUrl)
            putString("model", new.model)
            AiJob.entries.forEach { putString("model_${it.name.lowercase()}", new.jobModels[it].orEmpty()) }
        }.apply()
    }

    /** Saves the custom key (null removes it); false when encrypted storage is unavailable. Off the main thread. */
    fun saveKey(context: Context, key: String?): Boolean {
        val cleaned = key?.trim()?.takeIf { it.isNotEmpty() }
        if (!UserApiKeyStore.setCustomEndpointKey(context, cleaned)) return false
        synchronized(this) {
            customKey = cleaned
            keyLoaded = true
        }
        return true
    }

    private fun read(context: Context): AiEndpointSettings {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return AiEndpointSettings(
            provider = p.getString("provider", null)?.let { name -> AiProvider.entries.firstOrNull { it.name == name } }
                ?: AiProvider.OPENROUTER,
            baseUrl = p.getString("base_url", null).orEmpty(),
            model = p.getString("model", null).orEmpty(),
            jobModels = AiJob.entries.mapNotNull { job ->
                p.getString("model_${job.name.lowercase()}", null)?.takeIf { it.isNotBlank() }?.let { job to it }
            }.toMap()
        )
    }
}
