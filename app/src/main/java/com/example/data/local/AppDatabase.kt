package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Entity(tableName = "wake_word_templates")
data class WakeWordTemplateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val wakeWordLabel: String,
    val sampleIndex: Int,
    val durationMs: Int,
    val qualityScore: Int,
    val framesJson: String,
    val createdAtEpochMs: Long = System.currentTimeMillis()
) {
    fun decodeFrames(): List<FloatArray> {
        return try {
            val matrix: List<List<Float>> = Json.decodeFromString(framesJson)
            matrix.map { it.toFloatArray() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        fun encodeFrames(frames: List<FloatArray>): String {
            return Json.encodeToString(frames.map { it.toList() })
        }
    }
}

@Entity(tableName = "cached_locations")
data class CachedLocationEntity(
    @PrimaryKey val deviceId: String,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val capturedAtEpochMs: Long,
    val pendingSync: Boolean
)

@Entity(tableName = "alert_history")
data class AlertHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val eventType: String,
    val title: String,
    val detail: String,
    val source: String, // "LOCAL" or "REMOTE"
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

@Dao
interface WakeWordTemplateDao {
    @Query("SELECT * FROM wake_word_templates ORDER BY sampleIndex ASC, createdAtEpochMs DESC")
    fun observeTemplates(): Flow<List<WakeWordTemplateEntity>>

    @Query("SELECT * FROM wake_word_templates ORDER BY sampleIndex ASC")
    suspend fun getAllTemplates(): List<WakeWordTemplateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTemplate(entity: WakeWordTemplateEntity)

    @Query("DELETE FROM wake_word_templates")
    suspend fun clearAll()

    @Query("DELETE FROM wake_word_templates WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface CachedLocationDao {
    @Query("SELECT * FROM cached_locations WHERE deviceId = :deviceId LIMIT 1")
    fun observeLocation(deviceId: String): Flow<CachedLocationEntity?>

    @Query("SELECT * FROM cached_locations WHERE deviceId = :deviceId LIMIT 1")
    suspend fun getLocation(deviceId: String): CachedLocationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLocation(entity: CachedLocationEntity)
}

@Dao
interface AlertHistoryDao {
    @Query("SELECT * FROM alert_history ORDER BY createdAtEpochMs DESC LIMIT 100")
    fun observeHistory(): Flow<List<AlertHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvent(entity: AlertHistoryEntity)

    @Query("DELETE FROM alert_history")
    suspend fun clearHistory()
}

@Database(
    entities = [
        WakeWordTemplateEntity::class,
        CachedLocationEntity::class,
        AlertHistoryEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun wakeWordTemplateDao(): WakeWordTemplateDao
    abstract fun cachedLocationDao(): CachedLocationDao
    abstract fun alertHistoryDao(): AlertHistoryDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "find_my_voice_local.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
