package com.sandos.rider.audio

import com.sandos.rider.i18n.Lang

/** Short spoken cues for a rider's helmet headset. Text templates live in i18n (S.VOICE_*). */
enum class VoiceCue { NEW_OFFER, BATCH_OFFER, ORDER_READY, COD_COLLECT, WAIT_PAY_STARTED, ARRIVED, DELIVERED, BREAK_ENDING, RELAY_ASSIGNED }

/**
 * Seam between the view-model and Android TextToSpeech.
 * [amount] is whole rupees; [extra] carries e.g. a distance or handover code.
 */
interface VoiceAnnouncer {
    fun announce(cue: VoiceCue, lang: Lang, amount: Int? = null, extra: String? = null)
    fun shutdown() {}

    /** Silent announcer for tests and when voice cues are switched off. */
    object None : VoiceAnnouncer {
        override fun announce(cue: VoiceCue, lang: Lang, amount: Int?, extra: String?) = Unit
    }
}
