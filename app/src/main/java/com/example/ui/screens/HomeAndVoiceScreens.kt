package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocationSearching
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.audio.RingtoneId
import com.example.core.audio.VoiceMode
import com.example.service.ListeningEngineState
import com.example.ui.components.AdBannerSlot
import com.example.ui.components.GlassBackdrop
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassStatusPill
import com.example.ui.components.GlassTopBar
import com.example.ui.components.LuminousActionButton
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.AmberBeacon
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.EmeraldPulse
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.viewmodel.LocalVoiceViewModel

/**
 * Screen 4: Home Screen
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    viewModel: LocalVoiceViewModel,
    onOpenWakeWord: () -> Unit,
    onOpenVoiceSetup: () -> Unit,
    onOpenSoundTest: () -> Unit,
    onOpenSensitivity: () -> Unit,
    onOpenRecoveryCard: () -> Unit,
    onOpenRecoverPhone: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenHelp: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val tokens = LocalGlassTokens.current
    val context = LocalContext.current

    val ringtonePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
            }
            viewModel.setCustomRingtoneUri(uri.toString())
            viewModel.setVoiceMode(VoiceMode.RINGTONE)
        }
    }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val templates by viewModel.templates.collectAsStateWithLifecycle()
    val listeningState by viewModel.listeningState.collectAsStateWithLifecycle()
    val liveDb by viewModel.liveAudioLevelDb.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val isAlertPlaying by viewModel.isAlertPlaying.collectAsStateWithLifecycle()

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val micOk = perms[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        hasMicPermission = micOk
        if (micOk) {
            if (templates.isEmpty()) {
                onOpenWakeWord()
            } else {
                viewModel.startListeningService()
            }
        }
    }

    val isListening = listeningState == ListeningEngineState.LISTENING ||
        listeningState == ListeningEngineState.ALERT_TRIGGERED
    val isAlertActive = listeningState == ListeningEngineState.ALERT_TRIGGERED || isAlertPlaying

    val inf = rememberInfiniteTransition(label = "home_orb")
    val orbScale by inf.animateFloat(
        initialValue = 0.96f,
        targetValue = if (isListening) 1.07f else 1.01f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isListening) 950 else 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_pulse"
    )

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.appTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        color = tokens.textPrimary
                    )
                    Text(
                        text = strings.appSubtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.accentCyan
                    )
                }
                GlassStatusPill(
                    label = if (isOnline) strings.internetOnline else strings.internetOffline,
                    icon = if (isOnline) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
                    color = if (isOnline) EmeraldPulse else AmberBeacon
                )
            }

            // Hero Glass Status Card with 3D Sonic Orb & Live Acoustic Meter
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                elevated = true,
                accentBorder = when {
                    isAlertActive -> CrimsonAlert
                    isListening -> tokens.accentCyan
                    else -> null
                }
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier.size(138.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isListening && !tokens.lowPowerVisuals) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val normDb = ((liveDb + 60f) / 45f).coerceIn(0f, 1f)
                                drawCircle(
                                    color = (if (isAlertActive) CrimsonAlert else tokens.accentCyan)
                                        .copy(alpha = 0.28f + normDb * 0.35f),
                                    radius = size.minDimension * (0.44f + normDb * 0.08f),
                                    style = Stroke(width = 6f)
                                )
                            }
                        }
                        Image(
                            painter = painterResource(id = R.drawable.img_hero_sonic_orb),
                            contentDescription = strings.appTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(116.dp)
                                .scale(orbScale)
                                .clip(CircleShape)
                                .border(
                                    width = 1.5.dp,
                                    color = if (isAlertActive) CrimsonAlert else tokens.accentCyan.copy(alpha = 0.7f),
                                    shape = CircleShape
                                )
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    val statusText = when {
                        isAlertActive -> strings.statusAlertActive
                        listeningState == ListeningEngineState.LISTENING -> strings.statusListening
                        listeningState == ListeningEngineState.NO_TEMPLATES -> strings.statusNoTemplates
                        listeningState == ListeningEngineState.MIC_UNAVAILABLE -> strings.statusMicUnavailable
                        else -> strings.statusIdle
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.titleMedium,
                        color = when {
                            isAlertActive -> CrimsonAlert
                            isListening -> tokens.accentCyan
                            else -> tokens.textPrimary
                        },
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassStatusPill(
                            label = "${strings.currentWakeWord}: ${settings.wakeWordLabel}",
                            icon = Icons.Rounded.RecordVoiceOver,
                            color = tokens.accentViolet,
                            onClick = onOpenWakeWord
                        )
                        GlassStatusPill(
                            label = if (hasMicPermission) strings.micPermissionGranted else strings.micPermissionNeeded,
                            icon = if (hasMicPermission) Icons.Rounded.Mic else Icons.Rounded.MicOff,
                            color = if (hasMicPermission) EmeraldPulse else AmberBeacon
                        )
                    }

                    if (templates.isEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = strings.needVoiceSampleWarning,
                            style = MaterialTheme.typography.bodyMedium,
                            color = AmberBeacon,
                            textAlign = TextAlign.Center
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Big Start / Stop Listening & Stop Alert Buttons
                    if (isAlertActive) {
                        LuminousActionButton(
                            text = strings.stopAlertNow,
                            icon = Icons.Rounded.Stop,
                            onClick = { viewModel.stopActiveAlert() },
                            primaryColor = CrimsonAlert,
                            secondaryColor = AmberBeacon,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "home_stop_alert_button"
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        LuminousActionButton(
                            text = if (isListening) strings.stopListening else strings.startListening,
                            icon = if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            onClick = {
                                if (isListening) {
                                    viewModel.stopListeningService()
                                } else {
                                    val needed = mutableListOf(Manifest.permission.RECORD_AUDIO)
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        needed.add(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                    val micGranted = ContextCompat.checkSelfPermission(
                                        context, Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (!micGranted) {
                                        permLauncher.launch(needed.toTypedArray())
                                    } else if (templates.isEmpty()) {
                                        onOpenWakeWord()
                                    } else {
                                        viewModel.startListeningService()
                                    }
                                }
                            },
                            primaryColor = if (isListening) CrimsonAlert else tokens.accentCyan,
                            secondaryColor = if (isListening) tokens.accentViolet else tokens.accentViolet,
                            modifier = Modifier.weight(1f),
                            testTag = "home_toggle_listening_button"
                        )

                        OutlinedButton(
                            onClick = onOpenSoundTest,
                            modifier = Modifier
                                .height(54.dp)
                                .testTag("home_sound_test_button"),
                            shape = RoundedCornerShape(20.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = strings.testSoundBtn)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.testSoundBtn)
                        }
                    }
                }
            }

            // Remote Recovery & Identity Card Hero Shortcuts
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlassCard(
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_recover_phone_card"),
                    onClick = onOpenRecoverPhone,
                    accentBorder = tokens.accentCyan.copy(alpha = 0.5f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocationSearching,
                        contentDescription = strings.shortcutRecoverPhone,
                        tint = tokens.accentCyan,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = strings.shortcutRecoverPhone,
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.textPrimary
                    )
                    Text(
                        text = strings.screenRecoverPhoneTitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textSecondary
                    )
                }

                GlassCard(
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_identity_card_shortcut"),
                    onClick = onOpenRecoveryCard,
                    accentBorder = tokens.accentViolet.copy(alpha = 0.5f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.QrCode2,
                        contentDescription = strings.shortcutIdentityCard,
                        tint = tokens.accentViolet,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = strings.shortcutIdentityCard,
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.textPrimary
                    )
                    Text(
                        text = settings.recoveryCodeMasked.ifBlank { "FVM-••••-••••" },
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.accentCyan
                    )
                }
            }

            // Quick Feature Grid (Wake Word, Voice Mode, Sensitivity, History, Privacy, Help)
            val quickTools = listOf(
                Triple(strings.shortcutWakeWord, Icons.Rounded.RecordVoiceOver, onOpenWakeWord),
                Triple(strings.shortcutVoiceMode, Icons.Rounded.MusicNote, onOpenVoiceSetup),
                Triple(strings.shortcutSensitivity, Icons.Rounded.Tune, onOpenSensitivity),
                Triple(strings.shortcutHistory, Icons.Rounded.History, onOpenHistory),
                Triple(strings.shortcutPrivacy, Icons.Rounded.PrivacyTip, onOpenPrivacy),
                Triple(strings.shortcutHelp, Icons.AutoMirrored.Rounded.HelpOutline, onOpenHelp)
            )
            quickTools.chunked(3).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowItems.forEach { (label, icon, action) ->
                        GlassCard(
                            modifier = Modifier.weight(1f),
                            onClick = action,
                            contentPadding = 12.dp
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = label,
                                    tint = tokens.accentCyan,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.textPrimary,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Unobtrusive AdMob Banner ONLY when idle & not alerting/finding
            AdBannerSlot(
                adsEnabledByUser = settings.adsEnabled,
                isFindingOrAlertActive = isListening || isAlertActive
            )
        }
    }
}

/**
 * Screen 5: Voice & Ringtone Setup Screen
 */
