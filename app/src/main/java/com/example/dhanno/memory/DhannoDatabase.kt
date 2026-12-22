package com.example.dhanno.memory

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
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "memories")
data class MemoryEntity(
    @PrimaryKey val id: String,
    val type: String,
    val memoryKey: String,
    val content: String,
    val tagsCsv: String,
    val importance: Int,
    val consentGranted: Boolean,
    val isPrivate: Boolean,
    val source: String,
    val version: Int,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val syncedToCloud: Boolean,
)

@Entity(tableName = "memory_conflicts")
data class ConflictEntity(
    @PrimaryKey val id: String,
    val memoryKey: String,
    val existingId: String,
    val existingValue: String,
    val incomingValue: String,
    val detectedAtMs: Long,
    val resolved: Boolean,
)

@Entity(tableName = "pending_sync_queue")
data class PendingSyncEntity(
    @PrimaryKey val id: String,
    val entityType: String,
    val entityId: String,
    val operation: String,
    val payloadJson: String,
    val retryCount: Int,
    val status: String, // PENDING | SYNCED | FAILED
    val createdAtMs: Long,
)

@Entity(tableName = "audit_logs")
data class AuditLogEntity(
    @PrimaryKey val id: String,
    val actor: String,
    val role: String,
    val action: String,
    val resource: String,
    val outcome: String,
    val metadataJson: String,
    val timestampMs: Long,
)

@Entity(tableName = "trade_journal")
data class TradeJournalEntity(
    @PrimaryKey val id: String,
    val symbol: String,
    val side: String, // BUY | SELL
    val quantity: Int,
    val entryPrice: Double,
    val stopLoss: Double,
    val targetPrice: Double,
    val exitPrice: Double?,
    val pnl: Double,
    val mode: String, // PAPER only (LIVE locked)
    val rationale: String,
    val status: String, // OPEN | CLOSED | STOPPED_OUT | TARGET_HIT
    val createdAtMs: Long,
    val closedAtMs: Long?,
)

@Entity(tableName = "planning_goals")
data class PlanningGoalEntity(
    @PrimaryKey val id: String,
    val title: String,
    val category: String,
    val priority: String,
    val isUrgent: Boolean,
    val isImportant: Boolean,
    val progressPct: Int,
    val deadlineMs: Long?,
    val status: String,
    val createdAtMs: Long,
)

@Entity(tableName = "automation_rules")
data class AutomationRuleEntity(
    @PrimaryKey val id: String,
    val name: String,
    val triggerType: String, // INTERVAL | DAILY_TIME | CONDITION
    val triggerExpression: String,
    val actionDescription: String,
    val enabled: Boolean,
    val retryLimit: Int,
    val failureCount: Int,
    val lastRunMs: Long?,
    val nextRunMs: Long?,
)

@Entity(tableName = "business_entries")
data class BusinessEntryEntity(
    @PrimaryKey val id: String,
    val entryType: String, // REVENUE | EXPENSE
    val category: String,
    val description: String,
    val amount: Double,
    val customerOrVendor: String,
    val timestampMs: Long,
)

@Entity(tableName = "future_features")
data class FutureFeatureEntity(
    @PrimaryKey val id: String,
    val name: String,
    val hindiName: String,
    val description: String,
    val category: String,
    val status: String,
    val requirements: String,
    val dependencies: String,
    val enabled: Boolean,
    val addLaterQueued: Boolean,
    val canAddNow: Boolean,
    val requiresNewApk: Boolean,
    val safetyLocked: Boolean,
    val proposedBy: String,
    val configEndpoint: String,
    val configNotes: String,
    val pluginId: String,
    val priority: Int,
    val configVersion: Int,
    val syncedToCloud: Boolean,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memories ORDER BY importance DESC, updatedAtMs DESC")
    fun observeAll(): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories ORDER BY updatedAtMs DESC")
    suspend fun getAll(): List<MemoryEntity>

    @Query("SELECT * FROM memories WHERE memoryKey = :key LIMIT 1")
    suspend fun findByKey(key: String): MemoryEntity?

    @Query("SELECT * FROM memories WHERE id = :id LIMIT 1")
    suspend fun findById(id: String): MemoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: MemoryEntity)

    @Query("DELETE FROM memories WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM memories")
    suspend fun deleteAll()

    @Query("SELECT * FROM memory_conflicts WHERE resolved = 0 ORDER BY detectedAtMs DESC")
    fun observeOpenConflicts(): Flow<List<ConflictEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConflict(entity: ConflictEntity)

    @Query("UPDATE memory_conflicts SET resolved = 1 WHERE id = :id")
    suspend fun markConflictResolved(id: String)
}

@Dao
interface SyncQueueDao {
    @Query("SELECT * FROM pending_sync_queue WHERE status = 'PENDING' ORDER BY createdAtMs ASC")
    fun observePending(): Flow<List<PendingSyncEntity>>

    @Query("SELECT * FROM pending_sync_queue WHERE status = 'PENDING' ORDER BY createdAtMs ASC")
    suspend fun getPending(): List<PendingSyncEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueue(entity: PendingSyncEntity)

