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
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.AlertActivity
import com.example.MainActivity
import com.example.R
import com.example.data.AlertCommand
import com.example.data.AlertStatus
import com.example.data.EzaanRepository
import com.example.data.LockCommand
import com.example.data.LockStatus
import com.example.data.RingCommand
import com.example.data.RingStatus
import com.example.data.WipeCommand
import com.example.data.WipeStatus
import com.example.device.BatteryReader
import com.example.device.DeviceAdminHelper
import com.example.device.DevicePrefs
import com.example.device.LiveFixSnapshot
import com.example.device.LocationReader
import com.example.device.RingAlarmPlayer
import com.example.device.TrackingStateBus
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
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
    private lateinit var db: FirebaseFirestore
    private lateinit var repository: EzaanRepository
    private lateinit var alarmPlayer: RingAlarmPlayer
    private lateinit var deviceId: String

    private var locationJob: Job? = null
    private var heartbeatJob: Job? = null
    private var legacyUserListener: ListenerRegistration? = null
    private var deviceDocListener: ListenerRegistration? = null

    private var lastLocation: Location? = null
    private var movingMode: Boolean = true
    private var stationarySinceMs: Long = 0L
    private var activeUid: String? = null

    private var activeRingOnDeviceOnly: Boolean = false
    private var activeAlertOnDeviceOnly: Boolean = false
    private var lastProcessedLockKey: String? = null
    private var lastProcessedWipeKey: String? = null

    override fun onCreate() {
        super.onCreate()
        db = FirebaseFirestore.getInstance(getString(R.string.firestore_database_id))
        repository = EzaanRepository(db)
        alarmPlayer = RingAlarmPlayer(this)
        deviceId = DevicePrefs.getDeviceId(this)
        createNotificationChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE_STOP -> {
                DevicePrefs.setSharingEnabled(this, false)
                serviceScope.launch {
                    val uid = activeUid ?: Firebase.auth.currentUser?.uid ?: DevicePrefs.getActiveUid(this@EzaanTrackingService)
                    if (!uid.isNullOrBlank()) {
                        val bat = BatteryReader.read(this@EzaanTrackingService)
                        val res = repository.publishTelemetry(
                            uid = uid,
                            deviceId = deviceId,
                            consent = DevicePrefs.isConsentGiven(this@EzaanTrackingService),
                            sharing = false,
                            online = false,
                            battery = bat.percent,
                            charging = bat.charging,
                            lat = 0.0,
                            lng = 0.0,
                            accuracy = 0.0,
                            speedMs = 0.0,
                            speedKmh = 0.0,
                            bearing = 0.0,
                            deviceAdminGranted = DeviceAdminHelper.isAdminActive(this@EzaanTrackingService),
                            alertConsent = DevicePrefs.isAlertConsent(this@EzaanTrackingService),
                            ringConsent = DevicePrefs.isRingConsent(this@EzaanTrackingService),
                            hasFix = false,
                            hasNewLocation = true
                        )
                        if (res.isFailure) {
                            TrackingStateBus.setSyncError("रोकने का अपडेट नहीं गया: ${res.exceptionOrNull()?.localizedMessage ?: "नेटवर्क त्रुटि"}")
                        }
                    }
                    stopSelf()
                }
                return START_NOT_STICKY
            }

            ACTION_STOP_RING -> {
                stopRingAndAcknowledge()
                return START_STICKY
            }

            ACTION_STOP_ALERT -> {
                stopAlertAndAcknowledge()
                return START_STICKY
            }

            else -> {
                val uid = Firebase.auth.currentUser?.uid ?: DevicePrefs.getActiveUid(this)
                if (uid.isNullOrBlank()) {
                    TrackingStateBus.setSyncError("पहले लॉगिन करें।")
                    stopSelf()
                    return START_NOT_STICKY
                }
                if (!LocationReader.hasLocationPermission(this)) {
                    TrackingStateBus.setSyncError("लोकेशन अनुमति नहीं है — सुरक्षा टैब से अनुमति दें।")
                    stopSelf()
                    return START_NOT_STICKY
                }
                activeUid = uid
                DevicePrefs.setActiveUid(this, uid)
                DevicePrefs.setConsentGiven(this, true)
                DevicePrefs.setSharingEnabled(this, true)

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
                    val msg = "बैकग्राउंड लोकेशन सर्विस शुरू नहीं हुई: ${e.localizedMessage ?: "अनुमति जांचें"}"
                    Log.w(TAG, msg)
                    TrackingStateBus.setSyncError(msg)
                    stopSelf()
                    return START_NOT_STICKY
                }

                TrackingStateBus.setServiceRunning(true)
                if (!LocationReader.isLocationServicesEnabled(this)) {
                    TrackingStateBus.setSyncError("फ़ोन का GPS / Location बंद है — कृपया चालू करें।")
                } else {
                    TrackingStateBus.clearSyncError()
                }

                serviceScope.launch {
                    val bat = BatteryReader.read(this@EzaanTrackingService)
                    val regRes = repository.ensureDeviceRegistered(
                        uid = uid,
                        deviceId = deviceId,
                        battery = bat.percent,
                        charging = bat.charging,
                        consent = true,
                        sharing = true,
                        deviceAdminGranted = DeviceAdminHelper.isAdminActive(this@EzaanTrackingService),
                        alertConsent = DevicePrefs.isAlertConsent(this@EzaanTrackingService),
                        ringConsent = DevicePrefs.isRingConsent(this@EzaanTrackingService)
                    )
                    if (regRes.isFailure) {
                        TrackingStateBus.setSyncError("डिवाइस रजिस्टर नहीं हुआ: ${regRes.exceptionOrNull()?.localizedMessage ?: "Firestore त्रुटि"}")
                    }
                    // Immediately push last-known location, then request a fresh high-accuracy fix
                    val initialLast = LocationReader.getLastKnownLocation(this@EzaanTrackingService)
                    if (initialLast != null) {
                        lastLocation = initialLast
                        pushNow(uid, initialLast, hasNewLocation = true)
                    }
                    val fresh = LocationReader.getCurrentLocation(this@EzaanTrackingService)
                    if (fresh != null) {
                        lastLocation = fresh
                        pushNow(uid, fresh, hasNewLocation = true)
                    }
                }
                startAdaptiveLocationLoop(uid, isMoving = true)
                startHeartbeatLoop(uid)
                attachCommandListeners(uid)
            }
        }
        return START_STICKY
    }

    private fun startAdaptiveLocationLoop(uid: String, isMoving: Boolean) {
        movingMode = isMoving
        locationJob?.cancel()
        locationJob = serviceScope.launch {
            if (!LocationReader.hasLocationPermission(this@EzaanTrackingService)) {
                TrackingStateBus.setSyncError("लोकेशन अनुमति हटा दी गई है।")
                return@launch
            }
            LocationReader.locationUpdates(this@EzaanTrackingService, movingMode = isMoving)
                .collect { location ->
                    val prev = lastLocation
                    val speedMs = if (location.hasSpeed()) location.speed.toDouble().coerceIn(0.0, 300.0) else 0.0
                    val speedKmh = (speedMs * 3.6).coerceIn(0.0, 1080.0)
                    val movedMeters = prev?.distanceTo(location) ?: 999f
                    lastLocation = location
                    pushNow(uid, location, hasNewLocation = true)

                    val now = System.currentTimeMillis()
                    if (speedKmh >= 3.0 || movedMeters >= 10f) {
                        stationarySinceMs = 0L
                        if (!movingMode) startAdaptiveLocationLoop(uid, isMoving = true)
                    } else {
                        if (stationarySinceMs == 0L) stationarySinceMs = now
                        if (movingMode && now - stationarySinceMs > 45_000L) {
                            startAdaptiveLocationLoop(uid, isMoving = false)
                        }
                    }
                }
        }
    }

    private fun startHeartbeatLoop(uid: String) {
        heartbeatJob?.cancel()
        heartbeatJob = serviceScope.launch {
            while (isActive) {
                if (!LocationReader.hasLocationPermission(this@EzaanTrackingService)) {
                    TrackingStateBus.setSyncError("लोकेशन अनुमति नहीं है — सुरक्षा टैब से दें।")
                } else if (!LocationReader.isLocationServicesEnabled(this@EzaanTrackingService)) {
                    TrackingStateBus.setSyncError("फ़ोन का GPS / Location बंद है — कृपया चालू करें।")
                }
                val loc = lastLocation ?: LocationReader.getCurrentLocation(this@EzaanTrackingService)
                val isFresh = lastLocation == null && loc != null
                if (loc != null) lastLocation = loc
                pushNow(uid, loc, hasNewLocation = isFresh)
                delay(20_000L)
            }
        }
    }

    private suspend fun pushNow(uid: String, location: Location?, hasNewLocation: Boolean) {
        val bat = BatteryReader.read(this)
        val hasFix = location != null && (location.latitude != 0.0 || location.longitude != 0.0)
        val lat = if (hasFix) location!!.latitude else 0.0
        val lng = if (hasFix) location!!.longitude else 0.0
        val acc = if (hasFix) location!!.accuracy.toDouble() else 0.0
        val speedMs = if (hasFix && location!!.hasSpeed()) location.speed.toDouble().coerceIn(0.0, 300.0) else 0.0
        val speedKmh = (speedMs * 3.6).coerceIn(0.0, 1080.0)
        val bearing = if (hasFix && location!!.hasBearing()) ((location.bearing.toDouble() % 360.0) + 360.0) % 360.0 else 0.0

        if (hasFix) {
            TrackingStateBus.updateLiveFix(
                LiveFixSnapshot(
                    hasFix = true,
                    latitude = lat,
                    longitude = lng,
                    accuracy = acc,
                    speedKmh = speedKmh,
                    bearing = bearing,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
        }

        val res = repository.publishTelemetry(
            uid = uid,
            deviceId = deviceId,
            consent = DevicePrefs.isConsentGiven(this),
            sharing = DevicePrefs.isSharingEnabled(this),
            online = true,
            battery = bat.percent,
            charging = bat.charging,
            lat = lat,
            lng = lng,
            accuracy = acc,
            speedMs = speedMs,
            speedKmh = speedKmh,
            bearing = bearing,
            deviceAdminGranted = DeviceAdminHelper.isAdminActive(this),
            alertConsent = DevicePrefs.isAlertConsent(this),
            ringConsent = DevicePrefs.isRingConsent(this),
            hasFix = hasFix,
            hasNewLocation = hasNewLocation
        )

        if (res.isSuccess) {
            if (hasFix && LocationReader.isLocationServicesEnabled(this)) {
                TrackingStateBus.markLocationSent(System.currentTimeMillis(), acc)
            }
        } else {
            val err = res.exceptionOrNull()?.localizedMessage ?: "Firestore में सेव नहीं हुआ"
            Log.w(TAG, "Telemetry write failed: $err")
            TrackingStateBus.setSyncError("लोकेशन सेव फेल: $err")
        }
    }

    private fun attachCommandListeners(uid: String) {
        legacyUserListener?.remove()
        deviceDocListener?.remove()

        legacyUserListener = db.collection("users").document(uid)
            .addSnapshotListener { snap, error ->
                if (error != null) {
                    TrackingStateBus.setSyncError("कमांड लिसनर त्रुटि: ${error.localizedMessage}")
                    return@addSnapshotListener
                }
                if (snap == null || !snap.exists()) return@addSnapshotListener
                handleCommands(uid, snap, onDeviceOnly = false)
            }

        deviceDocListener = db.collection("users").document(uid)
            .collection("devices").document(deviceId)
            .addSnapshotListener { snap, error ->
                if (error != null) {
                    TrackingStateBus.setSyncError("डिवाइस लिसनर त्रुटि: ${error.localizedMessage}")
                    return@addSnapshotListener
                }
                if (snap == null || !snap.exists()) return@addSnapshotListener
                handleCommands(uid, snap, onDeviceOnly = true)
            }
    }

    private fun handleCommands(uid: String, snap: DocumentSnapshot, onDeviceOnly: Boolean) {
        val ringCmd = RingCommand.fromValue(snap.getString("ringCommand"))
        when (ringCmd) {
            RingCommand.RING -> {
                if (!DevicePrefs.isRingConsent(this)) {
                    serviceScope.launch {
                        repository.updateCommandStatusOnBoth(
                            uid, deviceId, onDeviceOnly,
                            mapOf(
                                "ringCommand" to RingCommand.NONE.value,
                                "ringStatus" to RingStatus.FAILED.value,
                                "ringStatusReason" to "Ring permission band hai"
                            )
                        )
                    }
                } else if (!TrackingStateBus.ringActive.value) {
                    activeRingOnDeviceOnly = onDeviceOnly
                    TrackingStateBus.setRingActive(true)
                    alarmPlayer.start()
                    showRingNotification()
                    serviceScope.launch {
                        repository.updateCommandStatusOnBoth(
                            uid, deviceId, onDeviceOnly,
                            mapOf(
                                "ringStatus" to RingStatus.RINGING.value,
                                "ringStatusReason" to "Phone baj raha hai"
                            )
                        )
                    }
                }
            }
            RingCommand.STOP -> {
                if (TrackingStateBus.ringActive.value) stopRingAndAcknowledge()
            }
            RingCommand.NONE -> Unit
        }

        val alertCmd = AlertCommand.fromValue(snap.getString("alertCommand"))
        val alertMsg = snap.getString("alertMessage").orEmpty().trim().ifBlank { "ज़रूरी अलर्ट!" }
        when (alertCmd) {
            AlertCommand.ALERT -> {
                if (!DevicePrefs.isAlertConsent(this)) {
                    serviceScope.launch {
                        repository.updateCommandStatusOnBoth(
                            uid, deviceId, onDeviceOnly,
                            mapOf(
                                "alertCommand" to AlertCommand.NONE.value,
                                "alertStatus" to AlertStatus.FAILED.value,
                                "alertStatusReason" to "Alert permission band hai"
                            )
                        )
                    }
                } else if (!TrackingStateBus.alertState.value.active) {
                    activeAlertOnDeviceOnly = onDeviceOnly
                    TrackingStateBus.setAlertState(true, alertMsg, if (onDeviceOnly) "device" else "user")
                    alarmPlayer.start()
                    showAlertFullScreenNotification(alertMsg)
                    serviceScope.launch {
                        repository.updateCommandStatusOnBoth(
                            uid, deviceId, onDeviceOnly,
                            mapOf(
                                "alertStatus" to AlertStatus.SHOWING.value,
                                "alertStatusReason" to "Alert dikh raha hai"
                            )
                        )
                    }
                }
            }
            AlertCommand.STOP -> {
                if (TrackingStateBus.alertState.value.active) stopAlertAndAcknowledge()
            }
            AlertCommand.NONE -> Unit
        }

        val lockCmd = LockCommand.fromValue(snap.getString("lockCommand"))
        if (lockCmd == LockCommand.LOCK) {
            val reqKey = "${onDeviceOnly}_${snap.getTimestamp("lockRequestedAt")?.seconds ?: 0L}"
            if (lastProcessedLockKey != reqKey) {
                lastProcessedLockKey = reqKey
                val lockResult = DeviceAdminHelper.lockNow(this)
                serviceScope.launch {
                    if (lockResult.isSuccess) {
                        repository.updateCommandStatusOnBoth(
                            uid, deviceId, onDeviceOnly,
                            mapOf(
                                "lockCommand" to LockCommand.NONE.value,
                                "lockStatus" to LockStatus.DONE.value,
                                "lockStatusReason" to "Phone lock ho gaya"
                            )
                        )
                    } else {
                        val reason = lockResult.exceptionOrNull()?.message
                            ?: "Device Admin permission nahi hai"
                        showSimpleNotice("Lock नहीं हुआ", reason)
                        repository.updateCommandStatusOnBoth(
                            uid, deviceId, onDeviceOnly,
                            mapOf(
                                "lockCommand" to LockCommand.NONE.value,
                                "lockStatus" to LockStatus.FAILED.value,
                                "lockStatusReason" to reason.take(180)
                            )
                        )
                    }
                }
            }
        }

        if (onDeviceOnly) {
            val wipeCmd = WipeCommand.fromValue(snap.getString("wipeCommand"))
            if (wipeCmd == WipeCommand.WIPE) {
                val reqKey = "wipe_${snap.getTimestamp("wipeRequestedAt")?.seconds ?: 0L}"
                if (lastProcessedWipeKey != reqKey) {
                    lastProcessedWipeKey = reqKey
                    if (!DeviceAdminHelper.isAdminActive(this)) {
                        val reason = "Device Admin permission nahi hai — Google Find My Device use karein"
                        showFindMyDeviceGuideNotification(reason)
                        serviceScope.launch {
                            repository.updateCommandStatusOnBoth(
                                uid, deviceId, onDeviceOnly = true,
                                fields = mapOf(
                                    "wipeCommand" to WipeCommand.NONE.value,
                                    "wipeStatus" to WipeStatus.FAILED.value,
                                    "wipeStatusReason" to reason
                                )
                            )
                        }
                    } else {
                        serviceScope.launch {
                            repository.updateCommandStatusOnBoth(
                                uid, deviceId, onDeviceOnly = true,
                                fields = mapOf(
                                    "wipeCommand" to WipeCommand.NONE.value,
                                    "wipeStatus" to WipeStatus.DONE.value,
                                    "wipeStatusReason" to "Factory reset shuru hua"
                                )
                            )
                            val wipeResult = DeviceAdminHelper.wipeNow(this@EzaanTrackingService)
                            if (wipeResult.isFailure) {
                                val reason = wipeResult.exceptionOrNull()?.message
                                    ?: "Android policy ne wipe roka — Google Find My Device use karein"
                                showFindMyDeviceGuideNotification(reason)
                                repository.updateCommandStatusOnBoth(
                                    uid, deviceId, onDeviceOnly = true,
                                    fields = mapOf(
                                        "wipeCommand" to WipeCommand.NONE.value,
                                        "wipeStatus" to WipeStatus.FAILED.value,
                                        "wipeStatusReason" to reason.take(180)
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private fun stopRingAndAcknowledge() {
        if (!TrackingStateBus.alertState.value.active) alarmPlayer.stop()
        TrackingStateBus.setRingActive(false)
        cancelNotification(NOTIFICATION_ID_RING)
        val uid = activeUid ?: Firebase.auth.currentUser?.uid ?: return
        serviceScope.launch {
            repository.updateCommandStatusOnBoth(
                uid, deviceId, activeRingOnDeviceOnly,
                mapOf(
                    "ringCommand" to RingCommand.NONE.value,
                    "ringStatus" to RingStatus.DONE.value,
                    "ringStatusReason" to "User ne ring band ki"
                )
            )
        }
    }

    private fun stopAlertAndAcknowledge() {
        if (!TrackingStateBus.ringActive.value) alarmPlayer.stop()
        TrackingStateBus.setAlertState(false, "")
        cancelNotification(NOTIFICATION_ID_ALERT)
        val uid = activeUid ?: Firebase.auth.currentUser?.uid ?: return
        serviceScope.launch {
            repository.updateCommandStatusOnBoth(
                uid, deviceId, activeAlertOnDeviceOnly,
                mapOf(
                    "alertCommand" to AlertCommand.NONE.value,
                    "alertStatus" to AlertStatus.DONE.value,
                    "alertStatusReason" to "User ne alert band kiya"
                )
            )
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
                    description = "EZAAN Find लाइव लोकेशन चालू होने का नोटिफिकेशन।"
                }
            )
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_RING,
                    "Ring & Alert Alarm",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "रिंग और फुल-स्क्रीन अलर्ट के लिए।"
                    setBypassDnd(true)
                }
            )
        }
    }

    private fun buildOngoingNotification(): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val pauseIntent = PendingIntent.getService(
            this, 1,
            Intent(this, EzaanTrackingService::class.java).apply { action = ACTION_PAUSE_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_TRACKING)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("EZAAN Find: Live location ON")
            .setContentText("लाइव लोकेशन और बैटरी साझा हो रही है")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openAppIntent)
            .addAction(0, "Pause / रोकें", pauseIntent)
            .build()
    }

    private fun showRingNotification() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val openAppIntent = PendingIntent.getActivity(
            this, 2, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this, 3,
            Intent(this, EzaanTrackingService::class.java).apply { action = ACTION_STOP_RING },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_RING)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("EZAAN Find: फोन बज रहा है")
            .setContentText("आवाज़ बंद करने के लिए Stop दबाएं")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .addAction(0, "Stop / बंद करें", stopIntent)
            .build()
        nm.notify(NOTIFICATION_ID_RING, notif)
    }

    private fun showAlertFullScreenNotification(message: String) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val alertIntent = Intent(this, AlertActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(AlertActivity.EXTRA_MESSAGE, message)
        }
        val fullScreenPendingIntent = PendingIntent.getActivity(
            this, 4, alertIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this, 5,
            Intent(this, EzaanTrackingService::class.java).apply { action = ACTION_STOP_ALERT },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_RING)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("EZAAN Find अलर्ट")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setContentIntent(fullScreenPendingIntent)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .addAction(0, "Stop / बंद करें", stopIntent)
            .build()
        nm.notify(NOTIFICATION_ID_ALERT, notif)
        try { startActivity(alertIntent) } catch (_: Exception) {}
    }

    private fun showSimpleNotice(title: String, text: String) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val notif = NotificationCompat.Builder(this, CHANNEL_RING)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        nm.notify(NOTIFICATION_ID_NOTICE, notif)
    }

    private fun showFindMyDeviceGuideNotification(text: String) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val findIntent = PendingIntent.getActivity(
            this, 6,
            Intent(Intent.ACTION_VIEW, Uri.parse(DeviceAdminHelper.GOOGLE_FIND_MY_DEVICE_URL)),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_RING)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("फ़ोन रीसेट नहीं हो सका")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(findIntent)
            .addAction(0, "Find My Device खोलें", findIntent)
            .build()
        nm.notify(NOTIFICATION_ID_NOTICE, notif)
    }

    private fun cancelNotification(id: Int) {
        getSystemService(NotificationManager::class.java)?.cancel(id)
    }

    override fun onDestroy() {
        TrackingStateBus.setServiceRunning(false)
        TrackingStateBus.setRingActive(false)
        TrackingStateBus.setAlertState(false, "")
        legacyUserListener?.remove()
        deviceDocListener?.remove()
        legacyUserListener = null
        deviceDocListener = null
        locationJob?.cancel()
        heartbeatJob?.cancel()
        alarmPlayer.stop()
        cancelNotification(NOTIFICATION_ID_RING)
        cancelNotification(NOTIFICATION_ID_ALERT)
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
        const val NOTIFICATION_ID_ALERT = 4103
        const val NOTIFICATION_ID_NOTICE = 4104
        const val ACTION_START = "com.ezaan.find.START_TRACKING"
        const val ACTION_PAUSE_STOP = "com.ezaan.find.PAUSE_STOP"
        const val ACTION_STOP_RING = "com.ezaan.find.STOP_RING"
        const val ACTION_STOP_ALERT = "com.ezaan.find.STOP_ALERT"

        fun start(context: Context) {
            val intent = Intent(context, EzaanTrackingService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun pauseAndStop(context: Context) {
            DevicePrefs.setSharingEnabled(context, false)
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
            try { context.startService(intent) } catch (_: Exception) {}
        }

        fun stopAlert(context: Context) {
            val intent = Intent(context, EzaanTrackingService::class.java).apply {
                action = ACTION_STOP_ALERT
            }
            try { context.startService(intent) } catch (_: Exception) {}
        }
    }
}
