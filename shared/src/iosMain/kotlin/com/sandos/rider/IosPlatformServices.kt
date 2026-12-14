@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.sandos.rider

import com.sandos.rider.audio.VoiceAnnouncer
import com.sandos.rider.audio.VoiceCue
import com.sandos.rider.audio.VoiceCueFormatter
import com.sandos.rider.data.api.AuthTokens
import com.sandos.rider.data.api.DemoRiderRepository
import com.sandos.rider.data.api.DemoScenario
import com.sandos.rider.data.api.GeoPoint
import com.sandos.rider.data.api.MonthlyStatement
import com.sandos.rider.data.api.RemoteRiderRepository
import com.sandos.rider.data.api.RiderError
import com.sandos.rider.data.api.RiderJson
import com.sandos.rider.data.api.RiderProfile
import com.sandos.rider.data.api.RiderRepository
import com.sandos.rider.data.api.RiderResult
import com.sandos.rider.data.auth.TokenStore
import com.sandos.rider.data.map.OsrmRouteProvider
import com.sandos.rider.data.net.ConnectivityObserver
import com.sandos.rider.data.offline.OfflineActionQueue
import com.sandos.rider.data.offline.QueuedActionType
import com.sandos.rider.data.offline.toArrivedRequest
import com.sandos.rider.data.offline.toDeliverRequest
import com.sandos.rider.data.offline.toFlushOutcome
import com.sandos.rider.data.offline.toPickupRequest
import com.sandos.rider.data.prefs.AppSettings
import com.sandos.rider.data.prefs.SettingsRepository
import com.sandos.rider.domain.MapGeoMath
import com.sandos.rider.i18n.Lang
import com.sandos.rider.location.TrackingController
import com.sandos.rider.location.TrackingMode
import com.sandos.rider.pdf.StatementExporter
import com.sandos.rider.pdf.StatementPdfContent
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import platform.AVFAudio.AVSpeechBoundary
import platform.AVFAudio.AVSpeechSynthesisVoice
import platform.AVFAudio.AVSpeechSynthesizer
import platform.AVFAudio.AVSpeechUtterance
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFAllocatorDefault
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.CoreLocation.CLAuthorizationStatus
import platform.CoreLocation.CLLocation
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.CLLocationManagerDelegateProtocol
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedAlways
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedWhenInUse
import platform.CoreLocation.kCLLocationAccuracyBest
import platform.CoreLocation.kCLLocationAccuracyHundredMeters
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDefaults
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.writeToFile
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData
import platform.SystemConfiguration.SCNetworkReachabilityCreateWithName
import platform.SystemConfiguration.SCNetworkReachabilityFlagsVar
import platform.SystemConfiguration.SCNetworkReachabilityGetFlags
import platform.SystemConfiguration.kSCNetworkReachabilityFlagsReachable
import platform.darwin.NSObject
import platform.posix.memcpy
import kotlin.concurrent.Volatile

/**
 * Apple Keychain-backed [TokenStore] under service `com.sandos.rider.auth` (generic passwords, this device only,
 * readable after first unlock). Matches the synchronous `commonMain` [TokenStore] contract.
 */
class KeychainTokenStore : TokenStore {
    private val service = "com.sandos.rider.auth"

    override fun tokens(): AuthTokens? {
        val raw = readItem(KEY_TOKENS) ?: return null
        return runCatching { RiderJson.decodeFromString(AuthTokens.serializer(), raw) }.getOrNull()
    }

    override fun saveTokens(tokens: AuthTokens) {
        writeItem(KEY_TOKENS, RiderJson.encodeToString(AuthTokens.serializer(), tokens))
    }

    override fun rider(): RiderProfile? {
        val raw = readItem(KEY_RIDER) ?: return null
        return runCatching { RiderJson.decodeFromString(RiderProfile.serializer(), raw) }.getOrNull()
    }

    override fun saveRider(rider: RiderProfile) {
        writeItem(KEY_RIDER, RiderJson.encodeToString(RiderProfile.serializer(), rider))
    }

    override fun isDemoSession(): Boolean =
        NSUserDefaults.standardUserDefaults.boolForKey(KEY_DEMO_SESSION)

