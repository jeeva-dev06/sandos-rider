package com.sandos.rider.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import com.sandos.rider.OnLifecycleStartStopEffect
import com.sandos.rider.PlatformMapCanvas
import com.sandos.rider.data.api.GeoPoint
import com.sandos.rider.data.api.PickupChance
import com.sandos.rider.data.map.OsrmRouteProvider
import com.sandos.rider.domain.MapGeoMath
import com.sandos.rider.domain.OsrmPolylineCodec
import com.sandos.rider.domain.RoadRoute

/**
 * Shared cross-platform street map:
 * - Resolves the active road route once in commonMain via [OsrmRouteProvider.routeWithActiveLeg]
 *   (backend `/api/v1/maps/route` -> OSRM -> direct fallback), keeping the displayed polyline
 *   and [onActiveRouteChanged] HUD metrics 100% synchronized.
 * - Delegates rendering to [PlatformMapCanvas] (Google Maps / OSM on Android, Google Maps iOS SDK / MKMapView on iOS).
 */
@Composable
fun SandosStreetMap(
    modifier: Modifier = Modifier,
    online: Boolean = true,
    kitchenLat: Double = 12.9416,
    kitchenLng: Double = 80.2362,
    riderLat: Double? = null,
    riderLng: Double? = null,
    stops: List<TacticalStopMarker> = emptyList(),
    pickupChance: PickupChance = PickupChance.HIGH,
    showRadarOnRider: Boolean = true,
    highlightKitchenToFirst: Boolean = true,
    dimWhenOffline: Boolean = false,
    compactCorridor: Boolean = false,
    interactive: Boolean = !compactCorridor,
    recenterAlignment: Alignment = Alignment.BottomEnd,
    recenterPadding: PaddingValues = PaddingValues(end = 14.dp, bottom = 20.dp),
    onRecenter: (() -> Unit)? = null,
    onActiveRouteChanged: ((RoadRoute) -> Unit)? = null,
) {
    val inspectionMode = LocalInspectionMode.current
    var isResumed by remember { mutableStateOf(true) }

    OnLifecycleStartStopEffect(
        key = Unit,
        onStart = { isResumed = true },
        onStop = { isResumed = false },
    )

    val safeKitchen = remember(kitchenLat, kitchenLng) {
        MapGeoMath.sanitizePoint(kitchenLat, kitchenLng)
    }
    val hasValidRider = remember(riderLat, riderLng) {
        riderLat != null && riderLng != null && MapGeoMath.isValidCoordinate(riderLat, riderLng)
    }
    val safeRider = remember(riderLat, riderLng, hasValidRider) {
        if (hasValidRider) GeoPoint(riderLat!!, riderLng!!) else null
    }
    val safeStops = remember(stops, safeKitchen) {
        stops.map { it to MapGeoMath.sanitizePoint(it.lat, it.lng, fallback = safeKitchen) }
    }

    // Active route waypoints:
    // - compactCorridor (Offer sheet): Kitchen -> Stop 1 -> Stop 2
    // - highlightKitchenToFirst (Heading to Kitchen): Rider -> Kitchen when live rider GPS exists
    // - En Route (PICKED_UP / ARRIVED): (Rider ?: Kitchen) -> focused Drop
    val routeWaypoints = remember(safeKitchen, safeRider, safeStops, compactCorridor, highlightKitchenToFirst) {
        if (safeStops.isEmpty()) {
            emptyList()
        } else if (compactCorridor) {
            listOf(safeKitchen) + safeStops.map { it.second }
        } else if (highlightKitchenToFirst) {
            if (safeRider != null) {
                listOf(safeRider, safeKitchen)
            } else {
                val activeStops = safeStops.filter { !it.first.isDelivered }
                val nextDrops = activeStops.ifEmpty { safeStops }.take(1).map { it.second }
                listOf(safeKitchen) + nextDrops
            }
        } else {
            val origin = safeRider ?: safeKitchen
            val focused = safeStops.firstOrNull { it.first.isFocused }?.second
                ?: safeStops.firstOrNull { !it.first.isDelivered }?.second
                ?: safeStops.first().second
            listOf(origin, focused)
        }
    }

    val routeCacheKey = remember(routeWaypoints) {
        OsrmPolylineCodec.cacheKey(routeWaypoints)
    }

    var roadRoute by remember(routeCacheKey) {
        mutableStateOf(
            if (routeWaypoints.size >= 2) OsrmRouteProvider.fallbackFor(routeWaypoints) else RoadRoute(emptyList()),
        )
    }

    LaunchedEffect(routeCacheKey, isResumed, inspectionMode) {
        if (routeWaypoints.size < 2) return@LaunchedEffect
        val fallback = OsrmRouteProvider.fallbackFor(routeWaypoints)
        onActiveRouteChanged?.invoke(fallback)
        if (inspectionMode || !isResumed) return@LaunchedEffect
        val resolved = OsrmRouteProvider.routeWithActiveLeg(routeWaypoints)
        roadRoute = resolved.fullRoute
        onActiveRouteChanged?.invoke(resolved.activeLeg)
    }

    val boundPoints = remember(safeKitchen, safeRider, safeStops, compactCorridor, highlightKitchenToFirst) {
        buildList {
            add(safeKitchen)
            if (!compactCorridor && safeRider != null) add(safeRider)
            if (compactCorridor || !highlightKitchenToFirst || safeRider == null) {
                safeStops.forEach { add(it.second) }
            }
        }
    }

    PlatformMapCanvas(
        modifier = modifier,
        online = online,
        kitchen = safeKitchen,
        rider = safeRider,
        stops = safeStops,
        boundPoints = boundPoints,
        route = roadRoute,
        pickupChance = pickupChance,
        showRadarOnRider = showRadarOnRider,
        compactCorridor = compactCorridor,
        interactive = interactive,
        dimWhenOffline = dimWhenOffline,
        recenterAlignment = recenterAlignment,
        recenterPadding = recenterPadding,
        onRecenter = onRecenter,
    )
}