    @Query("DELETE FROM pending_sync_queue WHERE entityType = 'MEMORY' AND entityId = :entityId")
    suspend fun deleteMemoryOperations(entityId: String)

    @Query("UPDATE pending_sync_queue SET status = :status, retryCount = :retries WHERE id = :id")
    suspend fun updateStatus(id: String, status: String, retries: Int)
}

@Dao
interface AuditLogDao {
    @Query("SELECT * FROM audit_logs ORDER BY timestampMs DESC LIMIT 200")
    fun observeRecent(): Flow<List<AuditLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: AuditLogEntity)

    @Query("DELETE FROM audit_logs")
    suspend fun clearAll()
}

@Dao
interface TradeJournalDao {
    @Query("SELECT * FROM trade_journal ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<TradeJournalEntity>>

    @Query("SELECT * FROM trade_journal ORDER BY createdAtMs DESC")
    suspend fun getAll(): List<TradeJournalEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: TradeJournalEntity)
}

@Dao
interface PlanningGoalDao {
    @Query("SELECT * FROM planning_goals ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<PlanningGoalEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: PlanningGoalEntity)

    @Query("DELETE FROM planning_goals WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface AutomationRuleDao {
    @Query("SELECT * FROM automation_rules ORDER BY name ASC")
    fun observeAll(): Flow<List<AutomationRuleEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AutomationRuleEntity)

    @Query("DELETE FROM automation_rules WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface BusinessEntryDao {
    @Query("SELECT * FROM business_entries ORDER BY timestampMs DESC")
    fun observeAll(): Flow<List<BusinessEntryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: BusinessEntryEntity)

    @Query("DELETE FROM business_entries WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface FutureFeatureDao {
    @Query("SELECT * FROM future_features ORDER BY addLaterQueued DESC, priority DESC, name ASC")
    fun observeAll(): Flow<List<FutureFeatureEntity>>

    @Query("SELECT * FROM future_features")
    suspend fun getAll(): List<FutureFeatureEntity>

    @Query("SELECT * FROM future_features WHERE id = :id LIMIT 1")
    suspend fun findById(id: String): FutureFeatureEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: FutureFeatureEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(entity: FutureFeatureEntity)

    @Query("UPDATE future_features SET syncedToCloud = :synced WHERE id = :id")
    suspend fun markSynced(id: String, synced: Boolean)

    @Query("DELETE FROM future_features WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Database(
    entities = [
        MemoryEntity::class,
        ConflictEntity::class,
        PendingSyncEntity::class,
        AuditLogEntity::class,
        TradeJournalEntity::class,
        PlanningGoalEntity::class,
        AutomationRuleEntity::class,
        BusinessEntryEntity::class,
        FutureFeatureEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
abstract class DhannoDatabase : RoomDatabase() {
    abstract fun memoryDao(): MemoryDao
    abstract fun syncQueueDao(): SyncQueueDao
    abstract fun auditLogDao(): AuditLogDao
    abstract fun tradeJournalDao(): TradeJournalDao
    abstract fun planningGoalDao(): PlanningGoalDao
    abstract fun automationRuleDao(): AutomationRuleDao
    abstract fun businessEntryDao(): BusinessEntryDao
    abstract fun futureFeatureDao(): FutureFeatureDao

    companion object {
        @Volatile private var INSTANCE: DhannoDatabase? = null

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS future_features (
                        id TEXT NOT NULL PRIMARY KEY,
                        name TEXT NOT NULL,
                        hindiName TEXT NOT NULL,
                        description TEXT NOT NULL,
                        category TEXT NOT NULL,
                        status TEXT NOT NULL,
                        requirements TEXT NOT NULL,
                        dependencies TEXT NOT NULL,
                        enabled INTEGER NOT NULL,
                        addLaterQueued INTEGER NOT NULL,
                        canAddNow INTEGER NOT NULL,
                        requiresNewApk INTEGER NOT NULL,
                        safetyLocked INTEGER NOT NULL,
                        proposedBy TEXT NOT NULL,
                        configEndpoint TEXT NOT NULL,
                        configNotes TEXT NOT NULL,
                        pluginId TEXT NOT NULL,
                        priority INTEGER NOT NULL,
                        configVersion INTEGER NOT NULL,
                        syncedToCloud INTEGER NOT NULL,
                        createdAtMs INTEGER NOT NULL,
                        updatedAtMs INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.query("PRAGMA secure_delete = ON").close()
                db.execSQL(
                    """
                    DELETE FROM pending_sync_queue
                    WHERE entityType = 'MEMORY'
                      AND (
                        payloadJson LIKE '%"isPrivate":true%'
                        OR payloadJson LIKE '%[PRIVATE_EXCLUDED_FROM_CLOUD]%'
                      )
                    """.trimIndent(),
                )
                db.execSQL("DELETE FROM memories WHERE isPrivate = 1")
            }
        }

        fun getInstance(context: Context): DhannoDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    DhannoDatabase::class.java,
                    "dhanno_master_brain.db",
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { INSTANCE = it }
            }
    }
}
