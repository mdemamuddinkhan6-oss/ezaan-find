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
     * Atomically creates userIds/{userId} and legacy users/{uid}. NEVER stores password.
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

            val handlePayload = mapOf("email" to cleanEmail, "uid" to uid)
            val userPayload = mapOf(
                "name" to cleanName,
                "userId" to handle,
                "mobile" to cleanMobile,
                "email" to cleanEmail,
                "lat" to 0.0,
                "lng" to 0.0,
                "accuracy" to 0.0,
                "updatedAt" to FieldValue.serverTimestamp(),
                "battery" to battery.coerceIn(0, 100).toLong(),
                "charging" to charging,
                "online" to true,
                "lastSeen" to FieldValue.serverTimestamp(),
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

    /**
     * Ensures this installation's users/{uid}/devices/{deviceId} document exists without
     * overwriting pending remote commands.
     */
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
            if (!snap.exists()) {
                val payload = mapOf(
                    "deviceId" to deviceId,
                    "deviceName" to deviceModelString(),
                    "model" to deviceModelOnly(),
                    "manufacturer" to deviceManufacturer(),
                    "batteryLevel" to battery.coerceIn(0, 100),
                    "isCharging" to charging,
                    "online" to true,
                    "lastSeen" to FieldValue.serverTimestamp(),
                    "latitude" to 0.0,
                    "longitude" to 0.0,
                    "locationUpdatedAt" to FieldValue.serverTimestamp(),
                    "speedKmh" to 0.0,
                    "bearing" to 0.0,
                    "sharing" to (consent && sharing),
                    "consent" to consent,
                    "deviceAdminGranted" to deviceAdminGranted,
                    "alertConsent" to alertConsent,
                    "ringConsent" to ringConsent,
                    "appVersion" to BuildConfig.VERSION_NAME,
                    "updatedAt" to FieldValue.serverTimestamp(),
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
                        "batteryLevel" to battery.coerceIn(0, 100),
                        "isCharging" to charging,
                        "online" to true,
                        "lastSeen" to FieldValue.serverTimestamp(),
                        "deviceAdminGranted" to deviceAdminGranted,
                        "alertConsent" to alertConsent,
                        "ringConsent" to ringConsent,
                        "appVersion" to BuildConfig.VERSION_NAME,
                        "updatedAt" to FieldValue.serverTimestamp()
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
                                .thenByDescending { it.lastSeen?.seconds ?: 0L }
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
                                .thenByDescending { it.lastSeen?.seconds ?: 0L }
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
            val userUpdates = mapOf(
                "deviceAdminGranted" to deviceAdminGranted,
                "alertConsent" to alertConsent,
                "ringConsent" to ringConsent,
                "appVersion" to BuildConfig.VERSION_NAME,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val devUpdates = mapOf(
                "deviceAdminGranted" to deviceAdminGranted,
                "alertConsent" to alertConsent,
                "ringConsent" to ringConsent,
                "appVersion" to BuildConfig.VERSION_NAME,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            userRef(uid).update(userUpdates).await()
            val dRef = deviceRef(uid, deviceId)
            if (dRef.get().await().exists()) {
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

    suspend fun updateConsent(deviceId: String, consent: Boolean): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            path = "users/$uid"
            val userUpdates = mutableMapOf<String, Any>(
                "consent" to consent,
                "updatedAt" to FieldValue.serverTimestamp(),
                "lastSeen" to FieldValue.serverTimestamp()
            )
            val devUpdates = mutableMapOf<String, Any>(
                "consent" to consent,
                "updatedAt" to FieldValue.serverTimestamp(),
                "lastSeen" to FieldValue.serverTimestamp()
            )
            if (!consent) {
                userUpdates["sharing"] = false
                userUpdates["lat"] = 0.0
                userUpdates["lng"] = 0.0
                userUpdates["accuracy"] = 0.0
                devUpdates["sharing"] = false
                devUpdates["latitude"] = 0.0
                devUpdates["longitude"] = 0.0
                devUpdates["speedKmh"] = 0.0
                devUpdates["bearing"] = 0.0
            }
            userRef(uid).update(userUpdates).await()
            val dRef = deviceRef(uid, deviceId)
            if (dRef.get().await().exists()) {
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
            val userUpdates = mutableMapOf<String, Any>(
                "consent" to consent,
                "sharing" to active,
                "online" to true,
                "updatedAt" to FieldValue.serverTimestamp(),
                "lastSeen" to FieldValue.serverTimestamp()
            )
            val devUpdates = mutableMapOf<String, Any>(
                "consent" to consent,
                "sharing" to active,
                "online" to true,
                "updatedAt" to FieldValue.serverTimestamp(),
                "lastSeen" to FieldValue.serverTimestamp()
            )
            if (!active) {
                userUpdates["lat"] = 0.0
                userUpdates["lng"] = 0.0
                userUpdates["accuracy"] = 0.0
                devUpdates["latitude"] = 0.0
                devUpdates["longitude"] = 0.0
                devUpdates["speedKmh"] = 0.0
                devUpdates["bearing"] = 0.0
            }
            userRef(uid).update(userUpdates).await()
            val dRef = deviceRef(uid, deviceId)
            if (dRef.get().await().exists()) {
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

    /**
     * Publishes telemetry to BOTH legacy users/{uid} and per-device users/{uid}/devices/{deviceId}.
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
        speedKmh: Double,
        bearing: Double,
        deviceAdminGranted: Boolean,
        alertConsent: Boolean,
        ringConsent: Boolean,
        hasNewLocation: Boolean = true
    ): Result<Unit> {
        val path = "users/$uid/devices/$deviceId"
        return try {
            val active = consent && sharing
            val safeLat = if (active) lat.coerceIn(-90.0, 90.0) else 0.0
            val safeLng = if (active) lng.coerceIn(-180.0, 180.0) else 0.0
            val safeAcc = if (active) accuracy.coerceIn(0.0, 50000.0) else 0.0
            val safeSpeed = if (active) speedKmh.coerceIn(0.0, 1000.0) else 0.0
            val safeBearing = if (active) ((bearing % 360.0) + 360.0) % 360.0 else 0.0
            val safeBat = battery.coerceIn(0, 100)

            val userUpdates = mutableMapOf<String, Any>(
                "consent" to consent,
                "sharing" to active,
                "online" to online,
                "battery" to safeBat.toLong(),
                "charging" to charging,
                "deviceModel" to deviceModelString(),
                "deviceAdminGranted" to deviceAdminGranted,
                "alertConsent" to alertConsent,
                "ringConsent" to ringConsent,
                "appVersion" to BuildConfig.VERSION_NAME,
                "lat" to safeLat,
                "lng" to safeLng,
                "accuracy" to safeAcc,
                "lastSeen" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            userRef(uid).update(userUpdates).await()

            val dRef = deviceRef(uid, deviceId)
            val devUpdates = mutableMapOf<String, Any>(
                "deviceName" to deviceModelString(),
                "model" to deviceModelOnly(),
                "manufacturer" to deviceManufacturer(),
                "batteryLevel" to safeBat,
                "isCharging" to charging,
                "online" to online,
                "lastSeen" to FieldValue.serverTimestamp(),
                "latitude" to safeLat,
                "longitude" to safeLng,
                "speedKmh" to safeSpeed,
                "bearing" to safeBearing,
                "sharing" to active,
                "consent" to consent,
                "deviceAdminGranted" to deviceAdminGranted,
                "alertConsent" to alertConsent,
                "ringConsent" to ringConsent,
                "appVersion" to BuildConfig.VERSION_NAME,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (hasNewLocation || !active) {
                devUpdates["locationUpdatedAt"] = FieldValue.serverTimestamp()
            }
            if (dRef.get().await().exists()) {
                dRef.update(devUpdates).await()
            } else {
                ensureDeviceRegistered(
                    uid, deviceId, safeBat, charging, consent, active,
                    deviceAdminGranted, alertConsent, ringConsent
                )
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
        val withTs = fields.toMutableMap().apply {
            put("updatedAt", FieldValue.serverTimestamp())
        }
        return try {
            val dRef = deviceRef(uid, deviceId)
            if (dRef.get().await().exists()) {
                dRef.update(withTs).await()
            }
            if (!onDeviceOnly) {
                // Only write keys valid on legacy user doc (never wipe fields)
                val userSafe = withTs.filterKeys { !it.startsWith("wipe") }
                if (userSafe.size > 1) {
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

    /**
     * Owner self-service command on OWN device doc (ring, alert, lock, OR wipe).
     */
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

    /**
     * Verified Admin command on user doc OR device doc. NEVER sends wipe commands.
     */
    suspend fun sendAdminCommandToUser(
        targetUid: String,
        updates: Map<String, Any>
    ): Result<Unit> {
        val path = "users/$targetUid"
        return try {
            requireUserId()
            val safe = updates.filterKeys { !it.startsWith("wipe") }.toMutableMap().apply {
                put("updatedAt", FieldValue.serverTimestamp())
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

    suspend fun sendAdminCommandToDevice(
        targetUid: String,
        targetDeviceId: String,
        updates: Map<String, Any>
    ): Result<Unit> {
        val path = "users/$targetUid/devices/$targetDeviceId"
        return try {
            requireUserId()
            val safe = updates.filterKeys { !it.startsWith("wipe") }.toMutableMap().apply {
                put("updatedAt", FieldValue.serverTimestamp())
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
