package com.example.data

import android.content.Context
import android.os.Build
import com.example.BuildConfig
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class EzaanRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("पहले लॉगिन करें।")

    fun normalizeHandle(raw: String): String = raw.trim().lowercase()

    fun isValidHandle(handle: String): Boolean =
        handle.matches(Regex("^[a-z0-9_.\\-]{3,30}$"))

    fun deviceManufacturer(): String = Build.MANUFACTURER.orEmpty().trim().take(80)
    fun deviceModelOnly(): String = Build.MODEL.orEmpty().trim().take(100).ifEmpty { "Android" }

    fun deviceModelString(): String {
        val mfg = deviceManufacturer()
        val model = deviceModelOnly()
        val combined = if (mfg.isNotEmpty() && !model.startsWith(mfg, ignoreCase = true)) {
            "$mfg $model"
        } else {
            model
        }
        return combined.trim().take(100).ifEmpty { "Android Device" }
    }

    private fun userRef(uid: String) = db.collection("users").document(uid)
    private fun deviceRef(uid: String, deviceId: String) =
        db.collection("users").document(uid).collection("devices").document(deviceId)

    suspend fun lookupEmailByUserId(rawUserId: String): Result<String?> {
        val handle = normalizeHandle(rawUserId)
        val path = "userIds/$handle"
        return try {
            require(isValidHandle(handle)) { "गलत यूज़र आईडी (3-30 अक्षर)" }
            val snap = db.collection("userIds").document(handle).get().await()
            val email = snap.getString("email")?.trim()?.takeIf { it.isNotEmpty() }
            Result.success(email)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun isUserIdAvailable(rawUserId: String): Result<Boolean> {
        val handle = normalizeHandle(rawUserId)
        val path = "userIds/$handle"
        return try {
            require(isValidHandle(handle)) { "User ID: 3-30 lowercase a-z, 0-9, _, ., -" }
            val snap = db.collection("userIds").document(handle).get().await()
            Result.success(!snap.exists())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    /**
     * Atomically creates userIds/{userId} and unified users/{uid}. NEVER stores password.
     */
    suspend fun createAccountDocs(
        uid: String,
        name: String,
        rawUserId: String,
        mobile: String,
        email: String,
        battery: Int,
        charging: Boolean
    ): Result<Unit> {
        val handle = normalizeHandle(rawUserId)
        val path = "users/$uid"
        return try {
            require(isValidHandle(handle)) { "गलत यूज़र आईडी।" }
            val cleanName = name.trim().take(60)
            val cleanMobile = mobile.trim().take(20)
            val cleanEmail = email.trim().lowercase().take(200)
            require(cleanName.isNotEmpty()) { "नाम भरें।" }
            require(cleanMobile.length >= 6) { "सही मोबाइल नंबर डालें।" }
            val nowMs = System.currentTimeMillis()
            val safeBat = battery.coerceIn(0, 100)

            val handlePayload = mapOf("email" to cleanEmail, "uid" to uid)
            val userPayload = mapOf(
                "name" to cleanName,
                "userId" to handle,
                "mobile" to cleanMobile,
                "email" to cleanEmail,
                "lat" to 0.0,
                "lng" to 0.0,
                "latitude" to 0.0,
                "longitude" to 0.0,
                "accuracy" to 0.0,
                "speed" to 0.0,
                "speedKmh" to 0.0,
                "bearing" to 0.0,
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtMs" to nowMs,
                "locationUpdatedAt" to FieldValue.serverTimestamp(),
                "locationUpdatedAtMs" to nowMs,
                "battery" to safeBat.toLong(),
                "batteryLevel" to safeBat.toLong(),
                "charging" to charging,
                "isCharging" to charging,
                "online" to true,
                "lastSeen" to FieldValue.serverTimestamp(),
                "lastSeenMs" to nowMs,
                "deviceModel" to deviceModelString(),
                "sharing" to false,
                "consent" to false,
                "deviceAdminGranted" to false,
                "alertConsent" to true,
                "ringConsent" to true,
                "appVersion" to BuildConfig.VERSION_NAME,
                "ringStatus" to RingStatus.STOPPED.value,
                "ringCommand" to RingCommand.NONE.value,
                "alertCommand" to AlertCommand.NONE.value,
                "alertMessage" to "",
                "alertStatus" to AlertStatus.IDLE.value,
                "lockCommand" to LockCommand.NONE.value,
                "lockStatus" to LockStatus.IDLE.value
            )

            val batch = db.batch()
            batch.set(db.collection("userIds").document(handle), handlePayload)
            batch.set(userRef(uid), userPayload)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun ensureDeviceRegistered(
        uid: String,
        deviceId: String,
        battery: Int,
        charging: Boolean,
        consent: Boolean,
        sharing: Boolean,
        deviceAdminGranted: Boolean,
        alertConsent: Boolean,
        ringConsent: Boolean
    ): Result<Unit> {
        val path = "users/$uid/devices/$deviceId"
        return try {
            val ref = deviceRef(uid, deviceId)
            val snap = ref.get().await()
            val nowMs = System.currentTimeMillis()
            val safeBat = battery.coerceIn(0, 100)
            if (!snap.exists()) {
                val payload = mapOf(
                    "deviceId" to deviceId,
                    "deviceName" to deviceModelString(),
                    "model" to deviceModelOnly(),
                    "manufacturer" to deviceManufacturer(),
                    "battery" to safeBat,
                    "batteryLevel" to safeBat,
                    "charging" to charging,
                    "isCharging" to charging,
                    "online" to true,
                    "lastSeen" to FieldValue.serverTimestamp(),
                    "lastSeenMs" to nowMs,
                    "lat" to 0.0,
                    "lng" to 0.0,
                    "latitude" to 0.0,
                    "longitude" to 0.0,
                    "accuracy" to 0.0,
                    "locationUpdatedAt" to FieldValue.serverTimestamp(),
                    "locationUpdatedAtMs" to nowMs,
                    "speed" to 0.0,
                    "speedKmh" to 0.0,
                    "bearing" to 0.0,
                    "sharing" to (consent && sharing),
                    "consent" to consent,
                    "deviceAdminGranted" to deviceAdminGranted,
                    "alertConsent" to alertConsent,
                    "ringConsent" to ringConsent,
                    "appVersion" to BuildConfig.VERSION_NAME,
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "updatedAtMs" to nowMs,
                    "ringCommand" to RingCommand.NONE.value,
                    "ringStatus" to RingStatus.STOPPED.value,
                    "ringStatusReason" to "",
                    "alertCommand" to AlertCommand.NONE.value,
                    "alertMessage" to "",
                    "alertStatus" to AlertStatus.IDLE.value,
                    "alertStatusReason" to "",
                    "lockCommand" to LockCommand.NONE.value,
                    "lockStatus" to LockStatus.IDLE.value,
                    "lockStatusReason" to "",
                    "wipeCommand" to WipeCommand.NONE.value,
                    "wipeStatus" to WipeStatus.IDLE.value,
                    "wipeStatusReason" to ""
                )
                ref.set(payload).await()
            } else {
                ref.update(
                    mapOf(
                        "deviceName" to deviceModelString(),
                        "model" to deviceModelOnly(),
                        "manufacturer" to deviceManufacturer(),
                        "battery" to safeBat,
                        "batteryLevel" to safeBat,
                        "charging" to charging,
                        "isCharging" to charging,
                        "online" to true,
                        "lastSeen" to FieldValue.serverTimestamp(),
                        "lastSeenMs" to nowMs,
                        "deviceAdminGranted" to deviceAdminGranted,
                        "alertConsent" to alertConsent,
                        "ringConsent" to ringConsent,
                        "appVersion" to BuildConfig.VERSION_NAME,
                        "updatedAt" to FieldValue.serverTimestamp(),
                        "updatedAtMs" to nowMs
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeUser(uid: String): Flow<UserRecord?> = flow {
        val path = "users/$uid"
        emitAll(
            userRef(uid).snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(
                            UserRecord::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .catch { error ->
                    val unwrapped = unwrapFirestoreErrorOrRethrow(error)
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(unwrapped, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeMyDevices(uid: String): Flow<List<DeviceRecord>> = flow {
        val path = "users/$uid/devices"
        emitAll(
            db.collection("users").document(uid).collection("devices")
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { DeviceRecord.fromSnapshot(it) }
                        .sortedWith(
                            compareByDescending<DeviceRecord> { it.online }
                                .thenByDescending { it.effectiveLastSeenSec }
                        )
                }
                .catch { error ->
                    val unwrapped = unwrapFirestoreErrorOrRethrow(error)
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(unwrapped, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeAllUsersForAdmin(): Flow<List<UserRecord>> = flow {
        val path = "users"
        emitAll(
            db.collection("users").snapshots()
                .map { snap ->
                    snap.toObjects(
                        UserRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareByDescending<UserRecord> { it.online }
                            .thenByDescending { it.sharingLive }
                            .thenBy { it.name.lowercase() }
                    )
                }
                .catch { error ->
                    val unwrapped = unwrapFirestoreErrorOrRethrow(error)
                    if (auth.currentUser != null) {
                        handleFirestoreError(unwrapped, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeAllDevicesForAdmin(): Flow<Map<String, List<DeviceRecord>>> = flow {
        val path = "collectionGroup(devices)"
        emitAll(
            db.collectionGroup("devices").snapshots()
                .map { snap ->
                    val grouped = mutableMapOf<String, MutableList<DeviceRecord>>()
                    snap.documents.forEach { doc ->
                        val ownerUid = doc.reference.parent.parent?.id ?: return@forEach
                        val rec = DeviceRecord.fromSnapshot(doc) ?: return@forEach
                        grouped.getOrPut(ownerUid) { mutableListOf() }.add(rec)
                    }
                    grouped.mapValues { (_, list) ->
                        list.sortedWith(
                            compareByDescending<DeviceRecord> { it.online }
                                .thenByDescending { it.effectiveLastSeenSec }
                        )
                    }
                }
                .catch { error ->
                    val unwrapped = unwrapFirestoreErrorOrRethrow(error)
                    if (auth.currentUser != null) {
                        handleFirestoreError(unwrapped, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun syncSecuritySettings(
        deviceId: String,
        deviceAdminGranted: Boolean,
        alertConsent: Boolean,
        ringConsent: Boolean
    ): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            path = "users/$uid"
            val nowMs = System.currentTimeMillis()
            val updates = mapOf(
                "deviceAdminGranted" to deviceAdminGranted,
                "alertConsent" to alertConsent,
                "ringConsent" to ringConsent,
                "appVersion" to BuildConfig.VERSION_NAME,
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtMs" to nowMs
            )
            userRef(uid).update(updates).await()
            val dRef = deviceRef(uid, deviceId)
            if (dRef.get().await().exists()) {
                dRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateConsent(deviceId: String, consent: Boolean): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            path = "users/$uid"
            val nowMs = System.currentTimeMillis()
            val updates = mutableMapOf<String, Any>(
                "consent" to consent,
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtMs" to nowMs,
                "lastSeen" to FieldValue.serverTimestamp(),
                "lastSeenMs" to nowMs
            )
            if (!consent) {
                updates["sharing"] = false
                updates["online"] = false
                updates["lat"] = 0.0
                updates["lng"] = 0.0
                updates["latitude"] = 0.0
                updates["longitude"] = 0.0
                updates["accuracy"] = 0.0
                updates["speed"] = 0.0
                updates["speedKmh"] = 0.0
                updates["bearing"] = 0.0
            }
            userRef(uid).update(updates).await()
            val dRef = deviceRef(uid, deviceId)
            if (dRef.get().await().exists()) {
                dRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateSharingState(
        deviceId: String,
        sharing: Boolean,
        consent: Boolean
    ): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            path = "users/$uid"
            val active = sharing && consent
            val nowMs = System.currentTimeMillis()
            val updates = mutableMapOf<String, Any>(
                "consent" to consent,
                "sharing" to active,
                "online" to active,
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtMs" to nowMs,
                "lastSeen" to FieldValue.serverTimestamp(),
                "lastSeenMs" to nowMs
            )
            if (!active) {
                updates["lat"] = 0.0
                updates["lng"] = 0.0
                updates["latitude"] = 0.0
                updates["longitude"] = 0.0
                updates["accuracy"] = 0.0
                updates["speed"] = 0.0
                updates["speedKmh"] = 0.0
                updates["bearing"] = 0.0
            }
            userRef(uid).update(updates).await()
            val dRef = deviceRef(uid, deviceId)
            if (dRef.get().await().exists()) {
                dRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Publishes UNIFIED telemetry fields to BOTH users/{uid} and users/{uid}/devices/{deviceId}:
     * lat, lng, latitude, longitude, accuracy, speed (m/s), speedKmh, bearing,
     * battery, batteryLevel, charging, isCharging, online, lastSeen/lastSeenMs,
     * updatedAt/updatedAtMs, locationUpdatedAt/locationUpdatedAtMs.
     * When active=true and hasFix=false, preserves existing coordinates instead of overwriting with 0,0.
     */
    suspend fun publishTelemetry(
        uid: String,
        deviceId: String,
        consent: Boolean,
        sharing: Boolean,
        online: Boolean,
        battery: Int,
        charging: Boolean,
        lat: Double,
        lng: Double,
        accuracy: Double,
        speedMs: Double,
        speedKmh: Double,
        bearing: Double,
        deviceAdminGranted: Boolean,
        alertConsent: Boolean,
        ringConsent: Boolean,
        hasFix: Boolean,
        hasNewLocation: Boolean
    ): Result<Unit> {
        val path = "users/$uid/devices/$deviceId"
        return try {
            val active = consent && sharing
            val nowMs = System.currentTimeMillis()
            val safeBat = battery.coerceIn(0, 100)
            val safeLat = lat.coerceIn(-90.0, 90.0)
            val safeLng = lng.coerceIn(-180.0, 180.0)
            val safeAcc = accuracy.coerceIn(0.0, 50000.0)
            val safeSpeedMs = speedMs.coerceIn(0.0, 300.0)
            val safeSpeedKmh = speedKmh.coerceIn(0.0, 1080.0)
            val safeBearing = ((bearing % 360.0) + 360.0) % 360.0

            val sharedTelemetry = mutableMapOf<String, Any>(
                "consent" to consent,
                "sharing" to active,
                "online" to online,
                "battery" to safeBat,
                "batteryLevel" to safeBat,
                "charging" to charging,
                "isCharging" to charging,
                "deviceAdminGranted" to deviceAdminGranted,
                "alertConsent" to alertConsent,
                "ringConsent" to ringConsent,
                "appVersion" to BuildConfig.VERSION_NAME,
                "lastSeen" to FieldValue.serverTimestamp(),
                "lastSeenMs" to nowMs,
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtMs" to nowMs
            )

            if (!active) {
                sharedTelemetry["lat"] = 0.0
                sharedTelemetry["lng"] = 0.0
                sharedTelemetry["latitude"] = 0.0
                sharedTelemetry["longitude"] = 0.0
                sharedTelemetry["accuracy"] = 0.0
                sharedTelemetry["speed"] = 0.0
                sharedTelemetry["speedKmh"] = 0.0
                sharedTelemetry["bearing"] = 0.0
                sharedTelemetry["locationUpdatedAt"] = FieldValue.serverTimestamp()
                sharedTelemetry["locationUpdatedAtMs"] = nowMs
            } else if (hasFix) {
                sharedTelemetry["lat"] = safeLat
                sharedTelemetry["lng"] = safeLng
                sharedTelemetry["latitude"] = safeLat
                sharedTelemetry["longitude"] = safeLng
                sharedTelemetry["accuracy"] = safeAcc
                sharedTelemetry["speed"] = safeSpeedMs
                sharedTelemetry["speedKmh"] = safeSpeedKmh
                sharedTelemetry["bearing"] = safeBearing
                if (hasNewLocation) {
                    sharedTelemetry["locationUpdatedAt"] = FieldValue.serverTimestamp()
                    sharedTelemetry["locationUpdatedAtMs"] = nowMs
                }
            }

            val userUpdates = sharedTelemetry.toMutableMap().apply {
                put("deviceModel", deviceModelString())
            }
            userRef(uid).update(userUpdates).await()

            val dRef = deviceRef(uid, deviceId)
            val devUpdates = sharedTelemetry.toMutableMap().apply {
                put("deviceName", deviceModelString())
                put("model", deviceModelOnly())
                put("manufacturer", deviceManufacturer())
            }
            if (dRef.get().await().exists()) {
                dRef.update(devUpdates).await()
            } else {
                ensureDeviceRegistered(
                    uid, deviceId, safeBat, charging, consent, active,
                    deviceAdminGranted, alertConsent, ringConsent
                ).getOrThrow()
                dRef.update(devUpdates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateCommandStatusOnBoth(
        uid: String,
        deviceId: String,
        onDeviceOnly: Boolean,
        fields: Map<String, Any>
    ): Result<Unit> {
        val nowMs = System.currentTimeMillis()
        val withTs = fields.toMutableMap().apply {
            put("updatedAt", FieldValue.serverTimestamp())
            put("updatedAtMs", nowMs)
        }
        return try {
            val dRef = deviceRef(uid, deviceId)
            if (dRef.get().await().exists()) {
                dRef.update(withTs).await()
            }
            if (!onDeviceOnly) {
                val userSafe = withTs.filterKeys { !it.startsWith("wipe") }
                if (userSafe.size > 2) {
                    userRef(uid).update(userSafe).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid/devices/$deviceId")
            Result.failure(e)
        }
    }

    suspend fun sendOwnDeviceCommand(
        deviceId: String,
        updates: Map<String, Any>
    ): Result<Unit> {
        var path = "users/unknown/devices/$deviceId"
        return try {
            val uid = requireUserId()
            path = "users/$uid/devices/$deviceId"
            val payload = updates.toMutableMap().apply {
                put("updatedAt", FieldValue.serverTimestamp())
                put("updatedAtMs", System.currentTimeMillis())
            }
            deviceRef(uid, deviceId).update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun sendAdminCommandToUser(
        targetUid: String,
        updates: Map<String, Any>
    ): Result<Unit> {
        val path = "users/$targetUid"
        return try {
            requireUserId()
            val safe = updates.filterKeys { !it.startsWith("wipe") }.toMutableMap().apply {
                put("updatedAt", FieldValue.serverTimestamp())
                put("updatedAtMs", System.currentTimeMillis())
            }
            userRef(targetUid).update(safe).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun setUserBlocked(uid: String, blocked: Boolean) { val now = System.currentTimeMillis(); db.collection("users").document(uid).update(mapOf("blocked" to blocked, "blockedAt" to if (blocked) now else 0L, "blockedReason" to if (blocked) "Admin ne block kiya hai" else "")).await(); if (blocked) { val devices = db.collection("users").document(uid).collection("devices").get().await(); for (doc in devices.documents) { doc.reference.update(mapOf("sharing" to false, "online" to false, "updatedAt" to now)).await() } } } suspend fun deleteUserData(uid: String, userId: String) { val userRef = db.collection("users").document(uid); val snap = userRef.get().await(); val handle = userId.ifBlank { snap.getString("userId") ?: "" }; val devices = userRef.collection("devices").get().await(); val batch = db.batch(); for (doc in devices.documents) batch.delete(doc.reference); if (handle.isNotBlank()) { val handleRef = db.collection("userIds").document(handle); val handleSnap = handleRef.get().await(); if (handleSnap.getString("uid") == uid) batch.delete(handleRef) }; batch.delete(userRef); batch.commit().await() } suspend fun refreshAdminUsers() { db.collection("users").get(com.google.firebase.firestore.Source.SERVER).await() } suspend fun sendAdminCommandToDevice(
        targetUid: String,
        targetDeviceId: String,
        updates: Map<String, Any>
    ): Result<Unit> {
        val path = "users/$targetUid/devices/$targetDeviceId"
        return try {
            requireUserId()
            val safe = updates.filterKeys { !it.startsWith("wipe") }.toMutableMap().apply {
                put("updatedAt", FieldValue.serverTimestamp())
                put("updatedAtMs", System.currentTimeMillis())
            }
            deviceRef(targetUid, targetDeviceId).update(safe).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }
}
