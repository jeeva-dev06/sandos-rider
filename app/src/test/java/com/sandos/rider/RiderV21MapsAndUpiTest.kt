package com.sandos.rider

import com.sandos.rider.data.api.DeliverRequest
import com.sandos.rider.data.api.DemoRiderRepository
import com.sandos.rider.data.api.DoorstepQrResponse
import com.sandos.rider.data.api.GeoPoint
import com.sandos.rider.data.api.MapsConfig
import com.sandos.rider.data.api.MapsRouteRequest
import com.sandos.rider.data.api.MapsRouteResponse
import com.sandos.rider.data.api.OrderStatus
import com.sandos.rider.data.api.PaymentCollectedMode
import com.sandos.rider.data.api.PaymentMode
import com.sandos.rider.data.api.PaymentsConfig
import com.sandos.rider.data.api.RazorpayPaymentStatus
import com.sandos.rider.data.api.RiderError
import com.sandos.rider.data.api.RiderJson
import com.sandos.rider.data.api.RiderOrder
import com.sandos.rider.data.api.RiderRepository
import com.sandos.rider.data.api.RiderResult
import com.sandos.rider.data.api.backendOrderIdOrNull
import com.sandos.rider.data.auth.InMemoryTokenStore
import com.sandos.rider.data.offline.OfflineActionQueue
import com.sandos.rider.data.prefs.InMemorySettingsRepository
import com.sandos.rider.domain.BackendRoutes
import com.sandos.rider.domain.DoorstepUpiFlow
import com.sandos.rider.domain.DoorstepUpiPhase
import com.sandos.rider.domain.MapDefaults
import com.sandos.rider.domain.MapGeoMath
import com.sandos.rider.domain.OsrmPolylineCodec
import com.sandos.rider.domain.RoadRoute
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.RiderStrings
import com.sandos.rider.i18n.S
import com.sandos.rider.location.TrackingController
import com.sandos.rider.ui.RiderAction
import com.sandos.rider.ui.RiderViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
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
import kotlin.math.roundToLong

