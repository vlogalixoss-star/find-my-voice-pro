package com.example.ui.viewmodel

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.audio.AcousticKeywordEngine
import com.example.core.audio.AlertAudioPlayer
import com.example.core.audio.RingtoneId
import com.example.core.audio.VoiceMode
import com.example.core.network.NetworkMonitor
import com.example.data.local.AlertHistoryEntity
import com.example.data.local.AppDatabase
import com.example.data.local.AppLanguage
import com.example.data.local.CachedLocationEntity
import com.example.data.local.ThemePreference
import com.example.data.local.UserPreferencesRepository
import com.example.data.local.UserSettings
import com.example.data.local.WakeWordTemplateEntity
import com.example.service.ListeningEngineState
import com.example.service.LocationRecoveryService
import com.example.service.VoiceListeningService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max

sealed interface EnrollmentUiEvent {
    data object Idle : EnrollmentUiEvent
    data object Recording : EnrollmentUiEvent
    data class Success(val quality: Int, val durationMs: Int) : EnrollmentUiEvent
    data class Error(val failure: AcousticKeywordEngine.EnrollmentFailure) : EnrollmentUiEvent
}

class LocalVoiceViewModel(
    private val appContext: Context,
    private val prefsRepo: UserPreferencesRepository,
    private val db: AppDatabase
) : ViewModel() {

    val settings: StateFlow<UserSettings> = prefsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    val templates: StateFlow<List<WakeWordTemplateEntity>> = db.wakeWordTemplateDao().observeTemplates()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val localHistory: StateFlow<List<AlertHistoryEntity>> = db.alertHistoryDao().observeHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val isOnline: StateFlow<Boolean> = NetworkMonitor.observeOnline(appContext)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), NetworkMonitor.isOnline(appContext))

    val listeningState: StateFlow<ListeningEngineState> = VoiceListeningService.state
    val liveAudioLevelDb: StateFlow<Float> = VoiceListeningService.liveAudioLevelDb
    val lastMatchConfidence: StateFlow<Float> = VoiceListeningService.lastMatchConfidence
    val isAlertPlaying: StateFlow<Boolean> = AlertAudioPlayer.isPlaying
    val isLoopingAlert: StateFlow<Boolean> = AlertAudioPlayer.isLoopingAlert
    val isLocationSyncRunning: StateFlow<Boolean> = LocationRecoveryService.isRunning

    private val _enrollmentState = MutableStateFlow<EnrollmentUiEvent>(EnrollmentUiEvent.Idle)
    val enrollmentState: StateFlow<EnrollmentUiEvent> = _enrollmentState.asStateFlow()

    private val _enrollmentWaveform = MutableStateFlow<List<Float>>(emptyList())
    val enrollmentWaveform: StateFlow<List<Float>> = _enrollmentWaveform.asStateFlow()

    private val _isRecordingCustomVoice = MutableStateFlow(false)
    val isRecordingCustomVoice: StateFlow<Boolean> = _isRecordingCustomVoice.asStateFlow()

    private val _hasCustomVoice = MutableStateFlow(AlertAudioPlayer.hasCustomVoice(appContext))
    val hasCustomVoice: StateFlow<Boolean> = _hasCustomVoice.asStateFlow()

    private val _liveTestRunning = MutableStateFlow(false)
    val liveTestRunning: StateFlow<Boolean> = _liveTestRunning.asStateFlow()

    private val _liveTestDb = MutableStateFlow(-70f)
    val liveTestDb: StateFlow<Float> = _liveTestDb.asStateFlow()

    private val _liveTestConfidence = MutableStateFlow(0f)
    val liveTestConfidence: StateFlow<Float> = _liveTestConfidence.asStateFlow()

    private val _liveTestMatched = MutableStateFlow(false)
    val liveTestMatched: StateFlow<Boolean> = _liveTestMatched.asStateFlow()

    private val _cachedLocation = MutableStateFlow<CachedLocationEntity?>(null)
    val cachedLocation: StateFlow<CachedLocationEntity?> = _cachedLocation.asStateFlow()

    private var recordJob: Job? = null
    private var liveTestJob: Job? = null

    init {
        viewModelScope.launch {
            val (devId, _) = prefsRepo.ensureDeviceIdentityInitialized()
            db.cachedLocationDao().observeLocation(devId).collect { loc ->
                _cachedLocation.value = loc
            }
        }
    }

    suspend fun getDecryptedRecoveryCode(): String = prefsRepo.getDecryptedRecoveryCode()

    suspend fun rotateLocalCodeOnly(): String = prefsRepo.rotateLocalRecoveryCode()

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch { prefsRepo.setLanguage(language) }
    }

    fun setThemePreference(theme: ThemePreference) {
        viewModelScope.launch { prefsRepo.setThemePreference(theme) }
    }

    fun setLowPowerVisuals(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setLowPowerVisuals(enabled) }
    }

    fun setWakeWordLabel(label: String) {
        viewModelScope.launch { prefsRepo.setWakeWordLabel(label) }
    }

    fun setSensitivity(value: Int) {
        viewModelScope.launch { prefsRepo.setSensitivity(value) }
    }

    fun setVoiceMode(mode: VoiceMode) {
        viewModelScope.launch { prefsRepo.setVoiceMode(mode) }
    }

    fun setRingtoneId(ringtoneId: RingtoneId) {
        viewModelScope.launch { prefsRepo.setRingtoneId(ringtoneId) }
    }

    fun setCustomRingtoneUri(uri: String?) {
        viewModelScope.launch { prefsRepo.setCustomRingtoneUri(uri) }
    }

    fun setVibrateOnAlert(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setVibrateOnAlert(enabled) }
    }

    fun setDeviceName(name: String) {
        viewModelScope.launch { prefsRepo.setDeviceName(name) }
    }

    fun setLocationSharingEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setLocationSharingEnabled(enabled) }
    }

    fun setAdsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setAdsEnabled(enabled) }
    }

    fun completeOnboarding() {
        viewModelScope.launch { prefsRepo.setOnboardingCompleted(true) }
    }

    fun startListeningService() {
        VoiceListeningService.start(appContext)
    }

    fun stopListeningService() {
        VoiceListeningService.stop(appContext)
    }

    fun stopActiveAlert() {
        if (listeningState.value == ListeningEngineState.ALERT_TRIGGERED) {
            VoiceListeningService.stopAlertOnly(appContext)
        } else {
            AlertAudioPlayer.stop(appContext)
        }
    }

    fun previewSound(mode: VoiceMode, ringtone: RingtoneId) {
        AlertAudioPlayer.previewSound(appContext, mode, ringtone, settings.value.customRingtoneUri)
    }

    fun testContinuousAlert(mode: VoiceMode, ringtone: RingtoneId, vibrate: Boolean) {
        AlertAudioPlayer.startRepeatingAlert(appContext, mode, ringtone, vibrate, settings.value.customRingtoneUri)
        viewModelScope.launch {
            db.alertHistoryDao().insertEvent(
                AlertHistoryEntity(
                    eventType = "SOUND_TEST",
                    title = "Sound Test Loop (${mode.name})",
                    detail = "Manual continuous alert verification",
                    source = "LOCAL"
                )
            )
        }
    }

    fun clearLocalHistory() {
        viewModelScope.launch { db.alertHistoryDao().clearHistory() }
    }

    fun clearWakeWordSamples() {
        viewModelScope.launch {
            db.wakeWordTemplateDao().clearAll()
            _enrollmentState.value = EnrollmentUiEvent.Idle
        }
    }

    fun deleteWakeWordSample(id: Long) {
        viewModelScope.launch { db.wakeWordTemplateDao().deleteById(id) }
    }

    @SuppressLint("MissingPermission")
    fun recordWakeWordSample(wakeWordLabel: String) {
        if (recordJob?.isActive == true) return
        recordJob = viewModelScope.launch {
            _enrollmentState.value = EnrollmentUiEvent.Recording
            _enrollmentWaveform.value = emptyList()

            val pcm = withContext(Dispatchers.IO) {
                capturePcmAudio(durationMs = 1800) { amp ->
                    _enrollmentWaveform.value = (_enrollmentWaveform.value + amp).takeLast(45)
                }
            }

            if (pcm == null) {
                _enrollmentState.value = EnrollmentUiEvent.Error(AcousticKeywordEngine.EnrollmentFailure.TOO_QUIET)
                return@launch
            }

            val result = withContext(Dispatchers.Default) {
                AcousticKeywordEngine.extractTemplateFromPcm(pcm)
            }

            if (result.success) {
                val count = db.wakeWordTemplateDao().getAllTemplates().size
                val cleanLabel = wakeWordLabel.trim().ifBlank { "ياسين" }
                prefsRepo.setWakeWordLabel(cleanLabel)
                db.wakeWordTemplateDao().insertTemplate(
                    WakeWordTemplateEntity(
                        wakeWordLabel = cleanLabel,
                        sampleIndex = count + 1,
                        durationMs = result.durationMs,
                        qualityScore = result.qualityScore,
                        framesJson = WakeWordTemplateEntity.encodeFrames(result.frames)
                    )
                )
                _enrollmentState.value = EnrollmentUiEvent.Success(result.qualityScore, result.durationMs)
            } else {
                _enrollmentState.value = EnrollmentUiEvent.Error(
                    result.failureReason ?: AcousticKeywordEngine.EnrollmentFailure.NO_SPEECH_DETECTED
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun recordCustomVoiceResponse() {
        if (_isRecordingCustomVoice.value) return
        viewModelScope.launch {
            _isRecordingCustomVoice.value = true
            val pcm = withContext(Dispatchers.IO) {
                capturePcmAudio(durationMs = 2500) {}
            }
            if (pcm != null && pcm.isNotEmpty()) {
                withContext(Dispatchers.IO) {
                    val file = AlertAudioPlayer.customVoiceFile(appContext)
                    val byteBuffer = ByteBuffer.allocate(pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
                    pcm.forEach { byteBuffer.putShort(it) }
                    FileOutputStream(file).use { it.write(byteBuffer.array()) }
                }
                _hasCustomVoice.value = AlertAudioPlayer.hasCustomVoice(appContext)
                prefsRepo.setVoiceMode(VoiceMode.CUSTOM)
            }
            _isRecordingCustomVoice.value = false
        }
    }

    @SuppressLint("MissingPermission")
    fun startLiveSensitivityTest() {
        if (liveTestJob?.isActive == true) return
        // Ensure foreground service isn't contending for mic simultaneously
        if (listeningState.value == ListeningEngineState.LISTENING) {
            stopListeningService()
        }
        liveTestJob = viewModelScope.launch(Dispatchers.Default) {
            _liveTestRunning.value = true
            _liveTestMatched.value = false
            val stored = db.wakeWordTemplateDao().getAllTemplates()
                .map { it.decodeFrames() }
                .filter { it.isNotEmpty() }

            val sr = AcousticKeywordEngine.SAMPLE_RATE
            val minBuf = AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val rec = try {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    sr,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    max(minBuf * 2, AcousticKeywordEngine.FRAME_SIZE * 8)
                )
            } catch (_: Exception) {
                _liveTestRunning.value = false
                return@launch
            }

            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                rec.release()
                _liveTestRunning.value = false
                return@launch
            }

            try {
                rec.startRecording()
                val hop = AcousticKeywordEngine.HOP_SIZE
                val frameLen = AcousticKeywordEngine.FRAME_SIZE
                val chunk = ShortArray(hop)
                val rolling = ShortArray(frameLen)
                var filled = 0
                val mfccWin = ArrayDeque<FloatArray>(160)
                val dbWin = ArrayDeque<Float>(160)
                var noiseFloor = -60f
                var step = 0
                val noiseMel = FloatArray(AcousticKeywordEngine.NUM_MEL_BANDS)
                var noiseMelFrames = 0

                while (isActive) {
                    val read = rec.read(chunk, 0, hop)
                    if (read <= 0) continue
                    if (filled < frameLen) {
                        val c = minOf(read, frameLen - filled)
                        System.arraycopy(chunk, 0, rolling, filled, c)
                        filled += c
                        if (filled < frameLen) continue
                    } else {
                        System.arraycopy(rolling, hop, rolling, 0, frameLen - hop)
                        System.arraycopy(chunk, 0, rolling, frameLen - hop, hop)
                    }
                    val dbVal = AcousticKeywordEngine.computeFrameRmsDb(rolling)
                    _liveTestDb.value = dbVal
                    noiseFloor = if (step < 50) {
                        if (step == 0) dbVal else 0.9f * noiseFloor + 0.1f * dbVal
                    } else {
                        AcousticKeywordEngine.updateNoiseFloor(noiseFloor, dbVal)
                    }
                    val fFrame = FloatArray(frameLen) { i -> rolling[i] / 32768f }
                    val mel = AcousticKeywordEngine.computeMelPower(fFrame)
                    if (step < 30 || dbVal < noiseFloor + 4f) {
                        val alpha = if (noiseMelFrames == 0) 1f else if (noiseMelFrames < 30) 0.15f else 0.03f
                        AcousticKeywordEngine.updateNoiseMel(noiseMel, mel, alpha)
                        noiseMelFrames++
                    }
                    val mfcc = AcousticKeywordEngine.mfccFromMelPower(
                        mel,
                        if (noiseMelFrames >= 20) noiseMel else null
                    )
                    if (mfccWin.size >= 160) {
                        mfccWin.removeFirst()
                        dbWin.removeFirst()
                    }
                    mfccWin.addLast(mfcc)
                    dbWin.addLast(dbVal)
                    step++
                    if (step % 4 == 0 && stored.isNotEmpty()) {
                        val sens = prefsRepo.settingsFlow.first().sensitivity
                        val res = AcousticKeywordEngine.matchAgainstTemplates(
                            mfccWin.toList(),
                            dbWin.toList(),
                            stored,
                            sens,
                            noiseFloor
                        )
                        _liveTestConfidence.value = res.confidence
                        if (res.matched) {
                            _liveTestMatched.value = true
                            mfccWin.clear()
                            dbWin.clear()
                        }
                    }
                }
            } finally {
                try {
                    rec.stop()
                    rec.release()
                } catch (_: Exception) {
                }
                _liveTestRunning.value = false
            }
        }
    }

    fun stopLiveSensitivityTest() {
        liveTestJob?.cancel()
        liveTestJob = null
        _liveTestRunning.value = false
    }

    fun startLocationRecoveryService() {
        LocationRecoveryService.start(appContext)
    }

    fun stopLocationRecoveryService() {
        LocationRecoveryService.stop(appContext)
    }

    @SuppressLint("MissingPermission")
    private fun capturePcmAudio(durationMs: Int, onAmplitude: (Float) -> Unit): ShortArray? {
        val sr = AcousticKeywordEngine.SAMPLE_RATE
        val totalSamples = (sr * durationMs) / 1000
        val minBuf = AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                sr,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                max(minBuf * 2, sr)
            )
        } catch (_: Exception) {
            return null
        }

        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            return null
        }

        val out = ShortArray(totalSamples)
        var offset = 0
        val buf = ShortArray(AcousticKeywordEngine.HOP_SIZE * 4)
        return try {
            rec.startRecording()
            while (offset < totalSamples) {
                val toRead = minOf(buf.size, totalSamples - offset)
                val read = rec.read(buf, 0, toRead)
                if (read <= 0) break
                System.arraycopy(buf, 0, out, offset, read)
                val db = AcousticKeywordEngine.computeFrameRmsDb(buf, 0, read)
                val normAmp = ((db + 55f) / 45f).coerceIn(0.05f, 1f)
                onAmplitude(normAmp)
                offset += read
            }
            out.copyOf(offset)
        } catch (_: Exception) {
            null
        } finally {
            try {
                rec.stop()
                rec.release()
            } catch (_: Exception) {
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopLiveSensitivityTest()
        recordJob?.cancel()
    }
}
