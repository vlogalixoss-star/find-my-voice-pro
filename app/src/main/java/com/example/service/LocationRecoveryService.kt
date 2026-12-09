package com.example.service

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.FindMyVoiceApp
import com.example.MainActivity
import com.example.R
import com.example.core.audio.AlertAudioPlayer
import com.example.core.audio.RingtoneId
import com.example.core.audio.VoiceMode
import com.example.core.network.NetworkMonitor
import com.example.data.local.AlertHistoryEntity
import com.example.data.local.AppDatabase
import com.example.data.local.CachedLocationEntity
import com.example.data.local.UserPreferencesRepository
import com.example.data.remote.RemoteRecoveryRepository
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Separated Foreground Service (location) for balanced-battery GPS recovery updates,
 * offline location caching with reconnect flush, and remote alert command execution.
 */
class LocationRecoveryService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var prefsRepo: UserPreferencesRepository
    private lateinit var db: AppDatabase
    private lateinit var remoteRepo: RemoteRecoveryRepository
    private lateinit var fusedClient: FusedLocationProviderClient

    private var locationCallback: LocationCallback? = null
    private var networkJob: Job? = null
    private var commandListenerJob: Job? = null
    private var lastHandledNonce: String = ""

    override fun onCreate() {
        super.onCreate()
        prefsRepo = UserPreferencesRepository(applicationContext)
        db = AppDatabase.getInstance(applicationContext)
        remoteRepo = RemoteRecoveryRepository(applicationContext)
        fusedClient = LocationServices.getFusedLocationProviderClient(applicationContext)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopTrackingAndRelease()
            stopSelf()
            return START_NOT_STICKY
        }

        val hasFine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) {
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        _isRunning.value = true
        startLocationUpdates()
        startNetworkReconnectFlush()
        startRemoteCommandObserver()
        return START_STICKY
    }

    private fun startLocationUpdates() {
        if (locationCallback != null) return
        val request = LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 60_000L)
            .setMinUpdateIntervalMillis(30_000L)
            .setMinUpdateDistanceMeters(25f)
            .build()

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                handleNewLocation(loc)
            }
        }
        locationCallback = callback
        try {
            @Suppress("MissingPermission")
            fusedClient.requestLocationUpdates(request, callback, Looper.getMainLooper())
            @Suppress("MissingPermission")
            fusedClient.lastLocation.addOnSuccessListener { loc ->
                if (loc != null) handleNewLocation(loc)
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Location permission revoked", e)
            stopSelf()
        }
    }

    private fun handleNewLocation(location: Location) {
        serviceScope.launch {
            val settings = prefsRepo.settingsFlow.first()
            val deviceId = settings.deviceId
            if (deviceId.isBlank() || !settings.locationSharingEnabled) return@launch

            val online = NetworkMonitor.isOnline(applicationContext)
            val user = Firebase.auth.currentUser
            if (online && user != null) {
                val res = remoteRepo.updateDeviceLocation(
                    deviceId = deviceId,
                    lat = location.latitude,
                    lng = location.longitude,
                    accuracyMeters = location.accuracy.toDouble(),
                    onlineStatus = "ONLINE"
                )
                db.cachedLocationDao().upsertLocation(
                    CachedLocationEntity(
                        deviceId = deviceId,
                        latitude = location.latitude,
                        longitude = location.longitude,
                        accuracyMeters = location.accuracy,
                        capturedAtEpochMs = System.currentTimeMillis(),
                        pendingSync = res.isFailure
                    )
                )
            } else {
                // Offline: store honestly in local Room cache for sync upon reconnection
                db.cachedLocationDao().upsertLocation(
                    CachedLocationEntity(
                        deviceId = deviceId,
                        latitude = location.latitude,
                        longitude = location.longitude,
                        accuracyMeters = location.accuracy,
                        capturedAtEpochMs = System.currentTimeMillis(),
                        pendingSync = true
                    )
                )
            }
        }
    }

    private fun startNetworkReconnectFlush() {
        networkJob?.cancel()
        networkJob = serviceScope.launch {
            NetworkMonitor.observeOnline(applicationContext).collect { isOnline ->
                if (!isOnline) return@collect
                val settings = prefsRepo.settingsFlow.first()
                val deviceId = settings.deviceId
                if (deviceId.isBlank() || !settings.locationSharingEnabled) return@collect
                if (Firebase.auth.currentUser == null) return@collect

                val cached = db.cachedLocationDao().getLocation(deviceId)
                if (cached != null && cached.pendingSync) {
                    val res = remoteRepo.updateDeviceLocation(
                        deviceId = deviceId,
                        lat = cached.latitude,
                        lng = cached.longitude,
                        accuracyMeters = cached.accuracyMeters.toDouble(),
                        onlineStatus = "ONLINE"
                    )
                    if (res.isSuccess) {
                        db.cachedLocationDao().upsertLocation(cached.copy(pendingSync = false))
                    }
                } else {
                    remoteRepo.setDeviceOnlineStatus(deviceId, "ONLINE")
                }
            }
        }
    }

    private fun startRemoteCommandObserver() {
        commandListenerJob?.cancel()
        commandListenerJob = serviceScope.launch {
            val settings = prefsRepo.settingsFlow.first()
            val deviceId = settings.deviceId
            if (deviceId.isBlank() || Firebase.auth.currentUser == null) return@launch

            try {
                remoteRepo.observeDevice(deviceId).collect { device ->
                    if (device == null) return@collect
                    val nonce = device.remoteAlertNonce
                    if (nonce.isBlank() || nonce == lastHandledNonce) return@collect
                    if (device.remoteAlertStatus != "PENDING" && device.remoteAlertCommand != "STOP") {
                        return@collect
                    }

                    lastHandledNonce = nonce
                    val curSettings = prefsRepo.settingsFlow.first()
                    when (device.remoteAlertCommand) {
                        "PLAY_MALE" -> {
                            AlertAudioPlayer.startRepeatingAlert(
                                applicationContext,
                                VoiceMode.MALE,
                                curSettings.ringtoneId,
                                curSettings.vibrateOnAlert
                            )
                            remoteRepo.acknowledgeRemoteCommand(deviceId, "PLAYING")
                            logRemoteExec("Remote Male Voice Alert Played", "Command executed on device")
                        }
                        "PLAY_FEMALE" -> {
                            AlertAudioPlayer.startRepeatingAlert(
                                applicationContext,
                                VoiceMode.FEMALE,
                                curSettings.ringtoneId,
                                curSettings.vibrateOnAlert
                            )
                            remoteRepo.acknowledgeRemoteCommand(deviceId, "PLAYING")
                            logRemoteExec("Remote Female Voice Alert Played", "Command executed on device")
                        }
                        "PLAY_RINGTONE" -> {
                            AlertAudioPlayer.startRepeatingAlert(
                                applicationContext,
                                VoiceMode.RINGTONE,
                                RingtoneId.fromId(device.ringtoneId),
                                curSettings.vibrateOnAlert,
                                curSettings.customRingtoneUri
                            )
                            remoteRepo.acknowledgeRemoteCommand(deviceId, "PLAYING")
                            logRemoteExec("Remote Ringtone Alert Played", "Command executed on device")
                        }
                        "STOP" -> {
                            AlertAudioPlayer.stop(applicationContext)
                            remoteRepo.acknowledgeRemoteCommand(deviceId, "STOPPED")
                            logRemoteExec("Remote Alert Stopped", "Stopped via authorized remote controller")
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Remote command observer stopped: ${e.message}")
            }
        }
    }

    private suspend fun logRemoteExec(title: String, detail: String) {
        db.alertHistoryDao().insertEvent(
            AlertHistoryEntity(
                eventType = "REMOTE_EXECUTED",
                title = title,
                detail = detail,
                source = "REMOTE"
            )
        )
    }

    private fun stopTrackingAndRelease() {
        _isRunning.value = false
        locationCallback?.let { fusedClient.removeLocationUpdates(it) }
        locationCallback = null
        networkJob?.cancel()
        commandListenerJob?.cancel()
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopPending = PendingIntent.getService(
            this,
            11,
            Intent(this, LocationRecoveryService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, FindMyVoiceApp.CHANNEL_LOCATION_RECOVERY)
            .setContentTitle(getString(R.string.notif_recovery_title))
            .setContentText(getString(R.string.notif_recovery_body))
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setOngoing(true)
            .setContentIntent(openApp)
            .addAction(0, getString(R.string.action_stop_sync), stopPending)
            .build()
    }

    override fun onDestroy() {
        stopTrackingAndRelease()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "LocationRecoveryService"
        private const val NOTIFICATION_ID = 4102
        const val ACTION_START = "com.example.action.START_LOCATION_RECOVERY"
        const val ACTION_STOP = "com.example.action.STOP_LOCATION_RECOVERY"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, LocationRecoveryService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, LocationRecoveryService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
