package com.sandos.rider.ui.screens

import com.sandos.rider.ui.components.OrderTokenText
import com.sandos.rider.ui.components.QrCodeImage


import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import org.jetbrains.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sandos.rider.PlatformActions
import com.sandos.rider.PlatformClock
import com.sandos.rider.PlatformConfig
import com.sandos.rider.data.api.Branch
import com.sandos.rider.data.api.CashShift
import com.sandos.rider.data.api.CodLedgerEntry
import com.sandos.rider.data.api.Customer
import com.sandos.rider.data.api.DropAddress
import com.sandos.rider.data.api.OrderItem
import com.sandos.rider.data.api.OrderStatus
import com.sandos.rider.data.api.PaymentCollectedMode
import com.sandos.rider.data.api.PaymentMode
import com.sandos.rider.data.api.RiderOrder
import com.sandos.rider.data.api.RiderProfile
import com.sandos.rider.data.api.ShiftStatus
import com.sandos.rider.domain.CodVaultCalculator
import com.sandos.rider.domain.DenominationCount
import com.sandos.rider.domain.UpiPayment
import com.sandos.rider.domain.VaultLevel
import com.sandos.rider.domain.VaultSummary
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.LocalLang
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.bi
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.RiderAction
import com.sandos.rider.ui.RiderUiState
import com.sandos.rider.ui.components.EmberGradientButton
import com.sandos.rider.ui.components.IntelligencePill
import com.sandos.rider.ui.components.QrCodeImage
import com.sandos.rider.ui.components.RiderHapticEvent
import com.sandos.rider.ui.components.RiderHaptics
import com.sandos.rider.ui.components.RiderPillShape
import com.sandos.rider.ui.components.SandosSurfaceCard
import com.sandos.rider.ui.components.softShadow
import com.sandos.rider.ui.theme.SandosRiderTheme
import com.sandos.rider.ui.theme.SandosTheme
import com.sandos.rider.ui.theme.tabular
import com.sandos.rider.util.Format

/**
 * Fintech-Grade Cash Vault:
 * - Hero Vault Card with glowing segmented gauge & 3-stat strip (UPI Flipped, Cash Orders, UPI Orders)
 * - Active Order Doorstep UPI QR card
 * - "Settle Cash at Branch" CTA opening Cashier Handover Sheet with denomination counter
 * - Scannable Shift Ledger rows with compact right-aligned "Cash | UPI" pill
 */
@Composable
fun CashVaultScreen(
    state: RiderUiState,
    onAction: (RiderAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = SandosTheme.colors
    val shift = state.cashShift
    var showUpiSheet by rememberSaveable { mutableStateOf(false) }
    var showHandoverSheet by rememberSaveable { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(c.canvas),
    ) {
        if (shift == null) {
            VaultEmptyState(onRefresh = { onAction(RiderAction.Refresh) })
        } else {
            val summary = state.vault ?: summaryFor(shift)
            LaunchedEffect(summary.level) {
                if (summary.level == VaultLevel.OVER_LIMIT) {
                    RiderHaptics.trigger(RiderHapticEvent.CASH_LIMIT_WARNING)
                }
            }
            val activeCod = state.activeOrder?.takeIf { it.hasCodDue }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item(key = "header") {
                    VaultHeader(onRefresh = { onAction(RiderAction.Refresh) })
                }
                item(key = "hero") {
                    FintechCashHeroCard(
                        summary = summary,
                        onSettleClick = { showHandoverSheet = true },
                    )
                }
                if (activeCod != null) {
                    item(key = "upi") {
                        DoorstepUpiCard(order = activeCod, onOpen = { showUpiSheet = true })
                    }
                }
                item(key = "ledger_title") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(tr(S.CASH_LEDGER), style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
                        Text(
                            text = "${shift.ledger.size} ${tr(S.STAT_TRIPS)}",
                            style = SandosTheme.numeric.small,
                            color = c.textMuted,
                        )
                    }
                }
                if (shift.ledger.isEmpty()) {
                    item(key = "ledger_empty") { LedgerEmptyCard() }
                } else {
                    items(items = shift.ledger.asReversed(), key = { it.orderId }) { entry ->
                        CompactLedgerRow(
                            entry = entry,
                            editable = shift.status == ShiftStatus.OPEN,
                            onFlip = { mode -> onAction(RiderAction.FlipLedgerMode(entry.orderId, mode)) },
                        )
                    }
                }
                item(key = "spacer") { Spacer(Modifier.height(12.dp)) }
            }

            if (showUpiSheet && activeCod != null) {
                DoorstepUpiSheet(
                    order = activeCod,
                    onConfirmReceived = {
                        onAction(RiderAction.SelectPayment(PaymentCollectedMode.COD_UPI))
                        showUpiSheet = false
                    },
                    onDismiss = { showUpiSheet = false },
                )
            }

            if (showHandoverSheet) {
                CashierHandoverSheet(
                    shift = shift,
                    riderId = state.rider?.id.orEmpty(),
                    onDismiss = { showHandoverSheet = false },
                )
            }
        }
    }
}

