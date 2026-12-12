package com.sandos.rider.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sandos.rider.data.api.DutyStatus
import com.sandos.rider.data.api.RejectReason
import com.sandos.rider.di.AppContainer
import com.sandos.rider.i18n.LocalLang
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.tr
import com.sandos.rider.location.AdaptiveLocationPolicy
import com.sandos.rider.location.RiderLiveNotification
import com.sandos.rider.location.RiderLocationService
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
 * App shell: theme + language providers, login gate, bottom navigation, the full-screen
 * dispatch offer overlay, snackbar messages and runtime-permission orchestration.
 */
@Composable
fun RiderRoot(
    viewModel: RiderViewModel,
    container: AppContainer,
    shortcutTarget: String? = null,
    onShortcutHandled: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    SystemBarsFollowTheme(dark = state.darkMode)

    LaunchedEffect(Unit) {
        container.sessionExpired.collect { viewModel.dispatch(RiderAction.Logout) }
    }

    LaunchedEffect(state.isLoggedIn) {
        if (!state.isLoggedIn) RiderLiveNotification.cancel(context)
    }

    SandosRiderTheme(darkTheme = state.darkMode) {
        CompositionLocalProvider(LocalLang provides state.lang) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(SandosTheme.colors.canvas),
            ) {
                when {
                    !state.settingsLoaded -> Unit // splash screen is still showing
                    !state.isLoggedIn -> RiderLoginScreen(state = state, onAction = viewModel::dispatch)
                    else -> LoggedInShell(
                        state = state,
                        dispatch = viewModel::dispatch,
                        context = context,
                        container = container,
                        shortcutTarget = shortcutTarget,
                        onShortcutHandled = onShortcutHandled,
                    )
                }
            }
        }
    }
}

