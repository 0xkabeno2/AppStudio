package com.cue.pocketappbuilder.core.storage

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val packageName: String,
    val templateId: String,
    val rootPath: String,
    val createdAt: Long,
    val updatedAt: Long,
    val lastBuildSuccess: Boolean? = null,
    val lastBuildAt: Long? = null,
)

@Entity(tableName = "agent_messages")
data class AgentMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val projectId: String,
    val role: String, // "user", "assistant", "tool", "system_summary"
    val content: String,
    val toolCallId: String? = null,
    val toolName: String? = null,
    val toolCallsJson: String? = null,
    val pendingDiffPath: String? = null,
    val pendingDiffBefore: String? = null,
    val pendingDiffAfter: String? = null,
    val diffStatus: String? = null, // "PENDING", "APPLIED", "REJECTED"
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "build_history")
data class BuildHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val projectId: String,
    val variant: String,
    val success: Boolean,
    val durationMs: Long,
    val apkPath: String?,
    val summary: String,
    val createdAt: Long = System.currentTimeMillis(),
)

@Dao
interface ProjectDao {
    @Query("SELECT * FROM projects ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects ORDER BY updatedAt DESC")
    suspend fun getAll(): List<ProjectEntity>

    @Query("SELECT * FROM projects WHERE id = :id")
    suspend fun getById(id: String): ProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ProjectEntity)

    @Query("DELETE FROM projects WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("UPDATE projects SET lastBuildSuccess = :ok, lastBuildAt = :at, updatedAt = :at WHERE id = :id")
    suspend fun updateBuildStatus(id: String, ok: Boolean, at: Long)
}

@Dao
interface AgentMessageDao {
    @Query("SELECT * FROM agent_messages WHERE projectId = :projectId ORDER BY id ASC")
    fun observeForProject(projectId: String): Flow<List<AgentMessageEntity>>

    @Query("SELECT * FROM agent_messages WHERE projectId = :projectId ORDER BY id ASC")
    suspend fun getForProject(projectId: String): List<AgentMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: AgentMessageEntity): Long

    @Query("UPDATE agent_messages SET diffStatus = :status WHERE id = :messageId")
    suspend fun updateDiffStatus(messageId: Long, status: String)

    @Query("DELETE FROM agent_messages WHERE projectId = :projectId")
    suspend fun clearForProject(projectId: String)
}

@Dao
interface BuildHistoryDao {
    @Query("SELECT * FROM build_history WHERE projectId = :projectId ORDER BY id DESC LIMIT 20")
    fun observeForProject(projectId: String): Flow<List<BuildHistoryEntity>>

    @Insert
    suspend fun insert(entity: BuildHistoryEntity): Long

    @Query("DELETE FROM build_history WHERE projectId = :projectId")
    suspend fun clearForProject(projectId: String)
}

@Database(
    entities = [ProjectEntity::class, AgentMessageEntity::class, BuildHistoryEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class StudioDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao
    abstract fun agentMessageDao(): AgentMessageDao
    abstract fun buildHistoryDao(): BuildHistoryDao
}
