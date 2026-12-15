package com.sandos.rider.data.map

import com.sandos.rider.BrandConfig
import com.sandos.rider.PlatformConfig
import com.sandos.rider.data.api.GeoPoint
import com.sandos.rider.data.api.MapsRouteRequest
import com.sandos.rider.data.api.MapsRouteResponse
import com.sandos.rider.domain.BackendRoutes
import com.sandos.rider.domain.MapGeoMath
import com.sandos.rider.domain.OsrmPolylineCodec
import com.sandos.rider.domain.RoadRoute
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.concurrent.Volatile

/**
 * Cross-platform route provider resolving polylines through `sandos-backend` `/api/v1/maps/route`
 * first, then public OSRM (`router.project-osrm.org`), then geodesic direct segments when offline.
 * Preserves per-leg distance & duration on multi-waypoint trips so the HUD pill always matches Leg 0.
 */
object OsrmRouteProvider {

    private const val MAX_CACHE_ENTRIES = 40
    private const val OSRM_BASE = "https://router.project-osrm.org/route/v1/driving/"

    private val json = Json { ignoreUnknownKeys = true }
    private val cacheMutex = Mutex()
    private val cache = LinkedHashMap<String, RouteWithActiveLeg>(32)

    private val httpClient by lazy {
        HttpClient {
            install(HttpTimeout) {
                connectTimeoutMillis = 5_000L
                requestTimeoutMillis = 7_000L
                socketTimeoutMillis = 7_000L
            }
        }
    }

    @Serializable
    private data class OsrmResponse(
        val code: String = "",
        val routes: List<OsrmRouteItem> = emptyList(),
    )

    @Serializable
    private data class OsrmLeg(
        val distance: Double = 0.0,
        val duration: Double = 0.0,
    )

    @Serializable
    private data class OsrmRouteItem(
        val geometry: String = "",
        val distance: Double = 0.0,
        val duration: Double = 0.0,
        val legs: List<OsrmLeg> = emptyList(),
    )

    data class RouteWithActiveLeg(
        val fullRoute: RoadRoute,
        val activeLeg: RoadRoute,
    )

    fun fallbackFor(waypoints: List<GeoPoint>): RoadRoute =
        RoadRoute(points = OsrmPolylineCodec.fallbackRoute(waypoints), isRoadSnapped = false)

    /**
     * sandos-backend `POST /api/v1/maps/route` (set by the host container for the active repository).
     * Null (or a failing call) falls through to OSRM, then to a direct polyline.
     */
    @Volatile
    var backendRoute: (suspend (MapsRouteRequest) -> MapsRouteResponse?)? = null

    suspend fun routeFor(waypoints: List<GeoPoint>): RoadRoute =
        routeWithActiveLeg(waypoints).fullRoute

    suspend fun routeWithActiveLeg(waypoints: List<GeoPoint>): RouteWithActiveLeg {
        val clean = OsrmPolylineCodec.fallbackRoute(waypoints)
        if (clean.size < 2) {
            val single = RoadRoute(points = clean, isRoadSnapped = false)
            return RouteWithActiveLeg(fullRoute = single, activeLeg = single)
        }

        val key = OsrmPolylineCodec.cacheKey(clean)
        cacheMutex.withLock {
            cache[key]?.let { return it }
        }

        val activePair = listOf(clean[0], clean[1])
        val legsResolved = resolveViaBackendLegs(clean, activePair)
        val resolved = legsResolved ?: resolveViaOsrmWithLeg(clean) ?: run {
            val direct = RoadRoute(points = clean, isRoadSnapped = false)
            val directLeg = RoadRoute(points = activePair, isRoadSnapped = false)
            RouteWithActiveLeg(fullRoute = direct, activeLeg = directLeg)
        }

        if (resolved.fullRoute.isRoadSnapped) {
            cacheMutex.withLock {
                if (cache.size >= MAX_CACHE_ENTRIES) {
                    val oldestKey = cache.keys.firstOrNull()
                    if (oldestKey != null) cache.remove(oldestKey)
                }
                cache[key] = resolved
            }
        }
        return resolved
    }

    private suspend fun resolveViaBackendLegs(
        clean: List<GeoPoint>,
        activePair: List<GeoPoint>,
    ): RouteWithActiveLeg? {
        val backend = backendRoute ?: return null
        val legs = ArrayList<RoadRoute>(clean.size - 1)
        for (i in 0 until clean.size - 1) {
            val req = BackendRoutes.request(clean[i], clean[i + 1]) ?: return null
            val resp = try {
                backend(req)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            val leg = resp?.let(BackendRoutes::toRoadRoute) ?: return null
            legs += leg
        }
        if (legs.size != clean.size - 1) return null
        return RouteWithActiveLeg(
            fullRoute = BackendRoutes.join(legs),
            activeLeg = legs.firstOrNull() ?: RoadRoute(points = activePair, isRoadSnapped = false),
        )
    }

    private suspend fun resolveViaOsrmWithLeg(clean: List<GeoPoint>): RouteWithActiveLeg? {
        val full = fetchOsrm(clean) ?: return null
        if (clean.size == 2) {
            return RouteWithActiveLeg(fullRoute = full.first, activeLeg = full.first)
        }
        val leg0 = full.second ?: RoadRoute(
            points = listOf(clean[0], clean[1]),
            distanceMeters = full.first.distanceMeters,
            durationSeconds = full.first.durationSeconds,
            isRoadSnapped = full.first.isRoadSnapped,
        )
        return RouteWithActiveLeg(fullRoute = full.first, activeLeg = leg0)
    }

    private suspend fun fetchOsrm(clean: List<GeoPoint>): Pair<RoadRoute, RoadRoute?>? {
        val coords = clean.joinToString(";") { "${it.lng},${it.lat}" }
        val url = "${OSRM_BASE}$coords?overview=full&geometries=polyline6&alternatives=false"
        return withContext(Dispatchers.IO) {
            try {
                val resp = httpClient.get(url) {
                    header("User-Agent", "${BrandConfig.USER_AGENT_PRODUCT}/${PlatformConfig.versionName} (contact: ${BrandConfig.SUPPORT_EMAIL})")
                }
                if (!resp.status.isSuccess()) return@withContext null
                val body = resp.bodyAsText()
                if (body.isBlank()) return@withContext null
                val parsed = json.decodeFromString(OsrmResponse.serializer(), body)
                val first = parsed.routes.firstOrNull() ?: return@withContext null
                val decoded = OsrmPolylineCodec.decode(first.geometry, precision = 1_000_000.0)
                    .filter { MapGeoMath.isValidPoint(it) }
                if (decoded.size < 2) return@withContext null
                val fullRoute = RoadRoute(
                    points = decoded,
                    distanceMeters = first.distance,
                    durationSeconds = first.duration,
                    isRoadSnapped = true,
                )
                val leg0 = first.legs.firstOrNull()?.let { l ->
                    RoadRoute(
                        points = listOf(clean[0], clean[1]),
                        distanceMeters = l.distance,
                        durationSeconds = l.duration,
                        isRoadSnapped = true,
                    )
                }
                fullRoute to leg0
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
        }
    }
}
