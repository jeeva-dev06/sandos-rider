package com.sandos.rider.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.TwoWheeler
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.HeadsetMic
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material3.OutlinedButton
import com.sandos.rider.data.api.BagColorTag
import com.sandos.rider.data.api.RelayStatus
import com.sandos.rider.ui.components.BatchedDeliveryTimelineCard
import com.sandos.rider.ui.components.BreakdownRelaySheet
import com.sandos.rider.ui.components.GateNoteCard
import com.sandos.rider.ui.components.GateNotesSheet
import com.sandos.rider.ui.components.ManagerEscalationSheet
import com.sandos.rider.ui.components.UnreachableProtocolSheet
import com.sandos.rider.ui.components.bagColorOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sandos.rider.data.api.Branch
import com.sandos.rider.data.api.Customer
import com.sandos.rider.data.api.DeliveryPreset
import com.sandos.rider.data.api.DropAddress
import com.sandos.rider.data.api.GeoPoint
import com.sandos.rider.data.api.ItemFlag
import com.sandos.rider.data.api.KitchenStatus
import com.sandos.rider.data.api.OrderItem
import com.sandos.rider.data.api.OrderStatus
import com.sandos.rider.data.api.PaymentMode
import com.sandos.rider.data.api.RiderOrder
import com.sandos.rider.domain.DeliveryContext
import com.sandos.rider.domain.DeliveryError
import com.sandos.rider.domain.toStringKey
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.RiderAction
import com.sandos.rider.ui.RiderUiState
import com.sandos.rider.ui.components.BagChecklistCard
import com.sandos.rider.ui.components.RiderQuickCommBar
import com.sandos.rider.ui.components.SlideToConfirmBar
import com.sandos.rider.ui.theme.SandosRiderTheme
import com.sandos.rider.ui.theme.SandosTheme
import com.sandos.rider.util.Format

private data class SlideConfig(val label: S, val action: RiderAction, val enabled: Boolean)

private fun stepIndex(status: OrderStatus): Int = when (status) {
    OrderStatus.ASSIGNED, OrderStatus.AT_KITCHEN -> 0
    OrderStatus.PICKED_UP -> 1
    OrderStatus.ARRIVED_AT_DROP -> 2
    OrderStatus.DELIVERED -> 3
    OrderStatus.CANCELLED -> 0
}

private fun presetKey(p: DeliveryPreset): S = when (p) {
    DeliveryPreset.LEAVE_AT_GATE -> S.PRESET_LEAVE_AT_GATE
    DeliveryPreset.DONT_RING_BELL -> S.PRESET_DONT_RING
    DeliveryPreset.CALL_ON_ARRIVAL -> S.PRESET_CALL_ON_ARRIVAL
    DeliveryPreset.LEAVE_WITH_SECURITY -> S.PRESET_SECURITY
    DeliveryPreset.CONTACTLESS -> S.PRESET_CONTACTLESS
}

/**
 * The live delivery flow: stepper, order context, bag check, comm bar and the slide-to-confirm dock.
 * Renders [PinDeliverySheet] when `state.showPinSheet` is set.
 */
