package com.sandos.rider.data.map

import android.content.Context
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.sandos.rider.PlatformConfig
import com.sandos.rider.domain.MapDefaults
import java.io.File
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient

/**
 * Shared Coil [ImageLoader] and OkHttp client for keyless OpenStreetMap street tiles on Android.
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
                        .header("User-Agent", "SandosRider/${PlatformConfig.versionName} (Android; contact: support@sandos.in)")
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
