package com.sandos.rider.e2e

import com.sandos.rider.data.api.AuthTokens
import com.sandos.rider.data.api.GeoPoint
import com.sandos.rider.data.api.RiderJson
import com.sandos.rider.data.api.RiderProfile
import com.sandos.rider.data.api.KitchenQueue
import com.sandos.rider.data.api.OrderStatus
import com.sandos.rider.data.api.PaymentCollectedMode
import com.sandos.rider.data.api.PaymentMode
import com.sandos.rider.data.api.RemoteRiderRepository
import com.sandos.rider.data.api.RiderEvent
import com.sandos.rider.data.api.RiderRepository
import com.sandos.rider.data.api.RiderSocket
import com.sandos.rider.data.auth.InMemoryTokenStore
import com.sandos.rider.data.offline.OfflineActionQueue
import com.sandos.rider.data.offline.replayQueuedAction
import com.sandos.rider.data.prefs.AppSettings
import com.sandos.rider.data.prefs.InMemorySettingsRepository
import com.sandos.rider.domain.ColdStartPolicy
import com.sandos.rider.domain.DoorstepUpiPhase
import com.sandos.rider.location.AdaptiveLocationPolicy
import com.sandos.rider.domain.OrderKind
import com.sandos.rider.domain.RoadRoute
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.RiderStrings
import com.sandos.rider.i18n.S
import com.sandos.rider.location.TrackingController
import com.sandos.rider.ui.RiderAction
import com.sandos.rider.ui.RiderUiState
import com.sandos.rider.ui.RiderViewModel
import com.sandos.rider.ui.components.orderKindLabel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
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

