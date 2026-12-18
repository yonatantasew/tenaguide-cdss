package org.lmhprep.clinicalvoice.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "clinical_queries")
data class ClinicalQueryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val queryText: String,
    val language: String = "en",
    val audioFilePath: String? = null,
    val status: String = "pending", // pending | synced | failed
    val urgency: String? = null,
    val answer: String? = null,
    val citations: String? = null,
    val ttsAudioPath: String? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
)

@Dao
interface ClinicalQueryDao {
    @Insert
    suspend fun insert(item: ClinicalQueryEntity): Long

    @Query("SELECT * FROM clinical_queries WHERE status = 'pending' ORDER BY createdAtMs ASC")
    suspend fun getPending(): List<ClinicalQueryEntity>

    @Query("SELECT COUNT(*) FROM clinical_queries WHERE status = 'pending'")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT * FROM clinical_queries ORDER BY createdAtMs DESC LIMIT 1")
    fun observeLatest(): Flow<ClinicalQueryEntity?>

    @Query("SELECT * FROM clinical_queries ORDER BY createdAtMs ASC")
    fun observeAll(): Flow<List<ClinicalQueryEntity>>

    @Query(
        "UPDATE clinical_queries SET queryText = :queryText, status = :status, urgency = :urgency, " +
            "answer = :answer, citations = :citations, ttsAudioPath = :ttsAudioPath WHERE id = :id"
    )
    suspend fun updateResult(
        id: Long,
        queryText: String,
        status: String,
        urgency: String,
        answer: String,
        citations: String,
        ttsAudioPath: String?,
    )
}

@Database(entities = [ClinicalQueryEntity::class], version = 2, exportSchema = false)
abstract class CdssDatabase : RoomDatabase() {
    abstract fun clinicalQueryDao(): ClinicalQueryDao

    companion object {
        @Volatile
        private var instance: CdssDatabase? = null

        fun get(context: Context): CdssDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    CdssDatabase::class.java,
                    "clinical_voice_cdss.db",
                ).fallbackToDestructiveMigration().build().also { instance = it }
            }
    }
}
