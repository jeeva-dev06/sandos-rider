package com.sandos.rider.ui

import com.sandos.rider.ui.components.RiderTestTags
import androidx.compose.ui.platform.testTag
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.TwoWheeler
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.sandos.rider.data.api.DutyStatus
import com.sandos.rider.data.api.RejectReason
import com.sandos.rider.i18n.LocalLang
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.components.IncomingOrderOfferSheet
import com.sandos.rider.ui.components.AutoShrinkText
import com.sandos.rider.ui.components.LocalRainLock
import com.sandos.rider.ui.components.RainGloveOverlay
import com.sandos.rider.ui.components.RainLockBar
import com.sandos.rider.ui.screens.ActiveDeliveryScreen
import com.sandos.rider.ui.screens.CashVaultScreen
import com.sandos.rider.ui.screens.EarningsScreen
import com.sandos.rider.ui.screens.PermissionKind
import com.sandos.rider.ui.screens.RiderHomeScreen
import com.sandos.rider.ui.screens.RiderLoginScreen
import com.sandos.rider.ui.screens.RiderProfileScreen
import com.sandos.rider.ui.theme.SandosRiderTheme
import com.sandos.rider.ui.theme.SandosTheme

/**
 * Cross-platform root UI shared across Android and iOS: theme + language providers, login gate,
 * 5-tab navigation scaffold, dispatch offer sheet, Rain/Glove screen lock, and snackbar host.
 */
@Composable
fun SharedRiderApp(
    state: RiderUiState,
    onAction: (RiderAction) -> Unit,
    permissionHealth: PermissionHealth = PermissionHealth(),
    onFixPermission: (PermissionKind) -> Unit = {},
    shortcutTarget: String? = null,
    onShortcutHandled: () -> Unit = {},
) {
    SandosRiderTheme(darkTheme = state.darkMode) {
        CompositionLocalProvider(LocalLang provides state.lang) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(SandosTheme.colors.canvas),
            ) {
                when {
                    !state.settingsLoaded -> Unit
                    !state.isLoggedIn -> RiderLoginScreen(state = state, onAction = onAction)
                    else -> SharedLoggedInShell(
                        state = state,
                        dispatch = onAction,
                        health = permissionHealth,
                        onFixPermission = onFixPermission,
                        shortcutTarget = shortcutTarget,
                        onShortcutHandled = onShortcutHandled,
                    )
                }
            }
        }
    }
}

@Composable
private fun SharedLoggedInShell(
    state: RiderUiState,
    dispatch: (RiderAction) -> Unit,
    health: PermissionHealth,
    onFixPermission: (PermissionKind) -> Unit,
    shortcutTarget: String?,
    onShortcutHandled: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(RiderTab.HOME) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.activeOrder?.id) {
        if (state.activeOrder != null) tab = RiderTab.ACTIVE
    }

    LaunchedEffect(shortcutTarget) {
        when (shortcutTarget) {
            "GO_ONLINE" -> {
                tab = RiderTab.HOME
                if (state.duty == DutyStatus.OFFLINE) dispatch(RiderAction.ToggleDuty)
                onShortcutHandled()
            }
            "ACTIVE" -> {
                tab = RiderTab.ACTIVE
                onShortcutHandled()
            }
            "CASH" -> {
                tab = RiderTab.CASH
                onShortcutHandled()
            }
            "SOS" -> {
                tab = if (state.activeOrder != null) RiderTab.ACTIVE else RiderTab.HOME
                dispatch(RiderAction.TriggerSos)
                onShortcutHandled()
            }
        }
    }

    LaunchedEffect(state.lastDeliveredPayout) {
        if (state.lastDeliveredPayout != null && state.activeOrder == null) tab = RiderTab.HOME
    }

    LaunchedEffect(state.message?.id) {
        val msg = state.message ?: return@LaunchedEffect
        snackbar.showSnackbar(msg.text)
        dispatch(RiderAction.DismissMessage)
    }

    val offer = state.incomingOffer
    RainGloveOverlay(
        rainMode = state.shift.rainGloveModeEnabled,
        locked = state.screenLocked,
        onLockChange = { dispatch(RiderAction.SetScreenLocked(it)) },
    ) {
        Scaffold(
            // The full-screen offer covers the tabs: keep screen readers from walking the hidden screen behind it.
            modifier = if (offer != null) Modifier.clearAndSetSemantics {} else Modifier,
            containerColor = SandosTheme.colors.canvas,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = { RiderBottomBar(tab, state.activeOrder != null) { tab = it } },
        ) { padding ->
            Crossfade(targetState = tab, label = "tab", modifier = Modifier.padding(padding)) { current ->
                when (current) {
                    RiderTab.HOME -> RiderHomeScreen(
                        state = state,
                        onAction = dispatch,
                        onOpenActive = { tab = RiderTab.ACTIVE },
                    )
                    RiderTab.ACTIVE -> ActiveDeliveryScreen(state = state, onAction = dispatch)
                    RiderTab.CASH -> CashVaultScreen(
                        state = state,
                        onAction = dispatch,
                        modifier = Modifier.statusBarsPadding(),
                    )
                    RiderTab.EARNINGS -> EarningsScreen(
                        state = state,
                        onAction = dispatch,
                        modifier = Modifier.statusBarsPadding(),
                    )
                    RiderTab.PROFILE -> RiderProfileScreen(
                        state = state,
                        health = health,
                        onAction = dispatch,
                        onFixPermission = onFixPermission,
                        modifier = Modifier.statusBarsPadding(),
                    )
                }
            }
        }
    }

    if (offer != null) {
        IncomingOrderOfferSheet(
            offer = offer,
            secondsLeft = state.offerSecondsLeft,
            onAccept = { dispatch(RiderAction.AcceptOffer(offer.offerId)) },
            onDecline = { reason: RejectReason -> dispatch(RiderAction.DeclineOffer(offer.offerId, reason)) },
            rainGloveMode = state.shift.rainGloveModeEnabled,
            fuelRatePerKm = state.fuelRatePerKm,
        )
    }
}

