package com.sandos.rider.ui.components

import com.sandos.rider.BrandConfig
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.TwoWheeler
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sandos.rider.data.api.BagColorTag
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.theme.SandosColors
import com.sandos.rider.ui.theme.SandosTheme

/** Drop pin fill: delivered → emerald, else the bag identity colour (emerald when untagged). */
internal fun stopPinColor(stop: TacticalStopMarker, c: SandosColors): Color = when {
    stop.isDelivered -> c.emerald
    stop.bagColor == BagColorTag.TEAL -> c.bagTeal
    stop.bagColor == BagColorTag.ORANGE -> c.bagOrange
    else -> c.emerald
}

/** Route colour: the focused drop's bag colour, Ember otherwise. */
internal fun routeColor(stops: List<TacticalStopMarker>, c: SandosColors): Color =
    stops.firstOrNull { it.isFocused }?.let { stop ->
        when {
            stop.isDelivered -> c.emerald
            stop.bagColor == BagColorTag.TEAL -> c.bagTeal
            stop.bagColor == BagColorTag.ORANGE -> c.bagOrange
            else -> c.ember
        }
    } ?: c.ember

/** Store pickup pin (Ember hub). */
@Composable
internal fun KitchenPinBadge(size: Dp, compact: Boolean) {
    val c = SandosTheme.colors
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(c.ember)
            .border(2.dp, Color.White, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Storefront,
            contentDescription = BrandConfig.PICKUP_PIN_LABEL,
            tint = Color.White,
            modifier = Modifier.size(if (compact) 14.dp else 16.dp),
        )
    }
}

/** Customer drop pin: a number for batches, a home glyph for a single drop. */
@Composable
internal fun StopPinBadge(size: Dp, fill: Color, number: Int?, area: String, compact: Boolean) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(fill)
            .border(2.dp, Color.White, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (number != null) {
            Text(text = "$number", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
        } else {
            Icon(
                imageVector = Icons.Rounded.Home,
                contentDescription = area,
                tint = Color.White,
                modifier = Modifier.size(if (compact) 13.dp else 15.dp),
            )
        }
    }
}

/**
 * Live GPS rider puck. With [heading] it shows a north-pointing navigation arrow that the map rotates
 * to the rider's road bearing (marker rotation on Google Maps, a rotate modifier on the OSM canvas).
 */
@Composable
internal fun RiderPinBadge(online: Boolean, size: Dp = 32.dp, heading: Boolean = false, modifier: Modifier = Modifier) {
    val c = SandosTheme.colors
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(if (heading) c.ember else c.card)
            .border(2.5.dp, if (heading) c.card else if (online) c.ember else c.textMuted, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (heading) Icons.Rounded.Navigation else Icons.Rounded.TwoWheeler,
            contentDescription = "Rider",
            tint = if (heading) c.onEmber else if (online) c.ember else c.textMuted,
            modifier = Modifier.size(if (heading) 19.dp else 18.dp),
        )
    }
}

/** 1-tap Recenter control; expands with a label once the rider has panned or zoomed. */
@Composable
internal fun MapRecenterPill(expanded: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = SandosTheme.colors
    Surface(
        onClick = onClick,
        shape = RiderPillShape,
        color = c.card.copy(alpha = 0.95f),
        border = BorderStroke(1.dp, if (expanded) c.ember.copy(alpha = 0.65f) else c.hairline),
        shadowElevation = 4.dp,
        modifier = modifier.testTag(RiderTestTags.RECENTER),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (expanded) 11.dp else 9.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.MyLocation,
                contentDescription = tr(S.MAP_RECENTER),
                tint = c.ember,
                modifier = Modifier.size(16.dp),
            )
            AnimatedVisibility(visible = expanded, enter = fadeIn(), exit = fadeOut()) {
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
