package com.sandos.rider.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sandos.rider.data.api.BagColorTag
import com.sandos.rider.data.api.PickupChance
import com.sandos.rider.ui.theme.SandosTheme
import kotlin.math.cos
import kotlin.math.sin

data class TacticalStopMarker(
    val id: String,
    val label: String,
    val area: String,
    val lat: Double,
    val lng: Double,
    val bagColor: BagColorTag? = null,
    val isFocused: Boolean = false,
    val isDelivered: Boolean = false,
)

/**
 * Pure Jetpack Compose live tactical Chennai OMR map (zero paid SDKs, renders identically online
 * and in offline Demo Mode). Draws OMR Rajiv Gandhi Salai, Buckingham Canal, verified building
 * gate pins, pulsing Kitchen Grill Heat Ring, Rider GPS puck with radar ping, and active corridor
 * route polylines.
 */
@Composable
fun TacticalOmrMapCanvas(
    modifier: Modifier = Modifier,
    online: Boolean = true,
    kitchenLat: Double = 12.9400,
    kitchenLng: Double = 80.2300,
    riderLat: Double = 12.9335,
    riderLng: Double = 80.2278,
    stops: List<TacticalStopMarker> = emptyList(),
    pickupChance: PickupChance = PickupChance.HIGH,
    showRadarOnRider: Boolean = true,
    showGatePins: Boolean = true,
    highlightKitchenToFirst: Boolean = true,
    dimWhenOffline: Boolean = false,
    compactCorridor: Boolean = false,
) {
    val c = SandosTheme.colors
    val transition = rememberInfiniteTransition(label = "tacticalMap")
    val heatPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
        label = "heatRing",
    )
    val radarPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2800, easing = LinearEasing), RepeatMode.Restart),
        label = "riderRadar",
    )
    val dashOffset by transition.animateFloat(
        initialValue = 0f,
        targetValue = 28f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart),
        label = "routeDash",
    )

    val heatColor = when (pickupChance) {
        PickupChance.HIGH -> c.emerald
        PickupChance.MEDIUM -> c.amber
        PickupChance.LOW -> c.ember
    }

    // Compute viewport bounds around kitchen, rider, and active stops so routes always frame cleanly.
    val allPoints = buildList {
        add(kitchenLat to kitchenLng)
        if (!compactCorridor) add(riderLat to riderLng)
        stops.forEach { add(it.lat to it.lng) }
    }
    val rawMinLat = allPoints.minOf { it.first }
    val rawMaxLat = allPoints.maxOf { it.first }
    val rawMinLng = allPoints.minOf { it.second }
    val rawMaxLng = allPoints.maxOf { it.second }
    val latSpan = (rawMaxLat - rawMinLat).coerceAtLeast(0.022)
    val lngSpan = (rawMaxLng - rawMinLng).coerceAtLeast(0.022)
    val minLat = rawMinLat - latSpan * 0.28
    val maxLat = rawMaxLat + latSpan * 0.28
    val minLng = rawMinLng - lngSpan * 0.25
    val maxLng = rawMaxLng + lngSpan * 0.25

    fun project(lat: Double, lng: Double, size: Size): Offset {
        val xNorm = ((lng - minLng) / (maxLng - minLng)).toFloat().coerceIn(0.06f, 0.94f)
        val yNorm = (1f - ((lat - minLat) / (maxLat - minLat)).toFloat()).coerceIn(0.10f, 0.90f)
        return Offset(xNorm * size.width, yNorm * size.height)
    }

    Box(modifier = modifier.background(c.mapCanvas)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawOmrTopography(
                canvasColor = c.mapCanvas,
                blockColor = c.mapBlock,
                waterColor = c.mapWater,
                roadPrimary = c.mapRoadPrimary,
                roadSecondary = c.mapRoadSecondary,
                gridLine = c.hairline.copy(alpha = if (c.isDark) 0.28f else 0.45f),
            )

            val kitchenPos = project(kitchenLat, kitchenLng, size)
            val riderPos = project(riderLat, riderLng, size)
            val stopPositions = stops.map { it to project(it.lat, it.lng, size) }

            // Nearby verified OMR gate pins (subtle tactical POIs when idle or scanning)
            if (showGatePins && stops.isEmpty()) {
                val landmarks = listOf(
                    12.9389 to 80.2335, // OMR Tech Park
                    12.9515 to 80.2405, // Perungudi Toll
                    12.9630 to 80.2435, // RMZ Millenia
                )
                landmarks.forEach { (lat, lng) ->
                    val pt = project(lat, lng, size)
                    drawCircle(c.emerald.copy(alpha = 0.20f), 11.dp.toPx(), pt)
                    drawCircle(c.emerald, 3.8.dp.toPx(), pt)
                    drawCircle(c.card, 1.5.dp.toPx(), pt)
                }
            }

            // Route polylines
            if (stopPositions.isNotEmpty()) {
                val activePath = Path()
                if (highlightKitchenToFirst && !compactCorridor) {
                    // Rider -> Kitchen -> Stop 1 -> Stop 2
                    drawDashedCorridorLeg(
                        from = riderPos,
                        to = kitchenPos,
                        color = c.ember,
                        phase = dashOffset,
                        strokeWidth = 3.dp.toPx(),
                    )
                }
                var prev = if (compactCorridor || highlightKitchenToFirst) kitchenPos else riderPos
                stopPositions.forEach { (stop, pos) ->
                    val legColor = when {
                        stop.isDelivered -> c.emerald.copy(alpha = 0.45f)
                        stop.bagColor == BagColorTag.TEAL -> c.bagTeal
                        stop.bagColor == BagColorTag.ORANGE -> c.bagOrange
                        else -> c.ember
                    }
                    // Soft glow under polyline
                    drawLine(
                        color = legColor.copy(alpha = 0.24f),
                        start = prev,
                        end = pos,
                        strokeWidth = 9.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    drawDashedCorridorLeg(
                        from = prev,
                        to = pos,
                        color = legColor,
                        phase = dashOffset,
                        strokeWidth = 3.5.dp.toPx(),
                    )
                    activePath.moveTo(prev.x, prev.y)
                    activePath.lineTo(pos.x, pos.y)
                    prev = pos
                }
            } else {
                // Subtle corridor arc through OMR when idle
                val northCorridor = project(kitchenLat + 0.014, kitchenLng + 0.008, size)
                val southCorridor = project(kitchenLat - 0.011, kitchenLng - 0.006, size)
                drawLine(
                    brush = Brush.linearGradient(
                        listOf(Color.Transparent, c.ember.copy(alpha = 0.30f), Color.Transparent),
                        start = southCorridor,
                        end = northCorridor,
                    ),
                    start = southCorridor,
                    end = northCorridor,
                    strokeWidth = 2.5.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }

            // Pulsing Kitchen Grill Heat Ring
            val maxHeatRadius = (if (compactCorridor) 26.dp else 44.dp).toPx()
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(heatColor.copy(alpha = 0.30f), Color.Transparent),
                    center = kitchenPos,
                    radius = maxHeatRadius * 1.15f,
                ),
                radius = maxHeatRadius * 1.15f,
                center = kitchenPos,
            )
            repeat(2) { idx ->
                val p = (heatPhase + idx * 0.5f) % 1f
                drawCircle(
                    color = heatColor.copy(alpha = (1f - p) * 0.55f),
                    radius = 12.dp.toPx() + p * (maxHeatRadius - 12.dp.toPx()),
                    center = kitchenPos,
                    style = Stroke(width = 1.8.dp.toPx()),
                )
            }
            // Kitchen hub node
            drawCircle(c.card, 12.dp.toPx(), kitchenPos)
            drawCircle(heatColor, 12.dp.toPx(), kitchenPos, style = Stroke(2.2.dp.toPx()))
            drawCircle(c.ember, 5.5.dp.toPx(), kitchenPos)

            // Stop destination markers
            stopPositions.forEach { (stop, pos) ->
                val pinColor = when {
                    stop.isDelivered -> c.emerald
                    stop.bagColor == BagColorTag.TEAL -> c.bagTeal
                    stop.bagColor == BagColorTag.ORANGE -> c.bagOrange
                    else -> c.emerald
                }
                if (stop.isFocused) {
                    drawCircle(pinColor.copy(alpha = 0.24f), 20.dp.toPx(), pos)
                }
                drawCircle(c.card, 11.dp.toPx(), pos)
                drawCircle(pinColor, 11.dp.toPx(), pos, style = Stroke(2.5.dp.toPx()))
                drawCircle(pinColor, 5.dp.toPx(), pos)
            }

            // Rider GPS Puck + centered Radar Ring (never clipped at the bottom!)
            if (!compactCorridor) {
                if (online && showRadarOnRider) {
                    val radarMax = 56.dp.toPx()
                    repeat(2) { i ->
                        val p = (radarPhase + i * 0.5f) % 1f
                        drawCircle(
                            color = c.ember.copy(alpha = (1f - p) * 0.45f),
                            radius = 14.dp.toPx() + p * (radarMax - 14.dp.toPx()),
                            center = riderPos,
                            style = Stroke(width = 1.8.dp.toPx()),
                        )
                    }
                    // Directional beam cone
                    val angleRad = -Math.PI / 3.0
                    val coneLen = 42.dp.toPx()
                    val tip = Offset(
                        riderPos.x + (cos(angleRad) * coneLen).toFloat(),
                        riderPos.y + (sin(angleRad) * coneLen).toFloat(),
                    )
                    drawLine(
                        brush = Brush.linearGradient(
                            listOf(c.ember.copy(alpha = 0.50f), Color.Transparent),
                            start = riderPos,
                            end = tip,
                        ),
                        start = riderPos,
                        end = tip,
                        strokeWidth = 14.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
                drawCircle(c.ember.copy(alpha = if (online) 0.28f else 0.12f), 16.dp.toPx(), riderPos)
                drawCircle(Color.White, 9.5.dp.toPx(), riderPos)
                drawCircle(if (online) c.ember else c.textMuted, 6.5.dp.toPx(), riderPos)
            }

            // Subtle offline dim scrim on map
            if (dimWhenOffline && !online) {
                drawRect(c.canvas.copy(alpha = 0.42f))
            }
        }
    }
}

