package com.sandos.rider.ui.components

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sandos.rider.data.api.EscalationReason
import com.sandos.rider.data.api.EscalationState
import com.sandos.rider.data.api.ManagerEscalationStatus
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.LocalLang
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.theme.SandosRiderTheme
import com.sandos.rider.ui.theme.SandosTheme

private fun escalationReasonKey(reason: EscalationReason): S = when (reason) {
    EscalationReason.LONG_COUNTER_WAIT -> S.ESC_LONG_WAIT
    EscalationReason.WRONG_CUSTOMER_PIN -> S.ESC_WRONG_PIN
    EscalationReason.PAYMENT_DISPUTE -> S.ESC_PAYMENT
    EscalationReason.CUSTOMER_UNREACHABLE -> S.ESC_UNREACHABLE
    EscalationReason.ADDRESS_ISSUE -> S.ESC_ADDRESS
    EscalationReason.SAFETY_CONCERN -> S.ESC_SAFETY
}

/**
 * Zero-chatbot help sheet: call the shift lead, or pick a reason and send a live alert to the console.
 * The ViewModel attaches the order id and GPS.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ManagerEscalationSheet(
    managerName: String,
    managerPhone: String,
    orderNumber: String?,
    status: ManagerEscalationStatus?,
    onSend: (EscalationReason) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = SandosTheme.colors
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var reason by remember { mutableStateOf<EscalationReason?>(null) }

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
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(tr(S.ESCALATE_TITLE), style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
            if (!orderNumber.isNullOrBlank()) {
                Text("#$orderNumber", style = SandosTheme.numeric.medium, color = colors.textSecondary)
            }

            OutlinedButton(
                onClick = { dialNumber(context, managerPhone) },
                enabled = managerPhone.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(2.dp, if (managerPhone.isBlank()) colors.hairline else colors.crimson),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = colors.crimson,
                    disabledContentColor = colors.textMuted,
                ),
            ) {
                Icon(Icons.Rounded.Call, null, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    tr(S.ESCALATE_CALL_LEAD) + if (managerName.isNotBlank()) " · $managerName" else "",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                EscalationReason.entries.forEach { r ->
                    FilterChip(
                        selected = reason == r,
                        onClick = { reason = if (reason == r) null else r },
                        modifier = Modifier.heightIn(min = 48.dp),
                        label = { Text(tr(escalationReasonKey(r)), style = MaterialTheme.typography.labelLarge) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.emberSoft,
                            selectedLabelColor = colors.ember,
                        ),
                    )
                }
            }

            Button(
                onClick = { reason?.let(onSend) },
                enabled = reason != null,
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
                Text(tr(S.ESCALATE_SEND), style = MaterialTheme.typography.titleSmall, maxLines = 2)
            }

            if (status != null) EscalationStatusArea(status)
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun EscalationStatusArea(status: ManagerEscalationStatus) {
    val colors = SandosTheme.colors
    val acked = status.state == EscalationState.ACKNOWLEDGED || status.state == EscalationState.RESOLVED
    Column(
        Modifier
            .fillMaxWidth()
            .background(colors.card, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (status.state == EscalationState.SENT) {
                PulsingDot(colors.amber)
            } else {
                Icon(Icons.Rounded.CheckCircle, null, tint = colors.emerald, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(10.dp))
            Text(
                tr(S.ESCALATE_SENT, status.ticketId),
                style = MaterialTheme.typography.titleSmall,
                color = colors.textPrimary,
            )
        }
        if (acked && !status.acknowledgedBy.isNullOrBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CheckCircle, null, tint = colors.emerald, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    tr(S.ESCALATE_ACK, status.acknowledgedBy),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.emerald,
                )
            }
        }
    }
}

@Composable
private fun PulsingDot(color: androidx.compose.ui.graphics.Color) {
    val transition = rememberInfiniteTransition(label = "escalationPulse")
    val a by transition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(800, easing = LinearEasing), RepeatMode.Reverse),
        label = "escalationPulseAlpha",
    )
    Spacer(
        Modifier
            .size(14.dp)
            .alpha(a)
            .background(color, CircleShape),
    )
}

private fun dialNumber(context: android.content.Context, phone: String) {
    val dial = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(dial)
    } catch (ignored: ActivityNotFoundException) {
        // Device cannot place calls.
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF100F0E, widthDp = 380, heightDp = 800)
@Composable
private fun ManagerEscalationSheetPreview() {
    SandosRiderTheme {
        CompositionLocalProvider(LocalLang provides Lang.EN) {
            ManagerEscalationSheet(
                managerName = "Priya Sundar",
                managerPhone = "+919790000001",
                orderNumber = "1042",
                status = ManagerEscalationStatus(
                    ticketId = "T-2041",
                    reason = EscalationReason.LONG_COUNTER_WAIT,
                    state = EscalationState.ACKNOWLEDGED,
                    acknowledgedBy = "Priya Sundar",
                ),
                onSend = {},
                onDismiss = {},
            )
        }
    }
}
