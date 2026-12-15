package com.sandos.rider.ui.components

import com.sandos.rider.BrandConfig
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import com.sandos.rider.OnLifecycleStartStopEffect
import com.sandos.rider.PlatformClock
import com.sandos.rider.PlatformMapCanvas
import com.sandos.rider.data.api.GeoPoint
import com.sandos.rider.data.api.PickupChance
import com.sandos.rider.data.map.OsrmRouteProvider
import com.sandos.rider.domain.MapGeoMath
import com.sandos.rider.domain.NavBearing
import com.sandos.rider.domain.OsrmPolylineCodec
import com.sandos.rider.domain.RiderMotionInterpolator
import com.sandos.rider.domain.RiderPose
import com.sandos.rider.domain.RoadRoute
import com.sandos.rider.domain.RouteProgress
import com.sandos.rider.domain.RouteProgressSlicer

/** Rider further than this from the road for a while gets a fresh route from where they are. */
private const val REROUTE_OFF_ROUTE_METERS = 80.0
private const val REROUTE_MIN_INTERVAL_MS = 20_000L
/** Re-slice the road whenever the gliding marker has moved this far since the last slice. */
private const val RESLICE_METERS = 3.0

/**
 * Shared cross-platform street map:
 * - Resolves the active road route once in commonMain via [OsrmRouteProvider.routeWithActiveLeg]
 *   (backend `/api/v1/maps/route` -> OSRM -> direct fallback), keeping the displayed polyline
 *   and [onActiveRouteChanged] HUD metrics 100% synchronized.
 * - [liveTracking] (Active Delivery): the route is fetched once per leg from where the rider is when the
 *   leg starts (re-fetched only if they leave the road), the rider marker glides between fixes and turns
 *   with the road, the road is split into travelled trail and Ember road ahead ([RouteProgressSlicer]),
 *   and the camera follows the rider until they pan / zoom (Recenter resumes).
 * - [simulatedRoute]: while the dev route simulator drives, its exact road is the route shown.
 * - Delegates rendering to [PlatformMapCanvas] (Google Maps / OSM on Android, Google Maps iOS SDK / MKMapView on iOS).
 */
