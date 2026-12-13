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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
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
import com.sandos.rider.domain.DoorstepUpiState
import com.sandos.rider.ui.components.DoorstepUpiPanel
import com.sandos.rider.ui.components.UpiPaidBanner
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.sandos.rider.domain.toStringKey
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.bi
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.RiderAction
import com.sandos.rider.ui.components.RiderHapticEvent
import com.sandos.rider.ui.components.RiderHaptics
import com.sandos.rider.ui.theme.SandosTheme
import com.sandos.rider.util.Format
import java.io.File
import java.io.FileOutputStream

private const val PIN_LENGTH = 4

/**
 * Door-step completion sheet: customer PIN entry on a compact keypad, COD payment capture
 * (cash or doorstep UPI QR when amount due > 0), optional contactless photo proof and a pinned
 * bottom Complete Delivery action.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PinDeliverySheet(
    order: RiderOrder,
    delivery: DeliveryContext,
    error: DeliveryError?,
    serverError: String? = null,
    errorSeq: Int = 0,
    actionBusy: Boolean = false,
    doorstepUpi: DoorstepUpiState? = null,
    onAction: (RiderAction) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = SandosTheme.colors
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var pin by remember(delivery.orderId) { mutableStateOf(delivery.enteredPin.orEmpty()) }
    val shake = remember { Animatable(0f) }
    val backendVerified = delivery.pinVerifiedByBackend
    val errorText = serverError?.takeIf { it.isNotBlank() } ?: error?.let { tr(it.toStringKey()) }
    val hasPinError = !backendVerified && (
        serverError != null ||
            error == DeliveryError.PIN_MISMATCH ||
            error == DeliveryError.PIN_FORMAT
        )
    val codDue = remember(order, delivery) { DeliveryStateMachine.resolvedCodDue(order, delivery) }
    val showCodSection = codDue > 0 &&
        order.paymentMode == PaymentMode.COD &&
        delivery.paymentMode == PaymentMode.COD
    val orderDoorstepUpi = doorstepUpi?.takeIf { it.orderId == order.id }

    // Lifecycle-aware doorstep UPI polling: only while this sheet is on screen and the app is started.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, order.id) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> onAction(RiderAction.DoorstepUpiVisible(true))
                Lifecycle.Event.ON_STOP -> onAction(RiderAction.DoorstepUpiVisible(false))
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            onAction(RiderAction.DoorstepUpiVisible(false))
        }
    }

    LaunchedEffect(errorSeq) {
        if (errorSeq > 0 && hasPinError) {
            if (delivery.enteredPin == null) {
                pin = ""
            }
            RiderHaptics.perform(context, RiderHapticEvent.PIN_REJECTED)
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
        }
    }

    LaunchedEffect(backendVerified) {
        if (backendVerified) {
            RiderHaptics.perform(context, RiderHapticEvent.PIN_ACCEPTED)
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
        if (actionBusy || backendVerified) return
        val next = when {
            pin.length >= PIN_LENGTH -> if (hasPinError) d else return
            else -> pin + d
        }
        if (next.length < PIN_LENGTH && (delivery.enteredPin != null || delivery.pinVerified || hasPinError)) {
            onAction(RiderAction.ClearPin)
        }
        pin = next
        if (next.length == PIN_LENGTH) {
            onAction(RiderAction.EnterPin(next))
        }
    }

    fun onClear() {
        if (actionBusy || backendVerified) return
        pin = ""
        onAction(RiderAction.ClearPin)
    }

    fun onBackspace() {
        if (actionBusy || backendVerified) return
        if (pin.isNotEmpty()) {
            pin = pin.dropLast(1)
            if (delivery.enteredPin != null || delivery.pinVerified || hasPinError) {
                onAction(RiderAction.ClearPin)
            }
        } else if (hasPinError || delivery.enteredPin != null) {
            onAction(RiderAction.ClearPin)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = c.card,
        contentColor = c.textPrimary,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(tr(S.PIN_TITLE), style = MaterialTheme.typography.titleLarge, color = c.textPrimary, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Text(tr(S.PIN_HINT), style = MaterialTheme.typography.bodySmall, color = c.textSecondary, textAlign = TextAlign.Center)

                // PIN boxes: always display typed digits; never mask or mark verified pre-submission
                Row(
                    modifier = Modifier.offset { IntOffset(shake.value.dp.roundToPx(), 0) },
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    repeat(PIN_LENGTH) { i ->
                        val isFilled = i < pin.length
                        val boxBorder = when {
                            backendVerified -> c.emerald
                            hasPinError -> c.crimson
                            i == pin.length -> c.ember
                            isFilled -> c.textSecondary.copy(alpha = 0.6f)
                            else -> c.hairline
                        }
                        Box(
                            modifier = Modifier
                                .size(width = 56.dp, height = 58.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    when {
                                        backendVerified -> c.emeraldSoft
                                        hasPinError -> c.crimsonSoft
                                        else -> c.cardElevated
                                    },
                                )
                                .border(
                                    width = if ((i == pin.length && !backendVerified) || hasPinError) 2.dp else 1.5.dp,
                                    color = boxBorder,
                                    shape = RoundedCornerShape(14.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (isFilled) pin[i].toString() else "",
                                style = SandosTheme.numeric.pin,
                                color = when {
                                    backendVerified -> c.emerald
                                    hasPinError -> c.crimson
                                    else -> c.textPrimary
                                },
                            )
                        }
                    }
                }

                when {
                    backendVerified -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Check, null, tint = c.emerald, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(bi("PIN verified", "PIN சரி"), style = MaterialTheme.typography.labelLarge, color = c.emerald)
                        }
                    }
                    pin.length == PIN_LENGTH && !hasPinError -> {
                        Text(
                            tr(S.PIN_ENTERED_COUNT),
                            style = MaterialTheme.typography.labelMedium,
                            color = c.textSecondary,
                        )
                    }
                }

                Keypad(
                    digitsEnabled = !actionBusy && !backendVerified && (pin.length < PIN_LENGTH || hasPinError),
                    controlsEnabled = !actionBusy && !backendVerified,
                    onDigit = ::onDigit,
                    onClear = ::onClear,
                    onBackspace = ::onBackspace,
                )

                if (order.contactlessAllowed) {
                    Button(
                        onClick = { photoLauncher.launch(null) },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = c.cardElevated, contentColor = c.textPrimary),
                    ) {
                        Icon(Icons.Rounded.PhotoCamera, null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(tr(S.PIN_PHOTO_INSTEAD), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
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
                                .size(92.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .border(2.dp, c.emerald, RoundedCornerShape(14.dp)),
                        )
                    }
                }

                if (showCodSection) {
                    PaymentSection(
                        order = order,
                        codDue = codDue,
                        selected = delivery.collectedMode,
                        doorstepUpi = orderDoorstepUpi,
                        onAction = onAction,
                    )
                } else if (orderDoorstepUpi?.isPaid == true) {
                    UpiPaidBanner(orderDoorstepUpi.amountPaise)
                }
            }

            // Pinned Bottom Bar: Exact Error Banner + Complete Delivery CTA
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = c.card,
                tonalElevation = 2.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding(),
                ) {
                    HorizontalDivider(color = c.hairline, thickness = 1.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        errorText?.let { msg ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(c.crimsonSoft)
                                    .border(1.dp, c.crimson.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = c.crimson, modifier = Modifier.size(18.dp))
                                Text(
                                    msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.crimson,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }

                        Button(
                            onClick = { onAction(RiderAction.CompleteDelivery) },
                            enabled = !actionBusy && DeliveryStateMachine.canComplete(delivery),
                            modifier = Modifier.fillMaxWidth().height(54.dp),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = c.ember,
                                contentColor = c.onEmber,
                                disabledContainerColor = c.disabledSurface,
                                disabledContentColor = c.disabledContent,
                            ),
                        ) {
                            if (actionBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = c.onEmber,
                                    strokeWidth = 2.5.dp,
                                )
                                Spacer(Modifier.width(10.dp))
                            }
                            Text(
                                bi("Complete delivery", "Delivery முடி"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PaymentSection(
    order: RiderOrder,
    codDue: Int,
    selected: PaymentCollectedMode?,
    doorstepUpi: DoorstepUpiState?,
    onAction: (RiderAction) -> Unit,
) {
    val c = SandosTheme.colors
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            tr(S.COD_COLLECT, Format.rupees(codDue)),
            style = SandosTheme.numeric.large,
            color = c.amber,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(c.cardElevated)
                .border(1.dp, c.hairline, RoundedCornerShape(14.dp))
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
                DoorstepUpiPanel(
                    state = doorstepUpi,
                    fallbackQrContent = UpiPayment.buildUri(vpa, BuildConfig.SANDOS_UPI_NAME, codDue, order.orderNumber),
                    onRetry = { onAction(RiderAction.RetryDoorstepQr) },
                )
            }
            PaymentCollectedMode.COD_CASH -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(c.emeraldSoft)
                        .border(1.dp, c.emerald.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Check, null, tint = c.emerald, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        tr(S.PAY_CASH_RECEIVED, Format.rupees(codDue)),
                        style = SandosTheme.numeric.medium,
                        color = c.emerald,
                    )
                }
                ChangeHelperBar(orderAmount = codDue, modifier = Modifier.fillMaxWidth())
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
            .height(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) c.ember else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) c.onEmber else c.textSecondary,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Keypad(
    digitsEnabled: Boolean,
    controlsEnabled: Boolean,
    onDigit: (String) -> Unit,
    onClear: () -> Unit,
    onBackspace: () -> Unit,
) {
    val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"))
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { d ->
                    KeyCap(Modifier.weight(1f), digitsEnabled, onClick = { onDigit(d) }) { color ->
                        Text(d, style = SandosTheme.numeric.large, color = color)
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KeyCap(Modifier.weight(1f), controlsEnabled, onClick = onClear) { color ->
                Text(bi("Clear", "அழி"), style = MaterialTheme.typography.titleSmall, color = color, fontWeight = FontWeight.Bold)
            }
            KeyCap(Modifier.weight(1f), digitsEnabled, onClick = { onDigit("0") }) { color ->
                Text("0", style = SandosTheme.numeric.large, color = color)
            }
            KeyCap(Modifier.weight(1f), controlsEnabled, onClick = onBackspace) { color ->
                Icon(Icons.AutoMirrored.Rounded.Backspace, bi("Delete", "நீக்கு"), tint = color, modifier = Modifier.size(24.dp))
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
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(c.cardElevated)
            .border(1.dp, c.hairline, RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content(if (enabled) c.textPrimary else c.textMuted)
    }
}
