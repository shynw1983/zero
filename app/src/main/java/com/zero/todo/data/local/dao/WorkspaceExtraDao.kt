package com.zero.todo.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.zero.todo.data.local.entity.SyncedPreferenceEntity
import com.zero.todo.data.local.entity.TaskCommentEntity
import com.zero.todo.data.local.entity.TaskFileEntity
import com.zero.todo.data.local.entity.TaskTemplateEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class TaskFileHeader(
    val id: String,
    val taskId: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Int,
    val createdAt: Long,
    val blobLength: Int
)

private const val FILE_HEADERS =
    "SELECT id, taskId, fileName, mimeType, sizeBytes, createdAt, length(data) AS blobLength FROM task_files"
private const val FILE_CHUNK_BYTES = 256 * 1024

@Dao
abstract class TaskFileDao {
    @Query("SELECT COUNT(*) FROM task_files WHERE taskId = :taskId")
    protected abstract fun observeFileCount(taskId: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM task_files WHERE taskId = :taskId")
    abstract suspend fun countForTask(taskId: String): Int

    fun observeFilesForTask(taskId: String): Flow<List<TaskFileEntity>> =
        observeFileCount(taskId).map { getFilesForTask(taskId) }

    @Query(FILE_HEADERS + " WHERE taskId = :taskId ORDER BY createdAt, id")
    protected abstract suspend fun headersForTask(taskId: String): List<TaskFileHeader>

    @Query(FILE_HEADERS + " ORDER BY createdAt, id")
    protected abstract suspend fun allHeaders(): List<TaskFileHeader>

    @Query("SELECT substr(data, :start, :length) FROM task_files WHERE id = :id")
    protected abstract suspend fun readChunk(id: String, start: Int, length: Int): ByteArray

    @Transaction
    open suspend fun getFilesForTask(taskId: String): List<TaskFileEntity> =
        headersForTask(taskId).map { readFile(it) }

    @Transaction
    open suspend fun getAllFilesSnapshot(): List<TaskFileEntity> =
        allHeaders().map { readFile(it) }

    private suspend fun readFile(header: TaskFileHeader): TaskFileEntity {
        // Each cursor row fits on devices with a 2 MiB CursorWindow. The outer
        // transaction keeps all slices on the same version during replacement.
        val data = ByteArray(header.blobLength)
        var offset = 0
        while (offset < data.size) {
            val length = minOf(FILE_CHUNK_BYTES, data.size - offset)
            val chunk = readChunk(header.id, offset + 1, length)
            check(chunk.size == length)
            chunk.copyInto(data, offset)
            offset += length
        }
        return TaskFileEntity(header.id, header.taskId, header.fileName, header.mimeType,
            header.sizeBytes, data, header.createdAt)
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertFile(file: TaskFileEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertFiles(files: List<TaskFileEntity>)

    @Query("DELETE FROM task_files WHERE id = :id")
    abstract suspend fun deleteFile(id: String)

    @Query("DELETE FROM task_files")
    abstract suspend fun clearAllFiles()
}

@Dao
interface TaskTemplateDao {
    @Query("SELECT * FROM task_templates WHERE isDeleted = 0 ORDER BY updatedAt DESC, createdAt DESC")
    fun observeActiveTemplates(): Flow<List<TaskTemplateEntity>>

    @Query("SELECT * FROM task_templates WHERE id = :id AND isDeleted = 0")
    suspend fun getTemplateById(id: String): TaskTemplateEntity?

    @Query("SELECT * FROM task_templates")
    suspend fun getAllTemplatesSnapshot(): List<TaskTemplateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTemplate(template: TaskTemplateEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTemplates(templates: List<TaskTemplateEntity>)

    @Query("UPDATE task_templates SET isDeleted = 1, updatedAt = :updatedAt WHERE id = :id")
    suspend fun softDeleteTemplate(id: String, updatedAt: Long)

    @Query("DELETE FROM task_templates")
    suspend fun clearAllTemplates()
}

@Dao
interface SyncedPreferenceDao {
    @Query("SELECT * FROM synced_preferences")
    fun observeAll(): Flow<List<SyncedPreferenceEntity>>

    @Query("SELECT * FROM synced_preferences")
    suspend fun getAllSnapshot(): List<SyncedPreferenceEntity>

    @Query("SELECT * FROM synced_preferences WHERE id = :id")
    suspend fun getById(id: String): SyncedPreferenceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: SyncedPreferenceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<SyncedPreferenceEntity>)

    @Query("DELETE FROM synced_preferences")
    suspend fun clearAll()
}

@Dao
interface TaskCommentDao {
    @Query("SELECT * FROM task_comments WHERE taskId = :taskId AND isDeleted = 0 ORDER BY createdAt ASC, id ASC")
    fun observeCommentsForTask(taskId: String): Flow<List<TaskCommentEntity>>

    @Query("SELECT * FROM task_comments WHERE isDeleted = 0 AND createdAt > :sinceMillis ORDER BY createdAt DESC")
    fun observeRecentComments(sinceMillis: Long): Flow<List<TaskCommentEntity>>

    @Query("SELECT * FROM task_comments WHERE isDeleted = 0 ORDER BY createdAt DESC LIMIT 100")
    fun observeAllActiveComments(): Flow<List<TaskCommentEntity>>

    @Query("SELECT * FROM task_comments")
    suspend fun getAllCommentsSnapshot(): List<TaskCommentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertComment(comment: TaskCommentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertComments(comments: List<TaskCommentEntity>)

    @Query("UPDATE task_comments SET isDeleted = 1, updatedAt = :updatedAt WHERE id = :id")
    suspend fun softDeleteComment(id: String, updatedAt: Long)

    @Query("DELETE FROM task_comments")
    suspend fun clearAllComments()
}
