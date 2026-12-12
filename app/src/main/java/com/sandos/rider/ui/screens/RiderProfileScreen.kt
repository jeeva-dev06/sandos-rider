package com.sandos.rider.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sandos.rider.BuildConfig
import com.sandos.rider.data.api.Branch
import com.sandos.rider.data.api.RiderProfile
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.LocalLang
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.bi
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.PermissionHealth
import com.sandos.rider.ui.RiderAction
import com.sandos.rider.ui.RiderUiState
import com.sandos.rider.ui.theme.SandosRiderTheme
import com.sandos.rider.ui.theme.SandosTheme
import java.util.Locale

/** Device permissions the rider can repair from the Profile health card. */
enum class PermissionKind { LOCATION, BACKGROUND_LOCATION, NOTIFICATIONS, BATTERY }

/** Rider profile: identity, appearance, language, SOS contact, device health, demo mode, logout. */
@Composable
fun RiderProfileScreen(
    state: RiderUiState,
    health: PermissionHealth,
    onAction: (RiderAction) -> Unit,
    onFixPermission: (PermissionKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SandosTheme.colors
    val context = LocalContext.current
    val rider = state.rider

    var tapCount by remember { mutableStateOf(0) }
    var firstTapAt by remember { mutableLongStateOf(0L) }
    var devUnlocked by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            tr(S.TAB_PROFILE),
            style = MaterialTheme.typography.headlineMedium,
            color = colors.textPrimary,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        if (rider != null) RiderCard(rider)

        ProfileCard {
            Row(
                modifier = Modifier.fillMaxWidth().height(56.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    if (state.darkMode) tr(S.PROFILE_THEME_DARK) else tr(S.PROFILE_THEME_LIGHT),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = state.darkMode,
                    onCheckedChange = { onAction(RiderAction.SetDarkMode(it)) },
                    colors = switchColors(),
                )
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
            Text(tr(S.PROFILE_LANGUAGE), style = MaterialTheme.typography.labelLarge, color = colors.textMuted)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LangButton("EN", state.lang == Lang.EN, Modifier.weight(1f)) {
                    if (state.lang != Lang.EN) onAction(RiderAction.ToggleLanguage)
                }
                LangButton("த", state.lang == Lang.TA, Modifier.weight(1f)) {
                    if (state.lang != Lang.TA) onAction(RiderAction.ToggleLanguage)
                }
            }
        }

        ProfileCard {
            ToggleRow(tr(S.VOICE_CUES), state.shift.voiceCuesEnabled) { onAction(RiderAction.SetVoiceCues(it)) }
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
            ToggleRow(tr(S.RAIN_GLOVE_MODE), state.shift.rainGloveModeEnabled) { onAction(RiderAction.SetRainGloveMode(it)) }
        }

        if (rider != null && rider.managerPhone.isNotBlank()) {
            ProfileCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(tr(S.SOS_CALL_MANAGER), style = MaterialTheme.typography.labelLarge, color = colors.crimson)
                        Text(
                            rider.managerName.ifBlank { rider.branch.name },
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary,
                        )
                        Text(rider.managerPhone, style = SandosTheme.numeric.small, color = colors.textSecondary)
                    }
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(colors.crimson)
                            .clickable {
                                context.startActivity(
                                    Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + rider.managerPhone))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Call, contentDescription = tr(S.SOS_CALL_MANAGER), tint = Color.White)
                    }
                }
            }
        }

        ProfileCard {
            Text(tr(S.PROFILE_HEALTH), style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
            HealthRow(tr(S.PERM_LOCATION), health.fineLocation) { onFixPermission(PermissionKind.LOCATION) }
            HealthRow(tr(S.PERM_BACKGROUND), health.backgroundLocation) { onFixPermission(PermissionKind.BACKGROUND_LOCATION) }
            HealthRow(tr(S.PERM_NOTIFICATIONS), health.notifications) { onFixPermission(PermissionKind.NOTIFICATIONS) }
            HealthRow(tr(S.PERM_BATTERY), health.batteryUnrestricted) { onFixPermission(PermissionKind.BATTERY) }
        }

        ProfileCard {
            Row(
                modifier = Modifier.fillMaxWidth().height(56.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(tr(S.DEMO_MODE), style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                Switch(
                    checked = state.demoMode,
                    onCheckedChange = { onAction(RiderAction.SetDemoMode(it)) },
                    colors = switchColors(),
                )
            }
        }

        OutlinedButton(
            onClick = { onAction(RiderAction.Logout) },
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(18.dp),
            border = androidx.compose.foundation.BorderStroke(1.5.dp, colors.crimson),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.crimson),
        ) { Text(tr(S.LOGOUT), style = MaterialTheme.typography.titleMedium) }

        if (BuildConfig.DEBUG && devUnlocked) {
            DeveloperPanel(serverUrl = state.serverUrl, onSave = { onAction(RiderAction.SetServerUrl(it)) })
        }

        Text(
            text = "Sandos Rider v${BuildConfig.VERSION_NAME}",
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = BuildConfig.DEBUG) {
                    val now = System.currentTimeMillis()
                    if (tapCount == 0 || now - firstTapAt > 3_000L) {
                        firstTapAt = now
                        tapCount = 1
                    } else {
                        tapCount += 1
                    }
                    if (tapCount >= 5) {
                        devUnlocked = true
                        tapCount = 0
                    }
                }
                .padding(vertical = 16.dp),
            style = MaterialTheme.typography.bodySmall,
            color = colors.textMuted,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

@Composable
private fun switchColors() = SwitchDefaults.colors(
    checkedTrackColor = SandosTheme.colors.ember,
    checkedThumbColor = SandosTheme.colors.onEmber,
    uncheckedTrackColor = SandosTheme.colors.cardElevated,
    uncheckedThumbColor = SandosTheme.colors.textMuted,
    uncheckedBorderColor = SandosTheme.colors.hairline,
)

@Composable
private fun ProfileCard(content: @Composable ColumnScope.() -> Unit) {
    val colors = SandosTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(colors.card)
            .border(1.dp, colors.hairline, RoundedCornerShape(22.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
private fun RiderCard(rider: RiderProfile) {
    val colors = SandosTheme.colors
    val initials = rider.name.trim().split(" ").filter { it.isNotBlank() }.take(2)
        .joinToString("") { it.first().uppercase() }.ifBlank { "R" }
    ProfileCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(
                modifier = Modifier.size(64.dp).clip(CircleShape).background(colors.emberSoft),
                contentAlignment = Alignment.Center,
            ) {
                Text(initials, style = MaterialTheme.typography.titleLarge, color = colors.ember, fontWeight = FontWeight.ExtraBold)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(rider.name, style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
                Text("+91 ${rider.phone.removePrefix("+91")}", style = SandosTheme.numeric.small, color = colors.textSecondary)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Star, contentDescription = null, tint = colors.amber, modifier = Modifier.size(20.dp))
                Spacer(Modifier.size(4.dp))
                Text(String.format(Locale.US, "%.1f", rider.rating), style = SandosTheme.numeric.small, color = colors.textPrimary)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
        InfoLine(tr(S.PROFILE_RIDER_ID), rider.id)
        InfoLine(tr(S.PROFILE_VEHICLE), listOf(rider.vehicleType, rider.vehicleNumber).filter { it.isNotBlank() }.joinToString(" · "))
        InfoLine(bi("Branch", "கிளை"), rider.branch.name)
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    val colors = SandosTheme.colors
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = colors.textMuted)
        Text(value, style = SandosTheme.numeric.small, color = colors.textPrimary)
    }
}

@Composable
private fun LangButton(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = SandosTheme.colors
    Box(
        modifier = modifier
            .height(56.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) colors.ember else colors.cardElevated)
            .border(1.dp, if (selected) colors.ember else colors.hairline, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.titleLarge,
            color = if (selected) colors.onEmber else colors.textSecondary,
            fontWeight = FontWeight.ExtraBold,
        )
    }
}

@Composable
private fun HealthRow(label: String, ok: Boolean, onFix: () -> Unit) {
    val colors = SandosTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().height(56.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = colors.textPrimary, modifier = Modifier.weight(1f))
        if (ok) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = colors.emerald, modifier = Modifier.size(22.dp))
            Text(tr(S.PERM_OK), style = MaterialTheme.typography.labelLarge, color = colors.emerald)
        } else {
            Button(
                onClick = onFix,
                modifier = Modifier.height(48.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.amberSoft, contentColor = colors.amber),
            ) { Text(tr(S.PERM_FIX), style = MaterialTheme.typography.labelLarge) }
        }
    }
}

