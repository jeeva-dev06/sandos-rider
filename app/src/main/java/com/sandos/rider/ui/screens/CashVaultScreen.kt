package com.sandos.rider.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sandos.rider.BuildConfig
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
import com.sandos.rider.ui.components.QrCodeImage
import com.sandos.rider.ui.theme.SandosRiderTheme
import com.sandos.rider.ui.theme.SandosTheme
import com.sandos.rider.ui.theme.tabular
import com.sandos.rider.util.Format

private val CardShape = RoundedCornerShape(22.dp)

/**
 * Cash Vault tab: cash-in-hand hero with the branch limit meter, doorstep UPI collection,
 * the shift's COD ledger (with cash/UPI correction) and the settlement code for the branch cashier.
 */
@Composable
fun CashVaultScreen(
    state: RiderUiState,
    onAction: (RiderAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SandosTheme.colors
    val shift = state.cashShift
    var showUpiSheet by rememberSaveable { mutableStateOf(false) }

    Box(
        modifier
            .fillMaxSize()
            .background(colors.canvas),
    ) {
        if (shift == null) {
            VaultEmptyState(onRefresh = { onAction(RiderAction.Refresh) })
        } else {
            val summary = state.vault ?: summaryFor(shift)
            val activeCod = state.activeOrder?.takeIf { it.isCod }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item(key = "header") {
                    VaultHeader(onRefresh = { onAction(RiderAction.Refresh) })
                }
                item(key = "hero") { CashHeroCard(summary) }
                if (activeCod != null) {
                    item(key = "upi") {
                        DoorstepUpiCard(order = activeCod, onOpen = { showUpiSheet = true })
                    }
                }
                item(key = "ledger-title") {
                    SectionTitle(
                        text = tr(S.CASH_LEDGER),
                        trailing = bi("${shift.ledger.size} orders", "${shift.ledger.size} orders"),
                    )
                }
                if (shift.ledger.isEmpty()) {
                    item(key = "ledger-empty") { LedgerEmptyCard() }
                } else {
                    items(shift.ledger) { entry ->
                        LedgerRow(
                            entry = entry,
                            editable = shift.status == ShiftStatus.OPEN,
                            onFlip = { mode -> onAction(RiderAction.FlipLedgerMode(entry.orderId, mode)) },
                        )
                    }
                }
                item(key = "settle") {
                    SettlementCard(shift = shift, riderId = state.rider?.id.orEmpty())
                }
                item(key = "bottom-space") { Spacer(Modifier.height(24.dp)) }
            }

            if (showUpiSheet && activeCod != null) {
                val canConfirm = state.delivery?.status == OrderStatus.ARRIVED_AT_DROP
                val confirmUpi: () -> Unit = {
                    onAction(RiderAction.SelectPayment(PaymentCollectedMode.COD_UPI))
                    showUpiSheet = false
                }
                DoorstepUpiQrSheet(
                    order = activeCod,
                    onDismiss = { showUpiSheet = false },
                    onConfirmReceived = if (canConfirm) confirmUpi else null,
                )
            }
        }
    }
}

