package com.example.core.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.annotation.RawRes
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

enum class VoiceMode {
    MALE,
    FEMALE,
    RINGTONE,
    CUSTOM;

    companion object {
        fun fromRaw(raw: String?): VoiceMode =
            entries.firstOrNull { it.name == raw } ?: MALE
    }
}

enum class RingtoneId(val id: String, @RawRes val resId: Int) {
    BEACON_PULSE("beacon_pulse", R.raw.ringtone_beacon_pulse),
    CHIME_ALERT("chime_alert", R.raw.ringtone_chime_alert),
    RADAR_SONAR("radar_sonar", R.raw.ringtone_radar_sonar);

    companion object {
        fun fromId(raw: String?): RingtoneId =
            entries.firstOrNull { it.id == raw } ?: BEACON_PULSE
    }
}

/**
 * Plays bundled offline audio responses ("أنا هنا، أنا هنا" male/female recordings or ringtones)
 * continuously until manually stopped, or once for sound preview/testing.
 */
object AlertAudioPlayer {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaPlayer: MediaPlayer? = null
    private var audioTrack: AudioTrack? = null
    private var loopJob: Job? = null

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _isLoopingAlert = MutableStateFlow(false)
    val isLoopingAlert: StateFlow<Boolean> = _isLoopingAlert.asStateFlow()

    fun customVoiceFile(context: Context): File =
        File(context.filesDir, "custom_alert_response.pcm")

    fun hasCustomVoice(context: Context): Boolean {
        val f = customVoiceFile(context)
        return f.exists() && f.length() > 3200L
    }

    fun startRepeatingAlert(
        context: Context,
        voiceMode: VoiceMode,
        ringtoneId: RingtoneId,
        vibrate: Boolean = true,
        customRingtoneUri: String? = null
    ) {
        stop()
        val appCtx = context.applicationContext
        _isLoopingAlert.value = true
        _isPlaying.value = true

        boostAlarmVolumeIfPermitted(appCtx)
        if (vibrate) startVibrationPulse(appCtx)

        if (voiceMode == VoiceMode.CUSTOM && hasCustomVoice(appCtx)) {
            loopJob = scope.launch(Dispatchers.IO) {
                while (isActive) {
                    playCustomPcmOnce(appCtx)
                    delay(450)
                }
            }
        } else {
            if (voiceMode == VoiceMode.RINGTONE && !customRingtoneUri.isNullOrBlank()) {
                playMediaUri(appCtx, Uri.parse(customRingtoneUri), looping = true)
            } else {
                val resId = resolveRawResource(voiceMode, ringtoneId)
                playMediaResource(appCtx, resId, looping = true)
            }
        }
    }

    fun previewSound(
        context: Context,
        voiceMode: VoiceMode,
        ringtoneId: RingtoneId,
        customRingtoneUri: String? = null
    ) {
        stop()
        val appCtx = context.applicationContext
        _isLoopingAlert.value = false
        _isPlaying.value = true

        if (voiceMode == VoiceMode.CUSTOM && hasCustomVoice(appCtx)) {
            loopJob = scope.launch(Dispatchers.IO) {
                playCustomPcmOnce(appCtx)
                _isPlaying.value = false
            }
        } else {
            if (voiceMode == VoiceMode.RINGTONE && !customRingtoneUri.isNullOrBlank()) {
                playMediaUri(appCtx, Uri.parse(customRingtoneUri), looping = false)
            } else {
                val resId = resolveRawResource(voiceMode, ringtoneId)
                playMediaResource(appCtx, resId, looping = false)
            }
        }
    }

    fun stop(context: Context? = null) {
        loopJob?.cancel()
        loopJob = null

        try {
            mediaPlayer?.let { mp ->
                if (mp.isPlaying) mp.stop()
                mp.reset()
                mp.release()
            }
        } catch (_: Exception) {
        }
        mediaPlayer = null

        try {
            audioTrack?.let { at ->
                at.stop()
                at.release()
            }
        } catch (_: Exception) {
        }
        audioTrack = null

        context?.let { stopVibration(it.applicationContext) }
        _isPlaying.value = false
        _isLoopingAlert.value = false
    }

    @RawRes
    private fun resolveRawResource(voiceMode: VoiceMode, ringtoneId: RingtoneId): Int {
        return when (voiceMode) {
            VoiceMode.MALE -> R.raw.voice_male_here
            VoiceMode.FEMALE -> R.raw.voice_female_here
            VoiceMode.RINGTONE -> ringtoneId.resId
            VoiceMode.CUSTOM -> R.raw.voice_male_here
        }
    }

    private fun playMediaUri(context: Context, uri: Uri, looping: Boolean) {
        try {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            val mp = MediaPlayer()
            mp.setAudioAttributes(attrs)
            mp.setDataSource(context, uri)
            mp.isLooping = looping
            mp.setOnCompletionListener {
                if (!looping) stop(context)
            }
            mp.setOnErrorListener { _, _, _ ->
                stop(context)
                true
            }
            mediaPlayer = mp
            mp.setOnPreparedListener {
                if (mediaPlayer === mp) mp.start() else mp.release()
            }
            mp.prepareAsync()
        } catch (_: Exception) {
            stop(context)
        }
    }

    private fun playMediaResource(context: Context, @RawRes resId: Int, looping: Boolean) {
        try {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()

            val mp = MediaPlayer.create(context, resId, attrs, 0)
            if (mp == null) {
                _isPlaying.value = false
                _isLoopingAlert.value = false
                return
            }
            mp.isLooping = looping
            mp.setOnCompletionListener {
                if (!looping) {
                    stop(context)
                }
            }
            mp.setOnErrorListener { _, _, _ ->
                stop(context)
                true
            }
            mediaPlayer = mp
            mp.start()
        } catch (_: Exception) {
            stop(context)
        }
    }

    private fun playCustomPcmOnce(context: Context) {
        val file = customVoiceFile(context)
        if (!file.exists()) return
        try {
            val bytes = file.readBytes()
            if (bytes.isEmpty()) return
            val minBuf = AudioTrack.getMinBufferSize(
                AcousticKeywordEngine.SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(AcousticKeywordEngine.SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(maxOf(minBuf, bytes.size))
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            audioTrack = track
            track.write(bytes, 0, bytes.size)
            track.play()
            val durationMs = (bytes.size.toLong() * 1000L) / (AcousticKeywordEngine.SAMPLE_RATE * 2L)
            Thread.sleep(durationMs.coerceIn(200L, 6000L))
            track.stop()
            track.release()
            if (audioTrack === track) audioTrack = null
        } catch (_: Exception) {
        }
    }

    private fun boostAlarmVolumeIfPermitted(context: Context) {
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            val current = am.getStreamVolume(AudioManager.STREAM_ALARM)
            if (current < (maxVol * 0.8f).toInt()) {
                am.setStreamVolume(AudioManager.STREAM_ALARM, (maxVol * 0.85f).toInt().coerceAtLeast(1), 0)
            }
        } catch (_: SecurityException) {
            // Do Not Disturb policy may prevent volume adjustment; play safely at current level.
        } catch (_: Exception) {
        }
    }

    private fun startVibrationPulse(context: Context) {
        try {
            val pattern = longArrayOf(0, 400, 350, 400, 700)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION")
                val v = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v?.vibrate(VibrationEffect.createWaveform(pattern, 0))
                } else {
                    @Suppress("DEPRECATION")
                    v?.vibrate(pattern, 0)
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun stopVibration(context: Context) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.cancel()
            } else {
                @Suppress("DEPRECATION")
                val v = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                v?.cancel()
            }
        } catch (_: Exception) {
        }
    }
}
