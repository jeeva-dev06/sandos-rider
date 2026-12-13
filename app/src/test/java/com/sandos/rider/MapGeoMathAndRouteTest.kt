package com.sandos.rider

import com.sandos.rider.data.api.DemoRiderRepository
import com.sandos.rider.data.api.DemoScenario
import com.sandos.rider.data.api.GeoPoint
import com.sandos.rider.data.auth.InMemoryTokenStore
import com.sandos.rider.data.offline.OfflineActionQueue
import com.sandos.rider.data.prefs.AppSettings
import com.sandos.rider.data.prefs.InMemorySettingsRepository
import com.sandos.rider.domain.MapCamera
import com.sandos.rider.domain.MapDefaults
import com.sandos.rider.domain.MapGeoMath
import com.sandos.rider.domain.OsrmPolylineCodec
import com.sandos.rider.location.TrackingController
import com.sandos.rider.ui.RiderAction
import com.sandos.rider.ui.RiderViewModel
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class MapGeoMathAndRouteTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun coordinateValidationRejectsZeroNaNInfinityAndOutOfRange() {
        assertTrue(MapGeoMath.isValidCoordinate(12.9416, 80.2362))
        assertFalse(MapGeoMath.isValidCoordinate(0.0, 0.0))
        assertFalse(MapGeoMath.isValidCoordinate(0.00001, -0.00001))
        assertFalse(MapGeoMath.isValidCoordinate(Double.NaN, 80.23))
        assertFalse(MapGeoMath.isValidCoordinate(12.94, Double.POSITIVE_INFINITY))
        assertFalse(MapGeoMath.isValidCoordinate(91.0, 80.23))
        assertFalse(MapGeoMath.isValidCoordinate(12.94, -181.0))

        val sanitized = MapGeoMath.sanitizePoint(0.0, 0.0)
        assertEquals(MapDefaults.DEFAULT_LAT, sanitized.lat, 1e-6)
        assertEquals(MapDefaults.DEFAULT_LNG, sanitized.lng, 1e-6)
    }

    @Test
    fun fitBoundsDefaultsToThoraipakkamWhenZeroOrEmptyAndFramesValidRoutePoints() {
        val zeroFit = MapGeoMath.fitBoundsCamera(
            points = listOf(GeoPoint(0.0, 0.0)),
            viewportWidthPx = 1080f,
            viewportHeightPx = 450f,
        )
        assertEquals(MapDefaults.DEFAULT_LAT, zeroFit.centerLat, 1e-5)
        assertEquals(MapDefaults.DEFAULT_LNG, zeroFit.centerLng, 1e-5)

        val pickup = GeoPoint(12.9416, 80.2362)
        val drop = GeoPoint(12.9896, 80.2512)
        val w = 1080f
        val h = 420f
        val fitted = MapGeoMath.fitBoundsCamera(listOf(pickup, drop), viewportWidthPx = w, viewportHeightPx = h)

        assertTrue(fitted.zoom in MapDefaults.MIN_ZOOM..MapDefaults.MAX_ZOOM)
        val (px1, py1) = MapGeoMath.projectPoint(pickup, fitted, w, h)
        val (px2, py2) = MapGeoMath.projectPoint(drop, fitted, w, h)
        assertTrue("Pickup X out of viewport: $px1", px1 in 40f..(w - 40f))
        assertTrue("Pickup Y out of viewport: $py1", py1 in 30f..(h - 30f))
        assertTrue("Drop X out of viewport: $px2", px2 in 40f..(w - 40f))
        assertTrue("Drop Y out of viewport: $py2", py2 in 30f..(h - 30f))
    }

    @Test
    fun mercatorRoundTripAndVisibleTileGridWorkWithoutGaps() {
        val original = GeoPoint(12.9416, 80.2362)
        val wx = MapGeoMath.worldX(original.lng)
        val wy = MapGeoMath.worldY(original.lat)
        val roundTrip = MapGeoMath.worldToLatLng(wx, wy)
        assertEquals(original.lat, roundTrip.lat, 1e-4)
        assertEquals(original.lng, roundTrip.lng, 1e-4)

        val camera = MapCamera(12.9416, 80.2362, 14.5)
        val tiles = MapGeoMath.visibleTiles(camera, viewportWidthPx = 1080f, viewportHeightPx = 600f)
        assertTrue(tiles.isNotEmpty())
        assertTrue(tiles.all { it.zoom == 14 && it.sizePx > 256f })

        val darkUrl = MapGeoMath.tileUrl(14, 11842, 7612, darkMode = true)
        val lightUrl = MapGeoMath.tileUrl(14, 11842, 7612, darkMode = false)
        val fallbackUrl = MapGeoMath.tileUrl(14, 11842, 7612, darkMode = true, useFallbackOsm = true)
        assertTrue(darkUrl.contains("/dark_all/14/11842/7612@2x.png"))
        assertTrue(lightUrl.contains("/rastertiles/voyager/14/11842/7612@2x.png"))
        assertEquals("https://tile.openstreetmap.org/14/11842/7612.png", fallbackUrl)
    }

    @Test
    fun polylineDecoderAndFallbackRouteHandleValidAndInvalidSegments() {
        // Known Google polyline (precision 1e5): "_p~iF~ps|U_ulLnnqC_mqNvxq`@" -> [(38.5, -120.2), (40.7, -120.95), (43.252, -126.453)]
        val decoded = OsrmPolylineCodec.decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@", precision = 100_000.0)
        assertEquals(3, decoded.size)
        assertEquals(38.5, decoded[0].lat, 1e-4)
        assertEquals(-120.2, decoded[0].lng, 1e-4)
        assertEquals(43.252, decoded[2].lat, 1e-4)
        assertEquals(-126.453, decoded[2].lng, 1e-4)

        val p1 = GeoPoint(12.9416, 80.2362)
        val p2 = GeoPoint(12.9610, 80.2440)
        val fallback = OsrmPolylineCodec.fallbackRoute(listOf(p1, GeoPoint(0.0, 0.0), p1, p2))
        assertEquals(listOf(p1, p2), fallback)

        val jittered = OsrmPolylineCodec.cacheKey(listOf(GeoPoint(12.94161, 80.23621), p2))
        assertEquals(OsrmPolylineCodec.cacheKey(listOf(p1, p2)), jittered)
    }

    @Test
    fun viewModelUpdatesLiveRiderLocationAndIgnoresZeroCoordinates() = runTest(testDispatcher) {
        val repo = DemoRiderRepository(backgroundScope, scenario = DemoScenario.CORRIDOR_BATCH)
        val liveGps = MutableStateFlow<GeoPoint?>(null)
        val fallbackFix = GeoPoint(12.9480, 80.2390)
        val vm = RiderViewModel(
            settings = InMemorySettingsRepository(AppSettings()),
            repositories = MutableStateFlow(repo),
            tokenStore = InMemoryTokenStore(),
            offlineQueue = OfflineActionQueue(File(tempFolder.root, "q.json")),
            connectivity = MutableStateFlow(true),
            tracking = TrackingController { _, _ -> },
            locationProvider = { fallbackFix },
            locationUpdates = liveGps,
        )
        runCurrent()

        liveGps.value = GeoPoint(0.0, 0.0)
        runCurrent()
        assertEquals(null, vm.state.value.riderLocation)

        val streamFix = GeoPoint(12.9422, 80.2368)
        liveGps.value = streamFix
        runCurrent()
        assertEquals(streamFix, vm.state.value.riderLocation)

        vm.dispatch(RiderAction.RefreshLocation)
        runCurrent()
        assertEquals(fallbackFix, vm.state.value.riderLocation)
    }
}
