package com.sandos.rider.data.map

import android.content.Context
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.sandos.rider.BuildConfig
import com.sandos.rider.data.api.GeoPoint
import com.sandos.rider.domain.MapDefaults
import com.sandos.rider.domain.MapGeoMath
import com.sandos.rider.domain.BackendRoutes
import com.sandos.rider.data.api.MapsRouteRequest
import com.sandos.rider.data.api.MapsRouteResponse
import com.sandos.rider.domain.OsrmPolylineCodec
import com.sandos.rider.domain.RoadRoute
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Shared Coil [ImageLoader] and OkHttp client for keyless OpenStreetMap street tiles.
 * Sends a policy-compliant User-Agent and persists a bounded 48 MB disk cache in
 * `cacheDir/sandos_map_tiles_v2`.
 */
object SandosMapTileLoader {

    private const val LEGACY_TILE_CACHE_DIR = "map_tiles"
    private const val TILE_CACHE_DIR = MapDefaults.TILE_CACHE_DIR
    private const val MAX_DISK_BYTES = 48L * 1024L * 1024L

    @Volatile
    private var sharedClient: OkHttpClient? = null

    @Volatile
    private var sharedLoader: ImageLoader? = null

    fun client(): OkHttpClient {
        sharedClient?.let { return it }
        return synchronized(this) {
            sharedClient ?: OkHttpClient.Builder()
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(6, TimeUnit.SECONDS)
                .addInterceptor { chain ->
                    val req = chain.request().newBuilder()
                        .header("User-Agent", "SandosRider/${BuildConfig.VERSION_NAME} (Android; contact: support@sandos.in)")
                        .build()
                    chain.proceed(req)
                }
                .build()
                .also { sharedClient = it }
        }
    }

    fun getOrCreate(context: Context): ImageLoader {
        sharedLoader?.let { return it }
        val appContext = context.applicationContext
        return synchronized(this) {
            sharedLoader ?: run {
                // Purge pre-v2.0.4 cached tiles so stale watermark PNGs are never reused.
                runCatching { File(appContext.cacheDir, LEGACY_TILE_CACHE_DIR).deleteRecursively() }
                ImageLoader.Builder(appContext)
                    .okHttpClient(client())
                    .memoryCache {
                        MemoryCache.Builder(appContext)
                            .maxSizePercent(0.15)
                            .build()
                    }
                    .diskCache {
                        DiskCache.Builder()
                            .directory(File(appContext.cacheDir, TILE_CACHE_DIR))
                            .maxSizeBytes(MAX_DISK_BYTES)
                            .build()
                    }
                    .crossfade(120)
                    .build()
                    .also { sharedLoader = it }
            }
        }
    }

    fun trimMemory() {
        sharedLoader?.memoryCache?.clear()
    }
}

/**
 * Fetches road-following driving polylines from OSRM (`router.project-osrm.org`), falling back
 * immediately and cleanly to direct geodesic/straight segments when offline or timed out.
 */
object OsrmRouteProvider {

    private const val MAX_CACHE_ENTRIES = 40
    private const val OSRM_BASE = "https://router.project-osrm.org/route/v1/driving/"

    private val json = Json { ignoreUnknownKeys = true }

    private val cache = object : LinkedHashMap<String, RoadRoute>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, RoadRoute>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }

    @Serializable
    private data class OsrmResponse(
        val code: String = "",
        val routes: List<OsrmRouteItem> = emptyList(),
    )

    @Serializable
    private data class OsrmRouteItem(
        val geometry: String = "",
        val distance: Double = 0.0,
        val duration: Double = 0.0,
    )

    fun fallbackFor(waypoints: List<GeoPoint>): RoadRoute =
        RoadRoute(points = OsrmPolylineCodec.fallbackRoute(waypoints), isRoadSnapped = false)

    /**
     * sandos-backend `POST /api/v1/maps/route` (set by the app container for the active repository).
     * Null (or a failing call) falls through to OSRM, then to a direct polyline.
     */
    @Volatile
    var backendRoute: (suspend (MapsRouteRequest) -> MapsRouteResponse?)? = null

    suspend fun routeFor(waypoints: List<GeoPoint>): RoadRoute {
        val clean = OsrmPolylineCodec.fallbackRoute(waypoints)
        if (clean.size < 2) return RoadRoute(points = clean, isRoadSnapped = false)

        val key = OsrmPolylineCodec.cacheKey(clean)
        synchronized(cache) { cache[key] }?.let { return it }

        val resolved = BackendRoutes.resolve(clean, backendRoute, ::fetchOsrm)
        if (resolved.isRoadSnapped) {
            synchronized(cache) { cache[key] = resolved }
        }
        return resolved
    }

    private suspend fun fetchOsrm(clean: List<GeoPoint>): RoadRoute? {
        val coords = clean.joinToString(";") { "${it.lng},${it.lat}" }
        val url = "${OSRM_BASE}$coords?overview=full&geometries=polyline6&alternatives=false"
        return withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder().url(url).get().build()
                SandosMapTileLoader.client().newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching null
                    val body = resp.body?.string().orEmpty()
                    if (body.isBlank()) return@runCatching null
                    val parsed = json.decodeFromString(OsrmResponse.serializer(), body)
                    val first = parsed.routes.firstOrNull() ?: return@runCatching null
                    val decoded = OsrmPolylineCodec.decode(first.geometry, precision = 1_000_000.0)
                        .filter { MapGeoMath.isValidPoint(it) }
                    if (decoded.size < 2) return@runCatching null
                    RoadRoute(
                        points = decoded,
                        distanceMeters = first.distance,
                        durationSeconds = first.duration,
                        isRoadSnapped = true,
                    )
                }
            }.getOrNull()
        }
    }
}
