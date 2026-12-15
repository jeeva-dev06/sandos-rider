package com.sandos.rider.ui.components

import com.sandos.rider.BrandConfig
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sandos.rider.data.api.BagColorTag
import com.sandos.rider.data.api.PickupChance
import com.sandos.rider.ui.theme.SandosTheme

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
 * Compatibility facade preserving existing callers while rendering the real interactive
 * [SandosStreetMap] with keyless OpenStreetMap street tiles and OSRM road polylines.
 */
@Composable
fun TacticalOmrMapCanvas(
    modifier: Modifier = Modifier,
    online: Boolean = true,
    kitchenLat: Double = BrandConfig.FALLBACK_KITCHEN_LAT,
    kitchenLng: Double = BrandConfig.FALLBACK_KITCHEN_LNG,
    riderLat: Double? = null,
    riderLng: Double? = null,
    stops: List<TacticalStopMarker> = emptyList(),
    pickupChance: PickupChance = PickupChance.HIGH,
    showRadarOnRider: Boolean = true,
    @Suppress("UNUSED_PARAMETER") showGatePins: Boolean = true,
    highlightKitchenToFirst: Boolean = true,
    dimWhenOffline: Boolean = false,
    compactCorridor: Boolean = false,
    interactive: Boolean = !compactCorridor,
    recenterAlignment: Alignment = Alignment.BottomEnd,
    recenterPadding: PaddingValues = PaddingValues(end = 14.dp, bottom = 20.dp),
    onRecenter: (() -> Unit)? = null,
) {
    SandosStreetMap(
        modifier = modifier,
        online = online,
        kitchenLat = kitchenLat,
        kitchenLng = kitchenLng,
        riderLat = riderLat,
        riderLng = riderLng,
        stops = stops,
        pickupChance = pickupChance,
        showRadarOnRider = showRadarOnRider,
        highlightKitchenToFirst = highlightKitchenToFirst,
        dimWhenOffline = dimWhenOffline,
        compactCorridor = compactCorridor,
        interactive = interactive,
        recenterAlignment = recenterAlignment,
        recenterPadding = recenterPadding,
        onRecenter = onRecenter,
    )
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
