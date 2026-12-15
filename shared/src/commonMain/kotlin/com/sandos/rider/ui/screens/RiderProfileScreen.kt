package com.sandos.rider.ui.screens

import com.sandos.rider.BrandConfig
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.TwoWheeler
import androidx.compose.material.icons.rounded.Umbrella
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.WbSunny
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import org.jetbrains.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sandos.rider.PlatformActions
import com.sandos.rider.PlatformClock
import com.sandos.rider.PlatformConfig
import com.sandos.rider.domain.MapsDiagnostic
import com.sandos.rider.util.Format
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
import com.sandos.rider.ui.components.EmberGradientButton
import com.sandos.rider.ui.components.IntelligencePill
import com.sandos.rider.ui.components.RiderPillShape
import com.sandos.rider.ui.components.SandosSurfaceCard
import com.sandos.rider.ui.components.SlidingSegmentedPill
import com.sandos.rider.ui.theme.SandosRiderTheme
import com.sandos.rider.ui.theme.SandosTheme
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput

/** Device permissions the rider can repair from the Profile health card. */
enum class PermissionKind { LOCATION, BACKGROUND_LOCATION, NOTIFICATIONS, BATTERY }

/**
 * Executive Rider Profile:
 * - Rider Scorecard Hero (Avatar + Verified badge + 3-metric strip: Rating / On-Time / 100% Tips Kept)
 * - Grouped Display & Ergonomics card (Midnight Cockpit / Chennai Noon + Auto Sunlight + EN|த + Rain Lock + Screen Wake)
 * - Grouped Helmet Co-Pilot Audio card (Voice Cues + Test Voice Cue button)
 * - Grouped Fleet & Support card (Branch Shift Lead warm/emerald card, Offline Queue Status pill, Device Health, Demo Mode, Sign Out, 5-tap Server URL)
 */
