package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.UserPreferencesRepository
import com.example.data.local.UserSettings
import com.example.data.remote.AuditLogRemoteDto
import com.example.data.remote.DeviceRemoteDto
import com.example.data.remote.RecoveryVerifyOutcome
import com.example.data.remote.RemoteRecoveryRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

class RemoteRecoveryViewModel(
    private val remoteRepo: RemoteRecoveryRepository,
    private val prefsRepo: UserPreferencesRepository,
    private val currentUserId: String
) : ViewModel() {

    val authorizedDevices: StateFlow<UiState<List<DeviceRemoteDto>>> =
        remoteRepo.observeAuthorizedDevices(currentUserId)
            .map<List<DeviceRemoteDto>, UiState<List<DeviceRemoteDto>>> { UiState.Success(it) }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                val root = fsErr ?: error
                Log.w(TAG, "Error observing authorized devices", root)
                emit(UiState.Error(root.localizedMessage ?: "Failed to load devices"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiState.Loading)

    private val _selectedDeviceId = MutableStateFlow("")
    val selectedDeviceId: StateFlow<String> = _selectedDeviceId.asStateFlow()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val selectedDevice: StateFlow<UiState<DeviceRemoteDto?>> =
        _selectedDeviceId.flatMapLatest { devId ->
            if (devId.isBlank()) {
                flowOf<UiState<DeviceRemoteDto?>>(UiState.Success(null))
            } else {
                remoteRepo.observeDevice(devId)
                    .map<DeviceRemoteDto?, UiState<DeviceRemoteDto?>> { UiState.Success(it) }
                    .catch { error ->
                        val fsErr = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (fsErr == null && error is CancellationException) throw error
                        val root = fsErr ?: error
                        Log.w(TAG, "Error observing device $devId", root)
                        emit(UiState.Error(root.localizedMessage ?: "Failed to load device"))
                    }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiState.Loading)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val selectedDeviceAuditLogs: StateFlow<UiState<List<AuditLogRemoteDto>>> =
        _selectedDeviceId.flatMapLatest { devId ->
            if (devId.isBlank()) {
                flowOf<UiState<List<AuditLogRemoteDto>>>(UiState.Success(emptyList()))
            } else {
                remoteRepo.observeAuditLogs(devId, currentUserId)
                    .map<List<AuditLogRemoteDto>, UiState<List<AuditLogRemoteDto>>> { UiState.Success(it) }
                    .catch { error ->
                        val fsErr = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (fsErr == null && error is CancellationException) throw error
                        val root = fsErr ?: error
                        Log.w(TAG, "Error observing audit logs", root)
                        emit(UiState.Error(root.localizedMessage ?: "Failed to load audit logs"))
                    }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiState.Loading)

    private val _verifyState = MutableStateFlow<RecoveryVerifyOutcome?>(null)
    val verifyState: StateFlow<RecoveryVerifyOutcome?> = _verifyState.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    fun selectDevice(deviceId: String) {
        _selectedDeviceId.value = deviceId
    }

    fun clearVerifyState() {
        _verifyState.value = null
    }

    fun clearActionMessage() {
        _actionMessage.value = null
    }

    fun syncCurrentDeviceToCloud(settings: UserSettings) {
        viewModelScope.launch {
            _isBusy.value = true
            val (deviceId, recoveryCode) = prefsRepo.ensureDeviceIdentityInitialized()
            val res = remoteRepo.registerOrSyncOwnDevice(
                deviceId = deviceId,
                deviceName = settings.deviceName,
                wakeWordLabel = settings.wakeWordLabel,
                voiceMode = settings.voiceMode,
                ringtoneId = settings.ringtoneId,
                recoveryCode = recoveryCode,
                locationSharingEnabled = settings.locationSharingEnabled,
                onlineStatus = "ONLINE"
            )
            if (res.isSuccess) {
                prefsRepo.setLastSyncedUid(currentUserId)
                _actionMessage.value = "Device protected & synced to cloud"
            } else {
                _actionMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Cloud sync failed"
            }
            _isBusy.value = false
        }
    }

    fun rotateAndSyncRecoveryCode(oldLookupKey: String, deviceId: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val newCode = prefsRepo.rotateLocalRecoveryCode()
            val res = remoteRepo.rotateRecoveryCodeOnServer(deviceId, oldLookupKey, newCode)
            _actionMessage.value = if (res.isSuccess) {
                "New recovery code issued & old code revoked"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Failed to rotate code on cloud"
            }
            _isBusy.value = false
        }
    }

    fun verifyRecoveryCode(rawCode: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val outcome = remoteRepo.verifyAndLinkLostDevice(rawCode)
            _verifyState.value = outcome
            if (outcome is RecoveryVerifyOutcome.Success) {
                _selectedDeviceId.value = outcome.device.id
            }
            _isBusy.value = false
        }
    }

    fun sendRemoteAlert(device: DeviceRemoteDto, command: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = remoteRepo.sendRemoteAlertCommand(device, command)
            if (res.isFailure) {
                _actionMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Command failed"
            }
            _isBusy.value = false
        }
    }

    fun unlinkDevice(device: DeviceRemoteDto) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = if (device.ownerUid == currentUserId) {
                remoteRepo.unlinkAndRemoveDevice(device.id, device.activeLookupKey)
            } else {
                remoteRepo.unlinkHelperFromDevice(device.id)
            }
            if (res.isSuccess && _selectedDeviceId.value == device.id) {
                _selectedDeviceId.value = ""
            }
            _isBusy.value = false
        }
    }

    private companion object {
        const val TAG = "RemoteRecoveryVM"
    }
}
