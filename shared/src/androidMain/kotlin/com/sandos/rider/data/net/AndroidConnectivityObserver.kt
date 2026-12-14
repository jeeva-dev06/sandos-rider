package com.sandos.rider.data.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn

/**
 * [ConnectivityObserver] driven by the system default network: online means the default network has
 * INTERNET and has been VALIDATED (captive portals and dead Wi-Fi read as offline).
 * Requires `android.permission.ACCESS_NETWORK_STATE`.
 */
class AndroidConnectivityObserver(context: Context, scope: CoroutineScope) : ConnectivityObserver {

    private val connectivityManager: ConnectivityManager? =
        context.applicationContext.getSystemService(ConnectivityManager::class.java)

    override val isOnline: StateFlow<Boolean> = callbackFlow {
        val manager = connectivityManager
        if (manager == null) {
            awaitClose { }
            return@callbackFlow
        }
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                trySend(networkCapabilities.isUsable())
            }

            override fun onLost(network: Network) {
                trySend(false)
            }

            override fun onUnavailable() {
                trySend(false)
            }
        }
        val registered = try {
            manager.registerDefaultNetworkCallback(callback)
            true
        } catch (e: RuntimeException) {
            // SecurityException without the permission, or the per-app callback limit was hit.
            false
        }
        trySend(currentlyOnline())
        awaitClose {
            if (registered) {
                try {
                    manager.unregisterNetworkCallback(callback)
                } catch (e: IllegalArgumentException) {
                    // Already unregistered.
                }
            }
        }
    }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, currentlyOnline())

    private fun currentlyOnline(): Boolean {
        val manager = connectivityManager ?: return false
        return try {
            val network = manager.activeNetwork ?: return false
            manager.getNetworkCapabilities(network)?.isUsable() == true
        } catch (e: SecurityException) {
            false
        }
    }

    private fun NetworkCapabilities.isUsable(): Boolean =
        hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}
