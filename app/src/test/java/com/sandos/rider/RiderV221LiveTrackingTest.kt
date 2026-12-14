package com.sandos.rider

import com.sandos.rider.data.api.DemoRiderRepository
import com.sandos.rider.data.api.GeoPoint
import com.sandos.rider.data.api.LocationPing
import com.sandos.rider.data.api.OrderStatus
import com.sandos.rider.data.api.RiderRepository
import com.sandos.rider.data.api.RiderResult
import com.sandos.rider.data.auth.InMemoryTokenStore
import com.sandos.rider.data.offline.OfflineActionQueue
import com.sandos.rider.data.prefs.AppSettings
import com.sandos.rider.data.prefs.InMemorySettingsRepository
import com.sandos.rider.domain.ActiveRouteHudCalculator
import com.sandos.rider.domain.LiveBroadcastThrottle
import com.sandos.rider.domain.MapDefaults
import com.sandos.rider.domain.NavBearing
import com.sandos.rider.domain.RiderMotionInterpolator
import com.sandos.rider.domain.RoadRoute
import com.sandos.rider.domain.RouteProgressSlicer
import com.sandos.rider.domain.RouteRideSimulator
import com.sandos.rider.domain.SimLegKind
import com.sandos.rider.domain.SimSpeed
import com.sandos.rider.domain.SimulatorLegPlanner
import com.sandos.rider.location.DevRouteSimulatorController
import com.sandos.rider.location.SimulatedGpsGate
import com.sandos.rider.location.TrackingController
import com.sandos.rider.ui.RiderAction
import com.sandos.rider.ui.RiderViewModel
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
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

