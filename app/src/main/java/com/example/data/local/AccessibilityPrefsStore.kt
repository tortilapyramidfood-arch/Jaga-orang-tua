package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.accessibilityDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "jaga_accessibility_prefs"
)

data class AccessibilityPrefs(
    val largeTextEnabled: Boolean = false,
    val voiceFeedbackEnabled: Boolean = true
)

class AccessibilityPrefsStore(private val context: Context) {
    private val keyLargeText = booleanPreferencesKey("large_text_enabled")
    private val keyVoiceFeedback = booleanPreferencesKey("voice_feedback_enabled")

    val prefsFlow: Flow<AccessibilityPrefs> = context.accessibilityDataStore.data.map { prefs ->
        AccessibilityPrefs(
            largeTextEnabled = prefs[keyLargeText] ?: false,
            voiceFeedbackEnabled = prefs[keyVoiceFeedback] ?: true
        )
    }

    suspend fun setLargeTextEnabled(enabled: Boolean) {
        context.accessibilityDataStore.edit { it[keyLargeText] = enabled }
    }

    suspend fun setVoiceFeedbackEnabled(enabled: Boolean) {
        context.accessibilityDataStore.edit { it[keyVoiceFeedback] = enabled }
    }
}
