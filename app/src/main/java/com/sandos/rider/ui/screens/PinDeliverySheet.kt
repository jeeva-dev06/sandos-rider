package com.sandos.rider.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.sandos.rider.BuildConfig
import com.sandos.rider.data.api.PaymentCollectedMode
import com.sandos.rider.ui.components.ChangeHelperBar
import com.sandos.rider.data.api.PaymentMode
import com.sandos.rider.data.api.RiderOrder
import com.sandos.rider.domain.DeliveryContext
import com.sandos.rider.domain.DeliveryError
import com.sandos.rider.domain.DeliveryStateMachine
import com.sandos.rider.domain.UpiPayment
import com.sandos.rider.domain.toStringKey
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.bi
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.RiderAction
import com.sandos.rider.ui.components.QrCodeImage
import com.sandos.rider.ui.components.RiderHapticEvent
import com.sandos.rider.ui.components.RiderHaptics
import com.sandos.rider.ui.theme.SandosTheme
import com.sandos.rider.util.Format
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.delay

private const val PIN_LENGTH = 4

/**
 * Door-step completion sheet: customer PIN entry on an oversized keypad, COD payment capture
 * (cash or doorstep UPI QR), optional contactless photo proof and the final Complete action.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PinDeliverySheet(
    order: RiderOrder,
    delivery: DeliveryContext,
    error: DeliveryError?,
    onAction: (RiderAction) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = SandosTheme.colors
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var pin by remember(delivery.orderId) { mutableStateOf("") }
    val shake = remember { Animatable(0f) }
    val verified = delivery.pinVerified
    val showError = error == DeliveryError.PIN_MISMATCH && pin.length == PIN_LENGTH && !verified

    LaunchedEffect(showError) {
        if (showError) {
            shake.animateTo(
                0f,
                keyframes {
                    durationMillis = 420
                    -14f at 50
                    14f at 130
                    -10f at 210
                    10f at 290
                    -4f at 360
                    0f at 420
                },
            )
            delay(150)
            pin = ""
        }
    }

    val photoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap: Bitmap? ->
        if (bitmap != null) {
            runCatching {
                val dir = File(context.cacheDir, "pod").apply { mkdirs() }
                val file = File(dir, "${order.id}.jpg")
                FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out) }
                onAction(RiderAction.AttachProofPhoto(Uri.fromFile(file).toString()))
            }
        }
    }

    fun onDigit(d: String) {
        if (verified || pin.length >= PIN_LENGTH) return
        pin += d
        if (pin.length == PIN_LENGTH) onAction(RiderAction.EnterPin(pin))
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = c.card,
        contentColor = c.textPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(tr(S.PIN_TITLE), style = MaterialTheme.typography.headlineSmall, color = c.textPrimary, textAlign = TextAlign.Center)
            Text(tr(S.PIN_HINT), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, textAlign = TextAlign.Center)

            // PIN boxes
            Row(
                modifier = Modifier.offset { IntOffset(shake.value.dp.roundToPx(), 0) },
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                repeat(PIN_LENGTH) { i ->
                    val boxBorder = when {
                        verified -> c.emerald
                        showError -> c.crimson
                        i == pin.length -> c.ember
                        else -> c.hairline
                    }
                    Box(
                        modifier = Modifier
                            .size(width = 68.dp, height = 76.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (verified) c.emeraldSoft else if (showError) c.crimsonSoft else c.cardElevated)
                            .border(if (i == pin.length && !verified) 2.5.dp else 1.5.dp, boxBorder, RoundedCornerShape(18.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        val text = when {
                            verified -> "●"
                            i < pin.length -> pin[i].toString()
                            else -> ""
                        }
                        Text(
                            text,
                            style = SandosTheme.numeric.pin,
                            color = if (verified) c.emerald else if (showError) c.crimson else c.textPrimary,
                        )
                    }
                }
            }

            if (verified) {
                LaunchedEffect(delivery.orderId, verified) {
                    RiderHaptics.perform(context, RiderHapticEvent.PIN_ACCEPTED)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Check, null, tint = c.emerald, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(bi("PIN verified", "PIN சரி"), style = MaterialTheme.typography.titleSmall, color = c.emerald)
                }
            }

            Keypad(
                enabled = !verified,
                onDigit = ::onDigit,
                onClear = { pin = "" },
                onBackspace = { if (pin.isNotEmpty()) pin = pin.dropLast(1) },
            )

            if (order.contactlessAllowed) {
                Button(
                    onClick = { photoLauncher.launch(null) },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = c.cardElevated, contentColor = c.textPrimary),
                ) {
                    Icon(Icons.Rounded.PhotoCamera, null, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(tr(S.PIN_PHOTO_INSTEAD), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
                delivery.proofPhotoUri?.let { uri ->
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(uri)
                            .memoryCachePolicy(CachePolicy.DISABLED)
                            .diskCachePolicy(CachePolicy.DISABLED)
                            .build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(112.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .border(2.dp, c.emerald, RoundedCornerShape(18.dp)),
                    )
                }
            }

            if (delivery.paymentMode == PaymentMode.COD) {
                PaymentSection(order, delivery.collectedMode, onAction)
            }

            error?.let {
                Text(
                    tr(it.toStringKey()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.crimson,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
            }

            Button(
                onClick = { onAction(RiderAction.CompleteDelivery) },
                enabled = DeliveryStateMachine.canComplete(delivery),
                modifier = Modifier.fillMaxWidth().height(60.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = c.ember,
                    contentColor = c.onEmber,
                    disabledContainerColor = c.disabledSurface,
                    disabledContentColor = c.disabledContent,
                ),
            ) {
                Text(
                    bi("Complete delivery", "Delivery முடி"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
    }
}

@Composable
private fun PaymentSection(order: RiderOrder, selected: PaymentCollectedMode?, onAction: (RiderAction) -> Unit) {
    val c = SandosTheme.colors
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            tr(S.COD_COLLECT, Format.rupees(order.codAmount)),
            style = SandosTheme.numeric.large,
            color = c.amber,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(c.cardElevated)
                .border(1.dp, c.hairline, RoundedCornerShape(18.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            PaySegment(tr(S.PAY_CASH), selected == PaymentCollectedMode.COD_CASH, Modifier.weight(1f)) {
                onAction(RiderAction.SelectPayment(PaymentCollectedMode.COD_CASH))
            }
            PaySegment(tr(S.PAY_UPI), selected == PaymentCollectedMode.COD_UPI, Modifier.weight(1f)) {
                onAction(RiderAction.SelectPayment(PaymentCollectedMode.COD_UPI))
            }
        }
        when (selected) {
            PaymentCollectedMode.COD_UPI -> {
                val vpa = order.branch.upiVpa.ifBlank { BuildConfig.SANDOS_UPI_VPA }
                QrCodeImage(
                    content = UpiPayment.buildUri(vpa, BuildConfig.SANDOS_UPI_NAME, order.codAmount, order.orderNumber),
                    size = 220.dp,
                )
                Text(
                    tr(S.PAY_SCAN_TO_PAY, Format.rupees(order.codAmount)),
                    style = MaterialTheme.typography.titleSmall,
                    color = c.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }
            PaymentCollectedMode.COD_CASH -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(c.emeraldSoft)
                        .border(1.dp, c.emerald.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Check, null, tint = c.emerald, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        tr(S.PAY_CASH_RECEIVED, Format.rupees(order.codAmount)),
                        style = SandosTheme.numeric.medium,
                        color = c.emerald,
                    )
                }
                Spacer(Modifier.height(10.dp))
                ChangeHelperBar(orderAmount = order.codAmount, modifier = Modifier.fillMaxWidth())
            }
            else -> Unit
        }
    }
}

@Composable
private fun PaySegment(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = SandosTheme.colors
    Box(
        modifier = modifier
            .height(56.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) c.ember else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.titleSmall,
            color = if (selected) c.onEmber else c.textSecondary,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Keypad(
    enabled: Boolean,
    onDigit: (String) -> Unit,
    onClear: () -> Unit,
    onBackspace: () -> Unit,
) {
    val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"))
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { d ->
                    KeyCap(Modifier.weight(1f), enabled, onClick = { onDigit(d) }) { color ->
                        Text(d, style = SandosTheme.numeric.large, color = color)
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KeyCap(Modifier.weight(1f), enabled, onClick = onClear) { color ->
                Text(bi("Clear", "அழி"), style = MaterialTheme.typography.titleMedium, color = color, fontWeight = FontWeight.Bold)
            }
            KeyCap(Modifier.weight(1f), enabled, onClick = { onDigit("0") }) { color ->
                Text("0", style = SandosTheme.numeric.large, color = color)
            }
            KeyCap(Modifier.weight(1f), enabled, onClick = onBackspace) { color ->
                Icon(Icons.AutoMirrored.Rounded.Backspace, bi("Delete", "நீக்கு"), tint = color, modifier = Modifier.size(28.dp))
            }
        }
    }
}

@Composable
private fun KeyCap(
    modifier: Modifier,
    enabled: Boolean,
    onClick: () -> Unit,
    content: @Composable (Color) -> Unit,
) {
    val c = SandosTheme.colors
    Box(
        modifier = modifier
            .height(68.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(c.cardElevated)
            .border(1.dp, c.hairline, RoundedCornerShape(18.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content(if (enabled) c.textPrimary else c.textMuted)
    }
}
