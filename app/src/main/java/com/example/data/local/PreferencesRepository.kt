package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.engine.BrainRamProfile
import com.example.core.model.CompanionPersona
import com.example.core.model.VisualInkStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.jarvisDataStore by preferencesDataStore(name = "onyx_prefs")

enum class CloudAiMode(val label: String, val subtitle: String) {
    FIREBASE_AI_LOGIC("Firebase AI", "Keyless via App Check"),
    CUSTOM_API_KEY("Custom Key", "Your Gemini API key"),
    OFFLINE_ONLY("Offline", "1–2 GB Local Brain only"),
}

data class UserPreferences(
    val selectedCompanion: CompanionPersona = CompanionPersona.AURA,
    val ttsEnabled: Boolean = true,
    val speechRate: Float = 1.0f,
    val visualInkStyle: VisualInkStyle = VisualInkStyle.ELECTRIC_CYAN,
    val showNumericBadges: Boolean = true,
    val darkTheme: Boolean = true,
    val brainRamProfile: BrainRamProfile = BrainRamProfile.ULTRA_LITE_1_2GB,
    val cloudAiMode: CloudAiMode = CloudAiMode.FIREBASE_AI_LOGIC,
    val wakeWordEnabled: Boolean = false,
    val wakePhrase: String = "hey onyx",
    val floatingChatEnabled: Boolean = true,
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val COMPANION = stringPreferencesKey("selected_companion")
        val TTS_ENABLED = booleanPreferencesKey("tts_enabled")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val INK_STYLE = stringPreferencesKey("visual_ink_style")
        val NUMERIC_BADGES = booleanPreferencesKey("show_numeric_badges")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val BRAIN_PROFILE = stringPreferencesKey("brain_ram_profile")
        val CLOUD_AI_MODE = stringPreferencesKey("cloud_ai_mode")
        val WAKE_WORD_ENABLED = booleanPreferencesKey("wake_word_enabled")
        val WAKE_PHRASE = stringPreferencesKey("wake_phrase")
        val FLOATING_CHAT_ENABLED = booleanPreferencesKey("floating_chat_enabled")
    }

    val preferences: Flow<UserPreferences> = context.jarvisDataStore.data.map { prefs ->
        val companion = prefs[Keys.COMPANION]?.let { name ->
            CompanionPersona.entries.firstOrNull { it.name == name }
        } ?: CompanionPersona.AURA
        val inkStyle = prefs[Keys.INK_STYLE]?.let { name ->
            VisualInkStyle.entries.firstOrNull { it.name == name }
        } ?: VisualInkStyle.ELECTRIC_CYAN
        val brainProfile = prefs[Keys.BRAIN_PROFILE]?.let { name ->
            BrainRamProfile.entries.firstOrNull { it.name == name }
        } ?: BrainRamProfile.ULTRA_LITE_1_2GB
        val cloudMode = prefs[Keys.CLOUD_AI_MODE]?.let { name ->
            CloudAiMode.entries.firstOrNull { it.name == name }
        } ?: CloudAiMode.FIREBASE_AI_LOGIC

        UserPreferences(
            selectedCompanion = companion,
            ttsEnabled = prefs[Keys.TTS_ENABLED] ?: true,
            speechRate = prefs[Keys.SPEECH_RATE] ?: 1.0f,
            visualInkStyle = inkStyle,
            showNumericBadges = prefs[Keys.NUMERIC_BADGES] ?: true,
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            brainRamProfile = brainProfile,
            cloudAiMode = cloudMode,
            wakeWordEnabled = prefs[Keys.WAKE_WORD_ENABLED] ?: false,
            wakePhrase = prefs[Keys.WAKE_PHRASE]?.ifBlank { "hey onyx" } ?: "hey onyx",
            floatingChatEnabled = prefs[Keys.FLOATING_CHAT_ENABLED] ?: true,
        )
    }

    suspend fun setCompanion(companion: CompanionPersona) {
        context.jarvisDataStore.edit { it[Keys.COMPANION] = companion.name }
    }

    suspend fun setTtsEnabled(enabled: Boolean) {
        context.jarvisDataStore.edit { it[Keys.TTS_ENABLED] = enabled }
    }

    suspend fun setSpeechRate(rate: Float) {
        context.jarvisDataStore.edit { it[Keys.SPEECH_RATE] = rate.coerceIn(0.6f, 1.6f) }
    }

    suspend fun setInkStyle(style: VisualInkStyle) {
        context.jarvisDataStore.edit { it[Keys.INK_STYLE] = style.name }
    }

    suspend fun setShowNumericBadges(show: Boolean) {
        context.jarvisDataStore.edit { it[Keys.NUMERIC_BADGES] = show }
    }

    suspend fun setDarkTheme(dark: Boolean) {
        context.jarvisDataStore.edit { it[Keys.DARK_THEME] = dark }
    }

    suspend fun setBrainProfile(profile: BrainRamProfile) {
        context.jarvisDataStore.edit { it[Keys.BRAIN_PROFILE] = profile.name }
    }

    suspend fun setCloudAiMode(mode: CloudAiMode) {
        context.jarvisDataStore.edit { it[Keys.CLOUD_AI_MODE] = mode.name }
    }

    suspend fun setWakeWordEnabled(enabled: Boolean) {
        context.jarvisDataStore.edit { it[Keys.WAKE_WORD_ENABLED] = enabled }
    }

    suspend fun setWakePhrase(phrase: String) {
        val cleaned = phrase.trim().lowercase().take(40).ifBlank { "hey onyx" }
        context.jarvisDataStore.edit { it[Keys.WAKE_PHRASE] = cleaned }
    }

    suspend fun setFloatingChatEnabled(enabled: Boolean) {
        context.jarvisDataStore.edit { it[Keys.FLOATING_CHAT_ENABLED] = enabled }
    }
}
