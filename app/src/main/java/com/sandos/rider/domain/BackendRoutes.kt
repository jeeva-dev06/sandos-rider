package com.sandos.rider.domain

import com.sandos.rider.data.api.GeoPoint
import com.sandos.rider.data.api.MapsPoint
import com.sandos.rider.data.api.MapsRouteRequest
import com.sandos.rider.data.api.MapsRouteResponse
import kotlinx.coroutines.CancellationException

/**
 * Route resolution chain for every map polyline:
 *
 * 1. sandos-backend `POST /api/v1/maps/route` (cached Google Routes proxy; Google encoded polyline, precision 1e5),
 *    one call per leg between consecutive waypoints;
 * 2. public OSRM (`polyline6`, precision 1e6) when the backend is unreachable or only has a straight estimate;
 * 3. a direct straight polyline when offline.
 *
 * Pure (no Android, no I/O): the fetchers are injected so the chain is unit-tested end to end.
 */
object BackendRoutes {

    /** Google encoded polylines from `/maps/route` always carry 5 decimal places. */
    const val GOOGLE_POLYLINE_PRECISION: Double = 100_000.0

    /** Backend provider that is only a straight-line estimate, never road geometry. */
    const val PROVIDER_HAVERSINE = "haversine"

    /** Valid backend body, or null for a point the backend would refuse (NaN, out of range, `0,0`). */
    fun request(origin: GeoPoint, destination: GeoPoint): MapsRouteRequest? {
        if (!MapGeoMath.isValidPoint(origin) || !MapGeoMath.isValidPoint(destination)) return null
        return MapsRouteRequest(MapsPoint(origin.lat, origin.lng), MapsPoint(destination.lat, destination.lng))
    }

    /** Decodes one backend leg; null when it is unusable or only a straight-line estimate. */
    fun toRoadRoute(response: MapsRouteResponse): RoadRoute? {
        if (response.provider.equals(PROVIDER_HAVERSINE, ignoreCase = true)) return null
        val points = OsrmPolylineCodec.decode(response.encodedPolyline, precision = GOOGLE_POLYLINE_PRECISION)
        if (points.size < 2) return null
        return RoadRoute(
            points = points,
            distanceMeters = response.distanceMeters,
            durationSeconds = response.durationSeconds,
            isRoadSnapped = true,
        )
    }

    /** Joins consecutive legs, dropping the duplicated joint point. */
    fun join(legs: List<RoadRoute>): RoadRoute {
        val points = ArrayList<GeoPoint>()
        legs.forEach { leg ->
            leg.points.forEachIndexed { idx, pt ->
                if (idx == 0 && points.isNotEmpty() && points.last() == pt) return@forEachIndexed
                points += pt
            }
        }
        return RoadRoute(
            points = points,
            distanceMeters = legs.sumOf { it.distanceMeters },
            durationSeconds = legs.sumOf { it.durationSeconds },
            isRoadSnapped = legs.isNotEmpty() && legs.all { it.isRoadSnapped },
        )
    }

    /**
     * Resolves [waypoints] through backend → OSRM → direct. Invalid / `0,0` / NaN waypoints are dropped first;
     * with nothing valid left the Thoraipakkam default is used.
     */
    suspend fun resolve(
        waypoints: List<GeoPoint>,
        backend: (suspend (MapsRouteRequest) -> MapsRouteResponse?)?,
        osrm: suspend (List<GeoPoint>) -> RoadRoute?,
    ): RoadRoute {
        val clean = OsrmPolylineCodec.fallbackRoute(waypoints)
        if (clean.size < 2) return RoadRoute(points = clean, isRoadSnapped = false)

        if (backend != null) {
            val legs = ArrayList<RoadRoute>(clean.size - 1)
            for (i in 0 until clean.size - 1) {
                val body = request(clean[i], clean[i + 1]) ?: break
                val leg = attempt { backend(body) }?.let(::toRoadRoute) ?: break
                legs += leg
            }
            if (legs.size == clean.size - 1) return join(legs)
        }

        attempt { osrm(clean) }
            ?.takeIf { it.points.size >= 2 && it.isRoadSnapped }
            ?.let { return it }

        return RoadRoute(points = clean, isRoadSnapped = false)
    }

    /** Like runCatching, but never swallows coroutine cancellation. */
    private inline fun <T> attempt(block: () -> T?): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}
