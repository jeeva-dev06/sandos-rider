package com.sandos.rider.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import com.sandos.rider.ui.components.ReturnToKitchenPulseCard
import com.sandos.rider.ui.components.ShiftControlsPanel
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.TwoWheeler
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sandos.rider.data.api.Branch
import com.sandos.rider.data.api.Customer
import com.sandos.rider.data.api.DispatchOffer
import com.sandos.rider.data.api.DropAddress
import com.sandos.rider.data.api.DutyStatus
import com.sandos.rider.data.api.Earnings
import com.sandos.rider.data.api.KitchenStatus
import com.sandos.rider.data.api.OrderItem
import com.sandos.rider.data.api.PaymentMode
import com.sandos.rider.data.api.RiderOrder
import com.sandos.rider.data.api.RiderProfile
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.bi
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.RiderAction
import com.sandos.rider.ui.RiderUiState
import com.sandos.rider.ui.theme.SandosRiderTheme
import com.sandos.rider.ui.theme.SandosTheme
import com.sandos.rider.util.Format

/**
 * Rider home: duty toggle, today's snapshot, assigned order, live available orders with KDS status.
 */
@Composable
fun RiderHomeScreen(
    state: RiderUiState,
    onAction: (RiderAction) -> Unit,
    onOpenActive: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = SandosTheme.colors
    val online = state.duty == DutyStatus.ONLINE
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(c.canvas),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item { HomeTopBar(state, onAction) }

        if (!state.networkOnline) {
            item { HomeBanner(tr(S.NETWORK_OFFLINE), Icons.Rounded.WifiOff) }
        }
        if (state.pendingSyncCount > 0) {
            item { HomeBanner(tr(S.PENDING_SYNC, state.pendingSyncCount), Icons.Rounded.Sync) }
        }

        state.lastDeliveredPayout?.let { payout ->
            item { DeliveredCelebration(payout) { onAction(RiderAction.DismissDeliveredBanner) } }
        }

        item { SnapshotCard(state) }

        if (online) {
            item { ShiftControlsPanel(shift = state.shift, nowMs = state.nowMs, onAction = onAction) }
        }

        val pulse = state.kitchenPulse
        if (online && state.activeOrder == null && pulse != null && !state.shift.isOnBreak) {
            item { ReturnToKitchenPulseCard(pulse) }
        }

        state.activeOrder?.let { order ->
            item { AssignedOrderCard(order, onOpenActive) }
        }

        if (state.activeOrder == null) {
            if (!online) {
                item { OfflineIdle(state.dutyBusy) { onAction(RiderAction.ToggleDuty) } }
            } else if (state.available.isEmpty()) {
                item { RadarIdle() }
            }
        }

        if (online && state.available.isNotEmpty()) {
            item {
                Text(
                    tr(S.AVAILABLE_ORDERS),
                    style = MaterialTheme.typography.titleLarge,
                    color = c.textPrimary,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            items(state.available, key = { it.offerId }) { offer ->
                OfferCard(offer) { onAction(RiderAction.AcceptOffer(offer.offerId)) }
            }
        }
    }
}

// ---------------------------------------------------------------- top bar

@Composable
private fun HomeTopBar(state: RiderUiState, onAction: (RiderAction) -> Unit) {
    val c = SandosTheme.colors
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clip(CircleShape)
                    .background(c.card)
                    .border(1.dp, c.hairline, CircleShape)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Storefront, null, tint = c.ember, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    state.rider?.branch?.name ?: tr(S.APP_NAME),
                    style = MaterialTheme.typography.labelLarge,
                    color = c.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.weight(1f))
            LanguageSwitch(state.lang) { onAction(RiderAction.ToggleLanguage) }
            Spacer(Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(c.crimson)
                    .clickable {
                        val phone = state.rider?.managerPhone?.ifBlank { null } ?: "112"
                        context.startActivity(
                            Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(tr(S.SOS), style = MaterialTheme.typography.labelLarge, color = Color.White, fontWeight = FontWeight.ExtraBold)
            }
        }
        DutyPill(state.duty == DutyStatus.ONLINE, state.dutyBusy) { onAction(RiderAction.ToggleDuty) }
    }
}

