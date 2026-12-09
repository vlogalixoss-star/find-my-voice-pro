package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.FindMyVoiceApp
import com.example.MainActivity
import com.example.R
import com.example.core.audio.AcousticKeywordEngine
import com.example.core.audio.AlertAudioPlayer
import com.example.data.local.AlertHistoryEntity
import com.example.data.local.AppDatabase
import com.example.data.local.UserPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.max

enum class ListeningEngineState {
    IDLE,
    LISTENING,
    ALERT_TRIGGERED,
    NO_TEMPLATES,
    MIC_UNAVAILABLE,
    PERMISSION_DENIED
}

/**
 * Dedicated Android 14+ Foreground Service (microphone) for offline continuous wake-word detection.
 * Runs AudioRecord -> MFCC -> VAD -> DTW locally without SpeechRecognizer or network usage.
 */
class VoiceListeningService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var listenJob: Job? = null
    private var audioRecord: AudioRecord? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var audioExecutor: ExecutorService? = null

    private lateinit var prefsRepo: UserPreferencesRepository
    private lateinit var db: AppDatabase

    override fun onCreate() {
        super.onCreate()
        prefsRepo = UserPreferencesRepository(applicationContext)
        db = AppDatabase.getInstance(applicationContext)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_SERVICE -> {
                stopListeningAndRelease()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_STOP_ALERT -> {
                AlertAudioPlayer.stop(applicationContext)
                serviceScope.launch {
                    val settings = prefsRepo.settingsFlow.first()
                    updateNotification(
                        title = getString(R.string.notif_listening_title),
                        text = getString(R.string.notif_listening_body, settings.wakeWordLabel),
                        isAlert = false
                    )
                    if (_state.value == ListeningEngineState.ALERT_TRIGGERED) {
                        _state.value = ListeningEngineState.LISTENING
                    }
                    db.alertHistoryDao().insertEvent(
                        AlertHistoryEntity(
                            eventType = "ALERT_STOPPED",
                            title = "Alert Stopped",
                            detail = "Stopped manually from notification/UI",
                            source = "LOCAL"
                        )
                    )
                }
                return START_STICKY
            }
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            _state.value = ListeningEngineState.PERMISSION_DENIED
            stopSelf()
            return START_NOT_STICKY
        }

        val initialNotification = buildNotification(
            title = getString(R.string.notif_listening_title),
            text = getString(R.string.notif_listening_starting),
            isAlert = false
        )
        startForegroundCompat(NOTIFICATION_ID, initialNotification)

        if (listenJob?.isActive != true) {
            startListeningLoop()
        }
        return START_STICKY
    }

    private fun startForegroundCompat(id: Int, notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            startForeground(
                id,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(id, notification)
        }
    }

    private fun startListeningLoop() {
        acquireWakeLock()
        // Dedicated high-priority audio thread: no jitter from the shared worker pool.
        val executor = Executors.newSingleThreadExecutor { r ->
            Thread({
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO)
                r.run()
            }, "FindMyVoice-Audio")
        }
        audioExecutor = executor
        listenJob = serviceScope.launch(executor.asCoroutineDispatcher()) {
            prefsRepo.setListeningRequested(true)

            val settings = prefsRepo.settingsFlow.first()
            // Settings are cached in memory so the audio loop never waits on DataStore.
            val settingsRef = AtomicReference(settings)
            launch(Dispatchers.Default) {
                prefsRepo.settingsFlow.collect { settingsRef.set(it) }
            }
            val storedTemplates = db.wakeWordTemplateDao().getAllTemplates()
            val templates = storedTemplates.map { it.decodeFrames() }.filter { it.isNotEmpty() }

            if (templates.isEmpty()) {
                _state.value = ListeningEngineState.NO_TEMPLATES
                prefsRepo.setListeningRequested(false)
                stopListeningAndRelease()
                stopSelf()
                return@launch
            }

            updateNotification(
                title = getString(R.string.notif_listening_title),
                text = getString(R.string.notif_listening_body, settings.wakeWordLabel),
                isAlert = false
            )

            val sampleRate = AcousticKeywordEngine.SAMPLE_RATE
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val bufferSize = max(minBuf * 2, AcousticKeywordEngine.FRAME_SIZE * 8)

            val recorder = try {
                @Suppress("MissingPermission")
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )
            } catch (e: SecurityException) {
                Log.e(TAG, "Microphone permission missing", e)
                _state.value = ListeningEngineState.PERMISSION_DENIED
                stopSelf()
                return@launch
            } catch (e: Exception) {
                Log.e(TAG, "AudioRecord init failed", e)
                _state.value = ListeningEngineState.MIC_UNAVAILABLE
                stopSelf()
                return@launch
            }

            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                _state.value = ListeningEngineState.MIC_UNAVAILABLE
                stopSelf()
                return@launch
            }

            audioRecord = recorder
            try {
                recorder.startRecording()
            } catch (e: Exception) {
                Log.e(TAG, "startRecording failed", e)
                _state.value = ListeningEngineState.MIC_UNAVAILABLE
                stopListeningAndRelease()
                stopSelf()
                return@launch
            }

            _state.value = ListeningEngineState.LISTENING
            val hopSamples = AcousticKeywordEngine.HOP_SIZE
            val frameSamples = AcousticKeywordEngine.FRAME_SIZE
            val readChunk = ShortArray(hopSamples)
            val rollingPcm = ShortArray(frameSamples)
            var rollingFill = 0

            val mfccWindow = ArrayDeque<FloatArray>(190)
            val dbWindow = ArrayDeque<Float>(190)
            var noiseFloorDb = -60f
            var frameCounter = 0
            val noiseMel = FloatArray(AcousticKeywordEngine.NUM_MEL_BANDS)
            var noiseMelFrames = 0
            var nextEvalFrame = 0
            var consecutiveEmptyReads = 0
            var lastTriggerEpochMs = 0L
            var previousRmsDb = -90f
            var firstClapMs = 0L
            var lastClapCandidateMs = 0L

            while (isActive) {
                val read = recorder.read(readChunk, 0, hopSamples)
                if (read <= 0) {
                    consecutiveEmptyReads++
                    if (consecutiveEmptyReads > 40) {
                        _state.value = ListeningEngineState.MIC_UNAVAILABLE
                        break
                    }
                    continue
                }
                consecutiveEmptyReads = 0

                // Shift rolling 25ms frame buffer
                if (rollingFill < frameSamples) {
                    val toCopy = minOf(read, frameSamples - rollingFill)
                    System.arraycopy(readChunk, 0, rollingPcm, rollingFill, toCopy)
                    rollingFill += toCopy
                    if (rollingFill < frameSamples) continue
                } else {
                    System.arraycopy(rollingPcm, hopSamples, rollingPcm, 0, frameSamples - hopSamples)
                    System.arraycopy(readChunk, 0, rollingPcm, frameSamples - hopSamples, hopSamples)
                }

                val rmsDb = AcousticKeywordEngine.computeFrameRmsDb(rollingPcm)
                val zcr = AcousticKeywordEngine.computeZeroCrossingRate(rollingPcm)
                _liveAudioLevelDb.value = rmsDb

                // Ambient noise floor: learned fast during the first 0.5 s, then tracked so that
                // it falls quickly but rises slowly (a distant quiet voice is not treated as noise).
                noiseFloorDb = if (frameCounter < 50) {
                    if (frameCounter == 0) rmsDb else 0.9f * noiseFloorDb + 0.1f * rmsDb
                } else {
                    AcousticKeywordEngine.updateNoiseFloor(noiseFloorDb, rmsDb)
                }

                // Convert to FloatArray for MFCC extraction
                val floatFrame = FloatArray(frameSamples) { i -> rollingPcm[i] / 32768f }
                val mel = AcousticKeywordEngine.computeMelPower(floatFrame)
                // Track the ambient noise spectrum on quiet frames and subtract it from the live voice
                if (frameCounter < 30 || rmsDb < noiseFloorDb + 4f) {
                    val alpha = if (noiseMelFrames == 0) 1f else if (noiseMelFrames < 30) 0.15f else 0.03f
                    AcousticKeywordEngine.updateNoiseMel(noiseMel, mel, alpha)
                    noiseMelFrames++
                }
                val mfcc = AcousticKeywordEngine.mfccFromMelPower(
                    mel,
                    if (noiseMelFrames >= 20) noiseMel else null
                )

                if (mfccWindow.size >= 175) {
                    mfccWindow.removeFirst()
                    dbWindow.removeFirst()
                }
                mfccWindow.addLast(mfcc)
                dbWindow.addLast(rmsDb)
                frameCounter++

                // Offline double-clap detection using the microphone stream.
                val nowMs = System.currentTimeMillis()
                if (firstClapMs != 0L && nowMs - firstClapMs > 1000L) {
                    firstClapMs = 0L
                }

                val clapThreshold = max(-36f, noiseFloorDb + 14f)
                val clapPeak = rmsDb >= clapThreshold &&
                    zcr >= 0.28f &&
                    rmsDb - previousRmsDb >= 4.0f

                if (clapPeak &&
                    nowMs - lastClapCandidateMs >= 220L &&
                    !AlertAudioPlayer.isLoopingAlert.value &&
                    nowMs - lastTriggerEpochMs > 4000L
                ) {
                    if (firstClapMs != 0L && nowMs - firstClapMs in 220L..1000L) {
                        firstClapMs = 0L
                        lastTriggerEpochMs = nowMs
                        val clapSettings = settingsRef.get()
                        _state.value = ListeningEngineState.ALERT_TRIGGERED
                        AlertAudioPlayer.startRepeatingAlert(
                            context = applicationContext,
                            voiceMode = clapSettings.voiceMode,
                            ringtoneId = clapSettings.ringtoneId,
                            vibrate = clapSettings.vibrateOnAlert,
                            customRingtoneUri = clapSettings.customRingtoneUri
                        )
                        updateNotification(
                            title = getString(R.string.notif_alert_title),
                            text = "تم العثور على الهاتف بالتصفيق",
                            isAlert = true
                        )
                        db.alertHistoryDao().insertEvent(
                            AlertHistoryEntity(
                                eventType = "CLAP_DETECTED",
                                title = "Phone Found by Double Clap",
                                detail = "Offline double-clap detection",
                                source = "LOCAL"
                            )
                        )
                        mfccWindow.clear()
                        dbWindow.clear()
                    } else {
                        firstClapMs = nowMs
                    }
                    lastClapCandidateMs = nowMs
                }
                previousRmsDb = rmsDb

                // Evaluate every 40ms (4 frames) when not currently alerting, with 4s cooldown
                if (frameCounter >= nextEvalFrame &&
                    !AlertAudioPlayer.isLoopingAlert.value &&
                    nowMs - lastTriggerEpochMs > 4000L
                ) {
                    val liveSettings = settingsRef.get()
                    val result = AcousticKeywordEngine.matchAgainstTemplates(
                        liveWindowFrames = mfccWindow.toList(),
                        liveWindowDb = dbWindow.toList(),
                        templates = templates,
                        sensitivity = liveSettings.sensitivity,
                        noiseFloorDb = noiseFloorDb
                    )
                    _lastMatchConfidence.value = result.confidence
                    // Check often while speech is present, less often in silence / clearly different sounds
                    nextEvalFrame = frameCounter + when {
                        result.rmsDb < noiseFloorDb + 6f -> 8
                        result.confidence < 0.15f -> 6
                        else -> 4
                    }
                    if (result.matched) {
                        lastTriggerEpochMs = nowMs
                        _state.value = ListeningEngineState.ALERT_TRIGGERED
                        AlertAudioPlayer.startRepeatingAlert(
                            context = applicationContext,
                            voiceMode = liveSettings.voiceMode,
                            ringtoneId = liveSettings.ringtoneId,
                            vibrate = liveSettings.vibrateOnAlert,
                            customRingtoneUri = liveSettings.customRingtoneUri
                        )
                        updateNotification(
                            title = getString(R.string.notif_alert_title),
                            text = getString(R.string.notif_alert_body, liveSettings.wakeWordLabel),
                            isAlert = true
                        )
                        db.alertHistoryDao().insertEvent(
                            AlertHistoryEntity(
                                eventType = "VOICE_DETECTED",
                                title = "Wake Word Detected: ${liveSettings.wakeWordLabel}",
                                detail = "Confidence ${(result.confidence * 100).toInt()}% • Mode ${liveSettings.voiceMode.name}",
                                source = "LOCAL"
                            )
                        )
                        mfccWindow.clear()
                        dbWindow.clear()
                    }
                }
            }
        }
    }

    private fun acquireWakeLock() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FindMyVoicePro:MicWakeLock").apply {
                setReferenceCounted(false)
                acquire(4 * 60 * 60 * 1000L) // Safety 4-hour cap; renewed on service restart
            }
        } catch (_: Exception) {
        }
    }

    private fun stopListeningAndRelease() {
        listenJob?.cancel()
        listenJob = null
        audioExecutor?.shutdown()
        audioExecutor = null

        try {
            audioRecord?.let { rec ->
                if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    rec.stop()
                }
                rec.release()
            }
        } catch (_: Exception) {
        }
        audioRecord = null

        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {
        }
        wakeLock = null

        AlertAudioPlayer.stop(applicationContext)
        _liveAudioLevelDb.value = -90f
        _state.value = ListeningEngineState.IDLE
        CoroutineScope(Dispatchers.IO).launch {
            prefsRepo.setListeningRequested(false)
        }
    }

    private fun updateNotification(title: String, text: String, isAlert: Boolean) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.notify(NOTIFICATION_ID, buildNotification(title, text, isAlert))
    }

    private fun buildNotification(title: String, text: String, isAlert: Boolean): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopServicePending = PendingIntent.getService(
            this,
            1,
            Intent(this, VoiceListeningService::class.java).apply { action = ACTION_STOP_SERVICE },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopAlertPending = PendingIntent.getService(
            this,
            2,
            Intent(this, VoiceListeningService::class.java).apply { action = ACTION_STOP_ALERT },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val channel = if (isAlert) {
            FindMyVoiceApp.CHANNEL_ACTIVE_ALERT
        } else {
            FindMyVoiceApp.CHANNEL_VOICE_LISTENING
        }

        val builder = NotificationCompat.Builder(this, channel)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .setPriority(if (isAlert) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_LOW)

        if (isAlert) {
            builder.addAction(0, getString(R.string.action_stop_alert), stopAlertPending)
        }
        builder.addAction(0, getString(R.string.action_stop_listening), stopServicePending)
        return builder.build()
    }

    override fun onDestroy() {
        stopListeningAndRelease()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "VoiceListeningService"
        private const val NOTIFICATION_ID = 4101
        const val ACTION_START = "com.example.action.START_VOICE_LISTENING"
        const val ACTION_STOP_SERVICE = "com.example.action.STOP_VOICE_LISTENING"
        const val ACTION_STOP_ALERT = "com.example.action.STOP_VOICE_ALERT"

        private val _state = MutableStateFlow(ListeningEngineState.IDLE)
        val state: StateFlow<ListeningEngineState> = _state.asStateFlow()

        private val _liveAudioLevelDb = MutableStateFlow(-90f)
        val liveAudioLevelDb: StateFlow<Float> = _liveAudioLevelDb.asStateFlow()

        private val _lastMatchConfidence = MutableStateFlow(0f)
        val lastMatchConfidence: StateFlow<Float> = _lastMatchConfidence.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, VoiceListeningService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, VoiceListeningService::class.java).apply {
                action = ACTION_STOP_SERVICE
            }
            context.startService(intent)
        }

        fun stopAlertOnly(context: Context) {
            val intent = Intent(context, VoiceListeningService::class.java).apply {
                action = ACTION_STOP_ALERT
            }
            context.startService(intent)
        }
    }
}
