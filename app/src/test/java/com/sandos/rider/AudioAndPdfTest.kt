package com.sandos.rider

import com.sandos.rider.audio.VoiceCue
import com.sandos.rider.audio.VoiceCueText
import com.sandos.rider.data.api.DemoFixturesV11
import com.sandos.rider.data.api.DemoRiderRepository
import com.sandos.rider.data.api.MonthlyStatement
import com.sandos.rider.i18n.Lang
import com.sandos.rider.pdf.StatementPdfContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioAndPdfTest {
    private fun stmt(): MonthlyStatement =
        DemoFixturesV11.monthlyStatement(DemoRiderRepository.RIDER, "November 2026", 0L)

    private fun isTamil(s: String) = s.any { it in '஀'..'௿' }

    @Test fun everyCueSpeakableInBothLanguages() {
        for (lang in Lang.values()) for (cue in VoiceCue.values()) {
            val t = VoiceCueText.text(cue, lang, amount = 1250, extra = "2.4 km")
            assertTrue("$cue $lang", t.isNotBlank())
            assertFalse("$cue $lang has %", t.contains("%"))
            assertFalse("$cue $lang has symbol", t.contains("₹"))
        }
    }

    @Test fun offerIncludesAmountAndDistance() {
        val en = VoiceCueText.text(VoiceCue.NEW_OFFER, Lang.EN, 85, "2.4 km")
        assertTrue(en.contains("Rupees 85")); assertTrue(en.contains("2.4 km"))
        val ta = VoiceCueText.text(VoiceCue.NEW_OFFER, Lang.TA, 85, "2.4 km")
        assertTrue(ta.contains("ரூபாய் 85")); assertTrue(ta.contains("2.4 km"))
    }

    @Test fun codAndDeliveredUseIndianGrouping() {
        assertTrue(VoiceCueText.text(VoiceCue.COD_COLLECT, Lang.EN, 12500).contains("Rupees 12,500"))
        assertTrue(VoiceCueText.text(VoiceCue.DELIVERED, Lang.TA, 60).contains("ரூபாய் 60"))
    }

    @Test fun relayCodeSpokenDigitByDigit() {
        assertTrue(VoiceCueText.text(VoiceCue.RELAY_ASSIGNED, Lang.EN, extra = "4829").contains("4 8 2 9"))
        assertTrue(VoiceCueText.text(VoiceCue.RELAY_ASSIGNED, Lang.TA, extra = "4829").contains("4 8 2 9"))
    }

    @Test fun plainCuesAndTamilScript() {
        listOf(VoiceCue.BATCH_OFFER, VoiceCue.ORDER_READY, VoiceCue.WAIT_PAY_STARTED, VoiceCue.ARRIVED, VoiceCue.BREAK_ENDING).forEach {
            assertTrue(VoiceCueText.text(it, Lang.EN).isNotBlank())
            assertTrue(isTamil(VoiceCueText.text(it, Lang.TA)))
        }
    }

    @Test fun locales() {
        assertEquals("ta", VoiceCueText.localeFor(Lang.TA).language)
        assertEquals("IN", VoiceCueText.localeFor(Lang.TA).country)
        assertEquals("en", VoiceCueText.localeFor(Lang.EN).language)
        assertEquals("IN", VoiceCueText.localeFor(Lang.EN).country)
    }

    @Test fun rowsMatchStatement() {
        val rows = StatementPdfContent.rows(stmt(), Lang.EN)
        assertEquals(17, rows.size)
        assertEquals("November 2026", rows.first { it.label == "Month" }.value)
        assertEquals("₹21,102", rows.first { it.label == "Gross earnings" }.value)
        assertEquals("₹17,401", rows.first { it.label == "Net take-home" }.value)
        assertEquals("1480.5 km", rows.first { it.label == "Distance ridden" }.value)
        assertEquals("₹2.5/km", rows.first { it.label == "Fuel rate" }.value)
        assertEquals("96%", rows.first { it.label == "On-time rate" }.value)
        assertEquals(listOf("Gross earnings", "Net take-home"), rows.filter { it.emphasis }.map { it.label })
    }

    @Test fun tamilLabels() {
        val rows = StatementPdfContent.rows(stmt(), Lang.TA)
        assertEquals(17, rows.size)
        assertTrue(rows.all { isTamil(it.label) })
        assertEquals(2, rows.count { it.emphasis })
    }

    @Test fun demoStatementIsValid() {
        assertTrue(StatementPdfContent.validate(stmt()).isEmpty())
    }

    @Test fun validateCatchesProblems() {
        val s = stmt()
        assertFalse(StatementPdfContent.validate(s.copy(grossEarnings = s.grossEarnings + 1)).isEmpty())
        assertFalse(StatementPdfContent.validate(s.copy(netTakeHome = 1)).isEmpty())
        assertFalse(StatementPdfContent.validate(s.copy(daysWorked = 32)).isEmpty())
        assertFalse(StatementPdfContent.validate(s.copy(daysWorked = -1)).isEmpty())
        assertFalse(StatementPdfContent.validate(s.copy(riderId = " ")).isEmpty())
        assertFalse(StatementPdfContent.validate(s.copy(monthLabel = "")).isEmpty())
        assertFalse(StatementPdfContent.validate(s.copy(totalTips = -5, grossEarnings = s.grossEarnings - s.totalTips - 5,
            netTakeHome = s.netTakeHome - s.totalTips - 5)).isEmpty())
    }

    @Test fun fileNameSanitised() {
        val s = stmt().copy(riderId = "R/01 ../x", monthLabel = "November 2026")
        val n = StatementPdfContent.fileName(s)
        assertTrue(n.startsWith("Sandos-Rider-Statement-"))
        assertTrue(n.endsWith("-November-2026.pdf"))
        assertTrue(Regex("[A-Za-z0-9._-]+").matches(n))
        assertFalse(n.contains("/"))
        assertTrue(Regex("[A-Za-z0-9._-]+").matches(StatementPdfContent.fileName(stmt().copy(riderId = "த", monthLabel = "நவ"))))
    }
}
