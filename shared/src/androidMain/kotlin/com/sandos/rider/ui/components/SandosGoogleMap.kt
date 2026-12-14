package com.sandos.rider.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.google.android.gms.maps.CameraUpdate
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMapOptions
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.Dash
import com.google.android.gms.maps.model.Gap
import com.google.android.gms.maps.model.JointType
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.android.gms.maps.model.RoundCap
import com.google.maps.android.compose.CameraMoveStartedReason
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.MarkerComposable
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import com.sandos.rider.PlatformConfig
import com.sandos.rider.domain.SandosMapStyles
import com.sandos.rider.data.api.GeoPoint
import com.sandos.rider.domain.MapGeoMath
import com.sandos.rider.domain.OsrmPolylineCodec
import com.sandos.rider.domain.NavBearing
import com.sandos.rider.domain.RoadRoute
import com.sandos.rider.domain.RouteProgress
import com.sandos.rider.ui.theme.SandosTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** Native Google Maps is used only when a key was injected at build time (never committed). */
object GoogleMapsSupport {
    val isEnabled: Boolean get() = PlatformConfig.googleMapsEnabled
}

private fun GeoPoint.toLatLng(): LatLng = LatLng(lat, lng)

/** Camera update fitting every valid point, or a fixed zoom on a single point. */
private fun fitUpdate(points: List<GeoPoint>, paddingPx: Int, singleZoom: Float): CameraUpdate {
    val valid = OsrmPolylineCodec.fallbackRoute(points)
    if (valid.size < 2) return CameraUpdateFactory.newLatLngZoom(valid.first().toLatLng(), singleZoom)
    val builder = LatLngBounds.builder()
    valid.forEach { builder.include(it.toLatLng()) }
    return CameraUpdateFactory.newLatLngBounds(builder.build(), paddingPx)
}

/** Follow-camera move: the rider plus the road ahead, or a close street zoom for the last few hundred metres. */
private fun followUpdate(rider: GeoPoint, ahead: List<GeoPoint>, paddingPx: Int): CameraUpdate {
    val pts = ArrayList<GeoPoint>(ahead.size + 1).apply {
        add(rider)
        ahead.forEach { if (MapGeoMath.isValidPoint(it)) add(it) }
    }
    val minLat = pts.minOf { it.lat }
    val maxLat = pts.maxOf { it.lat }
    val minLng = pts.minOf { it.lng }
    val maxLng = pts.maxOf { it.lng }
    val diag = NavBearing.distanceMeters(GeoPoint(minLat, minLng), GeoPoint(maxLat, maxLng))
    if (pts.size < 2 || diag < 260.0) return CameraUpdateFactory.newLatLngZoom(rider.toLatLng(), 17f)
    val bounds = LatLngBounds(LatLng(minLat, minLng), LatLng(maxLat, maxLng))
    return CameraUpdateFactory.newLatLngBounds(bounds, paddingPx)
}

/**
 * Native Google Maps renderer behind [SandosStreetMap]: Midnight Cockpit (dark) / Chennai Noon (light) styles,
 * store Ember hub, customer drop pins, live rider puck, the backend-routed polyline, auto-fit bounds and a
 * 1-tap Recenter. Compact corridor maps (offer sheet) use lite mode with every gesture off.
 */
