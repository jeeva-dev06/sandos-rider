package com.sandos.rider.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.sandos.rider.ui.theme.SandosTheme

val RiderCardShape = RoundedCornerShape(20.dp)
val RiderPillShape = RoundedCornerShape(999.dp)

/** Soft elevation shadow in Chennai Noon daylight; crisp 1dp hairlines carry separation in Midnight Cockpit. */
@Composable
fun Modifier.softShadow(elevation: Dp, shape: Shape = RiderCardShape): Modifier {
    val c = SandosTheme.colors
    return if (c.isDark) this else shadow(elevation, shape, clip = false, ambientColor = c.shadow, spotColor = c.shadow)
}

/** Primary Sandos Rider card: tonal elevation + 1dp hairline + warm light-mode depth. */
@Composable
fun SandosSurfaceCard(
    modifier: Modifier = Modifier,
    color: Color = SandosTheme.colors.card,
    borderColor: Color = SandosTheme.colors.hairline,
    shape: Shape = RiderCardShape,
    padding: Dp = 16.dp,
    elevation: Dp = 2.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .softShadow(elevation, shape),
        shape = shape,
        color = color,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(
            modifier = Modifier
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(padding),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

/** Signature Sandos Ember gradient CTA with neutral slate disabled surface (never muddy brown). */
@Composable
fun EmberGradientButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    icon: ImageVector? = null,
    overrideColor: Color? = null,
    height: Dp = 56.dp,
) {
    val c = SandosTheme.colors
    val shape = RoundedCornerShape(16.dp)
    val fill = when {
        !enabled -> Brush.linearGradient(listOf(c.disabledSurface, c.disabledSurface))
        overrideColor != null -> Brush.linearGradient(listOf(overrideColor, overrideColor))
        else -> c.emberGradient
    }
    val tint = if (enabled) c.onEmber else c.disabledContent
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = height)
            .then(if (enabled) Modifier.softShadow(6.dp, shape) else Modifier)
            .clip(shape)
            .background(fill)
            .then(
                if (!enabled) Modifier.border(1.dp, c.hairline, shape) else Modifier,
            )
            .clickable(enabled = enabled && !loading, role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                color = tint,
                strokeWidth = 2.5.dp,
            )
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (icon != null) {
                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
                }
                Text(
                    text = text,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = tint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Spring-animated sliding segmented pill track matching SandosCustomer's segmented control craft. */
@Composable
fun <T> SlidingSegmentedPill(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    icons: List<ImageVector>? = null,
    height: Dp = 46.dp,
    accentSelected: Boolean = false,
) {
    if (options.isEmpty()) return
    val c = SandosTheme.colors
    val density = LocalDensity.current
    val index = options.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    val trackShape = RoundedCornerShape(14.dp)
    val thumbShape = RoundedCornerShape(11.dp)
    var trackWidthPx by remember { mutableIntStateOf(0) }
    val padPx = with(density) { 3.dp.roundToPx() }
    val innerWidthPx = (trackWidthPx - padPx * 2).coerceAtLeast(0)
    val segmentPx = innerWidthPx / options.size
    val segmentDp = with(density) { segmentPx.toDp() }
    val animatedOffset by animateIntOffsetAsState(
        targetValue = IntOffset(segmentPx * index, 0),
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 520f),
        label = "segmentSlide",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(trackShape)
            .background(c.cardSunken)
            .border(1.dp, c.hairline, trackShape)
            .onSizeChanged { trackWidthPx = it.width }
            .padding(3.dp),
    ) {
        if (segmentPx > 0) {
            Box(
                modifier = Modifier
                    .offset { animatedOffset }
                    .width(segmentDp)
                    .fillMaxHeight()
                    .softShadow(2.dp, thumbShape)
                    .clip(thumbShape)
                    .background(if (accentSelected) c.ember else c.cardElevated),
            )
        }
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { i, (value, label) ->
                val isSelected = i == index
                val textTint by animateColorAsState(
                    targetValue = when {
                        isSelected && accentSelected -> c.onEmber
                        isSelected -> c.textPrimary
                        else -> c.textMuted
                    },
                    label = "segTextTint",
                )
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(thumbShape)
                        .selectable(selected = isSelected, role = Role.Tab) { onSelect(value) },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    icons?.getOrNull(i)?.let { icon ->
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = when {
                                isSelected && accentSelected -> c.onEmber
                                isSelected -> c.ember
                                else -> c.textMuted
                            },
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                        ),
                        color = textTint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Breathing status dot for Live Kitchen Pulse, Online duty, and active alerts. */
@Composable
fun BreathingStatusDot(
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 8.dp,
    pulse: Boolean = true,
) {
    val transition = rememberInfiniteTransition(label = "breathingDot")
    val alpha by if (pulse) {
        transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(1000, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "dotAlpha",
        )
    } else {
        transition.animateFloat(1f, 1f, infiniteRepeatable(tween(1000)), label = "staticDot")
    }
    Box(
        modifier = modifier.size(size + 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (pulse) {
            Box(
                Modifier
                    .size(size + 6.dp)
                    .alpha(alpha * 0.35f)
                    .clip(CircleShape)
                    .background(color),
            )
        }
        Box(
            Modifier
                .size(size)
                .clip(CircleShape)
                .background(color),
        )
    }
}

/** Compact metric pill with crisp tabular numbers. */
@Composable
fun IntelligencePill(
    text: String,
    tint: Color,
    background: Color,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    borderColor: Color? = null,
    numeric: Boolean = true,
) {
    Row(
        modifier = modifier
            .clip(RiderPillShape)
            .background(background)
            .then(
                if (borderColor != null) Modifier.border(1.dp, borderColor, RiderPillShape) else Modifier,
            )
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(13.dp))
        }
        Text(
            text = text,
            style = if (numeric) SandosTheme.numeric.micro else MaterialTheme.typography.labelMedium,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