@Composable
private fun DeveloperPanel(serverUrl: String, onSave: (String) -> Unit) {
    val colors = SandosTheme.colors
    var url by remember(serverUrl) { mutableStateOf(serverUrl.ifBlank { BuildConfig.DEFAULT_API_URL }) }
    ProfileCard {
        Text(tr(S.DEV_SERVER_URL), style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = colors.textPrimary,
                unfocusedTextColor = colors.textPrimary,
                focusedBorderColor = colors.ember,
                unfocusedBorderColor = colors.hairline,
                cursorColor = colors.ember,
            ),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("http://192.168.1.6:8000", "http://10.0.2.2:8000").forEach { preset ->
                Text(
                    preset,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.emberSoft)
                        .clickable { url = preset }
                        .padding(horizontal = 10.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.ember,
                )
            }
        }
        Button(
            onClick = { onSave(url.trim()) },
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(containerColor = colors.ember, contentColor = colors.onEmber),
        ) { Text(tr(S.DEV_SAVE), style = MaterialTheme.typography.titleMedium) }
    }
}

private fun sampleRider() = RiderProfile(
    id = "RDR-2041",
    name = "Karthik Raja",
    phone = "9876543210",
    vehicleType = "Bike",
    vehicleNumber = "TN 07 AB 1234",
    branch = Branch("b1", "Sandos Perungudi", "Perungudi", 12.96, 80.24, "04412345678"),
    rating = 4.8,
    managerName = "Meena Devi",
    managerPhone = "9840012345",
)

@Preview(showBackground = true, heightDp = 1400)
@Composable
private fun ProfilePreviewDark() {
    SandosRiderTheme(darkTheme = true) {
        CompositionLocalProvider(LocalLang provides Lang.EN) {
            RiderProfileScreen(
                state = RiderUiState(rider = sampleRider(), isLoggedIn = true),
                health = PermissionHealth(fineLocation = true, notifications = true),
                onAction = {},
                onFixPermission = {},
            )
        }
    }
}

@Preview(showBackground = true, heightDp = 1400)
@Composable
private fun ProfilePreviewDaylightTamil() {
    SandosRiderTheme(darkTheme = false) {
        CompositionLocalProvider(LocalLang provides Lang.TA) {
            RiderProfileScreen(
                state = RiderUiState(rider = sampleRider(), isLoggedIn = true, lang = Lang.TA, darkMode = false, demoMode = true),
                health = PermissionHealth(fineLocation = true, backgroundLocation = true, notifications = true, batteryUnrestricted = true),
                onAction = {},
                onFixPermission = {},
            )
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().height(56.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.titleMedium,
            color = SandosTheme.colors.textPrimary,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = onChange, colors = switchColors())
    }
}
