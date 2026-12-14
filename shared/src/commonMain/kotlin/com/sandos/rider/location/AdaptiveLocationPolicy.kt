package com.sandos.rider.location

import com.sandos.rider.data.api.DutyStatus
import com.sandos.rider.data.api.OrderStatus
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Requested fix quality. Maps to fused-provider priorities in [RiderLocationService]. */
enum class LocationAccuracy { HIGH, BALANCED }

/**
 * One sampling configuration for the fused location provider plus the telemetry throttle.
 *
 * @property intervalMs desired interval between fixes, and the maximum silence between pings.
 * @property minDistanceMeters minimum displacement before an early ping is allowed.
 * @property accuracy requested fix quality.
 * @property maxUpdateDelayMs how long the provider may batch fixes before delivering them.
 */
data class LocationPolicy(
    val intervalMs: Long,
    val minDistanceMeters: Float,
    val accuracy: LocationAccuracy,
    val maxUpdateDelayMs: Long,
)

/**
 * Pure, JVM-testable rules that decide how often the rider's position is sampled and sent.
 *
 * Battery strategy:
 * - [TrackingMode.OFF] returns `null`: no location request at all (zero drain).
 * - [TrackingMode.IDLE_ONLINE]: 20 s / 30 m, balanced power, batched up to 40 s. Below
 *   [LOW_BATTERY_PCT] (15 %) it stretches to 40 s / 60 m, batched up to 80 s, because idle
 *   positions only feed nearby-order dispatch.
 * - [TrackingMode.ACTIVE_DELIVERY]: 5 s / 10 m, high accuracy, no batching (5 s), because the
 *   customer watches this trip live. Below [CRITICAL_BATTERY_PCT] (10 %) it eases to 8 s / 15 m
 *   (still high accuracy, no batching) so a nearly flat phone survives to the drop-off while the
 *   live map still refreshes several times per street block.
 *
 * Unknown battery readings (negative values) are treated as a full battery.
 */
object AdaptiveLocationPolicy {

    const val LOW_BATTERY_PCT = 15
    const val CRITICAL_BATTERY_PCT = 10

    /** Minimum gap between two pings, even when the rider moves fast (debounce). */
    const val MIN_SEND_GAP_MS = 2_000L

    private const val EARTH_RADIUS_M = 6_371_008.8

    val ACTIVE_DELIVERY = LocationPolicy(5_000L, 10f, LocationAccuracy.HIGH, 5_000L)
    val ACTIVE_DELIVERY_CRITICAL = LocationPolicy(8_000L, 15f, LocationAccuracy.HIGH, 8_000L)
    val IDLE_ONLINE = LocationPolicy(20_000L, 30f, LocationAccuracy.BALANCED, 40_000L)
    val IDLE_ONLINE_LOW_BATTERY = LocationPolicy(40_000L, 60f, LocationAccuracy.BALANCED, 80_000L)

    private val TERMINAL = setOf(OrderStatus.DELIVERED, OrderStatus.CANCELLED)

    /** OFFLINE → OFF; online with a non-terminal active order → ACTIVE_DELIVERY; else IDLE_ONLINE. */
    fun modeFor(duty: DutyStatus, activeOrderStatus: OrderStatus?): TrackingMode = when {
        duty == DutyStatus.OFFLINE -> TrackingMode.OFF
        activeOrderStatus != null && activeOrderStatus !in TERMINAL -> TrackingMode.ACTIVE_DELIVERY
        else -> TrackingMode.IDLE_ONLINE
    }

    /** Sampling policy for [mode] at [batteryPct]; `null` means do not request location at all. */
    fun policyFor(mode: TrackingMode, batteryPct: Int = 100): LocationPolicy? {
        val battery = if (batteryPct < 0) 100 else batteryPct
        return when (mode) {
            TrackingMode.OFF -> null
            TrackingMode.ACTIVE_DELIVERY ->
                if (battery < CRITICAL_BATTERY_PCT) ACTIVE_DELIVERY_CRITICAL else ACTIVE_DELIVERY
            TrackingMode.IDLE_ONLINE ->
                if (battery < LOW_BATTERY_PCT) IDLE_ONLINE_LOW_BATTERY else IDLE_ONLINE
        }
    }

    /**
     * Whether a fix at ([lat], [lng]) taken at [nowMs] should be sent as telemetry.
     *
     * True when nothing was sent yet, when [LocationPolicy.intervalMs] has elapsed since the last
     * ping (heartbeat), or when the rider moved at least [LocationPolicy.minDistanceMeters] and
     * at least [MIN_SEND_GAP_MS] has passed since the last ping. A clock that went backwards is
     * treated as "never sent" so tracking can never stall.
     */
    fun shouldSend(
        lastSentAtMs: Long?,
        lastLat: Double?,
        lastLng: Double?,
        nowMs: Long,
        lat: Double,
        lng: Double,
        policy: LocationPolicy,
    ): Boolean {
        if (lastSentAtMs == null) return true
        val elapsed = nowMs - lastSentAtMs
        if (elapsed < 0) return true
        if (elapsed >= policy.intervalMs) return true
        if (elapsed < MIN_SEND_GAP_MS) return false
        if (lastLat == null || lastLng == null) return true
        return distanceMeters(lastLat, lastLng, lat, lng) >= policy.minDistanceMeters
    }

    /** Great-circle (haversine) distance in metres. */
    fun distanceMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val dLat = toRadians(lat2 - lat1)
        val dLng = toRadians(lng2 - lng1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(toRadians(lat1)) * cos(toRadians(lat2)) * sin(dLng / 2) * sin(dLng / 2)
        return 2 * EARTH_RADIUS_M * asin(min(1.0, sqrt(a)))
    }

    private fun toRadians(deg: Double): Double = deg * kotlin.math.PI / 180.0
}
