package com.zero.todo.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.zero.todo.data.local.entity.SyncedPreferenceEntity
import com.zero.todo.data.local.entity.TaskCommentEntity
import com.zero.todo.data.local.entity.TaskFileEntity
import com.zero.todo.data.local.entity.TaskTemplateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskFileDao {
    @Query("SELECT * FROM task_files WHERE taskId = :taskId ORDER BY createdAt ASC, id ASC")
    fun observeFilesForTask(taskId: String): Flow<List<TaskFileEntity>>

    @Query("SELECT * FROM task_files WHERE taskId = :taskId ORDER BY createdAt ASC, id ASC")
    suspend fun getFilesForTask(taskId: String): List<TaskFileEntity>

    @Query("SELECT * FROM task_files")
    suspend fun getAllFilesSnapshot(): List<TaskFileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFile(file: TaskFileEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFiles(files: List<TaskFileEntity>)

    @Query("DELETE FROM task_files WHERE id = :id")
    suspend fun deleteFile(id: String)

    @Query("DELETE FROM task_files")
    suspend fun clearAllFiles()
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
