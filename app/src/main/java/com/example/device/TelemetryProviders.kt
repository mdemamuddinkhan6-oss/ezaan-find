package com.example.device

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.BatteryManager
import android.os.Build
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlin.math.roundToInt

data class BatteryReading(
    val percent: Int,
    val charging: Boolean
)

data class PermissionSnapshot(
    val fineLocation: Boolean,
    val backgroundLocation: Boolean,
    val notifications: Boolean,
    val batteryExemption: Boolean,
    val dndAccess: Boolean,
    val fullScreenIntent: Boolean,
    val deviceAdminGranted: Boolean,
    val gpsEnabled: Boolean
)

data class LiveAlertState(
    val active: Boolean = false,
    val message: String = "",
    val source: String = "device"
)

data class LiveFixSnapshot(
    val hasFix: Boolean = false,
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val accuracy: Double = 0.0,
    val speedKmh: Double = 0.0,
    val bearing: Double = 0.0,
    val updatedAtMs: Long = 0L
)

data class SyncStatusSnapshot(
    val lastSentAtMs: Long = 0L,
    val lastAccuracyM: Double = 0.0,
    val lastError: String? = null
)

/**
 * Shared in-process state bus synchronizing EzaanTrackingService state with Compose UI & AlertActivity.
 */
object TrackingStateBus {
    private val _serviceRunning = MutableStateFlow(false)
    val serviceRunning: StateFlow<Boolean> = _serviceRunning.asStateFlow()

    private val _ringActive = MutableStateFlow(false)
    val ringActive: StateFlow<Boolean> = _ringActive.asStateFlow()

    private val _alertState = MutableStateFlow(LiveAlertState())
    val alertState: StateFlow<LiveAlertState> = _alertState.asStateFlow()

    private val _liveFix = MutableStateFlow(LiveFixSnapshot())
    val liveFix: StateFlow<LiveFixSnapshot> = _liveFix.asStateFlow()

    private val _syncStatus = MutableStateFlow(SyncStatusSnapshot())
    val syncStatus: StateFlow<SyncStatusSnapshot> = _syncStatus.asStateFlow()

    fun setServiceRunning(running: Boolean) {
        _serviceRunning.value = running
    }

    fun setRingActive(active: Boolean) {
        _ringActive.value = active
    }

    fun setAlertState(active: Boolean, message: String = "", source: String = "device") {
        _alertState.value = LiveAlertState(active = active, message = message, source = source)
    }

    fun updateLiveFix(fix: LiveFixSnapshot) {
        _liveFix.value = fix
    }

    fun markLocationSent(atMs: Long, accuracyM: Double) {
        _syncStatus.value = SyncStatusSnapshot(
            lastSentAtMs = atMs,
            lastAccuracyM = accuracyM,
            lastError = null
        )
    }

    fun setSyncError(message: String) {
        _syncStatus.value = _syncStatus.value.copy(lastError = message)
    }

    fun clearSyncError() {
        _syncStatus.value = _syncStatus.value.copy(lastError = null)
    }
}