    override fun setDemoSession(demo: Boolean) {
        NSUserDefaults.standardUserDefaults.setBool(demo, forKey = KEY_DEMO_SESSION)
    }

    override fun clear() {
        deleteItem(KEY_TOKENS)
        deleteItem(KEY_RIDER)
        NSUserDefaults.standardUserDefaults.removeObjectForKey(KEY_DEMO_SESSION)
    }

    private fun readItem(account: String): String? = withQuery(account) { query, _ ->
        CFDictionarySetValue(query, kSecReturnData, kCFBooleanTrue)
        CFDictionarySetValue(query, kSecMatchLimit, kSecMatchLimitOne)
        memScoped {
            val result = alloc<CFTypeRefVar>()
            if (SecItemCopyMatching(query, result.ptr) != errSecSuccess) return@memScoped null
            // CFBridgingRelease hands the +1 result to Kotlin/Native ARC; no manual CFRelease.
            val data = CFBridgingRelease(result.value) as? NSData ?: return@memScoped null
            data.toUtf8String()
        }
    }

    private fun writeItem(account: String, value: String) {
        deleteItem(account)
        val data = value.encodeToByteArray().toNSData()
        withQuery(account) { query, bridge ->
            CFDictionarySetValue(query, kSecValueData, bridge(data))
            CFDictionarySetValue(query, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
            SecItemAdd(query, null)
        }
    }

    private fun deleteItem(account: String) {
        withQuery(account) { query, _ -> SecItemDelete(query) }
    }

    /**
     * Builds a generic-password query for [account] and releases everything it retained afterwards:
     * the CF dictionary and each Foundation object bridged into it with `CFBridgingRetain`.
     */
    private inline fun <T> withQuery(
        account: String,
        block: (query: CFMutableDictionaryRef?, bridge: (Any) -> CFTypeRef?) -> T,
    ): T {
        val retained = ArrayList<CFTypeRef>(4)
        val bridge: (Any) -> CFTypeRef? = { value -> CFBridgingRetain(value)?.also { retained += it } }
        val query = CFDictionaryCreateMutable(
            kCFAllocatorDefault,
            0,
            kCFTypeDictionaryKeyCallBacks.ptr,
            kCFTypeDictionaryValueCallBacks.ptr,
        )
        try {
            CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
            CFDictionarySetValue(query, kSecAttrService, bridge(NSString.create(string = service)))
            CFDictionarySetValue(query, kSecAttrAccount, bridge(NSString.create(string = account)))
            return block(query, bridge)
        } finally {
            if (query != null) CFRelease(query)
            retained.forEach { CFRelease(it) }
        }
    }

    private companion object {
        const val KEY_TOKENS = "tokens_json"
        const val KEY_RIDER = "rider_json"
        const val KEY_DEMO_SESSION = "sandos_rider_demo_session"
    }
}

/** UTF-8 bytes → `NSData` (copied). */
internal fun ByteArray.toNSData(): NSData =
    if (isEmpty()) {
        NSData()
    } else {
        usePinned { pinned -> NSData.create(bytes = pinned.addressOf(0), length = size.toULong()) }
    }

/** `NSData` → UTF-8 string (copied). */
internal fun NSData.toUtf8String(): String {
    val size = length.toInt()
    val src = bytes ?: return ""
    if (size <= 0) return ""
    val out = ByteArray(size)
    out.usePinned { pinned -> memcpy(pinned.addressOf(0), src, length) }
    return out.decodeToString()
}

/**
 * `NSUserDefaults`-backed [SettingsRepository]: the same fields, keys and defaults as Android's DataStore
 * implementation. Validation (fuel rate, daily goal) stays in the view-model, as on Android.
 */
class UserDefaultsSettingsRepository(
    private val defaults: NSUserDefaults = NSUserDefaults.standardUserDefaults,
) : SettingsRepository {
    private val state = MutableStateFlow(read())
    private val writeLock = Mutex()

    override val settings: Flow<AppSettings> = state.asStateFlow()

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        writeLock.withLock {
            val next = transform(state.value)
            write(next)
            state.value = next
        }
    }

