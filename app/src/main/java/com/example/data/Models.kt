package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName
import com.google.firebase.firestore.ServerTimestamp

const val ADMIN_EMAIL = "mdemamuddinkhan6@gmail.com"

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class RingStatus(val value: String) {
    RINGING("ringing"),
    STOPPED("stopped"),
    DONE("done"),
    FAILED("failed");

    companion object {
        fun fromValue(raw: String?): RingStatus =
            entries.firstOrNull { it.value == raw } ?: STOPPED
    }
}

enum class RingCommand(val value: String) {
    NONE("none"),
    RING("ring"),
    STOP("stop");

    companion object {
        fun fromValue(raw: String?): RingCommand =
            entries.firstOrNull { it.value == raw } ?: NONE
    }
}

enum class AlertCommand(val value: String) {
    NONE("none"),
    ALERT("alert"),
    STOP("stop");

    companion object {
        fun fromValue(raw: String?): AlertCommand =
            entries.firstOrNull { it.value == raw } ?: NONE
    }
}

enum class AlertStatus(val value: String) {
    IDLE("idle"),
    SHOWING("showing"),
    DONE("done"),
    FAILED("failed");

    companion object {
        fun fromValue(raw: String?): AlertStatus =
            entries.firstOrNull { it.value == raw } ?: IDLE
    }
}

enum class LockCommand(val value: String) {
    NONE("none"),
    LOCK("lock");

    companion object {
        fun fromValue(raw: String?): LockCommand =
            entries.firstOrNull { it.value == raw } ?: NONE
    }
}

enum class LockStatus(val value: String) {
    IDLE("idle"),
    DONE("done"),
    FAILED("failed");

    companion object {
        fun fromValue(raw: String?): LockStatus =
            entries.firstOrNull { it.value == raw } ?: IDLE
    }
}

enum class WipeCommand(val value: String) {
    NONE("none"),
    WIPE("wipe");

    companion object {
        fun fromValue(raw: String?): WipeCommand =
            entries.firstOrNull { it.value == raw } ?: NONE
    }
}

enum class WipeStatus(val value: String) {
    IDLE("idle"),
    DONE("done"),
    FAILED("failed");

    companion object {
        fun fromValue(raw: String?): WipeStatus =
            entries.firstOrNull { it.value == raw } ?: IDLE
    }
}

@Keep
@IgnoreExtraProperties
data class UserIdLookup(
    val email: String = "",
    val uid: String = ""
)

@Keep
@IgnoreExtraProperties
data class UserRecord(
    @DocumentId val uid: String = "",
    val name: String = "",
    val userId: String = "",
    val mobile: String = "",
    val email: String = "",
    val lat: Double = 0.0,
    val lng: Double = 0.0,
    val accuracy: Double = 0.0,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    val battery: Long = 0L,
    val charging: Boolean = false,
    val online: Boolean = false,
    @ServerTimestamp val lastSeen: Timestamp? = null,
    val deviceModel: String = "",
    val sharing: Boolean = false,
    val consent: Boolean = false,
    val deviceAdminGranted: Boolean = false,
    val alertConsent: Boolean = true,
    val ringConsent: Boolean = true,
    val appVersion: String = "1.1",
    val ringStatus: String = RingStatus.STOPPED.value,
    val ringCommand: String = RingCommand.NONE.value,
    val ringRequestedAt: Timestamp? = null,
    val ringStatusReason: String = "",
    val alertCommand: String = AlertCommand.NONE.value,
    val alertMessage: String = "",
    val alertStatus: String = AlertStatus.IDLE.value,
    val alertRequestedAt: Timestamp? = null,
    val alertStatusReason: String = "",
    val lockCommand: String = LockCommand.NONE.value,
    val lockStatus: String = LockStatus.IDLE.value,
    val lockRequestedAt: Timestamp? = null,
    val lockStatusReason: String = ""
) {
    val batteryPercent: Int get() = battery.toInt().coerceIn(0, 100)
    val sharingLive: Boolean get() = consent && sharing
    val hasCoords: Boolean get() = sharingLive && (lat != 0.0 || lng != 0.0)
    val parsedRingStatus: RingStatus get() = RingStatus.fromValue(ringStatus)
    val parsedRingCommand: RingCommand get() = RingCommand.fromValue(ringCommand)
    val parsedAlertCommand: AlertCommand get() = AlertCommand.fromValue(alertCommand)
    val parsedAlertStatus: AlertStatus get() = AlertStatus.fromValue(alertStatus)
    val parsedLockCommand: LockCommand get() = LockCommand.fromValue(lockCommand)
    val parsedLockStatus: LockStatus get() = LockStatus.fromValue(lockStatus)
}