@Composable
fun VoiceSetupScreen(
    viewModel: LocalVoiceViewModel,
    onBack: () -> Unit,
    onOpenSoundTest: () -> Unit
) {
    val strings = LocalAppStrings.current
    val tokens = LocalGlassTokens.current
    val context = LocalContext.current

    val ringtonePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
            }
            viewModel.setCustomRingtoneUri(uri.toString())
            viewModel.setVoiceMode(VoiceMode.RINGTONE)
        }
    }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val isRecordingCustom by viewModel.isRecordingCustomVoice.collectAsStateWithLifecycle()
    val hasCustom by viewModel.hasCustomVoice.collectAsStateWithLifecycle()
    val isPlaying by viewModel.isAlertPlaying.collectAsStateWithLifecycle()

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.recordCustomVoiceResponse()
    }

    GlassBackdrop {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxSize()
            ) {
                GlassTopBar(
                    title = strings.screenVoiceSetupTitle,
                    subtitle = strings.appTitle,
                    onBack = onBack
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val modes = listOf(
                        Triple(VoiceMode.MALE, strings.modeMaleTitle, strings.modeMaleDesc),
                        Triple(VoiceMode.FEMALE, strings.modeFemaleTitle, strings.modeFemaleDesc),
                        Triple(VoiceMode.RINGTONE, strings.modeRingtoneTitle, strings.modeRingtoneDesc),
                        Triple(VoiceMode.CUSTOM, strings.modeCustomTitle, strings.modeCustomDesc)
                    )

                    modes.forEach { (mode, title, desc) ->
                        val selected = settings.voiceMode == mode
                        GlassCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("voice_mode_${mode.name.lowercase()}"),
                            elevated = selected,
                            accentBorder = if (selected) tokens.accentCyan else null,
                            onClick = { viewModel.setVoiceMode(mode) }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = selected,
                                    onClick = { viewModel.setVoiceMode(mode) }
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(title, style = MaterialTheme.typography.titleMedium, color = tokens.textPrimary)
                                    Text(desc, style = MaterialTheme.typography.bodyMedium, color = tokens.textSecondary)
                                }
                                OutlinedButton(
                                    onClick = {
                                        if (isPlaying) viewModel.stopActiveAlert()
                                        else viewModel.previewSound(mode, settings.ringtoneId)
                                    }
                                ) {
                                    Text(if (isPlaying) strings.stopPreviewBtn else strings.previewBtn)
                                }
                            }
                        }
                    }

                    // Ringtone selector when Ringtone mode is selected
                    AnimatedVisibility(visible = settings.voiceMode == VoiceMode.RINGTONE) {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = strings.selectRingtoneLabel,
                                style = MaterialTheme.typography.titleMedium,
                                color = tokens.accentCyan
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = { ringtonePickerLauncher.launch(arrayOf("audio/*")) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.MusicNote, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    if (settings.customRingtoneUri.isNotBlank()) {
                                        strings.chooseCustomRingtone + " ✓"
                                    } else {
                                        strings.chooseCustomRingtone
                                    }
                                )
                            }
                            val ringtones = listOf(
                                RingtoneId.BEACON_PULSE to strings.ringtoneBeacon,
                                RingtoneId.CHIME_ALERT to strings.ringtoneChime,
                                RingtoneId.RADAR_SONAR to strings.ringtoneSonar
                            )
                            ringtones.forEach { (ring, name) ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(
                                        selected = settings.ringtoneId == ring,
                                        onClick = { viewModel.setCustomRingtoneUri(null); viewModel.setRingtoneId(ring) }
                                    )
                                    Text(
                                        text = name,
                                        modifier = Modifier.weight(1f),
                                        color = tokens.textPrimary
                                    )
                                    OutlinedButton(onClick = {
                                        viewModel.setCustomRingtoneUri(null)
                                        viewModel.setRingtoneId(ring)
                                        viewModel.previewSound(VoiceMode.RINGTONE, ring)
                                    }) {
                                        Text(strings.previewBtn)
                                    }
                                }
                            }
                        }
                    }

                    // Custom voice recorder
                    AnimatedVisibility(visible = settings.voiceMode == VoiceMode.CUSTOM) {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            LuminousActionButton(
                                text = if (isRecordingCustom) strings.recordingNow else strings.recordCustomResponse,
                                icon = Icons.Rounded.Mic,
                                enabled = !isRecordingCustom,
                                onClick = {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context, Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) viewModel.recordCustomVoiceResponse()
                                    else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (hasCustom) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "✓ Custom offline response ready",
                                    color = EmeraldPulse,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }

                    // Vibration toggle
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = strings.vibrateOnAlertLabel,
                                style = MaterialTheme.typography.titleMedium,
                                color = tokens.textPrimary
                            )
                            Switch(
                                checked = settings.vibrateOnAlert,
                                onCheckedChange = { viewModel.setVibrateOnAlert(it) }
                            )
                        }
                    }

                    LuminousActionButton(
                        text = strings.screenSoundTestTitle,
                        icon = Icons.AutoMirrored.Rounded.VolumeUp,
                        onClick = onOpenSoundTest,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}

