package com.sandos.rider.location

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.BatteryManager
import android.os.Build
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.sandos.rider.R
import com.sandos.rider.SandosRiderApp
import com.sandos.rider.data.api.GeoPoint
import com.sandos.rider.data.api.LocationPing
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.RiderStrings
import com.sandos.rider.i18n.S
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Foreground service (type `location`) that streams the rider's position to the backend while
 * the rider is on duty.
 *
 * Permission model (Android 10–15): the service is only ever started from the visible app (duty
 * toggle, accepting an order), so a foreground-started location service works with the
 * "While using the app" grant ([hasFineLocation]). [hasBackgroundLocation] ("All the time") is an
 * optional upgrade requested from the Profile screen with the rationale [S.BACKGROUND_RATIONALE];
 * it only improves resilience when the system restarts tracking with the screen off.
 * [hasNotificationPermission] (Android 13+) only controls whether the ongoing notification is
 * visible in the shade; tracking works either way.
 *
 * Sampling follows [AdaptiveLocationPolicy]; pings are throttled with
 * [AdaptiveLocationPolicy.shouldSend]. Telemetry is best effort: failed pings are not queued.
 */
class RiderLocationService : LifecycleService() {

    private lateinit var fused: FusedLocationProviderClient

    private var mode: TrackingMode = TrackingMode.OFF
    private var orderId: String? = null
    private var lang: Lang = Lang.EN
    private var activePolicy: LocationPolicy? = null
    private var callback: LocationCallback? = null
    private var inForeground = false

    private var lastSentAtMs: Long? = null
    private var lastLat: Double? = null
    private var lastLng: Double? = null

    override fun onCreate() {
        super.onCreate()
        fused = LocationServices.getFusedLocationProviderClient(this)
        ensureChannel()
        val settings = runCatching { (application as SandosRiderApp).container.settings }.getOrNull()
        if (settings != null) {
            lifecycleScope.launch {
                settings.settings
                    .map { it.lang }
                    .distinctUntilChanged()
                    .catch { /* keep the current language */ }
                    .collect { newLang ->
                        if (newLang != lang) {
                            lang = newLang
                            if (inForeground) refreshNotification()
                        }
                    }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)

        val requestedMode = intent?.getStringExtra(EXTRA_MODE)
            ?.let { name -> TrackingMode.entries.firstOrNull { it.name == name } }
            ?: TrackingMode.OFF
        if (requestedMode == TrackingMode.OFF) {
            stopTracking()
            return START_NOT_STICKY
        }

        val newOrderId = intent?.getStringExtra(EXTRA_ORDER_ID)
        val modeChanged = requestedMode != mode || newOrderId != orderId
        mode = requestedMode
        orderId = newOrderId

        // startForeground must be honoured promptly after startForegroundService, even if we
        // are about to stop again because the permission was revoked meanwhile.
        if (!startInForeground()) return START_NOT_STICKY
        if (!hasFineLocation(this)) {
            stopTracking()
            return START_NOT_STICKY
        }

        if (modeChanged) {
            // First fix in a new mode is sent immediately.
            lastSentAtMs = null
            requestUpdates(AdaptiveLocationPolicy.policyFor(mode, batteryPct()))
        }
        // The app re-applies tracking when it is opened; a system restart without the app
        // visible could not legally start a location foreground service anyway.
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        removeUpdates()
        inForeground = false
        super.onDestroy()
    }

    // ------------------------------------------------------------------ foreground + notification

    private fun startInForeground(): Boolean = try {
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification(),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0,
        )
        inForeground = true
        true
    } catch (e: SecurityException) {
        Log.w(TAG, "Location permission missing for foreground service", e)
        stopTracking()
        false
    } catch (e: IllegalStateException) {
        // ForegroundServiceStartNotAllowedException (API 31+) extends IllegalStateException.
        Log.w(TAG, "Foreground start not allowed right now", e)
        stopTracking()
        false
    }

