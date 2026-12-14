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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sandos.rider.PlatformActions
import com.sandos.rider.data.api.DutyStatus
import com.sandos.rider.di.AppContainer
import com.sandos.rider.i18n.RiderStrings
import com.sandos.rider.i18n.S
import com.sandos.rider.location.AdaptiveLocationPolicy
import com.sandos.rider.location.RiderLiveNotification
import com.sandos.rider.location.RiderLocationService
import com.sandos.rider.ui.screens.PermissionKind

/**
 * Android host wrapper around `:shared` [SharedRiderApp]: handles system bars, foreground location
 * permissions, ongoing live-delivery notifications, bike-mount keep-screen-on, and PDF share sheets.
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

    var health by remember { mutableStateOf(readPermissionHealth(context)) }
    val latestState by rememberUpdatedState(state)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, state.isLoggedIn) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && latestState.isLoggedIn) {
                health = readPermissionHealth(context)
                val s = latestState
                val active = s.activeOrder
                container.tracking.apply(AdaptiveLocationPolicy.modeFor(s.duty, active?.status), active?.id)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val onlinePermissions = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        health = readPermissionHealth(context)
        if (result[Manifest.permission.ACCESS_FINE_LOCATION] == true) viewModel.dispatch(RiderAction.ToggleDuty)
    }
    val singlePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { health = readPermissionHealth(context) }

    val guardedDispatch: (RiderAction) -> Unit = { action ->
        val goingOnline = action is RiderAction.ToggleDuty && state.duty == DutyStatus.OFFLINE
        if (goingOnline && !RiderLocationService.hasFineLocation(context)) {
            onlinePermissions.launch(onlinePermissionSet())
        } else {
            viewModel.dispatch(action)
        }
    }

    LaunchedEffect(
        state.isLoggedIn,
        state.activeOrder?.id,
        state.activeOrder?.status,
        state.waitPay?.amount,
        state.lang,
        state.batch?.focusedOrderId,
    ) {
        if (!state.isLoggedIn) return@LaunchedEffect
        val active = state.activeOrder
        val bagColor = state.batch?.slot(active?.id.orEmpty())?.slot?.bagColorTag ?: active?.bagColor
        RiderLiveNotification.sync(context, active, bagColor, state.waitPay, state.lang)
    }

    val keepAwake = state.isLoggedIn && state.activeOrder != null && state.keepScreenOnActive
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

    LaunchedEffect(state.statementExport) {
        val ready = state.statementExport as? StatementExport.Ready ?: return@LaunchedEffect
        PlatformActions.shareStatement(ready.uri, RiderStrings.get(state.lang, S.STATEMENT_TITLE))
        viewModel.dispatch(RiderAction.StatementHandled)
    }

    SharedRiderApp(
        state = state,
        onAction = guardedDispatch,
        permissionHealth = health,
        onFixPermission = { kind ->
            when (kind) {
                PermissionKind.LOCATION -> onlinePermissions.launch(onlinePermissionSet())
                PermissionKind.BACKGROUND_LOCATION -> requestBackgroundLocation(context, health) {
                    singlePermission.launch(it)
                }
                PermissionKind.NOTIFICATIONS -> if (Build.VERSION.SDK_INT >= 33) {
                    singlePermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                PermissionKind.BATTERY -> openBatterySettings(context)
            }
        },
        shortcutTarget = shortcutTarget,
        onShortcutHandled = onShortcutHandled,
    )
}

@Composable
private fun SystemBarsFollowTheme(dark: Boolean) {
    val activity = LocalContext.current as? ComponentActivity ?: return
    LaunchedEffect(dark) {
        val transparent = android.graphics.Color.TRANSPARENT
        val style = if (dark) {
            SystemBarStyle.dark(transparent)
        } else {
            SystemBarStyle.light(transparent, Color(0x33000000).toArgb())
        }
        activity.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }
}

private fun onlinePermissionSet(): Array<String> = buildList {
    add(Manifest.permission.ACCESS_FINE_LOCATION)
    add(Manifest.permission.ACCESS_COARSE_LOCATION)
    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
}.toTypedArray()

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
