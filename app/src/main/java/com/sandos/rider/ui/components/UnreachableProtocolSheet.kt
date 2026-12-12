package com.sandos.rider.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.sandos.rider.data.api.UnreachableResolution
import com.sandos.rider.domain.UnreachableProtocolStateMachine
import com.sandos.rider.domain.UnreachableState
import com.sandos.rider.domain.UnreachableStep
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.LocalLang
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.RiderAction
import com.sandos.rider.ui.theme.SandosRiderTheme
import com.sandos.rider.ui.theme.SandosTheme
import com.sandos.rider.util.Format
import java.io.File
import java.io.FileOutputStream

/** 5-minute customer-unreachable protocol: audit checklist, countdown and penalty-free close. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnreachableProtocolSheet(
    state: UnreachableState,
    nowMs: Long,
    customerPhone: String,
    onAction: (RiderAction) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = SandosTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = c.card,
        contentColor = c.textPrimary,
    ) {
        UnreachableProtocolContent(state, nowMs, customerPhone, onAction)
    }
}

@Composable
private fun UnreachableProtocolContent(
    state: UnreachableState,
    nowMs: Long,
    customerPhone: String,
    onAction: (RiderAction) -> Unit,
) {
    val c = SandosTheme.colors
    val context = LocalContext.current
    val remaining = UnreachableProtocolStateMachine.remainingSteps(state, nowMs)
    val secondsLeft = UnreachableProtocolStateMachine.secondsRemaining(state, nowMs)
    val eligible = UnreachableProtocolStateMachine.isEligible(state, nowMs)
    val callsDone = UnreachableStep.CALLS !in remaining
    val pingDone = UnreachableStep.PING !in remaining
    val photoDone = UnreachableStep.GATE_PHOTO !in remaining

    val photoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap: Bitmap? ->
        if (bitmap != null) {
            runCatching {
                val dir = File(context.cacheDir, "unreachable").apply { mkdirs() }
                val file = File(dir, "${state.orderId}.jpg")
                FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out) }
                onAction(RiderAction.AttachGatePhoto(Uri.fromFile(file).toString()))
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            tr(S.UNREACHABLE_TITLE),
            style = MaterialTheme.typography.titleLarge,
            color = c.textPrimary,
            fontWeight = FontWeight.Bold,
        )

        CountdownRing(secondsLeft)

        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            AuditTick(tr(S.UNREACHABLE_CALLS, state.callAttemptsCount), callsDone)
            AuditTick(tr(S.UNREACHABLE_PING), pingDone)
            AuditTick(tr(S.UNREACHABLE_PHOTO), photoDone)
        }

        if (state.isClosed) {
            Text(
                tr(S.UNREACHABLE_CLOSED),
                style = MaterialTheme.typography.titleSmall,
                color = c.emerald,
                textAlign = TextAlign.Center,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                ActionButton(Icons.Rounded.Phone, tr(S.UNREACHABLE_CALL_NOW), enabled = true) {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_DIAL, Uri.parse("tel:$customerPhone"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                    onAction(RiderAction.LogUnreachableCall)
                }
                ActionButton(
                    Icons.AutoMirrored.Rounded.Send,
                    tr(S.UNREACHABLE_SEND_PING),
                    enabled = state.pingSentAtEpochMs == null,
                ) { onAction(RiderAction.SendUnreachablePing) }
                ActionButton(Icons.Rounded.PhotoCamera, tr(S.UNREACHABLE_TAKE_PHOTO), enabled = true) {
                    photoLauncher.launch(null)
                }
                state.gatePhotoUri?.let { uri ->
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(uri)
                            .memoryCachePolicy(CachePolicy.DISABLED)
                            .diskCachePolicy(CachePolicy.DISABLED)
                            .build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(96.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .border(2.dp, c.emerald, RoundedCornerShape(16.dp)),
                    )
                }
            }

            CloseSection(eligible = eligible, onAction = onAction)

            TextButton(
                onClick = { onAction(RiderAction.CancelUnreachable) },
                modifier = Modifier.height(48.dp),
            ) {
                Text(
                    tr(S.CANCEL),
                    style = MaterialTheme.typography.labelLarge,
                    color = c.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun CountdownRing(secondsLeft: Int) {
    val c = SandosTheme.colors
    val total = UnreachableProtocolStateMachine.PROTOCOL_SECONDS
    val done = secondsLeft <= 0
    val target = (secondsLeft.toFloat() / total).coerceIn(0f, 1f)
    val fraction by animateFloatAsState(target, tween(400), label = "ring")
    val color = if (done) c.emerald else c.ember
    val track = c.hairline
    Box(modifier = Modifier.size(176.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(176.dp)) {
            val stroke = 14.dp.toPx()
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
            drawArc(
                color, -90f, 360f * fraction, false, Offset(inset, inset), arcSize,
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
        Text(
            Format.clock(secondsLeft),
            style = SandosTheme.numeric.timer,
            color = color,
        )
    }
}

@Composable
private fun AuditTick(label: String, done: Boolean) {
    val c = SandosTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().height(40.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(if (done) c.emerald else Color.Transparent)
                .border(2.dp, if (done) c.emerald else c.textMuted, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            this@Row.AnimatedVisibility(visible = done, enter = scaleIn(tween(220)) + fadeIn(tween(220))) {
                Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (done) c.textPrimary else c.textSecondary,
            fontWeight = if (done) FontWeight.Bold else FontWeight.Normal,
        )
    }
}

@Composable
private fun ActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val c = SandosTheme.colors
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().height(56.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = c.cardElevated,
            contentColor = c.textPrimary,
            disabledContainerColor = c.cardElevated,
            disabledContentColor = c.textMuted,
        ),
    ) {
        Icon(icon, null, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun CloseSection(eligible: Boolean, onAction: (RiderAction) -> Unit) {
    val c = SandosTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (eligible) c.emeraldSoft else c.cardElevated)
            .border(1.dp, if (eligible) c.emerald else c.hairline, shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (eligible) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                null,
                tint = if (eligible) c.emerald else c.textMuted,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                if (eligible) tr(S.UNREACHABLE_CLOSE) else tr(S.UNREACHABLE_INCOMPLETE),
                style = MaterialTheme.typography.titleSmall,
                color = if (eligible) c.emerald else c.textSecondary,
                fontWeight = FontWeight.Bold,
            )
        }
        if (eligible) {
            Button(
                onClick = { onAction(RiderAction.CloseUnreachable(UnreachableResolution.RETURN_TO_BRANCH)) },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.emerald, contentColor = Color.White),
            ) { Text(tr(S.UNREACHABLE_RETURN), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
            Button(
                onClick = { onAction(RiderAction.CloseUnreachable(UnreachableResolution.SAFE_DROP_AT_GATE)) },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.emerald, contentColor = Color.White),
            ) { Text(tr(S.UNREACHABLE_SAFE_DROP), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
        }
    }
}

@Preview(showBackground = true, heightDp = 900)
@Composable
private fun UnreachableProtocolPreview() {
    SandosRiderTheme {
        CompositionLocalProvider(LocalLang provides Lang.EN) {
            val now = 1_000_000L
            val state = UnreachableState(
                orderId = "ord-1042",
                startedAtEpochMs = now - 120_000L,
                callAttemptsAtEpochMs = listOf(now - 100_000L),
                pingSentAtEpochMs = now - 60_000L,
            )
            UnreachableProtocolContent(state, now, "+919940123042") {}
        }
    }
}