@Composable
private fun LanguageSwitch(lang: Lang, onToggle: () -> Unit) {
    val c = SandosTheme.colors
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(c.card)
            .border(1.dp, c.hairline, CircleShape)
            .padding(3.dp),
    ) {
        Lang.entries.forEach { l ->
            val selected = l == lang
            Box(
                modifier = Modifier
                    .height(44.dp)
                    .width(48.dp)
                    .clip(CircleShape)
                    .background(if (selected) c.ember else Color.Transparent)
                    .clickable(enabled = !selected, onClick = onToggle),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    l.shortLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) c.onEmber else c.textSecondary,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun onEmeraldColor(): Color {
    val c = SandosTheme.colors
    return if (c.isDark) c.canvas else Color.White
}

@Composable
private fun DutyPill(online: Boolean, busy: Boolean, onClick: () -> Unit) {
    val c = SandosTheme.colors
    val bg = if (online) c.emerald else c.cardElevated
    val fg = if (online) onEmeraldColor() else c.textSecondary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .clip(CircleShape)
            .background(bg)
            .then(if (online) Modifier else Modifier.border(1.dp, c.hairline, CircleShape))
            .clickable(enabled = !busy, onClick = onClick)
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) {
            CircularProgressIndicator(color = fg, strokeWidth = 3.dp, modifier = Modifier.size(22.dp))
        } else if (online) {
            PulsingDot(fg, 14.dp)
        } else {
            Box(Modifier.size(14.dp).clip(CircleShape).background(c.textMuted))
        }
        Spacer(Modifier.width(12.dp))
        Text(
            if (online) tr(S.ONLINE) else tr(S.OFFLINE),
            style = MaterialTheme.typography.titleLarge,
            color = fg,
            fontWeight = FontWeight.ExtraBold,
        )
        Spacer(Modifier.weight(1f))
        Text(
            if (online) tr(S.GO_OFFLINE) else tr(S.GO_ONLINE),
            style = MaterialTheme.typography.labelLarge,
            color = fg.copy(alpha = 0.85f),
        )
    }
}

@Composable
private fun PulsingDot(color: Color, size: Dp) {
    val t = rememberInfiniteTransition(label = "dot")
    val scale = t.animateFloat(1f, 1.9f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "dotScale").value
    Box(Modifier.size(size * 1.9f), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(size * scale)
                .alpha((1.9f - scale).coerceIn(0f, 1f) * 0.6f)
                .background(color, CircleShape),
        )
        Box(Modifier.size(size).background(color, CircleShape))
    }
}

@Composable
private fun pulseAlpha(): Float {
    val t = rememberInfiniteTransition(label = "pulse")
    return t.animateFloat(0.45f, 1f, infiniteRepeatable(tween(850), RepeatMode.Reverse), label = "pulseA").value
}

// ---------------------------------------------------------------- shared card

@Composable
private fun HomeCard(
    modifier: Modifier = Modifier,
    container: Color = SandosTheme.colors.card,
    border: Color = SandosTheme.colors.hairline,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(container)
            .border(BorderStroke(1.dp, border), shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(18.dp),
        content = content,
    )
}

@Composable
private fun HomeBanner(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    val c = SandosTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(c.amberSoft)
            .border(1.dp, c.amber.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = c.amber, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
    }
}

@Composable
private fun SmallChip(text: String, bg: Color, fg: Color) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = fg,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

// ---------------------------------------------------------------- delivered

@Composable
private fun DeliveredCelebration(payout: Int, onDismiss: () -> Unit) {
    val c = SandosTheme.colors
    HomeCard(container = c.emeraldSoft, border = c.emerald.copy(alpha = 0.6f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.CheckCircle, null, tint = c.emerald, modifier = Modifier.size(40.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(tr(S.DELIVERED), style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
                Text(
                    tr(S.DELIVERED_EARNED, Format.rupees(payout)),
                    style = SandosTheme.numeric.medium,
                    color = c.emerald,
                )
            }
            IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.Close, tr(S.CLOSE), tint = c.textSecondary)
            }
        }
    }
}

// ---------------------------------------------------------------- snapshot

