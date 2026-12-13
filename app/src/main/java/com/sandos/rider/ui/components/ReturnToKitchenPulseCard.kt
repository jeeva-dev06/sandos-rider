package com.sandos.rider.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sandos.rider.data.api.KitchenReturnPulse
import com.sandos.rider.data.api.PickupChance
import com.sandos.rider.domain.MapGeoMath
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.LocalLang
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.theme.SandosRiderTheme
import com.sandos.rider.ui.theme.SandosTheme

/** Corridor demand & return-to-kitchen forecast card shown to idle riders. */
@Composable
fun ReturnToKitchenPulseCard(pulse: KitchenReturnPulse, modifier: Modifier = Modifier) {
    val c = SandosTheme.colors
    val lang = LocalLang.current
    val context = LocalContext.current

    val transition = rememberInfiniteTransition(label = "pulse")
    val scale by transition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.14f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "flame",
    )
    val (chanceColor, chanceSoft, chanceLabel) = when (pulse.expectedPickupChance) {
        PickupChance.HIGH -> Triple(c.emerald, c.emeraldSoft, tr(S.PULSE_HIGH))
        PickupChance.MEDIUM -> Triple(c.amber, c.amberSoft, tr(S.PULSE_MEDIUM))
        PickupChance.LOW -> Triple(c.textMuted, c.cardElevated, tr(S.PULSE_LOW))
    }

    SandosSurfaceCard(
        modifier = modifier,
        color = c.card,
        borderColor = chanceColor.copy(alpha = 0.4f),
        padding = 14.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(
                    Icons.Rounded.LocalFireDepartment,
                    null,
                    tint = c.ember,
                    modifier = Modifier.size(22.dp).scale(scale),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "${tr(S.PULSE_TITLE)} · ${pulse.branchName.removePrefix("Sandos ").trim()}",
                    style = MaterialTheme.typography.titleSmall,
                    color = c.textSecondary,
                )
            }
            IntelligencePill(chanceLabel, chanceColor, chanceSoft, numeric = false)
        }

        Text(
            text = if (lang == Lang.TA) pulse.messageTa else pulse.messageEn,
            style = MaterialTheme.typography.titleMedium,
            color = c.textPrimary,
            fontWeight = FontWeight.Bold,
        )

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BreathingStatusDot(color = chanceColor, size = 7.dp)
            Text(
                text = tr(S.PULSE_GRILLING, pulse.grillingOrdersCount),
                style = SandosTheme.numeric.small,
                color = c.textSecondary,
            )
        }

        EmberGradientButton(
            text = tr(S.PULSE_NAVIGATE_BACK),
            icon = Icons.Rounded.Navigation,
            height = 48.dp,
            onClick = { navigateToBranch(context, pulse.branchLat, pulse.branchLng) },
        )
    }
}

private fun navigateToBranch(context: Context, lat: Double, lng: Double) {
    val safe = MapGeoMath.sanitizePoint(lat, lng)
    val nav = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${safe.lat},${safe.lng}&mode=d"))
        .setPackage("com.google.android.apps.maps")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(nav)
    } catch (_: ActivityNotFoundException) {
        val geo = Intent(Intent.ACTION_VIEW, Uri.parse("geo:${safe.lat},${safe.lng}?q=${safe.lat},${safe.lng}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(geo)
        } catch (_: ActivityNotFoundException) {
            // No maps app installed.
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun PulsePreview() {
    SandosRiderTheme {
        androidx.compose.runtime.CompositionLocalProvider(LocalLang provides Lang.EN) {
            ReturnToKitchenPulseCard(
                KitchenReturnPulse(
                    branchName = "Sandos Thoraipakkam",
                    branchLat = 12.94,
                    branchLng = 80.23,
                    grillingOrdersCount = 4,
                    expectedPickupChance = PickupChance.HIGH,
                    messageEn = "4 orders grilling · Head back now for likely next pickup in ~6 mins",
                    messageTa = "4 order grill ஆகுது · இப்போ திரும்பினா உடனே pickup கிடைக்கும்",
                ),
                Modifier,
            )
        }
    }
}
