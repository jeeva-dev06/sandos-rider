package com.sandos.rider.domain

import com.sandos.rider.data.api.GeoPoint
import com.sandos.rider.location.AdaptiveLocationPolicy
import kotlin.math.roundToInt

/**
 * Synchronized distance + ETA readout displayed in the top-left HUD pill on `ActiveDeliveryScreen`.
 * Always derived from the active leg route (Pickup: `rider -> kitchen`; En Route: `rider/kitchen -> drop`)
 * so the HUD badge never diverges from the polyline drawn on the map.
 */
data class ActiveHudRouteMetrics(
    val distanceKm: Double,
    val etaMinutes: Int,
    val isLiveRoute: Boolean,
)

object ActiveRouteHudCalculator {
    /** Conservative Chennai arterial detour multiplier when estimating from geodesic distance offline. */
    private const val ROAD_DETOUR_FACTOR = 1.25

    /** Typical two-wheeler urban cruise speed (~21 km/h = 0.35 km/min) used only if durationSeconds == 0. */
    private const val FALLBACK_KM_PER_MINUTE = 0.35

    /**
     * Computes distance (km) and ETA (minutes) for the active delivery leg:
     * - Pre-kitchen pickup (`preKitchenExit = true`): leg from [riderPt] to [kitchenPt].
     *   If [riderPt] is unavailable yet, uses [activeLegRoute] (e.g., displayed corridor) or geodesic fallback
     *   from [kitchenPt] to [dropPt] with [orderDistanceKm] so the HUD never flashes a hardcoded 600 m mismatch.
     * - En route (`preKitchenExit = false`): leg from `[riderPt] ?: [kitchenPt]` to [dropPt].
     */
    fun compute(
        preKitchenExit: Boolean,
        kitchenPt: GeoPoint,
        dropPt: GeoPoint,
        riderPt: GeoPoint?,
        orderDistanceKm: Double,
        activeLegRoute: RoadRoute? = null,
    ): ActiveHudRouteMetrics {
        if (activeLegRoute != null && activeLegRoute.distanceMeters > 0.0) {
            val km = (activeLegRoute.distanceMeters / 1000.0).coerceAtLeast(0.05)
            val eta = if (activeLegRoute.durationSeconds > 0.0) {
                (activeLegRoute.durationSeconds / 60.0).roundToInt().coerceAtLeast(1)
            } else {
                estimateMinutes(km)
            }
            return ActiveHudRouteMetrics(
                distanceKm = km,
                etaMinutes = eta,
                isLiveRoute = activeLegRoute.isRoadSnapped,
            )
        }

        val target = if (preKitchenExit) kitchenPt else dropPt
        val origin = if (preKitchenExit) riderPt else (riderPt ?: kitchenPt)

        val fallbackKm = when {
            origin != null && MapGeoMath.isValidPoint(origin) && MapGeoMath.isValidPoint(target) -> {
                val meters = AdaptiveLocationPolicy.distanceMeters(
                    origin.lat,
                    origin.lng,
                    target.lat,
                    target.lng,
                ) * ROAD_DETOUR_FACTOR
                (meters / 1000.0).coerceAtLeast(0.05)
            }
            !preKitchenExit && orderDistanceKm.isFinite() && orderDistanceKm > 0.0 -> orderDistanceKm
            else -> {
                val corridorKm = (AdaptiveLocationPolicy.distanceMeters(
                    kitchenPt.lat,
                    kitchenPt.lng,
                    dropPt.lat,
                    dropPt.lng,
                ) * ROAD_DETOUR_FACTOR) / 1000.0
                if (orderDistanceKm.isFinite() && orderDistanceKm > 0.0) orderDistanceKm else corridorKm.coerceAtLeast(0.1)
            }
        }

        return ActiveHudRouteMetrics(
            distanceKm = fallbackKm,
            etaMinutes = estimateMinutes(fallbackKm),
            isLiveRoute = false,
        )
    }

    /**
     * Live readout while the rider moves along the road: the metres still ahead of the rider on the active
     * polyline ([RouteProgress.remainingMeters]) and the routed duration scaled to that share. Unlike
     * [compute] it counts all the way down to 0 m / 0 min on arrival.
     */
    fun fromProgress(progress: RouteProgress, leg: RoadRoute?): ActiveHudRouteMetrics {
        val km = (progress.remainingMeters / 1000.0).coerceAtLeast(0.0)
        val seconds = progress.etaSeconds(leg)
        val minutes = if (progress.remainingMeters < 1.0) 0 else (seconds / 60.0).roundToInt().coerceAtLeast(1)
        return ActiveHudRouteMetrics(
            distanceKm = km,
            etaMinutes = minutes,
            isLiveRoute = leg?.isRoadSnapped == true,
        )
    }

    private fun estimateMinutes(distanceKm: Double): Int =
        (distanceKm / FALLBACK_KM_PER_MINUTE).roundToInt().coerceAtLeast(1)
}
