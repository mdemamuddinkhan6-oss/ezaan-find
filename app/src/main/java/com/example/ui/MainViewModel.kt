package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ADMIN_EMAIL
import com.example.data.AlertCommand
import com.example.data.AlertStatus
import com.example.data.DeviceRecord
import com.example.data.EzaanRepository
import com.example.data.LockCommand
import com.example.data.LockStatus
import com.example.data.RingCommand
import com.example.data.RingStatus
import com.example.data.UiState
import com.example.data.UserRecord
import com.example.data.WipeCommand
import com.example.data.WipeStatus
import com.example.data.unwrapFirestoreErrorOrRethrow
import com.example.device.BatteryReading
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(
    private val repository: EzaanRepository,
    val currentUserId: String,
    val deviceId: String,
    private val currentUser: FirebaseUser?
) : ViewModel() {

    val isOwnerEmail: Boolean = currentUser?.email?.equals(ADMIN_EMAIL, ignoreCase = true) == true
    private val _isEmailVerified = MutableStateFlow(currentUser?.isEmailVerified == true)
    val isEmailVerified: StateFlow<Boolean> = _isEmailVerified.asStateFlow()

    val isVerifiedAdmin: StateFlow<Boolean> = _isEmailVerified
        .map { verified -> isOwnerEmail && verified }
        .stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            isOwnerEmail && currentUser?.isEmailVerified == true
        )

    private val _localBattery = MutableStateFlow(BatteryReading(100, false))
    val localBattery: StateFlow<BatteryReading> = _localBattery.asStateFlow()

    private val _testRingActive = MutableStateFlow(false)
    val testRingActive: StateFlow<Boolean> = _testRingActive.asStateFlow()

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 10)
    val toastEvents = _toastEvents.asSharedFlow()

    val myRecord: StateFlow<UiState<UserRecord?>> = repository.observeUser(currentUserId)
        .map<UserRecord?, UiState<UserRecord?>> { UiState.Success(it) }
        .catch { error ->
            val root = unwrapFirestoreErrorOrRethrow(error)
            Log.w(TAG, "Error observing user record", root)
            emit(UiState.Error(root.message ?: "प्रोफ़ाइल लोड नहीं हो सकी"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val myDevices: StateFlow<UiState<List<DeviceRecord>>> = repository.observeMyDevices(currentUserId)
        .map<List<DeviceRecord>, UiState<List<DeviceRecord>>> { UiState.Success(it) }
        .catch { error ->
            val root = unwrapFirestoreErrorOrRethrow(error)
            Log.w(TAG, "Error observing my devices", root)
            emit(UiState.Error(root.message ?: "डिवाइस लिस्ट लोड नहीं हुई"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    // Strictly starts admin Firestore listeners ONLY when email == owner email AND emailVerified == true
    val adminUsers: StateFlow<UiState<List<UserRecord>>> = isVerifiedAdmin
        .flatMapLatest { allowed ->
            if (!allowed) {
                flowOf(UiState.Success(emptyList()))
            } else {
                repository.observeAllUsersForAdmin()
                    .map<List<UserRecord>, UiState<List<UserRecord>>> { UiState.Success(it) }
                    .catch { error ->
                        val root = unwrapFirestoreErrorOrRethrow(error)
                        Log.w(TAG, "Error observing admin users", root)
                        emit(UiState.Error(root.message ?: "Admin डेटा लोड नहीं हो सका — ईमेल वेरिफ़िकेशन जांचें।"))
                    }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val adminDevicesByUser: StateFlow<Map<String, List<DeviceRecord>>> = isVerifiedAdmin
        .flatMapLatest { allowed ->
            if (!allowed) {
                flowOf(emptyMap())
            } else {
                repository.observeAllDevicesForAdmin()
                    .catch { error ->
                        unwrapFirestoreErrorOrRethrow(error)
                        emit(emptyMap())
                    }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyMap())

    fun updateEmailVerified(verified: Boolean) {
        _isEmailVerified.value = verified
    }

    fun updateLocalBattery(reading: BatteryReading) {
        _localBattery.value = reading
    }

    fun ensureDeviceRegistered(
        battery: BatteryReading,
        consent: Boolean,
        sharing: Boolean,
        deviceAdminGranted: Boolean,
        alertConsent: Boolean,
        ringConsent: Boolean
    ) {
        viewModelScope.launch {
            repository.ensureDeviceRegistered(
                uid = currentUserId,
                deviceId = deviceId,
                battery = battery.percent,
                charging = battery.charging,
                consent = consent,
                sharing = sharing,
                deviceAdminGranted = deviceAdminGranted,
                alertConsent = alertConsent,
                ringConsent = ringConsent
            )
        }
    }

    fun syncSecuritySettings(
        deviceAdminGranted: Boolean,
        alertConsent: Boolean,
        ringConsent: Boolean
    ) {
        viewModelScope.launch {
            repository.syncSecuritySettings(
                deviceId = deviceId,
                deviceAdminGranted = deviceAdminGranted,
                alertConsent = alertConsent,
                ringConsent = ringConsent
            ).onFailure {
                _toastEvents.tryEmit(it.localizedMessage ?: "सेटिंग सिंक नहीं हुई")
            }
        }
    }

    fun setConsent(consent: Boolean, onUpdated: () -> Unit = {}) {
        viewModelScope.launch {
            repository.updateConsent(deviceId, consent)
                .onSuccess {
                    _toastEvents.tryEmit(if (consent) "सहमति सेव हुई" else "शेयरिंग बंद")
                    onUpdated()
                }
                .onFailure { _toastEvents.tryEmit(it.localizedMessage ?: "अपडेट फेल") }
        }
    }

    fun setSharing(sharing: Boolean, consent: Boolean) {
        viewModelScope.launch {
            repository.updateSharingState(deviceId, sharing = sharing, consent = consent)
                .onSuccess {
                    _toastEvents.tryEmit(
                        if (sharing && consent) "लाइव लोकेशन चालू है" else "शेयरिंग रोक दी गई"
                    )
                }
                .onFailure { _toastEvents.tryEmit(it.localizedMessage ?: "अपडेट फेल") }
        }
    }

    fun sendOwnDeviceRing(targetDeviceId: String, ring: Boolean) {
        viewModelScope.launch {
            val updates = mapOf<String, Any>(
                "ringCommand" to if (ring) RingCommand.RING.value else RingCommand.STOP.value,
                "ringRequestedAt" to FieldValue.serverTimestamp(),
                "ringStatusReason" to if (ring) "खुद से रिंग भेजी" else "बंद आदेश भेजा"
            )
            repository.sendOwnDeviceCommand(targetDeviceId, updates)
                .onSuccess { _toastEvents.tryEmit(if (ring) "रिंग आदेश भेजा गया" else "रिंग बंद आदेश भेजा") }
                .onFailure { _toastEvents.tryEmit(it.localizedMessage ?: "आदेश फेल") }
        }
    }

    fun sendOwnDeviceAlert(targetDeviceId: String, message: String) {
        viewModelScope.launch {
            val clean = message.trim().take(240).ifBlank { "ज़रूरी अलर्ट — कृपया फ़ोन देखें!" }
            val updates = mapOf<String, Any>(
                "alertCommand" to AlertCommand.ALERT.value,
                "alertMessage" to clean,
                "alertStatus" to AlertStatus.IDLE.value,
                "alertRequestedAt" to FieldValue.serverTimestamp(),
                "alertStatusReason" to "अलर्ट भेजा गया"
            )
            repository.sendOwnDeviceCommand(targetDeviceId, updates)
                .onSuccess { _toastEvents.tryEmit("अलर्ट संदेश भेजा गया") }
                .onFailure { _toastEvents.tryEmit(it.localizedMessage ?: "अलर्ट फेल") }
        }
    }

    fun sendOwnDeviceLock(targetDeviceId: String) {
        viewModelScope.launch {
            val updates = mapOf<String, Any>(
                "lockCommand" to LockCommand.LOCK.value,
                "lockStatus" to LockStatus.IDLE.value,
                "lockRequestedAt" to FieldValue.serverTimestamp(),
                "lockStatusReason" to "लॉक आदेश भेजा गया"
            )
            repository.sendOwnDeviceCommand(targetDeviceId, updates)
                .onSuccess { _toastEvents.tryEmit("लॉक आदेश भेजा गया") }
                .onFailure { _toastEvents.tryEmit(it.localizedMessage ?: "लॉक फेल") }
        }
    }

    fun sendOwnDeviceWipe(targetDeviceId: String) {
        viewModelScope.launch {
            val updates = mapOf<String, Any>(
                "wipeCommand" to WipeCommand.WIPE.value,
                "wipeStatus" to WipeStatus.IDLE.value,
                "wipeRequestedAt" to FieldValue.serverTimestamp(),
                "wipeStatusReason" to "यूज़र ने RESET कन्फर्म किया"
            )
            repository.sendOwnDeviceCommand(targetDeviceId, updates)
                .onSuccess { _toastEvents.tryEmit("रीसेट आदेश भेजा गया (इंटरनेट ज़रूरी है)") }
                .onFailure { _toastEvents.tryEmit(it.localizedMessage ?: "रीसेट आदेश फेल") }
        }
    }

    fun setUserBlocked(user: UserRecord, blocked: Boolean) { if (!isVerifiedAdmin.value) return; viewModelScope.launch { try { repository.setUserBlocked(user.uid, blocked); _toastEvents.tryEmit(if (blocked) "User block ho gaya" else "User unblock ho gaya") } catch (e: Exception) { _toastEvents.tryEmit("Block/Unblock nahi ho saka: " + (e.message ?: "error")) } } } fun deleteUserData(user: UserRecord) { if (!isVerifiedAdmin.value) return; viewModelScope.launch { try { repository.deleteUserData(user.uid, user.userId); _toastEvents.tryEmit("User ka app data record delete ho gaya") } catch (e: Exception) { _toastEvents.tryEmit("Data delete nahi ho saka: " + (e.message ?: "error")) } } } fun refreshAdminData() { if (!isVerifiedAdmin.value) return; viewModelScope.launch { try { repository.refreshAdminUsers(); _toastEvents.tryEmit("Admin data refresh ho gaya") } catch (e: Exception) { _toastEvents.tryEmit("Refresh nahi ho saka: " + (e.message ?: "error")) } } } fun sendAdminRingUser(targetUid: String, command: RingCommand) {
        if (!isVerifiedAdmin.value) return
        viewModelScope.launch {
            val updates = mapOf<String, Any>(
                "ringCommand" to command.value,
                "ringRequestedAt" to FieldValue.serverTimestamp(),
                "ringStatusReason" to if (command == RingCommand.RING) "Admin ring bheji" else "Admin stop"
            )
            repository.sendAdminCommandToUser(targetUid, updates)
                .onSuccess { _toastEvents.tryEmit("रिंग आदेश भेजा गया") }
                .onFailure { _toastEvents.tryEmit(it.localizedMessage ?: "आदेश फेल") }
        }
    }

    fun sendAdminAlertUser(targetUid: String, message: String) {
        if (!isVerifiedAdmin.value) return
        viewModelScope.launch {
            val clean = message.trim().take(240).ifBlank { "Admin Alert!" }
            val updates = mapOf<String, Any>(
                "alertCommand" to AlertCommand.ALERT.value,
                "alertMessage" to clean,
                "alertRequestedAt" to FieldValue.serverTimestamp(),
                "alertStatusReason" to "Admin alert bheja"
            )
            repository.sendAdminCommandToUser(targetUid, updates)
                .onSuccess { _toastEvents.tryEmit("अलर्ट भेजा गया") }
                .onFailure { _toastEvents.tryEmit(it.localizedMessage ?: "अलर्ट फेल") }
        }
    }

    fun sendAdminLockUser(targetUid: String) {
        if (!isVerifiedAdmin.value) return
        viewModelScope.launch {
            val updates = mapOf<String, Any>(
                "lockCommand" to LockCommand.LOCK.value,
                "lockRequestedAt" to FieldValue.serverTimestamp(),
                "lockStatusReason" to "Admin lock bheja"
            )
            repository.sendAdminCommandToUser(targetUid, updates)
                .onSuccess { _toastEvents.tryEmit("लॉक आदेश भेजा गया") }
                .onFailure { _toastEvents.tryEmit(it.localizedMessage ?: "लॉक फेल") }
        }
    }

    fun sendAdminRingDevice(targetUid: String, targetDeviceId: String, command: RingCommand) {
        if (!isVerifiedAdmin.value) return
        viewModelScope.launch {
            val updates = mapOf<String, Any>(
                "ringCommand" to command.value,
                "ringRequestedAt" to FieldValue.serverTimestamp(),
                "ringStatusReason" to if (command == RingCommand.RING) "Admin ring bheji" else "Admin stop"
            )
            repository.sendAdminCommandToDevice(targetUid, targetDeviceId, updates)
                .onSuccess { _toastEvents.tryEmit("डिवाइस पर रिंग भेजी गई") }
                .onFailure { _toastEvents.tryEmit(it.localizedMessage ?: "आदेश फेल") }
        }
    }

    fun sendAdminAlertDevice(targetUid: String, targetDeviceId: String, message: String) {
        if (!isVerifiedAdmin.value) return
        viewModelScope.launch {
            val clean = message.trim().take(240).ifBlank { "Admin Alert!" }
            val updates = mapOf<String, Any>(
                "alertCommand" to AlertCommand.ALERT.value,
                "alertMessage" to clean,
                "alertRequestedAt" to FieldValue.serverTimestamp(),
                "alertStatusReason" to "Admin alert bheja"
            )
            repository.sendAdminCommandToDevice(targetUid, targetDeviceId, updates)
                .onSuccess { _toastEvents.tryEmit("डिवाइस पर अलर्ट भेजा गया") }
                .onFailure { _toastEvents.tryEmit(it.localizedMessage ?: "अलर्ट फेल") }
        }
    }

    fun sendAdminLockDevice(targetUid: String, targetDeviceId: String) {
        if (!isVerifiedAdmin.value) return
        viewModelScope.launch {
            val updates = mapOf<String, Any>(
                "lockCommand" to LockCommand.LOCK.value,
                "lockRequestedAt" to FieldValue.serverTimestamp(),
                "lockStatusReason" to "Admin lock bheja"
            )
            repository.sendAdminCommandToDevice(targetUid, targetDeviceId, updates)
                .onSuccess { _toastEvents.tryEmit("डिवाइस लॉक आदेश भेजा गया") }
                .onFailure { _toastEvents.tryEmit(it.localizedMessage ?: "लॉक फेल") }
        }
    }

    fun startTestRing() { _testRingActive.value = true }
    fun stopTestRing() { _testRingActive.value = false }
    fun notifyMessage(msg: String) { _toastEvents.tryEmit(msg) }

    private companion object {
        const val TAG = "EzaanVM"
        const val STOP_TIMEOUT_MS = 5000L
    }
}
