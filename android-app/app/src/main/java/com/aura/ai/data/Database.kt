package com.aura.ai.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

object TaskStatus {
    const val QUEUED = "QUEUED"
    const val RUNNING = "RUNNING"
    const val WAITING = "WAITING_APPROVAL"
    const val DONE = "DONE"
    const val FAILED = "FAILED"
    const val CANCELLED = "CANCELLED"
}

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val prompt: String,
    val messages: String,
    val status: String = TaskStatus.QUEUED,
    val result: String = "",
    val conversationId: Long = 0,
    val info: String = "",
)

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val createdAt: Long = System.currentTimeMillis(),
    val pinned: Boolean = false,
)

@Entity(tableName = "approvals", indices = [Index(value = ["taskId", "callId"], unique = true)])
data class ApprovalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val taskId: Long,
    val callId: String,
    val tool: String,
    val arguments: String,
    val hash: String,
    val expiresAt: Long,
    val status: String = "pending",
)

@Entity(tableName = "notes")
data class NoteEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val text: String)

@Entity(tableName = "audit")
data class AuditEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val taskId: Long,
    val event: String,
    val at: Long = System.currentTimeMillis(),
)

@Dao
interface AuraDao {
    @Insert suspend fun insertConversation(c: ConversationEntity): Long
    @Query("SELECT * FROM conversations ORDER BY pinned DESC, id DESC") fun conversations(): Flow<List<ConversationEntity>>
    @Query("SELECT * FROM tasks WHERE conversationId = :id ORDER BY id DESC") fun tasksOf(id: Long): Flow<List<TaskEntity>>
    @Query("SELECT * FROM tasks WHERE conversationId = :id AND status = 'DONE' ORDER BY id DESC LIMIT :limit")
    suspend fun recentDone(id: Long, limit: Int): List<TaskEntity>
    @Query("DELETE FROM tasks WHERE id = :id") suspend fun deleteTask(id: Long)
    @Query("DELETE FROM approvals WHERE taskId IN (SELECT id FROM tasks WHERE conversationId = :id)")
    suspend fun deleteApprovalsOf(id: Long)
    @Query("DELETE FROM tasks WHERE conversationId = :id") suspend fun deleteTasksOf(id: Long)
    @Query("DELETE FROM approvals WHERE taskId = :taskId") suspend fun deleteApprovalsOfTask(taskId: Long)
    @Query("DELETE FROM conversations WHERE id = :id") suspend fun deleteConversation(id: Long)
    @Query("UPDATE conversations SET title = :title WHERE id = :id") suspend fun renameConversation(id: Long, title: String)
    @Query("UPDATE conversations SET pinned = :pinned WHERE id = :id") suspend fun setPinned(id: Long, pinned: Boolean)

    @Query("UPDATE tasks SET info = :info WHERE id = :id") suspend fun setInfo(id: Long, info: String)
    @Insert suspend fun insertTask(task: TaskEntity): Long
    @Query("SELECT * FROM tasks WHERE id = :id") suspend fun task(id: Long): TaskEntity?
    @Query("SELECT * FROM tasks ORDER BY id DESC LIMIT 50") fun tasks(): Flow<List<TaskEntity>>

    /* A cancelled task is final: late writes from a running coroutine are ignored. */
    @Query("UPDATE tasks SET messages = :messages, status = :status, result = :result WHERE id = :id AND status != 'CANCELLED'")
    suspend fun updateTask(id: Long, messages: String, status: String, result: String)
    @Query("UPDATE tasks SET status = :status WHERE id = :id AND status != 'CANCELLED'")
    suspend fun setStatus(id: Long, status: String)
    @Query("UPDATE tasks SET status = 'CANCELLED' WHERE status IN ('QUEUED','RUNNING','WAITING_APPROVAL')")
    suspend fun cancelTasks()
    @Query("UPDATE tasks SET status = 'FAILED', result = 'Interrupted' WHERE status IN ('QUEUED','RUNNING')")
    suspend fun markInterrupted()

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertApproval(a: ApprovalEntity)
    @Query("SELECT * FROM approvals WHERE taskId = :taskId AND callId = :callId")
    suspend fun approval(taskId: Long, callId: String): ApprovalEntity?
    @Query("SELECT * FROM approvals WHERE status = 'pending' ORDER BY id")
    fun pendingApprovals(): Flow<List<ApprovalEntity>>
    @Query("UPDATE approvals SET status = :status WHERE id = :id AND status = 'pending' AND expiresAt > :now")
    suspend fun decide(id: Long, status: String, now: Long): Int
    @Query("UPDATE approvals SET status = 'expired' WHERE id = :id AND status = 'pending'")
    suspend fun expire(id: Long)
    /* Single use: only one caller can move approved -> used. */
    @Query("UPDATE approvals SET status = 'used' WHERE id = :id AND status = 'approved'")
    suspend fun claim(id: Long): Int
    @Query("UPDATE approvals SET status = 'cancelled' WHERE status IN ('pending','approved')")
    suspend fun cancelApprovals()

    @Insert suspend fun insertNote(note: NoteEntity): Long
    @Query("SELECT * FROM notes ORDER BY id DESC LIMIT 50") suspend fun notes(): List<NoteEntity>

    /* Backup export: every row, no limits. */
    @Query("SELECT * FROM conversations ORDER BY id") suspend fun allConversations(): List<ConversationEntity>
    @Query("SELECT * FROM tasks ORDER BY id") suspend fun allTasks(): List<TaskEntity>
    @Query("SELECT * FROM notes ORDER BY id") suspend fun allNotes(): List<NoteEntity>
    @Query("DELETE FROM notes WHERE id = :id") suspend fun deleteNote(id: Long): Int

    @Insert suspend fun log(entry: AuditEntity)
}

@Database(
    entities = [TaskEntity::class, ApprovalEntity::class, NoteEntity::class, AuditEntity::class, ConversationEntity::class],
    version = 4,
    exportSchema = false,
)
abstract class AuraDatabase : RoomDatabase() {
    abstract fun dao(): AuraDao

    companion object {
        @Volatile private var instance: AuraDatabase? = null
        fun get(context: Context): AuraDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AuraDatabase::class.java, "aura.db")
                .fallbackToDestructiveMigration()
                .build().also { instance = it }
        }
    }
}
