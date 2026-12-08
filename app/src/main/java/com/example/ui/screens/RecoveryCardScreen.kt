package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.card.PrintableRecoveryCardData
import com.example.core.card.QrCodeHelper
import com.example.core.card.RecoveryCardPdfPrinter
import com.example.core.crypto.RecoveryCrypto
import com.example.data.remote.GoogleAuthManager
import com.example.ui.components.GlassBackdrop
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassStatusPill
import com.example.ui.components.GlassTopBar
import com.example.ui.components.LuminousActionButton
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.AmberBeacon
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.EmeraldPulse
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.viewmodel.LocalVoiceViewModel
import com.example.ui.viewmodel.RemoteRecoveryViewModel
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Screen 8 & Section 19: My Phone Identity Card & Recovery Code
 * - Masked code by default; requires user approval to reveal
 * - Copy, Print A4/Wallet Card, Save PDF (SAF), Full QR Modal, Safe Share Confirmation
 * - 9-Step "How to Use" guide inside the card
 * - Cloud sync & Code Rotation / Revocation
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecoveryCardScreen(
    localViewModel: LocalVoiceViewModel,
    remoteViewModel: RemoteRecoveryViewModel?,
    currentUser: FirebaseUser?,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val tokens = LocalGlassTokens.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val settings by localViewModel.settings.collectAsStateWithLifecycle()
    var decryptedCode by remember { mutableStateOf("") }
    var isRevealed by remember { mutableStateOf(false) }

    var showRevealConfirmDialog by remember { mutableStateOf(false) }
    var showShareConfirmDialog by remember { mutableStateOf(false) }
    var showRotateConfirmDialog by remember { mutableStateOf(false) }
    var showQrModal by remember { mutableStateOf(false) }
    var showEditNameDialog by remember { mutableStateOf(false) }
    var showGuideExpanded by remember { mutableStateOf(true) }

    LaunchedEffect(settings.deviceId, settings.recoveryCodeMasked) {
        decryptedCode = localViewModel.getDecryptedRecoveryCode()
    }

    val cardData = remember(settings, decryptedCode) {
        PrintableRecoveryCardData(
            appName = strings.appTitle,
            deviceName = settings.deviceName,
            deviceId = settings.deviceId.ifBlank { "DEV-PENDING" },
            recoveryCode = decryptedCode.ifBlank { settings.recoveryCodeMasked },
            createdAtEpochMs = if (settings.recoveryCardCreatedAtEpochMs > 0L) {
                settings.recoveryCardCreatedAtEpochMs
            } else System.currentTimeMillis(),
            wakeWordLabel = settings.wakeWordLabel
        )
    }

    val qrBitmap = remember(cardData.deviceId, decryptedCode) {
        if (decryptedCode.isBlank()) null
        else {
            val payload = RecoveryCrypto.buildQrPayload(cardData.deviceId, decryptedCode)
            QrCodeHelper.generateQrBitmap(payload, 360)
        }
    }

    val savePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null && decryptedCode.isNotBlank()) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    RecoveryCardPdfPrinter.writePdfToStream(cardData, out)
                }
                Toast.makeText(context, "PDF saved", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, e.localizedMessage ?: "PDF failed", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val remoteMsg = remoteViewModel?.actionMessage?.collectAsStateWithLifecycle()?.value
    LaunchedEffect(remoteMsg) {
        if (!remoteMsg.isNullOrBlank()) {
            Toast.makeText(context, remoteMsg, Toast.LENGTH_SHORT).show()
            remoteViewModel.clearActionMessage()
        }
    }

    GlassBackdrop(modifier = modifier) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxSize()) {
                GlassTopBar(
                    title = strings.screenRecoveryCardTitle,
                    subtitle = strings.appSubtitle,
                    onBack = onBack
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Digital Glassmorphic Phone Identity Card
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(26.dp))
                            .border(1.5.dp, tokens.borderHighlight, RoundedCornerShape(26.dp))
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_recovery_card_art),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .matchParentSize()
                                .alpha(if (tokens.isDark) 0.55f else 0.22f)
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(tokens.cardFill.copy(alpha = 0.78f))
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.img_app_icon),
                                    contentDescription = strings.appTitle,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .border(1.dp, tokens.accentCyan, CircleShape)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = strings.cardHeaderTitle,
                                        style = MaterialTheme.typography.titleLarge,
                                        color = tokens.textPrimary
                                    )
                                    Text(
                                        text = strings.appTitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tokens.accentCyan
                                    )
                                }
                                GlassStatusPill(
                                    label = if (currentUser != null && settings.lastSyncedUid == currentUser.uid) {
                                        strings.syncedToCloudBadge
                                    } else {
                                        strings.notSyncedBadge
                                    },
                                    icon = if (currentUser != null) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                                    color = if (currentUser != null) EmeraldPulse else AmberBeacon
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${strings.deviceNameLabel}: ${cardData.deviceName}",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = tokens.textPrimary
                                    )
                                    Text(
                                        text = "${strings.deviceIdLabel}: ${cardData.deviceId}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = tokens.textSecondary
                                    )
                                    val dateText = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                                        .format(Date(cardData.createdAtEpochMs))
                                    Text(
                                        text = "${strings.cardCreatedAtLabel}: $dateText",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tokens.textSecondary
                                    )
                                }
                                IconButton(onClick = { showEditNameDialog = true }) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "Edit device name", tint = tokens.accentCyan)
                                }
                            }

                            // Secret Recovery Code Display (Protected by explicit reveal confirmation)
                            GlassCard(
                                modifier = Modifier.fillMaxWidth(),
                                accentBorder = tokens.accentCyan,
                                contentPadding = 14.dp
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = strings.recoveryCodeLabel,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = tokens.accentCyan
                                    )
                                    TextButton(
                                        onClick = {
                                            if (isRevealed) isRevealed = false
                                            else showRevealConfirmDialog = true
                                        },
                                        modifier = Modifier.testTag("reveal_code_button")
                                    ) {
                                        Icon(
                                            imageVector = if (isRevealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(if (isRevealed) strings.hideCodeBtn else strings.revealCodeBtn)
                                    }
                                }

                                val displayCode = if (isRevealed && decryptedCode.isNotBlank()) {
                                    RecoveryCrypto.formatCodeForDisplay(decryptedCode)
                                } else {
                                    settings.recoveryCodeMasked.ifBlank { "FVM-••••-••••-••••" }
                                }

                                Text(
                                    text = displayCode,
                                    style = MaterialTheme.typography.headlineSmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = tokens.textPrimary,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    textAlign = TextAlign.Center
                                )
                            }

                            // QR Thumbnail + Mandatory Offline Paper Backup Instruction
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (qrBitmap != null) {
                                    Box(
                                        modifier = Modifier
                                            .size(92.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Color.White)
                                            .clickable {
                                                if (isRevealed) showQrModal = true
                                                else showRevealConfirmDialog = true
                                            }
                                            .padding(4.dp)
                                    ) {
                                        Image(
                                            bitmap = qrBitmap.asImageBitmap(),
                                            contentDescription = strings.showQrBtn,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Rounded.WarningAmber,
                                            contentDescription = null,
                                            tint = AmberBeacon,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = strings.mandatorySaveCodeMsg,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = tokens.textPrimary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Card Actions: Copy, Print A4, Save PDF, Show QR, Safe Share
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    if (!isRevealed) {
                                        showRevealConfirmDialog = true
                                    } else if (decryptedCode.isNotBlank()) {
                                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cb.setPrimaryClip(ClipData.newPlainText("Recovery Code", decryptedCode))
                                        Toast.makeText(context, strings.codeCopiedToast, Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier.testTag("copy_recovery_code_button")
                            ) {
                                Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.copyCodeBtn)
                            }

                            OutlinedButton(
                                onClick = {
                                    if (decryptedCode.isNotBlank()) {
                                        RecoveryCardPdfPrinter.printRecoveryCard(context, cardData)
                                    }
                                },
                                modifier = Modifier.testTag("print_recovery_card_button")
                            ) {
                                Icon(Icons.Rounded.Print, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.printCardBtn)
                            }

                            OutlinedButton(
                                onClick = {
                                    savePdfLauncher.launch("FindMyVoicePro_Card_${cardData.deviceId}.pdf")
                                },
                                modifier = Modifier.testTag("save_pdf_card_button")
                            ) {
                                Icon(Icons.Rounded.PictureAsPdf, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.savePdfBtn)
                            }

                            OutlinedButton(
                                onClick = {
                                    if (isRevealed) showQrModal = true
                                    else showRevealConfirmDialog = true
                                },
                                modifier = Modifier.testTag("show_qr_card_button")
                            ) {
                                Icon(Icons.Rounded.QrCode2, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.showQrBtn)
                            }

                            OutlinedButton(
                                onClick = { showShareConfirmDialog = true },
                                modifier = Modifier.testTag("share_card_button")
                            ) {
                                Icon(Icons.Rounded.Share, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.shareCardBtn)
                            }
                        }
                    }

                    // Cloud Protection Sync & Revoke/Rotate Code
                    GlassCard(modifier = Modifier.fillMaxWidth(), elevated = true) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Security, null, tint = tokens.accentCyan)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = strings.securityWarningNote,
                                style = MaterialTheme.typography.bodyMedium,
                                color = tokens.textSecondary
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        if (currentUser == null) {
                            val credMgr = remember { CredentialManager.create(context) }
                            var signingIn by remember { mutableStateOf(false) }
                            LuminousActionButton(
                                text = strings.signInWithGoogle,
                                enabled = !signingIn,
                                onClick = {
                                    signingIn = true
                                    GoogleAuthManager.onGoogleSignInClicked(
                                        context = context,
                                        credentialManager = credMgr,
                                        scope = scope,
                                        onAuthSuccess = { signingIn = false },
                                        onAuthError = { msg ->
                                            signingIn = false
                                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                        },
                                        onAuthCancelled = { signingIn = false }
                                    )
                                },
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "card_google_signin_button"
                            )
                        } else if (remoteViewModel != null) {
                            LuminousActionButton(
                                text = strings.syncDeviceCloudBtn,
                                icon = Icons.Rounded.CloudDone,
                                onClick = { remoteViewModel.syncCurrentDeviceToCloud(settings) },
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "sync_device_cloud_button"
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                        }

                        OutlinedButton(
                            onClick = { showRotateConfirmDialog = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("rotate_recovery_code_button")
                        ) {
                            Icon(Icons.Rounded.Refresh, null, tint = CrimsonAlert)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.rotateCodeBtn, color = CrimsonAlert)
                        }
                    }

                    // 9-Step "How Do I Use the App?" Guide inside Card
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { showGuideExpanded = !showGuideExpanded }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = strings.howToUseTitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = tokens.accentCyan
                            )
                            Icon(
                                imageVector = if (showGuideExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = tokens.accentCyan
                            )
                        }

                        AnimatedVisibility(visible = showGuideExpanded) {
                            Column(
                                modifier = Modifier.padding(top = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                strings.howToUseSteps.forEach { step ->
                                    Text(
                                        text = step,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = tokens.textPrimary
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }

    // Dialog: Explicit approval before revealing full Recovery Code
    if (showRevealConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showRevealConfirmDialog = false },
            title = { Text(strings.revealConfirmTitle) },
            text = { Text(strings.revealConfirmBody) },
            confirmButton = {
                Button(onClick = {
                    isRevealed = true
                    showRevealConfirmDialog = false
                }) { Text(strings.confirmBtn) }
            },
            dismissButton = {
                TextButton(onClick = { showRevealConfirmDialog = false }) { Text(strings.cancelBtn) }
            }
        )
    }

    // Dialog: Explicit confirmation before sharing card
    if (showShareConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showShareConfirmDialog = false },
            title = { Text(strings.shareConfirmTitle) },
            text = { Text(strings.shareConfirmBody) },
            confirmButton = {
                Button(onClick = {
                    showShareConfirmDialog = false
                    if (decryptedCode.isNotBlank()) {
                        val uri = RecoveryCardPdfPrinter.createShareablePdfFile(context, cardData)
                        RecoveryCardPdfPrinter.launchSharePdfIntent(context, uri, strings.cardHeaderTitle)
                    }
                }) { Text(strings.confirmBtn) }
            },
            dismissButton = {
                TextButton(onClick = { showShareConfirmDialog = false }) { Text(strings.cancelBtn) }
            }
        )
    }

    // Dialog: Revoke & Rotate Recovery Code
    if (showRotateConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showRotateConfirmDialog = false },
            title = { Text(strings.rotateConfirmTitle) },
            text = { Text(strings.rotateConfirmBody) },
            confirmButton = {
                Button(onClick = {
                    showRotateConfirmDialog = false
                    scope.launch {
                        if (remoteViewModel != null && currentUser != null) {
                            remoteViewModel.rotateAndSyncRecoveryCode(
                                oldLookupKey = settings.activeLookupKey,
                                deviceId = cardData.deviceId
                            )
                        } else {
                            localViewModel.rotateLocalCodeOnly()
                        }
                        decryptedCode = localViewModel.getDecryptedRecoveryCode()
                    }
                }) { Text(strings.confirmBtn) }
            },
            dismissButton = {
                TextButton(onClick = { showRotateConfirmDialog = false }) { Text(strings.cancelBtn) }
            }
        )
    }

    // Dialog: Edit Device Name
    if (showEditNameDialog) {
        var nameInput by remember(settings.deviceName) { mutableStateOf(settings.deviceName) }
        AlertDialog(
            onDismissRequest = { showEditNameDialog = false },
            title = { Text(strings.deviceNameLabel) },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (nameInput.isNotBlank()) localViewModel.setDeviceName(nameInput)
                    showEditNameDialog = false
                }) { Text(strings.confirmBtn) }
            },
            dismissButton = {
                TextButton(onClick = { showEditNameDialog = false }) { Text(strings.cancelBtn) }
            }
        )
    }

    // Dialog: Full-screen QR Code Modal
    if (showQrModal && qrBitmap != null) {
        AlertDialog(
            onDismissRequest = { showQrModal = false },
            title = { Text(strings.showQrBtn) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(230.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White)
                            .padding(12.dp)
                    ) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = strings.showQrBtn,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = RecoveryCrypto.formatCodeForDisplay(decryptedCode),
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                        textAlign = TextAlign.Center
                    )
                }
            },
            confirmButton = {
                Button(onClick = { showQrModal = false }) { Text(strings.confirmBtn) }
            }
        )
    }
}
