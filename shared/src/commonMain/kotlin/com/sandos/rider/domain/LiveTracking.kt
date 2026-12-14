package com.sandos.rider.domain

import com.sandos.rider.data.api.GeoPoint
import com.sandos.rider.location.AdaptiveLocationPolicy
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Rider marker state on the map: where it is and which way the scooter faces (0..360°, 0 = north). */
data class RiderPose(val point: GeoPoint, val bearing: Double)

/**
 * Spherical heading math for the live rider marker. Pure Kotlin (no platform APIs) so Android and iOS
 * rotate the scooter identically and every edge case is unit-testable on the JVM.
 */
object NavBearing {
    private const val EARTH_RADIUS_M = 6_371_000.0

    /** Wraps any angle (including negatives and > 360) into 0 until 360. NaN / infinity become 0. */
    fun normalize(degrees: Double): Double {
        if (!degrees.isFinite()) return 0.0
        val r = degrees % 360.0
        val wrapped = if (r < 0.0) r + 360.0 else r
        return if (wrapped >= 360.0) 0.0 else wrapped
    }

    /** Initial great-circle bearing from [from] to [to], 0..360 (0 = north, 90 = east). */
    fun initialBearing(from: GeoPoint, to: GeoPoint): Double {
        val phi1 = rad(from.lat)
        val phi2 = rad(to.lat)
        val dLambda = rad(to.lng - from.lng)
        val y = sin(dLambda) * cos(phi2)
        val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLambda)
        return normalize(deg(atan2(y, x)))
    }

    /** Signed shortest rotation from [from] to [to] in (-180, 180]: 355° -> 5° is +10°, never -350°. */
    fun shortestDelta(from: Double, to: Double): Double {
        var d = normalize(to) - normalize(from)
        if (d > 180.0) d -= 360.0
        if (d <= -180.0) d += 360.0
        return d
    }

    /** Rotates [from] towards [to] along the shortest arc by fraction [t] (0..1), result in 0..360. */
    fun lerp(from: Double, to: Double, t: Double): Double =
        normalize(normalize(from) + shortestDelta(from, to) * t.coerceIn(0.0, 1.0))

    fun distanceMeters(a: GeoPoint, b: GeoPoint): Double =
        AdaptiveLocationPolicy.distanceMeters(a.lat, a.lng, b.lat, b.lng)

    /** Linear position blend; exact enough for the few metres between two consecutive fixes. */
    fun lerpPoint(a: GeoPoint, b: GeoPoint, t: Double): GeoPoint {
        val f = t.coerceIn(0.0, 1.0)
        return GeoPoint(a.lat + (b.lat - a.lat) * f, a.lng + (b.lng - a.lng) * f)
    }

    /** The point [meters] away from [from] heading [bearingDeg] on a sphere. */
    fun destination(from: GeoPoint, bearingDeg: Double, meters: Double): GeoPoint {
        val delta = meters / EARTH_RADIUS_M
        val theta = rad(bearingDeg)
        val phi1 = rad(from.lat)
        val lambda1 = rad(from.lng)
        val phi2 = asin(sin(phi1) * cos(delta) + cos(phi1) * sin(delta) * cos(theta))
        val lambda2 = lambda1 + atan2(sin(theta) * sin(delta) * cos(phi1), cos(delta) - sin(phi1) * sin(phi2))
        return GeoPoint(deg(phi2), normalizeLng(deg(lambda2)))
    }

    private fun normalizeLng(lng: Double): Double = ((lng + 540.0) % 360.0) - 180.0
    private fun rad(d: Double): Double = d * PI / 180.0
    private fun deg(r: Double): Double = r * 180.0 / PI
}

/**
 * Glides the rider marker between GPS / simulator fixes instead of teleporting: each new fix starts a
 * glide from wherever the marker is *now* to the new point, lasting about as long as the gap between
 * fixes (clamped to [minGlideMs]..[maxGlideMs]). The heading follows the road (bearing of travel) and
 * turns along the shortest arc, so a 355° -> 5° turn rotates 10° clockwise rather than spinning back.
 * Jumps over [snapMeters] (first fix, a wrong old fix) snap straight to the new point.
 */
