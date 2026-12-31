package com.customai.assistant

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "nova_ai_prefs")

data class AssistantConfig(
    val assistantName: String = "Nova",
    val wakeWord: String = "hey nova",
    val systemPrompt: String = "You are a smooth, intelligent personal Android AI assistant like an upgraded Bixby/Gemini. Keep replies crisp, natural, and helpful. Use device tools whenever the user asks about or wants to control the phone.",
    val geminiApiKey: String = "",
    val groqApiKey: String = "",
    val openRouterApiKey: String = "",
    val geminiModel: String = "gemini-3.5-flash-lite",
    val preferredProvider: String = "auto",
    val autoFailover: Boolean = true,
    val offlineCommandsFirst: Boolean = true,
    val inputLanguageCode: String = "hi-IN",
    val replyLanguageCode: String = "en-IN",
    val voiceSpeed: Float = 1.05f,
    val voicePitch: Float = 1.0f,
    val autoSpeak: Boolean = true,
    val wakeWordEnabled: Boolean = false,
    val blockedPackages: String = "com.phonepe.app,com.google.android.apps.nbu.paisa.user,net.one97.paytm"
)

class AssistantPreferences(private val context: Context) {
    private object Keys {
        val NAME = stringPreferencesKey("assistant_name")
        val WAKE_WORD = stringPreferencesKey("wake_word")
        val PROMPT = stringPreferencesKey("system_prompt")
        val GEMINI_KEY = stringPreferencesKey("gemini_api_key")
        val GROQ_KEY = stringPreferencesKey("groq_api_key")
        val OPENROUTER_KEY = stringPreferencesKey("openrouter_api_key")
        val GEMINI_MODEL = stringPreferencesKey("gemini_model")
        val PREFERRED_PROVIDER = stringPreferencesKey("preferred_provider")
        val AUTO_FAILOVER = booleanPreferencesKey("auto_failover")
        val OFFLINE_FIRST = booleanPreferencesKey("offline_commands_first")
        val INPUT_LANG = stringPreferencesKey("input_language_code")
        val REPLY_LANG = stringPreferencesKey("reply_language_code")
        val VOICE_SPEED = floatPreferencesKey("voice_speed")
        val VOICE_PITCH = floatPreferencesKey("voice_pitch")
        val AUTO_SPEAK = booleanPreferencesKey("auto_speak")
        val WAKE_ENABLED = booleanPreferencesKey("wake_word_enabled")
        val BLOCKED_PKGS = stringPreferencesKey("blocked_packages")
    }

    val configFlow: Flow<AssistantConfig> = context.dataStore.data.map { p ->
        AssistantConfig(
            assistantName = p[Keys.NAME] ?: "Nova",
            wakeWord = p[Keys.WAKE_WORD] ?: "hey nova",
            systemPrompt = p[Keys.PROMPT]
                ?: "You are a smooth, intelligent personal Android AI assistant like an upgraded Bixby/Gemini. Keep replies crisp, natural, and helpful. Use device tools whenever the user asks about or wants to control the phone.",
            geminiApiKey = p[Keys.GEMINI_KEY] ?: "",
            groqApiKey = p[Keys.GROQ_KEY] ?: "",
            openRouterApiKey = p[Keys.OPENROUTER_KEY] ?: "",
            geminiModel = (p[Keys.GEMINI_MODEL] ?: "gemini-3.5-flash-lite").ifBlank { "gemini-3.5-flash-lite" },
            preferredProvider = p[Keys.PREFERRED_PROVIDER] ?: "auto",
            autoFailover = p[Keys.AUTO_FAILOVER] ?: true,
            offlineCommandsFirst = p[Keys.OFFLINE_FIRST] ?: true,
            inputLanguageCode = p[Keys.INPUT_LANG] ?: "hi-IN",
            replyLanguageCode = p[Keys.REPLY_LANG] ?: "en-IN",
            voiceSpeed = p[Keys.VOICE_SPEED] ?: 1.05f,
            voicePitch = p[Keys.VOICE_PITCH] ?: 1.0f,
            autoSpeak = p[Keys.AUTO_SPEAK] ?: true,
            wakeWordEnabled = p[Keys.WAKE_ENABLED] ?: false,
            blockedPackages = p[Keys.BLOCKED_PKGS]
                ?: "com.phonepe.app,com.google.android.apps.nbu.paisa.user,net.one97.paytm"
        )
    }

    suspend fun save(config: AssistantConfig) {
        context.dataStore.edit { p ->
            p[Keys.NAME] = config.assistantName.trim().ifEmpty { "Nova" }
            p[Keys.WAKE_WORD] = config.wakeWord.trim().lowercase().ifEmpty { "hey nova" }
            p[Keys.PROMPT] = config.systemPrompt.trim()
            p[Keys.GEMINI_KEY] = config.geminiApiKey.trim()
            p[Keys.GROQ_KEY] = config.groqApiKey.trim()
            p[Keys.OPENROUTER_KEY] = config.openRouterApiKey.trim()
            p[Keys.GEMINI_MODEL] = config.geminiModel.trim().ifEmpty { "gemini-3.5-flash-lite" }
            p[Keys.PREFERRED_PROVIDER] = config.preferredProvider
            p[Keys.AUTO_FAILOVER] = config.autoFailover
            p[Keys.OFFLINE_FIRST] = config.offlineCommandsFirst
            p[Keys.INPUT_LANG] = config.inputLanguageCode
            p[Keys.REPLY_LANG] = config.replyLanguageCode
            p[Keys.VOICE_SPEED] = config.voiceSpeed
            p[Keys.VOICE_PITCH] = config.voicePitch
            p[Keys.AUTO_SPEAK] = config.autoSpeak
            p[Keys.WAKE_ENABLED] = config.wakeWordEnabled
            p[Keys.BLOCKED_PKGS] = config.blockedPackages.trim()
        }
    }
}
