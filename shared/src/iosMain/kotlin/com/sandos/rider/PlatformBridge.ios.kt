@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.sandos.rider

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font as PlatformFont
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.UIKitView
import com.sandos.rider.data.api.GeoPoint
import com.sandos.rider.data.api.PickupChance
import com.sandos.rider.domain.MapGeoMath
import com.sandos.rider.domain.RoadRoute
import com.sandos.rider.domain.RouteProgress
import com.sandos.rider.ui.components.MapRecenterPill
import com.sandos.rider.ui.components.RiderHapticEvent
import com.sandos.rider.ui.components.TacticalStopMarker
import com.sandos.rider.ui.theme.SandosTheme
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import io.ktor.http.isSuccess
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.datetime.Clock
import org.jetbrains.skia.Image as SkiaImage
import platform.CoreCrypto.CC_SHA256
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH
import platform.CoreGraphics.CGAffineTransformMakeScale
import platform.CoreImage.CIContext
import platform.CoreImage.CIFilter
import platform.CoreImage.createCGImage
import platform.CoreImage.filterWithName
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUUID
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.setValue
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.writeToFile
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationWillResignActiveNotification
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIImagePNGRepresentation
import platform.UIKit.UIImagePickerController
import platform.UIKit.UIImagePickerControllerDelegateProtocol
import platform.UIKit.UIImagePickerControllerOriginalImage
import platform.UIKit.UIImagePickerControllerSourceType
import platform.UIKit.UIImpactFeedbackGenerator
import platform.UIKit.UIImpactFeedbackStyle
import platform.UIKit.UINavigationControllerDelegateProtocol
import platform.UIKit.UINotificationFeedbackGenerator
import platform.UIKit.UINotificationFeedbackType
import platform.UIKit.UIView
import platform.UIKit.UIViewController
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.posix.memcpy

@OptIn(ExperimentalForeignApi::class)
actual object Sha256 {
    actual fun hex(input: String): String {
        val bytes = input.encodeToByteArray()
        val digest = UByteArray(CC_SHA256_DIGEST_LENGTH)
        bytes.usePinned { pinnedIn ->
            digest.usePinned { pinnedOut ->
                val src = if (bytes.isEmpty()) null else pinnedIn.addressOf(0)
                CC_SHA256(src, bytes.size.toUInt(), pinnedOut.addressOf(0))
            }
        }
        return digest.joinToString("") { it.toInt().toString(16).padStart(2, '0') }
    }
}

actual object PlatformClock {
    actual fun nowMillis(): Long = Clock.System.now().toEpochMilliseconds()
}

actual object PlatformUuid {
    actual fun randomUuid(): String = NSUUID().UUIDString.lowercase()
}

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual class PlatformQueueStorage(private val path: String) {
    actual fun readText(): String? {
        if (!NSFileManager.defaultManager.fileExistsAtPath(path)) return null
        return NSString.stringWithContentsOfFile(path, encoding = NSUTF8StringEncoding, error = null)
    }

    actual fun writeAtomically(text: String) {
        val fm = NSFileManager.defaultManager
        val parent = path.substringBeforeLast('/', "")
        if (parent.isNotEmpty() && !fm.fileExistsAtPath(parent)) {
            fm.createDirectoryAtPath(parent, withIntermediateDirectories = true, attributes = null, error = null)
        }
        val ns = NSString.create(string = text)
        ns.writeToFile(path, atomically = true, encoding = NSUTF8StringEncoding, error = null)
    }

    actual fun backupCorrupt() {
        val fm = NSFileManager.defaultManager
        val backup = "$path.corrupt"
        if (fm.fileExistsAtPath(backup)) {
            fm.removeItemAtPath(backup, error = null)
        }
        if (fm.fileExistsAtPath(path)) {
            fm.moveItemAtPath(path, toPath = backup, error = null)
        }
    }
}

actual object PlatformQueueStorageFactory {
    actual fun create(path: String): PlatformQueueStorage = PlatformQueueStorage(path)
}