    private fun ensureChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.location_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val title = RiderStrings.get(
            lang,
            if (mode == TrackingMode.ACTIVE_DELIVERY) S.NOTIF_TRACKING_ACTIVE else S.NOTIF_TRACKING_IDLE,
        )
        val contentIntent = packageManager.getLaunchIntentForPackage(packageName)?.let { launch ->
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            PendingIntent.getActivity(
                this,
                0,
                launch,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setColor(EMBER)
            .setContentTitle(title)
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    @SuppressLint("MissingPermission")
    private fun refreshNotification() {
        if (!hasNotificationPermission(this)) return
        try {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, buildNotification())
        } catch (e: SecurityException) {
            Log.w(TAG, "Cannot refresh tracking notification", e)
        }
    }

    // ------------------------------------------------------------------ location updates

    @SuppressLint("MissingPermission")
    private fun requestUpdates(policy: LocationPolicy?) {
        removeUpdates()
        activePolicy = policy
        if (policy == null) return
        if (!hasFineLocation(this)) {
            stopTracking()
            return
        }
        val priority = when (policy.accuracy) {
            LocationAccuracy.HIGH -> Priority.PRIORITY_HIGH_ACCURACY
            LocationAccuracy.BALANCED -> Priority.PRIORITY_BALANCED_POWER_ACCURACY
        }
        val request = LocationRequest.Builder(priority, policy.intervalMs)
            .setMinUpdateDistanceMeters(policy.minDistanceMeters)
            .setMaxUpdateDelayMillis(policy.maxUpdateDelayMs)
            .build()
        val cb = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.lastLocation?.let { onLocation(it) }
            }
        }
        callback = cb
        try {
            fused.requestLocationUpdates(request, cb, Looper.getMainLooper())
                .addOnFailureListener { e -> Log.w(TAG, "Location updates request failed", e) }
        } catch (e: SecurityException) {
            Log.w(TAG, "Location permission revoked", e)
            callback = null
            stopTracking()
        }
    }

    private fun removeUpdates() {
        val cb = callback ?: return
        callback = null
        if (::fused.isInitialized) fused.removeLocationUpdates(cb)
    }

    private fun onLocation(location: Location) {
        // A dev route simulation is broadcasting its own position: real fixes must not interleave.
        if (SimulatedGpsGate.active) return
        runCatching {
            (application as SandosRiderApp).container.publishLocation(GeoPoint(location.latitude, location.longitude))
        }
        val battery = batteryPct()
        val policy = AdaptiveLocationPolicy.policyFor(mode, battery) ?: return
        if (policy != activePolicy) {
            // Battery crossed a threshold: re-arm the provider with the new cadence.
            requestUpdates(policy)
        }
        val now = System.currentTimeMillis()
        val send = AdaptiveLocationPolicy.shouldSend(
            lastSentAtMs, lastLat, lastLng, now, location.latitude, location.longitude, policy,
        )
        if (!send) return
        lastSentAtMs = now
        lastLat = location.latitude
        lastLng = location.longitude

        val ping = LocationPing(
            lat = location.latitude,
            lng = location.longitude,
            bearing = if (location.hasBearing()) location.bearing else 0f,
            speed = if (location.hasSpeed()) location.speed else 0f,
            accuracy = if (location.hasAccuracy()) location.accuracy else 0f,
            batteryPct = battery,
            orderId = if (mode == TrackingMode.ACTIVE_DELIVERY) orderId else null,
            atEpochMs = if (location.time > 0) location.time else now,
        )
        lifecycleScope.launch {
            try {
                (application as SandosRiderApp).container.currentRepository().sendLocation(ping)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Best-effort telemetry: the next fix supersedes this one.
            }
        }
    }

    private fun batteryPct(): Int {
        val manager = getSystemService(BatteryManager::class.java) ?: return -1
        val pct = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return if (pct in 0..100) pct else -1
    }

    private fun stopTracking() {
        removeUpdates()
        activePolicy = null
        mode = TrackingMode.OFF
        if (inForeground) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            inForeground = false
        }
        stopSelf()
    }

    companion object {
        private const val TAG = "RiderLocationService"
        const val CHANNEL_ID = "rider_tracking"
        const val NOTIFICATION_ID = 4107
        const val EXTRA_MODE = "com.sandos.rider.extra.TRACKING_MODE"
        const val EXTRA_ORDER_ID = "com.sandos.rider.extra.ACTIVE_ORDER_ID"
        private val EMBER: Int = 0xFFE8501A.toInt()

        /**
         * Applies [mode]: OFF stops the service; any other mode (re)starts it in the foreground,
         * provided fine location is granted. Call while the app is visible.
         */
        fun apply(context: Context, mode: TrackingMode, activeOrderId: String?) {
            val intent = Intent(context, RiderLocationService::class.java)
            if (mode == TrackingMode.OFF) {
                context.stopService(intent)
                return
            }
            if (!hasFineLocation(context)) {
                Log.i(TAG, "Tracking $mode requested without location permission; not starting")
                return
            }
            intent.putExtra(EXTRA_MODE, mode.name)
            if (activeOrderId != null) intent.putExtra(EXTRA_ORDER_ID, activeOrderId)
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: IllegalStateException) {
                // App not in the foreground (Android 12+ restriction); the UI re-applies on resume.
                Log.w(TAG, "Could not start tracking service", e)
            } catch (e: SecurityException) {
                Log.w(TAG, "Could not start tracking service", e)
            }
        }

        /** ACCESS_FINE_LOCATION granted ("While using the app" or better). */
        fun hasFineLocation(context: Context): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED

        /**
         * "All the time" location. Below Android 10 this is implied by fine location. Optional:
         * requested from Profile with [S.BACKGROUND_RATIONALE].
         */
        fun hasBackgroundLocation(context: Context): Boolean =
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                hasFineLocation(context)
            } else {
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) ==
                    PackageManager.PERMISSION_GRANTED
            }

        /** POST_NOTIFICATIONS granted (always true below Android 13). */
        fun hasNotificationPermission(context: Context): Boolean =
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                true
            } else {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            }
    }
}