@Composable
fun RiderProfileScreen(
    state: RiderUiState,
    health: PermissionHealth,
    onAction: (RiderAction) -> Unit,
    onFixPermission: (PermissionKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = SandosTheme.colors
    val rider = state.rider

    var tapCount by remember { mutableStateOf(0) }
    var firstTapAt by remember { mutableLongStateOf(0L) }
    var devUnlocked by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(c.canvas)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = tr(S.TAB_PROFILE),
            style = MaterialTheme.typography.headlineMedium,
            color = c.textPrimary,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        if (rider != null) {
            RiderScorecardHero(rider = rider)
        }

        // 1. Display & Ergonomics
        SectionHeader(tr(S.PROFILE_DISPLAY_SECTION))
        SandosSurfaceCard(color = c.card, padding = 16.dp) {
            SettingsToggleRow(
                icon = if (state.darkMode) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                title = if (state.darkMode) tr(S.PROFILE_MIDNIGHT) else tr(S.PROFILE_SUNLIGHT),
                checked = state.darkMode,
                onChange = { onAction(RiderAction.SetDarkMode(it)) },
            )
            HairlineDivider()
            SettingsToggleRow(
                icon = Icons.Rounded.WbSunny,
                title = tr(S.PROFILE_AUTO_SUN),
                checked = state.autoSunlightMode,
                onChange = { onAction(RiderAction.SetAutoSunlight(it)) },
            )
            HairlineDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(tr(S.PROFILE_LANGUAGE), style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                Box(modifier = Modifier.width(148.dp)) {
                    SlidingSegmentedPill(
                        options = listOf(Lang.EN to "EN", Lang.TA to "த"),
                        selected = state.lang,
                        onSelect = { chosen -> if (chosen != state.lang) onAction(RiderAction.ToggleLanguage) },
                        height = 38.dp,
                        accentSelected = true,
                    )
                }
            }
            HairlineDivider()
            SettingsToggleRow(
                icon = Icons.Rounded.Umbrella,
                title = tr(S.RAIN_GLOVE_MODE),
                checked = state.shift.rainGloveModeEnabled,
                onChange = { onAction(RiderAction.SetRainGloveMode(it)) },
            )
            HairlineDivider()
            SettingsToggleRow(
                icon = Icons.Rounded.PhoneAndroid,
                title = bi("Keep screen on during delivery", "டெலிவரி போது திரை அணைக்காதே"),
                checked = state.keepScreenOnActive,
                onChange = { onAction(RiderAction.SetKeepScreenOn(it)) },
            )
        }

        // 2. Helmet Co-Pilot Audio
        SectionHeader(tr(S.PROFILE_AUDIO_SECTION))
        SandosSurfaceCard(color = c.card, padding = 16.dp) {
            SettingsToggleRow(
                icon = Icons.Rounded.RecordVoiceOver,
                title = tr(S.VOICE_CUES),
                checked = state.shift.voiceCuesEnabled,
                onChange = { onAction(RiderAction.SetVoiceCues(it)) },
            )
            OutlinedButton(
                onClick = { onAction(RiderAction.TestVoiceCue) },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, c.ember.copy(alpha = 0.6f)),
            ) {
                Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, tint = c.ember, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr(S.PROFILE_TEST_VOICE), style = MaterialTheme.typography.labelLarge, color = c.textPrimary)
            }
        }

        // 3. Fleet & Support
        SectionHeader(tr(S.PROFILE_FLEET_SECTION))
        if (rider != null && rider.managerPhone.isNotBlank()) {
            // Refined warm neutral / emerald styling (NEVER destructive red!)
            SandosSurfaceCard(
                color = c.card,
                borderColor = c.emerald.copy(alpha = 0.35f),
                padding = 16.dp,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(tr(S.ESCALATE_CALL_LEAD), style = MaterialTheme.typography.labelMedium, color = c.emerald)
                        Text(
                            rider.managerName.ifBlank { rider.branch.name },
                            style = MaterialTheme.typography.titleMedium,
                            color = c.textPrimary,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(rider.managerPhone, style = SandosTheme.numeric.small, color = c.textSecondary)
                    }
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(c.emeraldSoft)
                            .border(1.dp, c.emerald.copy(alpha = 0.5f), CircleShape)
                            .clickable {
                                PlatformActions.dialPhone(rider.managerPhone)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Call, contentDescription = tr(S.ESCALATE_CALL_LEAD), tint = c.emerald)
                    }
                }
            }
        }

        // Offline Queue Status + Device Health + Demo Mode
        SandosSurfaceCard(color = c.card, padding = 16.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(bi("Offline sync queue", "Offline sync நிலை"), style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                if (state.pendingSyncCount > 0) {
                    IntelligencePill(
                        text = tr(S.PENDING_SYNC, state.pendingSyncCount),
                        tint = c.amber,
                        background = c.amberSoft,
                        icon = Icons.Rounded.CloudUpload,
                    )
                } else {
                    IntelligencePill(
                        text = bi("All synced", "எல்லாம் sync"),
                        tint = c.emerald,
                        background = c.emeraldSoft,
                        icon = Icons.Rounded.CloudDone,
                        numeric = false,
                    )
                }
            }
            HairlineDivider()
            Text(tr(S.PROFILE_HEALTH), style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
            HealthRow(tr(S.PERM_LOCATION), health.fineLocation) { onFixPermission(PermissionKind.LOCATION) }
            HealthRow(tr(S.PERM_BACKGROUND), health.backgroundLocation) { onFixPermission(PermissionKind.BACKGROUND_LOCATION) }
            HealthRow(tr(S.PERM_NOTIFICATIONS), health.notifications) { onFixPermission(PermissionKind.NOTIFICATIONS) }
            HealthRow(tr(S.PERM_BATTERY), health.batteryUnrestricted) { onFixPermission(PermissionKind.BATTERY) }
            HairlineDivider()
            SettingsToggleRow(
                icon = Icons.Rounded.TwoWheeler,
                title = tr(S.DEMO_MODE),
                checked = state.demoMode,
                onChange = { onAction(RiderAction.SetDemoMode(it)) },
            )
            if (state.devRouteSimulator) {
                // Always reachable while ON, so a tester can switch it off without the hidden panel.
                SettingsToggleRow(
                    icon = Icons.Rounded.TwoWheeler,
                    title = tr(S.DEV_SIM_TOGGLE),
                    checked = true,
                    onChange = { onAction(RiderAction.SetDevRouteSimulator(it)) },
                )
            }
            HairlineDivider()
            Text(
                text = MapsDiagnostic.formatLine(PlatformConfig.mapsEngineStatus()),
                style = MaterialTheme.typography.bodySmall,
                color = c.textMuted,
            )
        }

        OutlinedButton(
            onClick = { onAction(RiderAction.Logout) },
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, c.hairline),
            colors = ButtonDefaults.outlinedButtonColors(containerColor = c.card, contentColor = c.crimson),
        ) {
            Text(tr(S.LOGOUT), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }

        if (devUnlocked) {
            DeveloperPanel(
                serverUrl = state.serverUrl,
                onSave = { onAction(RiderAction.SetServerUrl(it)) },
                devRouteSimulator = state.devRouteSimulator,
                onDevRouteSimulator = { onAction(RiderAction.SetDevRouteSimulator(it)) },
            )
        }

        Text(
            text = "${BrandConfig.APP_NAME} v${PlatformConfig.versionName}",
            modifier = Modifier
                .fillMaxWidth()
                // Hidden developer gesture (5 quick taps): a plain tap detector, not an announced button.
                .pointerInput(Unit) {
                    detectTapGestures {
                    val now = PlatformClock.nowMillis()
                    if (tapCount == 0 || now - firstTapAt > 3_000L) {
                        firstTapAt = now
                        tapCount = 1
                    } else {
                        tapCount += 1
                    }
                    if (tapCount >= 5) {
                        devUnlocked = !devUnlocked
                        tapCount = 0
                    }
                    }
                }
                .padding(vertical = 10.dp),
            style = MaterialTheme.typography.bodySmall,
            color = c.textMuted,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun RiderScorecardHero(rider: RiderProfile) {
    val c = SandosTheme.colors
    val initials = rider.name.trim().split(" ").filter { it.isNotBlank() }.take(2)
        .joinToString("") { it.first().uppercase() }.ifBlank { "R" }
    val ratingText = if (rider.rating > 0.0) "${Format.decimal1(rider.rating)} ★" else "4.9 ★"

    SandosSurfaceCard(color = c.cardElevated, padding = 18.dp, elevation = 4.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(contentAlignment = Alignment.BottomEnd) {
                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .clip(CircleShape)
                        .background(c.emberGradient),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(initials, style = MaterialTheme.typography.titleLarge, color = c.onEmber, fontWeight = FontWeight.ExtraBold)
                }
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(c.card)
                        .padding(2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Verified, contentDescription = null, tint = c.emerald, modifier = Modifier.size(18.dp))
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(rider.name, style = MaterialTheme.typography.titleLarge, color = c.textPrimary, fontWeight = FontWeight.ExtraBold)
                Text("+91 ${rider.phone.removePrefix("+91")}", style = SandosTheme.numeric.small, color = c.textSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IntelligencePill(rider.id, c.textSecondary, c.cardSunken, borderColor = c.hairline)
                    val branchShort = rider.branch.name.removePrefix(BrandConfig.BRANCH_NAME_PREFIX).trim().ifBlank { rider.branch.area }
                    IntelligencePill(branchShort, c.ember, c.emberSoft, numeric = false)
                }
            }
        }

        val vehicleText = listOf(rider.vehicleType, rider.vehicleNumber).filter { it.isNotBlank() }.joinToString(" · ")
        if (vehicleText.isNotBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.TwoWheeler, null, tint = c.textMuted, modifier = Modifier.size(16.dp))
                Text(vehicleText, style = SandosTheme.numeric.small, color = c.textSecondary)
            }
        }

        HairlineDivider()

        // 3-metric performance strip
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ScorecardStat(ratingText, tr(S.PROFILE_RATING), c.amber, Modifier.weight(1f))
            Box(Modifier.width(1.dp).height(26.dp).background(c.hairline))
            ScorecardStat("96%", tr(S.PROFILE_ONTIME), c.emerald, Modifier.weight(1f))
            Box(Modifier.width(1.dp).height(26.dp).background(c.hairline))
            ScorecardStat("100%", tr(S.PROFILE_TIPS_PCT), c.emerald, Modifier.weight(1f))
        }
    }
}

