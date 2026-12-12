package com.sandos.rider.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sandos.rider.data.api.BreakdownReason
import com.sandos.rider.data.api.DemoFixturesV11
import com.sandos.rider.data.api.RelayStatus
import com.sandos.rider.domain.RelayState
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.LocalLang
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.bi
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.RiderAction
import com.sandos.rider.ui.theme.SandosRiderTheme
import com.sandos.rider.ui.theme.SandosTheme
import com.sandos.rider.util.Format

private fun breakdownReasonKey(reason: BreakdownReason): S = when (reason) {
    BreakdownReason.FLAT_TIRE -> S.BREAKDOWN_FLAT
    BreakdownReason.ENGINE_ISSUE -> S.BREAKDOWN_ENGINE
    BreakdownReason.RAIN_FLOOD -> S.BREAKDOWN_FLOOD
    BreakdownReason.ACCIDENT -> S.BREAKDOWN_ACCIDENT
}

/** Smart SOS (live location) plus the Bike Breakdown Bag Relay with its 4-digit handover code. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BreakdownRelaySheet(
    relay: RelayState?,
    hasActiveOrder: Boolean,
    sosSentAtMs: Long?,
    managerPhone: String,
    onAction: (RiderAction) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = SandosTheme.colors
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.canvas,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // ---- Smart SOS
            Text(tr(S.SOS_TITLE), style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
            Button(
                onClick = { onAction(RiderAction.TriggerSos) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp),
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.crimson, contentColor = androidx.compose.ui.graphics.Color.White),
            ) {
                Icon(Icons.Rounded.MyLocation, null, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(10.dp))
                Text(tr(S.SOS_SHARE), style = MaterialTheme.typography.titleMedium, maxLines = 2)
            }
            if (sosSentAtMs != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(colors.emeraldSoft, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(Icons.Rounded.CheckCircle, null, tint = colors.emerald, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(tr(S.SOS_SENT), style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
                        Text(Format.timeOfDay(sosSentAtMs), style = SandosTheme.numeric.small, color = colors.emerald)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = { dial(context, managerPhone) },
                    enabled = managerPhone.isNotBlank(),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.5.dp, if (managerPhone.isBlank()) colors.hairline else colors.ember),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.ember, disabledContentColor = colors.textMuted),
                ) {
                    Icon(Icons.Rounded.Call, null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr(S.SOS_CALL_MANAGER), style = MaterialTheme.typography.labelLarge, maxLines = 2)
                }
                OutlinedButton(
                    onClick = { dial(context, "112") },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.5.dp, colors.crimson),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.crimson),
                ) {
                    Icon(Icons.Rounded.Call, null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(bi("Call 112", "112-க்கு call"), style = MaterialTheme.typography.labelLarge, maxLines = 2)
                }
            }

            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.hairline),
            )

            // ---- Bag relay
            Text(tr(S.RELAY_TITLE), style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
            if (!hasActiveOrder && relay?.status != RelayStatus.HANDED_OVER) {
                Text(
                    bi("Available only while you have an active order.", "ஆக்டிவ் order இருக்கும்போது மட்டும்தான்."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textMuted,
                )
            } else {
                RelaySection(relay, hasActiveOrder, onAction)
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RelaySection(relay: RelayState?, enabled: Boolean, onAction: (RiderAction) -> Unit) {
    val colors = SandosTheme.colors
    val context = LocalContext.current
    when (relay?.status) {
        null, RelayStatus.ACTIVE, RelayStatus.CANCELLED -> {
            var reason by remember { mutableStateOf<BreakdownReason?>(null) }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BreakdownReason.entries.forEach { r ->
                    FilterChip(
                        selected = reason == r,
                        onClick = { reason = if (reason == r) null else r },
                        enabled = enabled,
                        modifier = Modifier.heightIn(min = 48.dp),
                        label = { Text(tr(breakdownReasonKey(r)), style = MaterialTheme.typography.labelLarge) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.emberSoft,
                            selectedLabelColor = colors.ember,
                        ),
                    )
                }
            }
            Button(
                onClick = { reason?.let { onAction(RiderAction.RequestRelay(it)) } },
                enabled = enabled && reason != null,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.ember,
                    contentColor = colors.onEmber,
                    disabledContainerColor = colors.cardElevated,
                    disabledContentColor = colors.textMuted,
                ),
            ) {
                Text(tr(S.RELAY_REQUEST), style = MaterialTheme.typography.titleSmall)
            }
        }

        RelayStatus.REQUESTING_RELAY -> {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(colors.card, RoundedCornerShape(16.dp))
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    strokeWidth = 3.dp,
                    color = colors.ember,
                )
                Spacer(Modifier.width(14.dp))
                Text(tr(S.RELAY_REQUESTING), style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            }
            CancelRelayButton(onAction)
        }

        RelayStatus.RELAY_ASSIGNED -> {
            val name = relay.incomingRiderName.orEmpty()
            val phone = relay.incomingRiderPhone.orEmpty()
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(colors.card, RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    tr(S.RELAY_ASSIGNED, name, relay.incomingRiderEtaMins ?: 0),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(
                    onClick = { dial(context, phone) },
                    enabled = phone.isNotBlank(),
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.5.dp, if (phone.isBlank()) colors.hairline else colors.ember),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.ember, disabledContentColor = colors.textMuted),
                ) {
                    Icon(Icons.Rounded.Call, null, modifier = Modifier.size(20.dp))
                }
            }
            val code = relay.handoverCode.orEmpty()
            if (code.isNotEmpty()) {
                Text(tr(S.RELAY_CODE), style = MaterialTheme.typography.titleSmall, color = colors.textSecondary)
                HandoverCodeBoxes(code)
                Text(tr(S.RELAY_CODE_HINT), style = MaterialTheme.typography.bodySmall, color = colors.textMuted)
            }
            Button(
                onClick = { if (code.isNotEmpty()) onAction(RiderAction.ConfirmRelayHandover(code)) },
                enabled = code.isNotEmpty(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.emerald, contentColor = androidx.compose.ui.graphics.Color.White),
            ) {
                Icon(Icons.Rounded.CheckCircle, null, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr(S.RELAY_CONFIRM), style = MaterialTheme.typography.titleSmall)
            }
            CancelRelayButton(onAction)
        }

        RelayStatus.HANDED_OVER -> {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(colors.emeraldSoft, RoundedCornerShape(16.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.CheckCircle, null, tint = colors.emerald, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(tr(S.RELAY_DONE), style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                }
                if (relay.codAmountInBag > 0) {
                    Text(Format.rupees(relay.codAmountInBag), style = SandosTheme.numeric.large, color = colors.emerald)
                }
            }
            Button(
                onClick = { onAction(RiderAction.DismissRelay) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.ember, contentColor = colors.onEmber),
            ) {
                Text(tr(S.CLOSE), style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

@Composable
private fun CancelRelayButton(onAction: (RiderAction) -> Unit) {
    val colors = SandosTheme.colors
    TextButton(
        onClick = { onAction(RiderAction.CancelRelay) },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
    ) {
        Text(tr(S.RELAY_CANCEL), style = MaterialTheme.typography.titleSmall, color = colors.crimson)
    }
}

@Composable
private fun HandoverCodeBoxes(code: String) {
    val colors = SandosTheme.colors
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
    ) {
        code.forEach { ch ->
            Box(
                Modifier
                    .size(width = 64.dp, height = 76.dp)
                    .background(colors.card, RoundedCornerShape(16.dp))
                    .border(2.dp, colors.ember, RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(ch.toString(), style = SandosTheme.numeric.pin, color = colors.textPrimary)
            }
        }
    }
}

private fun dial(context: Context, phone: String) {
    val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(intent)
    } catch (ignored: ActivityNotFoundException) {
        // Device cannot place calls.
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF100F0E, widthDp = 380, heightDp = 900)
@Composable
private fun BreakdownRelaySheetAssignedPreview() {
    SandosRiderTheme {
        CompositionLocalProvider(LocalLang provides Lang.EN) {
            BreakdownRelaySheet(
                relay = RelayState(
                    status = RelayStatus.RELAY_ASSIGNED,
                    orderIds = listOf("ord-1042"),
                    reason = BreakdownReason.FLAT_TIRE,
                    relayId = "rl-1",
                    handoverCode = "4829",
                    incomingRiderName = DemoFixturesV11.RELAY_RIDER_NAME,
                    incomingRiderPhone = DemoFixturesV11.RELAY_RIDER_PHONE,
                    incomingRiderEtaMins = DemoFixturesV11.RELAY_RIDER_ETA_MINS,
                    codAmountInBag = 640,
                ),
                hasActiveOrder = true,
                sosSentAtMs = System.currentTimeMillis(),
                managerPhone = "+919790000001",
                onAction = {},
                onDismiss = {},
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF100F0E, widthDp = 380, heightDp = 700)
@Composable
private fun BreakdownRelaySheetIdlePreview() {
    SandosRiderTheme {
        CompositionLocalProvider(LocalLang provides Lang.EN) {
            BreakdownRelaySheet(
                relay = null,
                hasActiveOrder = true,
                sosSentAtMs = null,
                managerPhone = "+919790000001",
                onAction = {},
                onDismiss = {},
            )
        }
    }
}
