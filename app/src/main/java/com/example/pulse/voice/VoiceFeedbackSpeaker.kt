package com.example.pulse.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.util.Log
import java.util.Locale

/**
 * Provides spoken voice confirmation responses back to the user via Android TextToSpeech.
 */
class VoiceFeedbackSpeaker(private val context: Context) : TextToSpeech.OnInitListener {

    private val tag = "VoiceFeedbackSpeaker"
    private var textToSpeech: TextToSpeech? = null
    private var isInitialized = false
    var isEnabled = true

    init {
        try {
            textToSpeech = TextToSpeech(context.applicationContext, this)
        } catch (e: Exception) {
            Log.e(tag, "Failed to initialize TextToSpeech: ${e.message}")
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = textToSpeech?.setLanguage(Locale.getDefault())
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                textToSpeech?.setLanguage(Locale.US)
            }
            textToSpeech?.setPitch(1.05f)
            textToSpeech?.setSpeechRate(1.05f)
            isInitialized = true
        } else {
            Log.e(tag, "TextToSpeech init failed with status: $status")
            isInitialized = false
        }
    }

    fun speak(text: String) {
        if (!isEnabled || !isInitialized || text.isBlank()) return
        try {
            textToSpeech?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "PULSE_VOICE_FEEDBACK_${System.currentTimeMillis()}")
        } catch (e: Exception) {
            Log.e(tag, "Error speaking text: ${e.message}")
        }
    }

    fun stop() {
        if (isInitialized) {
            try {
                textToSpeech?.stop()
            } catch (e: Exception) {
                Log.e(tag, "Error stopping TTS: ${e.message}")
            }
        }
    }

    fun shutdown() {
        try {
            textToSpeech?.stop()
            textToSpeech?.shutdown()
            textToSpeech = null
            isInitialized = false
        } catch (e: Exception) {
            Log.e(tag, "Error shutting down TTS: ${e.message}")
        }
    }
}