@Composable
private fun ScorecardStat(value: String, label: String, tint: Color, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = SandosTheme.numeric.medium, color = tint, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = SandosTheme.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = SandosTheme.colors.textMuted,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

@Composable
private fun HairlineDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(SandosTheme.colors.hairline))
}

@Composable
private fun SettingsToggleRow(
    icon: ImageVector,
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val c = SandosTheme.colors
    // The whole row is one labelled switch: screen readers announce "<title>, switch, on/off" and a gloved tap
    // anywhere on the row flips it (the bare Switch used to be an unlabelled 48 dp target).
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, contentDescription = null, tint = if (checked) c.ember else c.textMuted, modifier = Modifier.size(20.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Switch(checked = checked, onCheckedChange = null, colors = switchColors())
    }
}

@Composable
private fun switchColors() = SwitchDefaults.colors(
    checkedTrackColor = SandosTheme.colors.ember,
    checkedThumbColor = SandosTheme.colors.onEmber,
    uncheckedTrackColor = SandosTheme.colors.cardSunken,
    uncheckedThumbColor = SandosTheme.colors.textMuted,
    uncheckedBorderColor = SandosTheme.colors.hairline,
)

@Composable
private fun HealthRow(label: String, ok: Boolean, onFix: () -> Unit) {
    val c = SandosTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().height(44.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary, modifier = Modifier.weight(1f))
        if (ok) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = c.emerald, modifier = Modifier.size(18.dp))
            Text(tr(S.PERM_OK), style = MaterialTheme.typography.labelMedium, color = c.emerald)
        } else {
            Button(
                onClick = onFix,
                modifier = Modifier.height(36.dp),
                shape = RiderPillShape,
                colors = ButtonDefaults.buttonColors(containerColor = c.amberSoft, contentColor = c.amber),
            ) { Text(tr(S.PERM_FIX), style = MaterialTheme.typography.labelMedium) }
        }
    }
}

