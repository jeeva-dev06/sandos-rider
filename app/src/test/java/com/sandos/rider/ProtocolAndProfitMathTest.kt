package com.sandos.rider

import com.sandos.rider.data.api.Branch
import com.sandos.rider.data.api.DayEarning
import com.sandos.rider.data.api.DemoFixturesV11
import com.sandos.rider.data.api.Earnings
import com.sandos.rider.data.api.EarningsBreakdown
import com.sandos.rider.data.api.RiderProfile
import com.sandos.rider.data.api.UnreachableAudit
import com.sandos.rider.data.api.UnreachableResolution
import com.sandos.rider.domain.ChangeHelperCalculator
import com.sandos.rider.domain.ChangeResult
import com.sandos.rider.domain.NetProfitCalculator
import com.sandos.rider.domain.TenderPreset
import com.sandos.rider.domain.UnreachableCommand
import com.sandos.rider.domain.UnreachableError
import com.sandos.rider.domain.UnreachableProtocolStateMachine
import com.sandos.rider.domain.UnreachableResult
import com.sandos.rider.domain.UnreachableState
import com.sandos.rider.domain.UnreachableStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ProtocolAndProfitMathTest {

    // =================================================================== unreachable protocol

    private val sm = UnreachableProtocolStateMachine
    private val t0 = 1_765_500_000_000L
    private fun at(sec: Int, ms: Long = 0L) = t0 + sec * 1_000L + ms

    private fun ok(result: UnreachableResult): UnreachableState {
        if (result !is UnreachableResult.Ok) fail("expected Ok but was $result")
        return result.state
    }

    private fun rejected(result: UnreachableResult, error: UnreachableError, before: UnreachableState) {
        if (result !is UnreachableResult.Rejected) fail("expected Rejected($error) but was $result")
        result as UnreachableResult.Rejected
        assertEquals(error, result.error)
        assertSame("rejection must not change the state", before, result.state)
    }

    private fun UnreachableState.does(cmd: UnreachableCommand): UnreachableState = ok(sm.reduce(this, cmd))

    private fun photo(sec: Int = 30, uri: String = "content://gate/1.jpg", lat: Double? = 12.93848, lng: Double? = 80.23281) =
        UnreachableCommand.AttachGatePhoto(uri, lat, lng, at(sec))

    /** Calls, ping and GPS photo done within the first minute. */
    private fun completedChecklist(): UnreachableState = sm.start("ord-1042", t0)
        .does(UnreachableCommand.LogCall(at(5)))
        .does(UnreachableCommand.LogCall(at(40)))
        .does(UnreachableCommand.SendPing(at(45)))
        .does(photo(55))

    @Test
    fun start_hasEveryStepOutstandingInFixedOrder() {
        val s = sm.start("ord-1042", t0)
        assertEquals("ord-1042", s.orderId)
        assertEquals(t0, s.startedAtEpochMs)
        assertEquals(0, s.callAttemptsCount)
        assertFalse(s.isClosed)
        assertEquals(
            listOf(UnreachableStep.CALLS, UnreachableStep.PING, UnreachableStep.GATE_PHOTO, UnreachableStep.WAIT_TIMER),
            sm.remainingSteps(s, t0),
        )
        assertEquals(300, sm.secondsRemaining(s, t0))
        assertFalse(sm.isEligible(s, t0))
        assertEquals(300, UnreachableProtocolStateMachine.PROTOCOL_SECONDS)
        assertEquals(2, UnreachableProtocolStateMachine.MIN_CALL_ATTEMPTS)
    }

    @Test
    fun remainingSteps_keepOrderWhateverTheCompletionOrder() {
        // Photo first, then ping: remaining list stays in canonical order.
        var s = sm.start("o", t0).does(photo(10))
        assertEquals(listOf(UnreachableStep.CALLS, UnreachableStep.PING, UnreachableStep.WAIT_TIMER), sm.remainingSteps(s, at(10)))
        s = s.does(UnreachableCommand.SendPing(at(20)))
        assertEquals(listOf(UnreachableStep.CALLS, UnreachableStep.WAIT_TIMER), sm.remainingSteps(s, at(20)))
        s = s.does(UnreachableCommand.LogCall(at(30)))
        assertEquals("one call is not enough", listOf(UnreachableStep.CALLS, UnreachableStep.WAIT_TIMER), sm.remainingSteps(s, at(30)))
        s = s.does(UnreachableCommand.LogCall(at(60)))
        assertEquals(listOf(UnreachableStep.WAIT_TIMER), sm.remainingSteps(s, at(60)))
        assertEquals(emptyList<UnreachableStep>(), sm.remainingSteps(s, at(300)))
        // Timer elapsed but nothing else done: WAIT_TIMER is the only one missing from the list.
        val idle = sm.start("o", t0)
        assertEquals(
            listOf(UnreachableStep.CALLS, UnreachableStep.PING, UnreachableStep.GATE_PHOTO),
            sm.remainingSteps(idle, at(600)),
        )
    }

    @Test
    fun close_missingCalls_isChecklistIncomplete() {
        val s = sm.start("o", t0)
            .does(UnreachableCommand.LogCall(at(5)))
            .does(UnreachableCommand.SendPing(at(10)))
            .does(photo(20))
        assertEquals(1, s.callAttemptsCount)
        rejected(sm.reduce(s, UnreachableCommand.Close(UnreachableResolution.RETURN_TO_BRANCH, at(900))), UnreachableError.CHECKLIST_INCOMPLETE, s)
        assertFalse(sm.isEligible(s, at(900)))
    }

    @Test
    fun close_missingPing_isChecklistIncomplete() {
        val s = sm.start("o", t0)
            .does(UnreachableCommand.LogCall(at(5)))
            .does(UnreachableCommand.LogCall(at(50)))
            .does(photo(20))
        rejected(sm.reduce(s, UnreachableCommand.Close(UnreachableResolution.SAFE_DROP_AT_GATE, at(900))), UnreachableError.CHECKLIST_INCOMPLETE, s)
        assertEquals(listOf(UnreachableStep.PING), sm.remainingSteps(s, at(900)))
    }

    @Test
    fun close_missingPhoto_isChecklistIncomplete() {
        val s = sm.start("o", t0)
            .does(UnreachableCommand.LogCall(at(5)))
            .does(UnreachableCommand.LogCall(at(50)))
            .does(UnreachableCommand.SendPing(at(60)))
        rejected(sm.reduce(s, UnreachableCommand.Close(UnreachableResolution.SAFE_DROP_AT_GATE, at(900))), UnreachableError.CHECKLIST_INCOMPLETE, s)
        assertEquals(listOf(UnreachableStep.GATE_PHOTO), sm.remainingSteps(s, at(900)))
    }

    @Test
    fun close_checklistIncompleteTakesPrecedenceOverTimer() {
        val s = sm.start("o", t0)
        rejected(sm.reduce(s, UnreachableCommand.Close(UnreachableResolution.RETURN_TO_BRANCH, at(10))), UnreachableError.CHECKLIST_INCOMPLETE, s)
    }

    @Test
    fun close_timerBoundary_299sRejected_300sAccepted() {
        val s = completedChecklist()
        assertEquals(listOf(UnreachableStep.WAIT_TIMER), sm.remainingSteps(s, at(299)))
        assertEquals(1, sm.secondsRemaining(s, at(299)))
        assertEquals("rounded up: 0.5 s left still shows 1", 1, sm.secondsRemaining(s, at(299, 500)))
        assertFalse(sm.isEligible(s, at(299)))
        assertFalse(sm.isEligible(s, at(299, 999)))
        rejected(sm.reduce(s, UnreachableCommand.Close(UnreachableResolution.RETURN_TO_BRANCH, at(299))), UnreachableError.TIMER_NOT_ELAPSED, s)
        rejected(sm.reduce(s, UnreachableCommand.Close(UnreachableResolution.RETURN_TO_BRANCH, at(299, 999))), UnreachableError.TIMER_NOT_ELAPSED, s)

        assertEquals(0, sm.secondsRemaining(s, at(300)))
        assertTrue(sm.isEligible(s, at(300)))
        val closed = ok(sm.reduce(s, UnreachableCommand.Close(UnreachableResolution.RETURN_TO_BRANCH, at(300))))
        assertTrue(closed.isClosed)
        assertEquals(UnreachableResolution.RETURN_TO_BRANCH, closed.resolution)
        assertEquals(at(300), closed.closedAtEpochMs)
    }

    @Test
    fun secondsRemaining_countsDownAndClamps() {
        val s = sm.start("o", t0)
        assertEquals(300, sm.secondsRemaining(s, t0))
        assertEquals(240, sm.secondsRemaining(s, at(60)))
        assertEquals(0, sm.secondsRemaining(s, at(3_600)))
        assertEquals("clock before start never exceeds 300", 300, sm.secondsRemaining(s, t0 - 60_000))
    }

    @Test
    fun photoWithoutGps_isRejected() {
        val s = sm.start("o", t0)
        rejected(sm.reduce(s, photo(lat = null, lng = null)), UnreachableError.PHOTO_WITHOUT_GPS, s)
        rejected(sm.reduce(s, photo(lat = 12.9, lng = null)), UnreachableError.PHOTO_WITHOUT_GPS, s)
        rejected(sm.reduce(s, photo(lat = null, lng = 80.2)), UnreachableError.PHOTO_WITHOUT_GPS, s)
        rejected(sm.reduce(s, photo(lat = Double.NaN, lng = 80.2)), UnreachableError.PHOTO_WITHOUT_GPS, s)
        rejected(sm.reduce(s, photo(lat = 120.0, lng = 80.2)), UnreachableError.PHOTO_WITHOUT_GPS, s)
        assertTrue(UnreachableStep.GATE_PHOTO in sm.remainingSteps(s, at(30)))
    }

    @Test
    fun blankPhoto_isRejected_evenWithoutGps() {
        val s = sm.start("o", t0)
        rejected(sm.reduce(s, photo(uri = "")), UnreachableError.BLANK_PHOTO, s)
        rejected(sm.reduce(s, photo(uri = "   ")), UnreachableError.BLANK_PHOTO, s)
        rejected(sm.reduce(s, photo(uri = "", lat = null, lng = null)), UnreachableError.BLANK_PHOTO, s)
    }

    @Test
    fun photoRetake_replacesPrevious_andRepeatedPingKeepsFirstTimestamp() {
        val s = sm.start("o", t0)
            .does(photo(10, uri = "content://gate/a.jpg", lat = 12.1, lng = 80.1))
            .does(photo(20, uri = "content://gate/b.jpg", lat = 12.2, lng = 80.2))
            .does(UnreachableCommand.SendPing(at(30)))
            .does(UnreachableCommand.SendPing(at(90)))
        assertEquals("content://gate/b.jpg", s.gatePhotoUri)
        assertEquals(12.2, s.gateLat!!, 0.0)
        assertEquals(80.2, s.gateLng!!, 0.0)
        assertEquals(at(20), s.gatePhotoAtEpochMs)
        assertEquals(at(30), s.pingSentAtEpochMs)
    }

    @Test
    fun anyCommandAfterClose_isAlreadyClosed() {
        val closed = completedChecklist().does(UnreachableCommand.Close(UnreachableResolution.SAFE_DROP_AT_GATE, at(320)))
        rejected(sm.reduce(closed, UnreachableCommand.Close(UnreachableResolution.RETURN_TO_BRANCH, at(400))), UnreachableError.ALREADY_CLOSED, closed)
        rejected(sm.reduce(closed, UnreachableCommand.LogCall(at(400))), UnreachableError.ALREADY_CLOSED, closed)
        rejected(sm.reduce(closed, UnreachableCommand.SendPing(at(400))), UnreachableError.ALREADY_CLOSED, closed)
        rejected(sm.reduce(closed, photo(400)), UnreachableError.ALREADY_CLOSED, closed)
        // ALREADY_CLOSED wins even over photo validation errors.
        rejected(sm.reduce(closed, photo(400, uri = "")), UnreachableError.ALREADY_CLOSED, closed)
        assertEquals(UnreachableResolution.SAFE_DROP_AT_GATE, closed.resolution)
        assertEquals(0, sm.secondsRemaining(closed, at(320)))
        assertTrue(sm.isEligible(closed, at(10_000)))
    }

    @Test
    fun timestampsBeforeStart_areClamped() {
        val early = t0 - 120_000
        val s = sm.start("o", t0)
            .does(UnreachableCommand.LogCall(early))
            .does(UnreachableCommand.LogCall(at(10)))
            .does(UnreachableCommand.SendPing(early))
            .does(UnreachableCommand.AttachGatePhoto("content://gate/1.jpg", 12.9, 80.2, early))
        assertEquals(listOf(t0, at(10)), s.callAttemptsAtEpochMs)
        assertEquals(t0, s.pingSentAtEpochMs)
        assertEquals(t0, s.gatePhotoAtEpochMs)
        // A back-dated close cannot fake an elapsed timer.
        rejected(sm.reduce(s, UnreachableCommand.Close(UnreachableResolution.RETURN_TO_BRANCH, early)), UnreachableError.TIMER_NOT_ELAPSED, s)
        rejected(sm.reduce(s, UnreachableCommand.Close(UnreachableResolution.RETURN_TO_BRANCH, Long.MIN_VALUE)), UnreachableError.TIMER_NOT_ELAPSED, s)
    }

    @Test
    fun auditPayload_beforeClose_isIneligibleSnapshot() {
        val s = completedChecklist()
        val audit = sm.auditPayload(s, at(120), "evt-1")
        assertEquals(
            UnreachableAudit(
                orderId = "ord-1042",
                startedAtEpochMs = t0,
                callAttemptsCount = 2,
                callAttemptsAtEpochMs = listOf(at(5), at(40)),
                pingSentAtEpochMs = at(45),
                gatePhotoUri = "content://gate/1.jpg",
                gateLat = 12.93848,
                gateLng = 80.23281,
                eligibleForPenaltyFreeClose = false,
                resolution = null,
                closedAtEpochMs = null,
                clientEventId = "evt-1",
            ),
            audit,
        )
        assertTrue("eligibility is computed at nowMs", sm.auditPayload(s, at(300), "evt-1").eligibleForPenaltyFreeClose)
        assertFalse(sm.auditPayload(sm.start("o", t0), at(900), "e").eligibleForPenaltyFreeClose)
    }

    @Test
    fun auditPayload_afterClose_carriesResolution_andIsImmutable() {
        val s = completedChecklist()
        val closed = s.does(UnreachableCommand.Close(UnreachableResolution.SAFE_DROP_AT_GATE, at(305)))
        val audit = sm.auditPayload(closed, at(400), "evt-close")
        assertTrue(audit.eligibleForPenaltyFreeClose)
        assertEquals(UnreachableResolution.SAFE_DROP_AT_GATE, audit.resolution)
        assertEquals(at(305), audit.closedAtEpochMs)
        assertEquals("evt-close", audit.clientEventId)
        assertEquals(2, audit.callAttemptsCount)

        // Call timestamps are copied, not shared.
        assertNotSame(closed.callAttemptsAtEpochMs, audit.callAttemptsAtEpochMs)
        assertEquals(closed.callAttemptsAtEpochMs, audit.callAttemptsAtEpochMs)

        // A snapshot taken earlier is unaffected by later commands.
        val early = sm.auditPayload(s, at(100), "evt-a")
        val more = s.does(UnreachableCommand.LogCall(at(200))).does(photo(210, uri = "content://gate/2.jpg"))
        assertEquals(2, early.callAttemptsCount)
        assertEquals(listOf(at(5), at(40)), early.callAttemptsAtEpochMs)
        assertEquals("content://gate/1.jpg", early.gatePhotoUri)
        assertEquals(3, more.callAttemptsCount)
        // Same inputs → equal snapshot (pure).
        assertEquals(sm.auditPayload(closed, at(400), "evt-close"), audit)
    }

    // =================================================================== change helper

    private val change = ChangeHelperCalculator

    @Test
    fun change_exactOverpaidShort() {
        assertEquals(ChangeResult.ReturnChange(85, listOf(50, 20, 10, 5)), change.computeChange(415, 500))
        assertEquals(ChangeResult.Shortfall(215), change.computeChange(415, 200))
        assertEquals(ChangeResult.Exact, change.computeChange(415, 415))
        assertEquals(ChangeResult.ReturnChange(585, listOf(500, 50, 20, 10, 5)), change.computeChange(415, 1000))
        assertEquals(ChangeResult.ReturnChange(550, listOf(500, 50)), change.computeChange(1450, 2000))
        assertEquals(ChangeResult.Shortfall(100), change.computeChange(2100, 2000))
        assertEquals(ChangeResult.ReturnChange(1, listOf(1)), change.computeChange(499, 500))
    }

    @Test
    fun change_invalidInputs() {
        assertEquals(ChangeResult.Invalid, change.computeChange(0, 500))
        assertEquals(ChangeResult.Invalid, change.computeChange(-415, 500))
        assertEquals(ChangeResult.Invalid, change.computeChange(415, 0))
        assertEquals(ChangeResult.Invalid, change.computeChange(415, -500))
        assertEquals(ChangeResult.Invalid, change.forPreset(0, TenderPreset.EXACT))
        assertEquals(ChangeResult.Invalid, change.forPreset(-1, TenderPreset.NOTE_500))
    }

    @Test
    fun change_forPreset() {
        assertEquals(ChangeResult.Exact, change.forPreset(415, TenderPreset.EXACT))
        assertEquals(ChangeResult.ReturnChange(85, listOf(50, 20, 10, 5)), change.forPreset(415, TenderPreset.NOTE_500))
        assertEquals(ChangeResult.Shortfall(215), change.forPreset(415, TenderPreset.NOTE_200))
        assertEquals(ChangeResult.ReturnChange(1585, listOf(500, 500, 500, 50, 20, 10, 5)), change.forPreset(415, TenderPreset.NOTE_2000))
        assertNull(TenderPreset.EXACT.amount)
        assertEquals(listOf(200, 500, 1000, 2000), TenderPreset.entries.mapNotNull { it.amount })
    }

    @Test
    fun change_presetsFor() {
        assertEquals(
            listOf(TenderPreset.EXACT, TenderPreset.NOTE_500, TenderPreset.NOTE_1000, TenderPreset.NOTE_2000),
            change.presetsFor(415),
        )
        assertEquals(listOf(TenderPreset.EXACT, TenderPreset.NOTE_2000), change.presetsFor(1450))
        assertEquals("nothing covers ₹2,100: still offer the ₹2,000 note", listOf(TenderPreset.EXACT, TenderPreset.NOTE_2000), change.presetsFor(2100))
        assertEquals(TenderPreset.entries.toList(), change.presetsFor(150))
        assertEquals("a note equal to the amount counts", listOf(TenderPreset.EXACT, TenderPreset.NOTE_500, TenderPreset.NOTE_1000, TenderPreset.NOTE_2000), change.presetsFor(500))
        assertEquals(listOf(TenderPreset.EXACT, TenderPreset.NOTE_2000), change.presetsFor(2000))
        for (amount in listOf(-5, 0, 1, 199, 200, 201, 999, 1000, 1001, 1999, 2000, 2001, 50_000)) {
            val presets = change.presetsFor(amount)
            assertEquals(TenderPreset.EXACT, presets.first())
            assertTrue("≥ 1 note preset for $amount", presets.count { it.amount != null } >= 1)
        }
    }

    @Test
    fun change_parseCustom() {
        assertEquals(500, change.parseCustom("500"))
        assertEquals(750, change.parseCustom(" 750 "))
        assertEquals(1, change.parseCustom("1"))
        assertEquals(100_000, change.parseCustom("100000"))
        assertEquals(50, change.parseCustom("0050"))
        assertNull(change.parseCustom("100001"))
        assertNull(change.parseCustom("0"))
        assertNull(change.parseCustom(""))
        assertNull(change.parseCustom("   "))
        assertNull(change.parseCustom("abc"))
        assertNull(change.parseCustom("-5"))
        assertNull(change.parseCustom("+5"))
        assertNull(change.parseCustom("5.0"))
        assertNull(change.parseCustom("1,000"))
        assertNull(change.parseCustom("₹500"))
        assertNull(change.parseCustom("5 00"))
        assertNull("non-ASCII digits", change.parseCustom("०१"))
        assertNull(change.parseCustom("99999999999999999999"))
    }

    @Test
    fun change_breakdownIsGreedyAndSums() {
        assertEquals(listOf(50, 20, 10, 5), change.breakdown(85))
        assertEquals(listOf(500, 500, 500, 200, 100, 50, 20, 10, 5, 2, 2), change.breakdown(1889))
        assertEquals(listOf(2, 1), change.breakdown(3))
        assertEquals(emptyList<Int>(), change.breakdown(0))
        assertEquals(emptyList<Int>(), change.breakdown(-85))
        val denominations = setOf(500, 200, 100, 50, 20, 10, 5, 2, 1)
        for (amount in 1..3_000) {
            val notes = change.breakdown(amount)
            assertEquals("sum for $amount", amount, notes.sum())
            assertTrue(notes.all { it in denominations })
            assertEquals("largest first for $amount", notes.sortedDescending(), notes)
        }
    }

    // =================================================================== net profit

    private val profit = NetProfitCalculator
    private val rider = RiderProfile(
        id = "rdr-7",
        name = "Murugan S",
        phone = "+919000000007",
        branch = Branch(id = "br-tpk", name = "Sandos Thoraipakkam", area = "OMR", lat = 12.94, lng = 80.23),
    )
    private val statement = DemoFixturesV11.monthlyStatement(rider, "November 2026", t0)

    private val earnings = Earnings(
        todayTrips = 14,
        todayEarnings = 1_200,
        onTimeStreak = 6,
        week = listOf(
            DayEarning("Mon", "2026-12-07", 900, 11),
            DayEarning("Tue", "2026-12-08", 1_100, 13),
            DayEarning("Wed", "2026-12-09", 1_250, 15),
        ),
        weekBreakdown = EarningsBreakdown(basePay = 9_999),
        kmRiddenToday = 38.4,
        kmRiddenWeek = 412.6,
        onlineMinutesToday = 312,
        onlineMinutesWeek = 2_870,
    )

    @Test
    fun profit_demoStatementNumbers() {
        assertEquals(21_102, statement.grossEarnings)
        val p = profit.compute(statement.grossEarnings, statement.kmRidden, 2.5)
        assertEquals(21_102, p.gross)
        assertEquals(1_480.5, p.kmRidden, 0.0)
        assertEquals(2.5, p.fuelRatePerKm, 0.0)
        assertEquals("1,480.5 km × ₹2.5 = 3,701.25 → 3,701", 3_701, p.fuelCost)
        assertEquals(17_401, p.net)
        assertEquals(3_701f / 21_102f, p.fuelCostRatio, 1e-6f)
        assertNull(p.netPerHour)
        assertEquals(statement, profit.applyToStatement(statement, 2.5))
        assertEquals(2.5, NetProfitCalculator.DEFAULT_FUEL_RATE, 0.0)
        assertEquals(50.0, NetProfitCalculator.MAX_FUEL_RATE, 0.0)
    }

    @Test
    fun profit_rateChangeRecomputesStatement() {
        val at3 = profit.applyToStatement(statement, 3.0)
        assertEquals(3.0, at3.fuelRatePerKm, 0.0)
        assertEquals("4,441.5 rounds half-up", 4_442, at3.estimatedFuelCost)
        assertEquals(16_660, at3.netTakeHome)
        assertEquals(statement.grossEarnings, at3.grossEarnings)
        assertEquals(statement.kmRidden, at3.kmRidden, 0.0)

        val at2 = profit.applyToStatement(statement, 2.0)
        assertEquals(2_961, at2.estimatedFuelCost)
        assertEquals(18_141, at2.netTakeHome)

        // Unusable rates fall back to the statement's own rate.
        assertEquals(statement, profit.applyToStatement(statement, 0.0))
        assertEquals(statement, profit.applyToStatement(statement, -1.0))
        assertEquals(statement, profit.applyToStatement(statement, Double.NaN))
        assertEquals(statement, profit.applyToStatement(statement, 51.0))
        // ... and to the default when the statement's rate is also unusable.
        val broken = statement.copy(fuelRatePerKm = 0.0, estimatedFuelCost = 0, netTakeHome = 0)
        assertEquals(statement, profit.applyToStatement(broken, -3.0))

        // NetProfit itself reacts to the rate.
        assertEquals(96, profit.compute(1_200, 38.4, 2.5).fuelCost)
        assertEquals(115, profit.compute(1_200, 38.4, 3.0).fuelCost)
        assertEquals(1_085, profit.compute(1_200, 38.4, 3.0).net)
    }

    @Test
    fun profit_zeroGrossAndZeroMinutes() {
        val p = profit.compute(0, 10.0, 2.5, onlineMinutes = 0)
        assertEquals(0, p.gross)
        assertEquals(25, p.fuelCost)
        assertEquals("a fuel-only day is a loss", -25, p.net)
        assertEquals(0f, p.fuelCostRatio, 0f)
        assertNull(p.netPerHour)
        assertNull(profit.compute(500, 1.0, 2.5, onlineMinutes = -30).netPerHour)
        val nothing = profit.compute(0, 0.0, 2.5)
        assertEquals(0, nothing.fuelCost)
        assertEquals(0, nothing.net)
        assertEquals(0f, nothing.fuelCostRatio, 0f)
    }

    @Test
    fun profit_negativeAndNonFiniteInputsClampToZero() {
        val p = profit.compute(-100, -5.0, -2.5, onlineMinutes = 60)
        assertEquals(0, p.gross)
        assertEquals(0.0, p.kmRidden, 0.0)
        assertEquals(0.0, p.fuelRatePerKm, 0.0)
        assertEquals(0, p.fuelCost)
        assertEquals(0, p.net)
        assertEquals(0, p.netPerHour)
        assertEquals(0, profit.compute(500, Double.NaN, 2.5).fuelCost)
        assertEquals(0, profit.compute(500, 10.0, Double.POSITIVE_INFINITY).fuelCost)
        assertEquals(500, profit.compute(500, 10.0, -2.5).net)
        // Absurd inputs saturate instead of overflowing.
        assertEquals(Int.MAX_VALUE, profit.compute(0, 1e300, 50.0).fuelCost)
    }

    @Test
    fun profit_roundingIsHalfUp() {
        assertEquals(3, profit.compute(100, 1.0, 2.5).fuelCost)       // 2.5 → 3
        assertEquals(1, profit.compute(100, 0.2, 2.5).fuelCost)       // 0.5 → 1
        assertEquals(0, profit.compute(100, 0.1, 2.5).fuelCost)       // 0.25 → 0
        assertEquals(3, profit.compute(100, 1.1, 2.5).fuelCost)       // 2.75 → 3
        assertEquals(2, profit.compute(100, 3.0, 0.5).fuelCost)       // 1.5 → 2
        assertEquals("decimal, not binary, maths", 101, profit.compute(1_000, 1.005, 100.0).fuelCost) // 100.5 → 101
        // netPerHour: 1,104 net over 312 min = 212.3 → 212; 30 over 4 min = 450 exactly; 1 over 120 min = 0.5 → 1.
        assertEquals(212, profit.compute(1_200, 38.4, 2.5, 312).netPerHour)
        assertEquals(450, profit.compute(30, 0.0, 2.5, 4).netPerHour)
        assertEquals(1, profit.compute(1, 0.0, 2.5, 120).netPerHour)
    }

    @Test
    fun profit_todayAndWeekFromEarnings() {
        val today = profit.today(earnings, 2.5)
        assertEquals(1_200, today.gross)
        assertEquals(38.4, today.kmRidden, 0.0)
        assertEquals(96, today.fuelCost)
        assertEquals(1_104, today.net)
        assertEquals(0.08f, today.fuelCostRatio, 1e-6f)
        assertEquals(212, today.netPerHour)

        val week = profit.week(earnings, 2.5)
        assertEquals("sum of day amounts wins over the breakdown", 3_250, week.gross)
        assertEquals(412.6, week.kmRidden, 0.0)
        assertEquals("1,031.5 → 1,032", 1_032, week.fuelCost)
        assertEquals(2_218, week.net)
        assertEquals(46, week.netPerHour) // 2,218 × 60 / 2,870 = 46.37

        val noDays = earnings.copy(week = emptyList(), weekBreakdown = EarningsBreakdown(basePay = 2_000, distancePay = 800, tips = 200))
        assertEquals(3_000, profit.week(noDays, 2.5).gross)

        val fresh = Earnings(todayTrips = 0, todayEarnings = 0, onTimeStreak = 0)
        val t = profit.today(fresh, 2.5)
        assertEquals(0, t.gross)
        assertEquals(0, t.net)
        assertNull(t.netPerHour)
        assertEquals(0, profit.week(fresh, 2.5).gross)
    }

    @Test
    fun profit_sanitizeRate() {
        assertEquals(2.5, profit.sanitizeRate("2.5")!!, 0.0)
        assertEquals(2.5, profit.sanitizeRate("2,5")!!, 0.0)
        assertEquals(3.0, profit.sanitizeRate(" 3 ")!!, 0.0)
        assertEquals(50.0, profit.sanitizeRate("50")!!, 0.0)
        assertEquals(0.5, profit.sanitizeRate(".5")!!, 0.0)
        assertEquals(4.0, profit.sanitizeRate("4.")!!, 0.0)
        assertEquals(0.1, profit.sanitizeRate("0.1")!!, 0.0)
        for (bad in listOf("0", "0.0", "-1", "abc", "51", "50.01", "", "  ", "NaN", "Infinity", "1e1", "2.5.1", "2,5,1", "₹2.5", "0x2", "2 .5")) {
            assertNull("'$bad' must be rejected", profit.sanitizeRate(bad))
        }
    }
}