/**
 * Doorstep UPI collection sheet: the customer scans an NPCI `upi://pay` QR for the exact COD amount.
 * Uses the branch VPA when the order carries one, otherwise the brand default.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DoorstepUpiQrSheet(
    order: RiderOrder,
    onDismiss: () -> Unit,
    onConfirmReceived: (() -> Unit)? = null,
) {
    val colors = SandosTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val vpa = order.branch.upiVpa.ifBlank { BuildConfig.SANDOS_UPI_VPA }
    val payeeName = BuildConfig.SANDOS_UPI_NAME
    val uri = remember(vpa, payeeName, order.codAmount, order.orderNumber) {
        UpiPayment.buildUri(vpa, payeeName, order.codAmount, order.orderNumber)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.card,
        contentColor = colors.textPrimary,
        scrimColor = colors.scrim,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.QrCode2, contentDescription = null, tint = colors.ember, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr(S.PAY_UPI), style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "#${order.orderNumber} · ${order.customer.name}",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = Format.rupees(order.codAmount),
                style = SandosTheme.numeric.hero,
                color = colors.textPrimary,
            )
            Spacer(Modifier.height(16.dp))
            QrCodeImage(content = uri, size = 240.dp)
            Spacer(Modifier.height(14.dp))
            Text(
                text = tr(S.PAY_SCAN_TO_PAY, Format.rupees(order.codAmount)),
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "$payeeName · $vpa",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textMuted,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(20.dp))
            if (onConfirmReceived != null) {
                Button(
                    onClick = onConfirmReceived,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 60.dp),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.emerald, contentColor = Color.White),
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                    Spacer(Modifier.width(10.dp))
                    Text(tr(S.PAY_UPI_RECEIVED), style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(10.dp))
            }
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.textPrimary),
                border = BorderStroke(1.dp, colors.hairline),
            ) {
                Text(tr(S.CLOSE), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

// ------------------------------------------------------------------------------------ pieces

/** Ledger summary when the view-model has not supplied one; falls back to server totals for an empty ledger. */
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
private fun VaultCard(
    modifier: Modifier = Modifier,
    containerColor: Color = SandosTheme.colors.card,
    borderColor: Color = SandosTheme.colors.hairline,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(containerColor)
            .border(1.dp, borderColor, CardShape)
            .padding(18.dp),
        content = content,
    )
}

@Composable
private fun VaultHeader(onRefresh: () -> Unit) {
    val colors = SandosTheme.colors
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(tr(S.TAB_CASH), style = MaterialTheme.typography.headlineMedium, color = colors.textPrimary)
            Text(
                bi("Every rupee, accounted for", "ஒவ்வொரு ரூபாயும் கணக்குல"),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
        }
        IconButton(
            onClick = onRefresh,
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(colors.card)
                .border(1.dp, colors.hairline, CircleShape),
        ) {
            Icon(Icons.Rounded.Refresh, contentDescription = tr(S.REFRESH), tint = colors.textPrimary)
        }
    }
}

