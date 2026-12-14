package com.sandos.rider

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.sandos.rider.data.api.GeoPoint
import com.sandos.rider.data.api.PickupChance
import com.sandos.rider.data.map.SandosMapTileLoader
import com.sandos.rider.domain.MapCamera
import com.sandos.rider.domain.MapGeoMath
import com.sandos.rider.domain.RoadRoute
import com.sandos.rider.domain.RouteProgress
import com.sandos.rider.shared.R
import com.sandos.rider.ui.components.GoogleMapsSupport
import com.sandos.rider.ui.components.KitchenPinBadge
import com.sandos.rider.ui.components.MapRecenterPill
import com.sandos.rider.ui.components.RiderHapticEvent
import com.sandos.rider.ui.components.RiderPinBadge
import com.sandos.rider.ui.components.SandosGoogleMap
import com.sandos.rider.ui.components.StopPinBadge
import com.sandos.rider.ui.components.TacticalStopMarker
import com.sandos.rider.ui.components.routeColor
import com.sandos.rider.ui.components.stopPinColor
import com.sandos.rider.ui.theme.SandosTheme
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import kotlin.math.roundToInt

/** Process-wide Android context holder initialized once in `SandosRiderApp.onCreate` / `AppContainer`. */
object AndroidPlatform {
    @Volatile
    var appContext: Context? = null
        private set

    fun init(context: Context) {
        appContext = context.applicationContext
    }
}

actual object Sha256 {
    actual fun hex(input: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}

actual object PlatformClock {
    actual fun nowMillis(): Long = System.currentTimeMillis()
}

actual object PlatformUuid {
    actual fun randomUuid(): String = UUID.randomUUID().toString()
}

actual class PlatformQueueStorage(private val file: File) {
    actual fun readText(): String? {
        if (!file.exists()) return null
        return runCatching { file.readText() }.getOrNull()
    }

    actual fun writeAtomically(text: String) {
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(file)) {
            try {
                tmp.copyTo(file, overwrite = true)
            } catch (e: IOException) {
                tmp.delete()
                throw e
            }
            tmp.delete()
        }
    }

    actual fun backupCorrupt() {
        val backup = File(file.path + ".corrupt")
        runCatching {
            backup.delete()
            if (!file.renameTo(backup)) {
                file.copyTo(backup, overwrite = true)
                file.delete()
            }
        }
    }
}

actual object PlatformQueueStorageFactory {
    actual fun create(path: String): PlatformQueueStorage = PlatformQueueStorage(File(path))
}

actual object PlatformHaptics {
    actual fun trigger(event: RiderHapticEvent) {
        val context = AndroidPlatform.appContext ?: return
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return
            if (!vibrator.hasVibrator()) return

            val effect = when (event) {
                RiderHapticEvent.NEW_OFFER ->
                    VibrationEffect.createWaveform(longArrayOf(0, 70, 50, 110, 50, 70), -1)
                RiderHapticEvent.SLIDE_CONFIRMED ->
                    VibrationEffect.createOneShot(45, 220)
                RiderHapticEvent.BAG_VERIFIED ->
                    VibrationEffect.createWaveform(longArrayOf(0, 30, 40, 55), -1)
                RiderHapticEvent.PIN_ACCEPTED ->
                    VibrationEffect.createWaveform(longArrayOf(0, 40, 35, 90), -1)
                RiderHapticEvent.PIN_REJECTED ->
                    VibrationEffect.createWaveform(longArrayOf(0, 60, 45, 90, 45, 60), -1)
                RiderHapticEvent.CASH_LIMIT_WARNING ->
                    VibrationEffect.createWaveform(longArrayOf(0, 90, 70, 90), -1)
            }
            vibrator.vibrate(effect)
        } catch (_: Throwable) {
            // Haptics are best-effort; never interrupt a rider flow.
        }
    }
}