/**
 * v2.2.1 live road tracking: spherical bearing + shortest-arc rotation, marker interpolation,
 * [RouteProgressSlicer] trimming, the dev [RouteRideSimulator] and its live backend broadcast.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RiderV221LiveTrackingTest {

    @get:Rule val tmp = TemporaryFolder()

    private val thoraipakkam = GeoPoint(12.9416, 80.2362)

    /** A ~1.1 km three-vertex road: 500 m north, then ~600 m east. */
    private val roadA = thoraipakkam
    private val roadB = NavBearing.destination(thoraipakkam, 0.0, 500.0)
    private val roadC = NavBearing.destination(roadB, 90.0, 600.0)
    private val road = listOf(roadA, roadB, roadC)

    @Before fun resetGate() {
        SimulatedGpsGate.active = false
    }

    @After fun tearDown() {
        SimulatedGpsGate.active = false
        Dispatchers.resetMain()
    }

    private fun near(expected: Double, actual: Double, tolerance: Double, label: String = "") =
        assertTrue("$label expected $expected ± $tolerance but was $actual", abs(expected - actual) <= tolerance)

    // ------------------------------------------------------------ spherical bearing & wrap-around

    @Test
    fun sphericalBearingPointsAlongTheRoad() {
        val north = NavBearing.destination(thoraipakkam, 0.0, 1_000.0)
        val east = NavBearing.destination(thoraipakkam, 90.0, 1_000.0)
        val south = NavBearing.destination(thoraipakkam, 180.0, 1_000.0)
        val west = NavBearing.destination(thoraipakkam, 270.0, 1_000.0)
        near(0.0, NavBearing.initialBearing(thoraipakkam, north).let { if (it > 180) it - 360 else it }, 0.01, "north")
        near(90.0, NavBearing.initialBearing(thoraipakkam, east), 0.05, "east")
        near(180.0, NavBearing.initialBearing(thoraipakkam, south), 0.01, "south")
        near(270.0, NavBearing.initialBearing(thoraipakkam, west), 0.05, "west")
        near(1_000.0, NavBearing.distanceMeters(thoraipakkam, east), 0.5, "destination distance")
        val b = NavBearing.initialBearing(thoraipakkam, GeoPoint(12.9500, 80.2450))
        assertTrue("bearing in 0..360: $b", b in 0.0..360.0)
    }

    @Test
    fun shortestArcRotationWrapsAcrossNorth() {
        near(10.0, NavBearing.shortestDelta(355.0, 5.0), 1e-9, "355 -> 5")
        near(-10.0, NavBearing.shortestDelta(5.0, 355.0), 1e-9, "5 -> 355")
        near(180.0, NavBearing.shortestDelta(0.0, 180.0), 1e-9, "half turn")
        near(0.0, NavBearing.lerp(355.0, 5.0, 0.5), 1e-9, "mid-turn passes through north")
        near(357.5, NavBearing.lerp(355.0, 5.0, 0.25), 1e-9, "quarter turn")
        near(5.0, NavBearing.lerp(355.0, 5.0, 1.0), 1e-9, "end of turn")
        near(270.0, NavBearing.normalize(-90.0), 1e-9, "negative wraps")
        near(0.0, NavBearing.normalize(720.0), 1e-9, "full turns wrap")
        near(0.0, NavBearing.normalize(Double.NaN), 0.0, "NaN safe")
    }

    @Test
    fun markerGlidesBetweenFixesAndTurnsTheShortWay() {
        val interp = RiderMotionInterpolator()
        val start = thoraipakkam
        val ahead = NavBearing.destination(start, 90.0, 100.0)
        interp.push(start, 0L)
        interp.push(ahead, 1_000L)
        // Right after the new fix the marker is still where it was: no teleport.
        val atFix = interp.sample(1_000L)!!
        assertTrue(NavBearing.distanceMeters(start, atFix.point) < 0.5)
        val half = interp.sample(1_500L)!!
        near(50.0, NavBearing.distanceMeters(start, half.point), 1.0, "half-way glide")
        near(90.0, half.bearing, 0.1, "faces the road")
        assertTrue(interp.isSettled(2_000L))
        assertEquals(ahead, interp.sample(2_000L)!!.point)

        // Heading 355° -> 5°: the arrow passes through north, never through south.
        val turn = RiderMotionInterpolator()
        turn.push(start, 0L, heading = 355.0)
        turn.push(NavBearing.destination(start, 5.0, 20.0), 1_000L, heading = 5.0)
        val mid = turn.sample(1_300L)!!.bearing
        assertTrue("mid-turn bearing $mid", mid >= 355.0 || mid <= 5.0)

        // A wrong fix kilometres away snaps instead of sliding across the city.
        val far = NavBearing.destination(start, 45.0, 5_000.0)
        interp.push(far, 2_500L)
        assertEquals(far, interp.sample(2_500L)!!.point)
    }

    // ------------------------------------------------------------ RouteProgressSlicer

    @Test
    fun slicerTrimsTravelledTrailAndShrinksDistanceAndEta() {
        val slicer = RouteProgressSlicer(road)
        near(1_100.0, slicer.totalMeters, 1.0, "total")
        val leg = RoadRoute(points = road, distanceMeters = slicer.totalMeters, durationSeconds = 220.0, isRoadSnapped = true)

        val p1 = slicer.project(NavBearing.destination(roadA, 0.0, 200.0))!!
        near(200.0, p1.traveledMeters, 1.0, "travelled")
        near(900.0, p1.remainingMeters, 1.0, "remaining")
        assertEquals(roadA, p1.consumed.first())
        assertEquals(p1.snapped, p1.consumed.last())
        assertEquals(p1.snapped, p1.remaining.first())
        assertEquals(roadC, p1.remaining.last())
        assertEquals(3, p1.remaining.size)
        near(220.0 * 900.0 / 1_100.0, p1.etaSeconds(leg), 1.0, "scaled ETA")

        // Slightly off the road (GPS drift 12 m west) on the second segment.
        val drift = NavBearing.destination(NavBearing.destination(roadB, 90.0, 300.0), 0.0, 12.0)
        val p2 = slicer.project(drift)!!
        assertEquals(1, p2.segmentIndex)
        near(800.0, p2.traveledMeters, 2.0, "travelled after the turn")
        near(12.0, p2.offRouteMeters, 1.0, "drift")
        assertTrue(p2.remainingMeters < p1.remainingMeters)
        assertTrue(p2.etaSeconds(leg) < p1.etaSeconds(leg))
        near(90.0, p2.roadBearing, 0.5, "road heading east")

        val hud = ActiveRouteHudCalculator.fromProgress(p2, leg)
        near(0.3, hud.distanceKm, 0.01, "HUD km")
        assertEquals(1, hud.etaMinutes)

        val end = slicer.project(roadC)!!
        near(0.0, end.remainingMeters, 0.5, "arrived")
        val done = ActiveRouteHudCalculator.fromProgress(end, leg)
        assertEquals(0, done.etaMinutes)
        assertEquals("0 m", com.sandos.rider.util.Format.distance(done.distanceKm))
    }

    @Test
    fun slicerSearchesForwardSoOverlappingRoadsNeverJumpBack() {
        // Out 400 m north and straight back on the same road (a U-turn at the end).
        val tip = NavBearing.destination(thoraipakkam, 0.0, 400.0)
        val outAndBack = listOf(thoraipakkam, NavBearing.destination(thoraipakkam, 0.0, 200.0), tip,
            NavBearing.destination(thoraipakkam, 0.0, 200.0), NavBearing.destination(thoraipakkam, 0.0, 10.0))
        val slicer = RouteProgressSlicer(outAndBack)
        var last = -1.0
        // Ride out to the tip and back: travelled distance only ever grows.
        listOf(50.0, 150.0, 250.0, 350.0, 399.0).forEach { m ->
            val p = slicer.project(NavBearing.destination(thoraipakkam, 0.0, m))!!
            assertTrue("forward at $m: ${p.traveledMeters} > $last", p.traveledMeters > last)
            last = p.traveledMeters
        }
        listOf(350.0, 250.0, 150.0, 60.0).forEach { m ->
            val p = slicer.project(NavBearing.destination(thoraipakkam, 0.0, m))!!
            assertTrue("return at $m: ${p.traveledMeters} > $last", p.traveledMeters > last)
            assertTrue("still on the return pass", p.segmentIndex >= 2)
            last = p.traveledMeters
        }
        near(740.0, last, 2.0, "travelled on the way back")
    }

    @Test
    fun slicerRejoinsAfterADetourAndIgnoresBadInput() {
        val slicer = RouteProgressSlicer(road)
        slicer.project(NavBearing.destination(roadA, 0.0, 50.0))
        // A detour far ahead (outside the forward window) rejoins on the second segment.
        val p = slicer.project(NavBearing.destination(roadB, 90.0, 550.0))!!
        assertEquals(1, p.segmentIndex)
        assertNull(slicer.project(GeoPoint(0.0, 0.0)))
        assertNull(RouteProgressSlicer(listOf(thoraipakkam)).project(thoraipakkam))
        assertNull(RouteProgressSlicer(emptyList()).project(thoraipakkam))
    }

    // ------------------------------------------------------------ RouteRideSimulator

    @Test
    fun simulatorStepsAlongEveryVertexAtEachSpeed() {
        val sim = RouteRideSimulator()
        sim.load(road, stopShortMeters = 15.0)
        assertTrue(sim.isLoaded)
        assertEquals(roadA, sim.pose()!!.point)
        assertFalse("paused until played", sim.advance(250))
        near(0.0, sim.traveledMeters, 0.0)

        assertTrue(sim.play())
        // 1x ≈ 30 km/h ≈ 8.33 m/s: four 250 ms sub-steps per second.
        repeat(4) { sim.advance(250) }
        near(8.333, sim.traveledMeters, 0.01, "1x")
        near(0.0, sim.pose()!!.bearing.let { if (it > 180) it - 360 else it }, 0.05, "heading north on segment 0")
        assertEquals(0, sim.segmentIndex)

        assertEquals(SimSpeed.X3, sim.cycleSpeed())
        val before3 = sim.traveledMeters
        sim.advance(1_000)
        near(25.0, sim.traveledMeters - before3, 0.01, "3x ≈ 90 km/h")

        assertEquals(SimSpeed.X6, sim.cycleSpeed())
        val before6 = sim.traveledMeters
        sim.advance(1_000)
        near(50.0, sim.traveledMeters - before6, 0.01, "6x ≈ 180 km/h")
        assertEquals(SimSpeed.X1, SimSpeed.X6.next())

        // Drive past the corner vertex: the pose turns onto the eastbound segment.
        while (sim.traveledMeters < 520.0) sim.advance(250)
        assertEquals(1, sim.segmentIndex)
        near(90.0, sim.pose()!!.bearing, 0.5, "heading east after the corner")

        sim.pause()
        val paused = sim.traveledMeters
        sim.advance(5_000)
        near(paused, sim.traveledMeters, 0.0, "pause holds position")

        // Auto-pause ~15 m short of the drop.
        assertTrue(sim.play())
        var arrived = false
        while (!arrived) arrived = sim.advance(250)
        assertTrue(sim.isArrived)
        assertFalse(sim.isPlaying)
        near(15.0, NavBearing.distanceMeters(sim.pose()!!.point, roadC), 0.5, "stops 15 m from the drop")
        assertFalse("cannot play past arrival", sim.play())

        sim.rewind()
        assertEquals(roadA, sim.pose()!!.point)
        assertFalse(sim.isArrived)
        assertTrue(sim.play())
    }

    @Test
    fun simulatorPingMatchesTheBackendLocationContract() {
        val sim = RouteRideSimulator()
        sim.load(road, 15.0)
        sim.play()
        sim.advance(1_000)
        val ping: LocationPing = sim.toPing("ORD-7", 1_765_500_000_000L)!!
        assertEquals("ORD-7", ping.orderId)
        assertEquals(1_765_500_000_000L, ping.atEpochMs)
        near(8.333, ping.speed.toDouble(), 0.01, "speed m/s")
        assertTrue(ping.bearing in 0f..360f)
        assertTrue(abs(ping.lat - roadA.lat) > 0.0)
        val json = kotlinx.serialization.json.Json.encodeToString(LocationPing.serializer(), ping)
        listOf("\"lat\"", "\"lng\"", "\"bearing\"", "\"speed\"", "\"order_id\"", "\"at\"").forEach {
            assertTrue("$it in $json", json.contains(it))
        }

        val throttle = LiveBroadcastThrottle(1_750)
        assertTrue(throttle.shouldSend(0))
        assertFalse(throttle.shouldSend(1_000))
        assertTrue(throttle.shouldSend(1_750))
        assertFalse(throttle.shouldSend(3_000))
        assertTrue(throttle.shouldSend(3_600))
    }

    @Test
    fun smartLegStartPlansKitchenApproachAndEnRouteFromThoraipakkam() {
        val drop = GeoPoint(12.9530, 80.2440)
        // En route always starts at the kitchen (SANDOS Thoraipakkam), wherever the tester is.
        val enRoute = SimulatorLegPlanner.plan(SimLegKind.TO_DROP, gps = GeoPoint(13.08, 80.27), kitchen = thoraipakkam, drop = drop)
        assertEquals(thoraipakkam, enRoute.origin)
        assertEquals(drop, enRoute.target)
        near(15.0, enRoute.stopShortMeters, 0.0)
        // No kitchen coordinates: falls back to SANDOS Thoraipakkam (12.9416, 80.2362).
        val fallback = SimulatorLegPlanner.plan(SimLegKind.TO_DROP, gps = null, kitchen = GeoPoint(0.0, 0.0), drop = drop)
        assertEquals(GeoPoint(12.9416, 80.2362), fallback.origin)
        assertEquals(MapDefaults.DEFAULT_POINT, SimulatorLegPlanner.THORAIPAKKAM)

        // Heading to the kitchen from home: starts at the real GPS fix.
        val home = GeoPoint(12.9600, 80.2500)
        val fromHome = SimulatorLegPlanner.plan(SimLegKind.TO_KITCHEN, gps = home, kitchen = thoraipakkam, drop = drop)
        assertEquals(home, fromHome.origin)
        assertEquals(thoraipakkam, fromHome.target)
        assertFalse(fromHome.syntheticOrigin)

        // Already at the kitchen (< 150 m): a ~2 km approach start so there is a road to drive.
        val atKitchen = SimulatorLegPlanner.plan(SimLegKind.TO_KITCHEN, gps = NavBearing.destination(thoraipakkam, 10.0, 80.0), kitchen = thoraipakkam, drop = drop)
        assertTrue(atKitchen.syntheticOrigin)
        near(2_000.0, NavBearing.distanceMeters(atKitchen.origin, thoraipakkam), 1.0, "approach distance")

        assertEquals(SimLegKind.TO_KITCHEN, SimulatorLegPlanner.legFor(OrderStatus.ASSIGNED))
        assertEquals(SimLegKind.TO_KITCHEN, SimulatorLegPlanner.legFor(OrderStatus.AT_KITCHEN))
        assertEquals(SimLegKind.TO_DROP, SimulatorLegPlanner.legFor(OrderStatus.PICKED_UP))
        assertNull(SimulatorLegPlanner.legFor(OrderStatus.ARRIVED_AT_DROP))
        assertNull(SimulatorLegPlanner.legFor(OrderStatus.DELIVERED))
    }

    // ------------------------------------------------------------ controller: live backend emission

    @Test
    fun controllerBroadcastsSimulatedFixesThroughTheLocationPipeline() = runTest(StandardTestDispatcher()) {
        val pings = mutableListOf<LocationPing>()
        val fetched = mutableListOf<Pair<GeoPoint, GeoPoint>>()
        val controller = DevRouteSimulatorController(
            scope = backgroundScope,
            clock = { 1_765_500_000_000L + testScheduler.currentTime },
            broadcaster = { pings += it },
            routeFetcher = { a, b ->
                fetched += a to b
                RoadRoute(points = road, distanceMeters = 1_100.0, durationSeconds = 200.0, isRoadSnapped = true)
            },
        )
        val plan = SimulatorLegPlanner.plan(SimLegKind.TO_DROP, gps = null, kitchen = thoraipakkam, drop = roadC)
        controller.start(plan, "ORD-9", autoPlay = true)
        assertTrue(SimulatedGpsGate.active)
        runCurrent()
        assertEquals(listOf(thoraipakkam to roadC), fetched)
        assertTrue(controller.state.value.playing)
        assertTrue(controller.state.value.roadSnapped)
        assertEquals(road, controller.state.value.path)

        advanceTimeBy(10_001)
        runCurrent()
        // One fix as the ride starts, then one every ~1.75 s.
        assertTrue("pings ${pings.size}", pings.size in 6..7)
        assertTrue(pings.all { it.orderId == "ORD-9" && it.speed > 8f })
        val travelled = NavBearing.distanceMeters(thoraipakkam, controller.state.value.pose!!.point)
        near(83.3, travelled, 1.0, "10 s at 1x")
        assertTrue(pings.zipWithNext().all { (a, b) -> b.atEpochMs > a.atEpochMs })

        controller.pause()
        runCurrent()
        val afterPause = pings.size
        assertEquals(0f, pings.last().speed)
        advanceTimeBy(10_000)
        runCurrent()
        assertEquals(afterPause, pings.size)
        assertFalse(controller.state.value.playing)

        controller.cycleSpeed()
        controller.cycleSpeed()
        assertEquals(SimSpeed.X6, controller.state.value.speed)
        controller.rewindAndPlay()
        runCurrent()
        advanceTimeBy(60_000)
        runCurrent()
        assertTrue(controller.state.value.arrived)
        assertFalse(controller.state.value.playing)
        near(15.0, NavBearing.distanceMeters(controller.state.value.pose!!.point, roadC), 0.5, "auto-pause at drop")
        near(0.0, controller.state.value.remainingMeters, 0.01)

        controller.stop()
        assertFalse(SimulatedGpsGate.active)
        assertFalse(controller.state.value.active)
        assertTrue(controller.state.value.path.isEmpty())
    }

    // ------------------------------------------------------------ ViewModel end-to-end (demo order)

    private class RecordingRepository(private val inner: DemoRiderRepository) : RiderRepository by inner {
        val pings = mutableListOf<LocationPing>()
        override suspend fun sendLocation(ping: LocationPing): RiderResult<Unit> {
            pings += ping
            return inner.sendLocation(ping)
        }
    }

    @Test
    fun viewModelSimulatesEnRouteFromTheKitchenAndPushesLiveLocation() {
        val dispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(dispatcher)
        runTest(dispatcher) { viewModelScenario() }
    }

    private suspend fun kotlinx.coroutines.test.TestScope.viewModelScenario() {
        val start = 1_765_500_000_000L
        val clock = { start + testScheduler.currentTime }
        val repo = RecordingRepository(DemoRiderRepository(backgroundScope, clock))
        val routes = mutableListOf<Pair<GeoPoint, GeoPoint>>()
        val settings = InMemorySettingsRepository(AppSettings())
        val realGps = MutableStateFlow<GeoPoint?>(null)
        val vm = RiderViewModel(
            settings = settings,
            repositories = MutableStateFlow<RiderRepository>(repo),
            tokenStore = InMemoryTokenStore(),
            offlineQueue = OfflineActionQueue(File(tmp.root, "q.json")),
            connectivity = MutableStateFlow(true),
            tracking = TrackingController { _, _ -> },
            clock = clock,
            locationProvider = { realGps.value },
            locationUpdates = realGps,
            simulatorRouteFetcher = { a, b ->
                routes += a to b
                val mid = GeoPoint((a.lat + b.lat) / 2.0, a.lng)
                RoadRoute(points = listOf(a, mid, b), durationSeconds = 300.0, isRoadSnapped = true)
            },
        )
        fun s() = vm.state.value
        fun step(ms: Long = 1_500) { advanceTimeBy(ms); runCurrent() }

        vm.dispatch(RiderAction.StartDemo); step(3_000)
        vm.dispatch(RiderAction.ToggleDuty); step(6_500)
        val offer = s().incomingOffer!!
        vm.dispatch(RiderAction.AcceptOffer(offer.offerId)); step(25_000)
        val order = s().activeOrder!!

        // Toggle OFF (default): the controls do nothing.
        assertFalse(s().devRouteSimulator)
        vm.dispatch(RiderAction.SimulatorPlayPause); step(500)
        assertFalse(s().simulator.active)

        vm.dispatch(RiderAction.SetDevRouteSimulator(true)); step(100)
        assertTrue(s().devRouteSimulator)
        vm.dispatch(RiderAction.ReachedKitchen)
        order.items.forEach { vm.dispatch(RiderAction.ToggleBagItem(it.id)) }
        vm.dispatch(RiderAction.ConfirmBag)
        vm.dispatch(RiderAction.ConfirmPickup); step()
        assertEquals(OrderStatus.PICKED_UP, s().delivery!!.status)

        // Real GPS says the tester is at home; ▶ Simulate starts the En Route ride at the kitchen anyway.
        realGps.value = GeoPoint(12.9700, 80.2600)
        step(100)
        vm.dispatch(RiderAction.SimulatorPlayPause); step(100)
        val kitchen = GeoPoint(order.branch.lat, order.branch.lng)
        assertEquals(kitchen to GeoPoint(order.drop.lat, order.drop.lng), routes.last())
        assertTrue(s().simulator.active)
        assertTrue(s().simulator.playing)
        assertEquals(SimLegKind.TO_DROP, s().simulator.leg)
        assertTrue(SimulatedGpsGate.active)

        step(6_000)
        // The simulated fix replaced real GPS in the UI state and went to the backend.
        val pos = s().riderLocation!!
        assertTrue(NavBearing.distanceMeters(kitchen, pos) in 40.0..60.0)
        assertTrue(repo.pings.size >= 3)
        assertTrue(repo.pings.all { it.orderId == order.id })
        realGps.value = GeoPoint(12.9701, 80.2601)
        step(10)
        assertTrue("real GPS ignored while simulating", NavBearing.distanceMeters(kitchen, s().riderLocation!!) < 200.0)

        // Speed chip and reset.
        vm.dispatch(RiderAction.SimulatorCycleSpeed); step(10)
        assertEquals(SimSpeed.X3, s().simulator.speed)
        vm.dispatch(RiderAction.SimulatorReset); step(10)
        assertTrue(NavBearing.distanceMeters(kitchen, s().riderLocation!!) < 30.0)
        vm.dispatch(RiderAction.SimulatorPlayPause); step(10)
        assertFalse(s().simulator.playing)

        // Toggle OFF stops the ride and hands GPS back.
        vm.dispatch(RiderAction.SetDevRouteSimulator(false)); step(100)
        assertFalse(s().simulator.active)
        assertFalse(SimulatedGpsGate.active)
        assertNotNull(s().riderLocation)
        vm.dispatch(RiderAction.Logout); step()
    }
}
