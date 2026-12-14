package com.sandos.rider.di

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.sandos.rider.AndroidPlatform
import com.sandos.rider.BuildConfig
import com.sandos.rider.PlatformConfig
import com.sandos.rider.audio.RiderVoiceAnnouncer
import com.sandos.rider.audio.VoiceAnnouncer
import com.sandos.rider.data.api.DemoRiderRepository
import com.sandos.rider.data.api.DemoScenario
import com.sandos.rider.data.api.GeoPoint
import com.sandos.rider.data.api.RemoteRiderRepository
import com.sandos.rider.data.api.RiderError
import com.sandos.rider.data.api.RiderRepository
import com.sandos.rider.data.api.RiderResult
import com.sandos.rider.data.auth.EncryptedTokenStore
import com.sandos.rider.data.auth.TokenStore
import com.sandos.rider.data.map.OsrmRouteProvider
import com.sandos.rider.data.net.AndroidConnectivityObserver
import com.sandos.rider.data.net.ConnectivityObserver
import com.sandos.rider.data.offline.OfflineActionQueue
import com.sandos.rider.data.offline.QueuedActionType
import com.sandos.rider.data.offline.toArrivedRequest
import com.sandos.rider.data.offline.toDeliverRequest
import com.sandos.rider.data.offline.toFlushOutcome
import com.sandos.rider.data.offline.toPickupRequest
import com.sandos.rider.data.prefs.AppSettings
import com.sandos.rider.data.prefs.DataStoreSettingsRepository
import com.sandos.rider.data.prefs.SettingsRepository
import com.sandos.rider.domain.MapGeoMath
import com.sandos.rider.domain.MapsEngineKind
import com.sandos.rider.location.RiderLocationService
import com.sandos.rider.location.TrackingController
import com.sandos.rider.pdf.MonthlyEarningsPdfGenerator
import com.sandos.rider.pdf.StatementExporter
import com.sandos.rider.ui.RiderViewModel
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Manual dependency graph for the Android host. Initialises [AndroidPlatform] and [PlatformConfig]
 * once in [com.sandos.rider.SandosRiderApp.onCreate], connecting Android services to `:shared`.
 */
class AppContainer(context: Context) {

    private val appContext: Context = context.applicationContext

    init {
        AndroidPlatform.init(appContext)
        PlatformConfig.configure(
            versionName = BuildConfig.VERSION_NAME,
            defaultApiUrl = BuildConfig.DEFAULT_API_URL,
            sandosUpiVpa = BuildConfig.SANDOS_UPI_VPA,
            sandosUpiName = BuildConfig.SANDOS_UPI_NAME,
            debugBuild = BuildConfig.DEBUG,
            googleMapsApiKey = BuildConfig.GOOGLE_MAPS_API_KEY,
            fallbackEngine = MapsEngineKind.OPEN_STREET_MAP,
        )
    }

    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settings: SettingsRepository = DataStoreSettingsRepository(appContext)

    val tokenStore: TokenStore = EncryptedTokenStore(appContext)

    val connectivity: ConnectivityObserver = AndroidConnectivityObserver(appContext, appScope)

    private val _sessionExpired = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Emits when the backend rejects the refresh token; the UI should log out. */
    val sessionExpired: SharedFlow<Unit> = _sessionExpired.asSharedFlow()

    private val demoRepository: DemoRiderRepository by lazy {
        DemoRiderRepository(appScope, scenario = DemoScenario.CORRIDOR_BATCH)
    }

    private var remoteRepository: Pair<String, RemoteRiderRepository>? = null

    private val initialSettings: AppSettings = try {
        runBlocking { settings.settings.first() }
    } catch (_: Exception) {
        AppSettings()
    }

    val repository: StateFlow<RiderRepository> = settings.settings
        .map { BackendKey.of(it) }
        .distinctUntilChanged()
        .map { repositoryFor(it) }
        .stateIn(appScope, SharingStarted.Eagerly, repositoryFor(BackendKey.of(initialSettings)))