@Composable
fun ActiveDeliveryScreen(
    state: RiderUiState,
    onAction: (RiderAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = SandosTheme.colors
    val order = state.activeOrder
    val delivery = state.delivery
    var gateSheetOpen by remember { mutableStateOf(false) }
    var helpSheetOpen by remember { mutableStateOf(false) }
    var relaySheetOpen by remember { mutableStateOf(false) }
    val relay = state.relay
    val relayLive = relay != null && (relay.status == RelayStatus.REQUESTING_RELAY || relay.status == RelayStatus.RELAY_ASSIGNED)
    if (order == null || delivery == null) {
        // A finished bag relay still shows its success state until dismissed.
        if (relay?.status == RelayStatus.HANDED_OVER) {
            BreakdownRelaySheet(
                relay = relay,
                hasActiveOrder = false,
                sosSentAtMs = state.sosSentAtMs,
                managerPhone = state.rider?.managerPhone.orEmpty(),
                onAction = onAction,
                onDismiss = { onAction(RiderAction.DismissRelay) },
            )
        }
        Column(
            modifier = modifier.fillMaxSize().background(c.canvas).padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(110.dp).clip(CircleShape).background(c.cardElevated).border(1.dp, c.hairline, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.TwoWheeler, null, tint = c.textMuted, modifier = Modifier.size(52.dp))
            }
            Spacer(Modifier.height(18.dp))
            Text(
                tr(S.NO_ACTIVE_ORDER),
                style = MaterialTheme.typography.titleLarge,
                color = c.textSecondary,
                textAlign = TextAlign.Center,
            )
        }
        return
    }

    val status = delivery.status
    val batch = state.batch
    val focusedSlot = batch?.slot(order.id)
    val bagColorOk = batch == null || !batch.isBatched || focusedSlot?.bagColorVerified != false
    val preKitchenExit = status == OrderStatus.ASSIGNED || status == OrderStatus.AT_KITCHEN
    val slide: SlideConfig? = when (status) {
        OrderStatus.ASSIGNED -> SlideConfig(S.SLIDE_REACHED_COUNTER, RiderAction.ReachedKitchen, true)
        OrderStatus.AT_KITCHEN -> SlideConfig(S.SLIDE_PICKED_UP, RiderAction.ConfirmPickup, delivery.bagVerified && bagColorOk)
        OrderStatus.PICKED_UP -> SlideConfig(S.SLIDE_ARRIVED, RiderAction.ConfirmArrived, true)
        OrderStatus.ARRIVED_AT_DROP -> SlideConfig(S.SLIDE_DELIVER, RiderAction.OpenPinSheet, true)
        else -> null
    }
    val navTarget = if (preKitchenExit) GeoPoint(order.branch.lat, order.branch.lng) else GeoPoint(order.drop.lat, order.drop.lng)
    val navLabel = if (preKitchenExit) order.branch.name else order.customer.name

    Column(modifier.fillMaxSize().background(c.canvas)) {
        DeliveryStepper(stepIndex(status))

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(order.orderNumber, style = SandosTheme.numeric.medium, color = c.textSecondary, modifier = Modifier.weight(1f))
                if (preKitchenExit) KdsChip(order)
            }

            if (batch != null) {
                BatchedDeliveryTimelineCard(
                    batch = batch,
                    waitPay = state.waitPay,
                    onFocus = { onAction(RiderAction.FocusOrder(it)) },
                    onMakeNext = { onAction(RiderAction.SetNextDrop(it)) },
                )
            }

            Text(order.customer.name, style = MaterialTheme.typography.headlineMedium, color = c.textPrimary, fontWeight = FontWeight.ExtraBold)

            AddressCard(order)
            if (!preKitchenExit) {
                GateNoteCard(notes = state.gateNotes, onOpen = { gateSheetOpen = true })
            }
            TagRow(order)
            PaymentBanner(order)

            if (preKitchenExit) {
                KdsStatusLine(order)
                BagChecklistCard(
                    items = order.items,
                    checkedIds = delivery.checkedItemIds,
                    noCutlery = order.noCutlery,
                    onToggle = { onAction(RiderAction.ToggleBagItem(it)) },
                )
                Button(
                    onClick = { onAction(RiderAction.ConfirmBag) },
                    enabled = delivery.allItemsChecked && !delivery.bagVerified && !state.actionBusy,
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = c.emerald,
                        contentColor = if (c.isDark) c.canvas else Color.White,
                        disabledContainerColor = c.cardElevated,
                        disabledContentColor = c.textMuted,
                    ),
                ) {
                    if (delivery.bagVerified) {
                        Icon(Icons.Rounded.Check, null, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(tr(S.BAG_CONFIRM), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                }
                if (batch != null && batch.isBatched && focusedSlot != null && !focusedSlot.bagColorVerified) {
                    BagColorPicker(onPick = { onAction(RiderAction.VerifyBagColor(order.id, it)) })
                }
            }

            if (status == OrderStatus.ARRIVED_AT_DROP) {
                OutlinedButton(
                    onClick = { onAction(RiderAction.StartUnreachable) },
                    enabled = !state.actionBusy,
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, c.amber),
                ) {
                    Icon(Icons.Rounded.PersonOff, null, tint = c.amber, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(tr(S.UNREACHABLE_START), color = c.textPrimary, style = MaterialTheme.typography.titleSmall)
                }
            }

            RiderQuickCommBar(
                navTarget = navTarget,
                navLabel = navLabel,
                customerPhone = order.customer.phone,
                onQuickChat = { onAction(RiderAction.SendQuickChat(it)) },
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { helpSheetOpen = true },
                    modifier = Modifier.weight(1f).height(56.dp),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, c.hairline),
                ) {
                    Icon(Icons.Rounded.HeadsetMic, null, tint = c.ember, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr(S.ESCALATE_TITLE), color = c.textPrimary, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
                OutlinedButton(
                    onClick = { relaySheetOpen = true },
                    modifier = Modifier.weight(1f).height(56.dp),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, if (relayLive) c.amber else c.hairline),
                ) {
                    Icon(Icons.Rounded.Build, null, tint = c.amber, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr(S.SOS_TITLE), color = c.textPrimary, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }

            state.deliveryError?.let { err ->
                if (!state.showPinSheet) {
                    Text(tr(err.toStringKey()), style = MaterialTheme.typography.bodyMedium, color = c.crimson, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (slide != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(c.card)
                    .border(BorderStroke(1.dp, c.hairline))
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (status == OrderStatus.AT_KITCHEN && !delivery.bagVerified) {
                    Text(tr(S.ERR_BAG_NOT_VERIFIED), style = MaterialTheme.typography.labelMedium, color = c.textMuted)
                }
                SlideToConfirmBar(
                    label = tr(slide.label),
                    onConfirmed = { onAction(slide.action) },
                    enabled = slide.enabled && !state.actionBusy,
                    resetKey = status,
                )
            }
        }
    }

    if (state.showPinSheet) {
        PinDeliverySheet(
            order = order,
            delivery = delivery,
            error = state.deliveryError,
            onAction = onAction,
            onDismiss = { onAction(RiderAction.DismissPinSheet) },
        )
    }

    state.unreachable?.takeIf { it.orderId == order.id }?.let { protocol ->
        UnreachableProtocolSheet(
            state = protocol,
            nowMs = state.nowMs,
            customerPhone = order.customer.phone,
            onAction = onAction,
            onDismiss = { onAction(RiderAction.CancelUnreachable) },
        )
    }

    if (gateSheetOpen) {
        GateNotesSheet(
            buildingName = state.gateNotes.firstOrNull()?.buildingName ?: order.drop.line1,
            notes = state.gateNotes,
            onSave = { tags, note ->
                onAction(RiderAction.SaveGateNote(tags, note))
                gateSheetOpen = false
            },
            onDismiss = { gateSheetOpen = false },
        )
    }

    if (helpSheetOpen) {
        ManagerEscalationSheet(
            managerName = state.rider?.managerName.orEmpty(),
            managerPhone = state.rider?.managerPhone.orEmpty(),
            orderNumber = order.orderNumber,
            status = state.escalation,
            onSend = { onAction(RiderAction.SendEscalation(it)) },
            onDismiss = { helpSheetOpen = false },
        )
    }

    if (relaySheetOpen || relayLive) {
        BreakdownRelaySheet(
            relay = relay,
            hasActiveOrder = true,
            sosSentAtMs = state.sosSentAtMs,
            managerPhone = state.rider?.managerPhone.orEmpty(),
            onAction = onAction,
            onDismiss = {
                relaySheetOpen = false
                if (relay?.status != RelayStatus.RELAY_ASSIGNED) onAction(RiderAction.DismissRelay)
            },
        )
    }
}

/** Rider taps the colour of the bag in hand; the view-model refuses a mismatch (ORANGE vs TEAL). */
@Composable
private fun BagColorPicker(onPick: (BagColorTag) -> Unit) {
    val c = SandosTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(tr(S.BAG_COLOR_CONFIRM), style = MaterialTheme.typography.titleSmall, color = c.textPrimary, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (tag in BagColorTag.entries) {
                val tint = bagColorOf(tag)
                Button(
                    onClick = { onPick(tag) },
                    modifier = Modifier.weight(1f).height(56.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = tint, contentColor = Color.White),
                ) {
                    Text(
                        tr(if (tag == BagColorTag.TEAL) S.BAG_TEAL else S.BAG_ORANGE),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- stepper

@Composable
private fun DeliveryStepper(current: Int) {
    val c = SandosTheme.colors
    val labels = listOf(S.STEP_PICKUP, S.STEP_EN_ROUTE, S.STEP_AT_DOOR, S.STEP_DONE)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(c.card)
            .border(BorderStroke(1.dp, c.hairline))
            .padding(horizontal = 8.dp, vertical = 14.dp),
    ) {
        labels.forEachIndexed { i, key ->
            val done = i < current || current == 3
            val active = i == current && current != 3
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (i == 0) Spacer(Modifier.weight(1f)) else Connector(filled = i <= current, modifier = Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    done -> c.emerald
                                    active -> c.ember
                                    else -> c.cardElevated
                                },
                            )
                            .then(if (!done && !active) Modifier.border(1.dp, c.hairline, CircleShape) else Modifier),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (done) {
                            Icon(Icons.Rounded.Check, null, tint = if (c.isDark) c.canvas else Color.White, modifier = Modifier.size(20.dp))
                        } else {
                            Text(
                                (i + 1).toString(),
                                style = SandosTheme.numeric.small,
                                color = if (active) c.onEmber else c.textMuted,
                            )
                        }
                    }
                    if (i == labels.lastIndex) Spacer(Modifier.weight(1f)) else Connector(filled = i < current, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    tr(key),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (active) c.ember else if (done) c.textPrimary else c.textMuted,
                    fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                )
            }
        }
    }
}

@Composable
private fun Connector(filled: Boolean, modifier: Modifier) {
    val c = SandosTheme.colors
    val fill by animateFloatAsState(if (filled) 1f else 0f, tween(500), label = "connector")
    Box(modifier.height(4.dp).clip(CircleShape).background(c.hairline)) {
        Box(Modifier.fillMaxWidth(fill).height(4.dp).background(c.ember))
    }
}

// ---------------------------------------------------------------- KDS

@Composable
private fun kdsText(order: RiderOrder): String = when (order.kitchenStatus) {
    KitchenStatus.READY -> tr(S.KDS_READY)
    KitchenStatus.QUEUED -> tr(S.KDS_QUEUED)
    KitchenStatus.PREPARING, KitchenStatus.PACKING -> {
        val fallback = if (order.kitchenStatus == KitchenStatus.PACKING) S.KDS_PACKING else S.KDS_PREPARING
        val base = order.kitchenStage ?: tr(fallback)
        order.kitchenEtaSec?.let { base + " · " + tr(S.KDS_READY_IN, Format.minutesCeil(it)) } ?: base
    }
}

@Composable
private fun rememberPulse(): Float {
    val t = rememberInfiniteTransition(label = "kdsPulse")
    return t.animateFloat(0.45f, 1f, infiniteRepeatable(tween(850), RepeatMode.Reverse), label = "kdsA").value
}

@Composable
private fun KdsChip(order: RiderOrder) {
    val c = SandosTheme.colors
    val ready = order.kitchenStatus == KitchenStatus.READY
    val a = if (ready) rememberPulse() else 1f
    val fg = if (ready) c.emerald else if (order.kitchenStatus == KitchenStatus.QUEUED) c.textSecondary else c.amber
    Text(
        kdsText(order),
        style = MaterialTheme.typography.labelMedium,
        color = fg,
        fontWeight = FontWeight.ExtraBold,
        modifier = Modifier
            .alpha(a)
            .clip(CircleShape)
            .background(if (ready) c.emeraldSoft else c.cardElevated)
            .border(1.dp, fg.copy(alpha = 0.45f), CircleShape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
private fun KdsStatusLine(order: RiderOrder) {
    val c = SandosTheme.colors
    val ready = order.kitchenStatus == KitchenStatus.READY
    val a = if (ready) rememberPulse() else 1f
    val fg = if (ready) c.emerald else if (order.kitchenStatus == KitchenStatus.QUEUED) c.textSecondary else c.amber
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (ready) c.emeraldSoft else c.cardElevated)
            .border(1.dp, fg.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(12.dp).alpha(a).background(fg, CircleShape))
        Spacer(Modifier.width(10.dp))
        Text(
            kdsText(order),
            style = MaterialTheme.typography.titleMedium,
            color = fg,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.alpha(a),
        )
    }
}

// ---------------------------------------------------------------- body pieces

@Composable
private fun AddressCard(order: RiderOrder) {
    val c = SandosTheme.colors
    val d = order.drop
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.card)
            .border(1.dp, c.hairline, shape)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (d.apartment.isNotBlank()) {
            Text(d.apartment, style = MaterialTheme.typography.titleLarge, color = c.textPrimary, fontWeight = FontWeight.ExtraBold)
        }
        if (d.landmark.isNotBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.LocationOn, null, tint = c.ember, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(d.landmark, style = MaterialTheme.typography.bodyLarge, color = c.ember, fontWeight = FontWeight.SemiBold)
            }
        }
        Text(d.line1, style = MaterialTheme.typography.bodyLarge, color = c.textSecondary)
        Text(d.area, style = MaterialTheme.typography.bodyMedium, color = c.textMuted)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagRow(order: RiderOrder) {
    val c = SandosTheme.colors
    if (order.presets.isEmpty() && !order.noCutlery) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        order.presets.forEach { p ->
            Tag(tr(presetKey(p)), c.emberSoft, c.ember)
        }
        if (order.noCutlery) Tag(tr(S.NO_CUTLERY), c.cardElevated, c.textSecondary)
    }
}

@Composable
private fun Tag(text: String, bg: Color, fg: Color) {
    val c = SandosTheme.colors
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = fg,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, if (bg == c.cardElevated) c.hairline else fg.copy(alpha = 0.35f), CircleShape)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
private fun PaymentBanner(order: RiderOrder) {
    val c = SandosTheme.colors
    if (order.paymentMode == PaymentMode.COD) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(c.amberSoft)
                .border(2.dp, c.amber, RoundedCornerShape(22.dp))
                .padding(horizontal = 18.dp, vertical = 20.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                tr(S.COD_COLLECT, Format.rupees(order.codAmount)),
                style = SandosTheme.numeric.large,
                color = c.amber,
            )
        }
    } else {
        Text(
            tr(S.PREPAID),
            style = MaterialTheme.typography.labelLarge,
            color = c.emerald,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier
                .clip(CircleShape)
                .background(c.emeraldSoft)
                .border(1.dp, c.emerald.copy(alpha = 0.5f), CircleShape)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

// ---------------------------------------------------------------- preview

@Preview(showBackground = true, heightDp = 900)
@Composable
private fun ActiveDeliveryPreview() {
    val order = RiderOrder(
        id = "ord1",
        orderNumber = "#SD-1042",
        status = OrderStatus.AT_KITCHEN,
        kitchenStatus = KitchenStatus.PREPARING,
        kitchenStage = "Grilling",
        kitchenEtaSec = 230,
        branch = Branch("b1", "Sandos Thoraipakkam", "OMR", 12.94, 80.24),
        customer = Customer("Priya Raman", "9000000001"),
        drop = DropAddress("12, Lake View Rd", "Block B, Flat 4C", "Near Metro Pillar 14", "Perungudi", 12.96, 80.25),
        items = listOf(
            OrderItem("i1", "Chicken Burger", 2, setOf(ItemFlag.HOT_FOOD)),
            OrderItem("i2", "Peri Peri Fries", 1),
        ),
        paymentMode = PaymentMode.COD,
        codAmount = 480,
        orderTotal = 480,
        distanceKm = 3.4,
        payout = 62,
        presets = listOf(DeliveryPreset.CALL_ON_ARRIVAL, DeliveryPreset.DONT_RING_BELL),
        noCutlery = true,
        contactlessAllowed = true,
    )
    val delivery = DeliveryContext(
        orderId = order.id,
        status = OrderStatus.AT_KITCHEN,
        paymentMode = order.paymentMode,
        codAmount = order.codAmount,
        contactlessAllowed = true,
        pinSha256 = null,
        itemIds = order.items.map { it.id },
        checkedItemIds = setOf("i1"),
    )
    SandosRiderTheme(darkTheme = true) {
        ActiveDeliveryScreen(
            state = RiderUiState(activeOrder = order, delivery = delivery, deliveryError = DeliveryError.BAG_NOT_VERIFIED),
            onAction = {},
        )
    }
}