@Composable
private fun VaultHeader(onRefresh: () -> Unit) {
    val c = SandosTheme.colors
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(tr(S.TAB_CASH), style = MaterialTheme.typography.headlineMedium, color = c.textPrimary)
            Text(
                bi("Every rupee, accounted for", "ஒவ்வொரு ரூபாயும் கணக்குல"),
                style = MaterialTheme.typography.bodyMedium,
                color = c.textSecondary,
            )
        }
        IconButton(
            onClick = onRefresh,
            modifier = Modifier
                .size(46.dp)
                .softShadow(2.dp, CircleShape)
                .clip(CircleShape)
                .background(c.card)
                .border(1.dp, c.hairline, CircleShape),
        ) {
            Icon(Icons.Rounded.Refresh, contentDescription = tr(S.REFRESH), tint = c.textPrimary)
        }
    }
}

@Composable
private fun FintechCashHeroCard(
    summary: VaultSummary,
    onSettleClick: () -> Unit,
) {
    val c = SandosTheme.colors
    val levelColor by animateColorAsState(
        targetValue = when (summary.level) {
            VaultLevel.SAFE -> c.emerald
            VaultLevel.NEAR_LIMIT -> c.amber
            VaultLevel.OVER_LIMIT -> c.crimson
        },
        label = "vaultLevelColor",
    )
    val fill by animateFloatAsState(
        targetValue = summary.fillFraction.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 650),
        label = "vaultFill",
    )

    val gaugeLabel = when (summary.level) {
        VaultLevel.SAFE -> tr(S.CASH_SAFE_GAUGE, Format.rupees(summary.cashInHand), Format.rupees(summary.threshold))
        VaultLevel.NEAR_LIMIT -> tr(S.CASH_NEAR_GAUGE, Format.rupees(summary.cashInHand), Format.rupees(summary.threshold))
        VaultLevel.OVER_LIMIT -> tr(S.CASH_OVER_GAUGE, Format.rupees(summary.cashInHand), Format.rupees(summary.threshold))
    }

    SandosSurfaceCard(color = c.cardElevated, padding = 18.dp, elevation = 4.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Segmented Ring Gauge
            Box(modifier = Modifier.size(88.dp), contentAlignment = Alignment.Center) {
                val trackColor = c.cardSunken
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = 9.dp.toPx()
                    val inset = stroke / 2f
                    val arcSize = Size(size.width - stroke, size.height - stroke)
                    // Background segmented ticks
                    drawArc(
                        color = trackColor,
                        startAngle = 135f,
                        sweepAngle = 270f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                    // Active glowing arc
                    drawArc(
                        color = levelColor.copy(alpha = 0.25f),
                        startAngle = 135f,
                        sweepAngle = 270f * fill,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = stroke + 4.dp.toPx(), cap = StrokeCap.Round),
                    )
                    drawArc(
                        color = levelColor,
                        startAngle = 135f,
                        sweepAngle = 270f * fill,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "${(fill * 100).toInt()}%",
                        style = SandosTheme.numeric.medium,
                        color = levelColor,
                    )
                    Text(
                        text = bi("CAP", "வரம்பு"),
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textMuted,
                    )
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(tr(S.CASH_IN_HAND), style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
                Text(
                    text = Format.rupees(summary.cashInHand),
                    style = SandosTheme.numeric.hero.copy(fontSize = 36.sp, lineHeight = 40.sp),
                    color = c.textPrimary,
                    maxLines = 1,
                )
                IntelligencePill(
                    text = gaugeLabel,
                    tint = levelColor,
                    background = levelColor.copy(alpha = 0.16f),
                )
            }
        }

        // Segmented linear bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RiderPillShape)
                .background(c.cardSunken),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            val segments = 8
            val activeSegments = (fill * segments).toInt().coerceIn(0, segments)
            repeat(segments) { idx ->
                val segColor = when {
                    idx < activeSegments -> levelColor
                    else -> c.hairline.copy(alpha = 0.5f)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RiderPillShape)
                        .background(segColor),
                )
            }
        }

        if (summary.level == VaultLevel.OVER_LIMIT) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.amberSoft)
                    .border(1.dp, c.amber.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = c.amber, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    tr(S.CASH_LIMIT_WARNING, Format.rupees(summary.threshold)),
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = c.textPrimary,
                )
            }
        }

        Box(Modifier.fillMaxWidth().height(1.dp).background(c.hairline))

        // Compact 3-stat strip
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            VaultStatCell(
                label = tr(S.CASH_UPI_FLIPPED),
                value = Format.rupees(summary.upiCollected),
                tint = c.emerald,
                modifier = Modifier.weight(1.2f),
            )
            Box(Modifier.width(1.dp).height(26.dp).background(c.hairline))
            VaultStatCell(
                label = tr(S.CASH_CASH_ORDERS),
                value = summary.cashOrders.toString(),
                tint = c.textPrimary,
                modifier = Modifier.weight(1f),
            )
            Box(Modifier.width(1.dp).height(26.dp).background(c.hairline))
            VaultStatCell(
                label = tr(S.CASH_UPI_ORDERS),
                value = summary.upiOrders.toString(),
                tint = c.ember,
                modifier = Modifier.weight(1f),
            )
        }

        EmberGradientButton(
            text = tr(S.CASH_SETTLE),
            icon = Icons.Rounded.Storefront,
            height = 52.dp,
            onClick = onSettleClick,
        )
    }
}