@Composable
private fun SnapshotCard(state: RiderUiState) {
    val c = SandosTheme.colors
    val earnings = state.earnings
    val held = state.vault?.cashInHand ?: state.cashShift?.cashInHand ?: 0
    HomeCard {
        Text(tr(S.TODAY_SNAPSHOT), style = MaterialTheme.typography.titleMedium, color = c.textSecondary)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile(tr(S.STAT_TRIPS), (earnings?.todayTrips ?: 0).toString(), c.textPrimary, Modifier.weight(1f))
            StatTile(tr(S.STAT_EARNINGS), Format.rupees(earnings?.todayEarnings ?: 0), c.emerald, Modifier.weight(1f))
            StatTile(tr(S.STAT_COD_HELD), Format.rupees(held), c.amber, Modifier.weight(1f))
        }
        if (earnings != null) {
            Spacer(Modifier.height(16.dp))
            StreakBar(earnings)
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, valueColor: Color, modifier: Modifier) {
    val c = SandosTheme.colors
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(c.cardElevated)
            .border(1.dp, c.hairline, RoundedCornerShape(16.dp))
            .padding(horizontal = 10.dp, vertical = 12.dp),
    ) {
        Text(value, style = SandosTheme.numeric.medium, color = valueColor, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun StreakBar(e: Earnings) {
    val c = SandosTheme.colors
    val target = e.streakTarget.coerceAtLeast(1)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(tr(S.ON_TIME_STREAK), style = MaterialTheme.typography.titleSmall, color = c.textPrimary, modifier = Modifier.weight(1f))
        if (e.streakBonus > 0) {
            SmallChip(
                bi("Bonus ", "போனஸ் ") + Format.rupees(e.streakBonus),
                c.emberSoft,
                c.ember,
            )
        }
    }
    Spacer(Modifier.height(10.dp))
    LinearProgressIndicator(
        progress = { (e.onTimeStreak.toFloat() / target).coerceIn(0f, 1f) },
        modifier = Modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(CircleShape),
        color = c.ember,
        trackColor = c.hairline,
        strokeCap = StrokeCap.Round,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
    Spacer(Modifier.height(6.dp))
    Text(
        tr(S.STREAK_PROGRESS, e.onTimeStreak, target),
        style = SandosTheme.numeric.small,
        color = c.textSecondary,
    )
}

// ---------------------------------------------------------------- KDS line

@Composable
private fun HomeKdsLine(order: RiderOrder) {
    val c = SandosTheme.colors
    when (order.kitchenStatus) {
        KitchenStatus.READY -> {
            val a = pulseAlpha()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).alpha(a).background(c.emerald, CircleShape))
                Spacer(Modifier.width(8.dp))
                Text(
                    tr(S.KDS_READY),
                    style = MaterialTheme.typography.labelLarge,
                    color = c.emerald,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.alpha(a),
                )
            }
        }
        KitchenStatus.PREPARING, KitchenStatus.PACKING -> {
            val fallback = if (order.kitchenStatus == KitchenStatus.PACKING) S.KDS_PACKING else S.KDS_PREPARING
            val base = order.kitchenStage ?: tr(fallback)
            val text = order.kitchenEtaSec?.let { base + " · " + tr(S.KDS_READY_IN, Format.minutesCeil(it)) } ?: base
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(c.amber, CircleShape))
                Spacer(Modifier.width(8.dp))
                Text(text, style = MaterialTheme.typography.labelLarge, color = c.amber)
            }
        }
        KitchenStatus.QUEUED -> Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(c.textMuted, CircleShape))
            Spacer(Modifier.width(8.dp))
            Text(tr(S.KDS_QUEUED), style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
        }
    }
}

// ---------------------------------------------------------------- orders

@Composable
private fun AssignedOrderCard(order: RiderOrder, onOpen: () -> Unit) {
    val c = SandosTheme.colors
    HomeCard(container = c.emberSoft, border = c.ember.copy(alpha = 0.6f), onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tr(S.ASSIGNED_ORDER), style = MaterialTheme.typography.labelLarge, color = c.ember)
                Spacer(Modifier.height(2.dp))
                Text(order.orderNumber, style = SandosTheme.numeric.large, color = c.textPrimary)
            }
            Text(Format.rupees(order.payout), style = SandosTheme.numeric.large, color = c.emerald)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            order.drop.area,
            style = MaterialTheme.typography.titleMedium,
            color = c.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                if (order.status == com.sandos.rider.data.api.OrderStatus.ASSIGNED ||
                    order.status == com.sandos.rider.data.api.OrderStatus.AT_KITCHEN
                ) {
                    HomeKdsLine(order)
                }
            }
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = c.ember, modifier = Modifier.size(24.dp))
        }
    }
}

@Composable
private fun OfferCard(offer: DispatchOffer, onAccept: () -> Unit) {
    val c = SandosTheme.colors
    val order = offer.order
    HomeCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(Format.rupees(order.payout), style = SandosTheme.numeric.large, color = c.emerald)
                Spacer(Modifier.height(2.dp))
                Text(
                    Format.distance(order.distanceKm) + " · " + tr(S.OFFER_ITEMS, order.itemCount),
                    style = SandosTheme.numeric.small,
                    color = c.textSecondary,
                )
            }
            if (order.isCod) {
                SmallChip("COD " + Format.rupees(order.codAmount), c.amberSoft, c.amber)
            } else {
                SmallChip(tr(S.PREPAID), c.emeraldSoft, c.emerald)
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            order.branch.name + " → " + order.drop.area,
            style = MaterialTheme.typography.titleSmall,
            color = c.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (offer.pickupDistanceKm > 0.0) {
            Spacer(Modifier.height(2.dp))
            Text(
                tr(S.OFFER_PICKUP_AWAY, Format.distance(offer.pickupDistanceKm)),
                style = MaterialTheme.typography.bodySmall,
                color = c.textMuted,
            )
        }
        Spacer(Modifier.height(10.dp))
        HomeKdsLine(order)
        Spacer(Modifier.height(14.dp))
        Button(
            onClick = onAccept,
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = c.ember, contentColor = c.onEmber),
        ) {
            Text(tr(S.OFFER_ACCEPT), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
        }
    }
}