/**
 * Screen 6: Sound Test Screen
 */
@Composable
fun SoundTestScreen(
    viewModel: LocalVoiceViewModel,
    onBack: () -> Unit
) {
    val strings = LocalAppStrings.current
    val tokens = LocalGlassTokens.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val isPlaying by viewModel.isAlertPlaying.collectAsStateWithLifecycle()
    val isLooping by viewModel.isLoopingAlert.collectAsStateWithLifecycle()

    DisposableEffect(Unit) {
        onDispose {
            if (!isLooping) viewModel.stopActiveAlert()
        }
    }

    GlassBackdrop {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(modifier = Modifier.widthIn(max = 600.dp).fillMaxSize()) {
                GlassTopBar(title = strings.screenSoundTestTitle, subtitle = strings.appTitle, onBack = onBack)

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (isPlaying) {
                        GlassCard(modifier = Modifier.fillMaxWidth(), accentBorder = CrimsonAlert, elevated = true) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.NotificationsActive, null, tint = CrimsonAlert)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (isLooping) strings.statusAlertActive else strings.previewBtn,
                                        color = CrimsonAlert,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                }
                                LuminousActionButton(
                                    text = strings.stopAlertNow,
                                    icon = Icons.Rounded.Stop,
                                    primaryColor = CrimsonAlert,
                                    secondaryColor = AmberBeacon,
                                    onClick = { viewModel.stopActiveAlert() },
                                    testTag = "sound_test_stop_button"
                                )
                            }
                        }
                    }

                    val previewItems = listOf(
                        Triple(strings.modeMaleTitle, VoiceMode.MALE, RingtoneId.BEACON_PULSE),
                        Triple(strings.modeFemaleTitle, VoiceMode.FEMALE, RingtoneId.BEACON_PULSE),
                        Triple(strings.ringtoneBeacon, VoiceMode.RINGTONE, RingtoneId.BEACON_PULSE),
                        Triple(strings.ringtoneChime, VoiceMode.RINGTONE, RingtoneId.CHIME_ALERT),
                        Triple(strings.ringtoneSonar, VoiceMode.RINGTONE, RingtoneId.RADAR_SONAR)
                    )

                    previewItems.forEach { (title, mode, ring) ->
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(title, style = MaterialTheme.typography.titleMedium, color = tokens.textPrimary)
                                OutlinedButton(onClick = { viewModel.previewSound(mode, ring) }) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = strings.previewBtn)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(strings.previewBtn)
                                }
                            }
                        }
                    }

                    LuminousActionButton(
                        text = strings.testLoopAlertBtn,
                        icon = Icons.Rounded.NotificationsActive,
                        onClick = {
                            viewModel.testContinuousAlert(
                                settings.voiceMode,
                                settings.ringtoneId,
                                settings.vibrateOnAlert
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "sound_test_loop_button"
                    )
                }
            }
        }
    }
}