@Keep
@IgnoreExtraProperties
data class DeviceRecord(
    @DocumentId val id: String = "",
    val deviceId: String = "",
    val deviceName: String = "",
    val model: String = "",
    val manufacturer: String = "",
    val batteryLevel: Int = 0,
    @get:PropertyName("isCharging") @PropertyName("isCharging")
    val isCharging: Boolean = false,
    val online: Boolean = false,
    val lastSeen: Timestamp? = null,
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val locationUpdatedAt: Timestamp? = null,
    val speedKmh: Double = 0.0,
    val bearing: Double = 0.0,
    val sharing: Boolean = false,
    val consent: Boolean = false,
    val deviceAdminGranted: Boolean = false,
    val alertConsent: Boolean = true,
    val ringConsent: Boolean = true,
    val appVersion: String = "1.1",
    val updatedAt: Timestamp? = null,
    val ringCommand: String = RingCommand.NONE.value,
    val ringStatus: String = RingStatus.STOPPED.value,
    val ringRequestedAt: Timestamp? = null,
    val ringStatusReason: String = "",
    val alertCommand: String = AlertCommand.NONE.value,
    val alertMessage: String = "",
    val alertStatus: String = AlertStatus.IDLE.value,
    val alertRequestedAt: Timestamp? = null,
    val alertStatusReason: String = "",
    val lockCommand: String = LockCommand.NONE.value,
    val lockStatus: String = LockStatus.IDLE.value,
    val lockRequestedAt: Timestamp? = null,
    val lockStatusReason: String = "",
    val wipeCommand: String = WipeCommand.NONE.value,
    val wipeStatus: String = WipeStatus.IDLE.value,
    val wipeRequestedAt: Timestamp? = null,
    val wipeStatusReason: String = ""
) {
    val effectiveId: String get() = deviceId.ifBlank { id }
    val sharingLive: Boolean get() = consent && sharing
    val hasCoords: Boolean get() = sharingLive && (latitude != 0.0 || longitude != 0.0)
    val parsedRingCommand: RingCommand get() = RingCommand.fromValue(ringCommand)
    val parsedRingStatus: RingStatus get() = RingStatus.fromValue(ringStatus)
    val parsedAlertCommand: AlertCommand get() = AlertCommand.fromValue(alertCommand)
    val parsedAlertStatus: AlertStatus get() = AlertStatus.fromValue(alertStatus)
    val parsedLockCommand: LockCommand get() = LockCommand.fromValue(lockCommand)
    val parsedLockStatus: LockStatus get() = LockStatus.fromValue(lockStatus)
    val parsedWipeCommand: WipeCommand get() = WipeCommand.fromValue(wipeCommand)
    val parsedWipeStatus: WipeStatus get() = WipeStatus.fromValue(wipeStatus)

    companion object {
        fun fromSnapshot(snap: DocumentSnapshot): DeviceRecord? {
            val data = snap.data ?: return null
            val ts = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            return DeviceRecord(
                id = snap.id,
                deviceId = (data["deviceId"] as? String).orEmpty().ifBlank { snap.id },
                deviceName = (data["deviceName"] as? String).orEmpty(),
                model = (data["model"] as? String).orEmpty(),
                manufacturer = (data["manufacturer"] as? String).orEmpty(),
                batteryLevel = ((data["batteryLevel"] as? Number)?.toInt() ?: 0).coerceIn(0, 100),
                isCharging = (data["isCharging"] as? Boolean) ?: false,
                online = (data["online"] as? Boolean) ?: false,
                lastSeen = snap.getTimestamp("lastSeen", ts),
                latitude = (data["latitude"] as? Number)?.toDouble() ?: 0.0,
                longitude = (data["longitude"] as? Number)?.toDouble() ?: 0.0,
                locationUpdatedAt = snap.getTimestamp("locationUpdatedAt", ts),
                speedKmh = (data["speedKmh"] as? Number)?.toDouble() ?: 0.0,
                bearing = (data["bearing"] as? Number)?.toDouble() ?: 0.0,
                sharing = (data["sharing"] as? Boolean) ?: false,
                consent = (data["consent"] as? Boolean) ?: false,
                deviceAdminGranted = (data["deviceAdminGranted"] as? Boolean) ?: false,
                alertConsent = (data["alertConsent"] as? Boolean) ?: true,
                ringConsent = (data["ringConsent"] as? Boolean) ?: true,
                appVersion = (data["appVersion"] as? String).orEmpty().ifBlank { "1.1" },
                updatedAt = snap.getTimestamp("updatedAt", ts),
                ringCommand = (data["ringCommand"] as? String) ?: RingCommand.NONE.value,
                ringStatus = (data["ringStatus"] as? String) ?: RingStatus.STOPPED.value,
                ringRequestedAt = snap.getTimestamp("ringRequestedAt", ts),
                ringStatusReason = (data["ringStatusReason"] as? String).orEmpty(),
                alertCommand = (data["alertCommand"] as? String) ?: AlertCommand.NONE.value,
                alertMessage = (data["alertMessage"] as? String).orEmpty(),
                alertStatus = (data["alertStatus"] as? String) ?: AlertStatus.IDLE.value,
                alertRequestedAt = snap.getTimestamp("alertRequestedAt", ts),
                alertStatusReason = (data["alertStatusReason"] as? String).orEmpty(),
                lockCommand = (data["lockCommand"] as? String) ?: LockCommand.NONE.value,
                lockStatus = (data["lockStatus"] as? String) ?: LockStatus.IDLE.value,
                lockRequestedAt = snap.getTimestamp("lockRequestedAt", ts),
                lockStatusReason = (data["lockStatusReason"] as? String).orEmpty(),
                wipeCommand = (data["wipeCommand"] as? String) ?: WipeCommand.NONE.value,
                wipeStatus = (data["wipeStatus"] as? String) ?: WipeStatus.IDLE.value,
                wipeRequestedAt = snap.getTimestamp("wipeRequestedAt", ts),
                wipeStatusReason = (data["wipeStatusReason"] as? String).orEmpty()
            )
        }
    }
}
