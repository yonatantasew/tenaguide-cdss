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
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "clinical_queries")
data class ClinicalQueryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val conversationId: String = "default",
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

data class ConversationSummary(
    val conversationId: String,
    val title: String,
    val messageCount: Int,
    val lastMessageAtMs: Long,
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

    @Query("SELECT * FROM clinical_queries WHERE conversationId = :conversationId ORDER BY createdAtMs ASC")
    fun observeByConversation(conversationId: String): Flow<List<ClinicalQueryEntity>>

    @Query(
        "SELECT conversationId, " +
            "(SELECT queryText FROM clinical_queries q2 WHERE q2.conversationId = q.conversationId ORDER BY q2.createdAtMs ASC LIMIT 1) AS title, " +
            "COUNT(*) AS messageCount, " +
            "MAX(createdAtMs) AS lastMessageAtMs " +
            "FROM clinical_queries q " +
            "GROUP BY conversationId " +
            "ORDER BY lastMessageAtMs DESC"
    )
    fun observeConversations(): Flow<List<ConversationSummary>>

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

@Database(entities = [ClinicalQueryEntity::class], version = 3, exportSchema = false)
abstract class CdssDatabase : RoomDatabase() {
    abstract fun clinicalQueryDao(): ClinicalQueryDao

    companion object {
        @Volatile
        private var instance: CdssDatabase? = null

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE clinical_queries ADD COLUMN conversationId TEXT NOT NULL DEFAULT 'default'"
                )
            }
        }

        fun get(context: Context): CdssDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    CdssDatabase::class.java,
                    "clinical_voice_cdss.db",
                ).addMigrations(MIGRATION_2_3).build().also { instance = it }
            }
    }
}