actual object PlatformHaptics {
    actual fun trigger(event: RiderHapticEvent) {
        when (event) {
            RiderHapticEvent.NEW_OFFER ->
                UINotificationFeedbackGenerator().notificationOccurred(UINotificationFeedbackType.UINotificationFeedbackTypeWarning)
            RiderHapticEvent.SLIDE_CONFIRMED ->
                UIImpactFeedbackGenerator(UIImpactFeedbackStyle.UIImpactFeedbackStyleHeavy).impactOccurred()
            RiderHapticEvent.BAG_VERIFIED ->
                UIImpactFeedbackGenerator(UIImpactFeedbackStyle.UIImpactFeedbackStyleMedium).impactOccurred()
            RiderHapticEvent.PIN_ACCEPTED ->
                UINotificationFeedbackGenerator().notificationOccurred(UINotificationFeedbackType.UINotificationFeedbackTypeSuccess)
            RiderHapticEvent.PIN_REJECTED ->
                UINotificationFeedbackGenerator().notificationOccurred(UINotificationFeedbackType.UINotificationFeedbackTypeError)
            RiderHapticEvent.CASH_LIMIT_WARNING ->
                UINotificationFeedbackGenerator().notificationOccurred(UINotificationFeedbackType.UINotificationFeedbackTypeWarning)
        }
    }
}

actual object PlatformActions {
    actual fun openNavigation(lat: Double, lng: Double, label: String) {
        val safe = MapGeoMath.sanitizePoint(lat, lng)
        val app = UIApplication.sharedApplication
        val google = NSURL.URLWithString("comgooglemaps://?daddr=${safe.lat},${safe.lng}&directionsmode=driving")
        if (google != null && app.canOpenURL(google)) {
            app.openURL(google, options = emptyMap<Any?, Any?>(), completionHandler = null)
            return
        }
        val apple = NSURL.URLWithString("https://maps.apple.com/?daddr=${safe.lat},${safe.lng}&dirflg=d")
        if (apple != null) {
            app.openURL(apple, options = emptyMap<Any?, Any?>(), completionHandler = null)
        }
    }

    actual fun dialPhone(phone: String) {
        val clean = phone.trim().filter { !it.isWhitespace() }
        if (clean.isEmpty()) return
        val url = NSURL.URLWithString("tel:$clean") ?: return
        UIApplication.sharedApplication.openURL(url, options = emptyMap<Any?, Any?>(), completionHandler = null)
    }

    actual fun openUpiPayment(uri: String) {
        val url = NSURL.URLWithString(uri) ?: return
        UIApplication.sharedApplication.openURL(url, options = emptyMap<Any?, Any?>(), completionHandler = null)
    }

    actual fun openExternalUrl(url: String) {
        val parsed = NSURL.URLWithString(url) ?: return
        UIApplication.sharedApplication.openURL(parsed, options = emptyMap<Any?, Any?>(), completionHandler = null)
    }

    actual fun shareStatement(uri: String, title: String) {
        dispatch_async(dispatch_get_main_queue()) {
            val top = topViewController() ?: return@dispatch_async
            val url = if (uri.startsWith("file://")) NSURL.URLWithString(uri) else NSURL.fileURLWithPath(uri)
            val items = listOfNotNull(url ?: uri)
            val sheet = UIActivityViewController(activityItems = items, applicationActivities = null)
            top.presentViewController(sheet, animated = true, completion = null)
        }
    }
}

internal fun topViewController(): UIViewController? {
    val root = UIApplication.sharedApplication.keyWindow?.rootViewController ?: return null
    var current: UIViewController = root
    while (current.presentedViewController != null) {
        current = current.presentedViewController!!
    }
    return current
}

@OptIn(ExperimentalForeignApi::class)
private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    if (size <= 0) return ByteArray(0)
    val result = ByteArray(size)
    val ptr = bytes ?: return ByteArray(0)
    result.usePinned { pinned ->
        memcpy(pinned.addressOf(0), ptr, length)
    }
    return result
}