private fun DrawScope.drawDashedCorridorLeg(
    from: Offset,
    to: Offset,
    color: Color,
    phase: Float,
    strokeWidth: Float,
) {
    val mid = Offset(
        (from.x + to.x) / 2f + (to.y - from.y) * 0.08f,
        (from.y + to.y) / 2f - (to.x - from.x) * 0.08f,
    )
    val path = Path().apply {
        moveTo(from.x, from.y)
        quadraticTo(mid.x, mid.y, to.x, to.y)
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(
            width = strokeWidth,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), phase = -phase),
        ),
    )
}

private fun DrawScope.drawOmrTopography(
    canvasColor: Color,
    blockColor: Color,
    waterColor: Color,
    roadPrimary: Color,
    roadSecondary: Color,
    gridLine: Color,
) {
    drawRect(canvasColor)

    // Subtle city blocks
    val blocks = listOf(
        Triple(0.08f, 0.14f, Size(size.width * 0.18f, size.height * 0.12f)),
        Triple(0.32f, 0.18f, Size(size.width * 0.16f, size.height * 0.11f)),
        Triple(0.62f, 0.22f, Size(size.width * 0.20f, size.height * 0.14f)),
        Triple(0.14f, 0.48f, Size(size.width * 0.19f, size.height * 0.15f)),
        Triple(0.56f, 0.56f, Size(size.width * 0.22f, size.height * 0.12f)),
        Triple(0.24f, 0.72f, Size(size.width * 0.17f, size.height * 0.11f)),
    )
    blocks.forEach { (rx, ry, bSize) ->
        drawRoundRect(
            color = blockColor,
            topLeft = Offset(size.width * rx, size.height * ry),
            size = bSize,
            cornerRadius = CornerRadius(6.dp.toPx()),
        )
    }

    // Buckingham Canal waterway band east of OMR
    val canalPath = Path().apply {
        moveTo(size.width * 0.80f, -10f)
        cubicTo(
            size.width * 0.76f, size.height * 0.35f,
            size.width * 0.84f, size.height * 0.65f,
            size.width * 0.74f, size.height + 10f,
        )
    }
    drawPath(canalPath, waterColor, style = Stroke(width = 16.dp.toPx(), cap = StrokeCap.Round))

    // Tactical grid lines
    val step = 36.dp.toPx()
    var x = 0f
    while (x < size.width) {
        drawLine(gridLine, Offset(x, 0f), Offset(x, size.height), strokeWidth = 0.7.dp.toPx())
        x += step
    }
    var y = 0f
    while (y < size.height) {
        drawLine(gridLine, Offset(0f, y), Offset(size.width, y), strokeWidth = 0.7.dp.toPx())
        y += step
    }

    // Secondary cross-streets (Thoraipakkam 200ft Radial Rd, Taramani Link Rd, Perungudi Station Rd)
    drawLine(roadSecondary, Offset(0f, size.height * 0.28f), Offset(size.width, size.height * 0.34f), 4.dp.toPx())
    drawLine(roadSecondary, Offset(0f, size.height * 0.58f), Offset(size.width, size.height * 0.52f), 4.dp.toPx())
    drawLine(roadSecondary, Offset(0f, size.height * 0.78f), Offset(size.width * 0.85f, size.height * 0.84f), 3.dp.toPx())
    drawLine(roadSecondary, Offset(size.width * 0.26f, 0f), Offset(size.width * 0.34f, size.height), 3.dp.toPx())

    // Main OMR (Rajiv Gandhi Salai) arterial corridor
    val omrPath = Path().apply {
        moveTo(size.width * 0.36f, size.height + 10f)
        cubicTo(
            size.width * 0.44f, size.height * 0.65f,
            size.width * 0.55f, size.height * 0.35f,
            size.width * 0.64f, -10f,
        )
    }
    drawPath(omrPath, roadPrimary, style = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round))
}

/** Compact floating kitchen badge placed over the map header or map bottom corner. */
@Composable
fun MapKitchenPulsePill(
    grillingCount: Int,
    chance: PickupChance,
    label: String,
    modifier: Modifier = Modifier,
) {
    val c = SandosTheme.colors
    val dotColor = when (chance) {
        PickupChance.HIGH -> c.emerald
        PickupChance.MEDIUM -> c.amber
        PickupChance.LOW -> c.ember
    }
    Row(
        modifier = modifier
            .softShadow(4.dp, RiderPillShape)
            .clip(RiderPillShape)
            .background(c.card.copy(alpha = 0.94f))
            .border(1.dp, c.hairline, RiderPillShape)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(Icons.Rounded.LocalFireDepartment, contentDescription = null, tint = c.ember, modifier = Modifier.size(15.dp))
        BreathingStatusDot(color = dotColor, size = 7.dp)
        Text(
            text = "$grillingCount · $label",
            style = MaterialTheme.typography.labelSmall,
            color = c.textPrimary,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
