package com.example.data.local

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.audio.RingtoneId
import com.example.core.audio.VoiceMode
import com.example.core.crypto.KeystoreVault
import com.example.core.crypto.RecoveryCrypto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.userPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "find_my_voice_prefs"
)

enum class AppLanguage(val code: String, val isRtl: Boolean) {
    AR("ar", true),
    FR("fr", false),
    EN("en", false);

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code == code } ?: AR
    }
}

enum class ThemePreference {
    DARK,
    LIGHT,
    SYSTEM;

    companion object {
        fun fromRaw(raw: String?): ThemePreference =
            entries.firstOrNull { it.name == raw } ?: DARK
    }
}

data class UserSettings(
    val language: AppLanguage = AppLanguage.AR,
    val themePreference: ThemePreference = ThemePreference.DARK,
    val lowPowerVisuals: Boolean = false,
    val wakeWordLabel: String = "ياسين",
    val sensitivity: Int = 68,
    val voiceMode: VoiceMode = VoiceMode.MALE,
    val ringtoneId: RingtoneId = RingtoneId.BEACON_PULSE,
    val customRingtoneUri: String = "",
    val vibrateOnAlert: Boolean = true,
    val deviceId: String = "",
    val deviceName: String = Build.MODEL.orEmpty().ifBlank { "Android Phone" },
    val recoveryCodeMasked: String = "",
    val recoveryCardCreatedAtEpochMs: Long = 0L,
    val locationSharingEnabled: Boolean = false,
    val adsEnabled: Boolean = true,
    val onboardingCompleted: Boolean = false,
    val listeningRequested: Boolean = false,
    val activeLookupKey: String = "",
    val lastSyncedUid: String = ""
)

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val LANGUAGE = stringPreferencesKey("language")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val LOW_POWER_VISUALS = booleanPreferencesKey("low_power_visuals")
        val WAKE_WORD_LABEL = stringPreferencesKey("wake_word_label")
        val SENSITIVITY = intPreferencesKey("sensitivity")
        val VOICE_MODE = stringPreferencesKey("voice_mode")
        val RINGTONE_ID = stringPreferencesKey("ringtone_id")
        val CUSTOM_RINGTONE_URI = stringPreferencesKey("custom_ringtone_uri")
        val VIBRATE_ON_ALERT = booleanPreferencesKey("vibrate_on_alert")
        val DEVICE_ID = stringPreferencesKey("device_id")
        val DEVICE_NAME = stringPreferencesKey("device_name")
        val RECOVERY_CODE_MASKED = stringPreferencesKey("recovery_code_masked")
        val RECOVERY_CODE_CIPHER = stringPreferencesKey("recovery_code_cipher")
        val RECOVERY_CARD_CREATED_AT = longPreferencesKey("recovery_card_created_at")
        val LOCATION_SHARING_ENABLED = booleanPreferencesKey("location_sharing_enabled")
        val ADS_ENABLED = booleanPreferencesKey("ads_enabled")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val LISTENING_REQUESTED = booleanPreferencesKey("listening_requested")
        val ACTIVE_LOOKUP_KEY = stringPreferencesKey("active_lookup_key")
        val LAST_SYNCED_UID = stringPreferencesKey("last_synced_uid")
    }

    val settingsFlow: Flow<UserSettings> = context.userPrefsDataStore.data.map { prefs ->
        UserSettings(
            language = AppLanguage.fromCode(prefs[Keys.LANGUAGE]),
            themePreference = ThemePreference.fromRaw(prefs[Keys.THEME_MODE]),
            lowPowerVisuals = prefs[Keys.LOW_POWER_VISUALS] ?: false,
            wakeWordLabel = prefs[Keys.WAKE_WORD_LABEL] ?: "ياسين",
            sensitivity = prefs[Keys.SENSITIVITY] ?: 68,
            voiceMode = VoiceMode.fromRaw(prefs[Keys.VOICE_MODE]),
            ringtoneId = RingtoneId.fromId(prefs[Keys.RINGTONE_ID]),
            customRingtoneUri = prefs[Keys.CUSTOM_RINGTONE_URI].orEmpty(),
            vibrateOnAlert = prefs[Keys.VIBRATE_ON_ALERT] ?: true,
            deviceId = prefs[Keys.DEVICE_ID] ?: "",
            deviceName = prefs[Keys.DEVICE_NAME] ?: Build.MODEL.orEmpty().ifBlank { "Android Phone" },
            recoveryCodeMasked = prefs[Keys.RECOVERY_CODE_MASKED] ?: "",
            recoveryCardCreatedAtEpochMs = prefs[Keys.RECOVERY_CARD_CREATED_AT] ?: 0L,
            locationSharingEnabled = prefs[Keys.LOCATION_SHARING_ENABLED] ?: false,
            adsEnabled = prefs[Keys.ADS_ENABLED] ?: true,
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            listeningRequested = prefs[Keys.LISTENING_REQUESTED] ?: false,
            activeLookupKey = prefs[Keys.ACTIVE_LOOKUP_KEY] ?: "",
            lastSyncedUid = prefs[Keys.LAST_SYNCED_UID] ?: ""
        )
    }

    /**
     * Ensures unique Device ID and strong random Recovery Code are initialized on first launch.
     * Returns the newly created (or existing decrypted) recovery code for the owner's local card.
     */
    suspend fun ensureDeviceIdentityInitialized(): Pair<String, String> {
        val current = context.userPrefsDataStore.data.first()
        val existingId = current[Keys.DEVICE_ID].orEmpty()
        val existingCipher = current[Keys.RECOVERY_CODE_CIPHER].orEmpty()
        val decrypted = KeystoreVault.decrypt(existingCipher)

        if (existingId.isNotBlank() && decrypted.isNotBlank()) {
            return existingId to decrypted
        }

        val newId = existingId.ifBlank { RecoveryCrypto.generateDeviceId() }
        val newCode = decrypted.ifBlank { RecoveryCrypto.generateRecoveryCode() }
        val lookupKey = RecoveryCrypto.deriveLookupKey(newCode)
        val now = System.currentTimeMillis()

        context.userPrefsDataStore.edit { prefs ->
            prefs[Keys.DEVICE_ID] = newId
            if (prefs[Keys.DEVICE_NAME].isNullOrBlank()) {
                prefs[Keys.DEVICE_NAME] = Build.MODEL.orEmpty().ifBlank { "Android Phone" }
            }
            prefs[Keys.RECOVERY_CODE_CIPHER] = KeystoreVault.encrypt(newCode)
            prefs[Keys.RECOVERY_CODE_MASKED] = RecoveryCrypto.maskCodeHint(newCode)
            prefs[Keys.ACTIVE_LOOKUP_KEY] = lookupKey
            if ((prefs[Keys.RECOVERY_CARD_CREATED_AT] ?: 0L) == 0L) {
                prefs[Keys.RECOVERY_CARD_CREATED_AT] = now
            }
        }
        return newId to newCode
    }

    suspend fun getDecryptedRecoveryCode(): String {
        val prefs = context.userPrefsDataStore.data.first()
        val cipher = prefs[Keys.RECOVERY_CODE_CIPHER].orEmpty()
        val decrypted = KeystoreVault.decrypt(cipher)
        if (decrypted.isNotBlank()) return decrypted
        return ensureDeviceIdentityInitialized().second
    }

    suspend fun rotateLocalRecoveryCode(): String {
        val newCode = RecoveryCrypto.generateRecoveryCode()
        val lookupKey = RecoveryCrypto.deriveLookupKey(newCode)
        val now = System.currentTimeMillis()
        context.userPrefsDataStore.edit { prefs ->
            if (prefs[Keys.DEVICE_ID].isNullOrBlank()) {
                prefs[Keys.DEVICE_ID] = RecoveryCrypto.generateDeviceId()
            }
            prefs[Keys.RECOVERY_CODE_CIPHER] = KeystoreVault.encrypt(newCode)
            prefs[Keys.RECOVERY_CODE_MASKED] = RecoveryCrypto.maskCodeHint(newCode)
            prefs[Keys.ACTIVE_LOOKUP_KEY] = lookupKey
            prefs[Keys.RECOVERY_CARD_CREATED_AT] = now
        }
        return newCode
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.userPrefsDataStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun setThemePreference(theme: ThemePreference) {
        context.userPrefsDataStore.edit { it[Keys.THEME_MODE] = theme.name }
    }

    suspend fun setLowPowerVisuals(enabled: Boolean) {
        context.userPrefsDataStore.edit { it[Keys.LOW_POWER_VISUALS] = enabled }
    }

    suspend fun setWakeWordLabel(label: String) {
        context.userPrefsDataStore.edit { it[Keys.WAKE_WORD_LABEL] = label.trim().take(40) }
    }

    suspend fun setSensitivity(value: Int) {
        context.userPrefsDataStore.edit { it[Keys.SENSITIVITY] = value.coerceIn(10, 100) }
    }

    suspend fun setVoiceMode(mode: VoiceMode) {
        context.userPrefsDataStore.edit { it[Keys.VOICE_MODE] = mode.name }
    }

    suspend fun setRingtoneId(ringtoneId: RingtoneId) {
        context.userPrefsDataStore.edit { it[Keys.RINGTONE_ID] = ringtoneId.id }
    }

    suspend fun setCustomRingtoneUri(uri: String?) {
        context.userPrefsDataStore.edit {
            if (uri.isNullOrBlank()) it.remove(Keys.CUSTOM_RINGTONE_URI)
            else it[Keys.CUSTOM_RINGTONE_URI] = uri
        }
    }

    suspend fun setVibrateOnAlert(enabled: Boolean) {
        context.userPrefsDataStore.edit { it[Keys.VIBRATE_ON_ALERT] = enabled }
    }

    suspend fun setDeviceName(name: String) {
        context.userPrefsDataStore.edit { it[Keys.DEVICE_NAME] = name.trim().take(60) }
    }

    suspend fun setLocationSharingEnabled(enabled: Boolean) {
        context.userPrefsDataStore.edit { it[Keys.LOCATION_SHARING_ENABLED] = enabled }
    }

    suspend fun setAdsEnabled(enabled: Boolean) {
        context.userPrefsDataStore.edit { it[Keys.ADS_ENABLED] = enabled }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.userPrefsDataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setListeningRequested(listening: Boolean) {
        context.userPrefsDataStore.edit { it[Keys.LISTENING_REQUESTED] = listening }
    }

    suspend fun setLastSyncedUid(uid: String) {
        context.userPrefsDataStore.edit { it[Keys.LAST_SYNCED_UID] = uid }
    }
}
