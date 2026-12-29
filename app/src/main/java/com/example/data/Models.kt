package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

const val ADMIN_EMAIL = "mdemamuddinkhan6@gmail.com"

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class RingStatus(val value: String) {
    RINGING("ringing"),
    STOPPED("stopped");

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
    val ringStatus: String = RingStatus.STOPPED.value,
    val ringCommand: String = RingCommand.NONE.value
) {
    val batteryPercent: Int get() = battery.toInt().coerceIn(0, 100)
    val sharingLive: Boolean get() = consent && sharing
    val hasCoords: Boolean get() = sharingLive && (lat != 0.0 || lng != 0.0)
    val parsedRingStatus: RingStatus get() = RingStatus.fromValue(ringStatus)
    val parsedRingCommand: RingCommand get() = RingCommand.fromValue(ringCommand)
}