@Composable
private fun CashHeroCard(summary: VaultSummary) {
    val colors = SandosTheme.colors
    val levelColor by animateColorAsState(
        targetValue = when (summary.level) {
            VaultLevel.SAFE -> colors.emerald
            VaultLevel.NEAR_LIMIT -> colors.amber
            VaultLevel.OVER_LIMIT -> colors.crimson
        },
        label = "vaultLevelColor",
    )
    val fill by animateFloatAsState(
        targetValue = summary.fillFraction.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 600),
        label = "vaultFill",
    )

    VaultCard(containerColor = colors.cardElevated) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(colors.emberSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.AccountBalanceWallet, contentDescription = null, tint = colors.ember, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(10.dp))
            Text(
                tr(S.CASH_IN_HAND),
                style = MaterialTheme.typography.titleMedium,
                color = colors.textSecondary,
                modifier = Modifier.weight(1f),
            )
            LevelChip(summary.level, levelColor)
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = Format.rupees(summary.cashInHand),
            style = SandosTheme.numeric.hero.copy(fontSize = 52.sp, lineHeight = 58.sp),
            color = colors.textPrimary,
            maxLines = 1,
        )
        Spacer(Modifier.height(14.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(colors.hairline),
        ) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(fill)
                    .clip(RoundedCornerShape(6.dp))
                    .background(levelColor),
            )
        }
        Spacer(Modifier.height(8.dp))
        val held = Format.rupees(summary.cashInHand)
        val limit = Format.rupees(summary.threshold)
        Text(
            text = bi("$held of $limit limit", "$limit limit-ல $held"),
            style = MaterialTheme.typography.labelLarge.tabular(),
            color = colors.textSecondary,
        )

        if (summary.level == VaultLevel.OVER_LIMIT) {
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.amberSoft)
                    .border(1.dp, colors.amber, RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = colors.amber, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    tr(S.CASH_LIMIT_WARNING, limit),
                    style = MaterialTheme.typography.titleSmall.tabular(),
                    color = colors.textPrimary,
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.hairline),
        )
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth()) {
            HeroStat(
                label = tr(S.UPI_COLLECTED),
                value = Format.rupees(summary.upiCollected),
                modifier = Modifier.weight(1.3f),
            )
            HeroStat(
                label = bi("Cash orders", "கேஷ் orders"),
                value = summary.cashOrders.toString(),
                modifier = Modifier.weight(1f),
            )
            HeroStat(
                label = bi("UPI orders", "UPI orders"),
                value = summary.upiOrders.toString(),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun LevelChip(level: VaultLevel, tint: Color) {
    val label = when (level) {
        VaultLevel.SAFE -> bi("Safe", "பரவாயில்ல")
        VaultLevel.NEAR_LIMIT -> bi("Near limit", "Limit கிட்ட")
        VaultLevel.OVER_LIMIT -> bi("Over limit", "Limit தாண்டிடுச்சு")
    }
    Row(
        Modifier
            .clip(CircleShape)
            .background(tint.copy(alpha = 0.16f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(tint),
        )
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = tint)
    }
}

@Composable
private fun HeroStat(label: String, value: String, modifier: Modifier = Modifier) {
    val colors = SandosTheme.colors
    Column(modifier) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(value, style = SandosTheme.numeric.medium, color = colors.textPrimary, maxLines = 1)
    }
}

@Composable
private fun DoorstepUpiCard(order: RiderOrder, onOpen: () -> Unit) {
    val colors = SandosTheme.colors
    VaultCard(borderColor = colors.ember.copy(alpha = 0.45f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.emberSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.QrCode2, contentDescription = null, tint = colors.ember, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    bi("Collect via Doorstep UPI", "வாசல்ல UPI-ல வாங்குங்க"),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                )
                Text(
                    "#${order.orderNumber} · ${order.customer.name}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(Format.rupees(order.codAmount), style = SandosTheme.numeric.medium, color = colors.textPrimary)
        }
        Spacer(Modifier.height(14.dp))
        Button(
            onClick = onOpen,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp),
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(containerColor = colors.ember, contentColor = colors.onEmber),
        ) {
            Icon(Icons.Rounded.QrCode2, contentDescription = null)
            Spacer(Modifier.width(10.dp))
            Text(bi("Show UPI QR", "UPI QR காட்டு"), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun SectionTitle(text: String, trailing: String? = null) {
    val colors = SandosTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, start = 2.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.titleLarge, color = colors.textPrimary, modifier = Modifier.weight(1f))
        if (trailing != null) {
            Text(trailing, style = MaterialTheme.typography.labelLarge.tabular(), color = colors.textMuted)
        }
    }
}

@Composable
private fun LedgerEmptyCard() {
    val colors = SandosTheme.colors
    VaultCard {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.Inbox, contentDescription = null, tint = colors.textMuted, modifier = Modifier.size(36.dp))
            Spacer(Modifier.height(8.dp))
            Text(
                bi("No COD collections yet this shift", "இந்த shift-ல இன்னும் COD வசூல் இல்ல"),
                style = MaterialTheme.typography.titleSmall,
                color = colors.textPrimary,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                bi("Cash and UPI you collect at the door shows up here.", "வாசல்ல வாங்குற கேஷ், UPI எல்லாம் இங்க வரும்."),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun LedgerRow(
    entry: CodLedgerEntry,
    editable: Boolean,
    onFlip: (PaymentCollectedMode) -> Unit,
) {
    val colors = SandosTheme.colors
    VaultCard(modifier = Modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "#${entry.orderNumber}",
                        style = MaterialTheme.typography.titleMedium.tabular(),
                        color = colors.textPrimary,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        Format.timeOfDay(entry.collectedAt),
                        style = MaterialTheme.typography.labelMedium.tabular(),
                        color = colors.textMuted,
                    )
                }
                Text(
                    entry.customerName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(Format.rupees(entry.amount), style = SandosTheme.numeric.medium, color = colors.textPrimary)
        }
        Spacer(Modifier.height(12.dp))
        if (entry.mode == PaymentCollectedMode.PREPAID) {
            Text(tr(S.PREPAID), style = MaterialTheme.typography.labelLarge, color = colors.textMuted)
        } else {
            CashUpiToggle(selected = entry.mode, enabled = editable, onSelect = onFlip)
        }
    }
}

@Composable
private fun CashUpiToggle(
    selected: PaymentCollectedMode,
    enabled: Boolean,
    onSelect: (PaymentCollectedMode) -> Unit,
) {
    val colors = SandosTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(shape)
            .background(colors.canvas)
            .border(1.dp, colors.hairline, shape)
            .padding(3.dp),
    ) {
        ToggleSegment(
            label = tr(S.PAY_CASH),
            icon = Icons.Rounded.Payments,
            selected = selected == PaymentCollectedMode.COD_CASH,
            accent = colors.emerald,
            enabled = enabled,
            onClick = { onSelect(PaymentCollectedMode.COD_CASH) },
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(3.dp))
        ToggleSegment(
            label = "UPI",
            icon = Icons.Rounded.QrCode2,
            selected = selected == PaymentCollectedMode.COD_UPI,
            accent = colors.ember,
            enabled = enabled,
            onClick = { onSelect(PaymentCollectedMode.COD_UPI) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ToggleSegment(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    accent: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SandosTheme.colors
    val background by animateColorAsState(
        targetValue = if (selected) accent.copy(alpha = 0.18f) else Color.Transparent,
        label = "segmentBg",
    )
    val content = when {
        selected -> accent
        enabled -> colors.textSecondary
        else -> colors.textMuted
    }
    Row(
        modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(11.dp))
            .background(background)
            .clickable(enabled = enabled && !selected, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = content,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
        )
    }
}

@Composable
private fun SettlementCard(shift: CashShift, riderId: String) {
    val colors = SandosTheme.colors
    val payload = remember(shift.shiftId, shift.settlementCode, shift.cashInHand, riderId) {
        CodVaultCalculator.settlementPayload(shift, riderId)
    }
    VaultCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Storefront, contentDescription = null, tint = colors.ember, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                tr(S.CASH_SETTLE),
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            ShiftStatusChip(shift.status)
        }
        Spacer(Modifier.height(16.dp))
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                bi("Settlement code", "Settlement code"),
                style = MaterialTheme.typography.labelMedium,
                color = colors.textMuted,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = shift.settlementCode,
                style = SandosTheme.numeric.large.copy(
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 4.sp,
                ),
                color = colors.textPrimary,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
            Spacer(Modifier.height(16.dp))
            QrCodeImage(content = payload, size = 200.dp)
            Spacer(Modifier.height(12.dp))
            Text(
                tr(S.CASH_SETTLE_HINT),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(16.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.hairline),
        )
        Spacer(Modifier.height(12.dp))
        SettleInfoRow(
            label = bi("Cash to hand over", "குடுக்க வேண்டிய கேஷ்"),
            value = Format.rupees(shift.cashInHand),
            numeric = true,
        )
        if (shift.cashierName.isNotBlank()) {
            SettleInfoRow(label = bi("Cashier", "Cashier"), value = shift.cashierName, numeric = false)
        }
        SettleInfoRow(
            label = bi("Shift started", "Shift ஆரம்பம்"),
            value = Format.timeOfDay(shift.startedAt),
            numeric = true,
        )
    }
}

@Composable
private fun SettleInfoRow(label: String, value: String, numeric: Boolean) {
    val colors = SandosTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary, modifier = Modifier.weight(1f))
        Text(
            value,
            style = if (numeric) SandosTheme.numeric.small else MaterialTheme.typography.titleSmall,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 220.dp),
        )
    }
}