@Composable
private fun VaultStatCell(label: String, value: String, tint: Color, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = SandosTheme.numeric.medium, color = tint, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = SandosTheme.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CompactLedgerRow(
    entry: CodLedgerEntry,
    editable: Boolean,
    onFlip: (PaymentCollectedMode) -> Unit,
) {
    val c = SandosTheme.colors
    SandosSurfaceCard(color = c.card, padding = 14.dp, elevation = 1.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OrderTokenText(entry.orderNumber, style = SandosTheme.numeric.small, color = c.textPrimary)
                    Text(Format.timeOfDay(entry.collectedAt), style = SandosTheme.numeric.micro, color = c.textMuted)
                }
                Text(
                    entry.customerName,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(Format.rupees(entry.amount), style = SandosTheme.numeric.medium, color = c.textPrimary)
                if (entry.mode == PaymentCollectedMode.PREPAID) {
                    IntelligencePill(tr(S.PREPAID), c.emerald, c.emeraldSoft, numeric = false)
                } else {
                    CompactCashUpiPill(selected = entry.mode, enabled = editable, onSelect = onFlip)
                }
            }
        }
    }
}

@Composable
private fun CompactCashUpiPill(
    selected: PaymentCollectedMode,
    enabled: Boolean,
    onSelect: (PaymentCollectedMode) -> Unit,
) {
    val c = SandosTheme.colors
    Row(
        modifier = Modifier
            .clip(RiderPillShape)
            .background(c.cardSunken)
            .border(1.dp, c.hairline, RiderPillShape)
            .padding(2.dp),
    ) {
        listOf(
            PaymentCollectedMode.COD_CASH to tr(S.PAY_CASH),
            PaymentCollectedMode.COD_UPI to "UPI",
        ).forEach { (mode, label) ->
            val on = selected == mode
            val bg = when {
                on && mode == PaymentCollectedMode.COD_CASH -> c.emeraldSoft
                on -> c.emberSoft
                else -> Color.Transparent
            }
            val fg = when {
                on && mode == PaymentCollectedMode.COD_CASH -> c.emerald
                on -> c.ember
                else -> c.textMuted
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = fg,
                fontWeight = if (on) FontWeight.ExtraBold else FontWeight.Medium,
                modifier = Modifier
                    .clip(RiderPillShape)
                    .background(bg)
                    .clickable(enabled = enabled && !on) { onSelect(mode) }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
    }
}

// ---------------------------------------------------------------- Cashier Handover Sheet + Denomination Counter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CashierHandoverSheet(
    shift: CashShift,
    riderId: String,
    onDismiss: () -> Unit,
) {
    val c = SandosTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val payload = remember(shift.shiftId, shift.settlementCode, shift.cashInHand, riderId) {
        CodVaultCalculator.settlementPayload(shift, riderId)
    }
    var count by remember(shift.cashInHand) { mutableStateOf(DenominationCount()) }
    val counted = count.total
    val delta = count.delta(shift.cashInHand)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = c.canvas,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Storefront, null, tint = c.ember, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr(S.CASH_SETTLE), style = MaterialTheme.typography.titleLarge, color = c.textPrimary, modifier = Modifier.weight(1f))
                ShiftStatusChip(shift.status)
            }

            // Settlement Code + QR Card
            SandosSurfaceCard(color = c.card, padding = 16.dp) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = shift.settlementCode,
                        style = SandosTheme.numeric.large.copy(fontFamily = FontFamily.Monospace, letterSpacing = 4.sp),
                        color = c.textPrimary,
                    )
                    Spacer(Modifier.height(10.dp))
                    QrCodeImage(content = payload, size = 168.dp)
                    Spacer(Modifier.height(8.dp))
                    Text(tr(S.CASH_SETTLE_HINT), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.hairline))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(bi("Exact cash due", "குடுக்க வேண்டிய கேஷ்"), style = MaterialTheme.typography.titleSmall, color = c.textSecondary)
                    Text(Format.rupees(shift.cashInHand), style = SandosTheme.numeric.large, color = c.ember)
                }
            }

            // Denomination Breakdown Note Counter
            SandosSurfaceCard(color = c.card, padding = 16.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(tr(S.CASH_NOTE_COUNTER), style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                    TextButton(onClick = { count = DenominationCount.suggestForAmount(shift.cashInHand) }) {
                        Icon(Icons.Rounded.AutoFixHigh, null, tint = c.ember, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(bi("Auto-fill", "நிரப்பு"), color = c.ember, style = MaterialTheme.typography.labelLarge)
                    }
                }

                DenomRow(label = "₹500", qty = count.notes500, subtotal = count.notes500 * 500, onMinus = { count = count.decrement(500) }, onPlus = { count = count.increment(500) })
                DenomRow(label = "₹200", qty = count.notes200, subtotal = count.notes200 * 200, onMinus = { count = count.decrement(200) }, onPlus = { count = count.increment(200) })
                DenomRow(label = "₹100", qty = count.notes100, subtotal = count.notes100 * 100, onMinus = { count = count.decrement(100) }, onPlus = { count = count.increment(100) })
                DenomRow(label = "₹50", qty = count.notes50, subtotal = count.notes50 * 50, onMinus = { count = count.decrement(50) }, onPlus = { count = count.increment(50) })
                DenomRow(label = bi("Coins", "சில்லறை"), qty = count.coins, subtotal = count.coins, onMinus = { count = count.decrement(1, by = 5) }, onPlus = { count = count.increment(1, by = 5) })

                Box(Modifier.fillMaxWidth().height(1.dp).background(c.hairline))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = tr(S.CASH_COUNTED_TOTAL, Format.rupees(counted)),
                        style = SandosTheme.numeric.medium,
                        color = if (delta == 0 && shift.cashInHand > 0) c.emerald else c.textPrimary,
                    )
                    val deltaText = when {
                        delta == 0 -> bi("Exact match ✓", "சரி ✓")
                        delta > 0 -> "+${Format.rupees(delta)}"
                        else -> Format.rupees(delta)
                    }
                    val deltaTint = if (delta == 0) c.emerald else c.amber
                    IntelligencePill(deltaText, deltaTint, deltaTint.copy(alpha = 0.16f))
                }
            }

            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, c.hairline),
            ) {
                Text(tr(S.CLOSE), style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun DenomRow(
    label: String,
    qty: Int,
    subtotal: Int,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
) {
    val c = SandosTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(label, style = SandosTheme.numeric.small, color = c.textPrimary, modifier = Modifier.width(62.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(c.cardSunken)
                .border(1.dp, c.hairline, RoundedCornerShape(10.dp)),
        ) {
            Box(
                modifier = Modifier.size(36.dp).clickable(enabled = qty > 0, onClick = onMinus),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Remove, null, tint = if (qty > 0) c.textPrimary else c.textMuted, modifier = Modifier.size(16.dp))
            }
            Text(qty.toString(), style = SandosTheme.numeric.small, color = c.textPrimary, modifier = Modifier.widthIn(min = 28.dp), textAlign = TextAlign.Center)
            Box(
                modifier = Modifier.size(36.dp).clickable(onClick = onPlus),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Add, null, tint = c.ember, modifier = Modifier.size(16.dp))
            }
        }
        Spacer(Modifier.weight(1f))
        Text(Format.rupees(subtotal), style = SandosTheme.numeric.small, color = if (subtotal > 0) c.textPrimary else c.textMuted)
    }
}