object BatteryReader {
    fun read(context: Context): BatteryReading {
        val intent = context.applicationContext.registerReceiver(
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        )
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val percent = if (level >= 0 && scale > 0) {
            ((level.toFloat() / scale.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
        } else {
            100
        }
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        return BatteryReading(percent = percent, charging = charging)
    }
}

object PermissionChecker {
    fun snapshot(context: Context): PermissionSnapshot {
        val app = context.applicationContext
        val fine = ContextCompat.checkSelfPermission(
            app, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val background = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(
                app, Manifest.permission.ACCESS_BACKGROUND_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            fine
        }
        val notifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                app, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        val pm = app.getSystemService(PowerManager::class.java)
        val batteryExempt = pm?.isIgnoringBatteryOptimizations(app.packageName) ?: false
        val nm = app.getSystemService(NotificationManager::class.java)
        val dnd = nm?.isNotificationPolicyAccessGranted ?: false
        val fullScreen = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            nm?.canUseFullScreenIntent() ?: false
        } else {
            true
        }
        val adminActive = DeviceAdminHelper.isAdminActive(app)
        val gpsEnabled = LocationReader.isLocationServicesEnabled(app)
        return PermissionSnapshot(
            fineLocation = fine,
            backgroundLocation = background,
            notifications = notifications,
            batteryExemption = batteryExempt,
            dndAccess = dnd,
            fullScreenIntent = fullScreen,
            deviceAdminGranted = adminActive,
            gpsEnabled = gpsEnabled
        )
    }
}

object LocationReader {
    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun isLocationServicesEnabled(context: Context): Boolean {
        val lm = context.applicationContext.getSystemService(LocationManager::class.java) ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            lm.isLocationEnabled
        } else {
            try {
                lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                    lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
            } catch (_: Exception) {
                false
            }
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun getLastKnownLocation(context: Context): Location? {
        if (!hasLocationPermission(context)) return null
        val client = LocationServices.getFusedLocationProviderClient(context.applicationContext)
        return try {
            client.lastLocation.await()
        } catch (_: Exception) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun getCurrentLocation(context: Context): Location? {
        if (!hasLocationPermission(context) || !isLocationServicesEnabled(context)) return null
        val client = LocationServices.getFusedLocationProviderClient(context.applicationContext)
        return try {
            val fresh = client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null).await()
            fresh ?: client.lastLocation.await()
        } catch (_: Exception) {
            try {
                client.lastLocation.await()
            } catch (_: Exception) {
                null
            }
        }
    }

    /**
     * Frequent high-accuracy updates while moving (5s / 5m, fastest 2s),
     * balanced slower polling when stationary (30s / 10m).
     */
    @SuppressLint("MissingPermission")
    fun locationUpdates(
        context: Context,
        movingMode: Boolean = true
    ): Flow<Location> = callbackFlow {
        if (!hasLocationPermission(context)) {
            close()
            return@callbackFlow
        }
        val client = LocationServices.getFusedLocationProviderClient(context.applicationContext)
        val request = if (movingMode) {
            LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5_000L)
                .setMinUpdateIntervalMillis(2_000L)
                .setMinUpdateDistanceMeters(5f)
                .build()
        } else {
            LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 30_000L)
                .setMinUpdateIntervalMillis(15_000L)
                .setMinUpdateDistanceMeters(10f)
                .build()
        }

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.lastLocation?.let { trySend(it) }
            }
        }

        try {
            client.requestLocationUpdates(request, callback, Looper.getMainLooper())
        } catch (_: SecurityException) {
            close()
        }

        awaitClose {
            client.removeLocationUpdates(callback)
        }
    }
}

class RingAlarmPlayer(context: Context) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private var ringtone: Ringtone? = null
    private var playing: Boolean = false
    private var previousAlarmVolume: Int? = null

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        appContext.getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    fun start() {
        if (playing) return
        playing = true
        try {
            audioManager?.let { am ->
                previousAlarmVolume = am.getStreamVolume(AudioManager.STREAM_ALARM)
                val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
                am.setStreamVolume(AudioManager.STREAM_ALARM, maxVol, 0)
            }
        } catch (_: Exception) {
        }

        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ringtone = RingtoneManager.getRingtone(appContext, uri)?.apply {
                audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    isLooping = true
                }
                play()
            }
        } catch (_: Exception) {
        }

        try {
            val pattern = longArrayOf(0, 600, 250, 600, 600)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(pattern, 0)
            }
        } catch (_: Exception) {
        }
    }

    fun stop() {
        playing = false
        try { ringtone?.stop() } catch (_: Exception) {}
        ringtone = null
        try { vibrator?.cancel() } catch (_: Exception) {}
        try {
            val prev = previousAlarmVolume
            if (prev != null && audioManager != null) {
                audioManager.setStreamVolume(AudioManager.STREAM_ALARM, prev, 0)
            }
        } catch (_: Exception) {}
        previousAlarmVolume = null
    }
}

object DistanceFormatter {
    fun formatRelativeTime(timestampSeconds: Long?, nowSeconds: Long = System.currentTimeMillis() / 1000L): String {
        if (timestampSeconds == null || timestampSeconds <= 0L) return "प्रतीक्षा में"
        val diff = (nowSeconds - timestampSeconds).coerceAtLeast(0L)
        return when {
            diff < 5L -> "अभी"
            diff < 60L -> "$diff सेकंड पहले"
            diff < 3600L -> "${diff / 60L} मि. पहले"
            diff < 86400L -> "${diff / 3600L} घं. पहले"
            else -> "${diff / 86400L} दिन पहले"
        }
    }
}