@OptIn(ExperimentalForeignApi::class)
actual fun plusJakartaSansFontFamily(): FontFamily {
    val specs = listOf(
        "plus_jakarta_sans_regular" to FontWeight.Normal,
        "plus_jakarta_sans_medium" to FontWeight.Medium,
        "plus_jakarta_sans_semibold" to FontWeight.SemiBold,
        "plus_jakarta_sans_bold" to FontWeight.Bold,
        "plus_jakarta_sans_extrabold" to FontWeight.ExtraBold,
    )
    val loaded = specs.mapNotNull { (resName, weight) ->
        val path = NSBundle.mainBundle.pathForResource(resName, ofType = "ttf") ?: return@mapNotNull null
        val nsData = NSData.dataWithContentsOfFile(path) ?: return@mapNotNull null
        val bytes = nsData.toByteArray()
        if (bytes.isEmpty()) return@mapNotNull null
        PlatformFont(identity = resName, data = bytes, weight = weight)
    }
    return if (loaded.isNotEmpty()) FontFamily(loaded) else FontFamily.SansSerif
}

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    // iOS uses interactive swipe / explicit modal controls.
}

@Composable
actual fun OnAppResumedEffect(key: Any?, onResume: () -> Unit) {
    val latest by rememberUpdatedState(onResume)
    DisposableEffect(key) {
        val token = NSNotificationCenter.defaultCenter.addObserverForName(
            name = UIApplicationDidBecomeActiveNotification,
            `object` = null,
            queue = NSOperationQueue.mainQueue,
        ) { _ ->
            latest()
        }
        onDispose {
            NSNotificationCenter.defaultCenter.removeObserver(token)
        }
    }
}

@Composable
actual fun OnLifecycleStartStopEffect(
    key: Any?,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    val latestStart by rememberUpdatedState(onStart)
    val latestStop by rememberUpdatedState(onStop)
    DisposableEffect(key) {
        latestStart()
        val becomeActive = NSNotificationCenter.defaultCenter.addObserverForName(
            name = UIApplicationDidBecomeActiveNotification,
            `object` = null,
            queue = NSOperationQueue.mainQueue,
        ) { _ -> latestStart() }
        val resignActive = NSNotificationCenter.defaultCenter.addObserverForName(
            name = UIApplicationWillResignActiveNotification,
            `object` = null,
            queue = NSOperationQueue.mainQueue,
        ) { _ -> latestStop() }
        onDispose {
            NSNotificationCenter.defaultCenter.removeObserver(becomeActive)
            NSNotificationCenter.defaultCenter.removeObserver(resignActive)
            latestStop()
        }
    }
}

private var activePickerDelegate: ImagePickerDelegateHolder? = null

private class ImagePickerDelegateHolder(
    private val subFolder: String,
    private val fileKey: String,
    private val onCaptured: (String) -> Unit,
) : NSObject(), UIImagePickerControllerDelegateProtocol, UINavigationControllerDelegateProtocol {

    override fun imagePickerController(picker: UIImagePickerController, didFinishPickingMediaWithInfo: Map<Any?, *>) {
        val image = didFinishPickingMediaWithInfo[UIImagePickerControllerOriginalImage] as? UIImage
        if (image != null) {
            val data = UIImageJPEGRepresentation(image, 0.88)
            if (data != null) {
                val dir = "${NSTemporaryDirectory()}$subFolder"
                NSFileManager.defaultManager.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
                val outPath = "$dir/$fileKey.jpg"
                data.writeToFile(outPath, atomically = true)
                onCaptured(NSURL.fileURLWithPath(outPath).absoluteString ?: outPath)
            }
        }
        picker.dismissViewControllerAnimated(true) { activePickerDelegate = null }
    }

    override fun imagePickerControllerDidCancel(picker: UIImagePickerController) {
        picker.dismissViewControllerAnimated(true) { activePickerDelegate = null }
    }
}

@Composable
actual fun rememberCameraProofCapture(
    subFolder: String,
    fileKey: String,
    onCaptured: (String) -> Unit,
): () -> Unit {
    val latest by rememberUpdatedState(onCaptured)
    return {
        dispatch_async(dispatch_get_main_queue()) {
            val host = topViewController() ?: return@dispatch_async
            val picker = UIImagePickerController()
            picker.sourceType = if (
                UIImagePickerController.isSourceTypeAvailable(UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera)
            ) {
                UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera
            } else {
                UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypePhotoLibrary
            }
            val delegate = ImagePickerDelegateHolder(subFolder, fileKey, latest)
            activePickerDelegate = delegate
            picker.delegate = delegate
            host.presentViewController(picker, animated = true, completion = null)
        }
    }
}

