package com.sandos.rider

import com.sandos.rider.audio.VoiceAnnouncer
import com.sandos.rider.audio.VoiceCue
import com.sandos.rider.data.api.BagColorTag
import com.sandos.rider.data.api.BreakReason
import com.sandos.rider.data.api.BreakdownReason
import com.sandos.rider.data.api.DemoFixturesV11
import com.sandos.rider.data.api.DemoRiderRepository
import com.sandos.rider.data.api.DemoScenario
import com.sandos.rider.data.api.EscalationReason
import com.sandos.rider.data.api.EscalationState
import com.sandos.rider.data.api.KitchenStatus
import com.sandos.rider.data.api.OrderStatus
import com.sandos.rider.data.api.PaymentCollectedMode
import com.sandos.rider.data.api.RelayStatus
import com.sandos.rider.data.api.RiderRepository
import com.sandos.rider.data.api.UnreachableResolution
import com.sandos.rider.data.auth.InMemoryTokenStore
import com.sandos.rider.data.offline.OfflineActionQueue
import com.sandos.rider.data.prefs.InMemorySettingsRepository
import com.sandos.rider.i18n.Lang
import com.sandos.rider.location.TrackingController
import com.sandos.rider.pdf.StatementExporter
import com.sandos.rider.ui.RiderAction
import com.sandos.rider.ui.RiderViewModel
import com.sandos.rider.ui.StatementExport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * End-to-end v1.1 check: the real [RiderViewModel] on the corridor-batch Demo Mode, through transparent payout,
 * ORANGE/TEAL bag verification, live wait-pay, gate notes, escalation, a delivered drop, the 5-minute unreachable
 * audit, kitchen pulse, break, net profit, the monthly statement export and a bike-breakdown bag relay.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DemoLoopV11Test {

    @get:Rule val tmp = TemporaryFolder()

    private val dispatcher = UnconfinedTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    private class RecordingVoice : VoiceAnnouncer {
        val cues = mutableListOf<VoiceCue>()
        var lastExtra: String? = null
        override fun announce(cue: VoiceCue, lang: Lang, amount: Int?, extra: String?) {
            cues += cue
            if (extra != null) lastExtra = extra
        }
    }

    @Test
    fun corridorBatchLoopExercisesEveryRiderFirstFeature() = runTest(dispatcher) {
        val start = 1_765_500_000_000L
        val clock = { start + testScheduler.currentTime }
        val demo = DemoRiderRepository(backgroundScope, clock, DemoScenario.CORRIDOR_BATCH)
        val settings = InMemorySettingsRepository()
        val voice = RecordingVoice()
        val exporter = StatementExporter { statement, _ ->
            assertEquals(3.0, statement.fuelRatePerKm, 0.0)
            Result.success("content://statement/${statement.monthLabel}")
        }
        val vm = RiderViewModel(
            settings = settings,
            repositories = MutableStateFlow<RiderRepository>(demo),
            tokenStore = InMemoryTokenStore(),
            offlineQueue = OfflineActionQueue(File(tmp.root, "queue.json")),
            connectivity = MutableStateFlow(true),
            tracking = TrackingController { _, _ -> },
            clock = clock,
            voice = voice,
            statementExporter = exporter,
        )
        fun s() = vm.state.value
        fun step(ms: Long = 1_500) { advanceTimeBy(ms); runCurrent() }

        vm.dispatch(RiderAction.StartDemo); step(3_000)
        assertTrue(s().isLoggedIn)
        val tripsBefore = s().earnings!!.todayTrips
        assertNotNull(s().netProfitToday)

        // 1. Transparent, guaranteed payout for a 2-order corridor batch.
        vm.dispatch(RiderAction.ToggleDuty); step(5_000)
        val offer = s().incomingOffer!!
        assertTrue(offer.isBatch)
        assertEquals(133, offer.payoutBreakdown!!.guaranteedTotal)
        assertEquals(offer.payoutBreakdown!!.guaranteedTotal, offer.payoutBreakdown!!.itemizedTotal)
        assertTrue(VoiceCue.BATCH_OFFER in voice.cues)

        vm.dispatch(RiderAction.AcceptOffer(offer.offerId)); step()
        val batch = s().batch!!
        assertTrue(batch.isBatched)
        assertEquals(listOf("SND-1042", "SND-1043"), batch.slots.map { it.order.orderNumber })
        assertEquals("SND-1042", s().activeOrder!!.orderNumber)
        val orange = batch.slots[0].order
        val teal = batch.slots[1].order
        step(24_000)
        assertEquals(KitchenStatus.READY, s().activeOrder!!.kitchenStatus)

        // 2. Live KDS wait-pay: the demo counter has already run 8:15 -> +₹4.
        vm.dispatch(RiderAction.ReachedKitchen); step()
        val wait = s().waitPay!!
        assertTrue(wait.active)
        assertEquals(4, wait.amount)
        assertTrue(VoiceCue.WAIT_PAY_STARTED in voice.cues)
        step(60_000)
        assertEquals(6, s().waitPay!!.amount)

        // 3. One-tap escalation, acknowledged by the shift lead.
        vm.dispatch(RiderAction.SendEscalation(EscalationReason.LONG_COUNTER_WAIT)); step(2_500)
        assertEquals(EscalationState.ACKNOWLEDGED, s().escalation!!.state)
        assertEquals(DemoFixturesV11.SHIFT_LEAD_NAME, s().escalation!!.acknowledgedBy)

        // 4. ORANGE bag: pickup is refused until the right bag colour is confirmed.
        orange.items.forEach { vm.dispatch(RiderAction.ToggleBagItem(it.id)) }
        vm.dispatch(RiderAction.ConfirmBag)
        vm.dispatch(RiderAction.ConfirmPickup); step()
        assertEquals(OrderStatus.AT_KITCHEN, s().delivery!!.status)
        vm.dispatch(RiderAction.VerifyBagColor(orange.id, BagColorTag.TEAL))
        assertFalse(s().batch!!.slot(orange.id)!!.bagColorVerified)
        vm.dispatch(RiderAction.VerifyBagColor(orange.id, BagColorTag.ORANGE))
        vm.dispatch(RiderAction.ConfirmPickup); step()
        assertEquals(OrderStatus.PICKED_UP, s().batch!!.slot(orange.id)!!.delivery.status)
        assertTrue(s().waitPay!!.stopped)

        // Leaving with only one bag is refused.
        vm.dispatch(RiderAction.ConfirmArrived); step()
        assertEquals(OrderStatus.PICKED_UP, s().batch!!.slot(orange.id)!!.delivery.status)

        // 5. TEAL bag, then the run refocuses on drop #1.
        vm.dispatch(RiderAction.FocusOrder(teal.id))
        teal.items.forEach { vm.dispatch(RiderAction.ToggleBagItem(it.id)) }
        vm.dispatch(RiderAction.ConfirmBag)
        vm.dispatch(RiderAction.VerifyBagColor(teal.id, BagColorTag.TEAL))
        vm.dispatch(RiderAction.ConfirmPickup); step()
        assertTrue(s().batch!!.pickupComplete)
        assertEquals(orange.id, s().activeOrder!!.id)

        // 6. Gate Notes for OMR Tech Park, plus a new tip from this rider.
        vm.dispatch(RiderAction.ConfirmArrived); step()
        assertEquals(OrderStatus.ARRIVED_AT_DROP, s().delivery!!.status)
        assertTrue(s().gateNotes.isNotEmpty())
        assertTrue(s().gateNotes.all { it.buildingKey == DemoFixturesV11.OMR_TECH_PARK_KEY })
        assertTrue(VoiceCue.ARRIVED in voice.cues && VoiceCue.COD_COLLECT in voice.cues)
        val notesBefore = s().gateNotes.size
        vm.dispatch(RiderAction.SaveGateNote(emptyList(), "Lift B is faster after 7 PM")); step()
        assertEquals(notesBefore + 1, s().gateNotes.size)

        // 7. PIN + cash: payout plus frozen wait-pay; the TEAL drop takes focus.
        vm.dispatch(RiderAction.OpenPinSheet)
        vm.dispatch(RiderAction.EnterPin(DemoRiderRepository.DEMO_PIN))
        vm.dispatch(RiderAction.SelectPayment(PaymentCollectedMode.COD_CASH))
        vm.dispatch(RiderAction.CompleteDelivery); step()
        assertEquals(orange.payout + 6, s().lastDeliveredPayout)
        assertEquals(teal.id, s().activeOrder!!.id)
        assertEquals(1, s().batch!!.deliveredCount)
        assertTrue(VoiceCue.DELIVERED in voice.cues)

        // 8. Customer unreachable: 2 calls, ping, gate photo + GPS, then the timer (demo starts at 4:30).
        vm.dispatch(RiderAction.ConfirmArrived); step()
        vm.dispatch(RiderAction.StartUnreachable)
        vm.dispatch(RiderAction.CloseUnreachable(UnreachableResolution.SAFE_DROP_AT_GATE)); step()
        assertFalse(s().unreachable!!.isClosed)
        vm.dispatch(RiderAction.LogUnreachableCall)
        vm.dispatch(RiderAction.LogUnreachableCall)
        vm.dispatch(RiderAction.SendUnreachablePing)
        vm.dispatch(RiderAction.AttachGatePhoto("content://gate/1043.jpg")); step()
        assertNotNull(s().unreachable!!.gateLat)
        step(31_000)
        vm.dispatch(RiderAction.CloseUnreachable(UnreachableResolution.SAFE_DROP_AT_GATE)); step(2_500)
        assertNull(s().activeOrder)
        assertNull(s().batch)
        assertNull(s().unreachable)
        assertEquals(tripsBefore + 2, s().earnings!!.todayTrips)

        // 9. Idle: Return-to-Kitchen pulse, then a streak-protected 15-minute break holds offers back.
        assertNotNull(s().kitchenPulse)
        vm.dispatch(RiderAction.StartBreak(BreakReason.WATER)); step(12_000)
        assertTrue(s().shift.isOnBreak)
        assertNull(s().incomingOffer)
        vm.dispatch(RiderAction.EndBreak); step(6_000)
        assertFalse(s().shift.isOnBreak)
        assertEquals(1, s().shift.breaksUsedToday)
        val next = s().incomingOffer!!
        assertFalse(next.isBatch)

        // 10. Net profit with an edited fuel rate, persisted, and the monthly statement PDF.
        vm.dispatch(RiderAction.SetFuelRate(3.0)); step()
        assertEquals(3.0, settings.settings.first().fuelRatePerKm, 0.0)
        assertEquals(3.0, s().netProfitToday!!.fuelRatePerKm, 0.0)
        vm.dispatch(RiderAction.ExportMonthlyStatement); step()
        assertTrue(s().statementExport is StatementExport.Ready)
        vm.dispatch(RiderAction.StatementHandled)
        assertEquals(StatementExport.Idle, s().statementExport)

        // 11. Bike breakdown: relay rider assigned with a 4-digit code, handover clears the bag.
        vm.dispatch(RiderAction.AcceptOffer(next.offerId)); step()
        assertNotNull(s().activeOrder)
        vm.dispatch(RiderAction.TriggerSos); step()
        assertNotNull(s().sosSentAtMs)
        vm.dispatch(RiderAction.RequestRelay(BreakdownReason.FLAT_TIRE)); step(2_500)
        val relay = s().relay!!
        assertEquals(RelayStatus.RELAY_ASSIGNED, relay.status)
        assertEquals(DemoFixturesV11.RELAY_RIDER_NAME, relay.incomingRiderName)
        val code = relay.handoverCode!!
        assertEquals(4, code.length)
        assertEquals(code, voice.lastExtra)
        vm.dispatch(RiderAction.ConfirmRelayHandover(if (code == "0000") "1111" else "0000")); step()
        assertEquals(RelayStatus.RELAY_ASSIGNED, s().relay!!.status)
        vm.dispatch(RiderAction.ConfirmRelayHandover(code)); step()
        assertEquals(RelayStatus.HANDED_OVER, s().relay!!.status)
        assertTrue(s().relay!!.codLiabilityLocked)
        assertNull(s().activeOrder)

        // 12. Heading Home + Rain/Glove lock persist through settings.
        vm.dispatch(RiderAction.SetHomeArea("Tambaram"))
        vm.dispatch(RiderAction.SetHeadingHome(true)); step()
        assertTrue(s().shift.headingHomeEnabled)
        assertTrue(settings.settings.first().headingHomeEnabled)
        vm.dispatch(RiderAction.SetScreenLocked(true))
        assertFalse(s().screenLocked) // lock needs Rain/Glove mode
        vm.dispatch(RiderAction.SetRainGloveMode(true)); step()
        vm.dispatch(RiderAction.SetScreenLocked(true))
        assertTrue(s().screenLocked)
    }
}
