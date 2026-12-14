package com.sandos.rider

import com.sandos.rider.data.api.GeoPoint
import com.sandos.rider.data.api.MapsRouteRequest
import com.sandos.rider.data.api.MapsRouteResponse
import com.sandos.rider.data.map.OsrmRouteProvider
import com.sandos.rider.domain.ActiveRouteHudCalculator
import com.sandos.rider.domain.MapsDiagnostic
import com.sandos.rider.domain.MapsEngineKind
import com.sandos.rider.domain.RoadRoute
import com.sandos.rider.domain.SandosMapStyles
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KmpHudAndDiagnosticTest {

    private val thoraipakkamKitchen = GeoPoint(12.9416, 80.2362)
    private val guindyRider = GeoPoint(13.0068, 80.2206)
    private val omrDrop = GeoPoint(12.8996, 80.2279)

    @Test
    fun activeHud_pickupLegUsesLiveRouteInsteadOfHardcoded600m() {
        val livePickupRoute = RoadRoute(
            points = listOf(guindyRider, thoraipakkamKitchen),
            distanceMeters = 15_500.0,
            durationSeconds = 2_100.0, // 35 min
            isRoadSnapped = true,
        )

        val hud = ActiveRouteHudCalculator.compute(
            preKitchenExit = true,
            kitchenPt = thoraipakkamKitchen,
            dropPt = omrDrop,
            riderPt = guindyRider,
            orderDistanceKm = 4.8,
            activeLegRoute = livePickupRoute,
        )

        assertEquals(15.5, hud.distanceKm, 0.01)
        assertEquals(35, hud.etaMinutes)
        assertTrue(hud.isLiveRoute)
    }

    @Test
    fun activeHud_enRouteUsesLiveRouteInsteadOfStaleOrderDistanceOr28MinClamp() {
        val longChennaiRoute = RoadRoute(
            points = listOf(thoraipakkamKitchen, omrDrop),
            distanceMeters = 15_480.0,
            durationSeconds = 2_340.0, // 39 min (must NOT be clamped to 28 min)
            isRoadSnapped = true,
        )

        val hud = ActiveRouteHudCalculator.compute(
            preKitchenExit = false,
            kitchenPt = thoraipakkamKitchen,
            dropPt = omrDrop,
            riderPt = thoraipakkamKitchen,
            orderDistanceKm = 0.6, // stale order field must be ignored when active route exists
            activeLegRoute = longChennaiRoute,
        )

        assertEquals(15.48, hud.distanceKm, 0.01)
        assertEquals(39, hud.etaMinutes)
        assertTrue(hud.isLiveRoute)
    }

    @Test
    fun activeHud_offlineFallbackComputesFromActualLegCoordinates() {
        val pickupFallback = ActiveRouteHudCalculator.compute(
            preKitchenExit = true,
            kitchenPt = thoraipakkamKitchen,
            dropPt = omrDrop,
            riderPt = guindyRider,
            orderDistanceKm = 1.0,
            activeLegRoute = null,
        )

        assertTrue("Expected > 7 km road estimate from Guindy to Thoraipakkam, got ${pickupFallback.distanceKm}", pickupFallback.distanceKm > 7.0)
        assertTrue(pickupFallback.etaMinutes > 15)
        assertFalse(pickupFallback.isLiveRoute)
    }

    @Test
    fun osrmRouteProvider_resolvesActiveLegIndependentlyFromMultiLegTotal() = runTest {
        val originalBackend = OsrmRouteProvider.backendRoute
        try {
            OsrmRouteProvider.backendRoute = { req: MapsRouteRequest ->
                val isPickupLeg = kotlin.math.abs(req.origin.lat - guindyRider.lat) < 0.001
                if (isPickupLeg) {
                    MapsRouteResponse(
                        encodedPolyline = "_p~iF~ps|U_ulLnnqC",
                        distanceMeters = 15_500.0,
                        durationSeconds = 2_100.0,
                        etaMinutes = 35,
                        provider = "google",
                    )
                } else {
                    MapsRouteResponse(
                        encodedPolyline = "_p~iF~ps|U_ulLnnqC",
                        distanceMeters = 4_200.0,
                        durationSeconds = 600.0,
                        etaMinutes = 10,
                        provider = "google",
                    )
                }
            }

            val resolved = OsrmRouteProvider.routeWithActiveLeg(
                listOf(guindyRider, thoraipakkamKitchen, omrDrop),
            )

            assertEquals(19_700.0, resolved.fullRoute.distanceMeters, 0.0)
            assertEquals(15_500.0, resolved.activeLeg.distanceMeters, 0.0)
            assertEquals(2_100.0, resolved.activeLeg.durationSeconds, 0.0)
        } finally {
            OsrmRouteProvider.backendRoute = originalBackend
        }
    }

    @Test
    fun mapsDiagnostic_masksKeyToLastFourCharsAndShowsFallbackWhenBlank() {
        val secret = "AIzaSyExampleSecretKey9876"
        val masked = MapsDiagnostic.fromRawKey(secret)
        assertEquals(MapsEngineKind.GOOGLE_MAPS, masked.engine)
        assertEquals("9876", masked.keyLast4)
        val formatted = MapsDiagnostic.formatLine(masked)
        assertEquals("Maps engine: Google Maps SDK (key ...9876)", formatted)
        assertFalse(formatted.contains("AIza"))
        assertFalse(formatted.contains("SecretKey"))

        val osmFallback = MapsDiagnostic.fromRawKey("   ")
        assertEquals(MapsEngineKind.OPEN_STREET_MAP, osmFallback.engine)
        assertEquals("Maps engine: OpenStreetMap fallback (no local key)", MapsDiagnostic.formatLine(osmFallback))

        val appleFallback = MapsDiagnostic.fromRawKey("", MapsEngineKind.APPLE_MAPKIT)
        assertEquals(MapsEngineKind.APPLE_MAPKIT, appleFallback.engine)
        assertEquals("Maps engine: Apple MapKit fallback (no local key)", MapsDiagnostic.formatLine(appleFallback))
    }

    @Test
    fun sandosMapStyles_provideDistinctDarkAndLightThemes() {
        val dark = SandosMapStyles.forTheme(dark = true)
        val light = SandosMapStyles.forTheme(dark = false)
        assertTrue(dark.contains("#16120f"))
        assertTrue(light.contains("#f7f2ea"))
    }
}
