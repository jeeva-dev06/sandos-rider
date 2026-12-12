package com.sandos.rider.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.RiderStrings
import com.sandos.rider.i18n.S
import com.sandos.rider.util.Format
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/** Pure text for spoken cues (JVM-testable). */
object VoiceCueText {
    fun localeFor(lang: Lang): Locale = if (lang == Lang.TA) Locale("ta", "IN") else Locale("en", "IN")

    fun text(cue: VoiceCue, lang: Lang, amount: Int? = null, extra: String? = null): String {
        val money = Format.rupees(amount ?: 0)
        val raw = when (cue) {
            VoiceCue.NEW_OFFER -> RiderStrings.get(lang, S.VOICE_NEW_OFFER, money, extra.orEmpty())
            VoiceCue.BATCH_OFFER -> RiderStrings.get(lang, S.VOICE_BATCH)
            VoiceCue.ORDER_READY -> RiderStrings.get(lang, S.VOICE_ORDER_READY)
            VoiceCue.COD_COLLECT -> RiderStrings.get(lang, S.VOICE_COD_COLLECT, money)
            VoiceCue.WAIT_PAY_STARTED -> RiderStrings.get(lang, S.VOICE_WAIT_PAY)
            VoiceCue.ARRIVED -> RiderStrings.get(lang, S.VOICE_ARRIVED)
            VoiceCue.DELIVERED -> RiderStrings.get(lang, S.VOICE_DELIVERED, money)
            VoiceCue.BREAK_ENDING -> RiderStrings.get(lang, S.VOICE_BREAK_ENDING)
            VoiceCue.RELAY_ASSIGNED -> RiderStrings.get(lang, S.VOICE_RELAY_ASSIGNED, spellDigits(extra.orEmpty()))
        }
        val rupeeWord = if (lang == Lang.TA) "ரூபாய் " else "Rupees "
        return raw.replace("₹", rupeeWord).replace(Regex("\\s+"), " ").trim()
    }

    /** "4829" -> "4 8 2 9" so the engine reads digit by digit. */
    private fun spellDigits(code: String): String =
        code.filter { !it.isWhitespace() }.toList().joinToString(" ")
}

/** Android TextToSpeech announcer with ducking audio focus. Never throws. */
class RiderVoiceAnnouncer(context: Context) : VoiceAnnouncer {
    private data class Pending(val cue: VoiceCue, val lang: Lang, val amount: Int?, val extra: String?)

    private val appContext = context.applicationContext
    private val lock = Any()
    private var tts: TextToSpeech? = null
    private var ready = false
    private var failed = false
    private var started = false
    private val queue = ArrayDeque<Pending>()
    private val lastSpoken = HashMap<String, Long>()
    private val outstanding = AtomicInteger(0)
    private var utteranceSeq = 0L
    private var focusRequest: AudioFocusRequest? = null
    private val audioAttrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    override fun announce(cue: VoiceCue, lang: Lang, amount: Int?, extra: String?) {
        try {
            synchronized(lock) {
                if (failed) return
                val text = VoiceCueText.text(cue, lang, amount, extra)
                val now = System.currentTimeMillis()
                val key = "${cue.name}|$text"
                val last = lastSpoken[key]
                if (last != null && now - last < DEDUPE_MS) return
                lastSpoken[key] = now
                if (lastSpoken.size > 32) lastSpoken.entries.removeAll { now - it.value > DEDUPE_MS }
                if (!started) init()
                if (ready) {
                    speak(Pending(cue, lang, amount, extra))
                } else {
                    if (queue.size >= MAX_QUEUE) queue.removeFirst()
                    queue.addLast(Pending(cue, lang, amount, extra))
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun init() {
        started = true
        try {
            tts = TextToSpeech(appContext) { status ->
                try {
                    synchronized(lock) {
                        val engine = tts
                        if (status != TextToSpeech.SUCCESS || engine == null) {
                            failed = true
                            queue.clear()
                            return@synchronized
                        }
                        engine.setSpeechRate(SPEECH_RATE)
                        try { engine.setAudioAttributes(audioAttrs) } catch (_: Throwable) {}
                        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) = Unit
                            override fun onDone(utteranceId: String?) = finished()
                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) = finished()
                            override fun onError(utteranceId: String?, errorCode: Int) = finished()
                            override fun onStop(utteranceId: String?, interrupted: Boolean) = finished()
                        })
                        ready = true
                        while (queue.isNotEmpty()) speak(queue.removeFirst())
                    }
                } catch (_: Throwable) {
                    failed = true
                }
            }
        } catch (_: Throwable) {
            failed = true
        }
    }

    /** Picks a usable language (ta-IN -> en-IN -> default) and speaks; falls back to English text if Tamil is missing. */
    private fun speak(p: Pending) {
        val engine = tts ?: return
        try {
            var lang = p.lang
            var usable = trySetLanguage(engine, VoiceCueText.localeFor(lang))
            if (!usable && lang == Lang.TA) {
                lang = Lang.EN
                usable = trySetLanguage(engine, VoiceCueText.localeFor(Lang.EN))
            }
            if (!usable) trySetLanguage(engine, Locale.getDefault())
            val text = VoiceCueText.text(p.cue, lang, p.amount, p.extra)
            requestFocus()
            outstanding.incrementAndGet()
            val id = "cue-${++utteranceSeq}"
            val rc = engine.speak(text, TextToSpeech.QUEUE_ADD, Bundle(), id)
            if (rc != TextToSpeech.SUCCESS) finished()
        } catch (_: Throwable) {
            finished()
        }
    }

    private fun trySetLanguage(engine: TextToSpeech, locale: Locale): Boolean = try {
        val r = engine.setLanguage(locale)
        r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED && r != TextToSpeech.ERROR
    } catch (_: Throwable) {
        false
    }

    private fun finished() {
        if (outstanding.updateAndGet { (it - 1).coerceAtLeast(0) } == 0) abandonFocus()
    }

    private fun audioManager(): AudioManager? = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private fun requestFocus() {
        try {
            val am = audioManager() ?: return
            val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(audioAttrs)
                .setOnAudioFocusChangeListener { }
                .build().also { focusRequest = it }
            am.requestAudioFocus(req)
        } catch (_: Throwable) {
        }
    }

    private fun abandonFocus() {
        try {
            val req = focusRequest ?: return
            audioManager()?.abandonAudioFocusRequest(req)
        } catch (_: Throwable) {
        }
    }

    override fun shutdown() {
        try {
            synchronized(lock) {
                queue.clear()
                ready = false
                tts?.let {
                    try { it.stop() } catch (_: Throwable) {}
                    try { it.shutdown() } catch (_: Throwable) {}
                }
                tts = null
                started = false
            }
            outstanding.set(0)
            abandonFocus()
        } catch (_: Throwable) {
        }
    }

    private companion object {
        const val DEDUPE_MS = 4_000L
        const val MAX_QUEUE = 3
        const val SPEECH_RATE = 1.05f
    }
}