class RiderMotionInterpolator(
    private val minGlideMs: Long = 250L,
    private val maxGlideMs: Long = 2_000L,
    private val snapMeters: Double = 1_500.0,
    private val minHeadingMoveMeters: Double = 1.5,
) {
    private var from: RiderPose? = null
    private var to: RiderPose? = null
    private var startMs: Long = 0L
    private var durationMs: Long = 0L
    private var lastTargetAtMs: Long? = null
    /** False until a real heading is known; the first one is adopted at once instead of rotating from north. */
    private var hasHeading = false

    val target: RiderPose? get() = to

    /** Feeds a new fix. [heading] (degrees) wins over the movement bearing when the source knows it. */
    fun push(point: GeoPoint, nowMs: Long, heading: Double? = null) {
        val current = sample(nowMs)
        if (current == null) {
            hasHeading = heading != null && heading.isFinite()
            snap(RiderPose(point, NavBearing.normalize(heading ?: 0.0)), nowMs)
            return
        }
        val moved = NavBearing.distanceMeters(current.point, point)
        val knownHeading = (heading != null && heading.isFinite()) || moved >= minHeadingMoveMeters
        val bearing = when {
            heading != null && heading.isFinite() -> NavBearing.normalize(heading)
            moved >= minHeadingMoveMeters -> NavBearing.initialBearing(current.point, point)
            else -> to?.bearing ?: current.bearing
        }
        if (moved > snapMeters) {
            snap(RiderPose(point, bearing), nowMs)
            hasHeading = knownHeading
            return
        }
        val gap = lastTargetAtMs?.let { nowMs - it } ?: maxGlideMs
        from = if (!hasHeading && knownHeading) current.copy(bearing = bearing) else current
        if (knownHeading) hasHeading = true
        to = RiderPose(point, bearing)
        startMs = nowMs
        durationMs = gap.coerceIn(minGlideMs, maxGlideMs)
        lastTargetAtMs = nowMs
    }

    /** Marker pose at [nowMs]; null before the first fix. */
    fun sample(nowMs: Long): RiderPose? {
        val a = from ?: return null
        val b = to ?: return a
        val t = progress(nowMs)
        // The arrow settles a little before the glide ends so turns look deliberate, not lagging.
        val turnT = (t * 1.6).coerceAtMost(1.0)
        return RiderPose(NavBearing.lerpPoint(a.point, b.point, t), NavBearing.lerp(a.bearing, b.bearing, turnT))
    }

    /** True once the marker has reached the latest fix (no more frames needed). */
    fun isSettled(nowMs: Long): Boolean = from == null || progress(nowMs) >= 1.0

    fun reset() {
        from = null
        to = null
        hasHeading = false
        lastTargetAtMs = null
        durationMs = 0L
    }

    private fun progress(nowMs: Long): Double =
        if (durationMs <= 0L) 1.0 else ((nowMs - startMs).toDouble() / durationMs.toDouble()).coerceIn(0.0, 1.0)

    private fun snap(pose: RiderPose, nowMs: Long) {
        from = pose
        to = pose
        startMs = nowMs
        durationMs = 0L
        lastTargetAtMs = nowMs
    }
}

/**
 * Where the rider is along the active road polyline: the travelled trail ([consumed], ending at the
 * snapped rider point) and the road still ahead ([remaining], starting there), with metres both ways.
 */
data class RouteProgress(
    val snapped: GeoPoint,
    val segmentIndex: Int,
    val consumed: List<GeoPoint>,
    val remaining: List<GeoPoint>,
    val traveledMeters: Double,
    val remainingMeters: Double,
    val totalMeters: Double,
    /** Straight-line distance between the raw rider fix and the road; large values mean off-route. */
    val offRouteMeters: Double,
    /** Bearing of the road segment the rider is on (0..360). */
    val roadBearing: Double,
) {
    val fraction: Double get() = if (totalMeters <= 0.0) 1.0 else (traveledMeters / totalMeters).coerceIn(0.0, 1.0)

    /**
     * Seconds left, scaling the routed leg's [RoadRoute.durationSeconds] by the share of road remaining;
     * an unrouted leg assumes a ~21 km/h two-wheeler city average.
     */
    fun etaSeconds(route: RoadRoute?): Double {
        if (remainingMeters <= 0.0) return 0.0
        val routed = route?.durationSeconds ?: 0.0
        return if (routed > 0.0 && totalMeters > 0.0) {
            routed * (remainingMeters / totalMeters)
        } else {
            remainingMeters / FALLBACK_METERS_PER_SECOND
        }
    }

    companion object {
        const val FALLBACK_METERS_PER_SECOND = 21_000.0 / 3_600.0
    }
}

/**
 * Projects the rider onto a decoded Google Maps road polyline to split it into travelled trail and road
 * ahead. Matching searches forward from the last matched segment (within [forwardWindowMeters]), so a
 * route that doubles back on the same road (U-turn, flyover above a service road) never jumps to the
 * wrong pass. Only when the rider is more than [rejoinMeters] from every segment in that window (a
 * detour) does it search the whole route to rejoin.
 */
