package com.sandos.rider.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sandos.rider.data.api.BagColorTag
import com.sandos.rider.data.api.DemoFixturesV11
import com.sandos.rider.data.api.DispatchOffer
import com.sandos.rider.data.api.PayoutBreakdown
import com.sandos.rider.data.api.RejectReason
import com.sandos.rider.domain.NetProfitCalculator
import com.sandos.rider.domain.SmartOfferCalculator
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.LocalLang
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.theme.SandosRiderTheme
import com.sandos.rider.ui.theme.SandosTheme
import com.sandos.rider.util.Format
import kotlinx.coroutines.launch

private const val HOLD_ACCEPT_MS = 900

/**
 * Zero-scroll above-the-fold "Smart Profit" dispatch offer sheet.
 * Every decision metric (guaranteed payout, ₹/km, net after fuel, inline OMR corridor map,
 * unified single timeline, collapsible payout breakdown, and single tactile Slide/Hold CTA)
 * fits cleanly in one viewport with zero scrolling during the countdown.
 */
@Composable
fun IncomingOrderOfferSheet(
    offer: DispatchOffer,
    secondsLeft: Int,
    onAccept: () -> Unit,
    onDecline: (RejectReason) -> Unit,
    rainGloveMode: Boolean = false,
    fuelRatePerKm: Double = NetProfitCalculator.DEFAULT_FUEL_RATE,
) {
    BackHandler(enabled = true) {}
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {},
        color = SandosTheme.colors.canvas,
    ) {
        IncomingOrderOfferContent(
            offer = offer,
            secondsLeft = secondsLeft,
            onAccept = onAccept,
            onDecline = onDecline,
            rainGloveMode = rainGloveMode,
            fuelRatePerKm = fuelRatePerKm,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun IncomingOrderOfferContent(
    offer: DispatchOffer,
    secondsLeft: Int,
    onAccept: () -> Unit,
    onDecline: (RejectReason) -> Unit,
    rainGloveMode: Boolean = false,
    fuelRatePerKm: Double = NetProfitCalculator.DEFAULT_FUEL_RATE,
) {
    val c = SandosTheme.colors
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val metrics = remember(offer, fuelRatePerKm) { SmartOfferCalculator.analyze(offer, fuelRatePerKm) }
    var declining by remember(offer.offerId) { mutableStateOf(false) }
    var breakdownExpanded by remember(offer.offerId) { mutableStateOf(false) }

    val totalSec = offer.expiresInSec.coerceAtLeast(1)
    val progress by animateFloatAsState(
        targetValue = (secondsLeft.toFloat() / totalSec).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 320, easing = LinearEasing),
        label = "offerBar",
    )
    val urgentColor by animateColorAsState(
        targetValue = when {
            secondsLeft <= 7 -> c.crimson
            secondsLeft <= 15 -> c.amber
            else -> c.ember
        },
        label = "offerUrgency",
    )

    LaunchedEffect(offer.offerId) {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        RiderHaptics.perform(context, RiderHapticEvent.NEW_OFFER)
    }

    val stops = remember(offer) {
        if (offer.isBatch) {
            offer.batch.sortedBy { it.dropSequence }.map { slot ->
                TacticalStopMarker(
                    id = slot.order.id,
                    label = slot.bagLabel,
                    area = slot.order.drop.area,
                    lat = slot.order.drop.lat,
                    lng = slot.order.drop.lng,
                    bagColor = slot.bagColorTag,
                    isFocused = slot.dropSequence == 1,
                )
            }
        } else {
            listOf(
                TacticalStopMarker(
                    id = offer.order.id,
                    label = offer.order.orderNumber,
                    area = offer.order.drop.area,
                    lat = offer.order.drop.lat,
                    lng = offer.order.drop.lng,
                    bagColor = offer.order.bagColor,
                    isFocused = true,
                ),
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.canvas)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        // 1. Pinned Top Strip: Draining bar + tabular timer pill + Decline button
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 8.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RiderPillShape)
                    .background(c.cardSunken),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(progress)
                        .clip(RiderPillShape)
                        .background(urgentColor),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "${secondsLeft.coerceAtLeast(0)}s",
                        style = SandosTheme.numeric.small,
                        color = urgentColor,
                        modifier = Modifier
                            .clip(RiderPillShape)
                            .background(urgentColor.copy(alpha = 0.16f))
                            .border(1.dp, urgentColor.copy(alpha = 0.45f), RiderPillShape)
                            .padding(horizontal = 11.dp, vertical = 5.dp),
                    )
                    Text(
                        text = if (metrics.isBatch) tr(S.OFFER_CORRIDOR_TAG) else tr(S.OFFER_NEW),
                        style = MaterialTheme.typography.titleSmall,
                        color = c.textPrimary,
                        fontWeight = FontWeight.Bold,
                    )
                }
                TextButton(
                    onClick = { declining = !declining },
                    modifier = Modifier.heightIn(min = 40.dp),
                ) {
                    Text(
                        text = if (declining) tr(S.CANCEL) else tr(S.OFFER_DECLINE),
                        style = MaterialTheme.typography.labelLarge,
                        color = c.textSecondary,
                    )
                }
            }
        }

        // Scrollable middle region ensures the bottom Slide-to-Accept CTA is never pushed off-screen
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Optional inline decline reason selector
            AnimatedVisibility(visible = declining, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                SandosSurfaceCard(color = c.cardElevated, padding = 10.dp) {
                    Text(tr(S.OFFER_DECLINE), style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            RejectReason.TOO_FAR to S.REJECT_TOO_FAR,
                            RejectReason.VEHICLE_ISSUE to S.REJECT_VEHICLE,
                            RejectReason.ON_BREAK to S.REJECT_BREAK,
                            RejectReason.LOW_PAYOUT to S.REJECT_LOW_PAY,
                            RejectReason.OTHER to S.REJECT_OTHER,
                        ).forEach { (reason, key) ->
                            Surface(
                                onClick = { onDecline(reason) },
                                shape = RiderPillShape,
                                color = c.card,
                                border = BorderStroke(1.dp, c.hairline),
                            ) {
                                Text(
                                    tr(key),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = c.textPrimary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }
                }
            }

            // 2. Hero Payout + True Profit Intelligence Chips
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text(
                            text = Format.rupees(metrics.guaranteedPayout),
                            style = SandosTheme.numeric.hero.copy(fontSize = 40.spLabelFix(), lineHeight = 44.spLabelFix()),
                            color = c.emerald,
                        )
                        Text(
                            text = tr(S.OFFER_NET_EST, Format.rupees(metrics.netAfterFuel)),
                            style = SandosTheme.numeric.small,
                            color = c.textSecondary,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        IntelligencePill(
                            text = tr(S.OFFER_PER_KM, Format.rupees(metrics.payoutPerKm)),
                            tint = c.emerald,
                            background = c.emeraldSoft,
                            icon = Icons.Rounded.LocalGasStation,
                        )
                        IntelligencePill(
                            text = tr(S.OFFER_ITEMS, metrics.totalItems),
                            tint = c.textPrimary,
                            background = c.cardElevated,
                            borderColor = c.hairline,
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    IntelligencePill(
                        text = Format.distance(metrics.totalDistanceKm),
                        tint = c.textPrimary,
                        background = c.cardElevated,
                        icon = Icons.Rounded.Route,
                        borderColor = c.hairline,
                    )
                    if (metrics.totalCodAmount > 0) {
                        IntelligencePill(
                            text = "COD ${Format.rupees(metrics.totalCodAmount)}",
                            tint = c.amber,
                            background = c.amberSoft,
                            icon = Icons.Rounded.Payments,
                            borderColor = c.amber.copy(alpha = 0.45f),
                        )
                    }
                    if (metrics.hasFreeOffer) {
                        IntelligencePill(
                            text = tr(S.FREE_OFFER),
                            tint = c.emerald,
                            background = c.emeraldSoft,
                            icon = Icons.Rounded.CardGiftcard,
                            numeric = false,
                        )
                    }
                    if (metrics.isBatch) {
                        IntelligencePill(
                            text = tr(S.OFFER_CORRIDOR_TAG),
                            tint = c.ember,
                            background = c.emberSoft,
                            icon = Icons.Rounded.Layers,
                            numeric = false,
                        )
                    }
                }
            }

            // 3. Compact Inline Corridor Map + Unified Single Timeline (NO duplicated branch header)
            SandosSurfaceCard(color = c.card, padding = 10.dp, elevation = 3.dp) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(136.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.dp, c.hairline, RoundedCornerShape(14.dp)),
                ) {
                    SandosStreetMap(
                        modifier = Modifier.fillMaxSize(),
                        kitchenLat = offer.order.branch.lat,
                        kitchenLng = offer.order.branch.lng,
                        stops = stops,
                        compactCorridor = true,
                        interactive = false,
                    )
                    Text(
                        text = tr(S.OFFER_PICKUP_AWAY, Format.distance(offer.pickupDistanceKm)),
                        style = SandosTheme.numeric.micro,
                        color = c.textPrimary,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .clip(RiderPillShape)
                            .background(c.card.copy(alpha = 0.92f))
                            .border(1.dp, c.hairline, RiderPillShape)
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                    )
                }

                // Unified single timeline: Kitchen -> Drop 1 -> Drop 2
                UnifiedOfferTimeline(offer = offer)
            }

            // 4. Collapsible 1-Line Payout Breakdown Pill
            val payout = offer.payoutBreakdown
            if (payout != null) {
                CollapsiblePayoutPill(
                    payout = payout,
                    expanded = breakdownExpanded,
                    onToggle = { breakdownExpanded = !breakdownExpanded },
                )
            }
            Spacer(Modifier.height(4.dp))
        }

        // 5. Pinned Bottom Action Bar: Always visible above nav bar / safeDrawing inset
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = c.canvas,
            tonalElevation = 2.dp,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(color = c.hairline, thickness = 1.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(top = 10.dp, bottom = 16.dp),
                ) {
                    if (rainGloveMode) {
                        HoldToAcceptButton(
                            label = tr(S.OFFER_HOLD_ACCEPT, Format.rupees(metrics.guaranteedPayout)),
                            onConfirmed = onAccept,
                        )
                    } else {
                        SlideToConfirmBar(
                            label = "${tr(S.OFFER_SWIPE_ACCEPT)} · ${Format.rupees(metrics.guaranteedPayout)}",
                            onConfirmed = onAccept,
                            accent = c.ember,
                            resetKey = offer.offerId,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UnifiedOfferTimeline(offer: DispatchOffer) {
    val c = SandosTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Kitchen origin row (shown once!)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(c.emberSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Storefront, contentDescription = null, tint = c.ember, modifier = Modifier.size(15.dp))
            }
            Text(
                text = offer.order.branch.name,
                style = MaterialTheme.typography.titleSmall,
                color = c.textPrimary,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = offer.order.branch.area,
                style = MaterialTheme.typography.bodySmall,
                color = c.textMuted,
                maxLines = 1,
            )
        }

        if (offer.isBatch) {
            offer.batch.sortedBy { it.dropSequence }.forEach { slot ->
                val bagTint = if (slot.bagColorTag == BagColorTag.ORANGE) c.bagOrange else c.bagTeal
                val bagBg = if (slot.bagColorTag == BagColorTag.ORANGE) c.bagOrangeSoft else c.bagTealSoft
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(bagBg)
                            .border(1.dp, bagTint.copy(alpha = 0.6f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = slot.dropSequence.toString(),
                            style = SandosTheme.numeric.micro,
                            color = bagTint,
                        )
                    }
                    Text(
                        text = slot.order.drop.area,
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.textPrimary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = slot.bagLabel,
                        style = SandosTheme.numeric.micro,
                        color = bagTint,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(bagBg)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
        } else {
            val drop = offer.order.drop
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(c.emeraldSoft)
                        .border(1.dp, c.emerald.copy(alpha = 0.6f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("1", style = SandosTheme.numeric.micro, color = c.emerald)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = drop.area,
                        style = MaterialTheme.typography.titleSmall,
                        color = c.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (drop.landmark.isNotBlank()) {
                        Text(
                            text = drop.landmark,
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CollapsiblePayoutPill(
    payout: PayoutBreakdown,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val c = SandosTheme.colors
    val bonus = payout.rainBonus + payout.peakBonus + payout.tip
    val bonusText = if (bonus > 0) " + Bonus ${Format.rupees(bonus)}" else ""
    val summary = tr(
        S.OFFER_BREAKDOWN_SUMMARY,
        Format.rupees(payout.basePay),
        Format.rupees(payout.distancePay),
        bonusText,
        Format.rupees(payout.waitRatePerMin),
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(c.cardElevated)
            .border(1.dp, c.hairline, RoundedCornerShape(14.dp))
            .clickable(onClick = onToggle)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = summary,
                style = SandosTheme.numeric.micro,
                color = c.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = c.textMuted,
                modifier = Modifier.size(18.dp),
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.hairline))
                BreakdownMiniRow(tr(S.PAYOUT_BASE), payout.basePay)
                BreakdownMiniRow("${tr(S.PAYOUT_DISTANCE)} (${Format.distance(payout.distanceKm)})", payout.distancePay)
                if (payout.rainBonus + payout.peakBonus > 0) {
                    BreakdownMiniRow(tr(S.PAYOUT_RAIN_PEAK), payout.rainBonus + payout.peakBonus)
                }
                if (payout.tip > 0) {
                    BreakdownMiniRow(tr(S.PAYOUT_TIP), payout.tip)
                }
            }
        }
    }
}

@Composable
private fun BreakdownMiniRow(label: String, amount: Int) {
    val c = SandosTheme.colors
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        Text(Format.rupees(amount), style = SandosTheme.numeric.micro, color = c.textPrimary)
    }
}

@Composable
private fun HoldToAcceptButton(label: String, onConfirmed: () -> Unit) {
    val c = SandosTheme.colors
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val latestOnConfirmed by rememberUpdatedState(onConfirmed)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(62.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(c.cardElevated)
            .border(1.5.dp, c.ember, RoundedCornerShape(18.dp))
            .drawBehind {
                drawRect(
                    brush = c.emberGradient,
                    size = Size(size.width * progress.value, size.height),
                )
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        val job = scope.launch {
                            progress.snapTo(0f)
                            progress.animateTo(1f, tween(HOLD_ACCEPT_MS, easing = LinearEasing))
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            latestOnConfirmed()
                        }
                        tryAwaitRelease()
                        if (progress.value < 1f) {
                            job.cancel()
                            scope.launch { progress.snapTo(0f) }
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.TouchApp, contentDescription = null, tint = c.textPrimary)
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                color = c.textPrimary,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    }
}

private fun Int.spLabelFix() = androidx.compose.ui.unit.TextUnit(this.toFloat(), androidx.compose.ui.unit.TextUnitType.Sp)

@Preview(showBackground = true, widthDp = 380, heightDp = 780)
@Composable
private fun SmartProfitOfferBatchPreview() {
    SandosRiderTheme(darkTheme = true) {
        CompositionLocalProvider(LocalLang provides Lang.EN) {
            val offer = DemoFixturesV11.corridorBatchOffer(System.currentTimeMillis())
            IncomingOrderOfferContent(
                offer = offer,
                secondsLeft = 27,
                onAccept = {},
                onDecline = {},
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun SmartProfitOfferCompactPreview() {
    SandosRiderTheme(darkTheme = true) {
        CompositionLocalProvider(LocalLang provides Lang.EN) {
            val offer = DemoFixturesV11.corridorBatchOffer(System.currentTimeMillis())
            IncomingOrderOfferContent(
                offer = offer,
                secondsLeft = 21,
                onAccept = {},
                onDecline = {},
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 380, heightDp = 780)
@Composable
private fun SmartProfitOfferRainPreview() {
    SandosRiderTheme(darkTheme = false) {
        CompositionLocalProvider(LocalLang provides Lang.TA) {
            val offer = DemoFixturesV11.corridorBatchOffer(System.currentTimeMillis())
            IncomingOrderOfferContent(
                offer = offer,
                secondsLeft = 6,
                onAccept = {},
                onDecline = {},
                rainGloveMode = true,
            )
        }
    }
}
