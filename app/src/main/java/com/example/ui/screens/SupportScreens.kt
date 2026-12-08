package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.AppLanguage
import com.example.data.local.ThemePreference
import com.example.data.remote.GoogleAuthManager
import com.example.ui.components.GlassBackdrop
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassTopBar
import com.example.ui.components.LuminousActionButton
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.viewmodel.LocalVoiceViewModel
import com.example.ui.viewmodel.RemoteRecoveryViewModel
import com.example.ui.viewmodel.UiState
import com.google.firebase.auth.FirebaseUser
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Screen 12: Alert & Recovery History Screen
 */
@Composable
fun AlertHistoryScreen(
    localViewModel: LocalVoiceViewModel,
    remoteViewModel: RemoteRecoveryViewModel?,
    onBack: () -> Unit
) {
    val strings = LocalAppStrings.current
    val tokens = LocalGlassTokens.current
    val localHistory by localViewModel.localHistory.collectAsStateWithLifecycle()
    val remoteLogsState = remoteViewModel?.selectedDeviceAuditLogs?.collectAsStateWithLifecycle()?.value

    GlassBackdrop {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxSize()) {
                GlassTopBar(title = strings.screenHistoryTitle, subtitle = strings.appTitle, onBack = onBack)

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val remoteLogs = (remoteLogsState as? UiState.Success)?.data.orEmpty()
                    if (localHistory.isEmpty() && remoteLogs.isEmpty()) {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.History, null, tint = tokens.accentCyan)
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(strings.emptyHistoryMsg, color = tokens.textSecondary)
                        }
                    } else {
                        remoteLogs.forEach { log ->
                            GlassCard(modifier = Modifier.fillMaxWidth(), accentBorder = tokens.accentViolet) {
                                Text(log.title, style = MaterialTheme.typography.titleMedium, color = tokens.textPrimary)
                                Text(log.detail, style = MaterialTheme.typography.bodyMedium, color = tokens.textSecondary)
                                val dt = log.createdAt?.let {
                                    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(it.seconds * 1000L))
                                } ?: ""
                                Text("CLOUD • $dt", style = MaterialTheme.typography.labelSmall, color = tokens.accentCyan)
                            }
                        }
                        localHistory.forEach { ev ->
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Text(ev.title, style = MaterialTheme.typography.titleMedium, color = tokens.textPrimary)
                                Text(ev.detail, style = MaterialTheme.typography.bodyMedium, color = tokens.textSecondary)
                                val dt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(ev.createdAtEpochMs))
                                Text("${ev.source} • $dt", style = MaterialTheme.typography.labelSmall, color = tokens.accentCyan)
                            }
                        }
                        OutlinedButton(
                            onClick = { localViewModel.clearLocalHistory() },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.DeleteSweep, null, tint = CrimsonAlert)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.clearHistoryBtn, color = CrimsonAlert)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Screen 13: Privacy & Security Screen
 */
@Composable
fun PrivacySecurityScreen(
    localViewModel: LocalVoiceViewModel,
    onBack: () -> Unit
) {
    val strings = LocalAppStrings.current
    val tokens = LocalGlassTokens.current
    val context = LocalContext.current
    val settings by localViewModel.settings.collectAsStateWithLifecycle()

    val locPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val ok = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (ok) {
            localViewModel.setLocationSharingEnabled(true)
            localViewModel.startLocationRecoveryService()
        } else {
            localViewModel.setLocationSharingEnabled(false)
            Toast.makeText(context, "Location permission denied", Toast.LENGTH_SHORT).show()
        }
    }

    GlassBackdrop {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxSize()) {
                GlassTopBar(title = strings.screenPrivacyTitle, subtitle = strings.appTitle, onBack = onBack)

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    GlassCard(modifier = Modifier.fillMaxWidth(), elevated = true) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.LocationOn, null, tint = tokens.accentCyan)
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(strings.locationSharingToggle, style = MaterialTheme.typography.titleMedium, color = tokens.textPrimary)
                                    Text(strings.locationSharingDesc, style = MaterialTheme.typography.bodyMedium, color = tokens.textSecondary)
                                }
                            }
                            Switch(
                                checked = settings.locationSharingEnabled,
                                onCheckedChange = { enable ->
                                    if (enable) {
                                        val fineOk = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                                        val coarseOk = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                                        if (fineOk || coarseOk) {
                                            localViewModel.setLocationSharingEnabled(true)
                                            localViewModel.startLocationRecoveryService()
                                        } else {
                                            locPermLauncher.launch(
                                                arrayOf(
                                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                                )
                                            )
                                        }
                                    } else {
                                        localViewModel.setLocationSharingEnabled(false)
                                        localViewModel.stopLocationRecoveryService()
                                    }
                                },
                                modifier = Modifier.testTag("privacy_location_sharing_switch")
                            )
                        }
                    }

                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Security, null, tint = tokens.accentCyan)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.privacyPolicyTitle, style = MaterialTheme.typography.titleMedium, color = tokens.accentCyan)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(strings.privacyPolicyBody, style = MaterialTheme.typography.bodyMedium, color = tokens.textPrimary)
                    }

                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(strings.permissionsDisclosureTitle, style = MaterialTheme.typography.titleMedium, color = tokens.accentViolet)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(strings.permissionsDisclosureBody, style = MaterialTheme.typography.bodyMedium, color = tokens.textPrimary)
                    }
                }
            }
        }
    }
}

