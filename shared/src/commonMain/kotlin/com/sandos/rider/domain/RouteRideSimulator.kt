package com.sandos.rider.domain

import com.sandos.rider.data.api.GeoPoint
import com.sandos.rider.data.api.LocationPing
import com.sandos.rider.data.api.OrderStatus

/** Dev simulator cruise speeds: the chip cycles 1x (~30 km/h) -> 3x (~90 km/h) -> 6x (~180 km/h). */
enum class SimSpeed(val multiplier: Int, val kmh: Double) {
    X1(1, 30.0),
    X3(3, 90.0),
    X6(6, 180.0);

    val label: String get() = "${multiplier}x"
    val metersPerSecond: Double get() = kmh * 1_000.0 / 3_600.0

    fun next(): SimSpeed = entries[(ordinal + 1) % entries.size]
}

/** Which road the simulator drives for the order's current stage. */
enum class SimLegKind { TO_KITCHEN, TO_DROP }

data class SimLegPlan(
    val kind: SimLegKind,
    val origin: GeoPoint,
    val target: GeoPoint,
    /** The ride auto-pauses this many metres short of [target] (kitchen gate / customer drop). */
    val stopShortMeters: Double,
    /** True when the origin is a synthetic approach point (the tester was already at the kitchen). */
    val syntheticOrigin: Boolean = false,
)

/**
 * Smart leg start for couch testing:
 * - Heading to kitchen (ASSIGNED / AT_KITCHEN): from the current GPS fix, or from a point ~2 km out
 *   when the tester is already within 150 m of the kitchen, to the kitchen.
 * - En route (PICKED_UP): always from SANDOS Thoraipakkam (the order's kitchen) to the customer drop.
 */
object SimulatorLegPlanner {
    const val KITCHEN_NEAR_METERS = 150.0
    const val APPROACH_METERS = 2_000.0
    /** Approach from the south-west along OMR / Thoraipakkam–Pallavaram Radial Road. */
    const val APPROACH_BEARING = 215.0
    const val KITCHEN_STOP_METERS = 10.0
    const val DROP_STOP_METERS = 15.0

    /** The fallback kitchen from [com.sandos.rider.BrandConfig] (Sandos Thoraipakkam, 12.9416, 80.2362). */
    val THORAIPAKKAM: GeoPoint = MapDefaults.DEFAULT_POINT

    fun legFor(status: OrderStatus?): SimLegKind? = when (status) {
        OrderStatus.ASSIGNED, OrderStatus.AT_KITCHEN -> SimLegKind.TO_KITCHEN
        OrderStatus.PICKED_UP -> SimLegKind.TO_DROP
        else -> null
    }

    fun plan(kind: SimLegKind, gps: GeoPoint?, kitchen: GeoPoint?, drop: GeoPoint?): SimLegPlan {
        val safeKitchen = if (MapGeoMath.isValidPoint(kitchen)) kitchen!! else THORAIPAKKAM
        return when (kind) {
            SimLegKind.TO_KITCHEN -> {
                val farEnough = gps != null && MapGeoMath.isValidPoint(gps) &&
                    NavBearing.distanceMeters(gps, safeKitchen) > KITCHEN_NEAR_METERS
                if (farEnough) {
                    SimLegPlan(kind, gps!!, safeKitchen, KITCHEN_STOP_METERS)
                } else {
                    val approach = NavBearing.destination(safeKitchen, APPROACH_BEARING, APPROACH_METERS)
                    SimLegPlan(kind, approach, safeKitchen, KITCHEN_STOP_METERS, syntheticOrigin = true)
                }
            }
            SimLegKind.TO_DROP -> {
                val safeDrop = MapGeoMath.sanitizePoint(drop, fallback = safeKitchen)
                SimLegPlan(kind, safeKitchen, safeDrop, DROP_STOP_METERS)
            }
        }
    }
}

/**
 * Drives a pose along the exact vertices of a decoded road polyline at a [SimSpeed], one sub-step per
 * [advance] call (the controller calls it every ~250 ms so the map glides). Pure and clock-free: the
 * caller passes elapsed milliseconds, which keeps it deterministic in tests.
 */
class RouteRideSimulator {
    var speed: SimSpeed = SimSpeed.X1
        private set
    var isPlaying: Boolean = false
        private set
    var isArrived: Boolean = false
        private set

    var path: List<GeoPoint> = emptyList()
        private set
    private var cumulative: DoubleArray = DoubleArray(0)
    var totalMeters: Double = 0.0
        private set
    var traveledMeters: Double = 0.0
        private set
    private var stopShortMeters: Double = 0.0

