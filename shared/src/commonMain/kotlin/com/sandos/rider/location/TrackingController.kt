package com.sandos.rider.location

/** How aggressively GPS is sampled. See AdaptiveLocationPolicy. */
enum class TrackingMode { OFF, IDLE_ONLINE, ACTIVE_DELIVERY }

/** Seam between the view-model and the Android foreground service (fake in tests). */
fun interface TrackingController {
    fun apply(mode: TrackingMode, activeOrderId: String?)
}