/**
 * Screen 14: Help & Usage Guide Screen
 */
@Composable
fun HelpScreen(
    onBack: () -> Unit
) {
    val strings = LocalAppStrings.current
    val tokens = LocalGlassTokens.current

    GlassBackdrop {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxSize()) {
                GlassTopBar(title = strings.screenHelpTitle, subtitle = strings.appTitle, onBack = onBack)

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    GlassCard(modifier = Modifier.fillMaxWidth(), elevated = true) {
                        Text(strings.howToUseTitle, style = MaterialTheme.typography.titleLarge, color = tokens.accentCyan)
                        Spacer(modifier = Modifier.height(10.dp))
                        strings.howToUseSteps.forEach { step ->
                            Text(
                                text = step,
                                style = MaterialTheme.typography.bodyLarge,
                                color = tokens.textPrimary,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }
                    }

                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(strings.technicalLimitationsTitle, style = MaterialTheme.typography.titleMedium, color = tokens.accentViolet)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(strings.technicalLimitationsBody, style = MaterialTheme.typography.bodyMedium, color = tokens.textSecondary)
                    }
                }
            }
        }
    }
}

/**
 * Screen 15: General Settings Screen
 */
@Composable
fun SettingsScreen(
    localViewModel: LocalVoiceViewModel,
    currentUser: FirebaseUser?,
    onOpenPrivacy: () -> Unit,
    onOpenHelp: () -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val tokens = LocalGlassTokens.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by localViewModel.settings.collectAsStateWithLifecycle()

    var deviceNameDraft by remember(settings.deviceName) { mutableStateOf(settings.deviceName) }

    GlassBackdrop(modifier = modifier) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxSize()) {
                GlassTopBar(title = strings.screenSettingsTitle, subtitle = strings.appTitle, onBack = onBack)

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Language selector
                    GlassCard(modifier = Modifier.fillMaxWidth(), elevated = true) {
                        Text(strings.languageLabel, style = MaterialTheme.typography.titleMedium, color = tokens.textPrimary)
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                AppLanguage.AR to "العربية",
                                AppLanguage.FR to "Français",
                                AppLanguage.EN to "English"
                            ).forEach { (lang, label) ->
                                FilterChip(
                                    selected = settings.language == lang,
                                    onClick = { localViewModel.setLanguage(lang) },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("settings_lang_${lang.code}")
                                )
                            }
                        }
                    }

                    // Theme selector
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(strings.themeModeLabel, style = MaterialTheme.typography.titleMedium, color = tokens.textPrimary)
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                ThemePreference.DARK to strings.themeDark,
                                ThemePreference.LIGHT to strings.themeLight,
                                ThemePreference.SYSTEM to strings.themeSystem
                            ).forEach { (theme, label) ->
                                FilterChip(
                                    selected = settings.themePreference == theme,
                                    onClick = { localViewModel.setThemePreference(theme) },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("settings_theme_${theme.name.lowercase()}")
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(strings.lowPowerVisualsLabel, style = MaterialTheme.typography.titleMedium, color = tokens.textPrimary)
                                Text(strings.lowPowerVisualsDesc, style = MaterialTheme.typography.bodyMedium, color = tokens.textSecondary)
                            }
                            Switch(
                                checked = settings.lowPowerVisuals,
                                onCheckedChange = { localViewModel.setLowPowerVisuals(it) }
                            )
                        }
                    }

                    // Device Name
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = deviceNameDraft,
                            onValueChange = {
                                deviceNameDraft = it
                                if (it.isNotBlank()) localViewModel.setDeviceName(it)
                            },
                            label = { Text(strings.deviceNameLabel) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // Optional Ads toggle
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(strings.adsToggleLabel, style = MaterialTheme.typography.titleMedium, color = tokens.textPrimary)
                                Text(strings.adsToggleDesc, style = MaterialTheme.typography.bodyMedium, color = tokens.textSecondary)
                            }
                            Switch(
                                checked = settings.adsEnabled,
                                onCheckedChange = { localViewModel.setAdsEnabled(it) }
                            )
                        }
                    }

                    // Account Card
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        val credMgr = remember { CredentialManager.create(context) }
                        if (currentUser != null) {
                            Text(currentUser.email ?: currentUser.uid, style = MaterialTheme.typography.titleMedium, color = tokens.accentCyan)
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = { GoogleAuthManager.signOut(credMgr, scope) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(strings.signOutBtn)
                            }
                        } else {
                            var loading by remember { mutableStateOf(false) }
                            LuminousActionButton(
                                text = strings.signInWithGoogle,
                                enabled = !loading,
                                onClick = {
                                    loading = true
                                    GoogleAuthManager.onGoogleSignInClicked(
                                        context = context,
                                        credentialManager = credMgr,
                                        scope = scope,
                                        onAuthSuccess = { loading = false },
                                        onAuthError = { loading = false },
                                        onAuthCancelled = { loading = false }
                                    )
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = onOpenPrivacy, modifier = Modifier.weight(1f)) {
                            Text(strings.shortcutPrivacy)
                        }
                        OutlinedButton(onClick = onOpenHelp, modifier = Modifier.weight(1f)) {
                            Text(strings.shortcutHelp)
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}
