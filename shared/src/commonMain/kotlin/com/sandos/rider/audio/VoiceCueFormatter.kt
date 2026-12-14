package com.sandos.rider.audio

import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.RiderStrings
import com.sandos.rider.i18n.S
import com.sandos.rider.util.Format

/** Pure cross-platform text formatter for spoken helmet cues (used on both Android TTS & iOS AVSpeechSynthesizer). */
object VoiceCueFormatter {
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
