package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.crypto.RecoveryCrypto
import com.example.data.remote.DeviceRemoteDto
import com.example.data.remote.GoogleAuthManager
import com.example.data.remote.RecoveryVerifyOutcome
import com.example.ui.components.GlassBackdrop
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassStatusPill
import com.example.ui.components.GlassTopBar
import com.example.ui.components.LuminousActionButton
import com.example.ui.components.QrScannerDialogOverlay
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.AmberBeacon
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.EmeraldPulse
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.viewmodel.RemoteRecoveryViewModel
import com.example.ui.viewmodel.UiState
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseUser
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun formatTimestamp(ts: Timestamp?): String {
    if (ts == null) return "—"
    return SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(ts.seconds * 1000L))
}

/**
 * Screen 9: Recover My Phone Screen ("استعادة هاتفي المفقود – Recover My Phone")
 */
@Composable
fun RecoverPhoneScreen(
    currentUser: FirebaseUser?,
    remoteViewModel: RemoteRecoveryViewModel?,
    onBack: (() -> Unit)?,
    onOpenDeviceDetails: (String) -> Unit,
    onOpenMap: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val tokens = LocalGlassTokens.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var codeInput by remember { mutableStateOf("") }
    var showQrScanner by remember { mutableStateOf(false) }

    val camPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) showQrScanner = true
        else Toast.makeText(context, "Camera permission required to scan QR", Toast.LENGTH_SHORT).show()
    }

    GlassBackdrop(modifier = modifier) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxSize()) {
                GlassTopBar(
                    title = strings.screenRecoverPhoneTitle,
                    subtitle = strings.appTitle,
                    onBack = onBack
                )

                if (currentUser == null || remoteViewModel == null) {
                    // Auth Gate for Remote Recovery
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        GlassCard(modifier = Modifier.fillMaxWidth(), elevated = true) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = tokens.accentCyan,
                                modifier = Modifier
                                    .size(48.dp)
                                    .align(Alignment.CenterHorizontally)
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = strings.authRequiredTitle,
                                style = MaterialTheme.typography.titleLarge,
                                color = tokens.textPrimary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = strings.authRequiredDesc,
                                style = MaterialTheme.typography.bodyMedium,
                                color = tokens.textSecondary,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(18.dp))

                            val credentialManager = remember { CredentialManager.create(context) }
                            var isLoading by remember { mutableStateOf(false) }
                            LuminousActionButton(
                                text = strings.signInWithGoogle,
                                enabled = !isLoading,
                                onClick = {
                                    isLoading = true
                                    GoogleAuthManager.onGoogleSignInClicked(
                                        context = context,
                                        credentialManager = credentialManager,
                                        scope = scope,
                                        onAuthSuccess = { isLoading = false },
                                        onAuthError = { msg ->
                                            isLoading = false
                                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                        },
                                        onAuthCancelled = { isLoading = false }
                                    )
                                },
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "recover_google_signin_button"
                            )
                        }
                    }
                } else {
                    val devicesState by remoteViewModel.authorizedDevices.collectAsStateWithLifecycle()
                    val verifyState by remoteViewModel.verifyState.collectAsStateWithLifecycle()
                    val isBusy by remoteViewModel.isBusy.collectAsStateWithLifecycle()

                    LaunchedEffect(verifyState) {
                        val s = verifyState
                        if (s is RecoveryVerifyOutcome.Success) {
                            remoteViewModel.clearVerifyState()
                            onOpenDeviceDetails(s.device.id)
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        GlassCard(modifier = Modifier.fillMaxWidth(), elevated = true) {
                            OutlinedTextField(
                                value = codeInput,
                                onValueChange = { codeInput = it.uppercase() },
                                label = { Text(strings.enterRecoveryCodeLabel) },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("recovery_code_input")
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                LuminousActionButton(
                                    text = strings.verifyAndFindBtn,
                                    icon = Icons.Rounded.Search,
                                    enabled = !isBusy && codeInput.isNotBlank(),
                                    onClick = { remoteViewModel.verifyRecoveryCode(codeInput) },
                                    modifier = Modifier.weight(1f),
                                    testTag = "verify_recovery_code_button"
                                )
                                OutlinedButton(
                                    onClick = {
                                        val granted = ContextCompat.checkSelfPermission(
                                            context, Manifest.permission.CAMERA
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (granted) showQrScanner = true
                                        else camPermLauncher.launch(Manifest.permission.CAMERA)
                                    },
                                    modifier = Modifier
                                        .height(54.dp)
                                        .testTag("scan_recovery_qr_button"),
                                    shape = RoundedCornerShape(20.dp)
                                ) {
                                    Icon(Icons.Rounded.QrCodeScanner, contentDescription = strings.scanQrBtn)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(strings.scanQrBtn)
                                }
                            }

                            if (isBusy) {
                                Spacer(modifier = Modifier.height(10.dp))
                                CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
                            }

                            when (val st = verifyState) {
                                is RecoveryVerifyOutcome.RateLimited -> {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(strings.rateLimitMsg(st.remainingSeconds), color = CrimsonAlert)
                                }
                                is RecoveryVerifyOutcome.InvalidCode -> {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(strings.invalidCodeMsg(st.attemptsLeft), color = CrimsonAlert)
                                }
                                is RecoveryVerifyOutcome.RevokedCode -> {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(strings.revokedCodeMsg, color = CrimsonAlert)
                                }
                                is RecoveryVerifyOutcome.Error -> {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(st.message, color = CrimsonAlert)
                                }
                                else -> {}
                            }
                        }

                        Text(
                            text = strings.linkedDevicesTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = tokens.textPrimary
                        )

                        when (val ds = devicesState) {
                            is UiState.Loading -> {
                                CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
                            }
                            is UiState.Error -> {
                                GlassCard(modifier = Modifier.fillMaxWidth(), accentBorder = CrimsonAlert) {
                                    Text(ds.message, color = CrimsonAlert)
                                }
                            }
                            is UiState.Success -> {
                                if (ds.data.isEmpty()) {
                                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                                        Text(strings.noLinkedDevices, color = tokens.textSecondary)
                                    }
                                } else {
                                    ds.data.forEach { dev ->
                                        DeviceSummaryGlassCard(
                                            device = dev,
                                            onOpenDetails = {
                                                remoteViewModel.selectDevice(dev.id)
                                                onOpenDeviceDetails(dev.id)
                                            },
                                            onOpenMap = {
                                                remoteViewModel.selectDevice(dev.id)
                                                onOpenMap(dev.id)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (showQrScanner && remoteViewModel != null) {
                QrScannerDialogOverlay(
                    hintText = strings.qrScannerHint,
                    onQrDetected = { raw ->
                        showQrScanner = false
                        val parsed = RecoveryCrypto.parseQrPayload(raw)
                        if (parsed != null) {
                            codeInput = parsed.recoveryCode
                            remoteViewModel.verifyRecoveryCode(parsed.recoveryCode)
                        } else {
                            Toast.makeText(context, "Invalid QR payload", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onDismiss = { showQrScanner = false }
                )
            }
        }
    }
}

@Composable
private fun DeviceSummaryGlassCard(
    device: DeviceRemoteDto,
    onOpenDetails: () -> Unit,
    onOpenMap: () -> Unit
) {
    val strings = LocalAppStrings.current
    val tokens = LocalGlassTokens.current
    val isOnline = device.onlineStatus == "ONLINE"

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("linked_device_card_${device.id}"),
        elevated = true,
        onClick = onOpenDetails
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.PhoneAndroid, null, tint = tokens.accentCyan, modifier = Modifier.size(30.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(device.deviceName, style = MaterialTheme.typography.titleMedium, color = tokens.textPrimary)
                    Text(
                        text = device.codeHint,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = tokens.textSecondary
                    )
                }
            }
            GlassStatusPill(
                label = if (isOnline) strings.onlineBadge else strings.lastKnownBadge,
                icon = if (isOnline) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
                color = if (isOnline) EmeraldPulse else AmberBeacon
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "${strings.lastUpdatedLabel}: ${formatTimestamp(device.locationUpdatedAt ?: device.lastSeenAt)}",
            style = MaterialTheme.typography.labelSmall,
            color = tokens.textSecondary
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onOpenMap, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.Map, null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(strings.screenMapTitle)
            }
            OutlinedButton(onClick = onOpenDetails, modifier = Modifier.weight(1f)) {
                Text(strings.screenDeviceDetailsTitle)
            }
        }
    }
}

/**
 * Screen 10: Interactive Map Screen (OSMDroid + Floating Glass Overlay)
 */
@Composable
fun MapScreen(
    deviceId: String,
    remoteViewModel: RemoteRecoveryViewModel?,
    onBack: () -> Unit,
    onOpenDetails: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    val tokens = LocalGlassTokens.current
    val context = LocalContext.current

    LaunchedEffect(deviceId) {
        if (deviceId.isNotBlank()) remoteViewModel?.selectDevice(deviceId)
    }

    val deviceState = remoteViewModel?.selectedDevice?.collectAsStateWithLifecycle()?.value
    val device = (deviceState as? UiState.Success)?.data

    GlassBackdrop {
        Box(modifier = Modifier.fillMaxSize()) {
            // Interactive OSMDroid Map
            if (device != null && device.hasLocation) {
                AndroidView(
                    factory = { ctx ->
                        MapView(ctx).apply {
                            setTileSource(TileSourceFactory.MAPNIK)
                            setMultiTouchControls(true)
                            controller.setZoom(16.0)
                        }
                    },
                    update = { mapView ->
                        val point = GeoPoint(device.lastLat, device.lastLng)
                        mapView.controller.setCenter(point)
                        mapView.overlays.clear()

                        // Accuracy circle
                        if (device.accuracyMeters > 0.0) {
                            val circle = Polygon(mapView).apply {
                                points = Polygon.pointsAsCircle(point, device.accuracyMeters.coerceAtLeast(10.0))
                                fillPaint.color = AndroidColor.argb(45, 34, 228, 255)
                                outlinePaint.color = AndroidColor.rgb(34, 228, 255)
                                outlinePaint.strokeWidth = 3f
                            }
                            mapView.overlays.add(circle)
                        }

                        val marker = Marker(mapView).apply {
                            position = point
                            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                            title = device.deviceName
                            snippet = "${device.lastLat}, ${device.lastLng}"
                        }
                        mapView.overlays.add(marker)
                        mapView.invalidate()
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    GlassCard(modifier = Modifier.padding(24.dp)) {
                        Icon(
                            Icons.Rounded.LocationOn,
                            null,
                            tint = tokens.accentCyan,
                            modifier = Modifier
                                .size(48.dp)
                                .align(Alignment.CenterHorizontally)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = strings.noLocationYet,
                            style = MaterialTheme.typography.titleMedium,
                            color = tokens.textPrimary,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            // Top floating Glass bar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
            ) {
                GlassTopBar(
                    title = device?.deviceName ?: strings.screenMapTitle,
                    subtitle = strings.screenMapTitle,
                    onBack = onBack
                )
            }

            // Bottom Floating Glass Location Telemetry & Controls Card
            if (device != null) {
                GlassCard(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                        .padding(16.dp),
                    elevated = true,
                    accentBorder = tokens.accentCyan
                ) {
                    val isOnline = device.onlineStatus == "ONLINE"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GlassStatusPill(
                            label = if (isOnline) strings.onlineBadge else strings.lastKnownBadge,
                            icon = if (isOnline) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
                            color = if (isOnline) EmeraldPulse else AmberBeacon
                        )
                        if (device.hasLocation) {
                            Text(
                                text = strings.accuracyLabel(device.accuracyMeters.toInt()),
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.accentCyan
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "${strings.lastUpdatedLabel}: ${formatTimestamp(device.locationUpdatedAt ?: device.lastSeenAt)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textPrimary
                    )

                    if (!isOnline) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = strings.offlineLocationNotice,
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberBeacon
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { remoteViewModel.selectDevice(device.id) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.refreshLocationBtn)
                        }
                        LuminousActionButton(
                            text = strings.openInMapsBtn,
                            icon = Icons.AutoMirrored.Rounded.OpenInNew,
                            enabled = device.hasLocation,
                            onClick = {
                                val uri = Uri.parse(
                                    "geo:${device.lastLat},${device.lastLng}?q=${device.lastLat},${device.lastLng}(${Uri.encode(device.deviceName)})"
                                )
                                val mapIntent = Intent(Intent.ACTION_VIEW, uri)
                                try {
                                    context.startActivity(mapIntent)
                                } catch (_: Exception) {
                                    Toast.makeText(context, "No maps app installed", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.weight(1f),
                            testTag = "open_in_maps_button"
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { onOpenDetails(device.id) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.NotificationsActive, null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.screenDeviceDetailsTitle)
                    }
                }
            }
        }
    }
}

/**
 * Screen 11: Device Details & Remote Control Panel
 */
@Composable
fun DeviceDetailsScreen(
    deviceId: String,
    remoteViewModel: RemoteRecoveryViewModel?,
    onBack: () -> Unit,
    onOpenMap: (String) -> Unit,
    onSignedOut: () -> Unit
) {
    val strings = LocalAppStrings.current
    val tokens = LocalGlassTokens.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(deviceId) {
        if (deviceId.isNotBlank()) remoteViewModel?.selectDevice(deviceId)
    }

    val state = remoteViewModel?.selectedDevice?.collectAsStateWithLifecycle()?.value
    val device = (state as? UiState.Success)?.data
    val isBusy = remoteViewModel?.isBusy?.collectAsStateWithLifecycle()?.value ?: false

    GlassBackdrop {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxSize()) {
                GlassTopBar(
                    title = device?.deviceName ?: strings.screenDeviceDetailsTitle,
                    subtitle = strings.screenDeviceDetailsTitle,
                    onBack = onBack
                )

                if (device == null) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        if (state is UiState.Loading) CircularProgressIndicator()
                        else Text(strings.noLinkedDevices, color = tokens.textSecondary)
                    }
                } else {
                    val isOnline = device.onlineStatus == "ONLINE"
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Device Identity & Connection Status
                        GlassCard(modifier = Modifier.fillMaxWidth(), elevated = true) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(device.deviceName, style = MaterialTheme.typography.titleLarge, color = tokens.textPrimary)
                                    Text(
                                        text = "${device.deviceModel} • ${device.codeHint}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = tokens.textSecondary
                                    )
                                }
                                GlassStatusPill(
                                    label = if (isOnline) strings.onlineBadge else strings.offlineBadge,
                                    icon = if (isOnline) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
                                    color = if (isOnline) EmeraldPulse else AmberBeacon
                                )
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "${strings.lastUpdatedLabel}: ${formatTimestamp(device.locationUpdatedAt ?: device.lastSeenAt)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = tokens.textPrimary
                            )
                            if (device.hasLocation) {
                                Text(
                                    text = "${"%.5f".format(device.lastLat)}, ${"%.5f".format(device.lastLng)} (${strings.accuracyLabel(device.accuracyMeters.toInt())})",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = tokens.accentCyan
                                )
                            } else {
                                Text(strings.noLocationYet, style = MaterialTheme.typography.bodyMedium, color = tokens.textSecondary)
                            }

                            Spacer(modifier = Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                LuminousActionButton(
                                    text = strings.screenMapTitle,
                                    icon = Icons.Rounded.Map,
                                    onClick = { onOpenMap(device.id) },
                                    modifier = Modifier.weight(1f),
                                    testTag = "details_open_map_button"
                                )
                                OutlinedButton(
                                    onClick = {
                                        if (device.hasLocation) {
                                            val uri = Uri.parse("geo:${device.lastLat},${device.lastLng}?q=${device.lastLat},${device.lastLng}")
                                            try {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                                            } catch (_: Exception) {
                                            }
                                        }
                                    },
                                    enabled = device.hasLocation,
                                    modifier = Modifier
                                        .height(54.dp)
                                        .weight(1f),
                                    shape = RoundedCornerShape(20.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(strings.openInMapsBtn)
                                }
                            }
                        }

                        // Remote Sound Alert Commands
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            accentBorder = if (device.remoteAlertStatus == "PLAYING") CrimsonAlert else tokens.accentViolet
                        ) {
                            Text(
                                text = strings.remoteStatusLabel(device.remoteAlertStatus),
                                style = MaterialTheme.typography.titleMedium,
                                color = if (device.remoteAlertStatus == "PLAYING") CrimsonAlert else tokens.accentCyan
                            )
                            if (!isOnline) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.WarningAmber, null, tint = AmberBeacon, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = strings.remoteOfflineWarning,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AmberBeacon
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))

                            LuminousActionButton(
                                text = strings.sendMaleAlertBtn,
                                icon = Icons.Rounded.RecordVoiceOver,
                                enabled = !isBusy,
                                onClick = { remoteViewModel?.sendRemoteAlert(device, "PLAY_MALE") },
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "remote_play_male_button"
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            LuminousActionButton(
                                text = strings.sendFemaleAlertBtn,
                                icon = Icons.Rounded.RecordVoiceOver,
                                enabled = !isBusy,
                                onClick = { remoteViewModel?.sendRemoteAlert(device, "PLAY_FEMALE") },
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "remote_play_female_button"
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            LuminousActionButton(
                                text = strings.sendRingtoneAlertBtn,
                                icon = Icons.Rounded.NotificationsActive,
                                enabled = !isBusy,
                                onClick = { remoteViewModel?.sendRemoteAlert(device, "PLAY_RINGTONE") },
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "remote_play_ringtone_button"
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = { remoteViewModel?.sendRemoteAlert(device, "STOP") },
                                enabled = !isBusy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("remote_stop_alert_button")
                            ) {
                                Icon(Icons.Rounded.Stop, null, tint = CrimsonAlert)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.stopRemoteAlertBtn, color = CrimsonAlert)
                            }
                        }

                        // Technical Limitations Disclosure
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text(strings.technicalLimitationsTitle, style = MaterialTheme.typography.titleMedium, color = AmberBeacon)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(strings.technicalLimitationsBody, style = MaterialTheme.typography.bodyMedium, color = tokens.textSecondary)
                        }

                        // Unlink & Sign Out
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    remoteViewModel?.unlinkDevice(device)
                                    onBack()
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.LinkOff, null, tint = CrimsonAlert, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.unlinkDeviceBtn, color = CrimsonAlert)
                            }
                            val credMgr = remember { CredentialManager.create(context) }
                            OutlinedButton(
                                onClick = {
                                    GoogleAuthManager.signOut(credMgr, scope) {
                                        onSignedOut()
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(strings.signOutBtn)
                            }
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }
            }
        }
    }
}
