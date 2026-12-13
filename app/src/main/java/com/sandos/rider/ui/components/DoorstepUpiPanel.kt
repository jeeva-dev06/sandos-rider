package com.sandos.rider.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.sandos.rider.domain.DoorstepUpiFlow
import com.sandos.rider.domain.DoorstepUpiPhase
import com.sandos.rider.domain.DoorstepUpiState
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.theme.SandosTheme

private val QR_SIZE = 168.dp

/**
 * Compact doorstep UPI block for the PIN sheet: the Razorpay QR (hosted image via Coil, or a local QR
 * generated from `upi_uri`), the exact ₹ amount, a subtle Test Mode pill, and the live / manual status line.
 */
@Composable
fun DoorstepUpiPanel(
    state: DoorstepUpiState?,
    fallbackQrContent: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = SandosTheme.colors
    val context = LocalContext.current
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (state?.testMode == true) TestModePill()

        when {
            state == null || state.phase == DoorstepUpiPhase.LOADING -> {
                Box(Modifier.size(QR_SIZE), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = c.ember, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                }
                Text(tr(S.UPI_LOADING_QR), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                return@Column
            }
            state.isPaid -> {
                UpiPaidBanner(state.amountPaise)
                return@Column
            }
        }
        val live = state!!
        val image = live.qrImageUrl
        val content = live.qrContent ?: fallbackQrContent
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White)
                .padding(6.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (image != null) {
                SubcomposeAsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(image)
                        .memoryCachePolicy(CachePolicy.ENABLED)
                        .diskCachePolicy(CachePolicy.DISABLED)
                        .build(),
                    contentDescription = "UPI QR",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(QR_SIZE),
                    loading = {
                        Box(Modifier.size(QR_SIZE), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = c.ember, strokeWidth = 2.5.dp, modifier = Modifier.size(24.dp))
                        }
                    },
                    error = { QrCodeImage(content = content, size = QR_SIZE) },
                )
            } else {
                QrCodeImage(content = content, size = QR_SIZE)
            }
        }
        Text(
            tr(S.PAY_SCAN_TO_PAY, DoorstepUpiFlow.formatPaise(live.amountPaise)),
            style = MaterialTheme.typography.bodyMedium,
            color = c.textPrimary,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        if (live.isPolling) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CircularProgressIndicator(color = c.emerald, strokeWidth = 2.dp, modifier = Modifier.size(12.dp))
                Text(tr(S.UPI_WAITING_PAYMENT), style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.amberSoft)
                    .border(1.dp, c.amber.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Info, null, tint = c.amber, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(tr(S.UPI_MANUAL_CHECK), style = MaterialTheme.typography.labelLarge, color = c.amber, fontWeight = FontWeight.Bold)
                    Text(
                        tr(S.UPI_MANUAL_HINT, DoorstepUpiFlow.formatPaise(live.amountPaise)),
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textSecondary,
                    )
                }
                if (live.phase == DoorstepUpiPhase.LOCAL_FALLBACK) {
                    TextButton(onClick = onRetry) {
                        Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr(S.UPI_RETRY_QR), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

/** Green confirmation shown once Razorpay reports the doorstep payment as PAID. */
@Composable
fun UpiPaidBanner(amountPaise: Long, modifier: Modifier = Modifier) {
    val c = SandosTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(c.emeraldSoft)
            .border(1.dp, c.emerald.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.CheckCircle, null, tint = c.emerald, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(tr(S.UPI_PAYMENT_RECEIVED), style = MaterialTheme.typography.titleSmall, color = c.emerald, fontWeight = FontWeight.ExtraBold)
            Text(
                tr(S.UPI_PAID_PREPAID_NOTE, DoorstepUpiFlow.formatPaise(amountPaise)),
                style = MaterialTheme.typography.labelSmall,
                color = c.textSecondary,
            )
        }
    }
}

@Composable
private fun TestModePill() {
    val c = SandosTheme.colors
    Text(
        text = tr(S.UPI_TEST_MODE),
        style = MaterialTheme.typography.labelSmall,
        color = c.amber,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(RiderPillShape)
            .background(c.amberSoft)
            .border(1.dp, c.amber.copy(alpha = 0.4f), RiderPillShape)
            .padding(horizontal = 10.dp, vertical = 3.dp),
    )
}
