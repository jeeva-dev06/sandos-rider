package com.sandos.rider

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.window.ComposeUIViewController
import com.sandos.rider.domain.MapsEngineKind
import com.sandos.rider.i18n.RiderStrings
import com.sandos.rider.i18n.S
import com.sandos.rider.ui.PermissionHealth
import com.sandos.rider.ui.RiderAction
import com.sandos.rider.ui.RiderViewModel
import com.sandos.rider.ui.SharedRiderApp
import com.sandos.rider.ui.StatementExport
import com.sandos.rider.ui.screens.PermissionKind
import platform.UIKit.UIViewController

/**
 * Entry point called by the SwiftUI host (`iosApp/SandosRider/ContentView.swift`).
 * Configures secrets from Apple's `Info.plist` / `Config.xcconfig` at runtime without baking them into Git.
 */
@Suppress("unused")
fun MainViewController(
    versionName: String,
    defaultApiUrl: String,
    googleMapsApiKey: String,
    sandosUpiVpa: String = BrandConfig.DEFAULT_UPI_VPA,
    sandosUpiName: String = BrandConfig.DEFAULT_UPI_PAYEE_NAME,
): UIViewController {
    PlatformConfig.configure(
        versionName = versionName.ifBlank { "2.2.1" },
        defaultApiUrl = defaultApiUrl.ifBlank { "https://sandos-backend.onrender.com" },
        sandosUpiVpa = sandosUpiVpa,
        sandosUpiName = sandosUpiName,
        googleMapsApiKey = googleMapsApiKey,
        fallbackEngine = MapsEngineKind.APPLE_MAPKIT,
    )
    return ComposeUIViewController {
        val container = remember { IosAppContainer() }
        val viewModel = remember {
            RiderViewModel(
                settings = container.settings,
                repositories = container.repository,
                tokenStore = container.tokenStore,
                offlineQueue = container.offlineQueue,
                connectivity = container.connectivity.isOnline,
                tracking = container.tracking,
                locationProvider = { container.locationTracker.lastKnown() },
                voice = container.newVoiceAnnouncer(),
                statementExporter = container.statementExporter,
                locationUpdates = container.locationTracker.liveLocation,
            )
        }
        val state by viewModel.state.collectAsStateWithLifecycle()
        val hasLocation by container.locationTracker.hasLocationPermission.collectAsStateWithLifecycle()

        LaunchedEffect(Unit) {
            container.sessionExpired.collect { viewModel.dispatch(RiderAction.Logout) }
        }
        LaunchedEffect(state.statementExport) {
            val ready = state.statementExport as? StatementExport.Ready ?: return@LaunchedEffect
            PlatformActions.shareStatement(ready.uri, RiderStrings.get(state.lang, S.STATEMENT_TITLE))
            viewModel.dispatch(RiderAction.StatementHandled)
        }

        SharedRiderApp(
            state = state,
            onAction = viewModel::dispatch,
            permissionHealth = PermissionHealth(
                fineLocation = hasLocation,
                backgroundLocation = hasLocation,
                notifications = true,
                batteryUnrestricted = true,
            ),
            onFixPermission = { kind ->
                if (kind == PermissionKind.LOCATION || kind == PermissionKind.BACKGROUND_LOCATION) {
                    container.locationTracker.requestPermission()
                }
            },
        )
    }
}