// ---------------------------------------------------------------- Doorstep UPI Sheet & Cards

@Composable
private fun DoorstepUpiCard(order: RiderOrder, onOpen: () -> Unit) {
    val c = SandosTheme.colors
    SandosSurfaceCard(borderColor = c.ember.copy(alpha = 0.45f), padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.emberSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.QrCode2, contentDescription = null, tint = c.ember, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(bi("Doorstep UPI QR", "வாசல்ல UPI QR"), style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                Text("${order.displayToken} · ${order.customer.name}", style = MaterialTheme.typography.bodySmall, color = c.textSecondary, maxLines = 1)
            }
            Text(Format.rupees(order.effectiveCodAmount), style = SandosTheme.numeric.medium, color = c.amber)
        }
        EmberGradientButton(
            text = bi("Show UPI QR", "UPI QR காட்டு"),
            icon = Icons.Rounded.QrCode2,
            height = 48.dp,
            onClick = onOpen,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DoorstepUpiSheet(
    order: RiderOrder,
    onConfirmReceived: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val c = SandosTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val vpa = order.branch.upiVpa.ifBlank { PlatformConfig.sandosUpiVpa }
    val due = order.effectiveCodAmount
    val uri = remember(vpa, due, order.orderNumber) {
        UpiPayment.buildUri(vpa, PlatformConfig.sandosUpiName, due, order.orderNumber)
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = c.card,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(tr(S.PAY_SCAN_TO_PAY, Format.rupees(due)), style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
            QrCodeImage(content = uri, size = 220.dp)
            if (onConfirmReceived != null) {
                EmberGradientButton(
                    text = tr(S.PAY_UPI_RECEIVED),
                    overrideColor = c.emerald,
                    icon = Icons.Rounded.CheckCircle,
                    onClick = onConfirmReceived,
                )
            }
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, c.hairline),
            ) {
                Text(tr(S.CLOSE), color = c.textPrimary)
            }
        }
    }
}

