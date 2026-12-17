package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.BuildConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "recap_settings")

data class ApiKeySettings(
    val assemblyAiApiKey: String = "",
    val geminiApiKey: String = "",
    val preferredVoiceId: String = "shoon",
    val preferredSpeechSpeed: Float = 1.0f,
) {
    val hasAssemblyAiKey: Boolean get() = assemblyAiApiKey.isNotBlank()
    val hasGeminiKey: Boolean get() = geminiApiKey.isNotBlank()
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val ASSEMBLYAI_API_KEY = stringPreferencesKey("assemblyai_api_key")
        val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
        val PREFERRED_VOICE_ID = stringPreferencesKey("preferred_voice_id")
        val PREFERRED_SPEECH_SPEED = floatPreferencesKey("preferred_speech_speed")
    }

    val settingsFlow: Flow<ApiKeySettings> = context.settingsDataStore.data.map { prefs ->
        val savedAssembly = prefs[Keys.ASSEMBLYAI_API_KEY].orEmpty().trim()
        val savedGemini = prefs[Keys.GEMINI_API_KEY].orEmpty().trim()
        val defaultAssembly = cleanPlaceholderKey(BuildConfig.ASSEMBLYAI_API_KEY, "MY_ASSEMBLYAI_API_KEY")
        val defaultGemini = cleanPlaceholderKey(BuildConfig.GEMINI_API_KEY, "MY_GEMINI_API_KEY")

        ApiKeySettings(
            assemblyAiApiKey = savedAssembly.ifBlank { defaultAssembly },
            geminiApiKey = savedGemini.ifBlank { defaultGemini },
            preferredVoiceId = prefs[Keys.PREFERRED_VOICE_ID] ?: "shoon",
            preferredSpeechSpeed = prefs[Keys.PREFERRED_SPEECH_SPEED] ?: 1.0f,
        )
    }

    suspend fun getCurrentSettings(): ApiKeySettings = settingsFlow.first()

    suspend fun saveApiKeys(assemblyAiKey: String, geminiKey: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.ASSEMBLYAI_API_KEY] = assemblyAiKey.trim()
            prefs[Keys.GEMINI_API_KEY] = geminiKey.trim()
        }
    }

    suspend fun saveVoiceDefaults(voiceId: String, speed: Float) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.PREFERRED_VOICE_ID] = voiceId
            prefs[Keys.PREFERRED_SPEECH_SPEED] = speed
        }
    }

    private fun cleanPlaceholderKey(value: String?, placeholder: String): String {
        val trimmed = value?.trim().orEmpty()
        return if (trimmed.isBlank() || trimmed == placeholder) "" else trimmed
    }
}
