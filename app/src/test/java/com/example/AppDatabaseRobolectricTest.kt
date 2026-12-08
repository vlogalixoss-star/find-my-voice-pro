package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AlertHistoryEntity
import com.example.data.local.AppDatabase
import com.example.data.local.CachedLocationEntity
import com.example.data.local.WakeWordTemplateEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppDatabaseRobolectricTest {

    private lateinit var db: AppDatabase

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun daosPersistTemplatesCachedLocationsAndAlertHistory() = runBlocking {
        val frames = listOf(floatArrayOf(1.2f, -0.5f, 0.3f), floatArrayOf(0.8f, -0.1f, 0.9f))
        val encoded = WakeWordTemplateEntity.encodeFrames(frames)
        db.wakeWordTemplateDao().insertTemplate(
            WakeWordTemplateEntity(
                wakeWordLabel = "ياسين",
                sampleIndex = 1,
                durationMs = 640,
                qualityScore = 88,
                framesJson = encoded
            )
        )
        val templates = db.wakeWordTemplateDao().getAllTemplates()
        assertEquals(1, templates.size)
        assertEquals("ياسين", templates.first().wakeWordLabel)
        assertEquals(2, templates.first().decodeFrames().size)

        db.cachedLocationDao().upsertLocation(
            CachedLocationEntity(
                deviceId = "DEV-TEST-01",
                latitude = 24.7136,
                longitude = 46.6753,
                accuracyMeters = 12.5f,
                capturedAtEpochMs = 1_700_000_000_000L,
                pendingSync = true
            )
        )
        val cached = db.cachedLocationDao().observeLocation("DEV-TEST-01").first()
        assertNotNull(cached)
        assertTrue(cached!!.pendingSync)
        assertEquals(24.7136, cached.latitude, 0.0001)

        db.alertHistoryDao().insertEvent(
            AlertHistoryEntity(
                eventType = "VOICE_MATCH",
                title = "Wake Word Detected",
                detail = "Matched offline MFCC template",
                source = "LOCAL"
            )
        )
        val history = db.alertHistoryDao().observeHistory().first()
        assertEquals(1, history.size)
        assertEquals("VOICE_MATCH", history.first().eventType)
    }
}
