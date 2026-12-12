package com.sandos.rider.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sandos.rider.data.api.BagColorTag
import com.sandos.rider.data.api.DemoFixturesV11
import com.sandos.rider.data.api.OrderStatus
import com.sandos.rider.domain.BatchOrderCoordinator
import com.sandos.rider.domain.BatchSlotState
import com.sandos.rider.domain.BatchState
import com.sandos.rider.domain.WaitPayCalculator
import com.sandos.rider.domain.WaitPayStatus
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.LocalLang
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.bi
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.theme.SandosRiderTheme
import com.sandos.rider.ui.theme.SandosTheme

private val BagOrange = Color(0xFFF97316)
private val BagTeal = Color(0xFF0D9488)

fun bagColorOf(tag: BagColorTag): Color = if (tag == BagColorTag.ORANGE) BagOrange else BagTeal

/** Compact "Stop 1 → Stop 2" timeline for a corridor batch (or a lone order) plus the live wait-pay ticker. */
@Composable
fun BatchedDeliveryTimelineCard(
    batch: BatchState,
    waitPay: WaitPayStatus?,
    onFocus: (String) -> Unit,
    onMakeNext: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = SandosTheme.colors
    val slots = batch.slots.sortedBy { it.slot.dropSequence }
    val nextId = slots
        .filter { !it.isDelivered && it.order.status != OrderStatus.CANCELLED }
        .minByOrNull { it.slot.dropSequence }?.order?.id

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(c.card)
            .border(1.dp, c.hairline, RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (waitPay != null && !waitPay.stopped) WaitTickerRow(waitPay)

        if (batch.isBatched) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    tr(S.BATCH_CORRIDOR, batch.corridorName),
                    style = MaterialTheme.typography.labelMedium,
                    color = c.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    tr(S.BATCH_DONE, batch.deliveredCount, slots.size),
                    style = SandosTheme.numeric.small,
                    color = c.emerald,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) {
            slots.forEachIndexed { index, slot ->
                if (index > 0) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = c.textMuted,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 40.dp).size(20.dp),
                    )
                }
                StopCell(
                    slot = slot,
                    showStopLabel = batch.isBatched,
                    focused = slot.order.id == batch.focusedOrderId,
                    isNext = slot.order.id == nextId,
                    onFocus = onFocus,
                    onMakeNext = onMakeNext,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun WaitTickerRow(waitPay: WaitPayStatus) {
    val c = SandosTheme.colors
    val tint = if (waitPay.active) c.emerald else c.amber
    val bg = if (waitPay.active) c.emeraldSoft else c.amberSoft
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.HourglassTop, null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            WaitPayCalculator.tickerText(waitPay, LocalLang.current),
            style = SandosTheme.numeric.small,
            color = tint,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun StopCell(
    slot: BatchSlotState,
    showStopLabel: Boolean,
    focused: Boolean,
    isNext: Boolean,
    onFocus: (String) -> Unit,
    onMakeNext: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = SandosTheme.colors
    val order = slot.order
    val shape = RoundedCornerShape(14.dp)
    val ring = if (focused) BorderStroke(2.dp, c.ember) else BorderStroke(1.dp, c.hairline)
    Column(
        modifier = modifier
            .clip(shape)
            .border(ring, shape)
            .background(if (focused) c.emberSoft else c.cardElevated)
            .clickable { onFocus(order.id) }
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (showStopLabel) {
            Text(
                tr(S.BATCH_STOP, slot.slot.dropSequence),
                style = MaterialTheme.typography.labelSmall,
                color = if (isNext) c.ember else c.textMuted,
                fontWeight = FontWeight.Bold,
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(bagColorOf(slot.slot.bagColorTag))
                .padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Text(
                slot.slot.bagLabel,
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            order.customer.name.trim().substringBefore(' '),
            style = MaterialTheme.typography.titleSmall,
            color = c.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            order.drop.area,
            style = MaterialTheme.typography.bodySmall,
            color = c.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        StatusChip(order.status)
        if (!isNext && !slot.isDelivered && order.status != OrderStatus.CANCELLED) {
            TextButton(
                onClick = { onMakeNext(order.id) },
                modifier = Modifier.heightIn(min = 48.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp),
            ) {
                Text(
                    tr(S.BATCH_MAKE_NEXT),
                    style = MaterialTheme.typography.labelMedium,
                    color = c.ember,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                )
            }
        }
    }
}

@Composable
private fun StatusChip(status: OrderStatus) {
    val c = SandosTheme.colors
    val (text, fg, bg) = when (status) {
        OrderStatus.DELIVERED -> Triple(bi("Delivered ✓", "டெலிவர் ஆச்சு ✓"), c.emerald, c.emeraldSoft)
        OrderStatus.ARRIVED_AT_DROP -> Triple(bi("At door", "வாசல்ல"), c.ember, c.emberSoft)
        OrderStatus.PICKED_UP -> Triple(bi("Picked up", "எடுத்தாச்சு"), c.emerald, c.emeraldSoft)
        OrderStatus.CANCELLED -> Triple(bi("Cancelled", "ரத்து"), c.crimson, c.crimsonSoft)
        else -> Triple(bi("To pick up", "எடுக்கணும்"), c.amber, c.amberSoft)
    }
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = fg,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Preview(showBackground = true, widthDp = 380)
@Composable
private fun BatchedDeliveryTimelineCardPreview() {
    SandosRiderTheme {
        CompositionLocalProvider(LocalLang provides Lang.EN) {
            val now = System.currentTimeMillis()
            val offer = DemoFixturesV11.corridorBatchOffer(now)
            val batch = BatchOrderCoordinator.start(DemoFixturesV11.BATCH_ID, offer.batch)
            val wait = WaitPayCalculator.compute(now - 8 * 60_000L - 15_000L, null, now)
            BatchedDeliveryTimelineCard(
                batch = batch,
                waitPay = wait,
                onFocus = {},
                onMakeNext = {},
                modifier = Modifier.padding(12.dp),
            )
        }
    }
}
