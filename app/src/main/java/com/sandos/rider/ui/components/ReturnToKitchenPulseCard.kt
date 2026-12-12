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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sandos.rider.data.api.KitchenReturnPulse
import com.sandos.rider.data.api.PickupChance
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.LocalLang
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.theme.SandosRiderTheme
import com.sandos.rider.ui.theme.SandosTheme

/** Live kitchen demand card shown to idle riders. */
@Composable
fun ReturnToKitchenPulseCard(pulse: KitchenReturnPulse, modifier: Modifier = Modifier) {
    val colors = SandosTheme.colors
    val lang = LocalLang.current
    val context = LocalContext.current
    val shape = RoundedCornerShape(22.dp)

    val transition = rememberInfiniteTransition(label = "pulse")
    val scale by transition.animateFloat(
        initialValue = 0.9f, targetValue = 1.15f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "flame",
    )
    val (chanceColor, chanceSoft, chanceLabel) = when (pulse.expectedPickupChance) {
        PickupChance.HIGH -> Triple(colors.emerald, colors.emeraldSoft, tr(S.PULSE_HIGH))
        PickupChance.MEDIUM -> Triple(colors.amber, colors.amberSoft, tr(S.PULSE_MEDIUM))
        PickupChance.LOW -> Triple(colors.textMuted, colors.cardElevated, tr(S.PULSE_LOW))
    }

    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.card)
            .border(1.dp, colors.hairline, shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.LocalFireDepartment, null, tint = colors.ember,
                modifier = Modifier.size(28.dp).scale(scale),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                "${tr(S.PULSE_TITLE)} · ${pulse.branchName}",
                style = MaterialTheme.typography.titleSmall, color = colors.textSecondary,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            if (lang == Lang.TA) pulse.messageTa else pulse.messageEn,
            style = MaterialTheme.typography.headlineSmall, color = colors.textPrimary,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                chanceLabel,
                style = MaterialTheme.typography.labelLarge, color = chanceColor,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(chanceSoft)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                tr(S.PULSE_GRILLING, pulse.grillingOrdersCount),
                style = SandosTheme.numeric.small, color = colors.textSecondary,
            )
        }
        Button(
            onClick = { navigateToBranch(context, pulse.branchLat, pulse.branchLng) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = colors.ember, contentColor = colors.onEmber),
        ) {
            Icon(Icons.Rounded.Navigation, null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(tr(S.PULSE_NAVIGATE_BACK), style = MaterialTheme.typography.titleSmall)
        }
    }
}

private fun navigateToBranch(context: Context, lat: Double, lng: Double) {
    val nav = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$lat,$lng&mode=d"))
        .setPackage("com.google.android.apps.maps")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(nav)
    } catch (_: ActivityNotFoundException) {
        val geo = Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lng?q=$lat,$lng"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(geo)
        } catch (_: ActivityNotFoundException) {
            // no maps app installed; nothing more to do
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
                    branchName = "Sandos OMR", branchLat = 12.94, branchLng = 80.23, grillingOrdersCount = 6,
                    expectedPickupChance = PickupChance.HIGH,
                    messageEn = "6 orders on the grill. Come back now!", messageTa = "6 order grill-ல. உடனே வாங்க!",
                ),
                Modifier.padding(12.dp),
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun PulseTaLowPreview() {
    SandosRiderTheme(darkTheme = false) {
        androidx.compose.runtime.CompositionLocalProvider(LocalLang provides Lang.TA) {
            ReturnToKitchenPulseCard(
                KitchenReturnPulse(
                    branchName = "Sandos OMR", branchLat = 12.94, branchLng = 80.23, grillingOrdersCount = 1,
                    expectedPickupChance = PickupChance.LOW,
                    messageEn = "Quiet right now.", messageTa = "இப்போ அமைதியா இருக்கு.",
                ),
                Modifier.padding(12.dp),
            )
        }
    }
}
