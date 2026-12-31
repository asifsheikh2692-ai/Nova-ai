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
    val systemPrompt: String = "You are a fast, sharp personal Android AI assistant. Keep spoken replies short and natural. Use phone tools whenever helpful.",
    val geminiApiKey: String = "",
    val voiceSpeed: Float = 1.05f,
    val voicePitch: Float = 1.0f,
    val autoSpeak: Boolean = true,
    val confirmSensitiveActions: Boolean = true,
    val blockedPackages: String = "com.phonepe.app,com.google.android.apps.nbu.paisa.user,net.one97.paytm"
)

class AssistantPreferences(private val context: Context) {
    private object Keys {
        val NAME = stringPreferencesKey("assistant_name")
        val WAKE_WORD = stringPreferencesKey("wake_word")
        val PROMPT = stringPreferencesKey("system_prompt")
        val API_KEY = stringPreferencesKey("gemini_api_key")
        val VOICE_SPEED = floatPreferencesKey("voice_speed")
        val VOICE_PITCH = floatPreferencesKey("voice_pitch")
        val AUTO_SPEAK = booleanPreferencesKey("auto_speak")
        val CONFIRM_SENSITIVE = booleanPreferencesKey("confirm_sensitive")
        val BLOCKED_PKGS = stringPreferencesKey("blocked_packages")
    }

    val configFlow: Flow<AssistantConfig> = context.dataStore.data.map { p ->
        AssistantConfig(
            assistantName = p[Keys.NAME] ?: "Nova",
            wakeWord = p[Keys.WAKE_WORD] ?: "hey nova",
            systemPrompt = p[Keys.PROMPT]
                ?: "You are a fast, sharp personal Android AI assistant. Keep spoken replies short and natural. Use phone tools whenever helpful.",
            geminiApiKey = p[Keys.API_KEY] ?: "",
            voiceSpeed = p[Keys.VOICE_SPEED] ?: 1.05f,
            voicePitch = p[Keys.VOICE_PITCH] ?: 1.0f,
            autoSpeak = p[Keys.AUTO_SPEAK] ?: true,
            confirmSensitiveActions = p[Keys.CONFIRM_SENSITIVE] ?: true,
            blockedPackages = p[Keys.BLOCKED_PKGS]
                ?: "com.phonepe.app,com.google.android.apps.nbu.paisa.user,net.one97.paytm"
        )
    }

    suspend fun save(config: AssistantConfig) {
        context.dataStore.edit { p ->
            p[Keys.NAME] = config.assistantName.trim().ifEmpty { "Nova" }
            p[Keys.WAKE_WORD] = config.wakeWord.trim().lowercase().ifEmpty { "hey nova" }
            p[Keys.PROMPT] = config.systemPrompt.trim()
            p[Keys.API_KEY] = config.geminiApiKey.trim()
            p[Keys.VOICE_SPEED] = config.voiceSpeed
            p[Keys.VOICE_PITCH] = config.voicePitch
            p[Keys.AUTO_SPEAK] = config.autoSpeak
            p[Keys.CONFIRM_SENSITIVE] = config.confirmSensitiveActions
            p[Keys.BLOCKED_PKGS] = config.blockedPackages.trim()
        }
    }
}
