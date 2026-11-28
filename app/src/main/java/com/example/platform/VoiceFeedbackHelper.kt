package com.example.platform

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * Offline on-device Indonesian Text-to-Speech helper providing warm verbal confirmation
 * for elderly users after pressing one-tap check-in, medication, or SOS buttons.
 */
class VoiceFeedbackHelper(context: Context) {
    @Volatile
    private var isReady: Boolean = false
    private var tts: TextToSpeech? = null

    init {
        try {
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val indo = Locale.forLanguageTag("id-ID")
                    val res = tts?.setLanguage(indo)
                    if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                        tts?.language = Locale.getDefault()
                    }
                    tts?.setSpeechRate(0.92f)
                    isReady = true
                }
            }
        } catch (_: Exception) {
            isReady = false
        }
    }

    fun speak(message: String) {
        if (!isReady || message.isBlank()) return
        try {
            tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "jaga_tts_${System.currentTimeMillis()}")
        } catch (_: Exception) {
            // Safely ignored if audio focus or TTS engine is unavailable
        }
    }

    fun shutdown() {
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
            // No-op
        } finally {
            tts = null
            isReady = false
        }
    }
}
