package com.zero.todo.domain.model

enum class TaskCommentKind(val storageValue: String) {
    COMMENT("COMMENT"),
    ACTIVITY("ACTIVITY");

    companion object {
        fun fromStorage(raw: String?): TaskCommentKind =
            entries.firstOrNull { it.storageValue.equals(raw, ignoreCase = true) } ?: COMMENT
    }
}

data class TaskFileItem(
    val id: String,
    val taskId: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Int,
    val data: ByteArray,
    val createdAt: Long = 0L
) {
    val isImage: Boolean get() = mimeType.startsWith("image/", ignoreCase = true)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TaskFileItem) return false
        return id == other.id &&
            taskId == other.taskId &&
            fileName == other.fileName &&
            mimeType == other.mimeType &&
            sizeBytes == other.sizeBytes &&
            createdAt == other.createdAt &&
            data.contentEquals(other.data)
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + taskId.hashCode()
        result = 31 * result + fileName.hashCode()
        result = 31 * result + mimeType.hashCode()
        result = 31 * result + sizeBytes
        result = 31 * result + data.contentHashCode()
        result = 31 * result + createdAt.hashCode()
        return result
    }
}

data class TaskTemplate(
    val id: String,
    val name: String,
    val description: String = "",
    val itemsJson: String,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val isDeleted: Boolean = false
)

data class TaskComment(
    val id: String,
    val taskId: String,
    val authorName: String,
    val body: String,
    val kind: TaskCommentKind = TaskCommentKind.COMMENT,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val isDeleted: Boolean = false
)
