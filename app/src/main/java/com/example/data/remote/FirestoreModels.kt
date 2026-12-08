package com.example.data.remote

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class DeviceRemoteDto(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val deviceName: String = "",
    val deviceModel: String = "",
    val wakeWordLabel: String = "",
    val voiceMode: String = "MALE",
    val ringtoneId: String = "beacon_pulse",
    val codeHint: String = "",
    val activeLookupKey: String = "",
    val lastProofKey: String = "",
    val onlineStatus: String = "OFFLINE",
    val locationSharingEnabled: Boolean = false,
    val hasLocation: Boolean = false,
    val lastLat: Double = 0.0,
    val lastLng: Double = 0.0,
    val accuracyMeters: Double = 0.0,
    val locationUpdatedAt: Timestamp? = null,
    val lastSeenAt: Timestamp? = null,
    val remoteAlertCommand: String = "NONE",
    val remoteAlertNonce: String = "",
    val remoteAlertStatus: String = "IDLE",
    val remoteAlertUpdatedAt: Timestamp? = null,
    val authorizedUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RecoveryLinkRemoteDto(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val deviceId: String = "",
    val salt: String = "",
    val verifierHash: String = "",
    val revoked: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AuditLogRemoteDto(
    @DocumentId val id: String = "",
    val actorUid: String = "",
    val ownerUid: String = "",
    val authorizedUids: List<String> = emptyList(),
    val eventType: String = "",
    val title: String = "",
    val detail: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RecoveryAttemptRemoteDto(
    @DocumentId val id: String = "",
    val userId: String = "",
    val failedCount: Long = 0L,
    val lockedUntilEpochMs: Long = 0L,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
