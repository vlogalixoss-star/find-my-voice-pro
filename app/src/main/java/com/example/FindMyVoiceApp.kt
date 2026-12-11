package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.example.core.ads.AdManager
import com.example.data.remote.AnonymousSession
import com.example.data.remote.FirestoreProvider
import org.osmdroid.config.Configuration
import java.io.File

class FindMyVoiceApp : Application() {

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        configureOsmdroid()
        AdManager.initializeIfConfigured(this)
        AnonymousSession.init(this)
        AnonymousSession.ensureSignedIn()
        FirestoreProvider.probeAndSelect(this)
    }

    private fun configureOsmdroid() {
        val osmdroidBase = File(cacheDir, "osmdroid").apply { mkdirs() }
        val osmdroidTiles = File(osmdroidBase, "tiles").apply { mkdirs() }
        Configuration.getInstance().apply {
            userAgentValue = packageName
            osmdroidBasePath = osmdroidBase
            osmdroidTileCache = osmdroidTiles
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return

            val voiceChannel = NotificationChannel(
                CHANNEL_VOICE_LISTENING,
                "Voice Keyword Listening",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Active microphone listening for your offline wake word."
                setShowBadge(false)
            }

            val alertChannel = NotificationChannel(
                CHANNEL_ACTIVE_ALERT,
                "Phone Finder Alert",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Active audio alert when your phone responds."
            }

            val locationChannel = NotificationChannel(
                CHANNEL_LOCATION_RECOVERY,
                "Remote Recovery Sync",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Location sharing and remote alert command listener."
                setShowBadge(false)
            }

            nm.createNotificationChannels(listOf(voiceChannel, alertChannel, locationChannel))
        }
    }

    companion object {
        const val CHANNEL_VOICE_LISTENING = "fmv_voice_listening"
        const val CHANNEL_ACTIVE_ALERT = "fmv_active_alert"
        const val CHANNEL_LOCATION_RECOVERY = "fmv_location_recovery"
    }
}