@Composable
fun SandosStreetMap(
    modifier: Modifier = Modifier,
    online: Boolean = true,
    kitchenLat: Double = BrandConfig.FALLBACK_KITCHEN_LAT,
    kitchenLng: Double = BrandConfig.FALLBACK_KITCHEN_LNG,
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
    liveTracking: Boolean = false,
    simulatedRoute: RoadRoute? = null,
    onLiveProgress: ((RouteProgress?, RoadRoute) -> Unit)? = null,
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
    val live = liveTracking && !compactCorridor
    val simRoute = simulatedRoute?.takeIf { live && it.points.size >= 2 }

    // Live tracking: one route per leg, anchored where the rider was when the leg started.
    val liveTarget = remember(safeKitchen, safeStops, highlightKitchenToFirst) {
        if (highlightKitchenToFirst) {
            safeKitchen
        } else {
            safeStops.firstOrNull { it.first.isFocused }?.second
                ?: safeStops.firstOrNull { !it.first.isDelivered }?.second
                ?: safeStops.firstOrNull()?.second
        }
    }
    var liveAnchor by remember(liveTarget, highlightKitchenToFirst) { mutableStateOf<GeoPoint?>(null) }
    var lastRerouteAtMs by remember(liveTarget) { mutableStateOf(0L) }
    // Until the anchor is pinned (next frame) the first fix of the leg stands in for it.
    val anchor = liveAnchor ?: safeRider
    LaunchedEffect(live, liveTarget, safeRider != null) {
        if (live && liveAnchor == null && safeRider != null) liveAnchor = safeRider
    }

    // Active route waypoints:
    // - compactCorridor (Offer sheet): Kitchen -> Stop 1 -> Stop 2
    // - live tracking: (leg-start Rider ?: Kitchen) -> leg target (kitchen while heading there, else focused drop)
    // - highlightKitchenToFirst (Heading to Kitchen): Rider -> Kitchen when live rider GPS exists
    // - En Route (PICKED_UP / ARRIVED): (Rider ?: Kitchen) -> focused Drop
    val routeWaypoints = remember(safeKitchen, safeRider, safeStops, compactCorridor, highlightKitchenToFirst, live, anchor, liveTarget) {
        if (safeStops.isEmpty()) {
            emptyList()
        } else if (compactCorridor) {
            listOf(safeKitchen) + safeStops.map { it.second }
        } else if (live && liveTarget != null && (anchor != null || !highlightKitchenToFirst)) {
            listOf(anchor ?: safeKitchen, liveTarget)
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

    var fetchedRoute by remember(routeCacheKey) {
        mutableStateOf(
            if (routeWaypoints.size >= 2) OsrmRouteProvider.fallbackFor(routeWaypoints) else RoadRoute(emptyList()),
        )
    }
    var activeLegRoute by remember(routeCacheKey) { mutableStateOf<RoadRoute?>(null) }

    LaunchedEffect(routeCacheKey, isResumed, inspectionMode, simRoute != null) {
        if (routeWaypoints.size < 2 || simRoute != null) return@LaunchedEffect
        val fallback = OsrmRouteProvider.fallbackFor(routeWaypoints)
        onActiveRouteChanged?.invoke(fallback)
        if (inspectionMode || !isResumed) return@LaunchedEffect
        val resolved = OsrmRouteProvider.routeWithActiveLeg(routeWaypoints)
        fetchedRoute = resolved.fullRoute
        activeLegRoute = resolved.activeLeg
        onActiveRouteChanged?.invoke(resolved.activeLeg)
    }

    val roadRoute = simRoute ?: fetchedRoute
    // The leg the HUD measures: the simulator's road, or the routed first leg of the fetched route.
    val hudLeg = simRoute ?: activeLegRoute ?: fetchedRoute

    // ---------------------------------------------------------------- smooth marker + road progress
    val interpolator = remember { RiderMotionInterpolator() }
    val slicer = remember(roadRoute.points) { RouteProgressSlicer(roadRoute.points) }
    var pose by remember { mutableStateOf<RiderPose?>(null) }
    var progress by remember(slicer) { mutableStateOf<RouteProgress?>(null) }
    var lastSlicedAt by remember(slicer) { mutableStateOf<GeoPoint?>(null) }
    val latestOnProgress by rememberUpdatedState(onLiveProgress)
    val latestHudLeg by rememberUpdatedState(hudLeg)

    fun slice(point: GeoPoint, force: Boolean = false) {
        val prev = lastSlicedAt
        if (!force && prev != null && NavBearing.distanceMeters(prev, point) < RESLICE_METERS) return
        lastSlicedAt = point
        val next = slicer.project(point)
        progress = next
        latestOnProgress?.invoke(next, latestHudLeg)
        if (next != null && simRoute == null && next.offRouteMeters > REROUTE_OFF_ROUTE_METERS) {
            val now = PlatformClock.nowMillis()
            if (now - lastRerouteAtMs > REROUTE_MIN_INTERVAL_MS) {
                lastRerouteAtMs = now
                liveAnchor = point
            }
        }
    }

    LaunchedEffect(live, safeRider, slicer) {
        if (!live || safeRider == null) {
            interpolator.reset()
            pose = null
            progress = null
            latestOnProgress?.invoke(null, latestHudLeg)
            return@LaunchedEffect
        }
        val start = PlatformClock.nowMillis()
        if (interpolator.target?.point != safeRider) interpolator.push(safeRider, start)
        if (inspectionMode) {
            pose = interpolator.sample(Long.MAX_VALUE / 2)
            pose?.let { slice(it.point, force = true) }
            return@LaunchedEffect
        }
        slice(interpolator.sample(start)?.point ?: safeRider, force = progress == null)
        while (true) {
            val now = withFrameMillis { PlatformClock.nowMillis() }
            val sampled = interpolator.sample(now) ?: break
            pose = sampled
            slice(sampled.point)
            if (interpolator.isSettled(now)) break
        }
    }

    val markerPoint = if (live) pose?.point ?: safeRider else safeRider
    val markerBearing = if (live) pose?.bearing?.toFloat() else null

    val boundPoints = remember(safeKitchen, safeRider, safeStops, compactCorridor, highlightKitchenToFirst, live) {
        buildList {
            add(safeKitchen)
            if (!compactCorridor && safeRider != null && !live) add(safeRider)
            if (compactCorridor || !highlightKitchenToFirst || safeRider == null || live) {
                safeStops.forEach { add(it.second) }
            }
        }
    }

    PlatformMapCanvas(
        modifier = modifier,
        online = online,
        kitchen = safeKitchen,
        rider = markerPoint,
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
        riderBearing = markerBearing,
        progress = if (live) progress else null,
        followRider = live && markerPoint != null,
    )
}
