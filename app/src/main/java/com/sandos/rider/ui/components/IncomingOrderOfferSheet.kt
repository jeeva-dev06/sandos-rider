package com.sandos.rider.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sandos.rider.data.api.Branch
import com.sandos.rider.data.api.Customer
import com.sandos.rider.data.api.DispatchOffer
import com.sandos.rider.data.api.DropAddress
import com.sandos.rider.data.api.ItemFlag
import com.sandos.rider.data.api.OrderItem
import com.sandos.rider.data.api.PaymentMode
import com.sandos.rider.data.api.RejectReason
import com.sandos.rider.data.api.RiderOrder
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.LocalLang
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.theme.SandosRiderTheme
import com.sandos.rider.ui.theme.SandosTheme
import com.sandos.rider.util.Format

/**
 * Full-screen incoming order offer. Shown as a non-dismissable dialog; the rider must accept
 * or decline with a reason. [secondsLeft] is driven by the caller's countdown.
 */
@Composable
fun IncomingOrderOfferSheet(
    offer: DispatchOffer,
    secondsLeft: Int,
    onAccept: () -> Unit,
    onDecline: (RejectReason) -> Unit,
) {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
    ) {
        IncomingOrderOfferContent(offer, secondsLeft, onAccept, onDecline)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun IncomingOrderOfferContent(
    offer: DispatchOffer,
    secondsLeft: Int,
    onAccept: () -> Unit,
    onDecline: (RejectReason) -> Unit,
) {
    val colors = SandosTheme.colors
    val order = offer.order
    val haptics = LocalHapticFeedback.current
    var declineOpen by remember(offer.offerId) { mutableStateOf(false) }

    LaunchedEffect(offer.offerId) {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    val hasFreeOffer = offer.allOrders.any { o -> o.items.any { ItemFlag.FREE_OFFER in it.flags } }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .systemBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            OfferHeader()
            Spacer(Modifier.height(12.dp))
            CountdownRing(secondsLeft = secondsLeft, totalSeconds = offer.expiresInSec)
            Spacer(Modifier.height(12.dp))
            val payout = offer.payoutBreakdown ?: order.payoutBreakdown
            val orders = offer.allOrders
            Text(
                text = Format.rupees(payout?.guaranteedTotal ?: orders.sumOf { it.payout }),
                style = SandosTheme.numeric.hero,
                color = colors.textPrimary,
            )
            Spacer(Modifier.height(8.dp))
            val codTotal = orders.filter { it.paymentMode == PaymentMode.COD }.sumOf { it.codAmount }
            val paymentText = if (codTotal > 0) {
                "COD ${Format.rupees(codTotal)}"
            } else {
                tr(S.PREPAID)
            }
            val tripKm = payout?.distanceKm ?: order.distanceKm
            Text(
                text = "${Format.distance(tripKm)} · $paymentText",
                style = SandosTheme.numeric.small,
                color = colors.textPrimary,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.cardElevated)
                    .border(1.dp, colors.hairline, CircleShape)
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = tr(S.OFFER_PICKUP_AWAY, Format.distance(offer.pickupDistanceKm)),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
            if (payout != null) {
                Spacer(Modifier.height(16.dp))
                TransparentPayoutCard(
                    payout = payout,
                    modifier = Modifier.fillMaxWidth(),
                    batchSize = orders.size,
                    corridorName = offer.batch.firstOrNull()?.corridorName,
                )
            }
            Spacer(Modifier.height(16.dp))
            for (stop in orders) {
                RouteStrip(stop)
                Spacer(Modifier.height(8.dp))
            }
            Spacer(Modifier.height(4.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                OfferChip(tr(S.OFFER_ITEMS, orders.sumOf { it.itemCount }), colors.textPrimary, colors.cardElevated, numeric = true)
                if (hasFreeOffer) {
                    OfferChip(tr(S.FREE_OFFER), colors.emerald, colors.emeraldSoft)
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        Spacer(Modifier.height(8.dp))
        SlideToConfirmBar(
            label = tr(S.OFFER_SWIPE_ACCEPT),
            onConfirmed = onAccept,
            accent = colors.emerald,
            resetKey = offer.offerId,
        )
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = onAccept,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(containerColor = colors.ember, contentColor = colors.onEmber),
        ) {
            Text(tr(S.OFFER_ACCEPT), style = MaterialTheme.typography.titleMedium)
        }
        TextButton(
            onClick = { declineOpen = !declineOpen },
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .heightIn(min = 48.dp),
        ) {
            Text(tr(S.OFFER_DECLINE), color = colors.textSecondary, style = MaterialTheme.typography.labelLarge)
        }
        AnimatedVisibility(
            visible = declineOpen,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                for (reason in RejectReason.entries) {
                    Text(
                        text = tr(reason.labelKey()),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.textPrimary,
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .clip(CircleShape)
                            .background(colors.crimsonSoft)
                            .border(1.dp, colors.crimson.copy(alpha = 0.4f), CircleShape)
                            .clickable { onDecline(reason) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }
}

private fun RejectReason.labelKey(): S = when (this) {
    RejectReason.TOO_FAR -> S.REJECT_TOO_FAR
    RejectReason.VEHICLE_ISSUE -> S.REJECT_VEHICLE
    RejectReason.ON_BREAK -> S.REJECT_BREAK
    RejectReason.LOW_PAYOUT -> S.REJECT_LOW_PAY
    RejectReason.OTHER -> S.REJECT_OTHER
}

@Composable
private fun OfferHeader() {
    val colors = SandosTheme.colors
    val pulse = rememberInfiniteTransition(label = "offerGlow")
    val glow by pulse.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse),
        label = "glow",
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(28.dp)
                    .graphicsLayer {
                        alpha = glow
                        scaleX = 0.7f + 0.5f * glow
                        scaleY = 0.7f + 0.5f * glow
                    }
                    .background(
                        Brush.radialGradient(listOf(colors.ember.copy(alpha = 0.8f), Color.Transparent)),
                        CircleShape,
                    ),
            )
            Box(
                Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(colors.emberBright),
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = tr(S.OFFER_NEW),
            style = MaterialTheme.typography.titleLarge,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun CountdownRing(secondsLeft: Int, totalSeconds: Int) {
    val colors = SandosTheme.colors
    val total = totalSeconds.coerceAtLeast(1)
    val fraction by animateFloatAsState(
        targetValue = (secondsLeft.toFloat() / total).coerceIn(0f, 1f),
        animationSpec = tween(900, easing = LinearEasing),
        label = "ringFraction",
    )
    val ringColor by animateColorAsState(
        targetValue = when {
            secondsLeft < 5 -> colors.crimson
            secondsLeft < 10 -> colors.amber
            else -> colors.ember
        },
        animationSpec = tween(400),
        label = "ringColor",
    )
    val track = colors.hairline
    Box(Modifier.size(132.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 10.dp.toPx()
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(
                color = track,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke),
            )
            drawArc(
                color = ringColor,
                startAngle = -90f,
                sweepAngle = 360f * fraction,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
        Text(
            text = secondsLeft.coerceAtLeast(0).toString(),
            style = SandosTheme.numeric.timer,
            color = ringColor,
        )
    }
}

@Composable
private fun RouteStrip(order: RiderOrder) {
    val colors = SandosTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.card)
            .border(1.dp, colors.hairline, RoundedCornerShape(20.dp))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(28.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Storefront, null, tint = colors.ember, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    order.branch.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    order.branch.area,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        val dash = colors.textMuted
        Box(
            Modifier
                .padding(start = 13.dp)
                .width(2.dp)
                .height(28.dp)
                .drawBehind {
                    drawLine(
                        color = dash,
                        start = Offset(size.width / 2f, 0f),
                        end = Offset(size.width / 2f, size.height),
                        strokeWidth = 2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())),
                    )
                },
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(28.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.LocationOn, null, tint = colors.emerald, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    order.drop.area,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (order.drop.landmark.isNotBlank()) {
                    Text(
                        order.drop.landmark,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun OfferChip(text: String, content: Color, container: Color, numeric: Boolean = false) {
    Text(
        text = text,
        style = if (numeric) SandosTheme.numeric.small else MaterialTheme.typography.labelLarge,
        color = content,
        modifier = Modifier
            .clip(CircleShape)
            .background(container)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

private fun sampleOffer(): DispatchOffer = DispatchOffer(
    offerId = "offer-1",
    order = RiderOrder(
        id = "o1",
        orderNumber = "SB-1042",
        branch = Branch(id = "b1", name = "Sandos Thoraipakkam", area = "Thoraipakkam", lat = 12.94, lng = 80.23),
        customer = Customer(name = "Karthik", phone = "+919876543210"),
        drop = DropAddress(
            line1 = "12, 3rd Street", landmark = "Near Metro Pillar 42", area = "Perungudi",
            lat = 12.96, lng = 80.24,
        ),
        items = listOf(
            OrderItem(id = "i1", name = "Smash Burger", qty = 2),
            OrderItem(id = "i2", name = "Fries", qty = 1, flags = setOf(ItemFlag.FREE_OFFER)),
        ),
        paymentMode = PaymentMode.COD,
        codAmount = 415,
        orderTotal = 415,
        distanceKm = 2.4,
        payout = 62,
    ),
    expiresInSec = 30,
    pickupDistanceKm = 0.6,
)

@Preview(showBackground = true, widthDp = 380, heightDp = 780)
@Composable
private fun IncomingOrderOfferPreview() {
    SandosRiderTheme {
        CompositionLocalProvider(LocalLang provides Lang.EN) {
            IncomingOrderOfferContent(sampleOffer(), secondsLeft = 8, onAccept = {}, onDecline = {})
        }
    }
}
