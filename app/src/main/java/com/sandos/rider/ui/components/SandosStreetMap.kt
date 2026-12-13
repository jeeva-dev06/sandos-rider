package com.sandos.rider.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.TwoWheeler
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.sandos.rider.data.api.BagColorTag
import com.sandos.rider.data.api.GeoPoint
import com.sandos.rider.data.api.PickupChance
import com.sandos.rider.data.map.OsrmRouteProvider
import com.sandos.rider.data.map.SandosMapTileLoader
import com.sandos.rider.domain.MapCamera
import com.sandos.rider.domain.MapGeoMath
import com.sandos.rider.domain.OsrmPolylineCodec
import com.sandos.rider.domain.RoadRoute
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.theme.SandosTheme
import kotlin.math.roundToInt

/**
 * Interactive real street map backed by keyless OpenStreetMap raster tiles via Coil + OkHttp
 * (using an inverted warm-obsidian [ColorFilter.colorMatrix] for Midnight Cockpit mode and natural
 * daylight tiles for Chennai Noon), with exact Web-Mercator tile projection, OSRM road-following
 * polylines, safe Chennai coordinate guards, pinch/pan zoom, 1-tap Recenter, and lifecycle cleanup.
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
) {
    val c = SandosTheme.colors
    val context = LocalContext.current
    val density = LocalDensity.current
    val inspectionMode = LocalInspectionMode.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val tileLoader = remember(context) {
        if (inspectionMode) null else SandosMapTileLoader.getOrCreate(context)
    }

    var isResumed by remember { mutableStateOf(true) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isResumed = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> isResumed = false
                Lifecycle.Event.ON_DESTROY -> SandosMapTileLoader.trimMemory()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val transition = rememberInfiniteTransition(label = "streetMap")
    val pulsePhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
        label = "mapPulse",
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

    // Build ordered driving waypoints for OSRM route lookup.
    val routeWaypoints = remember(safeKitchen, safeRider, safeStops, compactCorridor, highlightKitchenToFirst) {
        if (safeStops.isEmpty()) {
            emptyList()
        } else if (compactCorridor) {
            listOf(safeKitchen) + safeStops.map { it.second }
        } else if (highlightKitchenToFirst) {
            val activeStops = safeStops.filter { !it.first.isDelivered }
            val nextDrops = activeStops.ifEmpty { safeStops }.take(1).map { it.second }
            listOfNotNull(safeRider, safeKitchen) + nextDrops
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
        if (inspectionMode || !isResumed || routeWaypoints.size < 2) return@LaunchedEffect
        val fetched = OsrmRouteProvider.routeFor(routeWaypoints)
        roadRoute = fetched
    }

    val boundPoints = remember(safeKitchen, safeRider, safeStops, compactCorridor) {
        buildList {
            add(safeKitchen)
            if (!compactCorridor && safeRider != null) add(safeRider)
            safeStops.forEach { add(it.second) }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .background(c.mapCanvas)
            .clipToBounds(),
    ) {
        val wPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val hPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        val fittedCamera = remember(boundPoints, wPx, hPx, compactCorridor, online) {
            MapGeoMath.fitBoundsCamera(
                points = boundPoints,
                viewportWidthPx = wPx,
                viewportHeightPx = hPx,
                paddingFraction = if (compactCorridor) 0.25f else 0.22f,
                fallbackZoom = if (compactCorridor) 14.2 else if (online) 14.8 else 14.3,
            )
        }

        var userCamera by remember(safeStops.map { it.first.id }, highlightKitchenToFirst) {
            mutableStateOf<MapCamera?>(null)
        }
        val activeCamera = userCamera ?: fittedCamera

        val gestureModifier = if (interactive) {
            Modifier.pointerInput(fittedCamera) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val current = userCamera ?: fittedCamera
                    userCamera = MapGeoMath.panAndZoomCamera(
                        camera = current,
                        dragX = pan.x,
                        dragY = pan.y,
                        zoomFactor = zoom,
                    )
                }
            }
        } else {
            Modifier
        }

        Box(modifier = Modifier.fillMaxSize().then(gestureModifier)) {
            // 1. Subtle vector grid fallback underneath tiles (never shows a blank void offline)
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(c.mapCanvas)
                val step = 34.dp.toPx()
                val gridColor = c.hairline.copy(alpha = if (c.isDark) 0.25f else 0.42f)
                var gx = 0f
                while (gx < size.width) {
                    drawLine(gridColor, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 0.7.dp.toPx())
                    gx += step
                }
                var gy = 0f
                while (gy < size.height) {
                    drawLine(gridColor, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 0.7.dp.toPx())
                    gy += step
                }
            }

            // 2. Real Slippy Web-Mercator Street Tiles (keyless OSM; Midnight Cockpit dark matrix in dark mode)
            if (!inspectionMode && tileLoader != null) {
                val darkTileFilter = remember {
                    ColorFilter.colorMatrix(ColorMatrix(MapGeoMath.midnightCockpitColorMatrix()))
                }
                val visibleTiles = remember(activeCamera, wPx, hPx) {
                    MapGeoMath.visibleTiles(activeCamera, wPx, hPx)
                }
                visibleTiles.forEach { tile ->
                    val tileUrl = MapGeoMath.tileUrl(
                        zoom = tile.zoom,
                        x = tile.x,
                        y = tile.y,
                    )
                    val cacheKey = MapGeoMath.tileCacheKey(
                        zoom = tile.zoom,
                        x = tile.x,
                        y = tile.y,
                    )
                    val tileDp = with(density) { tile.sizePx.toDp() }
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(tileUrl)
                            .memoryCacheKey(cacheKey)
                            .diskCacheKey(cacheKey)
                            .diskCachePolicy(CachePolicy.ENABLED)
                            .memoryCachePolicy(CachePolicy.ENABLED)
                            .build(),
                        imageLoader = tileLoader,
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        colorFilter = if (c.isDark) darkTileFilter else null,
                        alpha = if (c.isDark) 0.96f else 1.0f,
                        modifier = Modifier
                            .offset { IntOffset(tile.leftPx.roundToInt(), tile.topPx.roundToInt()) }
                            .size(tileDp),
                    )
                }
            }

            // 3. Road-Following Polyline & Animated Telemetry Halos
            val heatColor = when (pickupChance) {
                PickupChance.HIGH -> c.emerald
                PickupChance.MEDIUM -> c.amber
                PickupChance.LOW -> c.ember
            }
            Canvas(modifier = Modifier.fillMaxSize()) {
                val polyPoints = roadRoute.points
                if (polyPoints.size >= 2) {
                    val focusedColor = safeStops.firstOrNull { it.first.isFocused }?.first?.let { stop ->
                        when {
                            stop.isDelivered -> c.emerald
                            stop.bagColor == BagColorTag.TEAL -> c.bagTeal
                            stop.bagColor == BagColorTag.ORANGE -> c.bagOrange
                            else -> c.ember
                        }
                    } ?: c.ember

                    val routePath = Path()
                    polyPoints.forEachIndexed { idx, pt ->
                        val (sx, sy) = MapGeoMath.projectPoint(pt, activeCamera, wPx, hPx)
                        if (idx == 0) routePath.moveTo(sx, sy) else routePath.lineTo(sx, sy)
                    }

                    // Soft glow casing under route
                    drawPath(
                        path = routePath,
                        color = focusedColor.copy(alpha = 0.28f),
                        style = Stroke(
                            width = 9.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                    val pathEffect = if (roadRoute.isRoadSnapped) {
                        null
                    } else {
                        PathEffect.dashPathEffect(floatArrayOf(14f, 10f), phase = -pulsePhase * 48f)
                    }
                    drawPath(
                        path = routePath,
                        color = focusedColor,
                        style = Stroke(
                            width = 4.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                            pathEffect = pathEffect,
                        ),
                    )
                }

                // Pulsing Kitchen Grill Heat Ring around store anchor
                val (kx, ky) = MapGeoMath.projectPoint(safeKitchen, activeCamera, wPx, hPx)
                val kitchenCenter = Offset(kx, ky)
                val maxHeat = (if (compactCorridor) 24.dp else 40.dp).toPx()
                repeat(2) { idx ->
                    val p = (pulsePhase + idx * 0.5f) % 1f
                    drawCircle(
                        color = heatColor.copy(alpha = (1f - p) * 0.50f),
                        radius = 12.dp.toPx() + p * (maxHeat - 12.dp.toPx()),
                        center = kitchenCenter,
                        style = Stroke(width = 1.8.dp.toPx()),
                    )
                }

                // Live GPS Radar Ring on rider puck
                if (!compactCorridor && safeRider != null && online && showRadarOnRider) {
                    val (rx, ry) = MapGeoMath.projectPoint(safeRider, activeCamera, wPx, hPx)
                    val riderCenter = Offset(rx, ry)
                    val maxRadar = 46.dp.toPx()
                    repeat(2) { idx ->
                        val p = (pulsePhase + idx * 0.5f) % 1f
                        drawCircle(
                            color = c.ember.copy(alpha = (1f - p) * 0.45f),
                            radius = 12.dp.toPx() + p * (maxRadar - 12.dp.toPx()),
                            center = riderCenter,
                            style = Stroke(width = 1.8.dp.toPx()),
                        )
                    }
                }

                if (dimWhenOffline && !online) {
                    drawRect(c.canvas.copy(alpha = 0.36f))
                }
            }

            // 4. Crisp Exact-Coordinate Marker Badges
            // Store Pickup Marker (Ember)
            ProjectedPin(
                point = safeKitchen,
                camera = activeCamera,
                viewportWidthPx = wPx,
                viewportHeightPx = hPx,
                size = if (compactCorridor) 26.dp else 30.dp,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(c.ember)
                        .border(2.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Storefront,
                        contentDescription = "Sandos Pickup",
                        tint = Color.White,
                        modifier = Modifier.size(if (compactCorridor) 14.dp else 16.dp),
                    )
                }
            }

            // Customer Dropoff Markers (Emerald / Bag Identity Color)
            safeStops.forEachIndexed { idx, (stop, stopPt) ->
                val pinBg = when {
                    stop.isDelivered -> c.emerald
                    stop.bagColor == BagColorTag.TEAL -> c.bagTeal
                    stop.bagColor == BagColorTag.ORANGE -> c.bagOrange
                    else -> c.emerald
                }
                val pinSize = if (compactCorridor) 24.dp else 28.dp
                ProjectedPin(
                    point = stopPt,
                    camera = activeCamera,
                    viewportWidthPx = wPx,
                    viewportHeightPx = hPx,
                    size = pinSize,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .background(pinBg)
                            .border(2.dp, Color.White, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (safeStops.size > 1) {
                            Text(
                                text = "${idx + 1}",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Home,
                                contentDescription = stop.area,
                                tint = Color.White,
                                modifier = Modifier.size(if (compactCorridor) 13.dp else 15.dp),
                            )
                        }
                    }
                }
            }

            // Live Rider GPS Marker (when live GPS coordinate is available)
            if (!compactCorridor && safeRider != null) {
                ProjectedPin(
                    point = safeRider,
                    camera = activeCamera,
                    viewportWidthPx = wPx,
                    viewportHeightPx = hPx,
                    size = 32.dp,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .background(c.card)
                            .border(2.5.dp, if (online) c.ember else c.textMuted, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.TwoWheeler,
                            contentDescription = "Rider",
                            tint = if (online) c.ember else c.textMuted,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            // 5. Always-accessible 1-Tap Recenter control (expands with label after manual pan/zoom)
            if (interactive) {
                Surface(
                    onClick = {
                        userCamera = null
                        onRecenter?.invoke()
                    },
                    shape = RiderPillShape,
                    color = c.card.copy(alpha = 0.95f),
                    border = BorderStroke(1.dp, if (userCamera != null) c.ember.copy(alpha = 0.65f) else c.hairline),
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .align(recenterAlignment)
                        .padding(recenterPadding),
                ) {
                    Row(
                        modifier = Modifier.padding(
                            horizontal = if (userCamera != null) 11.dp else 9.dp,
                            vertical = 8.dp,
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MyLocation,
                            contentDescription = tr(S.MAP_RECENTER),
                            tint = c.ember,
                            modifier = Modifier.size(16.dp),
                        )
                        AnimatedVisibility(
                            visible = userCamera != null,
                            enter = fadeIn(),
                            exit = fadeOut(),
                        ) {
                            Text(
                                text = tr(S.MAP_RECENTER),
                                style = MaterialTheme.typography.labelMedium,
                                color = c.textPrimary,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BoxScope.ProjectedPin(
    point: GeoPoint,
    camera: MapCamera,
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    size: Dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val density = LocalDensity.current
    val halfPx = with(density) { size.toPx() / 2f }
    val (px, py) = MapGeoMath.projectPoint(point, camera, viewportWidthPx, viewportHeightPx)
    if (px < -halfPx * 3f || px > viewportWidthPx + halfPx * 3f || py < -halfPx * 3f || py > viewportHeightPx + halfPx * 3f) {
        return
    }
    Box(
        modifier = Modifier
            .offset { IntOffset((px - halfPx).roundToInt(), (py - halfPx).roundToInt()) }
            .size(size),
        contentAlignment = Alignment.Center,
        content = content,
    )
}
