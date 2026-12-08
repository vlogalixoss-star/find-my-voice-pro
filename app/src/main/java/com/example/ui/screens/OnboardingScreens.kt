package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.example.core.audio.AcousticKeywordEngine
import com.example.data.local.AppLanguage
import com.example.ui.components.GlassBackdrop
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassTopBar
import com.example.ui.components.LuminousActionButton
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.EmeraldPulse
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.viewmodel.EnrollmentUiEvent
import com.example.ui.viewmodel.LocalVoiceViewModel
import kotlinx.coroutines.delay

/**
 * Screen 1: Splash Screen
 */
@Composable
fun SplashScreen(
    onboardingCompleted: Boolean,
    onNavigateNext: (goToHome: Boolean) -> Unit
) {
    val strings = LocalAppStrings.current
    val tokens = LocalGlassTokens.current
    val inf = rememberInfiniteTransition(label = "splash_orb")
    val scale by inf.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_scale"
    )

    LaunchedEffect(onboardingCompleted) {
        delay(1300)
        onNavigateNext(onboardingCompleted)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Image(
            painter = painterResource(id = R.drawable.img_splash_backdrop),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .alpha(0.55f)
        )
        GlassBackdrop(modifier = Modifier.alpha(0.75f)) {}

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(164.dp)
                    .scale(scale)
                    .clip(CircleShape)
                    .border(
                        width = 2.dp,
                        brush = Brush.linearGradient(listOf(tokens.accentCyan, tokens.accentViolet)),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_app_icon),
                    contentDescription = strings.appTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(modifier = Modifier.height(28.dp))

            Text(
                text = strings.appTitle,
                style = MaterialTheme.typography.displaySmall,
                color = tokens.textPrimary,
                textAlign = TextAlign.Center
            )
            Text(
                text = strings.appSubtitle,
                style = MaterialTheme.typography.headlineSmall,
                color = tokens.accentCyan,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = strings.splashTagline,
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.textSecondary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(36.dp))

            LinearProgressIndicator(
                modifier = Modifier
                    .width(180.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(50)),
                color = tokens.accentCyan,
                trackColor = tokens.cardFill
            )
        }
    }
}

/**
 * Screen 2: Welcome / Onboarding Screen
 */
@Composable
fun WelcomeScreen(
    currentLanguage: AppLanguage,
    onSelectLanguage: (AppLanguage) -> Unit,
    onStartSetup: () -> Unit,
    onSkipToHome: () -> Unit
) {
    val strings = LocalAppStrings.current
    val tokens = LocalGlassTokens.current

    GlassBackdrop {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Quick language selector
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    listOf(
                        AppLanguage.AR to "العربية",
                        AppLanguage.FR to "Français",
                        AppLanguage.EN to "English"
                    ).forEach { (lang, label) ->
                        FilterChip(
                            selected = currentLanguage == lang,
                            onClick = { onSelectLanguage(lang) },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = tokens.accentCyan.copy(alpha = 0.25f),
                                selectedLabelColor = tokens.accentCyan
                            ),
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .testTag("welcome_lang_${lang.code}")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Image(
                    painter = painterResource(id = R.drawable.img_hero_sonic_orb),
                    contentDescription = strings.appTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(144.dp)
                        .clip(CircleShape)
                        .border(1.5.dp, tokens.borderHighlight, CircleShape)
                )

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = strings.welcomeTitle,
                    style = MaterialTheme.typography.headlineMedium,
                    color = tokens.textPrimary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = strings.welcomeSubtitle,
                    style = MaterialTheme.typography.bodyLarge,
                    color = tokens.textSecondary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(20.dp))

                GlassCard(modifier = Modifier.fillMaxWidth(), elevated = true) {
                    val bullets = listOf(
                        Icons.Rounded.Mic to strings.welcomeBullet1,
                        Icons.Rounded.RecordVoiceOver to strings.welcomeBullet2,
                        Icons.Rounded.QrCode2 to strings.welcomeBullet3,
                        Icons.Rounded.Lock to strings.welcomeBullet4
                    )
                    bullets.forEachIndexed { idx, (icon, text) ->
                        Row(
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = if (idx % 2 == 0) tokens.accentCyan else tokens.accentViolet,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = tokens.textPrimary
                            )
                        }
                        if (idx < bullets.lastIndex) Spacer(modifier = Modifier.height(14.dp))
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                LuminousActionButton(
                    text = strings.getStarted,
                    icon = Icons.Rounded.AutoAwesome,
                    onClick = onStartSetup,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "welcome_start_button"
                )

                Spacer(modifier = Modifier.height(10.dp))

                TextButton(
                    onClick = onSkipToHome,
                    modifier = Modifier.testTag("welcome_skip_button")
                ) {
                    Text(
                        text = strings.skipToHome,
                        color = tokens.textSecondary
                    )
                }
            }
        }
    }
}

/**
 * Screen 3: Wake Word Setup Screen
 * Uses real AudioRecord + AcousticKeywordEngine (MFCC + VAD) to enroll user's spoken wake word locally.
 */
