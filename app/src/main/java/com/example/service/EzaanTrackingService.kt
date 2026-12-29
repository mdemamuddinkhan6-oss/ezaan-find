package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.EzaanRepository
import com.example.data.RingCommand
import com.example.data.RingStatus
import com.example.device.BatteryReader
import com.example.device.LocationReader
import com.example.device.RingAlarmPlayer
import com.example.device.TrackingStateBus
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class EzaanTrackingService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var repository: EzaanRepository
    private lateinit var alarmPlayer: RingAlarmPlayer

    private var locationJob: Job? = null
    private var heartbeatJob: Job? = null
    private var ringListener: ListenerRegistration? = null
    private var lastLocation: Location? = null
    private var activeUid: String? = null

    override fun onCreate() {
        super.onCreate()
        val db = FirebaseFirestore.getInstance(getString(R.string.firestore_database_id))
        repository = EzaanRepository(db)
        alarmPlayer = RingAlarmPlayer(this)
        createNotificationChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE_STOP -> {
                serviceScope.launch {
                    val uid = activeUid ?: Firebase.auth.currentUser?.uid
                    if (uid != null) {
                        val bat = BatteryReader.read(this@EzaanTrackingService)
                        repository.publishTelemetry(
                            uid = uid,
                            consent = true,
                            sharing = false,
                            online = false,
                            battery = bat.percent,
                            charging = bat.charging,
                            lat = 0.0,
                            lng = 0.0,
                            accuracy = 0.0
                        )
                    }
                    stopSelf()
                }
                return START_NOT_STICKY
            }

            ACTION_STOP_RING -> {
                stopAlarmAndAcknowledge()
                return START_STICKY
            }

            else -> {
                val uid = Firebase.auth.currentUser?.uid
                if (uid.isNullOrBlank()) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                activeUid = uid
                val notification = buildOngoingNotification()
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        startForeground(
                            NOTIFICATION_ID_TRACKING,
                            notification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                        )
                    } else {
                        startForeground(NOTIFICATION_ID_TRACKING, notification)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Unable to enter foreground location service: ${e.message}")
                    stopSelf()
                    return START_NOT_STICKY
                }
                TrackingStateBus.setServiceRunning(true)
                startTelemetryLoops(uid)
                attachRingCommandListener(uid)
            }
        }
        return START_STICKY
    }

    private fun startTelemetryLoops(uid: String) {
        locationJob?.cancel()
        heartbeatJob?.cancel()

        locationJob = serviceScope.launch {
            if (LocationReader.hasLocationPermission(this@EzaanTrackingService)) {
                LocationReader.locationUpdates(this@EzaanTrackingService, intervalMs = 15_000L)
                    .collect { location ->
                        lastLocation = location
                        pushNow(uid, location)
                    }
            }
        }

        heartbeatJob = serviceScope.launch {
            while (isActive) {
                val loc = lastLocation ?: if (LocationReader.hasLocationPermission(this@EzaanTrackingService)) {
                    LocationReader.getCurrentLocation(this@EzaanTrackingService)
                } else null
                if (loc != null) lastLocation = loc
                pushNow(uid, loc)
                delay(20_000L)
            }
        }
    }

    private suspend fun pushNow(uid: String, location: Location?) {
        val bat = BatteryReader.read(this)
        val hasFix = location != null
        repository.publishTelemetry(
            uid = uid,
            consent = true,
            sharing = true,
            online = true,
            battery = bat.percent,
            charging = bat.charging,
            lat = if (hasFix) location!!.latitude else 0.0,
            lng = if (hasFix) location!!.longitude else 0.0,
            accuracy = if (hasFix) location!!.accuracy.toDouble() else 0.0
        )
    }

    private fun attachRingCommandListener(uid: String) {
        ringListener?.remove()
        val db = FirebaseFirestore.getInstance(getString(R.string.firestore_database_id))
        ringListener = db.collection("users").document(uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null || !snapshot.exists()) return@addSnapshotListener
                val cmd = RingCommand.fromValue(snapshot.getString("ringCommand"))
                when (cmd) {
                    RingCommand.RING -> {
                        TrackingStateBus.setRingActive(true)
                        alarmPlayer.start()
                        showRingNotification()
                        serviceScope.launch {
                            repository.setRingStatus(uid, RingStatus.RINGING)
                        }
                    }

                    RingCommand.STOP, RingCommand.NONE -> {
                        if (TrackingStateBus.ringActive.value) {
                            alarmPlayer.stop()
                            TrackingStateBus.setRingActive(false)
                            cancelRingNotification()
                            serviceScope.launch {
                                repository.setRingStatus(uid, RingStatus.STOPPED)
                            }
                        }
                    }
                }
            }
    }

    private fun stopAlarmAndAcknowledge() {
        alarmPlayer.stop()
        TrackingStateBus.setRingActive(false)
        cancelRingNotification()
        val uid = activeUid ?: Firebase.auth.currentUser?.uid ?: return
        serviceScope.launch {
            repository.acknowledgeAndStopRing(uid)
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_TRACKING,
                    "Live Location Sharing",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Ongoing notification while EZAAN Find shares your location."
                }
            )
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_RING,
                    "Family Ring Alarm",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Loud alarm when the admin rings this phone."
                }
            )
        }
    }

    private fun buildOngoingNotification(): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val pauseIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, EzaanTrackingService::class.java).apply { action = ACTION_PAUSE_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_TRACKING)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("EZAAN Find · लाइव लोकेशन चालू है")
            .setContentText("Sharing live location & battery. Tap Pause to stop.")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openAppIntent)
            .addAction(0, "Pause / रोकें", pauseIntent)
            .build()
    }

    private fun showRingNotification() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val openAppIntent = PendingIntent.getActivity(
            this,
            2,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopRingIntent = PendingIntent.getService(
            this,
            3,
            Intent(this, EzaanTrackingService::class.java).apply { action = ACTION_STOP_RING },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_RING)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("EZAAN Find Ring · फोन बज रहा है")
            .setContentText("Tap Stop to silence the alarm.")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .addAction(0, "Stop Ring / बंद करें", stopRingIntent)
            .build()
        nm.notify(NOTIFICATION_ID_RING, notif)
    }

    private fun cancelRingNotification() {
        getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID_RING)
    }

    override fun onDestroy() {
        TrackingStateBus.setServiceRunning(false)
        TrackingStateBus.setRingActive(false)
        ringListener?.remove()
        ringListener = null
        locationJob?.cancel()
        heartbeatJob?.cancel()
        alarmPlayer.stop()
        cancelRingNotification()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "EzaanService"
        const val CHANNEL_TRACKING = "ezaan_tracking_channel"
        const val CHANNEL_RING = "ezaan_ring_channel"
        const val NOTIFICATION_ID_TRACKING = 4101
        const val NOTIFICATION_ID_RING = 4102
        const val ACTION_START = "com.ezaan.find.START_TRACKING"
        const val ACTION_PAUSE_STOP = "com.ezaan.find.PAUSE_STOP"
        const val ACTION_STOP_RING = "com.ezaan.find.STOP_RING"

        fun start(context: Context) {
            val intent = Intent(context, EzaanTrackingService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun pauseAndStop(context: Context) {
            val intent = Intent(context, EzaanTrackingService::class.java).apply {
                action = ACTION_PAUSE_STOP
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {
                context.stopService(Intent(context, EzaanTrackingService::class.java))
            }
        }

        fun stopRing(context: Context) {
            val intent = Intent(context, EzaanTrackingService::class.java).apply {
                action = ACTION_STOP_RING
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {
            }
        }
    }
}
