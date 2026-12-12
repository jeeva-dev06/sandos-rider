package com.sandos.rider

import com.sandos.rider.data.api.DemoRiderRepository
import com.sandos.rider.data.api.DutyStatus
import com.sandos.rider.data.api.ItemFlag
import com.sandos.rider.data.api.KitchenStatus
import com.sandos.rider.data.api.OrderStatus
import com.sandos.rider.data.api.PaymentCollectedMode
import com.sandos.rider.data.api.RiderRepository
import com.sandos.rider.data.auth.InMemoryTokenStore
import com.sandos.rider.data.offline.OfflineActionQueue
import com.sandos.rider.data.prefs.InMemorySettingsRepository
import com.sandos.rider.location.TrackingController
import com.sandos.rider.location.TrackingMode
import com.sandos.rider.ui.RiderAction
import com.sandos.rider.ui.RiderViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * End-to-end check of the stakeholder Demo Mode: the real [RiderViewModel] driving the real
 * [DemoRiderRepository] on virtual time through one complete Chennai OMR delivery loop.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DemoLoopTest {

    @get:Rule val tmp = TemporaryFolder()

    private val dispatcher = UnconfinedTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    @Test
    fun fullDemoDeliveryLoop() = runTest(dispatcher) {
        val start = 1_765_500_000_000L
        val clock = { start + testScheduler.currentTime }
        val demo = DemoRiderRepository(backgroundScope, clock)
        val tracking = mutableListOf<TrackingMode>()
        val vm = RiderViewModel(
            settings = InMemorySettingsRepository(),
            repositories = MutableStateFlow<RiderRepository>(demo),
            tokenStore = InMemoryTokenStore(),
            offlineQueue = OfflineActionQueue(File(tmp.root, "queue.json")),
            connectivity = MutableStateFlow(true),
            tracking = TrackingController { mode, _ -> tracking += mode },
            clock = clock,
        )
        fun s() = vm.state.value
        fun step(ms: Long = 1_500) { advanceTimeBy(ms); runCurrent() }

        // 1. Try Demo Mode -> logged in with the opening Thoraipakkam shift.
        vm.dispatch(RiderAction.StartDemo); step(3_000)
        assertTrue(s().isLoggedIn)
        assertTrue(s().demoMode)
        val tripsBefore = s().earnings!!.todayTrips
        val cashBefore = s().vault!!.cashInHand

        // 2. Go online -> incoming offer with a live countdown.
        vm.dispatch(RiderAction.ToggleDuty); step()
        assertEquals(DutyStatus.ONLINE, s().duty)
        assertEquals(TrackingMode.IDLE_ONLINE, tracking.last())
        step(5_000)
        assertNotNull(s().incomingOffer)
        val offer = s().incomingOffer!!
        assertEquals("SND-1042", offer.order.orderNumber)
        assertTrue(s().offerSecondsLeft in 1..30)
        assertTrue(offer.order.items.any { ItemFlag.FREE_OFFER in it.flags && it.name.contains("Mojito") })

        // 3. Accept -> active order, live KDS countdown reaches READY.
        vm.dispatch(RiderAction.AcceptOffer(offer.offerId)); step()
        assertNull(s().incomingOffer)
        val order = s().activeOrder!!
        assertEquals(TrackingMode.ACTIVE_DELIVERY, tracking.last())
        step(24_000)
        assertEquals(KitchenStatus.READY, s().activeOrder!!.kitchenStatus)

        // 4. Counter, bag check (incl. free mojito), pickup, arrive.
        vm.dispatch(RiderAction.ReachedKitchen)
        order.items.forEach { vm.dispatch(RiderAction.ToggleBagItem(it.id)) }
        vm.dispatch(RiderAction.ConfirmBag)
        assertTrue(s().delivery!!.bagVerified)
        vm.dispatch(RiderAction.ConfirmPickup); step()
        assertEquals(OrderStatus.PICKED_UP, s().delivery!!.status)
        vm.dispatch(RiderAction.ConfirmArrived); step()
        assertEquals(OrderStatus.ARRIVED_AT_DROP, s().delivery!!.status)

        // 5. PIN 4829 + cash -> delivered.
        vm.dispatch(RiderAction.OpenPinSheet)
        assertTrue(s().showPinSheet)
        vm.dispatch(RiderAction.EnterPin("1111"))
        assertNotNull(s().deliveryError)
        vm.dispatch(RiderAction.EnterPin(DemoRiderRepository.DEMO_PIN))
        assertTrue(s().delivery!!.pinVerified)
        vm.dispatch(RiderAction.SelectPayment(PaymentCollectedMode.COD_CASH))
        vm.dispatch(RiderAction.CompleteDelivery); step()

        // 6. Vault + earnings updated, tracking back to idle.
        assertNull(s().activeOrder)
        assertEquals(order.payout, s().lastDeliveredPayout)
        assertEquals(tripsBefore + 1, s().earnings!!.todayTrips)
        assertEquals(cashBefore + order.codAmount, s().vault!!.cashInHand)
        assertTrue(s().cashShift!!.ledger.any { it.orderNumber == "SND-1042" })
        assertEquals(TrackingMode.IDLE_ONLINE, tracking.last())

        // 7. Loop continues: the next offer arrives.
        step(10_000)
        assertNotNull(s().incomingOffer)
        assertEquals("SND-1043", s().incomingOffer!!.order.orderNumber)
    }
}