private fun summaryFor(shift: CashShift): VaultSummary {
    val fromLedger = CodVaultCalculator.summarize(shift.ledger, shift.thresholdAmount)
    if (shift.ledger.isNotEmpty() || (shift.cashInHand == 0 && shift.upiCollected == 0)) return fromLedger
    val serverCash = shift.cashInHand
    val reference = CodVaultCalculator.summarize(
        listOf(CodLedgerEntry("server", "", "", serverCash, PaymentCollectedMode.COD_CASH, 0L)),
        shift.thresholdAmount,
    )
    return fromLedger.copy(
        cashInHand = serverCash,
        upiCollected = shift.upiCollected,
        totalCollected = serverCash + shift.upiCollected,
        level = reference.level,
        fillFraction = reference.fillFraction,
    )
}

@Composable
private fun ShiftStatusChip(status: ShiftStatus) {
    val c = SandosTheme.colors
    val (label, tint) = when (status) {
        ShiftStatus.OPEN -> bi("Open", "திறந்திருக்கு") to c.emerald
        ShiftStatus.SETTLEMENT_PENDING -> bi("Settlement pending", "Settle ஆகணும்") to c.amber
        ShiftStatus.SETTLED -> bi("Settled", "Settle ஆயிடுச்சு") to c.textSecondary
    }
    IntelligencePill(label, tint, tint.copy(alpha = 0.16f), numeric = false)
}