/**
 * End-to-end rider lifecycle against [FakeSandosBackend]: the real [RiderViewModel], the real
 * [RemoteRiderRepository] (Ktor over a mock engine that answers with the backend's exact JSON), the real
 * [RiderSocket] reconnect loop and the real offline queue replay, on virtual time.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RiderLifecycleE2ETest {

    @get:Rule val tmp = TemporaryFolder()

    private val dispatcher = UnconfinedTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    // ------------------------------------------------------------------ harness

    /**
     * @param asleepForMs the backend host is asleep (cold start) for this long from the start.
     * @param restoredSession the rider was already signed in when the app starts (session restore on launch).
     */
    private inner class Harness(
        val scope: TestScope,
        devSimulator: Boolean,
        asleepForMs: Long = 0,
        restoredSession: Boolean = false,
    ) {
        val start = 1_765_700_000_000L
        val clock = { start + scope.testScheduler.currentTime }
        val backend = FakeSandosBackend(clock).also { it.asleepUntil = start + asleepForMs }
        val ws = FakeRiderSocket()
        val tokens = InMemoryTokenStore().also { store ->
            if (restoredSession) {
                store.saveTokens(AuthTokens(accessToken = "at-301", refreshToken = "rt-301"))
                store.saveRider(RiderJson.decodeFromJsonElement(RiderProfile.serializer(), backend.rider))
            }
        }
        val connectivity = MutableStateFlow(true)
        val queue = OfflineActionQueue(java.io.File(tmp.root, "queue-${System.nanoTime()}.json"))
        val remote = RemoteRiderRepository(
            baseUrl = FakeSandosBackend.BASE_URL,
            tokenStore = tokens,
            onSessionExpired = {},
            debugLogging = false,
            engine = backend.engine(dispatcher),
        )
        val socket = RiderSocket(FakeSandosBackend.BASE_URL, { tokens.tokens()?.accessToken }, ws::session)
        val repo: RiderRepository = object : RiderRepository by remote {
            override val events: Flow<RiderEvent> = socket.events()
        }
        val vm = RiderViewModel(
            settings = InMemorySettingsRepository(AppSettings(serverUrl = FakeSandosBackend.BASE_URL, devRouteSimulator = devSimulator)),
            repositories = MutableStateFlow(repo),
            tokenStore = tokens,
            offlineQueue = queue,
            connectivity = connectivity,
            tracking = TrackingController { _, _ -> },
            clock = clock,
            locationProvider = { GeoPoint(12.9430, 80.2370) },
            simulatorRouteFetcher = { a, b ->
                val points = (0..10).map { i -> GeoPoint(a.lat + (b.lat - a.lat) * i / 10.0, a.lng + (b.lng - a.lng) * i / 10.0) }
                RoadRoute(points = points, durationSeconds = 240.0, isRoadSnapped = true)
            },
        )

        init {
            // Exactly how the Android / iOS containers replay queued lifecycle steps when the network returns.
            queue.startAutoFlush(scope.backgroundScope, connectivity) { replayQueuedAction(repo, it) }
        }

        fun s(): RiderUiState = vm.state.value

        fun step(ms: Long = 1_000) {
            scope.advanceTimeBy(ms)
            scope.runCurrent()
        }

        /** Steps virtual time (and lets the queue's disk I/O thread finish) until [done] or fails. */
        fun awaitUntil(what: String, maxSteps: Int = 200, stepMs: Long = 500, done: () -> Boolean) {
            repeat(maxSteps) {
                if (done()) return
                step(stepMs)
                Thread.sleep(2)
            }
            assertTrue("timed out waiting for: $what", done())
        }

        fun login() {
            vm.dispatch(RiderAction.RequestOtp("9000000002")); step()
            assertTrue(s().auth.otpSent)
            assertEquals("246810", s().auth.devOtp)
            vm.dispatch(RiderAction.VerifyOtp("9000000002", s().auth.devOtp!!)); step()
            assertTrue(s().isLoggedIn)
            assertEquals("Karthik S", s().rider!!.name)
            awaitUntil("socket connected") { ws.isConnected }
        }

        fun goOnline() {
            vm.dispatch(RiderAction.ToggleDuty); step()
            assertEquals(com.sandos.rider.data.api.DutyStatus.ONLINE, s().duty)
            assertEquals("ONLINE", backend.duty)
        }

        /** Dispatches a WS offer for [order] and accepts it. */
        fun offerAndAccept(order: FakeSandosBackend.Order) {
            assertTrue(ws.send(backend.offerFrame(order))); step()
            val offer = s().incomingOffer
            assertNotNull("offer frame shown", offer)
            assertEquals(order.id, offer!!.order.id)
            assertTrue(s().offerSecondsLeft > 0)
            vm.dispatch(RiderAction.AcceptOffer(offer.offerId)); step()
            assertNull(s().incomingOffer)
            assertEquals("accepted (${s().message} ${backend.calls.takeLast(3)})", order.id, s().activeOrder?.id)
            assertEquals(OrderStatus.ASSIGNED, s().delivery!!.status)
            assertEquals(FakeSandosBackend.Phase.ASSIGNED, order.phase)
        }

        fun reachCounterAndPickUp(order: FakeSandosBackend.Order, waitMs: Long = 0) {
            vm.dispatch(RiderAction.ReachedKitchen); step()
            assertEquals(OrderStatus.AT_KITCHEN, s().delivery!!.status)
            assertNotNull(order.arrivedAtKitchenAt)
            if (waitMs > 0) step(waitMs)
            backend.kitchenReady(order.id)
            assertTrue(ws.send(backend.kitchenFrame(order))); step()
            assertEquals(com.sandos.rider.data.api.KitchenStatus.READY, s().activeOrder!!.kitchenStatus)
            pickUp(order)
        }

        fun pickUp(order: FakeSandosBackend.Order) {
            s().activeOrder!!.items.forEach { item ->
                if (item.id !in s().delivery!!.checkedItemIds) vm.dispatch(RiderAction.ToggleBagItem(item.id))
            }
            vm.dispatch(RiderAction.ConfirmBag)
            vm.dispatch(RiderAction.ConfirmPickup); step()
            assertEquals(OrderStatus.PICKED_UP, s().delivery!!.status)
            assertEquals(FakeSandosBackend.Phase.OUT, order.phase)
        }

        fun arriveAtDoor(order: FakeSandosBackend.Order) {
            vm.dispatch(RiderAction.ConfirmArrived); step()
            assertEquals(OrderStatus.ARRIVED_AT_DROP, s().delivery!!.status)
            assertEquals(FakeSandosBackend.Phase.ARRIVED, order.phase)
        }

        fun enterPinAndComplete(pin: String) {
            vm.dispatch(RiderAction.OpenPinSheet)
            vm.dispatch(RiderAction.EnterPin(pin))
            vm.dispatch(RiderAction.CompleteDelivery); step()
        }

        fun distanceToDropM(): Double {
            val o = s().activeOrder!!
            val at = s().riderLocation!!
            return AdaptiveLocationPolicy.distanceMeters(at.lat, at.lng, o.drop.lat, o.drop.lng)
        }
    }

    private fun order(
        id: String,
        token: String,
        cod: Boolean,
        total: Int = 486,
        payout: Int = 62,
        placedAt: Long = 1_765_700_000_000L,
        promisedBy: Long = placedAt + 40 * 60_000L,
        orderType: String = "STANDARD",
        scheduledFor: Long? = null,
        instructions: String? = null,
        items: List<FakeSandosBackend.Item> = listOf(
            FakeSandosBackend.Item("i1", "Chicken Biryani", 2, listOf("HOT_FOOD")),
            FakeSandosBackend.Item("i2", "Rose Milk", 1, listOf("FRAGILE_DRINK"), note = "Less sugar"),
        ),
    ) = FakeSandosBackend.Order(
        id = id, token = token, cod = cod, total = total, payout = payout, items = items,
        placedAt = placedAt, promisedBy = promisedBy, pin = "4321", orderType = orderType, scheduledFor = scheduledFor,
        instructions = instructions,
    )

    // ------------------------------------------------------------------ 1. the full happy path

    @Test
    fun loginOnlineOfferAcceptKitchenPickupRideDoorstepUpiQrPinComplete_updatesVaultAndEarnings() = runTest(dispatcher) {
        val h = Harness(this, devSimulator = true)
        h.login()
        h.goOnline()
        val o = h.backend.addOrder(order("4101", "S-0412", cod = true))
        h.offerAndAccept(o)

        // Ride to the kitchen with the Test GPS: positions are broadcast for the order.
        h.vm.dispatch(RiderAction.SimulatorPlayPause); h.step(500)
        assertTrue(h.s().simulator.active)
        h.step(60_000)
        h.reachCounterAndPickUp(o)

        // Ride to the drop: every broadcast is a POST /location for this order and the HUD distance shrinks.
        val pingsBefore = h.backend.pings.size
        h.vm.dispatch(RiderAction.SimulatorPlayPause); h.step(500)
        assertTrue("simulator plays the drop leg", h.s().simulator.active && h.s().simulator.playing)
        val distances = mutableListOf(h.distanceToDropM())
        // 30 km/h along the road; the simulator auto-pauses 15 m short of the drop.
        var ticks = 0
        while (h.s().simulator.playing && ticks++ < 40) {
            h.step(20_000)
            distances += h.distanceToDropM()
        }
        assertFalse("simulator auto-paused at the drop", h.s().simulator.playing)
        assertTrue("HUD distance shrinks: $distances", distances.zipWithNext().all { (a, b) -> b <= a + 1.0 })
        assertTrue("reaches the drop: ${distances.last()} m", distances.last() < 60.0)
        val ridePings = h.backend.pings.drop(pingsBefore)
        assertTrue("live GPS broadcasts on the drop leg: ${ridePings.size}", ridePings.size >= 5)
        assertTrue(ridePings.all { it["order_id"]?.jsonPrimitive?.content == "4101" })

        h.arriveAtDoor(o)

        // Doorstep UPI: a live Razorpay QR for the exact COD amount, polled until the backend reports it paid.
        h.vm.dispatch(RiderAction.OpenPinSheet)
        h.vm.dispatch(RiderAction.DoorstepUpiVisible(true))
        h.vm.dispatch(RiderAction.SelectPayment(PaymentCollectedMode.COD_UPI)); h.step(1_500)
        val qr = h.s().doorstepUpi!!
        assertEquals(DoorstepUpiPhase.LIVE_QR, qr.phase)
        assertEquals(48_600L, qr.amountPaise)
        h.awaitUntil("UPI paid") { h.s().doorstepUpi?.isPaid == true }
        assertEquals(PaymentMode.PREPAID, h.s().activeOrder!!.paymentMode)
        assertEquals(PaymentCollectedMode.PREPAID, h.s().delivery!!.collectedMode)

        h.vm.dispatch(RiderAction.EnterPin("4321"))
        h.vm.dispatch(RiderAction.CompleteDelivery); h.step()

        assertNull(h.s().activeOrder)
        assertEquals(62, h.s().lastDeliveredPayout)
        val deliver = h.backend.stepCalls("4101", "deliver").single().body!!
        assertEquals("PREPAID", deliver["payment_collected_mode"]!!.jsonPrimitive.content)
        assertEquals("4321", deliver["delivery_pin"]!!.jsonPrimitive.content)
        assertEquals(FakeSandosBackend.Phase.DELIVERED, o.phase)

        h.awaitUntil("vault and earnings refreshed") { h.s().earnings?.todayTrips == 1 }
        assertEquals(62, h.s().earnings!!.todayEarnings)
        assertEquals(0, h.s().vault!!.cashInHand)
        assertEquals(1, h.s().cashShift!!.prepaidCount)
    }

    // ------------------------------------------------------------------ 2. COD cash

    @Test
    fun codCash_vaultGrowsByExactlyTheCodAmount_wrongPinFirstIsRetried() = runTest(dispatcher) {
        val h = Harness(this, devSimulator = false)
        h.login()
        h.goOnline()
        h.awaitUntil("initial vault") { h.s().vault != null }
        val cashBefore = h.s().vault!!.cashInHand
        val o = h.backend.addOrder(order("4102", "S-0413", cod = true, total = 735, payout = 58))
        h.offerAndAccept(o)
        h.reachCounterAndPickUp(o)
        h.arriveAtDoor(o)

        h.vm.dispatch(RiderAction.SelectPayment(PaymentCollectedMode.COD_CASH))
        h.enterPinAndComplete("1111")
        assertNotNull("wrong PIN is reported", h.s().pinSubmitError)
        assertEquals("4102", h.s().activeOrder?.id)
        assertEquals(0, h.backend.cashInHand)

        h.vm.dispatch(RiderAction.ClearPin)
        h.enterPinAndComplete("4321")
        assertNull(h.s().activeOrder)

        val accepted = h.backend.stepCalls("4102", "deliver").map { it.body!! }
        assertEquals(2, accepted.size)
        assertEquals("COD_CASH", accepted.last()["payment_collected_mode"]!!.jsonPrimitive.content)
        assertEquals(735, accepted.last()["collected_amount"]!!.jsonPrimitive.int)
        assertEquals(735, h.backend.cashInHand)

        h.awaitUntil("vault refreshed") { h.s().cashShift?.ledger?.any { it.orderId == "4102" } == true }
        assertEquals(cashBefore + 735, h.s().vault!!.cashInHand)
        assertEquals(1, h.s().cashShift!!.ledger.count { it.orderId == "4102" })
        assertEquals(58, h.s().earnings!!.todayEarnings)
    }

    // ------------------------------------------------------------------ 3. scheduled pre-order and bulk

    @Test
    fun scheduledPreOrderAndBulkOrder_showKindItemsNotesAndSlot_andComplete() = runTest(dispatcher) {
        val h = Harness(this, devSimulator = false)
        h.login()
        h.goOnline()
        val now = h.clock()

        // A #P- pre-order booked yesterday for today's slot: bcaf553 sends order_type SCHEDULED and scheduled_for.
        val slot = now + 50 * 60_000L
        val pre = h.backend.addOrder(
            order(
                "4201", "P-0042", cod = false, total = 1_245, payout = 84, orderType = "SCHEDULED", scheduledFor = slot,
                placedAt = now - 20 * 3_600_000L, promisedBy = slot,
                items = listOf(
                    FakeSandosBackend.Item("p1", "Chettinad Biryani Family Pack", 3, listOf("HOT_FOOD")),
                    FakeSandosBackend.Item("p2", "Paneer Butter Masala", 2, listOf("VEG"), note = "Less spicy"),
                    FakeSandosBackend.Item("p3", "Rose Milk", 4, listOf("FRAGILE_DRINK")),
                ),
            ),
        )
        h.offerAndAccept(pre)
        val a = h.s().activeOrder!!
        assertEquals(OrderKind.SCHEDULED, a.orderKind)
        assertEquals("#P-0042", a.displayToken)
        assertEquals("P-0042", OrderKind.shortToken(a.orderNumber))
        assertEquals(slot, a.scheduledSlotMs)
        assertEquals(slot, a.scheduledFor)
        assertEquals(KitchenQueue.ACTIVE, a.kitchenQueue)
        assertEquals(9, a.itemCount)
        assertEquals("Less spicy", a.items.single { it.id == "p2" }.note)
        val label = orderKindLabel(a, scheduled = "Scheduled", preOrder = "Pre-order", bulk = "Bulk", items = "9 items")
        assertTrue("pre-order label: $label", label!!.startsWith("Pre-order · "))
        h.reachCounterAndPickUp(pre)
        h.arriveAtDoor(pre)
        h.vm.dispatch(RiderAction.SelectPayment(PaymentCollectedMode.PREPAID))
        h.enterPinAndComplete("4321")
        assertNull(h.s().activeOrder)
        assertEquals(FakeSandosBackend.Phase.DELIVERED, pre.phase)

        // A bulk catering order, if a backend ever dispatches one with order_type (today BULK is self-pickup).
        val bulk = h.backend.addOrder(
            order(
                "4202", "S-0520", cod = true, total = 9_600, payout = 220, orderType = "BULK",
                scheduledFor = now + 3 * 3_600_000L,
                instructions = "Catering for 40 · use service gate 2", promisedBy = now + 3 * 3_600_000L,
                items = listOf(
                    FakeSandosBackend.Item("b1", "Veg Meals", 40, listOf("VEG", "HOT_FOOD")),
                    FakeSandosBackend.Item("b2", "Sweet Pongal", 40, emptyList(), note = "Separate containers"),
                ),
            ),
        )
        h.offerAndAccept(bulk)
        val b = h.s().activeOrder!!
        assertEquals(OrderKind.BULK, b.orderKind)
        assertEquals(80, b.itemCount)
        assertEquals("Catering for 40 · use service gate 2", b.deliveryInstructions)
        assertEquals("Separate containers", b.items.single { it.id == "b2" }.note)
        val bulkLabel = orderKindLabel(b, "Scheduled", "Pre-order", "Bulk", "80 items")
        assertTrue("bulk label: $bulkLabel", bulkLabel!!.startsWith("Bulk · 80 items · "))
        h.reachCounterAndPickUp(bulk)
        h.arriveAtDoor(bulk)
        h.vm.dispatch(RiderAction.SelectPayment(PaymentCollectedMode.COD_CASH))
        h.enterPinAndComplete("4321")
        assertNull(h.s().activeOrder)
        assertEquals(9_600, h.backend.cashInHand)
        h.awaitUntil("two trips in earnings") { h.s().earnings?.todayTrips == 2 }
        assertEquals(84 + 220, h.s().earnings!!.todayEarnings)
    }

    // ------------------------------------------------------------------ 4. network drop and WS reconnect

    @Test
    fun networkDropMidDelivery_queuesTheStep_reconnectRecoversMissedFrames_withoutDuplicates() = runTest(dispatcher) {
        val h = Harness(this, devSimulator = false)
        h.login()
        h.goOnline()
        val o = h.backend.addOrder(order("4301", "S-0601", cod = true, total = 512))
        h.offerAndAccept(o)
        h.reachCounterAndPickUp(o)
        val connectionsBefore = h.ws.connections

        // The phone loses the network: the socket dies and HTTP calls fail.
        h.backend.networkDown = true
        h.ws.refuse = true
        h.ws.drop()
        h.connectivity.value = false
        h.step()

        // The rider reaches the door anyway: the step is queued and the screen moves on.
        h.vm.dispatch(RiderAction.ConfirmArrived); h.step()
        assertEquals(OrderStatus.ARRIVED_AT_DROP, h.s().delivery!!.status)
        h.awaitUntil("step queued") { h.s().pendingSyncCount == 1 }
        assertTrue(h.backend.stepCalls("4301", "arrived").isEmpty())

        // Meanwhile the customer pays online; the order_updated frame is lost with the socket down.
        o.paidOnline = true
        assertFalse(h.ws.send(h.backend.orderUpdatedFrame(o)))

        // The network returns.
        val activeReadsBefore = h.backend.count("GET", "/orders/active")
        h.backend.networkDown = false
        h.ws.refuse = false
        h.connectivity.value = true
        h.awaitUntil("queue replayed and socket back") { h.s().pendingSyncCount == 0 && h.ws.isConnected }
        h.awaitUntil("missed payment recovered") { h.s().activeOrder?.paymentMode == PaymentMode.PREPAID }

        assertEquals(connectionsBefore + 1, h.ws.connections)
        assertEquals("the queued arrival reached the server exactly once", 1, h.backend.stepCalls("4301", "arrived").size)
        assertEquals(FakeSandosBackend.Phase.ARRIVED, o.phase)
        assertEquals(OrderStatus.ARRIVED_AT_DROP, h.s().delivery!!.status)
        val resyncReads = h.backend.count("GET", "/orders/active") - activeReadsBefore
        assertTrue("one resync per signal, no storm: $resyncReads", resyncReads in 1..2)

        // Completing still works, once, as the now-prepaid order it is.
        h.vm.dispatch(RiderAction.SelectPayment(PaymentCollectedMode.PREPAID))
        h.enterPinAndComplete("4321")
        assertNull(h.s().activeOrder)
        assertEquals(1, h.backend.stepCalls("4301", "deliver").size)
        assertEquals(0, h.backend.cashInHand)
        assertEquals(1, h.backend.count("POST", "/orders/4301/pickup"))
    }

    // ------------------------------------------------------------------ 5. manager step-back and re-pickup

    @Test
    fun managerStepBack_thenRePickup_isSmooth_andWaitPayIsNotPaidTwice() = runTest(dispatcher) {
        val h = Harness(this, devSimulator = false)
        h.login()
        h.goOnline()
        val o = h.backend.addOrder(order("4401", "S-0702", cod = false, payout = 70))
        h.offerAndAccept(o)
        h.reachCounterAndPickUp(o, waitMs = 20 * 60_000L)
        assertEquals("server pays 10 billable minutes", 20, o.waitPay)
        val firstPickupAt = o.pickedUpAt!!
        val appWaitPay = h.s().waitPay?.amount ?: 0

        // The manager pulls the bag back to the counter; the backend publishes the order as AT_KITCHEN again.
        h.step(60_000)
        h.backend.managerStepBack(o.id)
        assertTrue(h.ws.send(h.backend.orderUpdatedFrame(o))); h.step()
        assertEquals(OrderStatus.AT_KITCHEN, h.s().delivery!!.status)
        assertEquals(RiderStrings.get(Lang.EN, S.ORDER_STEPPED_BACK), h.s().message?.text)
        assertTrue("bag check kept", h.s().delivery!!.bagVerified)
        assertEquals(o.items.map { it.id }.toSet(), h.s().delivery!!.checkedItemIds)

        // Five more minutes at the counter, then the re-pickup: a new event, the same pickup time, no new wait pay.
        h.step(5 * 60_000L)
        h.pickUp(o)
        val pickups = h.backend.stepCalls("4401", "pickup").map { it.body!!["client_event_id"]!!.jsonPrimitive.content }
        assertEquals(2, pickups.size)
        assertEquals(2, pickups.toSet().size)
        assertEquals(firstPickupAt, o.pickedUpAt)
        assertEquals(20, o.waitPay)
        assertEquals("the app's wait pay stopped at the first pickup", appWaitPay, h.s().waitPay?.amount ?: 0)

        h.arriveAtDoor(o)
        h.vm.dispatch(RiderAction.SelectPayment(PaymentCollectedMode.PREPAID))
        h.enterPinAndComplete("4321")
        assertNull(h.s().activeOrder)
        h.awaitUntil("earnings") { h.s().earnings?.todayTrips == 1 }
        assertEquals(70 + 20, h.s().earnings!!.todayEarnings)
        assertEquals(20, h.backend.todayWaitPay)
    }

    // ------------------------------------------------------------------ 6. cold start (sleeping backend host)

    /** A harness whose ViewModel is cancelled at the end, so a rider left signed out leaves no socket poll running. */
    private fun TestScope.coldHarness(
        asleepForMs: Long = 0,
        restoredSession: Boolean = false,
        body: (Harness) -> Unit,
    ) {
        val h = Harness(this, devSimulator = false, asleepForMs = asleepForMs, restoredSession = restoredSession)
        try {
            body(h)
        } finally {
            h.vm.viewModelScope.cancel()
        }
    }

    @Test
    fun coldStartOnLogin_showsWakingNotice_retriesWithBackoff_andSignsIn() = runTest(dispatcher) {
        coldHarness(asleepForMs = 25_000) { h ->
            h.vm.dispatch(RiderAction.RequestOtp("9000000002")); h.step(100)
            assertTrue("waking notice shown", h.s().serverWaking)
            assertTrue("the button keeps spinning", h.s().auth.loading)
            assertNull("no error while waking", h.s().auth.error)

            h.awaitUntil("OTP sent once the host is up") { h.s().auth.otpSent }
            assertFalse(h.s().serverWaking)
            assertNull(h.s().auth.error)
            assertEquals("246810", h.s().auth.devOtp)
            assertTrue("the sleeping host was hit", h.backend.coldHits >= 2)
            assertTrue("the readiness probe was polled", h.backend.count("GET", "/api/v1/health/deep") >= 1)
            assertEquals("one OTP request reached the app", 1, h.backend.count("POST", "/auth/otp/request"))

            h.vm.dispatch(RiderAction.VerifyOtp("9000000002", "246810")); h.step()
            assertTrue(h.s().isLoggedIn)
            assertEquals(1, h.backend.count("POST", "/auth/otp/verify"))
        }
    }

    @Test
    fun coldStartWhenGoingOnline_withTimeouts_recoversWithOneDutyCall() = runTest(dispatcher) {
        coldHarness { h ->
            h.login()
            h.backend.asleepUntil = h.clock() + 40_000
            h.backend.asleepTimesOut = true

            h.vm.dispatch(RiderAction.ToggleDuty); h.step(100)
            assertTrue(h.s().serverWaking)
            assertTrue(h.s().dutyBusy)
            h.awaitUntil("online") { h.s().duty == com.sandos.rider.data.api.DutyStatus.ONLINE }
            assertFalse(h.s().serverWaking)
            assertFalse(h.s().dutyBusy)
            assertEquals("ONLINE", h.backend.duty)
            assertEquals(1, h.backend.count("POST", "/rider/duty"))
            assertFalse("no error toast", h.s().message?.isError == true)
        }
    }

    @Test
    fun coldStartOnLaunch_restoredSession_waitsForTheServer_thenLoadsTheShift() = runTest(dispatcher) {
        coldHarness(asleepForMs = 30_000, restoredSession = true) { h ->
            h.step(100)
            assertTrue(h.s().isLoggedIn)
            assertTrue(h.s().serverWaking)
            h.awaitUntil("earnings and vault loaded") { h.s().earnings != null && h.s().cashShift != null }
            assertFalse(h.s().serverWaking)
            assertNull("no offline / error toast after waking", h.s().message)
        }
    }

    @Test
    fun coldStartThatNeverEnds_givesUpCalmly_afterTheBudget() = runTest(dispatcher) {
        coldHarness(asleepForMs = 60 * 60_000L) { h ->
            h.vm.dispatch(RiderAction.RequestOtp("9000000002")); h.step(100)
            assertTrue(h.s().serverWaking)
            h.awaitUntil("gave up", maxSteps = 400, stepMs = 1_000) { !h.s().auth.loading }
            assertFalse(h.s().serverWaking)
            assertFalse(h.s().auth.otpSent)
            assertEquals(RiderStrings.get(Lang.EN, S.SERVER_WAKE_SLOW), h.s().auth.error)
            assertTrue("bounded probes: ${h.backend.coldHits}", h.backend.coldHits <= 1 + 2 * ColdStartPolicy.MAX_PROBES)
        }
    }

    @Test
    fun anOfflinePhone_isReportedAsOffline_withoutWakeUpRetries() = runTest(dispatcher) {
        coldHarness { h ->
            h.backend.networkDown = true
            h.connectivity.value = false
            h.vm.dispatch(RiderAction.RequestOtp("9000000002")); h.step(100)
            assertFalse(h.s().serverWaking)
            assertFalse(h.s().auth.loading)
            assertEquals(RiderStrings.get(Lang.EN, S.NETWORK_OFFLINE), h.s().auth.error)
            assertEquals(0, h.backend.coldHits)
        }
    }

    // ------------------------------------------------------------------ socket

    @Test
    fun socketEmitsResyncedOnlyAfterAReconnect_andDropsUnknownFrames() = runTest(dispatcher) {
        val ws = FakeRiderSocket()
        val socket = RiderSocket(FakeSandosBackend.BASE_URL, { "at-301" }, ws::session)
        val seen = mutableListOf<RiderEvent>()
        val job = backgroundScope.launchCollect(socket.events(), seen)
        runCurrent()
        assertTrue(ws.isConnected)
        assertTrue(seen.isEmpty())

        ws.send("""{"type":"offer_withdrawn","offer_id":"off-1"}""")
        ws.send("""{"type":"_socket_resynced"}""")
        ws.send("""{"type":"rider_banner","text":"from a newer backend"}""")
        ws.send("not json")
        runCurrent()
        assertEquals(listOf<RiderEvent>(RiderEvent.OfferWithdrawn("off-1")), seen)

        ws.drop()
        advanceTimeBy(31_000); runCurrent()
        assertTrue(ws.isConnected)
        assertEquals(RiderEvent.Resynced, seen.last())
        assertEquals(1, seen.count { it == RiderEvent.Resynced })
        job.cancel()
    }

    private fun CoroutineScope.launchCollect(flow: Flow<RiderEvent>, into: MutableList<RiderEvent>) =
        launch(start = CoroutineStart.UNDISPATCHED) { flow.collect { into += it } }
}
