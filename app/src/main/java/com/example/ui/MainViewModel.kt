package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ADMIN_EMAIL
import com.example.data.EzaanRepository
import com.example.data.RingCommand
import com.example.data.UiState
import com.example.data.UserRecord
import com.example.data.unwrapFirestoreErrorOrRethrow
import com.example.device.BatteryReading
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(
    private val repository: EzaanRepository,
    val currentUserId: String,
    private val currentUser: FirebaseUser?
) : ViewModel() {

    val isAdmin: Boolean = currentUser?.email?.equals(ADMIN_EMAIL, ignoreCase = true) == true

    private val _localBattery = MutableStateFlow(BatteryReading(100, false))
    val localBattery: StateFlow<BatteryReading> = _localBattery.asStateFlow()

    private val _testRingActive = MutableStateFlow(false)
    val testRingActive: StateFlow<Boolean> = _testRingActive.asStateFlow()

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastEvents = _toastEvents.asSharedFlow()

    val myRecord: StateFlow<UiState<UserRecord?>> = repository.observeUser(currentUserId)
        .map<UserRecord?, UiState<UserRecord?>> { UiState.Success(it) }
        .catch { error ->
            val root = unwrapFirestoreErrorOrRethrow(error)
            Log.w(TAG, "Error observing user record", root)
            emit(UiState.Error(root.message ?: "Failed to load profile"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val adminUsers: StateFlow<UiState<List<UserRecord>>> = if (isAdmin) {
        repository.observeAllUsersForAdmin()
            .map<List<UserRecord>, UiState<List<UserRecord>>> { UiState.Success(it) }
            .catch { error ->
                val root = unwrapFirestoreErrorOrRethrow(error)
                Log.w(TAG, "Error observing admin users", root)
                emit(UiState.Error(root.message ?: "Verify email to read all users"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)
    } else {
        MutableStateFlow(UiState.Success(emptyList()))
    }

    fun updateLocalBattery(reading: BatteryReading) {
        _localBattery.value = reading
    }

    fun setConsent(consent: Boolean, onUpdated: () -> Unit = {}) {
        viewModelScope.launch {
            repository.updateConsent(consent)
                .onSuccess {
                    _toastEvents.tryEmit(
                        if (consent) "Consent saved / अनुमति सेव हुई" else "Sharing off / शेयरिंग बंद"
                    )
                    onUpdated()
                }
                .onFailure { _toastEvents.tryEmit(it.localizedMessage ?: "Update failed") }
        }
    }

    fun setSharing(sharing: Boolean, consent: Boolean) {
        viewModelScope.launch {
            repository.updateSharingState(sharing = sharing, consent = consent)
                .onSuccess {
                    _toastEvents.tryEmit(
                        if (sharing && consent) "Live sharing ON / लाइव चालू" else "Sharing paused / शेयरिंग रुकी"
                    )
                }
                .onFailure { _toastEvents.tryEmit(it.localizedMessage ?: "Update failed") }
        }
    }

    fun sendAdminRingCommand(targetUid: String, command: RingCommand) {
        viewModelScope.launch {
            repository.sendAdminRingCommand(targetUid, command)
                .onSuccess {
                    _toastEvents.tryEmit(
                        if (command == RingCommand.RING) "Ring command sent / रिंग भेजी गई"
                        else "Stop command sent / बंद आदेश भेजा"
                    )
                }
                .onFailure { _toastEvents.tryEmit(it.localizedMessage ?: "Ring command failed") }
        }
    }

    fun startTestRing() {
        _testRingActive.value = true
    }

    fun stopTestRing() {
        _testRingActive.value = false
    }

    fun notifyMessage(msg: String) {
        _toastEvents.tryEmit(msg)
    }

    private companion object {
        const val TAG = "EzaanVM"
        const val STOP_TIMEOUT_MS = 5000L
    }
}