@Composable
private fun LedgerEmptyCard() {
    val c = SandosTheme.colors
    SandosSurfaceCard(color = c.card, padding = 20.dp) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.Inbox, contentDescription = null, tint = c.textMuted, modifier = Modifier.size(34.dp))
            Spacer(Modifier.height(6.dp))
            Text(bi("No COD collections yet this shift", "இந்த shift-ல இன்னும் COD வசூல் இல்ல"), style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
        }
    }
}

@Composable
private fun VaultEmptyState(onRefresh: () -> Unit) {
    val c = SandosTheme.colors
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(68.dp).clip(CircleShape).background(c.emberSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.AccountBalanceWallet, contentDescription = null, tint = c.ember, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(bi("Your cash vault is loading", "உங்க கேஷ் பெட்டி லோட் ஆகுது"), style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = onRefresh,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = c.ember, contentColor = c.onEmber),
        ) {
            Icon(Icons.Rounded.Refresh, null)
            Spacer(Modifier.width(8.dp))
            Text(tr(S.REFRESH))
        }
    }
}

@Preview
@Composable
private fun CashVaultV2Preview() {
    val branch = Branch("br-tpk", "Sandos Thoraipakkam", "OMR", 12.9416, 80.2362, upiVpa = "sandos.thoraipakkam@okicici")
    val base = 1_765_530_000_000L
    val ledger = listOf(
        CodLedgerEntry("o1", "SD-1042", "Ananya Krishnan", 415, PaymentCollectedMode.COD_CASH, base),
        CodLedgerEntry("o2", "SD-1047", "Karthik S", 610, PaymentCollectedMode.COD_CASH, base + 1_800_000),
        CodLedgerEntry("o3", "SD-1051", "Divya M", 455, PaymentCollectedMode.COD_UPI, base + 3_600_000),
    )
    val shift = CodVaultCalculator.applyToShift(
        CashShift("sh-77", base - 3_600_000, 0, settlementCode = "TPK-4F7Q", cashierName = "Lakshmi"),
        ledger,
    )
    SandosRiderTheme(darkTheme = true) {
        CompositionLocalProvider(LocalLang provides Lang.EN) {
            CashVaultScreen(
                state = RiderUiState(
                    rider = RiderProfile("r1", "Karthik R", "9876543210", branch = branch),
                    cashShift = shift,
                    vault = CodVaultCalculator.summarize(shift.ledger, shift.thresholdAmount),
                ),
                onAction = {},
            )
        }
    }
}
