package com.zero.todo.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

@Entity(
    tableName = "task_attachments",
    foreignKeys = [ForeignKey(
        entity = TaskEntity::class,
        parentColumns = ["id"],
        childColumns = ["taskId"],
        onDelete = ForeignKey.CASCADE
    )]
)
data class TaskAttachmentEntity(
    @PrimaryKey val taskId: String,
    val jpeg: ByteArray
) {
    companion object {
        const val MAX_BYTES = 1024 * 1024
    }
}