actual object PlatformActions {
    actual fun openNavigation(lat: Double, lng: Double, label: String) {
        val context = AndroidPlatform.appContext ?: return
        val safe = MapGeoMath.sanitizePoint(lat, lng)
        val mapsIntent = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${safe.lat},${safe.lng}&mode=d"))
            .setPackage("com.google.android.apps.maps")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(mapsIntent)
        } catch (_: ActivityNotFoundException) {
            val geoIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("geo:${safe.lat},${safe.lng}?q=${safe.lat},${safe.lng}(${Uri.encode(label)})"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(geoIntent) }
        }
    }

    actual fun dialPhone(phone: String) {
        val context = AndroidPlatform.appContext ?: return
        val trimmed = phone.trim()
        if (trimmed.isEmpty()) return
        val dial = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$trimmed")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(dial) }
    }

    actual fun openUpiPayment(uri: String) {
        val context = AndroidPlatform.appContext ?: return
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    actual fun openExternalUrl(url: String) {
        val context = AndroidPlatform.appContext ?: return
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    actual fun shareStatement(uri: String, title: String) {
        val context = AndroidPlatform.appContext ?: return
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, Uri.parse(uri))
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(chooser) }
    }
}

actual fun plusJakartaSansFontFamily(): FontFamily = FontFamily(
    Font(R.font.plus_jakarta_sans_regular, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans_medium, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans_semibold, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans_bold, FontWeight.Bold),
    Font(R.font.plus_jakarta_sans_extrabold, FontWeight.ExtraBold),
)

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    BackHandler(enabled = enabled, onBack = onBack)
}

@Composable
actual fun OnAppResumedEffect(key: Any?, onResume: () -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val latest by rememberUpdatedState(onResume)
    DisposableEffect(lifecycleOwner, key) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) latest()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}

@Composable
actual fun OnLifecycleStartStopEffect(
    key: Any?,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestStart by rememberUpdatedState(onStart)
    val latestStop by rememberUpdatedState(onStop)
    DisposableEffect(lifecycleOwner, key) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> latestStart()
                Lifecycle.Event.ON_STOP -> latestStop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            latestStop()
        }
    }
}

@Composable
actual fun rememberCameraProofCapture(
    subFolder: String,
    fileKey: String,
    onCaptured: (String) -> Unit,
): () -> Unit {
    val context = LocalContext.current
    val latestOnCaptured by rememberUpdatedState(onCaptured)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap: Bitmap? ->
        if (bitmap != null) {
            runCatching {
                val dir = File(context.cacheDir, subFolder).apply { mkdirs() }
                val file = File(dir, "$fileKey.jpg")
                FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out) }
                latestOnCaptured(Uri.fromFile(file).toString())
            }
        }
    }
    return { launcher.launch(null) }
}

@Composable
actual fun PlatformProofImage(
    uri: String,
    contentDescription: String?,
    modifier: Modifier,
) {
    val context = LocalContext.current
    AsyncImage(
        model = ImageRequest.Builder(context)
            .data(uri)
            .memoryCachePolicy(CachePolicy.DISABLED)
            .diskCachePolicy(CachePolicy.DISABLED)
            .build(),
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        modifier = modifier,
    )
}

@Composable
actual fun RemoteQrImage(
    url: String,
    contentDescription: String?,
    modifier: Modifier,
    onLoading: @Composable () -> Unit,
    onError: @Composable () -> Unit,
) {
    val context = LocalContext.current
    SubcomposeAsyncImage(
        model = ImageRequest.Builder(context)
            .data(url)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.DISABLED)
            .build(),
        contentDescription = contentDescription,
        contentScale = ContentScale.Fit,
        modifier = modifier,
        loading = { onLoading() },
        error = { onError() },
    )
}