    init {
        OsrmRouteProvider.backendRoute = { request ->
            (repository.value.mapsRoute(request) as? RiderResult.Success)?.data
        }
    }

    val statementExporter: StatementExporter by lazy { MonthlyEarningsPdfGenerator(appContext) }

    fun newVoiceAnnouncer(): VoiceAnnouncer = RiderVoiceAnnouncer(appContext)

    private val _liveLocation = MutableStateFlow<GeoPoint?>(null)
    val liveLocation: StateFlow<GeoPoint?> = _liveLocation.asStateFlow()

    fun publishLocation(point: GeoPoint?) {
        if (point != null && MapGeoMath.isValidPoint(point)) {
            _liveLocation.value = point
        }
    }

    val offlineQueue: OfflineActionQueue = OfflineActionQueue(File(appContext.filesDir, "offline_actions.json"))

    val tracking: TrackingController = TrackingController { mode, activeOrderId ->
        try {
            RiderLocationService.apply(appContext, mode, activeOrderId)
        } catch (_: RuntimeException) {
            // Foreground-service start can be refused from background; tracking resumes on next change.
        }
    }

    private val fusedClient: FusedLocationProviderClient by lazy {
        LocationServices.getFusedLocationProviderClient(appContext)
    }

    init {
        offlineQueue.startAutoFlush(appScope, connectivity.isOnline) { action ->
            val repo = currentRepository()
            when (action.type) {
                QueuedActionType.PICKED_UP -> repo.pickup(action.orderId, action.toPickupRequest())
                QueuedActionType.ARRIVED -> repo.arrived(action.orderId, action.toArrivedRequest())
                QueuedActionType.DELIVERED -> repo.deliver(action.orderId, action.toDeliverRequest())
                QueuedActionType.UNREACHABLE_CLOSED -> {
                    val audit = action.unreachableAudit
                    if (audit == null) {
                        RiderResult.Failure(RiderError.Rejected("Missing unreachable audit"))
                    } else {
                        repo.closeUnreachable(action.orderId, audit)
                    }
                }
            }.toFlushOutcome()
        }
    }

    fun currentRepository(): RiderRepository = repository.value

    fun viewModelFactory(): ViewModelProvider.Factory = viewModelFactory {
        initializer {
            RiderViewModel(
                settings = settings,
                repositories = repository,
                tokenStore = tokenStore,
                offlineQueue = offlineQueue,
                connectivity = connectivity.isOnline,
                tracking = tracking,
                locationProvider = { lastKnownLocation() },
                voice = newVoiceAnnouncer(),
                statementExporter = statementExporter,
                locationUpdates = liveLocation,
            )
        }
    }

    suspend fun lastKnownLocation(): GeoPoint? {
        val fine = ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) return null
        return try {
            withTimeoutOrNull(LOCATION_TIMEOUT_MS) {
                @Suppress("MissingPermission")
                val location = fusedClient.lastLocation.await()
                location?.let { GeoPoint(it.latitude, it.longitude) }?.also { publishLocation(it) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    @Synchronized
    private fun repositoryFor(key: BackendKey): RiderRepository {
        if (key.demo) return demoRepository
        remoteRepository?.let { (url, repo) -> if (url == key.baseUrl) return repo }
        val repo = RemoteRiderRepository(
            baseUrl = key.baseUrl,
            tokenStore = tokenStore,
            onSessionExpired = { _sessionExpired.tryEmit(Unit) },
            debugLogging = BuildConfig.DEBUG,
        )
        remoteRepository?.second?.close()
        remoteRepository = key.baseUrl to repo
        return repo
    }

    private data class BackendKey(val demo: Boolean, val baseUrl: String) {
        companion object {
            fun of(s: AppSettings) = BackendKey(
                demo = s.demoMode,
                baseUrl = s.serverUrl.trim().ifBlank { BuildConfig.DEFAULT_API_URL },
            )
        }
    }

    private companion object {
        const val LOCATION_TIMEOUT_MS = 2_000L
    }
}