@Composable
internal fun SandosGoogleMap(
    modifier: Modifier,
    online: Boolean,
    kitchen: GeoPoint,
    rider: GeoPoint?,
    stops: List<Pair<TacticalStopMarker, GeoPoint>>,
    boundPoints: List<GeoPoint>,
    route: RoadRoute,
    compactCorridor: Boolean,
    interactive: Boolean,
    dimWhenOffline: Boolean,
    recenterAlignment: Alignment,
    recenterPadding: PaddingValues,
    onRecenter: (() -> Unit)?,
    riderBearing: Float? = null,
    progress: RouteProgress? = null,
    followRider: Boolean = false,
) {
    val c = SandosTheme.colors
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val liteMode = compactCorridor && !interactive
    val singleZoom = if (compactCorridor) 14.2f else if (online) 14.8f else 14.3f

    val mapStyle = remember(c.isDark) {
        runCatching { MapStyleOptions(SandosMapStyles.forTheme(c.isDark)) }.getOrNull()
    }
    val cameraState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(kitchen.toLatLng(), singleZoom)
    }
    var mapLoaded by remember { mutableStateOf(false) }
    var userMoved by remember { mutableStateOf(false) }
    val paddingPx = with(density) { (if (compactCorridor) 26.dp else 56.dp).roundToPx() }
    val boundsKey = remember(boundPoints) { OsrmPolylineCodec.cacheKey(boundPoints) }

    // A pan / pinch by the rider stops auto-fit until Recenter is tapped.
    LaunchedEffect(cameraState.isMoving, cameraState.cameraMoveStartedReason) {
        if (interactive && cameraState.isMoving && cameraState.cameraMoveStartedReason == CameraMoveStartedReason.GESTURE) {
            userMoved = true
        }
    }
    LaunchedEffect(boundsKey, mapLoaded) {
        if (!mapLoaded || userMoved) return@LaunchedEffect
        runCatching { cameraState.move(fitUpdate(boundPoints, paddingPx, singleZoom)) }
    }

    // Smart follow-camera: glide after the rider (keeping the road ahead visible) until a pan / pinch.
    val latestRider by rememberUpdatedState(rider)
    val latestAhead by rememberUpdatedState(progress?.remaining)
    LaunchedEffect(followRider, userMoved, mapLoaded) {
        if (!followRider || userMoved || !mapLoaded) return@LaunchedEffect
        while (true) {
            val r = latestRider
            if (r != null) {
                try {
                    cameraState.animate(followUpdate(r, latestAhead.orEmpty(), paddingPx), 900)
                } catch (e: CancellationException) {
                    ensureActive()
                } catch (_: Exception) {
                    // Map not laid out yet; try again on the next beat.
                }
            }
            delay(1_400)
        }
    }

    val kitchenState = remember { MarkerState(kitchen.toLatLng()) }
    val riderState = remember { MarkerState((rider ?: kitchen).toLatLng()) }
    SideEffect {
        kitchenState.position = kitchen.toLatLng()
        if (rider != null) riderState.position = rider.toLatLng()
    }

    val routeLatLngs = remember(route, progress?.remaining) {
        (progress?.remaining ?: route.points).filter { MapGeoMath.isValidPoint(it) }.map { it.toLatLng() }
    }
    val trailLatLngs = remember(progress?.consumed) {
        progress?.consumed.orEmpty().filter { MapGeoMath.isValidPoint(it) }.map { it.toLatLng() }
    }
    // Live tracking paints the road ahead in Sandos Ember (#FF5722); the travelled trail is dimmed.
    val lineColor = if (progress != null) c.ember else routeColor(stops.map { it.first }, c)
    val trailWidth = with(density) { 3.dp.toPx() }
    val glowWidth = with(density) { 9.dp.toPx() }
    val lineWidth = with(density) { 4.dp.toPx() }
    val dash = with(density) { 10.dp.toPx() }
    val gap = with(density) { 7.dp.toPx() }

    Box(modifier = modifier.background(c.mapCanvas).clipToBounds()) {
        GoogleMap(
            modifier = Modifier.fillMaxSize(),
            cameraPositionState = cameraState,
            contentDescription = "Delivery route map",
            googleMapOptionsFactory = { GoogleMapOptions().liteMode(liteMode).mapToolbarEnabled(false) },
            properties = MapProperties(
                mapStyleOptions = mapStyle,
                isBuildingEnabled = false,
                isIndoorEnabled = false,
                isMyLocationEnabled = false,
                isTrafficEnabled = false,
                minZoomPreference = 9f,
                maxZoomPreference = 19.5f,
            ),
            uiSettings = MapUiSettings(
                compassEnabled = false,
                indoorLevelPickerEnabled = false,
                mapToolbarEnabled = false,
                myLocationButtonEnabled = false,
                rotationGesturesEnabled = false,
                scrollGesturesEnabled = interactive,
                scrollGesturesEnabledDuringRotateOrZoom = interactive,
                tiltGesturesEnabled = false,
                zoomControlsEnabled = false,
                zoomGesturesEnabled = interactive,
            ),
            // A click listener keeps lite-mode taps from opening the Google Maps app.
            onMapClick = { },
            onMapLoaded = { mapLoaded = true },
        ) {
            if (trailLatLngs.size >= 2) {
                Polyline(
                    points = trailLatLngs,
                    color = c.textMuted.copy(alpha = 0.5f),
                    width = trailWidth,
                    jointType = JointType.ROUND,
                    startCap = RoundCap(),
                    endCap = RoundCap(),
                    zIndex = 0.5f,
                )
            }
            if (routeLatLngs.size >= 2) {
                Polyline(
                    points = routeLatLngs,
                    color = lineColor.copy(alpha = 0.28f),
                    width = glowWidth,
                    jointType = JointType.ROUND,
                    startCap = RoundCap(),
                    endCap = RoundCap(),
                    zIndex = 1f,
                )
                Polyline(
                    points = routeLatLngs,
                    color = lineColor,
                    width = lineWidth,
                    jointType = JointType.ROUND,
                    startCap = RoundCap(),
                    endCap = RoundCap(),
                    pattern = if (route.isRoadSnapped) null else listOf(Dash(dash), Gap(gap)),
                    zIndex = 2f,
                )
            }

            MarkerComposable(
                compactCorridor, c.isDark,
                state = kitchenState,
                title = "Sandos",
                anchor = Offset(0.5f, 0.5f),
                zIndex = 3f,
            ) {
                KitchenPinBadge(size = if (compactCorridor) 26.dp else 30.dp, compact = compactCorridor)
            }

            stops.forEachIndexed { idx, (stop, point) ->
                key(stop.id) {
                    val fill = stopPinColor(stop, c)
                    val number = if (stops.size > 1) idx + 1 else null
                    val stopState = remember { MarkerState(point.toLatLng()) }
                    SideEffect { stopState.position = point.toLatLng() }
                    MarkerComposable(
                        stop.id, fill, number ?: 0, compactCorridor,
                        state = stopState,
                        title = stop.area,
                        anchor = Offset(0.5f, 0.5f),
                        zIndex = 4f,
                    ) {
                        StopPinBadge(
                            size = if (compactCorridor) 24.dp else 28.dp,
                            fill = fill,
                            number = number,
                            area = stop.area,
                            compact = compactCorridor,
                        )
                    }
                }
            }

            if (!compactCorridor && rider != null) {
                val heading = riderBearing != null
                MarkerComposable(
                    online, c.isDark, heading,
                    state = riderState,
                    anchor = Offset(0.5f, 0.5f),
                    flat = heading,
                    rotation = riderBearing ?: 0f,
                    zIndex = 5f,
                ) {
                    RiderPinBadge(online = online, heading = heading)
                }
            }
        }

        if (dimWhenOffline && !online) {
            Box(Modifier.matchParentSize().background(c.canvas.copy(alpha = 0.36f)))
        }

        if (interactive) {
            MapRecenterPill(
                expanded = userMoved,
                onClick = {
                    userMoved = false
                    if (mapLoaded && !followRider) {
                        scope.launch {
                            runCatching { cameraState.animate(fitUpdate(boundPoints, paddingPx, singleZoom), 600) }
                        }
                    }
                    onRecenter?.invoke()
                },
                modifier = Modifier
                    .align(recenterAlignment)
                    .padding(recenterPadding),
            )
        }
    }
}