    private fun write(next: AppSettings) {
        defaults.setObject(next.lang.code, forKey = K_LANG)
        defaults.setBool(next.darkMode, forKey = K_DARK)
        defaults.setBool(next.demoMode, forKey = K_DEMO)
        defaults.setObject(next.serverUrl.trim(), forKey = K_SERVER)
        defaults.setBool(next.headingHomeEnabled, forKey = K_HEADING_HOME)
        defaults.setObject(next.homeAreaName.trim(), forKey = K_HOME_AREA)
        val homeLat = next.homeLat
        val homeLng = next.homeLng
        if (homeLat != null && homeLng != null) {
            defaults.setDouble(homeLat, forKey = K_HOME_LAT)
            defaults.setDouble(homeLng, forKey = K_HOME_LNG)
        } else {
            defaults.removeObjectForKey(K_HOME_LAT)
            defaults.removeObjectForKey(K_HOME_LNG)
        }
        defaults.setBool(next.rainGloveMode, forKey = K_RAIN)
        defaults.setBool(next.voiceCues, forKey = K_VOICE)
        defaults.setDouble(next.fuelRatePerKm, forKey = K_FUEL)
        defaults.setInteger(next.dailyGoalNet.toLong(), forKey = K_GOAL)
        defaults.setBool(next.autoSunlightMode, forKey = K_SUN)
        defaults.setBool(next.keepScreenOnActive, forKey = K_KEEP_ON)
        defaults.setBool(next.devRouteSimulator, forKey = K_DEV_SIM)
    }

    private fun has(key: String): Boolean = defaults.objectForKey(key) != null

    private fun bool(key: String, fallback: Boolean): Boolean = if (has(key)) defaults.boolForKey(key) else fallback

    private fun double(key: String): Double? = if (has(key)) defaults.doubleForKey(key) else null

    private fun read(): AppSettings {
        val d = AppSettings()
        return AppSettings(
            lang = if (defaults.stringForKey(K_LANG) == Lang.TA.code) Lang.TA else Lang.EN,
            darkMode = bool(K_DARK, d.darkMode),
            demoMode = bool(K_DEMO, d.demoMode),
            serverUrl = defaults.stringForKey(K_SERVER) ?: d.serverUrl,
            headingHomeEnabled = bool(K_HEADING_HOME, d.headingHomeEnabled),
            homeAreaName = defaults.stringForKey(K_HOME_AREA) ?: d.homeAreaName,
            homeLat = double(K_HOME_LAT),
            homeLng = double(K_HOME_LNG),
            rainGloveMode = bool(K_RAIN, d.rainGloveMode),
            voiceCues = bool(K_VOICE, d.voiceCues),
            fuelRatePerKm = double(K_FUEL) ?: d.fuelRatePerKm,
            dailyGoalNet = if (has(K_GOAL)) defaults.integerForKey(K_GOAL).toInt() else d.dailyGoalNet,
            autoSunlightMode = bool(K_SUN, d.autoSunlightMode),
            keepScreenOnActive = bool(K_KEEP_ON, d.keepScreenOnActive),
            devRouteSimulator = bool(K_DEV_SIM, d.devRouteSimulator),
        )
    }

    private companion object {
        const val K_LANG = "sandos_lang"
        const val K_DARK = "sandos_dark"
        const val K_DEMO = "sandos_demo_mode"
        const val K_SERVER = "sandos_server_url"
        const val K_HEADING_HOME = "sandos_heading_home"
        const val K_HOME_AREA = "sandos_home_area"
        const val K_HOME_LAT = "sandos_home_lat"
        const val K_HOME_LNG = "sandos_home_lng"
        const val K_RAIN = "sandos_rain_glove"
        const val K_VOICE = "sandos_voice_cues"
        const val K_FUEL = "sandos_fuel_rate"
        const val K_GOAL = "sandos_daily_goal_net"
        const val K_SUN = "sandos_auto_sunlight"
        const val K_KEEP_ON = "sandos_keep_screen_on"
        const val K_DEV_SIM = "sandos_dev_route_simulator"
    }
}

