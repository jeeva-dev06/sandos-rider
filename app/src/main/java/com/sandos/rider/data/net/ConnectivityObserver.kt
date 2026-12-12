package com.sandos.rider.data.net

import kotlinx.coroutines.flow.StateFlow

/** True when the device has a validated internet connection. */
interface ConnectivityObserver {
    val isOnline: StateFlow<Boolean>
}
