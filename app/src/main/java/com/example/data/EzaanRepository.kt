package com.example.data

import android.content.Context
import android.os.Build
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
            ?: throw IllegalStateException("Please sign in first.")

    fun normalizeHandle(raw: String): String =
        raw.trim().lowercase()

    fun isValidHandle(handle: String): Boolean =
        handle.matches(Regex("^[a-z0-9_.\\-]{3,30}$"))

    fun deviceModelString(): String {
        val mfg = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        val combined = if (model.startsWith(mfg, ignoreCase = true)) model else "$mfg $model"
        return combined.trim().take(100).ifEmpty { "Android Device" }
    }

    /**
     * Public single-document lookup mapping userId -> email for login (no passwords stored).
     */
    suspend fun lookupEmailByUserId(rawUserId: String): Result<String?> {
        val handle = normalizeHandle(rawUserId)
        val path = "userIds/$handle"
        return try {
            require(isValidHandle(handle)) { "Invalid User ID format (3-30 lowercase chars)." }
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
            require(isValidHandle(handle)) { "User ID must be 3-30 lowercase letters, digits, _, ., -" }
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
     * Atomically creates userIds/{userId} = {email, uid} and users/{uid}.
     * NEVER stores password in Firestore.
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
            require(isValidHandle(handle)) { "Invalid User ID format." }
            val cleanName = name.trim().take(60)
            val cleanMobile = mobile.trim().take(20)
            val cleanEmail = email.trim().lowercase().take(200)
            require(cleanName.isNotEmpty()) { "Name is required." }
            require(cleanMobile.length >= 6) { "Enter a valid mobile number." }

            val handleRef = db.collection("userIds").document(handle)
            val userRef = db.collection("users").document(uid)

            val handlePayload = mapOf(
                "email" to cleanEmail,
                "uid" to uid
            )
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
                "ringStatus" to RingStatus.STOPPED.value,
                "ringCommand" to RingCommand.NONE.value
            )

            val batch = db.batch()
            batch.set(handleRef, handlePayload)
            batch.set(userRef, userPayload)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    fun observeUser(uid: String): Flow<UserRecord?> = flow {
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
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

    /**
     * Admin-only real-time listener over all users. Enforced server-side by verified ADMIN_EMAIL rule.
     */
    fun observeAllUsersForAdmin(): Flow<List<UserRecord>> = flow {
        val path = "users"
        emitAll(
            db.collection("users")
                .snapshots()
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

    suspend fun updateConsent(consent: Boolean): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            path = "users/$uid"
            val updates = mutableMapOf<String, Any>(
                "consent" to consent,
                "updatedAt" to FieldValue.serverTimestamp(),
                "lastSeen" to FieldValue.serverTimestamp()
            )
            if (!consent) {
                updates["sharing"] = false
                updates["lat"] = 0.0
                updates["lng"] = 0.0
                updates["accuracy"] = 0.0
            }
            db.collection("users").document(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateSharingState(sharing: Boolean, consent: Boolean): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            path = "users/$uid"
            val active = sharing && consent
            val updates = mutableMapOf<String, Any>(
                "consent" to consent,
                "sharing" to active,
                "online" to true,
                "updatedAt" to FieldValue.serverTimestamp(),
                "lastSeen" to FieldValue.serverTimestamp()
            )
            if (!active) {
                updates["lat"] = 0.0
                updates["lng"] = 0.0
                updates["accuracy"] = 0.0
            }
            db.collection("users").document(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun publishTelemetry(
        uid: String,
        consent: Boolean,
        sharing: Boolean,
        online: Boolean,
        battery: Int,
        charging: Boolean,
        lat: Double,
        lng: Double,
        accuracy: Double
    ): Result<Unit> {
        val path = "users/$uid"
        return try {
            val active = consent && sharing
            val updates = mapOf(
                "consent" to consent,
                "sharing" to active,
                "online" to online,
                "battery" to battery.coerceIn(0, 100).toLong(),
                "charging" to charging,
                "deviceModel" to deviceModelString(),
                "lat" to if (active) lat.coerceIn(-90.0, 90.0) else 0.0,
                "lng" to if (active) lng.coerceIn(-180.0, 180.0) else 0.0,
                "accuracy" to if (active) accuracy.coerceIn(0.0, 50000.0) else 0.0,
                "lastSeen" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("users").document(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun setRingStatus(uid: String, status: RingStatus): Result<Unit> {
        val path = "users/$uid"
        return try {
            db.collection("users").document(uid).update(
                mapOf(
                    "ringStatus" to status.value,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun acknowledgeAndStopRing(uid: String): Result<Unit> {
        val path = "users/$uid"
        return try {
            db.collection("users").document(uid).update(
                mapOf(
                    "ringCommand" to RingCommand.STOP.value,
                    "ringStatus" to RingStatus.STOPPED.value,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Fall back to updating ringStatus only if ringCommand wasn't "ring"
            return setRingStatus(uid, RingStatus.STOPPED)
        }
    }

    suspend fun sendAdminRingCommand(targetUid: String, command: RingCommand): Result<Unit> {
        val path = "users/$targetUid"
        return try {
            requireUserId()
            db.collection("users").document(targetUid).update(
                mapOf(
                    "ringCommand" to command.value,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }
}