@Composable
actual fun PlatformQrCodeImage(
    content: String,
    size: Dp,
    modifier: Modifier,
) {
    val matrix: BitMatrix = remember(content) {
        QRCodeWriter().encode(
            content,
            BarcodeFormat.QR_CODE,
            0,
            0,
            mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 1),
        )
    }
    Box(
        modifier
            .size(size)
            .background(Color.White, RoundedCornerShape(16.dp))
            .padding(12.dp),
    ) {
        Canvas(Modifier.size(size - 24.dp)) {
            val cell = this.size.width / matrix.width
            for (y in 0 until matrix.height) {
                for (x in 0 until matrix.width) {
                    if (matrix[x, y]) {
                        drawRect(Color(0xFF100F0E), Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
                    }
                }
            }
        }
    }
}

@Composable
actual fun PlatformMapCanvas(
    modifier: Modifier,
    online: Boolean,
    kitchen: GeoPoint,
    rider: GeoPoint?,
    stops: List<Pair<TacticalStopMarker, GeoPoint>>,
    boundPoints: List<GeoPoint>,
    route: RoadRoute,
    pickupChance: PickupChance,
    showRadarOnRider: Boolean,
    compactCorridor: Boolean,
    interactive: Boolean,
    dimWhenOffline: Boolean,
    recenterAlignment: Alignment,
    recenterPadding: PaddingValues,
    onRecenter: (() -> Unit)?,
    riderBearing: Float?,
    progress: RouteProgress?,
    followRider: Boolean,
) {
    val inspectionMode = LocalInspectionMode.current
    if (!inspectionMode && GoogleMapsSupport.isEnabled) {
        SandosGoogleMap(
            modifier = modifier,
            online = online,
            kitchen = kitchen,
            rider = rider,
            stops = stops,
            boundPoints = boundPoints,
            route = route,
            compactCorridor = compactCorridor,
            interactive = interactive,
            dimWhenOffline = dimWhenOffline,
            recenterAlignment = recenterAlignment,
            recenterPadding = recenterPadding,
            onRecenter = onRecenter,
            riderBearing = riderBearing,
            progress = progress,
            followRider = followRider,
        )
        return
    }

    val c = SandosTheme.colors
    val context = LocalContext.current
    val density = LocalDensity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val tileLoader = remember(context) {
        if (inspectionMode) null else SandosMapTileLoader.getOrCreate(context)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_DESTROY) SandosMapTileLoader.trimMemory()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val transition = rememberInfiniteTransition(label = "streetMap")
    val pulsePhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
        label = "mapPulse",
    )

    BoxWithConstraints(
        modifier = modifier
            .background(c.mapCanvas)
            .clipToBounds(),
    ) {
        val wPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val hPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        val fittedCamera = remember(boundPoints, wPx, hPx, compactCorridor, online) {
            MapGeoMath.fitBoundsCamera(
                points = boundPoints,
                viewportWidthPx = wPx,
                viewportHeightPx = hPx,
                paddingFraction = if (compactCorridor) 0.25f else 0.22f,
                fallbackZoom = if (compactCorridor) 14.2 else if (online) 14.8 else 14.3,
            )
        }

        var userCamera by remember(stops.map { it.first.id }, boundPoints.size) {
            mutableStateOf<MapCamera?>(null)
        }
        // Live tracking: keep the rider and the road ahead in view, re-fitting every ~40 m of movement.
        val followKey = if (followRider && rider != null) {
            GeoPoint((rider.lat * 2_500.0).roundToInt() / 2_500.0, (rider.lng * 2_500.0).roundToInt() / 2_500.0)
        } else {
            null
        }
        val followCamera = remember(followKey, wPx, hPx) {
            if (followKey == null || rider == null) {
                null
            } else {
                val ahead = progress?.remaining.orEmpty()
                val step = (ahead.size / 24).coerceAtLeast(1)
                MapGeoMath.fitBoundsCamera(
                    points = listOf(rider) + ahead.filterIndexed { i, _ -> i % step == 0 || i == ahead.lastIndex },
                    viewportWidthPx = wPx,
                    viewportHeightPx = hPx,
                    paddingFraction = 0.2f,
                    fallbackZoom = 16.0,
                    maxAutoZoom = 17.0,
                )
            }
        }
        val activeCamera = userCamera ?: followCamera ?: fittedCamera
        val latestCamera by rememberUpdatedState(activeCamera)

        val gestureModifier = if (interactive) {
            Modifier.pointerInput(fittedCamera) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val current = userCamera ?: latestCamera
                    userCamera = MapGeoMath.panAndZoomCamera(
                        camera = current,
                        dragX = pan.x,
                        dragY = pan.y,
                        zoomFactor = zoom,
                    )
                }
            }
        } else {
            Modifier
        }

        Box(modifier = Modifier.fillMaxSize().then(gestureModifier)) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(c.mapCanvas)
                val step = 34.dp.toPx()
                val gridColor = c.hairline.copy(alpha = if (c.isDark) 0.25f else 0.42f)
                var gx = 0f
                while (gx < size.width) {
                    drawLine(gridColor, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 0.7.dp.toPx())
                    gx += step
                }
                var gy = 0f
                while (gy < size.height) {
                    drawLine(gridColor, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 0.7.dp.toPx())
                    gy += step
                }
            }

            if (!inspectionMode && tileLoader != null) {
                val darkTileFilter = remember {
                    ColorFilter.colorMatrix(ColorMatrix(MapGeoMath.midnightCockpitColorMatrix()))
                }
                val visibleTiles = remember(activeCamera, wPx, hPx) {
                    MapGeoMath.visibleTiles(activeCamera, wPx, hPx)
                }
                visibleTiles.forEach { tile ->
                    val tileUrl = MapGeoMath.tileUrl(tile.zoom, tile.x, tile.y)
                    val cacheKey = MapGeoMath.tileCacheKey(tile.zoom, tile.x, tile.y)
                    val tileDp = with(density) { tile.sizePx.toDp() }
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(tileUrl)
                            .memoryCacheKey(cacheKey)
                            .diskCacheKey(cacheKey)
                            .diskCachePolicy(CachePolicy.ENABLED)
                            .memoryCachePolicy(CachePolicy.ENABLED)
                            .build(),
                        imageLoader = tileLoader,
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        colorFilter = if (c.isDark) darkTileFilter else null,
                        alpha = if (c.isDark) 0.96f else 1.0f,
                        modifier = Modifier
                            .offset { IntOffset(tile.leftPx.roundToInt(), tile.topPx.roundToInt()) }
                            .size(tileDp),
                    )
                }
            }

            val heatColor = when (pickupChance) {
                PickupChance.HIGH -> c.emerald
                PickupChance.MEDIUM -> c.amber
                PickupChance.LOW -> c.ember
            }
            Canvas(modifier = Modifier.fillMaxSize()) {
                val trail = progress?.consumed.orEmpty()
                if (trail.size >= 2) {
                    val trailPath = Path()
                    trail.forEachIndexed { idx, pt ->
                        val (sx, sy) = MapGeoMath.projectPoint(pt, activeCamera, wPx, hPx)
                        if (idx == 0) trailPath.moveTo(sx, sy) else trailPath.lineTo(sx, sy)
                    }
                    drawPath(
                        path = trailPath,
                        color = c.textMuted.copy(alpha = 0.45f),
                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
                val polyPoints = progress?.remaining ?: route.points
                if (polyPoints.size >= 2) {
                    val focusedColor = if (progress != null) c.ember else routeColor(stops.map { it.first }, c)
                    val routePath = Path()
                    polyPoints.forEachIndexed { idx, pt ->
                        val (sx, sy) = MapGeoMath.projectPoint(pt, activeCamera, wPx, hPx)
                        if (idx == 0) routePath.moveTo(sx, sy) else routePath.lineTo(sx, sy)
                    }
                    drawPath(
                        path = routePath,
                        color = focusedColor.copy(alpha = 0.28f),
                        style = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                    val pathEffect = if (route.isRoadSnapped) null else PathEffect.dashPathEffect(floatArrayOf(14f, 10f), phase = -pulsePhase * 48f)
                    drawPath(
                        path = routePath,
                        color = focusedColor,
                        style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = pathEffect),
                    )
                }

                val (kx, ky) = MapGeoMath.projectPoint(kitchen, activeCamera, wPx, hPx)
                val kitchenCenter = Offset(kx, ky)
                val maxHeat = (if (compactCorridor) 24.dp else 40.dp).toPx()
                repeat(2) { idx ->
                    val p = (pulsePhase + idx * 0.5f) % 1f
                    drawCircle(
                        color = heatColor.copy(alpha = (1f - p) * 0.50f),
                        radius = 12.dp.toPx() + p * (maxHeat - 12.dp.toPx()),
                        center = kitchenCenter,
                        style = Stroke(width = 1.8.dp.toPx()),
                    )
                }

                if (!compactCorridor && rider != null && online && showRadarOnRider) {
                    val (rx, ry) = MapGeoMath.projectPoint(rider, activeCamera, wPx, hPx)
                    val riderCenter = Offset(rx, ry)
                    val maxRadar = 46.dp.toPx()
                    repeat(2) { idx ->
                        val p = (pulsePhase + idx * 0.5f) % 1f
                        drawCircle(
                            color = c.ember.copy(alpha = (1f - p) * 0.45f),
                            radius = 12.dp.toPx() + p * (maxRadar - 12.dp.toPx()),
                            center = riderCenter,
                            style = Stroke(width = 1.8.dp.toPx()),
                        )
                    }
                }

                if (dimWhenOffline && !online) {
                    drawRect(c.canvas.copy(alpha = 0.36f))
                }
            }

            ProjectedPin(
                point = kitchen,
                camera = activeCamera,
                viewportWidthPx = wPx,
                viewportHeightPx = hPx,
                size = if (compactCorridor) 26.dp else 30.dp,
            ) {
                KitchenPinBadge(size = if (compactCorridor) 26.dp else 30.dp, compact = compactCorridor)
            }

            stops.forEachIndexed { idx, (stop, stopPt) ->
                val pinBg = stopPinColor(stop, c)
                val pinSize = if (compactCorridor) 24.dp else 28.dp
                ProjectedPin(
                    point = stopPt,
                    camera = activeCamera,
                    viewportWidthPx = wPx,
                    viewportHeightPx = hPx,
                    size = pinSize,
                ) {
                    StopPinBadge(
                        size = pinSize,
                        fill = pinBg,
                        number = if (stops.size > 1) idx + 1 else null,
                        area = stop.area,
                        compact = compactCorridor,
                    )
                }
            }

            if (!compactCorridor && rider != null) {
                ProjectedPin(
                    point = rider,
                    camera = activeCamera,
                    viewportWidthPx = wPx,
                    viewportHeightPx = hPx,
                    size = 32.dp,
                ) {
                    RiderPinBadge(
                        online = online,
                        heading = riderBearing != null,
                        modifier = Modifier.rotate(riderBearing ?: 0f),
                    )
                }
            }

            if (interactive) {
                MapRecenterPill(
                    expanded = userCamera != null,
                    onClick = {
                        userCamera = null
                        onRecenter?.invoke()
                    },
                    modifier = Modifier
                        .align(recenterAlignment)
                        .padding(recenterPadding),
                )
            }
        }
    }
}

@Composable
private fun BoxScope.ProjectedPin(
    point: GeoPoint,
    camera: MapCamera,
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    size: Dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val density = LocalDensity.current
    val halfPx = with(density) { size.toPx() / 2f }
    val (px, py) = MapGeoMath.projectPoint(point, camera, viewportWidthPx, viewportHeightPx)
    if (px < -halfPx * 3f || px > viewportWidthPx + halfPx * 3f || py < -halfPx * 3f || py > viewportHeightPx + halfPx * 3f) {
        return
    }
    Box(
        modifier = Modifier
            .offset { IntOffset((px - halfPx).roundToInt(), (py - halfPx).roundToInt()) }
            .size(size),
        contentAlignment = Alignment.Center,
        content = content,
    )
}