/** Real CoreLocation GPS tracker for iOS (`CLLocationManager`). */
class IosLocationTracker : NSObject(), CLLocationManagerDelegateProtocol {
    private val manager = CLLocationManager()
    private val _liveLocation = MutableStateFlow<GeoPoint?>(null)
    val liveLocation: StateFlow<GeoPoint?> = _liveLocation.asStateFlow()

    private val _hasLocationPermission = MutableStateFlow(false)
    val hasLocationPermission: StateFlow<Boolean> = _hasLocationPermission.asStateFlow()

    init {
        manager.delegate = this
        manager.desiredAccuracy = kCLLocationAccuracyBest
        refreshAuthStatus()
    }

    fun requestPermission() {
        manager.requestWhenInUseAuthorization()
    }

    fun applyMode(mode: TrackingMode) {
        when (mode) {
            TrackingMode.OFF -> manager.stopUpdatingLocation()
            TrackingMode.IDLE_ONLINE -> {
                manager.desiredAccuracy = kCLLocationAccuracyHundredMeters
                manager.distanceFilter = 30.0
                if (_hasLocationPermission.value) manager.startUpdatingLocation()
            }
            TrackingMode.ACTIVE_DELIVERY -> {
                manager.desiredAccuracy = kCLLocationAccuracyBest
                manager.distanceFilter = 10.0
                if (_hasLocationPermission.value) manager.startUpdatingLocation()
            }
        }
    }

    fun lastKnown(): GeoPoint? {
        val loc = manager.location ?: return _liveLocation.value
        val pt = loc.coordinate.useContents { GeoPoint(latitude, longitude) }
        return if (MapGeoMath.isValidPoint(pt)) {
            _liveLocation.value = pt
            pt
        } else {
            _liveLocation.value
        }
    }

    override fun locationManagerDidChangeAuthorization(manager: CLLocationManager) {
        refreshAuthStatus()
    }

    override fun locationManager(manager: CLLocationManager, didUpdateLocations: List<*>) {
        val latest = didUpdateLocations.lastOrNull() as? CLLocation ?: return
        val pt = latest.coordinate.useContents { GeoPoint(latitude, longitude) }
        if (MapGeoMath.isValidPoint(pt)) {
            _liveLocation.value = pt
        }
    }

    private fun refreshAuthStatus() {
        val status: CLAuthorizationStatus = manager.authorizationStatus
        val ok = status == kCLAuthorizationStatusAuthorizedWhenInUse ||
            status == kCLAuthorizationStatusAuthorizedAlways
        _hasLocationPermission.value = ok
        if (ok) manager.startUpdatingLocation()
    }
}

/** Real `AVSpeechSynthesizer` voice co-pilot for iOS (English + Tamil). */
class IosVoiceAnnouncer : VoiceAnnouncer {
    private val synth = AVSpeechSynthesizer()

    override fun announce(cue: VoiceCue, lang: Lang, amount: Int?, extra: String?) {
        val text = VoiceCueFormatter.text(cue, lang, amount, extra)
        if (text.isBlank()) return
        val utterance = AVSpeechUtterance.speechUtteranceWithString(text)
        utterance.voice = AVSpeechSynthesisVoice.voiceWithLanguage(if (lang == Lang.TA) "ta-IN" else "en-IN")
            ?: AVSpeechSynthesisVoice.voiceWithLanguage("en-US")
        synth.speakUtterance(utterance)
    }

    override fun shutdown() {
        synth.stopSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate)
    }
}

/** Reachability check for iOS connectivity state. */
class IosConnectivityObserver : ConnectivityObserver {
    private val _isOnline = MutableStateFlow(checkReachable())
    override val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    fun refresh() {
        _isOnline.value = checkReachable()
    }

    private fun checkReachable(): Boolean = memScoped {
        val reachability = SCNetworkReachabilityCreateWithName(null, "1.1.1.1") ?: return true
        val flags = alloc<SCNetworkReachabilityFlagsVar>()
        val ok = SCNetworkReachabilityGetFlags(reachability, flags.ptr)
        CFRelease(reachability)
        if (!ok) true else (flags.value and kSCNetworkReachabilityFlagsReachable) != 0u
    }
}