/**
 * Screen 7: Sensitivity Settings Screen with Live Microphone & DTW Test
 */
@Composable
fun SensitivityScreen(
    viewModel: LocalVoiceViewModel,
    onBack: () -> Unit
) {
    val strings = LocalAppStrings.current
    val tokens = LocalGlassTokens.current
    val context = LocalContext.current

    val ringtonePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
            }
            viewModel.setCustomRingtoneUri(uri.toString())
            viewModel.setVoiceMode(VoiceMode.RINGTONE)
        }
    }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val liveTestRunning by viewModel.liveTestRunning.collectAsStateWithLifecycle()
    val liveDb by viewModel.liveTestDb.collectAsStateWithLifecycle()
    val confidence by viewModel.liveTestConfidence.collectAsStateWithLifecycle()
    val matched by viewModel.liveTestMatched.collectAsStateWithLifecycle()

    var sliderVal by remember(settings.sensitivity) { mutableFloatStateOf(settings.sensitivity.toFloat()) }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.startLiveSensitivityTest()
    }

    DisposableEffect(Unit) {
        onDispose { viewModel.stopLiveSensitivityTest() }
    }

    GlassBackdrop {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(modifier = Modifier.widthIn(max = 600.dp).fillMaxSize()) {
                GlassTopBar(title = strings.screenSensitivityTitle, subtitle = strings.appTitle, onBack = onBack)

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    GlassCard(modifier = Modifier.fillMaxWidth(), elevated = true) {
                        Text(
                            text = strings.sensitivityValueLabel(sliderVal.toInt()),
                            style = MaterialTheme.typography.titleLarge,
                            color = tokens.accentCyan
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Slider(
                            value = sliderVal,
                            onValueChange = { sliderVal = it },
                            onValueChangeFinished = { viewModel.setSensitivity(sliderVal.toInt()) },
                            valueRange = 15f..95f,
                            colors = SliderDefaults.colors(
                                thumbColor = tokens.accentCyan,
                                activeTrackColor = tokens.accentCyan
                            ),
                            modifier = Modifier.testTag("sensitivity_slider")
                        )
                        Text(
                            text = strings.sensitivityDesc,
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.textSecondary
                        )
                    }

                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        accentBorder = if (matched) EmeraldPulse else null
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.GraphicEq, null, tint = tokens.accentViolet)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.liveMicTestTitle, style = MaterialTheme.typography.titleMedium, color = tokens.textPrimary)
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = strings.currentNoiseDb(liveDb.toInt()),
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.textSecondary
                        )
                        Text(
                            text = strings.matchConfidenceLabel((confidence * 100).toInt()),
                            style = MaterialTheme.typography.titleMedium,
                            color = tokens.accentCyan
                        )

                        if (matched) {
                            Spacer(modifier = Modifier.height(8.dp))
                            GlassStatusPill(
                                label = strings.keywordMatchedLive,
                                icon = Icons.Rounded.Shield,
                                color = EmeraldPulse
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        LuminousActionButton(
                            text = if (liveTestRunning) strings.stopLiveTest else strings.startLiveTest,
                            icon = if (liveTestRunning) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            primaryColor = if (liveTestRunning) CrimsonAlert else tokens.accentCyan,
                            onClick = {
                                if (liveTestRunning) {
                                    viewModel.stopLiveSensitivityTest()
                                } else {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context, Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) viewModel.startLiveSensitivityTest()
                                    else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "sensitivity_live_test_button"
                        )
                    }
                }
            }
        }
    }
}
