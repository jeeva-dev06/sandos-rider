package com.sandos.rider.domain

import com.sandos.rider.BrandConfig
import com.sandos.rider.data.api.GeoPoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sinh
import kotlin.math.tan

object MapDefaults {
    /** The brand's fallback kitchen ([BrandConfig]) — safe camera fallback when coordinates are missing or (0, 0). */
    const val DEFAULT_LAT = BrandConfig.FALLBACK_KITCHEN_LAT
    const val DEFAULT_LNG = BrandConfig.FALLBACK_KITCHEN_LNG
    val DEFAULT_POINT = GeoPoint(DEFAULT_LAT, DEFAULT_LNG)

    const val MIN_ZOOM = 10.5
    const val MAX_ZOOM = 18.0
    const val DEFAULT_ZOOM = 14.5
    const val TILE_PX = 256.0
    const val TILE_CACHE_DIR = "sandos_map_tiles_v2"
    private const val MAX_MERCATOR_LAT = 85.05112878
    private const val ZERO_EPS = 0.0001
    internal const val MAX_LAT_SPAN_CLAMP = MAX_MERCATOR_LAT
    internal const val ZERO_COORD_EPS = ZERO_EPS
}

data class MapCamera(
    val centerLat: Double = MapDefaults.DEFAULT_LAT,
    val centerLng: Double = MapDefaults.DEFAULT_LNG,
    val zoom: Double = MapDefaults.DEFAULT_ZOOM,
)

data class MapTileSpec(
    val zoom: Int,
    val x: Int,
    val y: Int,
    val leftPx: Float,
    val topPx: Float,
    val sizePx: Float,
)

data class RoadRoute(
    val points: List<GeoPoint>,
    val distanceMeters: Double = 0.0,
    val durationSeconds: Double = 0.0,
    val isRoadSnapped: Boolean = false,
)

/**
 * Pure Web-Mercator coordinate validation, camera bounds auto-fit, tile grid projection, and
 * polyline codec for Chennai street maps. Zero Android dependencies for exhaustive JVM testing.
 */
object MapGeoMath {

    fun isValidCoordinate(lat: Double, lng: Double): Boolean {
        if (lat.isNaN() || lng.isNaN() || !lat.isFinite() || !lng.isFinite()) return false
        if (lat < -85.0511 || lat > 85.0511 || lng < -180.0 || lng > 180.0) return false
        if (abs(lat) < MapDefaults.ZERO_COORD_EPS && abs(lng) < MapDefaults.ZERO_COORD_EPS) return false
        return true
    }

    fun isValidPoint(point: GeoPoint?): Boolean =
        point != null && isValidCoordinate(point.lat, point.lng)

    fun sanitizePoint(
        lat: Double?,
        lng: Double?,
        fallback: GeoPoint = MapDefaults.DEFAULT_POINT,
    ): GeoPoint {
        if (lat != null && lng != null && isValidCoordinate(lat, lng)) {
            return GeoPoint(lat, lng)
        }
        return if (isValidPoint(fallback)) fallback else MapDefaults.DEFAULT_POINT
    }

    fun sanitizePoint(
        point: GeoPoint?,
        fallback: GeoPoint = MapDefaults.DEFAULT_POINT,
    ): GeoPoint = sanitizePoint(point?.lat, point?.lng, fallback)

    fun worldX(lng: Double): Double = ((lng + 180.0) / 360.0).coerceIn(0.0, 1.0)

    fun worldY(lat: Double): Double {
        val clampedLat = lat.coerceIn(-MapDefaults.MAX_LAT_SPAN_CLAMP, MapDefaults.MAX_LAT_SPAN_CLAMP)
        val rad = clampedLat * PI / 180.0
        val y = (1.0 - ln(tan(rad) + 1.0 / cos(rad)) / PI) / 2.0
        return y.coerceIn(0.0, 1.0)
    }

    fun worldToLatLng(wx: Double, wy: Double): GeoPoint {
        val wrappedX = ((wx % 1.0) + 1.0) % 1.0
        val clampedY = wy.coerceIn(0.0001, 0.9999)
        val lng = wrappedX * 360.0 - 180.0
        val n = PI - 2.0 * PI * clampedY
        val lat = (180.0 / PI) * atan(sinh(n))
        return GeoPoint(lat.coerceIn(-85.0, 85.0), lng.coerceIn(-180.0, 180.0))
    }