/** Exports monthly statement summary into a temporary file on iOS and returns its `file://` URI for share sheet. */
class IosStatementExporter : StatementExporter {
    override suspend fun export(statement: MonthlyStatement, lang: Lang): Result<String> {
        val problems = StatementPdfContent.validate(statement)
        if (problems.isNotEmpty()) {
            return Result.failure(IllegalArgumentException(problems.joinToString("; ")))
        }
        val rows = StatementPdfContent.rows(statement, lang)
        val body = buildString {
            appendLine("Sandos Rider — Monthly Statement (${statement.monthLabel})")
            appendLine()
            rows.forEach { r -> appendLine("${r.label}: ${r.value}") }
        }
        val dir = "${NSTemporaryDirectory()}statements"
        NSFileManager.defaultManager.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
        val filePath = "$dir/${StatementPdfContent.fileName(statement).replace(".pdf", ".txt")}"
        NSString.create(string = body).writeToFile(filePath, atomically = true, encoding = NSUTF8StringEncoding, error = null)
        return Result.success(NSURL.fileURLWithPath(filePath).absoluteString ?: filePath)
    }
}

/** Process-wide iOS dependency container matching `AppContainer` on Android. */
class IosAppContainer {
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings: SettingsRepository = UserDefaultsSettingsRepository()
    val tokenStore: TokenStore = KeychainTokenStore()
    val connectivity = IosConnectivityObserver()
    val locationTracker = IosLocationTracker()
    val statementExporter: StatementExporter = IosStatementExporter()

    private val _sessionExpired = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val sessionExpired: SharedFlow<Unit> = _sessionExpired.asSharedFlow()

    private val demoRepository by lazy {
        DemoRiderRepository(appScope, scenario = DemoScenario.CORRIDOR_BATCH)
    }

    @Volatile
    private var remoteRepository: Pair<String, RemoteRiderRepository>? = null

    val repository: StateFlow<RiderRepository> = settings.settings
        .map { it.demoMode to (it.serverUrl.trim().ifBlank { PlatformConfig.defaultApiUrl }) }
        .distinctUntilChanged()
        .map { (demo, url) ->
            if (demo) {
                demoRepository
            } else {
                val existing = remoteRepository
                if (existing != null && existing.first == url) {
                    existing.second
                } else {
                    val created = RemoteRiderRepository(
                        baseUrl = url,
                        tokenStore = tokenStore,
                        onSessionExpired = { _sessionExpired.tryEmit(Unit) },
                        debugLogging = PlatformConfig.debugBuild,
                    )
                    existing?.second?.close()
                    remoteRepository = url to created
                    created
                }
            }
        }
        .stateIn(appScope, SharingStarted.Eagerly, demoRepository)

    val offlineQueue: OfflineActionQueue by lazy {
        val docs = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true).firstOrNull() as? String
            ?: NSTemporaryDirectory().trimEnd('/')
        OfflineActionQueue("$docs/sandos_offline_actions.json")
    }

    val tracking: TrackingController = TrackingController { mode, _ ->
        locationTracker.applyMode(mode)
    }

    init {
        OsrmRouteProvider.backendRoute = { req ->
            (repository.value.mapsRoute(req) as? RiderResult.Success)?.data
        }
        offlineQueue.startAutoFlush(appScope, connectivity.isOnline) { action ->
            val repo = repository.value
            when (action.type) {
                QueuedActionType.PICKED_UP -> repo.pickup(action.orderId, action.toPickupRequest())
                QueuedActionType.ARRIVED -> repo.arrived(action.orderId, action.toArrivedRequest())
                QueuedActionType.DELIVERED -> repo.deliver(action.orderId, action.toDeliverRequest())
                QueuedActionType.UNREACHABLE_CLOSED -> {
                    val audit = action.unreachableAudit
                    if (audit == null) RiderResult.Failure(RiderError.Rejected("Missing unreachable audit"))
                    else repo.closeUnreachable(action.orderId, audit)
                }
            }.toFlushOutcome()
        }
    }

    fun newVoiceAnnouncer(): VoiceAnnouncer = IosVoiceAnnouncer()
}
