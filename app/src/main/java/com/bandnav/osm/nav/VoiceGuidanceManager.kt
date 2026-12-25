package com.bandnav.osm.nav

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

class VoiceGuidanceManager(context: Context) : TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var isReady = false
    private var preferIndonesian = true
    private var lastSpokenText = ""
    private var lastSpokenMs = 0L

    init {
        tts = TextToSpeech(context.applicationContext, this)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            isReady = true
            applyLocale(preferIndonesian)
        }
    }

    fun applyLocale(indonesian: Boolean) {
        preferIndonesian = indonesian
        val engine = tts ?: return
        if (!isReady) return
        val target = if (indonesian) Locale("id", "ID") else Locale.US
        val result = engine.setLanguage(target)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale.US)
        }
        engine.setSpeechRate(1.02f)
    }

    fun speak(text: String, flush: Boolean = false) {
        val clean = text.trim()
        if (!isReady || clean.isEmpty()) return
        val now = System.currentTimeMillis()
        if (!flush && clean == lastSpokenText && (now - lastSpokenMs) < 5_000L) return
        lastSpokenText = clean
        lastSpokenMs = now
        val mode = if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        tts?.speak(clean, mode, null, "bandnav_${now}")
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        isReady = false
    }
}
