package com.sandos.rider.ui.components

import com.sandos.rider.PlatformHaptics

/** Distinct tactile haptic signatures for gloved / bike-mount riding. */
enum class RiderHapticEvent {
    NEW_OFFER,
    SLIDE_CONFIRMED,
    BAG_VERIFIED,
    PIN_ACCEPTED,
    PIN_REJECTED,
    CASH_LIMIT_WARNING,
}

object RiderHaptics {
    fun trigger(event: RiderHapticEvent) {
        PlatformHaptics.trigger(event)
    }
}
