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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sandos.rider.domain.NetProfit
import com.sandos.rider.domain.NetProfitCalculator
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.LocalLang
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.bi
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.RiderAction
import com.sandos.rider.ui.StatementExport
import com.sandos.rider.ui.theme.SandosRiderTheme
import com.sandos.rider.ui.theme.SandosTheme
import com.sandos.rider.util.Format
import java.util.Locale

private fun rateText(rate: Double): String =
    "₹" + (if (rate % 1.0 == 0.0) rate.toInt().toString() else String.format(Locale.US, "%.2f", rate).trimEnd('0').trimEnd('.'))

/** Gross − estimated fuel = net take-home, with an editable fuel rate and monthly statement export. */
@Composable
fun NetProfitEarningsCard(
    today: NetProfit?,
    week: NetProfit?,
    fuelRatePerKm: Double,
    export: StatementExport,
    onAction: (RiderAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SandosTheme.colors
    val shape = RoundedCornerShape(22.dp)
    var showWeek by remember { mutableStateOf(false) }
    var editRate by remember { mutableStateOf(false) }
    val profit = if (showWeek) week else today

    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.card)
            .border(1.dp, colors.hairline, shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Today / Week toggle
        Row(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(colors.cardElevated)
                .padding(4.dp),
        ) {
            listOf(false to bi("Today", "இன்று"), true to bi("This week", "இந்த வாரம்")).forEach { (isWeek, label) ->
                val sel = showWeek == isWeek
                Box(
                    Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (sel) colors.ember else colors.cardElevated)
                        .clickable(role = Role.Tab) { showWeek = isWeek }
                        .padding(horizontal = 20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (sel) colors.onEmber else colors.textSecondary,
                    )
                }
            }
        }

        if (profit == null) {
            Box(Modifier.fillMaxWidth().height(96.dp).clip(RoundedCornerShape(16.dp)).background(colors.cardElevated))
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tile(Modifier.weight(1f), tr(S.PROFIT_GROSS)) {
                    Text(Format.rupees(profit.gross), style = SandosTheme.numeric.medium, color = colors.textPrimary)
                }
                Tile(Modifier.weight(1f), tr(S.PROFIT_FUEL), onClick = { editRate = true }) {
                    Text("-" + Format.rupees(profit.fuelCost), style = SandosTheme.numeric.medium, color = colors.amber)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            tr(S.PROFIT_FUEL_RATE, rateText(fuelRatePerKm)),
                            style = SandosTheme.numeric.small, color = colors.textMuted,
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Rounded.Edit, null, tint = colors.textMuted, modifier = Modifier.size(12.dp))
                    }
                }
                Tile(Modifier.weight(1f), tr(S.PROFIT_NET), emphasis = true) {
                    Text(Format.rupees(profit.net), style = SandosTheme.numeric.large, color = colors.emerald)
                }
            }
            // fuel-cost ratio bar
            val ratio = profit.fuelCostRatio.coerceIn(0f, 1f)
            Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)).background(colors.emeraldSoft)) {
                Box(
                    Modifier
                        .fillMaxWidth(ratio)
                        .height(8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(colors.amber),
                )
            }
            profit.netPerHour?.let {
                Text(
                    tr(S.PROFIT_PER_HOUR, Format.rupees(it)),
                    style = SandosTheme.numeric.small, color = colors.textSecondary,
                )
            }
        }

        // Statement export
        OutlinedButton(
            onClick = { if (export !is StatementExport.Working) onAction(RiderAction.ExportMonthlyStatement) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, colors.ember),
        ) {
            if (export is StatementExport.Working) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = colors.ember)
            } else {
                Icon(Icons.Rounded.PictureAsPdf, null, tint = colors.ember, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text(tr(S.STATEMENT_DOWNLOAD), color = colors.textPrimary, style = MaterialTheme.typography.titleSmall)
        }
        if (export is StatementExport.Failed) {
            Text(tr(S.STATEMENT_FAILED), color = colors.crimson, style = MaterialTheme.typography.bodySmall)
        }
    }

    if (editRate) {
        FuelRateDialog(
            current = fuelRatePerKm,
            onDismiss = { editRate = false },
            onConfirm = { rate ->
                editRate = false
                onAction(RiderAction.SetFuelRate(rate))
            },
        )
    }
}

@Composable
private fun Tile(
    modifier: Modifier,
    label: String,
    emphasis: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val colors = SandosTheme.colors
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .heightIn(min = 88.dp)
            .clip(shape)
            .background(if (emphasis) colors.emeraldSoft else colors.cardElevated)
            .let { if (onClick != null) it.clickable(role = Role.Button, onClick = onClick) else it }
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.textSecondary, maxLines = 2)
        content()
    }
}

@Composable
private fun FuelRateDialog(current: Double, onDismiss: () -> Unit, onConfirm: (Double) -> Unit) {
    var text by remember { mutableStateOf(current.toString()) }
    val parsed = NetProfitCalculator.sanitizeRate(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(S.PROFIT_FUEL)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(6) },
                singleLine = true,
                isError = parsed == null,
                label = { Text(bi("₹ per km", "₹ / கி.மீ")) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
        },
        confirmButton = {
            TextButton(onClick = { parsed?.let(onConfirm) }, enabled = parsed != null, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(tr(S.OK))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text(tr(S.CANCEL)) }
        },
    )
}

private val sampleToday = NetProfit(gross = 840, kmRidden = 62.0, fuelRatePerKm = 2.5, fuelCost = 155, net = 685, fuelCostRatio = 0.18f, netPerHour = 171)

@Preview(showBackground = true)
@Composable
private fun NetProfitPreview() {
    SandosRiderTheme {
        androidx.compose.runtime.CompositionLocalProvider(LocalLang provides Lang.EN) {
            NetProfitEarningsCard(sampleToday, sampleToday, 2.5, StatementExport.Idle, {}, Modifier.padding(12.dp))
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun NetProfitTaFailedPreview() {
    SandosRiderTheme(darkTheme = false) {
        androidx.compose.runtime.CompositionLocalProvider(LocalLang provides Lang.TA) {
            NetProfitEarningsCard(null, null, 2.5, StatementExport.Failed, {}, Modifier.padding(12.dp))
        }
    }
}