    val isLoaded: Boolean get() = path.size >= 2

    /** Where the ride ends: [stopShortMeters] before the last vertex (never before the start). */
    val endMeters: Double get() = (totalMeters - stopShortMeters).coerceAtLeast(0.0)
    val remainingMeters: Double get() = (endMeters - traveledMeters).coerceAtLeast(0.0)

    /** Index of the polyline segment the pose is on (segment i joins vertex i and i + 1). */
    val segmentIndex: Int get() = segmentAt(traveledMeters)

    fun load(points: List<GeoPoint>, stopShortMeters: Double) {
        val clean = OsrmPolylineCodec.fallbackRoute(points.filter { MapGeoMath.isValidPoint(it) })
        path = if (points.any { MapGeoMath.isValidPoint(it) }) clean else emptyList()
        cumulative = DoubleArray(path.size).also { acc ->
            for (i in 1 until path.size) acc[i] = acc[i - 1] + NavBearing.distanceMeters(path[i - 1], path[i])
        }
        totalMeters = if (path.isEmpty()) 0.0 else cumulative[path.size - 1]
        this.stopShortMeters = stopShortMeters.coerceAtLeast(0.0)
        traveledMeters = 0.0
        isPlaying = false
        isArrived = !isLoaded || endMeters <= 0.0
    }

    fun clear() {
        path = emptyList()
        cumulative = DoubleArray(0)
        totalMeters = 0.0
        traveledMeters = 0.0
        isPlaying = false
        isArrived = false
    }

    /** Starts (or resumes) driving. False when there is no road loaded or the ride already arrived. */
    fun play(): Boolean {
        if (!isLoaded || isArrived) return false
        isPlaying = true
        return true
    }

    fun pause() {
        isPlaying = false
    }

    /** Back to the first vertex, paused. */
    fun rewind() {
        traveledMeters = 0.0
        isPlaying = false
        isArrived = !isLoaded || endMeters <= 0.0
    }

    fun cycleSpeed(): SimSpeed {
        speed = speed.next()
        return speed
    }

    fun setSpeed(value: SimSpeed) {
        speed = value
    }

    /** Moves [elapsedMs] worth of road at the current speed. Returns true when this step arrived. */
    fun advance(elapsedMs: Long): Boolean {
        if (!isPlaying || !isLoaded || elapsedMs <= 0L) return false
        traveledMeters = (traveledMeters + speed.metersPerSecond * elapsedMs / 1_000.0).coerceAtMost(endMeters)
        if (traveledMeters >= endMeters) {
            isPlaying = false
            isArrived = true
            return true
        }
        return false
    }

    /** Current marker pose: position on the polyline and the bearing of the road segment under it. */
    fun pose(): RiderPose? {
        if (path.isEmpty()) return null
        if (path.size == 1) return RiderPose(path[0], 0.0)
        val i = segmentAt(traveledMeters)
        val a = path[i]
        val b = path[i + 1]
        val segLen = cumulative[i + 1] - cumulative[i]
        val t = if (segLen <= 0.0) 0.0 else (traveledMeters - cumulative[i]) / segLen
        return RiderPose(NavBearing.lerpPoint(a, b, t), NavBearing.initialBearing(a, b))
    }

    /** A live-location ping for the backend, identical in shape to a real GPS fix. */
    fun toPing(orderId: String?, nowMs: Long): LocationPing? {
        val p = pose() ?: return null
        return LocationPing(
            lat = p.point.lat,
            lng = p.point.lng,
            bearing = p.bearing.toFloat(),
            speed = if (isPlaying) speed.metersPerSecond.toFloat() else 0f,
            accuracy = 5f,
            batteryPct = -1,
            orderId = orderId,
            atEpochMs = nowMs,
        )
    }

    private fun segmentAt(meters: Double): Int {
        if (path.size < 2) return 0
        // Last segment whose start is at or before [meters].
        var lo = 0
        var hi = path.size - 2
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (cumulative[mid] <= meters) lo = mid else hi = mid - 1
        }
        return lo
    }
}

/** Spaces backend location pushes ~1.75 s apart (the API allows 120 per rider per minute). */
class LiveBroadcastThrottle(private val intervalMs: Long = DEFAULT_INTERVAL_MS) {
    private var lastSentAtMs: Long? = null

    fun shouldSend(nowMs: Long): Boolean {
        val last = lastSentAtMs
        if (last != null && nowMs - last < intervalMs) return false
        lastSentAtMs = nowMs
        return true
    }

    fun reset() {
        lastSentAtMs = null
    }

    companion object {
        const val DEFAULT_INTERVAL_MS = 1_750L
    }
}
