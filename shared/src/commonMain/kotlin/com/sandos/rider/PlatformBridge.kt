package com.sandos.rider

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sandos.rider.data.api.GeoPoint
import com.sandos.rider.data.api.PickupChance
import com.sandos.rider.domain.MapDefaults
import com.sandos.rider.domain.MapsDiagnostic
import com.sandos.rider.domain.MapsEngineKind
import com.sandos.rider.domain.MapsEngineStatus
import com.sandos.rider.domain.RoadRoute
import com.sandos.rider.domain.RouteProgress
import com.sandos.rider.ui.components.RiderHapticEvent
import com.sandos.rider.ui.components.TacticalStopMarker

/**
 * Runtime configuration injected once by the platform host (:app on Android, iosApp on iOS).
 * Keeps secrets (like full Google Maps API keys) out of common shared state.
 */
object PlatformConfig {
    var versionName: String = "2.2.1"
    var defaultApiUrl: String = "http://192.168.1.6:8000"
    var sandosUpiVpa: String = BrandConfig.DEFAULT_UPI_VPA
    var sandosUpiName: String = BrandConfig.DEFAULT_UPI_PAYEE_NAME
    var debugBuild: Boolean = false
    var fallbackEngine: MapsEngineKind = MapsEngineKind.OPEN_STREET_MAP
    var googleMapsEnabled: Boolean = false
    var googleMapsKeyLast4: String = ""

    fun configure(
        versionName: String = this.versionName,
        defaultApiUrl: String = this.defaultApiUrl,
        sandosUpiVpa: String = this.sandosUpiVpa,
        sandosUpiName: String = this.sandosUpiName,
        debugBuild: Boolean = this.debugBuild,
        googleMapsApiKey: String = "",
        fallbackEngine: MapsEngineKind = this.fallbackEngine,
    ) {
        this.versionName = versionName
        this.defaultApiUrl = defaultApiUrl
        this.sandosUpiVpa = sandosUpiVpa
        this.sandosUpiName = sandosUpiName
        this.debugBuild = debugBuild
        this.fallbackEngine = fallbackEngine
        val cleaned = googleMapsApiKey.trim()
        this.googleMapsEnabled = cleaned.isNotEmpty()
        this.googleMapsKeyLast4 = if (cleaned.isNotEmpty()) cleaned.takeLast(4) else ""
    }

    fun mapsEngineStatus(): MapsEngineStatus =
        MapsDiagnostic.status(
            googleMapsEnabled = googleMapsEnabled,
            keyLast4 = googleMapsKeyLast4,
            fallbackEngine = fallbackEngine,
        )
}

expect object Sha256 {
    fun hex(input: String): String
}

expect object PlatformClock {
    fun nowMillis(): Long
}

expect object PlatformUuid {
    fun randomUuid(): String
}

expect class PlatformQueueStorage {
    fun readText(): String?
    fun writeAtomically(text: String)
    fun backupCorrupt()
}

expect object PlatformQueueStorageFactory {
    fun create(path: String): PlatformQueueStorage
}

expect object PlatformHaptics {
    fun trigger(event: RiderHapticEvent)
}

expect object PlatformActions {
    fun openNavigation(lat: Double, lng: Double, label: String)
    fun dialPhone(phone: String)
    fun openUpiPayment(uri: String)
    fun openExternalUrl(url: String)
    fun shareStatement(uri: String, title: String)
}

expect fun plusJakartaSansFontFamily(): FontFamily

@Composable
expect fun PlatformBackHandler(enabled: Boolean = true, onBack: () -> Unit)

@Composable
expect fun OnAppResumedEffect(key: Any? = Unit, onResume: () -> Unit)

@Composable
expect fun OnLifecycleStartStopEffect(
    key: Any? = Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
)

@Composable
expect fun rememberCameraProofCapture(
    subFolder: String,
    fileKey: String,
    onCaptured: (String) -> Unit,
): () -> Unit

@Composable
expect fun PlatformProofImage(
    uri: String,
    contentDescription: String?,
    modifier: Modifier,
)

@Composable
expect fun RemoteQrImage(
    url: String,
    contentDescription: String?,
    modifier: Modifier,
    onLoading: @Composable () -> Unit,
    onError: @Composable () -> Unit,
)

@Composable
expect fun PlatformQrCodeImage(
    content: String,
    size: Dp = 220.dp,
    modifier: Modifier = Modifier,
)

@Composable
expect fun PlatformMapCanvas(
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
    /** Heading of the rider arrow (0..360, 0 = north); null draws the plain rider puck. */
    riderBearing: Float?,
    /** Live tracking split of [route]: travelled trail (dimmed) and road ahead (Ember). */
    progress: RouteProgress?,
    /** Keep the camera on the rider and the road ahead until the rider pans / zooms (Recenter resumes). */
    followRider: Boolean,
)