    /** Exact pixel coordinates of [point] in a viewport sized [viewportWidthPx] × [viewportHeightPx]. */
    fun projectPoint(
        point: GeoPoint,
        camera: MapCamera,
        viewportWidthPx: Float,
        viewportHeightPx: Float,
    ): Pair<Float, Float> {
        val worldSize = MapDefaults.TILE_PX * 2.0.pow(camera.zoom)
        val centerPxX = worldX(camera.centerLng) * worldSize
        val centerPxY = worldY(camera.centerLat) * worldSize
        val ptPxX = worldX(point.lng) * worldSize
        val ptPxY = worldY(point.lat) * worldSize
        val screenX = (viewportWidthPx / 2.0 + (ptPxX - centerPxX)).toFloat()
        val screenY = (viewportHeightPx / 2.0 + (ptPxY - centerPxY)).toFloat()
        return screenX to screenY
    }

    /**
     * Auto-fits [camera] around valid [points] with symmetric padding so pickup, rider, and drops
     * remain visible regardless of card aspect ratio. Falls back to [MapDefaults.DEFAULT_POINT]
     * whenever zero valid coordinates are supplied.
     */
    fun fitBoundsCamera(
        points: List<GeoPoint>,
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        paddingFraction: Float = 0.24f,
        minWorldSpan: Double = 0.000045,
        fallbackZoom: Double = MapDefaults.DEFAULT_ZOOM,
        maxAutoZoom: Double = 16.0,
    ): MapCamera {
        val valid = points.filter { isValidPoint(it) }
        if (valid.isEmpty()) {
            return MapCamera(MapDefaults.DEFAULT_LAT, MapDefaults.DEFAULT_LNG, fallbackZoom)
        }
        if (valid.size == 1) {
            return MapCamera(valid.first().lat, valid.first().lng, fallbackZoom)
        }

        val xs = valid.map { worldX(it.lng) }
        val ys = valid.map { worldY(it.lat) }
        val minX = xs.min()
        val maxX = xs.max()
        val minY = ys.min()
        val maxY = ys.max()

        val center = worldToLatLng((minX + maxX) / 2.0, (minY + maxY) / 2.0)
        val spanX = (maxX - minX).coerceAtLeast(minWorldSpan)
        val spanY = (maxY - minY).coerceAtLeast(minWorldSpan)

        val safeW = viewportWidthPx.coerceAtLeast(120f).toDouble()
        val safeH = viewportHeightPx.coerceAtLeast(100f).toDouble()
        val pad = paddingFraction.coerceIn(0.05f, 0.40f).toDouble()
        val usableW = safeW * (1.0 - 2.0 * pad)
        val usableH = safeH * (1.0 - 2.0 * pad)

        val zoomX = log2(usableW / (MapDefaults.TILE_PX * spanX))
        val zoomY = log2(usableH / (MapDefaults.TILE_PX * spanY))
        val fittedZoom = min(zoomX, zoomY).coerceIn(MapDefaults.MIN_ZOOM, maxAutoZoom)
        return MapCamera(centerLat = center.lat, centerLng = center.lng, zoom = fittedZoom)
    }

    /** Applies pixel drag and pinch zoom deltas to [camera] safely within map zoom limits. */
    fun panAndZoomCamera(
        camera: MapCamera,
        dragX: Float,
        dragY: Float,
        zoomFactor: Float,
    ): MapCamera {
        val nextZoom = (camera.zoom + log2(zoomFactor.toDouble().coerceAtLeast(0.5)))
            .coerceIn(MapDefaults.MIN_ZOOM, MapDefaults.MAX_ZOOM)
        val worldSize = MapDefaults.TILE_PX * 2.0.pow(nextZoom)
        val nextCenter = worldToLatLng(
            wx = worldX(camera.centerLng) - dragX / worldSize,
            wy = worldY(camera.centerLat) - dragY / worldSize,
        )
        return MapCamera(nextCenter.lat, nextCenter.lng, nextZoom)
    }

    /** Returns every Web-Mercator raster tile intersecting the current viewport for seamless tiling. */
    fun visibleTiles(
        camera: MapCamera,
        viewportWidthPx: Float,
        viewportHeightPx: Float,
    ): List<MapTileSpec> {
        if (viewportWidthPx <= 0f || viewportHeightPx <= 0f) return emptyList()
        val tileZoom = floor(camera.zoom).toInt().coerceIn(3, 18)
        val numTiles = 1 shl tileZoom
        val scale = 2.0.pow(camera.zoom - tileZoom)
        val tileDisplayPx = (MapDefaults.TILE_PX * scale).toFloat()

        val worldPx = MapDefaults.TILE_PX * 2.0.pow(camera.zoom)
        val centerPxX = worldX(camera.centerLng) * worldPx
        val centerPxY = worldY(camera.centerLat) * worldPx
        val originPxX = centerPxX - viewportWidthPx / 2.0
        val originPxY = centerPxY - viewportHeightPx / 2.0

        val minTileX = floor(originPxX / tileDisplayPx).toInt()
        val maxTileX = floor((originPxX + viewportWidthPx) / tileDisplayPx).toInt()
        val minTileY = floor(originPxY / tileDisplayPx).toInt().coerceIn(0, numTiles - 1)
        val maxTileY = floor((originPxY + viewportHeightPx) / tileDisplayPx).toInt().coerceIn(0, numTiles - 1)

        val out = ArrayList<MapTileSpec>(((maxTileX - minTileX + 1) * (maxTileY - minTileY + 1)).coerceAtLeast(1))
        for (ty in minTileY..maxTileY) {
            for (rawTx in minTileX..maxTileX) {
                val tx = ((rawTx % numTiles) + numTiles) % numTiles
                val left = (rawTx * tileDisplayPx - originPxX).toFloat()
                val top = (ty * tileDisplayPx - originPxY).toFloat()
                out += MapTileSpec(
                    zoom = tileZoom,
                    x = tx,
                    y = ty,
                    leftPx = left,
                    topPx = top,
                    sizePx = tileDisplayPx + 0.5f,
                )
            }
        }
        return out
    }