class RouteProgressSlicer(
    points: List<GeoPoint>,
    private val forwardWindowMeters: Double = 450.0,
    private val rejoinMeters: Double = 60.0,
) {
    val path: List<GeoPoint> = OsrmPolylineCodec.fallbackRoute(points).let { cleaned ->
        if (points.none { MapGeoMath.isValidPoint(it) }) emptyList() else cleaned
    }
    private val cumulative: DoubleArray = DoubleArray(path.size).also { acc ->
        for (i in 1 until path.size) acc[i] = acc[i - 1] + NavBearing.distanceMeters(path[i - 1], path[i])
    }
    val totalMeters: Double = if (path.isEmpty()) 0.0 else cumulative[path.size - 1]

    private var lastSegment = 0
    private var lastTraveled = 0.0

    /** Index of the segment the rider was last matched on (segment i runs from vertex i to i + 1). */
    val matchedSegment: Int get() = lastSegment

    fun reset() {
        lastSegment = 0
        lastTraveled = 0.0
    }

    fun project(rider: GeoPoint): RouteProgress? {
        if (path.size < 2 || !MapGeoMath.isValidPoint(rider)) return null
        val lastIdx = path.size - 2
        val from = lastSegment.coerceIn(0, lastIdx)
        var best = nearestOn(rider, from, lastIdx, windowStart = cumulative[from])
        if (best.distance > rejoinMeters) {
            val global = nearestOn(rider, 0, lastIdx, windowStart = null)
            if (global.distance + 1e-6 < best.distance) best = global
        }
        lastSegment = best.segment
        val i = best.segment
        val snapped = best.point
        val traveled = best.traveled.coerceIn(0.0, totalMeters)
        lastTraveled = traveled
        val consumed = ArrayList<GeoPoint>(i + 2).apply {
            addAll(path.subList(0, i + 1))
            if (last() != snapped) add(snapped)
        }
        val remaining = ArrayList<GeoPoint>(path.size - i + 1).apply {
            add(snapped)
            path.subList(i + 1, path.size).forEach { if (it != snapped) add(it) }
        }
        return RouteProgress(
            snapped = snapped,
            segmentIndex = i,
            consumed = consumed,
            remaining = if (remaining.size >= 2) remaining else listOf(snapped, path.last()),
            traveledMeters = traveled,
            remainingMeters = max(0.0, totalMeters - traveled),
            totalMeters = totalMeters,
            offRouteMeters = best.distance,
            roadBearing = NavBearing.initialBearing(path[i], path[i + 1]),
        )
    }

    private data class Match(val segment: Int, val point: GeoPoint, val distance: Double, val traveled: Double)

    /**
     * Nearest road point among segments [first]..[last]. Where two passes of the same road are equally close
     * (an out-and-back street), the one that continues forward from the last match wins; a pass that would
     * move the rider backwards by more than [BACKTRACK_SLACK_METERS] only wins when it is clearly closer.
     */
    private fun nearestOn(rider: GeoPoint, first: Int, last: Int, windowStart: Double?): Match {
        var best: Match? = null
        for (i in first..last) {
            if (windowStart != null && i > first && cumulative[i] - windowStart > forwardWindowMeters) break
            val p = projectOnSegment(rider, path[i], path[i + 1])
            val d = NavBearing.distanceMeters(rider, p)
            val traveled = cumulative[i] + NavBearing.distanceMeters(path[i], p)
            val candidate = Match(i, p, d, traveled)
            if (best == null || better(candidate, best)) best = candidate
        }
        return best ?: Match(first, path[first], NavBearing.distanceMeters(rider, path[first]), cumulative[first])
    }

    private fun better(a: Match, b: Match): Boolean {
        val aBack = a.traveled < lastTraveled - BACKTRACK_SLACK_METERS
        val bBack = b.traveled < lastTraveled - BACKTRACK_SLACK_METERS
        if (aBack != bBack) {
            // Forward continuity beats a backwards jump unless the backwards pass is far closer.
            return if (aBack) a.distance + SAME_ROAD_METERS < b.distance else a.distance <= b.distance + SAME_ROAD_METERS
        }
        if (abs(a.distance - b.distance) <= 1e-6) {
            return abs(a.traveled - lastTraveled) < abs(b.traveled - lastTraveled)
        }
        return a.distance < b.distance
    }

    private companion object {
        const val BACKTRACK_SLACK_METERS = 20.0
        /** Two passes this close together are treated as the same road. */
        const val SAME_ROAD_METERS = 25.0
    }

    /** Closest point to [p] on segment [a]-[b] in a local equirectangular frame (city-scale exact). */
    private fun projectOnSegment(p: GeoPoint, a: GeoPoint, b: GeoPoint): GeoPoint {
        val k = cos(a.lat * PI / 180.0)
        val bx = (b.lng - a.lng) * k
        val by = b.lat - a.lat
        val px = (p.lng - a.lng) * k
        val py = p.lat - a.lat
        val len2 = bx * bx + by * by
        if (len2 <= 0.0) return a
        val t = ((px * bx + py * by) / len2).coerceIn(0.0, 1.0)
        return NavBearing.lerpPoint(a, b, t)
    }
}
