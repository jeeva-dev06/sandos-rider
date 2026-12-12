package com.sandos.rider.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sandos.rider.data.api.GeoPoint
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.LocalLang
import com.sandos.rider.i18n.QuickChat
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.theme.SandosRiderTheme
import com.sandos.rider.ui.theme.SandosTheme
import kotlinx.coroutines.delay

/**
 * Navigate / call buttons plus a scrolling row of quick-chat presets for the customer.
 */
@Composable
fun RiderQuickCommBar(
    navTarget: GeoPoint,
    navLabel: String,
    customerPhone: String?,
    onQuickChat: (QuickChat) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SandosTheme.colors
    val context = LocalContext.current
    var sentChat by remember { mutableStateOf<QuickChat?>(null) }

    LaunchedEffect(sentChat) {
        if (sentChat != null) {
            delay(1600)
            sentChat = null
        }
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = { launchNavigation(context, navTarget, navLabel) },
                modifier = Modifier
                    .weight(1f)
                    .height(56.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.ember, contentColor = colors.onEmber),
            ) {
                Icon(Icons.Rounded.Navigation, null, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr(S.NAVIGATE), style = MaterialTheme.typography.titleSmall, maxLines = 1)
            }
            OutlinedButton(
                onClick = { customerPhone?.let { launchDialer(context, it) } },
                enabled = !customerPhone.isNullOrBlank(),
                modifier = Modifier
                    .weight(1f)
                    .height(56.dp),
                shape = RoundedCornerShape(18.dp),
                border = androidx.compose.foundation.BorderStroke(1.5.dp, if (customerPhone.isNullOrBlank()) colors.hairline else colors.ember),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = colors.ember,
                    disabledContentColor = colors.textMuted,
                ),
            ) {
                Icon(Icons.Rounded.Call, null, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr(S.CALL_CUSTOMER), style = MaterialTheme.typography.titleSmall, maxLines = 1)
            }
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(QuickChat.entries.toList(), key = { it.name }) { chat ->
                val sent = sentChat == chat
                Row(
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .clip(CircleShape)
                        .background(if (sent) colors.emeraldSoft else colors.card)
                        .border(1.dp, if (sent) colors.emerald else colors.hairline, CircleShape)
                        .clickable {
                            sentChat = chat
                            onQuickChat(chat)
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AnimatedVisibility(
                        visible = sent,
                        enter = scaleIn() + fadeIn(),
                        exit = scaleOut() + fadeOut(),
                    ) {
                        Row {
                            Icon(Icons.Rounded.Check, null, tint = colors.emerald, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                        }
                    }
                    Text(
                        text = tr(chat.key),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (sent) colors.emerald else colors.textPrimary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

private fun launchNavigation(context: Context, target: GeoPoint, label: String) {
    val lat = target.lat
    val lng = target.lng
    val mapsIntent = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$lat,$lng&mode=d"))
        .setPackage("com.google.android.apps.maps")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(mapsIntent)
    } catch (e: ActivityNotFoundException) {
        val geoIntent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lng?q=$lat,$lng(${Uri.encode(label)})"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(geoIntent)
        } catch (ignored: ActivityNotFoundException) {
            // No navigation app installed; nothing more to do.
        }
    }
}

private fun launchDialer(context: Context, phone: String) {
    val dial = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(dial)
    } catch (ignored: ActivityNotFoundException) {
        // Device cannot place calls.
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF100F0E, widthDp = 380)
@Composable
private fun RiderQuickCommBarPreview() {
    SandosRiderTheme {
        CompositionLocalProvider(LocalLang provides Lang.EN) {
            RiderQuickCommBar(
                navTarget = GeoPoint(12.96, 80.24),
                navLabel = "Perungudi",
                customerPhone = "+919876543210",
                onQuickChat = {},
                modifier = Modifier.padding(12.dp),
            )
        }
    }
}
