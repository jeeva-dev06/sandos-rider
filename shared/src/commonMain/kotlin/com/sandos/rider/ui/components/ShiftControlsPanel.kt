package com.sandos.rider.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.Umbrella
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import org.jetbrains.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sandos.rider.data.api.BreakReason
import com.sandos.rider.data.api.ShiftControlsState
import com.sandos.rider.domain.ShiftControlsReducer
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.LocalLang
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.RiderAction
import com.sandos.rider.ui.theme.SandosRiderTheme
import com.sandos.rider.ui.theme.SandosTheme
import com.sandos.rider.util.Format

private fun reasonIcon(r: BreakReason): ImageVector = when (r) {
    BreakReason.FUEL -> Icons.Rounded.LocalGasStation
    BreakReason.WATER -> Icons.Rounded.WaterDrop
    BreakReason.PRAYER -> Icons.Rounded.SelfImprovement
    BreakReason.REST -> Icons.Rounded.Bedtime
}

private fun reasonKey(r: BreakReason): S = when (r) {
    BreakReason.FUEL -> S.BREAK_FUEL
    BreakReason.WATER -> S.BREAK_WATER
    BreakReason.PRAYER -> S.BREAK_PRAYER
    BreakReason.REST -> S.BREAK_REST
}

/** Home-screen shift controls: penalty-free break, heading-home filter, rain/glove + voice toggles. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShiftControlsPanel(
    shift: ShiftControlsState,
    nowMs: Long,
    onAction: (RiderAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SandosTheme.colors
    val shape = RoundedCornerShape(22.dp)
    val lang = LocalLang.current
    var chipsOpen by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    val onBreak = shift.isOnBreak && ShiftControlsReducer.breakSecondsLeft(shift, nowMs) > 0

    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.card)
            .border(1.dp, colors.hairline, shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // (a) break
        if (onBreak) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.amberSoft)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Coffee, null, tint = colors.amber, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        tr(S.BREAK_ON, Format.clock(ShiftControlsReducer.breakSecondsLeft(shift, nowMs))),
                        style = SandosTheme.numeric.medium, color = colors.amber,
                    )
                    Spacer(Modifier.size(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.VerifiedUser, null, tint = colors.emerald, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            tr(S.BREAK_STREAK_SAFE),
                            style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                            color = colors.emerald,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(
                    onClick = { onAction(RiderAction.EndBreak) },
                    modifier = Modifier.heightIn(min = 48.dp),
                    border = BorderStroke(1.dp, colors.amber),
                ) { Text(tr(S.BREAK_END), color = colors.amber) }
            }
        } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(colors.cardElevated)
                    .clickable(role = Role.Button) { chipsOpen = !chipsOpen }
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Coffee, null, tint = colors.ember, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    tr(S.BREAK_TAKE),
                    style = androidx.compose.material3.MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary, modifier = Modifier.weight(1f),
                )
                Text(
                    "${shift.breaksUsedToday}/${ShiftControlsReducer.MAX_BREAKS_PER_DAY}",
                    style = SandosTheme.numeric.small, color = colors.textMuted,
                )
                Spacer(Modifier.width(6.dp))
                Icon(
                    if (chipsOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    null, tint = colors.textSecondary,
                )
            }
            if (chipsOpen) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BreakReason.values().forEach { r ->
                        Row(
                            Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .border(1.dp, colors.ember, RoundedCornerShape(24.dp))
                                .background(colors.emberSoft)
                                .clickable(role = Role.Button) {
                                    chipsOpen = false
                                    onAction(RiderAction.StartBreak(r))
                                }
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(reasonIcon(r), null, tint = colors.ember, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                tr(reasonKey(r)),
                                style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                                color = colors.textPrimary,
                            )
                        }
                    }
                }
            }
        }

        // (b) heading home
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .toggleable(
                        value = shift.headingHomeEnabled,
                        role = Role.Switch,
                        onValueChange = { onAction(RiderAction.SetHeadingHome(it)) },
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Home, null, tint = colors.textSecondary, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    tr(S.HEADING_HOME),
                    style = androidx.compose.material3.MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary, modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = shift.headingHomeEnabled,
                    onCheckedChange = null,
                    colors = SwitchDefaults.colors(checkedTrackColor = colors.emerald),
                )
            }
            Box {
                Row(
                    Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .border(1.dp, colors.hairline, RoundedCornerShape(24.dp))
                        .clickable(role = Role.DropdownList) { menuOpen = true }
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val shown = shift.homeAreaName.ifBlank { tr(S.HOME_AREA) }
                    Text(
                        presetLabel(shown, lang),
                        style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                        color = if (shift.homeAreaName.isBlank()) colors.textMuted else colors.textPrimary,
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Rounded.ExpandMore, null, tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    ShiftControlsReducer.HOME_AREA_PRESETS.forEach { p ->
                        DropdownMenuItem(
                            text = { Text(if (lang == Lang.TA) p.nameTa else p.name) },
                            modifier = Modifier.heightIn(min = 48.dp),
                            onClick = {
                                menuOpen = false
                                onAction(RiderAction.SetHomeArea(p.name, p.lat, p.lng))
                            },
                        )
                    }
                }
            }
            if (shift.headingHomeEnabled && shift.homeAreaName.isNotBlank()) {
                Text(
                    tr(S.HEADING_HOME_HINT, presetLabel(shift.homeAreaName, lang)),
                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                    color = colors.emerald,
                )
            }
        }

        // (c) quick toggles
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuickToggle(
                Icons.Rounded.Umbrella, tr(S.RAIN_GLOVE_MODE), shift.rainGloveModeEnabled,
                { onAction(RiderAction.SetRainGloveMode(it)) }, Modifier.weight(1f),
            )
            QuickToggle(
                Icons.Rounded.RecordVoiceOver, tr(S.VOICE_CUES), shift.voiceCuesEnabled,
                { onAction(RiderAction.SetVoiceCues(it)) }, Modifier.weight(1f),
            )
        }
    }
}

private fun presetLabel(name: String, lang: Lang): String {
    if (lang != Lang.TA) return name
    return ShiftControlsReducer.HOME_AREA_PRESETS.firstOrNull { it.name.equals(name, true) }?.nameTa ?: name
}

@Composable
private fun QuickToggle(
    icon: ImageVector,
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SandosTheme.colors
    val shape = RoundedCornerShape(16.dp)
    val tint: Color = if (checked) colors.ember else colors.textSecondary
    Row(
        modifier
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(if (checked) colors.emberSoft else colors.cardElevated)
            .border(1.dp, if (checked) colors.ember else colors.hairline, shape)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            label,
            style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
            color = if (checked) colors.textPrimary else colors.textSecondary,
            maxLines = 2,
        )
    }
}

@Preview
@Composable
private fun ShiftControlsPanelPreview() {
    SandosRiderTheme {
        androidx.compose.runtime.CompositionLocalProvider(LocalLang provides Lang.EN) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ShiftControlsPanel(
                    ShiftControlsState(headingHomeEnabled = true, homeAreaName = "Tambaram", rainGloveModeEnabled = true),
                    nowMs = 0, onAction = {},
                )
                ShiftControlsPanel(
                    ShiftControlsState(isOnBreak = true, breakEndsAtEpochMs = 600_000, breakReason = BreakReason.FUEL, breaksUsedToday = 1),
                    nowMs = 0, onAction = {},
                )
            }
        }
    }
}

@Preview
@Composable
private fun ShiftControlsPanelTaPreview() {
    SandosRiderTheme(darkTheme = false) {
        androidx.compose.runtime.CompositionLocalProvider(LocalLang provides Lang.TA) {
            ShiftControlsPanel(ShiftControlsState(), nowMs = 0, onAction = {}, modifier = Modifier.padding(12.dp))
        }
    }
}
