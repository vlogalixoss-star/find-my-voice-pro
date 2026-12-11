package com.example.data.remote

import android.content.Context
import android.os.Build
import com.example.R
import com.example.core.audio.RingtoneId
import com.example.core.audio.VoiceMode
import com.example.core.crypto.RecoveryCrypto
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

sealed interface RecoveryVerifyOutcome {
    data class Success(val device: DeviceRemoteDto) : RecoveryVerifyOutcome
    data class RateLimited(val remainingSeconds: Long) : RecoveryVerifyOutcome
    data class InvalidCode(val attemptsLeft: Int) : RecoveryVerifyOutcome
    data class RevokedCode(val message: String) : RecoveryVerifyOutcome
    data class Error(val message: String) : RecoveryVerifyOutcome
}

class RemoteRecoveryRepository(
    private val dbProvider: () -> FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val onUnreachable: () -> Unit = {}
) {
    constructor(db: FirebaseFirestore, auth: FirebaseAuth = Firebase.auth) : this({ db }, auth)

    constructor(context: Context) : this(
        { FirestoreProvider.instance(context.applicationContext) },
        Firebase.auth,
        { FirestoreProvider.probeAndSelect(context.applicationContext) }
    )

    // Resolved on every call so a database switch made by FirestoreProvider takes effect at once
    private val db: FirebaseFirestore
        get() = dbProvider()

    /** Retries a read once when the cloud database is unreachable (and re-checks which database works). */
    private suspend fun <T> withRetry(block: suspend () -> T): T {
        var attempt = 0
        while (true) {
            try {
                return block()
            } catch (e: FirebaseFirestoreException) {
                if (e.code != FirebaseFirestoreException.Code.UNAVAILABLE || attempt >= 1) throw e
                attempt++
                onUnreachable()
                delay(4_000L)
            }
        }
    }

    private fun friendlyMessage(e: Exception, fallback: String): String {
        val fsError = generateSequence<Throwable>(e) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        return when (fsError?.code) {
            FirebaseFirestoreException.Code.UNAVAILABLE ->
                "Cloud database unreachable (UNAVAILABLE). Check the internet, then retry. " +
                    "If it persists, create the Firestore database in the Firebase console.\n" +
                    "تعذّر الوصول إلى قاعدة البيانات السحابية. تحقق من الإنترنت ثم أعد المحاولة. " +
                    "وإن استمر الأمر فأنشئ قاعدة Firestore في Firebase."
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "Firestore rules refused the request (PERMISSION_DENIED). Publish firestore.rules in the Firebase console.\n" +
                    "رفضت قواعد Firestore الطلب. انشر ملف firestore.rules في Firebase."
            FirebaseFirestoreException.Code.NOT_FOUND ->
                "Firestore database not found (NOT_FOUND). Create it in the Firebase console.\n" +
                    "قاعدة Firestore غير موجودة. أنشئها في Firebase."
            else -> e.localizedMessage ?: fallback
        }
    }

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Username account required before remote recovery operations.")
    }

    fun observeOwnedDevices(uid: String): Flow<List<DeviceRemoteDto>> = flow {
        if (uid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "devices"
        emitAll(
            db.collection(path)
                .whereEqualTo("ownerUid", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        DeviceRemoteDto::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeAuthorizedDevices(uid: String): Flow<List<DeviceRemoteDto>> = flow {
        if (uid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "devices"
        emitAll(
            db.collection(path)
                .whereArrayContains("authorizedUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        DeviceRemoteDto::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeDevice(deviceId: String): Flow<DeviceRemoteDto?> = flow {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank() || deviceId.isBlank()) {
            emit(null)
            return@flow
        }
        val path = "devices/$deviceId"
        emitAll(
            db.collection("devices").document(deviceId)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(
                            DeviceRemoteDto::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeAuditLogs(deviceId: String, uid: String): Flow<List<AuditLogRemoteDto>> = flow {
        if (uid.isBlank() || deviceId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "devices/$deviceId/audit_logs"
        emitAll(
            db.collection("devices").document(deviceId).collection("audit_logs")
                .whereArrayContains("authorizedUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        AuditLogRemoteDto::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun registerOrSyncOwnDevice(
        deviceId: String,
        deviceName: String,
        wakeWordLabel: String,
        voiceMode: VoiceMode,
        ringtoneId: RingtoneId,
        recoveryCode: String,
        locationSharingEnabled: Boolean,
        onlineStatus: String
    ): Result<Unit> {
        var docPath = "devices/$deviceId"
        return try {
            val uid = requireUserId()
            require(deviceId.isNotBlank()) { "Device ID required" }
            val safeName = deviceName.trim().ifBlank { "Android Phone" }.take(60)
            val safeModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "Android" }.take(80)
            val safeWakeWord = wakeWordLabel.trim().ifBlank { "ياسين" }.take(40)
            val lookupKey = RecoveryCrypto.deriveLookupKey(recoveryCode)
            val hint = RecoveryCrypto.maskCodeHint(recoveryCode)

            val docRef = db.collection("devices").document(deviceId)
            docPath = docRef.path
            val existingSnap = withRetry { docRef.get().await() }

            if (!existingSnap.exists()) {
                val payload = mapOf(
                    "ownerUid" to uid,
                    "deviceName" to safeName,
                    "deviceModel" to safeModel,
                    "wakeWordLabel" to safeWakeWord,
                    "voiceMode" to voiceMode.name,
                    "ringtoneId" to ringtoneId.id,
                    "codeHint" to hint,
                    "activeLookupKey" to lookupKey,
                    "lastProofKey" to "",
                    "onlineStatus" to onlineStatus,
                    "locationSharingEnabled" to locationSharingEnabled,
                    "hasLocation" to false,
                    "lastLat" to 0.0,
                    "lastLng" to 0.0,
                    "accuracyMeters" to 0.0,
                    "remoteAlertCommand" to "NONE",
                    "remoteAlertNonce" to "",
                    "remoteAlertStatus" to "IDLE",
                    "authorizedUids" to listOf(uid),
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
                ensureRecoveryLinkExists(uid, deviceId, recoveryCode, lookupKey)
                appendAuditLog(
                    deviceId = deviceId,
                    ownerUid = uid,
                    authorizedUids = listOf(uid),
                    eventType = "DEVICE_LINKED",
                    title = "Device Registered",
                    detail = "Device $safeName registered for secure remote recovery"
                )
            } else {
                docRef.update(
                    mapOf(
                        "deviceName" to safeName,
                        "wakeWordLabel" to safeWakeWord,
                        "voiceMode" to voiceMode.name,
                        "ringtoneId" to ringtoneId.id,
                        "onlineStatus" to onlineStatus,
                        "locationSharingEnabled" to locationSharingEnabled,
                        "lastSeenAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                ensureRecoveryLinkExists(uid, deviceId, recoveryCode, lookupKey)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    private suspend fun ensureRecoveryLinkExists(
        uid: String,
        deviceId: String,
        recoveryCode: String,
        lookupKey: String
    ) {
        val linkRef = db.collection("recovery_links").document(lookupKey)
        val snap = withRetry { linkRef.get().await() }
        if (!snap.exists()) {
            val salt = RecoveryCrypto.generateSaltHex()
            val verifier = RecoveryCrypto.deriveVerifierHash(recoveryCode, salt)
            linkRef.set(
                mapOf(
                    "ownerUid" to uid,
                    "deviceId" to deviceId,
                    "salt" to salt,
                    "verifierHash" to verifier,
                    "revoked" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }

    suspend fun rotateRecoveryCodeOnServer(
        deviceId: String,
        oldLookupKey: String,
        newRecoveryCode: String
    ): Result<Unit> {
        var docPath = "devices/$deviceId"
        return try {
            val uid = requireUserId()
            val newLookupKey = RecoveryCrypto.deriveLookupKey(newRecoveryCode)
            val salt = RecoveryCrypto.generateSaltHex()
            val verifier = RecoveryCrypto.deriveVerifierHash(newRecoveryCode, salt)
            val hint = RecoveryCrypto.maskCodeHint(newRecoveryCode)

            // 1. Delete old lookup link if valid SHA-256
            if (oldLookupKey.length == 64 && oldLookupKey != newLookupKey) {
                try {
                    db.collection("recovery_links").document(oldLookupKey).delete().await()
                } catch (_: Exception) {
                }
            }

            // 2. Create new hashed recovery link
            val newLinkPath = "recovery_links/$newLookupKey"
            docPath = newLinkPath
            db.collection("recovery_links").document(newLookupKey).set(
                mapOf(
                    "ownerUid" to uid,
                    "deviceId" to deviceId,
                    "salt" to salt,
                    "verifierHash" to verifier,
                    "revoked" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            // 3. Update device: reset authorizedUids to owner only so prior linked phones lose access
            docPath = "devices/$deviceId"
            db.collection("devices").document(deviceId).update(
                mapOf(
                    "codeHint" to hint,
                    "activeLookupKey" to newLookupKey,
                    "lastProofKey" to "",
                    "authorizedUids" to listOf(uid),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            appendAuditLog(
                deviceId = deviceId,
                ownerUid = uid,
                authorizedUids = listOf(uid),
                eventType = "CODE_ROTATED",
                title = "Recovery Code Rotated",
                detail = "Previous recovery code revoked and prior helper sessions unlinked"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun unlinkAndRemoveDevice(deviceId: String, activeLookupKey: String): Result<Unit> {
        var docPath = "devices/$deviceId"
        return try {
            requireUserId()
            if (activeLookupKey.length == 64) {
                try {
                    docPath = "recovery_links/$activeLookupKey"
                    db.collection("recovery_links").document(activeLookupKey).delete().await()
                } catch (_: Exception) {
                }
            }
            docPath = "devices/$deviceId"
            db.collection("devices").document(deviceId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun unlinkHelperFromDevice(deviceId: String): Result<Unit> {
        val docPath = "devices/$deviceId"
        return try {
            val uid = requireUserId()
            val snap = db.collection("devices").document(deviceId).get().await()
            val device = snap.toObject(DeviceRemoteDto::class.java)
                ?: return Result.failure(IllegalStateException("Device not found"))
            if (device.ownerUid == uid) {
                // Owner unlinking all helpers
                db.collection("devices").document(deviceId).update(
                    mapOf(
                        "authorizedUids" to listOf(uid),
                        "lastProofKey" to "",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                // Helper removing their own access isn't needed if owner rotates, or sign out locally
                db.collection("devices").document(deviceId).update(
                    mapOf(
                        "remoteAlertStatus" to "IDLE",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateDeviceLocation(
        deviceId: String,
        lat: Double,
        lng: Double,
        accuracyMeters: Double,
        onlineStatus: String = "ONLINE"
    ): Result<Unit> {
        val docPath = "devices/$deviceId"
        return try {
            requireUserId()
            db.collection("devices").document(deviceId).update(
                mapOf(
                    "hasLocation" to true,
                    "lastLat" to lat.coerceIn(-90.0, 90.0),
                    "lastLng" to lng.coerceIn(-180.0, 180.0),
                    "accuracyMeters" to accuracyMeters.coerceIn(0.0, 100000.0),
                    "onlineStatus" to onlineStatus,
                    "locationUpdatedAt" to FieldValue.serverTimestamp(),
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun setDeviceOnlineStatus(deviceId: String, onlineStatus: String): Result<Unit> {
        val docPath = "devices/$deviceId"
        return try {
            requireUserId()
            db.collection("devices").document(deviceId).update(
                mapOf(
                    "onlineStatus" to onlineStatus,
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    /**
     * Verifies a Recovery Code with per-user rate limiting (max 5 failed attempts -> 15 min lockout)
     * and PBKDF2 constant-time verification. Links the current authenticated account to the device.
     */
    suspend fun verifyAndLinkLostDevice(rawCode: String): RecoveryVerifyOutcome {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return RecoveryVerifyOutcome.Error(e.message ?: "Authentication required")
        }

        if (!RecoveryCrypto.isValidCodeFormat(rawCode)) {
            return RecoveryVerifyOutcome.InvalidCode(MAX_ATTEMPTS)
        }

        val attemptRef = db.collection("users").document(uid)
            .collection("recovery_attempts").document("default")

        return try {
            val nowMs = System.currentTimeMillis()
            val attemptSnap = withRetry { attemptRef.get().await() }
            val attempt = if (attemptSnap.exists()) {
                attemptSnap.toObject(RecoveryAttemptRemoteDto::class.java)
            } else null

            if (attempt != null && attempt.lockedUntilEpochMs > nowMs) {
                val remainingSec = ((attempt.lockedUntilEpochMs - nowMs) / 1000L).coerceAtLeast(1L)
                return RecoveryVerifyOutcome.RateLimited(remainingSec)
            }

            val lookupKey = RecoveryCrypto.deriveLookupKey(rawCode)
            val linkSnap = withRetry { db.collection("recovery_links").document(lookupKey).get().await() }
            if (!linkSnap.exists()) {
                val attemptsLeft = recordFailedAttempt(uid, attemptRef, attempt, nowMs)
                return if (attemptsLeft <= 0) {
                    RecoveryVerifyOutcome.RateLimited(LOCKOUT_SECONDS)
                } else {
                    RecoveryVerifyOutcome.InvalidCode(attemptsLeft)
                }
            }

            val link = linkSnap.toObject(RecoveryLinkRemoteDto::class.java)
                ?: return RecoveryVerifyOutcome.InvalidCode(MAX_ATTEMPTS)

            if (link.revoked) {
                return RecoveryVerifyOutcome.RevokedCode("Recovery code has been revoked by owner.")
            }

            val verified = RecoveryCrypto.verifyCode(rawCode, link.salt, link.verifierHash)
            if (!verified) {
                val attemptsLeft = recordFailedAttempt(uid, attemptRef, attempt, nowMs)
                return if (attemptsLeft <= 0) {
                    RecoveryVerifyOutcome.RateLimited(LOCKOUT_SECONDS)
                } else {
                    RecoveryVerifyOutcome.InvalidCode(attemptsLeft)
                }
            }

            // Reset rate limit counter upon valid cryptographic proof
            resetAttempts(uid, attemptRef)

            val deviceRef = db.collection("devices").document(link.deviceId)
            if (link.ownerUid != uid) {
                deviceRef.update(
                    mapOf(
                        "authorizedUids" to FieldValue.arrayUnion(uid),
                        "lastProofKey" to lookupKey,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val deviceSnap = withRetry { deviceRef.get().await() }
            val device = deviceSnap.toObject(
                DeviceRemoteDto::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: return RecoveryVerifyOutcome.Error("Device record no longer exists.")

            appendAuditLog(
                deviceId = device.id,
                ownerUid = device.ownerUid,
                authorizedUids = (device.authorizedUids + uid).distinct(),
                eventType = "RECOVERY_LINKED",
                title = "Recovery Session Authorized",
                detail = "Verified cryptographic recovery code from controller device"
            )

            RecoveryVerifyOutcome.Success(device)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "recovery_links")
            RecoveryVerifyOutcome.Error(friendlyMessage(e, "Verification failed"))
        }
    }

    private suspend fun recordFailedAttempt(
        uid: String,
        attemptRef: com.google.firebase.firestore.DocumentReference,
        current: RecoveryAttemptRemoteDto?,
        nowMs: Long
    ): Int {
        val prevCount = if (current != null && current.lockedUntilEpochMs <= nowMs) {
            current.failedCount.toInt()
        } else 0
        val newCount = (prevCount + 1).coerceAtMost(MAX_ATTEMPTS)
        val lockUntil = if (newCount >= MAX_ATTEMPTS) nowMs + LOCKOUT_SECONDS * 1000L else 0L
        val payload = mapOf(
            "userId" to uid,
            "failedCount" to newCount,
            "lockedUntilEpochMs" to lockUntil,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        attemptRef.set(payload).await()
        return (MAX_ATTEMPTS - newCount).coerceAtLeast(0)
    }

    private suspend fun resetAttempts(
        uid: String,
        attemptRef: com.google.firebase.firestore.DocumentReference
    ) {
        attemptRef.set(
            mapOf(
                "userId" to uid,
                "failedCount" to 0,
                "lockedUntilEpochMs" to 0L,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    suspend fun sendRemoteAlertCommand(
        device: DeviceRemoteDto,
        command: String
    ): Result<Unit> {
        val docPath = "devices/${device.id}"
        return try {
            requireUserId()
            val nonce = UUID.randomUUID().toString().take(24)
            val status = if (command == "STOP") "STOPPED" else "PENDING"
            db.collection("devices").document(device.id).update(
                mapOf(
                    "remoteAlertCommand" to command,
                    "remoteAlertNonce" to nonce,
                    "remoteAlertStatus" to status,
                    "remoteAlertUpdatedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            appendAuditLog(
                deviceId = device.id,
                ownerUid = device.ownerUid,
                authorizedUids = device.authorizedUids,
                eventType = if (command == "STOP") "REMOTE_ALERT_STOPPED" else "REMOTE_ALERT_SENT",
                title = "Remote Command: $command",
                detail = "Command dispatched ($status) for ${device.deviceName}"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun acknowledgeRemoteCommand(
        deviceId: String,
        newStatus: String
    ): Result<Unit> {
        val docPath = "devices/$deviceId"
        return try {
            requireUserId()
            db.collection("devices").document(deviceId).update(
                mapOf(
                    "remoteAlertStatus" to newStatus,
                    "remoteAlertUpdatedAt" to FieldValue.serverTimestamp(),
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun appendAuditLog(
        deviceId: String,
        ownerUid: String,
        authorizedUids: List<String>,
        eventType: String,
        title: String,
        detail: String
    ): Result<Unit> {
        val docPath = "devices/$deviceId/audit_logs"
        return try {
            val uid = requireUserId()
            val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val safeAuthorized = (authorizedUids + ownerUid).distinct().take(5)
            db.collection("devices").document(deviceId)
                .collection("audit_logs").document(logId)
                .set(
                    mapOf(
                        "actorUid" to uid,
                        "ownerUid" to ownerUid,
                        "authorizedUids" to safeAuthorized,
                        "eventType" to eventType.take(40),
                        "title" to title.take(120),
                        "detail" to detail.take(300),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    companion object {
        const val MAX_ATTEMPTS = 5
        const val LOCKOUT_SECONDS = 15L * 60L
    }
}