@Composable
private fun ShiftStatusChip(status: ShiftStatus) {
    val colors = SandosTheme.colors
    val (label, tint) = when (status) {
        ShiftStatus.OPEN -> bi("Open", "திறந்திருக்கு") to colors.emerald
        ShiftStatus.SETTLEMENT_PENDING -> bi("Settlement pending", "Settle ஆகணும்") to colors.amber
        ShiftStatus.SETTLED -> bi("Settled", "Settle ஆயிடுச்சு") to colors.textSecondary
    }
    Text(
        label,
        style = MaterialTheme.typography.labelMedium,
        color = tint,
        modifier = Modifier
            .clip(CircleShape)
            .background(tint.copy(alpha = 0.16f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

@Composable
private fun VaultEmptyState(onRefresh: () -> Unit) {
    val colors = SandosTheme.colors
    Column(
        Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(colors.emberSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.AccountBalanceWallet, contentDescription = null, tint = colors.ember, modifier = Modifier.size(36.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(
            bi("Your cash vault is loading", "உங்க கேஷ் பெட்டி லோட் ஆகுது"),
            style = MaterialTheme.typography.titleLarge,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            bi(
                "Shift cash, UPI and your settlement code appear once the shift syncs.",
                "Shift sync ஆனதும் கேஷ், UPI, settlement code எல்லாம் இங்க வரும்.",
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onRefresh,
            modifier = Modifier
                .widthIn(min = 200.dp)
                .heightIn(min = 56.dp),
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(containerColor = colors.ember, contentColor = colors.onEmber),
        ) {
            Icon(Icons.Rounded.Refresh, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(tr(S.REFRESH), style = MaterialTheme.typography.titleMedium)
        }
    }
}

// ------------------------------------------------------------------------------------ preview

@Preview(showBackground = true, heightDp = 1800)
@Composable
private fun CashVaultScreenPreview() {
    val branch = Branch(
        id = "br-tpk",
        name = "Sandos Thoraipakkam",
        area = "OMR",
        lat = 12.9416,
        lng = 80.2362,
        upiVpa = "sandos.thoraipakkam@okicici",
    )
    val base = 1_765_530_000_000L
    val ledger = listOf(
        CodLedgerEntry("o1", "SD-1042", "Priya R", 640, PaymentCollectedMode.COD_CASH, base),
        CodLedgerEntry("o2", "SD-1047", "Karthik S", 820, PaymentCollectedMode.COD_CASH, base + 1_800_000),
        CodLedgerEntry("o3", "SD-1051", "Divya M", 455, PaymentCollectedMode.COD_UPI, base + 3_600_000),
        CodLedgerEntry("o4", "SD-1055", "Arun K", 710, PaymentCollectedMode.COD_CASH, base + 5_400_000),
    )
    val shift = CodVaultCalculator.applyToShift(
        CashShift(
            shiftId = "sh-77",
            startedAt = base - 3_600_000,
            cashInHand = 0,
            settlementCode = "TPK-4F7Q",
            cashierName = "Lakshmi",
        ),
        ledger,
    )
    val order = RiderOrder(
        id = "o5",
        orderNumber = "SD-1060",
        status = OrderStatus.ARRIVED_AT_DROP,
        branch = branch,
        customer = Customer("Meena V", "+910000000000"),
        drop = DropAddress(line1 = "12, 3rd Cross St", area = "Thoraipakkam", lat = 12.94, lng = 80.23),
        items = listOf(OrderItem("i1", "Chicken Shawarma", 2)),
        paymentMode = PaymentMode.COD,
        codAmount = 540,
        orderTotal = 540,
        distanceKm = 2.4,
        payout = 48,
    )
    val state = RiderUiState(
        rider = RiderProfile(id = "r-101", name = "Suresh", phone = "+910000000001", branch = branch),
        activeOrder = order,
        cashShift = shift,
        vault = CodVaultCalculator.summarize(shift.ledger, shift.thresholdAmount),
    )
    SandosRiderTheme {
        CompositionLocalProvider(LocalLang provides Lang.EN) {
            CashVaultScreen(state = state, onAction = {})
        }
    }
}