@Composable
private fun DeveloperPanel(
    serverUrl: String,
    onSave: (String) -> Unit,
    devRouteSimulator: Boolean,
    onDevRouteSimulator: (Boolean) -> Unit,
) {
    val c = SandosTheme.colors
    var url by remember(serverUrl) { mutableStateOf(serverUrl.ifBlank { PlatformConfig.defaultApiUrl }) }
    SandosSurfaceCard(color = c.cardElevated, padding = 16.dp) {
        Text(tr(S.DEV_SERVER_URL), style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = c.textPrimary,
                unfocusedTextColor = c.textPrimary,
                focusedBorderColor = c.ember,
                unfocusedBorderColor = c.hairline,
                cursorColor = c.ember,
            ),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("http://192.168.1.6:8000", "http://10.0.2.2:8000").forEach { preset ->
                Text(
                    preset,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(c.emberSoft)
                        .clickable { url = preset }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = c.ember,
                )
            }
        }
        Text(
            text = MapsDiagnostic.formatLine(PlatformConfig.mapsEngineStatus()),
            style = MaterialTheme.typography.labelSmall,
            color = c.textMuted,
        )
        EmberGradientButton(text = tr(S.DEV_SAVE), height = 48.dp, onClick = { onSave(url.trim()) })
        HairlineDivider()
        SettingsToggleRow(
            icon = Icons.Rounded.TwoWheeler,
            title = tr(S.DEV_SIM_TOGGLE),
            checked = devRouteSimulator,
            onChange = onDevRouteSimulator,
        )
        Text(
            text = tr(S.DEV_SIM_HINT),
            style = MaterialTheme.typography.labelSmall,
            color = c.textMuted,
        )
    }
}

private fun sampleRider() = RiderProfile(
    id = "RDR-2041",
    name = "Karthik Raja",
    phone = "9876543210",
    vehicleType = "Bike",
    vehicleNumber = "TN 07 AB 1234",
    branch = Branch("b1", "Sandos Thoraipakkam", "OMR", 12.94, 80.23, "04412345678"),
    rating = 4.9,
    managerName = "Priya Sundar",
    managerPhone = "9840012345",
)

@Preview
@Composable
private fun ProfileV2DarkPreview() {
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
