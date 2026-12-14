package com.sandos.rider.ui

import androidx.compose.animation.Crossfade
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
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sandos.rider.data.api.DutyStatus
import com.sandos.rider.data.api.RejectReason
import com.sandos.rider.i18n.LocalLang
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.components.IncomingOrderOfferSheet
import com.sandos.rider.ui.components.RainGloveOverlay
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

    RainGloveOverlay(
        rainMode = state.shift.rainGloveModeEnabled,
        locked = state.screenLocked,
        onLockChange = { dispatch(RiderAction.SetScreenLocked(it)) },
    ) {
        Scaffold(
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

    val offer = state.incomingOffer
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
    Column {
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.hairline))
        NavigationBar(containerColor = c.card, tonalElevation = 0.dp) {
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
                NavigationBarItem(
                    selected = selected == tab,
                    onClick = { onSelect(tab) },
                    icon = {
                        if (tab == RiderTab.ACTIVE && hasActiveOrder) {
                            BadgedBox(badge = { Badge(containerColor = c.ember) }) { Icon(icon, contentDescription = label) }
                        } else {
                            Icon(icon, contentDescription = label)
                        }
                    },
                    label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = c.ember,
                        selectedTextColor = c.ember,
                        indicatorColor = c.emberSoft,
                        unselectedIconColor = c.textMuted,
                        unselectedTextColor = c.textMuted,
                    ),
                )
            }
        }
    }
}