// ---------------------------------------------------------------- idle states

@Composable
private fun OfflineIdle(busy: Boolean, onGoOnline: () -> Unit) {
    val c = SandosTheme.colors
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(132.dp).clip(CircleShape).background(c.cardElevated).border(1.dp, c.hairline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.TwoWheeler, null, tint = c.textMuted, modifier = Modifier.size(64.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text(
            tr(S.OFFLINE_HINT),
            style = MaterialTheme.typography.bodyLarge,
            color = c.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onGoOnline,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().height(60.dp),
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(containerColor = c.ember, contentColor = c.onEmber),
        ) {
            Text(tr(S.GO_ONLINE), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun RadarIdle() {
    val c = SandosTheme.colors
    val t = rememberInfiniteTransition(label = "radar")
    val phase = t.animateFloat(0f, 1f, infiniteRepeatable(tween(2800, easing = LinearEasing)), label = "ring").value
    val angle = t.animateFloat(0f, 360f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "sweep").value
    val ember = c.ember
    val hairline = c.hairline
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.size(220.dp)) {
            val r = size.minDimension / 2f
            val center = Offset(size.width / 2f, size.height / 2f)
            drawCircle(hairline, r, center, style = Stroke(1.dp.toPx()))
            drawCircle(hairline, r * 0.66f, center, style = Stroke(1.dp.toPx()))
            drawCircle(hairline, r * 0.33f, center, style = Stroke(1.dp.toPx()))
            repeat(3) { i ->
                val p = (phase + i / 3f) % 1f
                drawCircle(ember.copy(alpha = (1f - p) * 0.55f), r * p, center, style = Stroke(2.dp.toPx()))
            }
            rotate(angle, center) {
                drawCircle(
                    brush = Brush.sweepGradient(listOf(Color.Transparent, ember.copy(alpha = 0.38f)), center),
                    radius = r,
                    center = center,
                )
            }
            drawCircle(ember, 7.dp.toPx(), center)
        }
        Spacer(Modifier.height(16.dp))
        Text(
            tr(S.WAITING_FOR_ORDERS),
            style = MaterialTheme.typography.titleMedium,
            color = c.textSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

// ---------------------------------------------------------------- preview

private fun previewBranch() = Branch("b1", "Sandos Thoraipakkam", "OMR", 12.94, 80.24, "9000000000", "sandos@upi")

private fun previewOrder(id: String, status: KitchenStatus, cod: Boolean) = RiderOrder(
    id = id,
    orderNumber = "#SD-" + id,
    kitchenStatus = status,
    kitchenStage = if (status == KitchenStatus.PREPARING) "Grilling" else null,
    kitchenEtaSec = if (status == KitchenStatus.PREPARING) 220 else null,
    branch = previewBranch(),
    customer = Customer("Priya Raman", "9000000001"),
    drop = DropAddress("12, Lake View Rd", "Block B, Flat 4C", "Near Metro Pillar 14", "Perungudi", 12.96, 80.25),
    items = listOf(OrderItem("i1", "Chicken Burger", 2), OrderItem("i2", "Peri Peri Fries", 1)),
    paymentMode = if (cod) PaymentMode.COD else PaymentMode.PREPAID,
    codAmount = if (cod) 480 else 0,
    orderTotal = 480,
    distanceKm = 3.4,
    payout = 62,
)

@Preview(showBackground = true, heightDp = 1100)
@Composable
private fun RiderHomePreview() {
    SandosRiderTheme(darkTheme = true) {
        RiderHomeScreen(
            state = RiderUiState(
                duty = DutyStatus.ONLINE,
                rider = RiderProfile("r1", "Karthik", "9000000002", branch = previewBranch(), managerPhone = "9000000003"),
                earnings = Earnings(todayTrips = 7, todayEarnings = 684, onTimeStreak = 6, streakTarget = 10, streakBonus = 100),
                pendingSyncCount = 1,
                available = listOf(
                    DispatchOffer("o1", previewOrder("1042", KitchenStatus.READY, true), pickupDistanceKm = 0.8),
                    DispatchOffer("o2", previewOrder("1043", KitchenStatus.PREPARING, false), pickupDistanceKm = 1.2),
                    DispatchOffer("o3", previewOrder("1044", KitchenStatus.QUEUED, true)),
                ),
            ),
            onAction = {},
            onOpenActive = {},
        )
    }
}