@Composable
private fun RiderBottomBar(selected: RiderTab, hasActiveOrder: Boolean, onSelect: (RiderTab) -> Unit) {
    val c = SandosTheme.colors
    val rainLock = LocalRainLock.current
    Column(Modifier.testTag(RiderTestTags.BOTTOM_NAV).background(c.card)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.hairline))
        if (rainLock != null) RainLockBar(onLock = rainLock)
        // Each tab gets a full fifth of the width (Material's NavigationBar spends 48 dp on gaps, which cut
        // "Cash Vault" and the Tamil labels at 360 dp); labels shrink to fit instead of ending in "…".
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .heightIn(min = 72.dp)
                .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RiderTab.entries.forEach { tab ->
                val label = when (tab) {
                    RiderTab.HOME -> tr(S.TAB_HOME)
                    RiderTab.ACTIVE -> tr(S.TAB_ACTIVE)
                    RiderTab.CASH -> tr(S.TAB_CASH)
                    RiderTab.EARNINGS -> tr(S.TAB_EARNINGS)
                    RiderTab.PROFILE -> tr(S.TAB_PROFILE)
                }
                val icon = when (tab) {
                    RiderTab.HOME -> Icons.Rounded.Home
                    RiderTab.ACTIVE -> Icons.Rounded.TwoWheeler
                    RiderTab.CASH -> Icons.Rounded.Payments
                    RiderTab.EARNINGS -> Icons.AutoMirrored.Rounded.TrendingUp
                    RiderTab.PROFILE -> Icons.Rounded.AccountCircle
                }
                RiderTabItem(
                    label = label,
                    icon = icon,
                    selected = selected == tab,
                    showDot = tab == RiderTab.ACTIVE && hasActiveOrder,
                    onClick = { onSelect(tab) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun RiderTabItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    showDot: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = SandosTheme.colors
    val tint = if (selected) c.ember else c.textMuted
    // The visible label sets the size floor in dp, not sp: at 1.3x system font plus the rain / glove boost an
    // 8 sp floor alone would still be wider than a fifth of a 360 dp screen for the Tamil labels.
    val minLabel = with(LocalDensity.current) { 9.dp.toSp() }
    Column(
        modifier = modifier
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(if (selected) c.emberSoft else Color.Transparent)
                .padding(horizontal = 18.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (showDot) {
                BadgedBox(badge = { Badge(containerColor = c.ember) }) { Icon(icon, contentDescription = label, tint = tint) }
            } else {
                Icon(icon, contentDescription = label, tint = tint)
            }
        }
        AutoShrinkText(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = tint,
            minFontSize = minLabel,
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
        )
    }
}