@Composable
fun WakeWordSetupScreen(
    viewModel: LocalVoiceViewModel,
    isOnboarding: Boolean,
    onBack: (() -> Unit)?,
    onContinueToCard: () -> Unit,
    onContinueToHome: () -> Unit
) {
    val strings = LocalAppStrings.current
    val tokens = LocalGlassTokens.current
    val context = LocalContext.current

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val templates by viewModel.templates.collectAsStateWithLifecycle()
    val enrollmentState by viewModel.enrollmentState.collectAsStateWithLifecycle()
    val waveform by viewModel.enrollmentWaveform.collectAsStateWithLifecycle()

    var wakeWordText by remember(settings.wakeWordLabel) { mutableStateOf(settings.wakeWordLabel) }
    var micDenied by remember { mutableStateOf(false) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            micDenied = false
            viewModel.recordWakeWordSample(wakeWordText)
        } else {
            micDenied = true
        }
    }

    GlassBackdrop {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxSize()
            ) {
                GlassTopBar(
                    title = strings.screenWakeWordTitle,
                    subtitle = strings.appTitle,
                    onBack = onBack
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    GlassCard(modifier = Modifier.fillMaxWidth(), elevated = true) {
                        OutlinedTextField(
                            value = wakeWordText,
                            onValueChange = {
                                wakeWordText = it
                                viewModel.setWakeWordLabel(it)
                            },
                            label = { Text(strings.wakeWordInputLabel) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("wake_word_input")
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = strings.wakeWordHint,
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.textSecondary
                        )
                    }

                    // Voice enrollment recorder card
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        accentBorder = if (enrollmentState is EnrollmentUiEvent.Recording) tokens.accentCyan else null
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = tokens.accentCyan
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = strings.recordInstruction,
                                style = MaterialTheme.typography.bodyMedium,
                                color = tokens.textPrimary
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Live amplitude waveform bars
                        if (waveform.isNotEmpty() || enrollmentState is EnrollmentUiEvent.Recording) {
                            Canvas(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.Black.copy(alpha = 0.25f))
                            ) {
                                val bars = if (waveform.isEmpty()) List(20) { 0.12f } else waveform
                                val barW = (size.width / bars.size.coerceAtLeast(1)) * 0.65f
                                val step = size.width / bars.size.coerceAtLeast(1)
                                bars.forEachIndexed { idx, amp ->
                                    val barH = (size.height * 0.85f * amp).coerceAtLeast(6f)
                                    val x = idx * step + step * 0.17f
                                    val y = (size.height - barH) / 2f
                                    drawLine(
                                        color = tokens.accentCyan,
                                        start = Offset(x + barW / 2, y),
                                        end = Offset(x + barW / 2, y + barH),
                                        strokeWidth = barW.coerceAtLeast(4f)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                        }

                        val isRecording = enrollmentState is EnrollmentUiEvent.Recording
                        LuminousActionButton(
                            text = if (isRecording) strings.recordingNow else strings.recordSampleBtn,
                            icon = Icons.Rounded.Mic,
                            enabled = !isRecording && wakeWordText.isNotBlank(),
                            onClick = {
                                val hasPerm = ContextCompat.checkSelfPermission(
                                    context, Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasPerm) {
                                    viewModel.recordWakeWordSample(wakeWordText)
                                } else {
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "record_wake_word_sample_button"
                        )

                        AnimatedVisibility(visible = enrollmentState is EnrollmentUiEvent.Success) {
                            val ok = enrollmentState as? EnrollmentUiEvent.Success
                            if (ok != null) {
                                Row(
                                    modifier = Modifier.padding(top = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.CheckCircle, null, tint = EmeraldPulse)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "${strings.sampleSuccess} (${ok.quality}%)",
                                        color = EmeraldPulse,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }
                        }

                        AnimatedVisibility(visible = enrollmentState is EnrollmentUiEvent.Error) {
                            val err = enrollmentState as? EnrollmentUiEvent.Error
                            if (err != null) {
                                val msg = when (err.failure) {
                                    AcousticKeywordEngine.EnrollmentFailure.TOO_QUIET -> strings.sampleTooQuiet
                                    AcousticKeywordEngine.EnrollmentFailure.TOO_SHORT -> strings.sampleTooShort
                                    AcousticKeywordEngine.EnrollmentFailure.NO_SPEECH_DETECTED -> strings.sampleTooQuiet
                                }
                                Row(
                                    modifier = Modifier.padding(top = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.WarningAmber, null, tint = CrimsonAlert)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(text = msg, color = CrimsonAlert, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }

                        if (micDenied) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = strings.micDeniedRationale,
                                color = CrimsonAlert,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }

                    // Enrolled templates list
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = strings.recordedSamplesTitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = tokens.textPrimary
                            )
                            Text(
                                text = strings.voiceSamplesCount(templates.size),
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.accentCyan
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        if (templates.isEmpty()) {
                            Text(
                                text = strings.needVoiceSampleWarning,
                                style = MaterialTheme.typography.bodyMedium,
                                color = tokens.textSecondary
                            )
                        } else {
                            templates.forEach { sample ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = EmeraldPulse,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${sample.wakeWordLabel} #${sample.sampleIndex}",
                                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                            color = tokens.textPrimary
                                        )
                                        Text(
                                            text = strings.sampleQualityLabel(sample.durationMs, sample.qualityScore),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = tokens.textSecondary
                                        )
                                    }
                                    IconButton(onClick = { viewModel.deleteWakeWordSample(sample.id) }) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete sample",
                                            tint = CrimsonAlert
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            OutlinedButton(
                                onClick = { viewModel.clearWakeWordSamples() },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(strings.clearSamplesBtn)
                            }
                        }
                    }

                    LuminousActionButton(
                        text = strings.saveAndContinue,
                        icon = Icons.Rounded.CheckCircle,
                        onClick = {
                            viewModel.setWakeWordLabel(wakeWordText)
                            viewModel.completeOnboarding()
                            if (isOnboarding) onContinueToCard() else onContinueToHome()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "wake_word_continue_button"
                    )

                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}