@Composable
actual fun PlatformProofImage(
    uri: String,
    contentDescription: String?,
    modifier: Modifier,
) {
    val bitmap = remember(uri) {
        val path = uri.removePrefix("file://")
        val data = NSData.dataWithContentsOfFile(path)
        data?.toByteArray()?.let { bytes ->
            runCatching { SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull()
        }
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier,
        )
    }
}

private val qrHttpClient by lazy { HttpClient() }

@Composable
actual fun RemoteQrImage(
    url: String,
    contentDescription: String?,
    modifier: Modifier,
    onLoading: @Composable () -> Unit,
    onError: @Composable () -> Unit,
) {
    var bitmap by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(url) { mutableStateOf(false) }

    LaunchedEffect(url) {
        bitmap = null
        failed = false
        try {
            val resp = qrHttpClient.get(url)
            if (resp.status.isSuccess()) {
                val bytes = resp.readRawBytes()
                val decoded = SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap()
                bitmap = decoded
            } else {
                failed = true
            }
        } catch (_: Throwable) {
            failed = true
        }
    }

    when {
        bitmap != null -> Image(
            bitmap = bitmap!!,
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            modifier = modifier,
        )
        failed -> onError()
        else -> onLoading()
    }
}

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun PlatformQrCodeImage(
    content: String,
    size: Dp,
    modifier: Modifier,
) {
    val bitmap = remember(content) { generateCoreImageQrBitmap(content) }
    Box(
        modifier
            .size(size)
            .background(Color.White, RoundedCornerShape(16.dp))
            .padding(12.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = "QR",
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(size - 24.dp),
            )
        }
    }
}

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private fun generateCoreImageQrBitmap(content: String): ImageBitmap? {
    val filter = CIFilter.filterWithName("CIQRCodeGenerator") ?: return null
    val data = NSString.create(string = content).dataUsingEncoding(NSUTF8StringEncoding) ?: return null
    filter.setValue(data, forKey = "inputMessage")
    filter.setValue("M", forKey = "inputCorrectionLevel")
    val output = filter.outputImage ?: return null
    val scaled = output.imageByApplyingTransform(CGAffineTransformMakeScale(10.0, 10.0))
    val context = CIContext.context()
    val cgImage = context.createCGImage(scaled, fromRect = scaled.extent) ?: return null
    val uiImage = UIImage.imageWithCGImage(cgImage)
    val pngData = UIImagePNGRepresentation(uiImage) ?: return null
    val bytes = pngData.toByteArray()
    return runCatching { SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull()
}

interface IosMapViewFactory {
    fun createView(
        dark: Boolean,
        kitchenLat: Double,
        kitchenLng: Double,
        riderLat: Double?,
        riderLng: Double?,
        stops: List<TacticalStopMarker>,
        routePoints: List<GeoPoint>,
        isRoadSnapped: Boolean,
        compactCorridor: Boolean,
        interactive: Boolean,
    ): UIView

    fun updateView(
        view: UIView,
        dark: Boolean,
        kitchenLat: Double,
        kitchenLng: Double,
        riderLat: Double?,
        riderLng: Double?,
        stops: List<TacticalStopMarker>,
        routePoints: List<GeoPoint>,
        isRoadSnapped: Boolean,
        compactCorridor: Boolean,
        interactive: Boolean,
        recenterNonce: Int,
    )
}

/**
 * Optional live-tracking layer of an [IosMapViewFactory] (v2.2.1). When the active factory implements it,
 * the structural [IosMapViewFactory.updateView] only draws the kitchen and drop pins, and this draws the
 * rider arrow (rotated to [bearing]), the travelled trail and the Ember road ahead, and eases the camera
 * after the rider while [follow] is on and the rider has not panned / zoomed since the last Recenter.
 * Called every frame while the rider marker glides; [routeVersion] changes only when the road split does.
 */
interface IosLiveRouteRenderer {
    fun updateLive(
        view: UIView,
        hasRider: Boolean,
        riderLat: Double,
        riderLng: Double,
        bearing: Double,
        consumed: List<GeoPoint>,
        remaining: List<GeoPoint>,
        routeVersion: Int,
        isRoadSnapped: Boolean,
        follow: Boolean,
    )
}

/** Plain (non-snapshot) bookkeeping so per-frame marker updates never trigger extra recompositions. */
private class LiveMapKeys {
    var lastRouteKey: Any? = null
    var routeVersion: Int = 0
    var lastStructuralKey: Any? = null
}

object IosMapRegistry {
    var googleMapFactory: IosMapViewFactory? = null
}

@OptIn(ExperimentalForeignApi::class)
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
    val c = SandosTheme.colors
    var recenterNonce by remember { mutableIntStateOf(0) }
    val activeFactory = if (PlatformConfig.googleMapsEnabled) {
        IosMapRegistry.googleMapFactory ?: AppleMapKitFactory
    } else {
        AppleMapKitFactory
    }
    val stopList = remember(stops) { stops.map { it.first.copy(lat = it.second.lat, lng = it.second.lng) } }
    // Live tracking needs a factory with the live layer; otherwise fall back to the full redraw path.
    val liveLayer = if (!compactCorridor && (followRider || progress != null)) activeFactory as? IosLiveRouteRenderer else null
    val liveRoute = progress?.remaining ?: route.points
    val liveTrail = progress?.consumed.orEmpty()
    val keys = remember { LiveMapKeys() }
    val routeKey = Pair(liveTrail, liveRoute)
    if (keys.lastRouteKey != routeKey) {
        keys.lastRouteKey = routeKey
        keys.routeVersion++
    }
    val routeVersion = keys.routeVersion
    val structuralRider = if (liveLayer != null) null else rider
    val structuralRoute = if (liveLayer != null) emptyList() else route.points

    Box(modifier = modifier.background(c.mapCanvas).clipToBounds()) {
        UIKitView(
            factory = {
                activeFactory.createView(
                    dark = c.isDark,
                    kitchenLat = kitchen.lat,
                    kitchenLng = kitchen.lng,
                    riderLat = structuralRider?.lat,
                    riderLng = structuralRider?.lng,
                    stops = stopList,
                    routePoints = structuralRoute,
                    isRoadSnapped = route.isRoadSnapped,
                    compactCorridor = compactCorridor,
                    interactive = interactive,
                ).apply {
                    userInteractionEnabled = interactive
                }
            },
            modifier = Modifier.fillMaxSize(),
            update = { view ->
                view.userInteractionEnabled = interactive
                val structuralKey = listOf(
                    c.isDark, kitchen, structuralRider, stopList, structuralRoute, route.isRoadSnapped,
                    compactCorridor, interactive, recenterNonce,
                )
                if (structuralKey != keys.lastStructuralKey) {
                    keys.lastStructuralKey = structuralKey
                    activeFactory.updateView(
                        view = view,
                        dark = c.isDark,
                        kitchenLat = kitchen.lat,
                        kitchenLng = kitchen.lng,
                        riderLat = structuralRider?.lat,
                        riderLng = structuralRider?.lng,
                        stops = stopList,
                        routePoints = structuralRoute,
                        isRoadSnapped = route.isRoadSnapped,
                        compactCorridor = compactCorridor,
                        interactive = interactive,
                        recenterNonce = recenterNonce,
                    )
                }
                liveLayer?.updateLive(
                    view = view,
                    hasRider = rider != null,
                    riderLat = rider?.lat ?: kitchen.lat,
                    riderLng = rider?.lng ?: kitchen.lng,
                    bearing = (riderBearing ?: 0f).toDouble(),
                    consumed = liveTrail,
                    remaining = liveRoute,
                    routeVersion = routeVersion,
                    isRoadSnapped = route.isRoadSnapped,
                    follow = followRider,
                )
            },
        )

        if (dimWhenOffline && !online) {
            Box(Modifier.matchParentSize().background(c.canvas.copy(alpha = 0.36f)))
        }

        if (interactive) {
            MapRecenterPill(
                expanded = false,
                onClick = {
                    recenterNonce++
                    onRecenter?.invoke()
                },
                modifier = Modifier
                    .align(recenterAlignment)
                    .padding(recenterPadding),
            )
        }
    }
}