@Composable
private fun LoggedInShell(
    state: RiderUiState,
    dispatch: (RiderAction) -> Unit,
    context: Context,
    container: AppContainer,
    shortcutTarget: String?,
    onShortcutHandled: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(RiderTab.HOME) }
    val snackbar = remember { SnackbarHostState() }
    var health by remember { mutableStateOf(readPermissionHealth(context)) }

    // On every resume: refresh permission health (the rider may be back from system settings) and
    // re-assert the tracking mode, since the location service is not sticky and may have been reclaimed.
    val latestState by rememberUpdatedState(state)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                health = readPermissionHealth(context)
                val s = latestState
                val active = s.activeOrder
                container.tracking.apply(AdaptiveLocationPolicy.modeFor(s.duty, active?.status), active?.id)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Going online needs precise location (+ notifications on Android 13+) before the service may start.
    val onlinePermissions = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        health = readPermissionHealth(context)
        if (result[Manifest.permission.ACCESS_FINE_LOCATION] == true) dispatch(RiderAction.ToggleDuty)
    }
    val singlePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { health = readPermissionHealth(context) }

    val guardedDispatch: (RiderAction) -> Unit = { action ->
        val goingOnline = action is RiderAction.ToggleDuty && state.duty == DutyStatus.OFFLINE
        if (goingOnline && !RiderLocationService.hasFineLocation(context)) {
            onlinePermissions.launch(onlinePermissionSet())
        } else {
            dispatch(action)
        }
    }

    // Jump to the Active tab as soon as an order is accepted.
    LaunchedEffect(state.activeOrder?.id) {
        if (state.activeOrder != null) tab = RiderTab.ACTIVE
    }
    // Live active-delivery ongoing status bar notification (Navigate + Call 1-tap actions).
    LaunchedEffect(
        state.activeOrder?.id,
        state.activeOrder?.status,
        state.waitPay?.amount,
        state.lang,
        state.batch?.focusedOrderId,
    ) {
        val active = state.activeOrder
        val bagColor = state.batch?.slot(active?.id.orEmpty())?.slot?.bagColorTag ?: active?.bagColor
        RiderLiveNotification.sync(context, active, bagColor, state.waitPay, state.lang)
    }
    // Bike-mount screen-wake lock while an active delivery is in progress.
    val keepAwake = state.activeOrder != null && state.keepScreenOnActive
    DisposableEffect(keepAwake) {
        val window = (context as? Activity)?.window
        if (keepAwake) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
    // App shortcut quick-launch dispatch.
    LaunchedEffect(shortcutTarget) {
        when (shortcutTarget) {
            "GO_ONLINE" -> {
                tab = RiderTab.HOME
                if (state.duty == DutyStatus.OFFLINE) guardedDispatch(RiderAction.ToggleDuty)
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
    // Back to Home after a completed delivery to celebrate the payout.
    LaunchedEffect(state.lastDeliveredPayout) {
        // A corridor batch keeps the rider on the Active tab until the last drop.
        if (state.lastDeliveredPayout != null && state.activeOrder == null) tab = RiderTab.HOME
    }
    // Monthly statement PDF: hand the FileProvider URI to the system share sheet, read-only.
    LaunchedEffect(state.statementExport) {
        val ready = state.statementExport as? StatementExport.Ready ?: return@LaunchedEffect
        shareStatement(context, ready.uri, com.sandos.rider.i18n.RiderStrings.get(state.lang, S.STATEMENT_TITLE))
        dispatch(RiderAction.StatementHandled)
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
                    onAction = guardedDispatch,
                    onOpenActive = { tab = RiderTab.ACTIVE },
                )
                RiderTab.ACTIVE -> ActiveDeliveryScreen(state = state, onAction = guardedDispatch)
                RiderTab.CASH -> CashVaultScreen(
                    state = state,
                    onAction = guardedDispatch,
                    modifier = Modifier.statusBarsPadding(),
                )
                RiderTab.EARNINGS -> EarningsScreen(
                    state = state,
                    onAction = guardedDispatch,
                    modifier = Modifier.statusBarsPadding(),
                )
                RiderTab.PROFILE -> RiderProfileScreen(
                    state = state,
                    health = health,
                    onAction = guardedDispatch,
                    modifier = Modifier.statusBarsPadding(),
                    onFixPermission = { kind ->
                        when (kind) {
                            PermissionKind.LOCATION -> onlinePermissions.launch(onlinePermissionSet())
                            PermissionKind.BACKGROUND_LOCATION -> requestBackgroundLocation(context, health) {
                                singlePermission.launch(it)
                            }
                            PermissionKind.NOTIFICATIONS -> if (Build.VERSION.SDK_INT >= 33) {
                                singlePermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                openAppSettings(context)
                            }
                            PermissionKind.BATTERY -> openBatterySettings(context)
                        }
                    },
                )
            }
        }
    }
    }

    state.incomingOffer?.let { offer ->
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

/** ACTION_SEND for the generated statement; only a read grant on that one content:// URI is passed on. */
private fun shareStatement(context: Context, uri: String, title: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, Uri.parse(uri))
        putExtra(Intent.EXTRA_SUBJECT, title)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(chooser)
    } catch (e: android.content.ActivityNotFoundException) {
        // No app can receive a PDF; the statement stays in the app cache.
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

/** Status / navigation bar icons follow the in-app theme, not the system theme. */
@Composable
private fun SystemBarsFollowTheme(dark: Boolean) {
    val activity = LocalContext.current as? ComponentActivity ?: return
    LaunchedEffect(dark) {
        val transparent = android.graphics.Color.TRANSPARENT
        val style = if (dark) {
            SystemBarStyle.dark(transparent)
        } else {
            SystemBarStyle.light(transparent, androidx.compose.ui.graphics.Color(0x33000000).toArgb())
        }
        activity.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }
}

private fun onlinePermissionSet(): Array<String> = buildList {
    add(Manifest.permission.ACCESS_FINE_LOCATION)
    add(Manifest.permission.ACCESS_COARSE_LOCATION)
    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
}.toTypedArray()

/**
 * Android 10: background location can be requested in-app. Android 11+: the system only allows it
 * from the app's settings page ("Allow all the time"), after precise location is granted.
 */
private fun requestBackgroundLocation(context: Context, health: PermissionHealth, launch: (String) -> Unit) {
    when {
        Build.VERSION.SDK_INT < 29 -> Unit
        !health.fineLocation -> launch(Manifest.permission.ACCESS_FINE_LOCATION)
        Build.VERSION.SDK_INT == 29 -> launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        else -> openAppSettings(context)
    }
}

private fun openAppSettings(context: Context) {
    context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}

@SuppressLint("BatteryLife")
private fun openBatterySettings(context: Context) {
    val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(direct) }.onFailure {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}

private fun readPermissionHealth(context: Context): PermissionHealth {
    val power = ContextCompat.getSystemService(context, PowerManager::class.java)
    return PermissionHealth(
        fineLocation = RiderLocationService.hasFineLocation(context),
        backgroundLocation = RiderLocationService.hasBackgroundLocation(context),
        notifications = RiderLocationService.hasNotificationPermission(context),
        batteryUnrestricted = power?.isIgnoringBatteryOptimizations(context.packageName) == true,
    )
}