    /**
     * Keyless OpenStreetMap raster street tiles (no CARTO key or API key required).
     */
    fun tileUrl(zoom: Int, x: Int, y: Int): String =
        "https://tile.openstreetmap.org/$zoom/$x/$y.png"

    /** Versioned cache key ensuring upgraded installs purge pre-v2.0.4 CARTO tiles cleanly. */
    fun tileCacheKey(zoom: Int, x: Int, y: Int): String =
        "osm_v2_${zoom}_${x}_$y"

    /**
     * 4x5 RGBA ColorMatrix converting daylight OSM tiles into a warm dark-obsidian Midnight Cockpit
     * palette (desaturated inverted luminance with warm-slate road/label contrast, alpha untouched).
     */
    fun midnightCockpitColorMatrix(): FloatArray {
        val sat = 0.28f
        val invSat = 1f - sat
        val wR = 0.2126f
        val wG = 0.7152f
        val wB = 0.0722f
        val sR = -0.84f
        val sG = -0.84f
        val sB = -0.82f
        return floatArrayOf(
            sR * (invSat * wR + sat), sR * (invSat * wG), sR * (invSat * wB), 0f, 224f,
            sG * (invSat * wR), sG * (invSat * wG + sat), sG * (invSat * wB), 0f, 225f,
            sB * (invSat * wR), sB * (invSat * wG), sB * (invSat * wB + sat), 0f, 228f,
            0f, 0f, 0f, 1f, 0f,
        )
    }
}

object OsrmPolylineCodec {

    /** Decodes Google/OSRM encoded polyline strings (`precision = 1e6` for `polyline6`, `1e5` for `polyline`). */
    fun decode(encoded: String, precision: Double = 1_000_000.0): List<GeoPoint> {
        if (encoded.isBlank()) return emptyList()
        val points = ArrayList<GeoPoint>()
        var index = 0
        var lat = 0
        var lng = 0
        val len = encoded.length

        while (index < len) {
            var shift = 0
            var result = 0
            var b: Int
            do {
                if (index >= len) return points
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20)
            val dLat = if ((result and 1) != 0) (result shr 1).inv() else result shr 1
            lat += dLat

            shift = 0
            result = 0
            do {
                if (index >= len) return points
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20)
            val dLng = if ((result and 1) != 0) (result shr 1).inv() else result shr 1
            lng += dLng

            val decodedLat = lat / precision
            val decodedLng = lng / precision
            if (MapGeoMath.isValidCoordinate(decodedLat, decodedLng)) {
                points += GeoPoint(decodedLat, decodedLng)
            }
        }
        return points
    }

    /** Produces a clean direct fallback polyline from valid waypoints when routing API is unreachable. */
    fun fallbackRoute(waypoints: List<GeoPoint>): List<GeoPoint> {
        val valid = waypoints.filter { MapGeoMath.isValidPoint(it) }
        if (valid.isEmpty()) return listOf(MapDefaults.DEFAULT_POINT)
        val deduped = ArrayList<GeoPoint>(valid.size)
        valid.forEach { pt ->
            val prev = deduped.lastOrNull()
            if (prev == null || abs(prev.lat - pt.lat) > 0.00001 || abs(prev.lng - pt.lng) > 0.00001) {
                deduped += pt
            }
        }
        return deduped
    }

    /** Stable route cache key quantized to ~11 m so minor GPS jitter reuses cached road geometry. */
    fun cacheKey(waypoints: List<GeoPoint>): String =
        fallbackRoute(waypoints).joinToString(";") { pt ->
            val qLat = (pt.lat * 10_000.0).toLong()
            val qLng = (pt.lng * 10_000.0).toLong()
            "$qLat,$qLng"
        }
}