/**
 * v2.1.0: backend Google Routes proxy (precision-5 polylines) with OSRM / direct fallback, safe coordinate
 * guarding, and Razorpay doorstep UPI (live QR polling → PREPAID completion, branch-UPI manual fallback).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RiderV21MapsAndUpiTest {

    @get:Rule val tmp = TemporaryFolder()

    private val dispatcher = UnconfinedTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    // ------------------------------------------------------------------ helpers

    /** Google's polyline encoding, used to build backend fixtures at any precision. */
    private fun encode(points: List<GeoPoint>, precision: Double = 1e5): String {
        val sb = StringBuilder()
        var prevLat = 0L
        var prevLng = 0L
        fun put(v: Long) {
            var x = if (v < 0) (v shl 1).inv() else v shl 1
            while (x >= 0x20) {
                sb.append(((0x20 or (x and 0x1f).toInt()) + 63).toChar())
                x = x shr 5
            }
            sb.append((x.toInt() + 63).toChar())
        }
        points.forEach { p ->
            val lat = (p.lat * precision).roundToLong()
            val lng = (p.lng * precision).roundToLong()
            put(lat - prevLat)
            put(lng - prevLng)
            prevLat = lat
            prevLng = lng
        }
        return sb.toString()
    }

    private val kitchen = GeoPoint(12.9416, 80.2362)
    private val dropA = GeoPoint(12.9512, 80.2421)
    private val dropB = GeoPoint(12.9605, 80.2468)

    // ------------------------------------------------------------------ backend route decoding

    @Test
    fun googlePolylineDecodesAtPrecisionFive() {
        // Google's reference polyline: (38.5,-120.2) (40.7,-120.95) (43.252,-126.453).
        val pts = OsrmPolylineCodec.decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@", BackendRoutes.GOOGLE_POLYLINE_PRECISION)
        assertEquals(3, pts.size)
        assertEquals(38.5, pts[0].lat, 1e-9)
        assertEquals(-120.2, pts[0].lng, 1e-9)
        assertEquals(40.7, pts[1].lat, 1e-9)
        assertEquals(-120.95, pts[1].lng, 1e-9)
        assertEquals(43.252, pts[2].lat, 1e-9)
        assertEquals(-126.453, pts[2].lng, 1e-9)

        // The backend polyline is 1e5: decoding it as OSRM polyline6 would land 10x too close to 0,0.
        val wrong = OsrmPolylineCodec.decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@", 1_000_000.0)
        assertEquals(3.85, wrong[0].lat, 1e-9)
    }

    @Test
    fun backendRouteResponseParsesAndMapsToRoadSnappedRoute() {
        val body = """
            {"encoded_polyline":"${encode(listOf(kitchen, dropA))}","distance_meters":1843.0,
             "duration_seconds":412.5,"eta_minutes":7,"provider":"google","cached":true,"extra":1}
        """.trimIndent()
        val resp = RiderJson.decodeFromString(MapsRouteResponse.serializer(), body)
        assertEquals("google", resp.provider)
        assertTrue(resp.cached)
        assertEquals(7, resp.etaMinutes)

        val route = BackendRoutes.toRoadRoute(resp)!!
        assertTrue(route.isRoadSnapped)
        assertEquals(2, route.points.size)
        assertEquals(kitchen.lat, route.points[0].lat, 1e-5)
        assertEquals(dropA.lng, route.points[1].lng, 1e-5)
        assertEquals(1843.0, route.distanceMeters, 0.0)
        assertEquals(412.5, route.durationSeconds, 0.0)

        // A straight-line haversine estimate is not road geometry: fall through to OSRM.
        assertNull(BackendRoutes.toRoadRoute(resp.copy(provider = "haversine")))
        assertNull(BackendRoutes.toRoadRoute(resp.copy(encodedPolyline = "")))
        // OSRM-backed answers are still Google-encoded at 1e5 and accepted.
        assertNotNull(BackendRoutes.toRoadRoute(resp.copy(provider = "osrm")))
    }

    @Test
    fun routeChainPrefersBackendAndJoinsLegs() = runTest {
        val requests = mutableListOf<MapsRouteRequest>()
        var osrmCalls = 0
        val legs = mapOf(
            kitchen to listOf(kitchen, GeoPoint(12.9460, 80.2390), dropA),
            dropA to listOf(dropA, GeoPoint(12.9560, 80.2440), dropB),
        )
        val route = BackendRoutes.resolve(
            waypoints = listOf(kitchen, dropA, dropB),
            backend = { req ->
                requests += req
                val from = GeoPoint(req.origin.lat, req.origin.lng)
                MapsRouteResponse(encode(legs.getValue(from)), 1000.0, 120.0, 2, "google", false)
            },
            osrm = { osrmCalls++; null },
        )
        assertEquals(2, requests.size)
        assertEquals(0, osrmCalls)
        assertTrue(route.isRoadSnapped)
        assertEquals(5, route.points.size) // joint point dropA is not duplicated
        assertEquals(2000.0, route.distanceMeters, 0.0)
        assertEquals(240.0, route.durationSeconds, 0.0)
    }

    @Test
    fun routeChainFallsBackToOsrmThenDirect() = runTest {
        val osrmRoute = RoadRoute(listOf(kitchen, GeoPoint(12.945, 80.239), dropA), 900.0, 100.0, isRoadSnapped = true)

        // Backend unreachable (null), throwing, or only a haversine estimate -> OSRM.
        val viaNull = BackendRoutes.resolve(listOf(kitchen, dropA), backend = { null }, osrm = { osrmRoute })
        assertEquals(osrmRoute, viaNull)
        val viaThrow = BackendRoutes.resolve(listOf(kitchen, dropA), backend = { error("502") }, osrm = { osrmRoute })
        assertEquals(osrmRoute, viaThrow)
        val viaHaversine = BackendRoutes.resolve(
            listOf(kitchen, dropA),
            backend = { MapsRouteResponse(encode(listOf(kitchen, dropA)), 1.0, 1.0, 1, "haversine") },
            osrm = { osrmRoute },
        )
        assertEquals(osrmRoute, viaHaversine)
        // No backend configured (Demo Mode) -> OSRM.
        assertEquals(osrmRoute, BackendRoutes.resolve(listOf(kitchen, dropA), backend = null, osrm = { osrmRoute }))

        // Everything offline -> clean direct dashed polyline through the valid waypoints.
        val direct = BackendRoutes.resolve(listOf(kitchen, dropA), backend = { null }, osrm = { error("offline") })
        assertFalse(direct.isRoadSnapped)
        assertEquals(listOf(kitchen, dropA), direct.points)
    }

    // ------------------------------------------------------------------ safe coordinate guarding

    @Test
    fun zeroAndNanCoordinatesFallBackToThoraipakkam() = runTest {
        val thoraipakkam = GeoPoint(MapDefaults.DEFAULT_LAT, MapDefaults.DEFAULT_LNG)
        assertEquals(12.9416, thoraipakkam.lat, 0.0)
        assertEquals(80.2362, thoraipakkam.lng, 0.0)
        assertEquals(thoraipakkam, MapGeoMath.sanitizePoint(0.0, 0.0))
        assertEquals(thoraipakkam, MapGeoMath.sanitizePoint(Double.NaN, 80.2))
        assertEquals(thoraipakkam, MapGeoMath.sanitizePoint(12.9, Double.POSITIVE_INFINITY))
        assertEquals(thoraipakkam, MapGeoMath.sanitizePoint(null, null))

        // The backend 422s on 0,0 / NaN: never send them.
        assertNull(BackendRoutes.request(GeoPoint(0.0, 0.0), dropA))
        assertNull(BackendRoutes.request(kitchen, GeoPoint(Double.NaN, 80.0)))
        assertNotNull(BackendRoutes.request(kitchen, dropA))

        // Bad waypoints are dropped before any provider is asked.
        val seen = mutableListOf<MapsRouteRequest>()
        BackendRoutes.resolve(
            waypoints = listOf(GeoPoint(0.0, 0.0), kitchen, GeoPoint(Double.NaN, Double.NaN), dropA),
            backend = { seen += it; null },
            osrm = { null },
        )
        assertEquals(1, seen.size)
        assertEquals(kitchen.lat, seen.single().origin.lat, 0.0)
        assertEquals(dropA.lat, seen.single().destination.lat, 0.0)

        // Nothing valid at all -> a single Thoraipakkam point and no network call.
        var calls = 0
        val none = BackendRoutes.resolve(listOf(GeoPoint(0.0, 0.0)), backend = { calls++; null }, osrm = { calls++; null })
        assertEquals(listOf(thoraipakkam), none.points)
        assertEquals(0, calls)
    }

    // ------------------------------------------------------------------ doorstep UPI contracts & rules

    @Test
    fun backendPaymentJsonShapesDecode() {
        val config = RiderJson.decodeFromString(
            PaymentsConfig.serializer(),
            """{"razorpay_enabled":true,"key_id":"rzp_test_abc","mode":"test"}""",
        )
        assertTrue(config.razorpayEnabled && config.isTestMode)

        val live = RiderJson.decodeFromString(
            DoorstepQrResponse.serializer(),
            """{"qr_id":"qr_1","qr_image_url":"https://rzp.io/qr/1.png","upi_uri":null,"amount_paise":45000,
               "status":"CREATED","provider":"razorpay_qr"}""",
        )
        assertTrue(live.isLiveRazorpay)
        assertFalse(live.isManualBranchUpi)

        val branch = RiderJson.decodeFromString(
            DoorstepQrResponse.serializer(),
            """{"qr_id":null,"qr_image_url":null,"upi_uri":"upi://pay?pa=sandos@okicici&am=450.00",
               "amount_paise":45000,"status":"MANUAL_CONFIRM","provider":"branch_upi"}""",
        )
        assertFalse(branch.isLiveRazorpay)
        assertTrue(branch.isManualBranchUpi)

        val status = RiderJson.decodeFromString(
            RazorpayPaymentStatus.serializer(),
            """{"order_id":77,"payment_status":"PAID","is_paid":true,"payment_method":"ONLINE_UPI",
               "amount_due_paise":0,"cod_amount_due":0.0,"razorpay_payment_id":"pay_9","refund_due":false}""",
        )
        assertTrue(status.isPaid)
        assertTrue(RazorpayPaymentStatus(paymentStatus = "PAID").isPaid)
        assertFalse(RazorpayPaymentStatus(paymentStatus = "UNPAID").isPaid)

        val maps = RiderJson.decodeFromString(
            MapsConfig.serializer(),
            """{"provider":"google","places_enabled":false,"traffic_mode":"TRAFFIC_AWARE","daily_cap_reached":false}""",
        )
        assertEquals("google", maps.provider)

        // Payment endpoints take the integer backend id; demo ids are not sent.
        assertEquals(1042L, backendOrderIdOrNull("1042"))
        assertNull(backendOrderIdOrNull("SND-1042"))
        assertNull(backendOrderIdOrNull("0"))
        // Outgoing body uses the backend's snake_case key.
        assertEquals(
            """{"order_id":1042}""",
            RiderJson.encodeToString(com.sandos.rider.data.api.DoorstepQrRequest.serializer(), com.sandos.rider.data.api.DoorstepQrRequest(1042)),
        )
    }

    @Test
    fun doorstepQrResponsesMapToLiveManualAndLocalStates() {
        val local = "upi://pay?pa=sandos.thoraipakkam@okicici&am=450"
        val image = DoorstepUpiFlow.fromQrResponse(
            "1", 450,
            DoorstepQrResponse("qr_1", "https://rzp.io/qr.png", null, 45_000, "CREATED", "razorpay_qr"),
            local, testMode = true,
        )
        assertEquals(DoorstepUpiPhase.LIVE_QR, image.phase)
        assertTrue(image.isPolling && image.testMode)
        assertEquals("https://rzp.io/qr.png", image.qrImageUrl)

        val link = DoorstepUpiFlow.fromQrResponse(
            "1", 450,
            DoorstepQrResponse("plink_1", null, "https://rzp.io/i/abc", 45_000, "CREATED", "razorpay_payment_link"),
            local, testMode = false,
        )
        assertEquals(DoorstepUpiPhase.LIVE_QR, link.phase)
        assertEquals("https://rzp.io/i/abc", link.qrContent) // generated locally from upi_uri

        val branch = DoorstepUpiFlow.fromQrResponse(
            "1", 450,
            DoorstepQrResponse(null, null, "upi://pay?pa=branch@okicici", 45_000, "MANUAL_CONFIRM", "branch_upi"),
            local, testMode = false,
        )
        assertEquals(DoorstepUpiPhase.MANUAL_BRANCH_UPI, branch.phase)
        assertTrue(branch.requiresManualCheck)
        assertFalse(branch.isPolling)
        assertEquals("upi://pay?pa=branch@okicici", branch.qrContent)

        val unavailable = DoorstepUpiFlow.fromQrResponse(
            "1", 450, DoorstepQrResponse(null, null, null, 45_000, "UNAVAILABLE", "none"), local, testMode = false,
        )
        assertEquals(DoorstepUpiPhase.LOCAL_FALLBACK, unavailable.phase)
        assertEquals(local, unavailable.qrContent)
        assertEquals(45_000L, unavailable.amountPaise)

        // A "live" answer with nothing to scan is not trusted.
        val empty = DoorstepUpiFlow.fromQrResponse(
            "1", 450, DoorstepQrResponse("qr_x", null, null, 45_000, "CREATED", "razorpay_qr"), local, testMode = false,
        )
        assertEquals(DoorstepUpiPhase.LOCAL_FALLBACK, empty.phase)

        assertEquals("₹450", DoorstepUpiFlow.formatPaise(45_000))
        assertEquals("₹1,250.50", DoorstepUpiFlow.formatPaise(125_050))
    }

    @Test
    fun completionModeFollowsBackendPaymentRules() {
        val live = DoorstepUpiFlow.fromQrResponse(
            "9", 450, DoorstepQrResponse("qr", null, "upi://x", 45_000, "CREATED", "razorpay_qr"), null, false,
        )
        val unpaid = DoorstepUpiFlow.onStatus(live, RazorpayPaymentStatus(paymentStatus = "UNPAID"))
        assertEquals(DoorstepUpiPhase.LIVE_QR, unpaid.phase)
        assertEquals(1, unpaid.pollCount)
        val paid = DoorstepUpiFlow.onStatus(unpaid, RazorpayPaymentStatus(paymentStatus = "PAID", razorpayPaymentId = "pay_1"))
        assertTrue(paid.isPaid)
        assertEquals("pay_1", paid.razorpayPaymentId)
        // PAID is terminal.
        assertTrue(DoorstepUpiFlow.onStatus(paid, RazorpayPaymentStatus(paymentStatus = "UNPAID")).isPaid)

        // Razorpay-paid -> PREPAID / 0 even if the rider had UPI or cash selected.
        assertEquals(
            com.sandos.rider.domain.DoorstepCompletion(PaymentCollectedMode.PREPAID, 0),
            DoorstepUpiFlow.completion(paid, "9", 450, isCodOrder = true, selected = PaymentCollectedMode.COD_UPI),
        )
        assertEquals(
            PaymentCollectedMode.PREPAID,
            DoorstepUpiFlow.completion(paid, "9", 450, isCodOrder = true, selected = PaymentCollectedMode.COD_CASH).mode,
        )
        // Manual branch UPI / cash -> the rider's choice for the exact due.
        assertEquals(
            com.sandos.rider.domain.DoorstepCompletion(PaymentCollectedMode.COD_UPI, 450),
            DoorstepUpiFlow.completion(live, "9", 450, isCodOrder = true, selected = PaymentCollectedMode.COD_UPI),
        )
        assertEquals(
            com.sandos.rider.domain.DoorstepCompletion(PaymentCollectedMode.COD_CASH, 450),
            DoorstepUpiFlow.completion(null, "9", 450, isCodOrder = true, selected = null),
        )
        // Another order's payment never leaks.
        assertEquals(PaymentCollectedMode.COD_CASH, DoorstepUpiFlow.completion(paid, "10", 300, true, PaymentCollectedMode.COD_CASH).mode)
        // Prepaid orders stay prepaid.
        assertEquals(
            com.sandos.rider.domain.DoorstepCompletion(PaymentCollectedMode.PREPAID, 0),
            DoorstepUpiFlow.completion(null, "9", 0, isCodOrder = false, selected = null),
        )

        // Polling only for a live QR on screen with UPI selected.
        assertTrue(DoorstepUpiFlow.shouldPoll(live, "9", visible = true, selected = PaymentCollectedMode.COD_UPI))
        assertFalse(DoorstepUpiFlow.shouldPoll(live, "9", visible = false, selected = PaymentCollectedMode.COD_UPI))
        assertFalse(DoorstepUpiFlow.shouldPoll(live, "9", visible = true, selected = PaymentCollectedMode.COD_CASH))
        assertFalse(DoorstepUpiFlow.shouldPoll(live, "10", visible = true, selected = PaymentCollectedMode.COD_UPI))
        assertFalse(DoorstepUpiFlow.shouldPoll(paid, "9", visible = true, selected = PaymentCollectedMode.COD_UPI))
        assertEquals(4_000L, DoorstepUpiFlow.POLL_INTERVAL_MS)
    }

    @Test
    fun newStringsAreBilingual() {
        listOf(
            S.UPI_PAYMENT_RECEIVED, S.UPI_MANUAL_CHECK, S.UPI_WAITING_PAYMENT, S.UPI_TEST_MODE,
            S.UPI_LOADING_QR, S.UPI_RETRY_QR,
        ).forEach { key ->
            assertTrue(RiderStrings.get(Lang.EN, key).isNotBlank())
            assertTrue(RiderStrings.get(Lang.TA, key).isNotBlank())
        }
        assertEquals("✓ UPI Payment Received", RiderStrings.get(Lang.EN, S.UPI_PAYMENT_RECEIVED))
        assertEquals("Manual UPI check required", RiderStrings.get(Lang.EN, S.UPI_MANUAL_CHECK))
        assertTrue(RiderStrings.get(Lang.EN, S.UPI_MANUAL_HINT, "₹450").contains("₹450"))
    }

    // ------------------------------------------------------------------ end to end through RiderViewModel

    /** Demo backend with recorded deliver payloads and status polls; doorstep-qr can be overridden. */
    private class RecordingRepo(
        private val inner: DemoRiderRepository,
        private val qrOverride: (suspend (String) -> RiderResult<DoorstepQrResponse>)? = null,
    ) : RiderRepository by inner {
        val delivers = mutableListOf<DeliverRequest>()
        var statusCalls = 0
        override suspend fun deliver(orderId: String, request: DeliverRequest): RiderResult<RiderOrder> {
            delivers += request
            return inner.deliver(orderId, request)
        }
        override suspend fun doorstepQr(orderId: String): RiderResult<DoorstepQrResponse> =
            qrOverride?.invoke(orderId) ?: inner.doorstepQr(orderId)
        override suspend fun razorpayStatus(orderId: String): RiderResult<RazorpayPaymentStatus> {
            statusCalls++
            return inner.razorpayStatus(orderId)
        }
    }

    private class Harness(val vm: RiderViewModel, val repo: RecordingRepo, val scope: TestScope) {
        fun s() = vm.state.value
        fun step(ms: Long = 1_500) { scope.advanceTimeBy(ms); scope.runCurrent() }
    }

    /** Demo Mode up to the doorstep of COD order SND-1042 with the PIN sheet open and the PIN verified. */
    private fun TestScope.atDoorstep(qrOverride: (suspend (String) -> RiderResult<DoorstepQrResponse>)? = null): Harness {
        val start = 1_765_500_000_000L
        val clock = { start + testScheduler.currentTime }
        val repo = RecordingRepo(DemoRiderRepository(backgroundScope, clock), qrOverride)
        val vm = RiderViewModel(
            settings = InMemorySettingsRepository(),
            repositories = MutableStateFlow<RiderRepository>(repo),
            tokenStore = InMemoryTokenStore(),
            offlineQueue = OfflineActionQueue(File(tmp.root, "queue-${testScheduler.currentTime}-${System.nanoTime()}.json")),
            connectivity = MutableStateFlow(true),
            tracking = TrackingController { _, _ -> },
            clock = clock,
        )
        val h = Harness(vm, repo, this)
        vm.dispatch(RiderAction.StartDemo); h.step(3_000)
        vm.dispatch(RiderAction.ToggleDuty); h.step()
        h.step(5_000)
        val offer = h.s().incomingOffer!!
        vm.dispatch(RiderAction.AcceptOffer(offer.offerId)); h.step()
        h.step(24_000)
        val order = h.s().activeOrder!!
        vm.dispatch(RiderAction.ReachedKitchen)
        order.items.forEach { vm.dispatch(RiderAction.ToggleBagItem(it.id)) }
        vm.dispatch(RiderAction.ConfirmBag)
        vm.dispatch(RiderAction.ConfirmPickup); h.step()
        vm.dispatch(RiderAction.ConfirmArrived); h.step()
        assertEquals(OrderStatus.ARRIVED_AT_DROP, h.s().delivery!!.status)
        assertEquals(PaymentMode.COD, h.s().activeOrder!!.paymentMode)
        assertTrue(h.s().activeOrder!!.codAmount > 0)
        vm.dispatch(RiderAction.OpenPinSheet)
        vm.dispatch(RiderAction.DoorstepUpiVisible(true))
        vm.dispatch(RiderAction.EnterPin(DemoRiderRepository.DEMO_PIN))
        assertTrue(h.s().delivery!!.pinVerified)
        return h
    }

    @Test
    fun liveRazorpayQrPollsUntilPaidThenCompletesAsPrepaid() = runTest(dispatcher) {
        val h = atDoorstep()
        val vm = h.vm
        val order = h.s().activeOrder!!
        val cashBefore = h.s().vault!!.cashInHand

        vm.dispatch(RiderAction.SelectPayment(PaymentCollectedMode.COD_UPI)); h.step(1_500)
        val qr = h.s().doorstepUpi!!
        assertEquals(order.id, qr.orderId)
        assertEquals(DoorstepUpiPhase.LIVE_QR, qr.phase)
        assertTrue(qr.testMode) // demo payments config reports rzp_test_ / mode=test
        assertEquals(order.codAmount * 100L, qr.amountPaise)
        assertTrue(qr.qrContent!!.startsWith("upi://pay"))
        assertEquals(0, h.repo.statusCalls)

        // Not yet paid after the first poll at 4 s.
        h.step(4_000)
        assertEquals(1, h.repo.statusCalls)
        assertEquals(DoorstepUpiPhase.LIVE_QR, h.s().doorstepUpi!!.phase)
        assertEquals(PaymentMode.COD, h.s().activeOrder!!.paymentMode)

        // Third poll reports PAID: the order turns prepaid and completion switches to PREPAID.
        h.step(4_000); h.step(4_000); h.step(2_000)
        assertEquals(DemoRiderRepository.DEMO_UPI_PAID_AFTER_POLLS, h.repo.statusCalls)
        assertTrue(h.s().doorstepUpi!!.isPaid)
        assertEquals(PaymentMode.PREPAID, h.s().activeOrder!!.paymentMode)
        assertEquals(0, h.s().activeOrder!!.codAmount)
        assertEquals(PaymentCollectedMode.PREPAID, h.s().delivery!!.collectedMode)

        // Polling stopped once paid.
        h.step(12_000)
        assertEquals(DemoRiderRepository.DEMO_UPI_PAID_AFTER_POLLS, h.repo.statusCalls)

        vm.dispatch(RiderAction.CompleteDelivery); h.step()
        val sent = h.repo.delivers.single()
        assertEquals(PaymentCollectedMode.PREPAID, sent.paymentCollectedMode)
        assertEquals(0, sent.collectedAmount)
        assertEquals(DemoRiderRepository.DEMO_PIN, sent.deliveryPin)
        assertNull(h.s().activeOrder)
        assertEquals(order.payout, h.s().lastDeliveredPayout)
        // Nothing was booked as cash or COD-UPI in the vault.
        assertEquals(cashBefore, h.s().vault!!.cashInHand)
        assertFalse(h.s().cashShift!!.ledger.any { it.orderId == order.id })
        assertNull(h.s().doorstepUpi)
    }

    @Test
    fun switchingToCashOrClosingTheSheetStopsPolling() = runTest(dispatcher) {
        val h = atDoorstep()
        val vm = h.vm
        val order = h.s().activeOrder!!

        vm.dispatch(RiderAction.SelectPayment(PaymentCollectedMode.COD_UPI)); h.step(1_500)
        assertTrue(h.s().doorstepUpi!!.isPolling)

        // App backgrounded / sheet hidden: no polls.
        vm.dispatch(RiderAction.DoorstepUpiVisible(false)); h.step(12_000)
        assertEquals(0, h.repo.statusCalls)
        // Visible again: polling resumes.
        vm.dispatch(RiderAction.DoorstepUpiVisible(true)); h.step(4_500)
        assertEquals(1, h.repo.statusCalls)

        // Cash Collected toggle works at any time and stops polling straight away.
        vm.dispatch(RiderAction.SelectPayment(PaymentCollectedMode.COD_CASH)); h.step(20_000)
        assertEquals(1, h.repo.statusCalls)
        assertEquals(PaymentCollectedMode.COD_CASH, h.s().delivery!!.collectedMode)

        vm.dispatch(RiderAction.CompleteDelivery); h.step()
        val sent = h.repo.delivers.single()
        assertEquals(PaymentCollectedMode.COD_CASH, sent.paymentCollectedMode)
        assertEquals(order.codAmount, sent.collectedAmount)
        assertNull(h.s().activeOrder)
    }

    @Test
    fun branchUpiFallbackNeedsManualCheckAndCompletesAsCodUpi() = runTest(dispatcher) {
        val h = atDoorstep { _ ->
            RiderResult.Success(
                DoorstepQrResponse(
                    qrId = null,
                    qrImageUrl = null,
                    upiUri = "upi://pay?pa=sandos.thoraipakkam@okicici&pn=Sandos&am=450.00&cu=INR",
                    amountPaise = 0,
                    status = DoorstepQrResponse.STATUS_MANUAL_CONFIRM,
                    provider = DoorstepQrResponse.PROVIDER_BRANCH_UPI,
                ),
            )
        }
        val vm = h.vm
        val order = h.s().activeOrder!!

        vm.dispatch(RiderAction.SelectPayment(PaymentCollectedMode.COD_UPI)); h.step(1_500)
        val manual = h.s().doorstepUpi!!
        assertEquals(DoorstepUpiPhase.MANUAL_BRANCH_UPI, manual.phase)
        assertTrue(manual.requiresManualCheck)
        assertEquals(order.codAmount * 100L, manual.amountPaise) // falls back to the order's due
        assertTrue(manual.qrContent!!.contains("okicici"))

        // No webhook to wait for: never polls.
        h.step(20_000)
        assertEquals(0, h.repo.statusCalls)

        vm.dispatch(RiderAction.CompleteDelivery); h.step()
        val sent = h.repo.delivers.single()
        assertEquals(PaymentCollectedMode.COD_UPI, sent.paymentCollectedMode)
        assertEquals(order.codAmount, sent.collectedAmount)
        assertNull(h.s().activeOrder)
        assertTrue(h.s().cashShift!!.ledger.any { it.orderId == order.id && it.mode == PaymentCollectedMode.COD_UPI })
    }

    @Test
    fun unreachableBackendFallsBackToLocalQrAndRetries() = runTest(dispatcher) {
        var attempts = 0
        val h = atDoorstep { _ ->
            attempts++
            RiderResult.Failure(RiderError.Network)
        }
        h.vm.dispatch(RiderAction.SelectPayment(PaymentCollectedMode.COD_UPI)); h.step(1_500)
        val local = h.s().doorstepUpi!!
        assertEquals(DoorstepUpiPhase.LOCAL_FALLBACK, local.phase)
        assertTrue(local.requiresManualCheck)
        assertTrue(local.qrContent!!.startsWith("upi://pay"))
        assertEquals(1, attempts)

        h.vm.dispatch(RiderAction.RetryDoorstepQr); h.step(1_500)
        assertEquals(2, attempts)
        assertEquals(DoorstepUpiPhase.LOCAL_FALLBACK, h.s().doorstepUpi!!.phase)
        assertEquals(0, h.repo.statusCalls)
    }

    @Test
    fun demoBackendRefusesCashOnceRazorpayPaid() = runTest(dispatcher) {
        val h = atDoorstep()
        val orderId = h.s().activeOrder!!.id
        // Customer pays the QR while the rider's app is closed: the backend now refuses cash as "already paid".
        assertTrue(h.repo.doorstepQr(orderId) is RiderResult.Success)
        repeat(DemoRiderRepository.DEMO_UPI_PAID_AFTER_POLLS) { h.repo.razorpayStatus(orderId) }

        h.vm.dispatch(RiderAction.SelectPayment(PaymentCollectedMode.COD_CASH))
        h.vm.dispatch(RiderAction.CompleteDelivery); h.step(2_000)
        assertEquals(PaymentCollectedMode.COD_CASH, h.repo.delivers.first().paymentCollectedMode)
        assertNotNull(h.s().activeOrder) // refused, not delivered
        // The app re-checks Razorpay and settles the order as prepaid...
        assertTrue(h.s().doorstepUpi!!.isPaid)
        assertEquals(PaymentMode.PREPAID, h.s().activeOrder!!.paymentMode)
        // ...and the PIN survives, so one more tap completes it as PREPAID.
        assertTrue(h.s().delivery!!.pinVerified)
        h.vm.dispatch(RiderAction.CompleteDelivery); h.step()
        assertEquals(PaymentCollectedMode.PREPAID, h.repo.delivers.last().paymentCollectedMode)
        assertEquals(0, h.repo.delivers.last().collectedAmount)
        assertNull(h.s().activeOrder)
    }
}
