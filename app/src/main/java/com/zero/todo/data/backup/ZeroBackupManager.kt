package com.zero.todo.data.backup

import android.content.Context
import android.util.AtomicFile
import android.util.Base64
import androidx.room.withTransaction
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import com.zero.todo.core.common.RecurrenceRule
import com.zero.todo.core.common.ZeroDateFormatter
import com.zero.todo.data.local.ZeroDatabase
import com.zero.todo.data.local.dao.FocusSessionDao
import com.zero.todo.data.local.dao.FolderDao
import com.zero.todo.data.local.dao.TagDao
import com.zero.todo.data.local.dao.TaskDao
import com.zero.todo.data.local.entity.CalendarEventEntity
import com.zero.todo.data.local.entity.FocusSessionEntity
import com.zero.todo.data.local.entity.FolderEntity
import com.zero.todo.data.local.entity.SyncedPreferenceEntity
import com.zero.todo.data.local.entity.TagEntity
import com.zero.todo.data.local.entity.TagPlaceEntity
import com.zero.todo.data.local.entity.TaskCommentEntity
import com.zero.todo.data.local.entity.TaskEntity
import com.zero.todo.data.local.entity.TaskAttachmentEntity
import com.zero.todo.data.local.entity.TaskFileEntity
import com.zero.todo.data.local.entity.TaskTagCrossRef
import com.zero.todo.data.local.entity.TaskTemplateEntity
import com.zero.todo.data.repository.decodeExtraReminders
import com.zero.todo.data.repository.encodeExtraReminders
import com.zero.todo.data.repository.toDomain
import com.zero.todo.domain.model.TagPlace
import com.zero.todo.domain.model.TaskItem
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

data class BackupSummary(
    val foldersCount: Int,
    val tasksCount: Int,
    val tagsCount: Int,
    val focusSessionsCount: Int
)

data class BackupRestorePreview(
    val exportedAt: Long?,
    val incoming: BackupSummary,
    val local: BackupSummary,
    val newTasks: Int,
    val localTasksMissingFromBackup: Int,
    val differingTasks: Int
)

internal class InvalidBackupException(cause: JSONException? = null) : IllegalArgumentException(cause)

private data class BackupSnapshot(
    val folders: List<FolderEntity>,
    val tasks: List<TaskEntity>,
    val tags: List<TagEntity>,
    val tagPlaces: List<TagPlaceEntity>,
    val crossRefs: List<TaskTagCrossRef>,
    val sessions: List<FocusSessionEntity>,
    val attachments: List<TaskAttachmentEntity>,
    val calendarEvents: List<CalendarEventEntity> = emptyList(),
    val taskFiles: List<TaskFileEntity> = emptyList(),
    val taskTemplates: List<TaskTemplateEntity> = emptyList(),
    val syncedPreferences: List<SyncedPreferenceEntity> = emptyList(),
    val taskComments: List<TaskCommentEntity> = emptyList()
) {
    fun summary() = BackupSummary(
        foldersCount = folders.count { !it.isDeleted },
        tasksCount = tasks.count { !it.isDeleted },
        tagsCount = tags.count { !it.isDeleted },
        focusSessionsCount = sessions.count { !it.isDeleted }
    )
}

/**
 * Local-first full backup & export manager for ZERO.
 * - Uses zero-reflection `org.json` serialization (100% R8/ProGuard safe).
 * - Reads all six Room tables in one transaction before serializing the backup.
 * - Restores in one transaction with parents inserted before children.
 * - Exports active folders & nested tasks/subtasks into clean hierarchical Markdown.
 */
@Singleton
class ZeroBackupManager @Inject constructor(
    private val database: ZeroDatabase,
    private val folderDao: FolderDao,
    private val taskDao: TaskDao,
    private val tagDao: TagDao,
    private val focusSessionDao: FocusSessionDao,
    @ApplicationContext private val context: Context? = null
) {

    internal val webDav = WebDavWorkspace(database)

    internal suspend fun webDavExport(scope: String, automatic: Boolean): Pair<WebDavConfig, String>? {
        val result = database.withTransaction {
            val config = webDav.activeConfig(scope) ?: return@withTransaction null
            if (!config.isConfigured || (automatic && config.autoBackupIntervalHours <= 0)) return@withTransaction null
            config to readSnapshot()
        } ?: return null
        return result.first to encodeSnapshot(result.second)
    }

    suspend fun getLocalStats(): BackupSummary {
        val folders = folderDao.getActiveFolders()
        val tasks = taskDao.getAllTasksSnapshot().count { !it.isDeleted }
        val tags = tagDao.getAllTagsSnapshot().count { !it.isDeleted }
        val sessions = focusSessionDao.getAllSessionsSnapshot().count { !it.isDeleted }
        return BackupSummary(
            foldersCount = folders.size,
            tasksCount = tasks,
            tagsCount = tags,
            focusSessionsCount = sessions
        )
    }

    /**
     * Exports a consistent snapshot of the complete local database as versioned JSON.
     */
    suspend fun exportJson(): String {
        val snapshot = database.withTransaction { readSnapshot() }
        return encodeSnapshot(snapshot)
    }

    private suspend fun readSnapshot() = BackupSnapshot(
        folders = folderDao.getAllFoldersSnapshot(),
        tasks = taskDao.getAllTasksSnapshot(),
        tags = tagDao.getAllTagsSnapshot(),
        tagPlaces = tagDao.getAllTagPlacesSnapshot(),
        crossRefs = tagDao.getAllCrossRefsSnapshot(),
        sessions = focusSessionDao.getAllSessionsSnapshot(),
        attachments = taskDao.getAttachmentTaskIds().mapNotNull { taskId ->
            taskDao.getAttachment(taskId)?.let { TaskAttachmentEntity(taskId, it) }
        },
        calendarEvents = database.calendarEventDao().getAllEventsSnapshot(),
        taskFiles = database.taskFileDao().getAllFilesSnapshot(),
        taskTemplates = database.taskTemplateDao().getAllTemplatesSnapshot(),
        syncedPreferences = database.syncedPreferenceDao().getAllSnapshot(),
        taskComments = database.taskCommentDao().getAllCommentsSnapshot()
    )

    private fun encodeSnapshot(snapshot: BackupSnapshot): String {
        val root = JSONObject().apply {
            put("app", "ZERO")
            put("schemaVersion", CURRENT_SCHEMA_VERSION)
            put("exportedAt", System.currentTimeMillis())
            put("folders", JSONArray().apply {
                snapshot.folders.forEach { put(it.toJson()) }
            })
            put("tasks", JSONArray().apply {
                snapshot.tasks.forEach { put(it.toJson()) }
            })
            put("tags", JSONArray().apply {
                snapshot.tags.forEach { put(it.toJson()) }
            })
            put("tagPlaces", JSONArray().apply {
                snapshot.tagPlaces.forEach { put(it.toJson()) }
            })
            put("taskTagCrossRefs", JSONArray().apply {
                snapshot.crossRefs.forEach { put(it.toJson()) }
            })
            put("taskAttachments", JSONArray().apply {
                snapshot.attachments.forEach { attachment ->
                    put(JSONObject().apply {
                        put("taskId", attachment.taskId)
                        put("jpeg", Base64.encodeToString(attachment.jpeg, Base64.NO_WRAP))
                    })
                }
            })
            put("focusSessions", JSONArray().apply {
                snapshot.sessions.forEach { put(it.toJson()) }
            })
            put("calendarEvents", JSONArray().apply {
                snapshot.calendarEvents.forEach { put(it.toJson()) }
            })
            put("taskFiles", JSONArray().apply {
                snapshot.taskFiles.forEach { put(it.toJson()) }
            })
            put("taskTemplates", JSONArray().apply {
                snapshot.taskTemplates.forEach { put(it.toJson()) }
            })
            put("syncedPreferences", JSONArray().apply {
                snapshot.syncedPreferences.forEach { put(it.toJson()) }
            })
            put("taskComments", JSONArray().apply {
                snapshot.taskComments.forEach { put(it.toJson()) }
            })
        }
        return root.toString(2)
    }

    /**
     * Validates and restores a JSON backup atomically inside a Room transaction.
     * Topologically sorts folders and tasks so foreign-key references are always valid.
     */
    private fun decodeSnapshot(json: String): Pair<BackupSnapshot, Long?> = try {
        val root = JSONObject(json)
        val version = root.opt("schemaVersion")
        if (version !is Int || version !in 1..CURRENT_SCHEMA_VERSION) {
            throw InvalidBackupException()
        }
        if (root.has("app") && root.opt("app") != "ZERO") {
            throw InvalidBackupException()
        }

        val rawFolders = parseArray(root.getJSONArray("folders")) { it.toFolderEntity() }
        val rawTasks = parseArray(root.getJSONArray("tasks")) { it.toTaskEntity() }
        val rawTags = parseArray(root.getJSONArray("tags")) { it.toTagEntity() }
        val rawTagPlaces = if (version >= 3 || root.has("tagPlaces")) {
            parseArray(root.getJSONArray("tagPlaces")) { it.toTagPlaceEntity() }
        } else {
            emptyList()
        }
        val rawCrossRefs = parseArray(root.getJSONArray("taskTagCrossRefs")) { it.toCrossRef() }
        val rawSessions = parseArray(root.getJSONArray("focusSessions")) { it.toFocusSessionEntity() }

        val folderIds = rawFolders.mapTo(HashSet()) { it.id }
        val sanitizedFolders = topologicallyOrder(
            items = rawFolders.map { folder ->
                if (folder.parentId != null && folder.parentId !in folderIds) {
                    folder.copy(parentId = null)
                } else {
                    folder
                }
            },
            idSelector = { it.id },
            parentSelector = { it.parentId }
        )

        val taskIds = rawTasks.mapTo(HashSet()) { it.id }
        val sanitizedTasks = topologicallyOrder(
            items = rawTasks.map { task ->
                val validFolderId = task.folderId?.takeIf { it in folderIds }
                val validParentTaskId = task.parentTaskId?.takeIf { it in taskIds && it != task.id }
                task.copy(folderId = validFolderId, parentTaskId = validParentTaskId)
            },
            idSelector = { it.id },
            parentSelector = { it.parentTaskId }
        )

        val tagIds = rawTags.mapTo(HashSet()) { it.id }
        val sanitizedTags = topologicallyOrder(
            items = rawTags.map { tag ->
                if (tag.parentId != null && (tag.parentId !in tagIds || tag.parentId == tag.id)) {
                    tag.copy(parentId = null)
                } else {
                    tag
                }
            },
            idSelector = { it.id },
            parentSelector = { it.parentId }
        )
        val validTagPlaces = rawTagPlaces.filter { it.tagId in tagIds }
        val validCrossRefs = rawCrossRefs.filter { it.taskId in taskIds && it.tagId in tagIds }
        val validSessions = rawSessions.map { session ->
            val validTaskId = session.taskId?.takeIf { it in taskIds }
            session.copy(taskId = validTaskId)
        }

        val attachments = if (root.has("taskAttachments")) {
            parseArray(root.getJSONArray("taskAttachments")) {
                val encoded = it.getString("jpeg")
                if (encoded.length > (TaskAttachmentEntity.MAX_BYTES + 2) / 3 * 4) {
                    throw InvalidBackupException()
                }
                val bytes = try {
                    Base64.decode(encoded, Base64.DEFAULT)
                } catch (_: IllegalArgumentException) {
                    throw InvalidBackupException()
                }
                if (bytes.isEmpty() || bytes.size > TaskAttachmentEntity.MAX_BYTES) throw InvalidBackupException()
                TaskAttachmentEntity(it.getString("taskId"), bytes)
            }.filter { it.taskId in taskIds }
        } else {
            emptyList()
        }
        val calendarEvents = if (root.has("calendarEvents")) {
            parseArray(root.getJSONArray("calendarEvents")) { it.toCalendarEventEntity() }
        } else {
            emptyList()
        }
        val taskFiles = if (root.has("taskFiles")) {
            parseArray(root.getJSONArray("taskFiles")) {
                val encoded = it.getString("data")
                if (encoded.length > (TaskFileEntity.MAX_FILE_BYTES + 2) / 3 * 4 + 4) {
                    throw InvalidBackupException()
                }
                val bytes = try {
                    Base64.decode(encoded, Base64.DEFAULT)
                } catch (_: IllegalArgumentException) {
                    throw InvalidBackupException()
                }
                if (bytes.isEmpty() || bytes.size > TaskFileEntity.MAX_FILE_BYTES) throw InvalidBackupException()
                TaskFileEntity(
                    id = it.getString("id"),
                    taskId = it.getString("taskId"),
                    fileName = it.getString("fileName"),
                    mimeType = it.optString("mimeType", "application/octet-stream"),
                    sizeBytes = optIntOrSize(it, bytes.size),
                    data = bytes,
                    createdAt = it.optLong("createdAt", System.currentTimeMillis())
                )
            }.filter { it.taskId in taskIds }
        } else {
            emptyList()
        }
        val taskTemplates = if (root.has("taskTemplates")) {
            parseArray(root.getJSONArray("taskTemplates")) { it.toTaskTemplateEntity() }
        } else {
            emptyList()
        }
        val syncedPreferences = if (root.has("syncedPreferences")) {
            parseArray(root.getJSONArray("syncedPreferences")) { it.toSyncedPreferenceEntity() }
        } else {
            emptyList()
        }
        val taskComments = if (root.has("taskComments")) {
            parseArray(root.getJSONArray("taskComments")) { it.toTaskCommentEntity() }
                .filter { it.taskId in taskIds }
        } else {
            emptyList()
        }
        BackupSnapshot(
            sanitizedFolders, sanitizedTasks, sanitizedTags, validTagPlaces, validCrossRefs, validSessions,
            attachments, calendarEvents, taskFiles, taskTemplates, syncedPreferences, taskComments
        ) to root.optNullableLong("exportedAt")
    } catch (error: JSONException) {
        throw InvalidBackupException(error)
    }

    private suspend fun preserveShared(incoming: BackupSnapshot): BackupSnapshot {
        val account = database.cloudState().get("account") ?: return incoming
        val slot = database.cloudState().get("base-$account") ?: return incoming
        val files = context?.noBackupFilesDir ?: return incoming
        val baseline = JSONObject(AtomicFile(File(files,"cloud-base-$account-$slot.json")).readFully().toString(Charsets.UTF_8))
        val shared = parseArray(baseline.getJSONArray("rows")) { it }.filter {
            it.optString("kind") == "tasks" && !it.isNull("project")
        }.mapTo(mutableSetOf()) { it.getString("id") }
        if (shared.isEmpty()) return incoming
        val local = taskDao.getAllTasksSnapshot()
        val byId = local.associateBy { it.id }
        for (task in local) {
            val path = mutableSetOf<String>()
            var id: String? = task.id
            while (id != null && id !in shared && path.add(id)) id = byId[id]?.parentTaskId
            if (id != null && id in shared) shared.addAll(path)
        }
        val folders = incoming.folders.mapTo(mutableSetOf()) { it.id }
        val tasks = incoming.tasks.filterNot { it.id in shared } +
            local.filter { it.id in shared }.map { it.copy(folderId = it.folderId?.takeIf(folders::contains)) }
        val comments = database.taskCommentDao().getAllCommentsSnapshot().filter { it.taskId in shared }
        val protectedIds = comments.mapTo(mutableSetOf()) { it.id }
        return incoming.copy(
            tasks = topologicallyOrder(tasks, { it.id }, { it.parentTaskId }),
            taskComments = incoming.taskComments.filterNot { it.taskId in shared || it.id in protectedIds } + comments
        )
    }

    suspend fun previewRestore(json: String): BackupRestorePreview {
        val (raw, exportedAt) = decodeSnapshot(json)
        val incoming = preserveShared(raw)
        val local = database.withTransaction { readSnapshot() }
        val incomingTasks = incoming.tasks.filterNot { it.isDeleted }.associateBy { it.id }
        val localTasks = local.tasks.filterNot { it.isDeleted }.associateBy { it.id }
        return BackupRestorePreview(
            exportedAt = exportedAt,
            incoming = incoming.summary(),
            local = local.summary(),
            newTasks = (incomingTasks.keys - localTasks.keys).size,
            localTasksMissingFromBackup = (localTasks.keys - incomingTasks.keys).size,
            differingTasks = incomingTasks.count { (id, task) ->
                localTasks[id]?.let { it != task } == true
            }
        )
    }

    suspend fun readRestorePoint(): String? = restorePoint()?.takeIf { it.baseFile.isFile }
        ?.readFully()?.toString(Charsets.UTF_8)

    private suspend fun restorePoint(): AtomicFile? = context?.let {
        val account = database.cloudState().get("account")
        AtomicFile(File(it.noBackupFilesDir, if (account == null) "before-restore.json" else "before-restore-$account.json"))
    }

    suspend fun importJson(
        json: String,
        replaceExisting: Boolean = true,
        saveRestorePoint: Boolean = false,
        keepSharedTasks: Boolean = false,
        expectedWebDavScope: String? = null
    ): BackupSummary {
        val (raw, _) = decodeSnapshot(json)
        return database.withTransaction {
            if (expectedWebDavScope != null) check(webDav.isActive(expectedWebDavScope))
            val snapshot = if (keepSharedTasks) preserveShared(raw) else raw
            if (replaceExisting) {
                if (saveRestorePoint) {
                    val file = checkNotNull(restorePoint())
                    val payload = encodeSnapshot(readSnapshot()).toByteArray(Charsets.UTF_8)
                    val stream = file.startWrite()
                    try {
                        stream.write(payload)
                        file.finishWrite(stream)
                    } catch (error: Exception) {
                        file.failWrite(stream)
                        throw error
                    }
                }
                tagDao.clearAllCrossRefs()
                tagDao.clearAllTagPlaces()
                focusSessionDao.clearAllSessions()
                database.taskFileDao().clearAllFiles()
                database.taskCommentDao().clearAllComments()
                database.taskTemplateDao().clearAllTemplates()
                database.syncedPreferenceDao().clearAll()
                taskDao.clearAllTasks()
                tagDao.clearAllTags()
                folderDao.clearAllFolders()
                database.calendarEventDao().deleteAllEvents()
            }

            // Insert in strict FK order.
            snapshot.folders.forEach { folderDao.upsertFolder(it) }
            if (snapshot.tags.isNotEmpty()) tagDao.upsertTags(snapshot.tags)
            if (snapshot.tagPlaces.isNotEmpty()) tagDao.upsertTagPlaces(snapshot.tagPlaces)
            snapshot.tasks.forEach { taskDao.upsertTask(it) }
            snapshot.attachments.forEach { taskDao.saveAttachment(it) }
            if (snapshot.taskFiles.isNotEmpty()) database.taskFileDao().upsertFiles(snapshot.taskFiles)
            if (snapshot.crossRefs.isNotEmpty()) tagDao.insertCrossRefs(snapshot.crossRefs)
            if (snapshot.sessions.isNotEmpty()) focusSessionDao.insertSessions(snapshot.sessions)
            if (snapshot.calendarEvents.isNotEmpty()) database.calendarEventDao().upsertEvents(snapshot.calendarEvents)
            if (snapshot.taskTemplates.isNotEmpty()) database.taskTemplateDao().upsertTemplates(snapshot.taskTemplates)
            if (snapshot.syncedPreferences.isNotEmpty()) database.syncedPreferenceDao().upsertAll(snapshot.syncedPreferences)
            if (snapshot.taskComments.isNotEmpty()) database.taskCommentDao().upsertComments(snapshot.taskComments)
            snapshot.summary()
        }
    }

    /**
     * Exports active planned time blocks and task deadlines in RFC 5545 iCalendar (.ics) format.
     */
    suspend fun exportIcs(
        zoneId: ZoneId = ZoneId.systemDefault(),
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        val activeTasks = taskDao.getAllTasksSnapshot()
            .filterNot { it.isDeleted }
            .map { it.toDomain() }
        val activeEvents = database.calendarEventDao().getAllEventsSnapshot()
            .filterNot { it.isDeleted }
            .map { it.toDomain() }
        return com.zero.todo.core.common.exportTasksToIcs(activeTasks, zoneId, nowMillis, activeEvents)
    }

    /**
     * Exports all active folders, tasks, nested subtasks, tags, and notes as clean
     * hierarchical Markdown organized by the infinite folder tree.
     */
    suspend fun exportMarkdown(
        zoneId: ZoneId = ZoneId.systemDefault(),
        locale: java.util.Locale = java.util.Locale.getDefault()
    ): String {
        val activeFolders = folderDao.getActiveFolders()
        val allActiveTasks = taskDao.getAllTasksSnapshot().filterNot { it.isDeleted }
        val activeTagsById = tagDao.getAllTagsSnapshot()
            .filterNot { it.isDeleted }
            .associateBy { it.id }
        val crossRefs = tagDao.getAllCrossRefsSnapshot()

        val tagsByTaskId = HashMap<String, MutableList<String>>()
        for (ref in crossRefs) {
            val tag = activeTagsById[ref.tagId] ?: continue
            tagsByTaskId.getOrPut(ref.taskId) { mutableListOf() }.add(tag.name)
        }

        val subtasksByParent = allActiveTasks
            .filter { it.parentTaskId != null }
            .groupBy { it.parentTaskId!! }

        val topLevelTasksByFolder = allActiveTasks
            .filter { it.parentTaskId == null }
            .groupBy { it.folderId }

        val foldersByParent = activeFolders.groupBy { it.parentId }

        val sb = StringBuilder()
        val exportedTime = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .format(Instant.now().atZone(zoneId))
        sb.appendLine("# ZERO Export")
        sb.appendLine()
        sb.appendLine("> Exported at `$exportedTime`")
        sb.appendLine()

        fun appendTaskRecursive(task: TaskEntity, indentLevel: Int) {
            val indent = "  ".repeat(indentLevel)
            val check = if (task.isCompleted) "x" else " "
            val metaParts = mutableListOf<String>()
            if (task.priority in 1..3) {
                metaParts.add("[P${task.priority}]")
            }
            if (task.dueDate != null) {
                metaParts.add(
                    "📅 ${ZeroDateFormatter.formatDueDate(task.dueDate, task.isAllDay, zoneId = zoneId, locale = locale)}"
                )
            }
            if (!task.recurrenceRule.isNullOrBlank()) {
                metaParts.add("↻ ${RecurrenceRule.formatLabel(task.recurrenceRule, locale)}")
            }
            tagsByTaskId[task.id]?.sorted()?.forEach { tagName ->
                metaParts.add("#$tagName")
            }

            sb.append(indent).append("- [").append(check).append("] ").append(task.title)
            if (metaParts.isNotEmpty()) {
                sb.append("  ").append(metaParts.joinToString(" "))
            }
            sb.appendLine()

            if (task.description.isNotBlank()) {
                task.description.lines().forEach { line ->
                    sb.append(indent).append("  > ").append(line).appendLine()
                }
            }

            val children = subtasksByParent[task.id]
                ?.sortedWith(compareBy<TaskEntity>({ it.isCompleted }, { it.sortOrder }, { it.createdAt }))
                .orEmpty()
            for (child in children) {
                appendTaskRecursive(child, indentLevel + 1)
            }
        }

        // 1. Inbox Section
        val inboxTasks = topLevelTasksByFolder[null]
            ?.sortedWith(compareBy<TaskEntity>({ it.isCompleted }, { it.sortOrder }, { it.createdAt }))
            .orEmpty()
        sb.appendLine("## 收集箱 (Inbox)")
        sb.appendLine()
        if (inboxTasks.isEmpty()) {
            sb.appendLine("_空_")
            sb.appendLine()
        } else {
            inboxTasks.forEach { appendTaskRecursive(it, 0) }
            sb.appendLine()
        }

        // 2. Recursive Folder Hierarchy
        val visitedFolders = HashSet<String>()
        fun appendFolderRecursive(folder: FolderEntity, depth: Int, pathPrefix: String) {
            if (!visitedFolders.add(folder.id)) return
            val currentPath = if (pathPrefix.isEmpty()) folder.name else "$pathPrefix / ${folder.name}"
            val headingHashes = "#".repeat((depth + 2).coerceAtMost(6))
            val headingText = if (depth >= 4) "$headingHashes $currentPath" else "$headingHashes ${folder.name}"

            sb.appendLine(headingText)
            sb.appendLine()

            val tasks = topLevelTasksByFolder[folder.id]
                ?.sortedWith(compareBy<TaskEntity>({ it.isCompleted }, { it.sortOrder }, { it.createdAt }))
                .orEmpty()
            if (tasks.isNotEmpty()) {
                tasks.forEach { appendTaskRecursive(it, 0) }
                sb.appendLine()
            }

            val childFolders = foldersByParent[folder.id]
                ?.sortedWith(compareBy<FolderEntity>({ it.sortOrder }, { it.createdAt }, { it.id }))
                .orEmpty()
            for (child in childFolders) {
                appendFolderRecursive(child, depth + 1, currentPath)
            }
        }

        val rootFolders = foldersByParent[null]
            ?.sortedWith(compareBy<FolderEntity>({ it.sortOrder }, { it.createdAt }, { it.id }))
            .orEmpty()
        for (rootFolder in rootFolders) {
            appendFolderRecursive(rootFolder, depth = 0, pathPrefix = "")
        }

        return sb.toString().trimEnd() + "\n"
    }

    private fun <T> topologicallyOrder(
        items: List<T>,
        idSelector: (T) -> String,
        parentSelector: (T) -> String?
    ): List<T> {
        val byId = items.associateBy(idSelector)
        val emitted = HashSet<String>(items.size)
        val visiting = HashSet<String>()
        val ordered = ArrayList<T>(items.size)

        fun visit(item: T) {
            val id = idSelector(item)
            if (id in emitted || !visiting.add(id)) return
            val parentId = parentSelector(item)
            if (parentId != null) {
                byId[parentId]?.let { visit(it) }
            }
            visiting.remove(id)
            if (emitted.add(id)) {
                ordered.add(item)
            }
        }

        for (item in items) {
            visit(item)
        }
        return ordered
    }

    private fun <T> parseArray(array: JSONArray, mapper: (JSONObject) -> T): List<T> {
        return buildList(array.length()) {
            for (i in 0 until array.length()) {
                add(mapper(array.getJSONObject(i)))
            }
        }
    }

    private fun FolderEntity.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("parentId", parentId ?: JSONObject.NULL)
        put("name", name)
        put("icon", icon ?: JSONObject.NULL)
        put("colorHex", colorHex ?: JSONObject.NULL)
        put("sortOrder", sortOrder)
        put("isExpanded", isExpanded)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
        put("isDeleted", isDeleted)
    }

    private fun JSONObject.toFolderEntity(): FolderEntity = FolderEntity(
        id = getString("id"),
        parentId = optNullableString("parentId"),
        name = getString("name"),
        icon = optNullableString("icon"),
        colorHex = optNullableString("colorHex"),
        sortOrder = optDouble("sortOrder", 0.0),
        isExpanded = optBoolean("isExpanded", true),
        createdAt = optLong("createdAt", System.currentTimeMillis()),
        updatedAt = optLong("updatedAt", System.currentTimeMillis()),
        isDeleted = optBoolean("isDeleted", false)
    )

    private fun TaskEntity.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("folderId", folderId ?: JSONObject.NULL)
        put("parentTaskId", parentTaskId ?: JSONObject.NULL)
        put("title", title)
        put("description", description)
        put("priority", priority)
        put("isCompleted", isCompleted)
        put("completedAt", completedAt ?: JSONObject.NULL)
        put("dueDate", dueDate ?: JSONObject.NULL)
        put("isAllDay", isAllDay)
        put("reminderAt", reminderAt ?: JSONObject.NULL)
        put("recurrenceRule", recurrenceRule ?: JSONObject.NULL)
        put("firstStep", firstStep ?: JSONObject.NULL)
        put("firstStepCompleted", firstStepCompleted)
        put("estimatedMinutes", estimatedMinutes ?: JSONObject.NULL)
        put("sortOrder", sortOrder)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
        put("isDeleted", isDeleted)
        put("placeTriggerOverride", placeTriggerOverride ?: JSONObject.NULL)
        if (installmentReminderRule != null) put("installmentReminderRule", installmentReminderRule)
        put("reminderDisabled", reminderDisabled)
        put("recurrenceAnchor", recurrenceAnchor ?: JSONObject.NULL)
        put("plannedDate", plannedDate ?: JSONObject.NULL)
        put("plannedStartMinute", plannedStartMinute ?: JSONObject.NULL)
        put("deferCount", deferCount)
        put("projectStartMonth", projectStartMonth ?: JSONObject.NULL)
        val extra = decodeExtraReminders(extraReminders)
        if (extra.isNotEmpty()) put("extraReminders", JSONArray(extra))
        if (assigneeId != null) put("assigneeId", assigneeId)
        if (assigneeName != null) put("assigneeName", assigneeName)
    }

    private fun JSONObject.toTaskEntity(): TaskEntity {
        val extraArr = optJSONArray("extraReminders")
        val extraList = if (extraArr != null) {
            buildList(extraArr.length()) {
                for (i in 0 until extraArr.length()) {
                    val v = extraArr.optLong(i, Long.MIN_VALUE)
                    if (v != Long.MIN_VALUE) add(v)
                }
            }
        } else emptyList()
        return TaskEntity(
            id = getString("id"),
            folderId = optNullableString("folderId"),
            parentTaskId = optNullableString("parentTaskId"),
            title = getString("title"),
            description = optString("description", ""),
            priority = optInt("priority", 4),
            isCompleted = optBoolean("isCompleted", false),
            completedAt = optNullableLong("completedAt"),
            dueDate = optNullableLong("dueDate"),
            isAllDay = optBoolean("isAllDay", true),
            reminderAt = optNullableLong("reminderAt"),
            recurrenceRule = optNullableString("recurrenceRule"),
            firstStep = optNullableString("firstStep"),
            firstStepCompleted = optBoolean("firstStepCompleted", false),
            estimatedMinutes = optNullableInt("estimatedMinutes"),
            sortOrder = optDouble("sortOrder", 0.0),
            createdAt = optLong("createdAt", System.currentTimeMillis()),
            updatedAt = optLong("updatedAt", System.currentTimeMillis()),
            isDeleted = optBoolean("isDeleted", false),
            placeTriggerOverride = optNullableString("placeTriggerOverride"),
            installmentReminderRule = optNullableString("installmentReminderRule"),
            reminderDisabled = optBoolean(
                "reminderDisabled",
                optNullableLong("dueDate") != null && !optBoolean("isAllDay", true) &&
                    optNullableLong("reminderAt") == null
            ),
            recurrenceAnchor = optNullableLong("recurrenceAnchor")
                ?: optNullableLong("dueDate").takeIf { optNullableString("recurrenceRule") != null },
            plannedDate = optNullableString("plannedDate")?.takeIf {
                runCatching { java.time.LocalDate.parse(it) }.isSuccess
            },
            plannedStartMinute = optNullableInt("plannedStartMinute")?.takeIf { it in 0..1439 },
            deferCount = optInt("deferCount", 0).coerceAtLeast(0),
            projectStartMonth = ZeroDateFormatter.parseProjectMonth(optNullableString("projectStartMonth"))?.toString(),
            extraReminders = encodeExtraReminders(extraList),
            assigneeId = optNullableString("assigneeId"),
            assigneeName = optNullableString("assigneeName")
        )
    }

    private fun TagEntity.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("parentId", parentId ?: JSONObject.NULL)
        put("name", name)
        put("colorHex", colorHex ?: JSONObject.NULL)
        put("isExpanded", isExpanded)
        put("isPlaceTag", isPlaceTag)
        put("placeTriggerMode", placeTriggerMode)
        put("sortOrder", sortOrder ?: JSONObject.NULL)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
        put("isDeleted", isDeleted)
    }

    private fun JSONObject.toTagEntity(): TagEntity = TagEntity(
        id = getString("id"),
        parentId = optNullableString("parentId"),
        name = getString("name"),
        colorHex = optNullableString("colorHex"),
        isExpanded = optBoolean("isExpanded", true),
        isPlaceTag = optBoolean("isPlaceTag", false),
        placeTriggerMode = optNullableString("placeTriggerMode") ?: "ENTER",
        sortOrder = optNullableInt("sortOrder"),
        createdAt = optLong("createdAt", System.currentTimeMillis()),
        updatedAt = optLong("updatedAt", System.currentTimeMillis()),
        isDeleted = optBoolean("isDeleted", false)
    )

    private fun TagPlaceEntity.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("tagId", tagId)
        put("label", label)
        put("address", address)
        put("latitude", latitude)
        put("longitude", longitude)
        put("radiusMeters", radiusMeters)
        put("isEnabled", isEnabled)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
    }

    private fun JSONObject.toTagPlaceEntity(): TagPlaceEntity = TagPlaceEntity(
        id = getString("id"),
        tagId = getString("tagId"),
        label = getString("label"),
        address = optString("address", ""),
        latitude = getDouble("latitude"),
        longitude = getDouble("longitude"),
        radiusMeters = optInt("radiusMeters", 150).coerceIn(TagPlace.MIN_RADIUS_METERS, TagPlace.MAX_RADIUS_METERS),
        isEnabled = optBoolean("isEnabled", true),
        createdAt = optLong("createdAt", System.currentTimeMillis()),
        updatedAt = optLong("updatedAt", System.currentTimeMillis())
    )

    private fun TaskTagCrossRef.toJson(): JSONObject = JSONObject().apply {
        put("taskId", taskId)
        put("tagId", tagId)
    }

    private fun JSONObject.toCrossRef(): TaskTagCrossRef = TaskTagCrossRef(
        taskId = getString("taskId"),
        tagId = getString("tagId")
    )

    private fun FocusSessionEntity.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("taskId", taskId ?: JSONObject.NULL)
        put("durationSeconds", durationSeconds)
        put("mode", mode)
        put("completedAt", completedAt)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
        put("isDeleted", isDeleted)
    }

    private fun JSONObject.toFocusSessionEntity(): FocusSessionEntity {
        val completed = optLong("completedAt", System.currentTimeMillis())
        return FocusSessionEntity(
            id = getString("id"),
            taskId = optNullableString("taskId"),
            durationSeconds = optInt("durationSeconds", 0),
            mode = optString("mode", "POMODORO"),
            completedAt = completed,
            createdAt = optLong("createdAt", completed),
            updatedAt = optLong("updatedAt", completed),
            isDeleted = optBoolean("isDeleted", false)
        )
    }

    private fun CalendarEventEntity.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("startMillis", startMillis)
        put("endMillis", endMillis)
        put("isAllDay", isAllDay)
        put("location", location)
        put("locationLatitude", locationLatitude ?: JSONObject.NULL)
        put("locationLongitude", locationLongitude ?: JSONObject.NULL)
        put("notes", notes)
        put("url", url)
        put("colorKey", colorKey)
        put("recurrenceRule", recurrenceRule ?: JSONObject.NULL)
        put("reminderMinutesBefore", reminderMinutesBefore ?: JSONObject.NULL)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
        put("isDeleted", isDeleted)
    }

    private fun JSONObject.toCalendarEventEntity(): CalendarEventEntity {
        val start = getLong("startMillis")
        val end = optLong("endMillis", start).coerceAtLeast(start)
        val now = System.currentTimeMillis()
        return CalendarEventEntity(
            id = getString("id"),
            title = getString("title"),
            startMillis = start,
            endMillis = end,
            isAllDay = optBoolean("isAllDay", false),
            location = optString("location", ""),
            locationLatitude = optNullableDouble("locationLatitude"),
            locationLongitude = optNullableDouble("locationLongitude"),
            notes = optString("notes", ""),
            url = optString("url", ""),
            colorKey = optString("colorKey", "ACCENT").ifBlank { "ACCENT" },
            recurrenceRule = optNullableString("recurrenceRule"),
            reminderMinutesBefore = optNullableInt("reminderMinutesBefore")?.coerceAtLeast(0),
            createdAt = optLong("createdAt", now),
            updatedAt = optLong("updatedAt", now),
            isDeleted = optBoolean("isDeleted", false)
        )
    }

    private fun TaskFileEntity.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("taskId", taskId)
        put("fileName", fileName)
        put("mimeType", mimeType)
        put("sizeBytes", sizeBytes)
        put("data", Base64.encodeToString(data, Base64.NO_WRAP))
        put("createdAt", createdAt)
    }

    private fun TaskTemplateEntity.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("description", description)
        put("itemsJson", itemsJson)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
        put("isDeleted", isDeleted)
    }

    private fun JSONObject.toTaskTemplateEntity(): TaskTemplateEntity {
        val now = System.currentTimeMillis()
        return TaskTemplateEntity(
            id = getString("id"),
            name = getString("name"),
            description = optString("description", ""),
            itemsJson = getString("itemsJson"),
            createdAt = optLong("createdAt", now),
            updatedAt = optLong("updatedAt", now),
            isDeleted = optBoolean("isDeleted", false)
        )
    }

    private fun SyncedPreferenceEntity.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("payload", payload)
        put("updatedAt", updatedAt)
    }

    private fun JSONObject.toSyncedPreferenceEntity(): SyncedPreferenceEntity = SyncedPreferenceEntity(
        id = getString("id"),
        payload = getString("payload"),
        updatedAt = optLong("updatedAt", System.currentTimeMillis())
    )

    private fun TaskCommentEntity.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("taskId", taskId)
        put("authorName", authorName)
        put("body", body)
        put("kind", kind)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
        put("isDeleted", isDeleted)
    }

    private fun JSONObject.toTaskCommentEntity(): TaskCommentEntity {
        val now = System.currentTimeMillis()
        return TaskCommentEntity(
            id = getString("id"),
            taskId = getString("taskId"),
            authorName = optString("authorName", ""),
            body = getString("body"),
            kind = optString("kind", "COMMENT"),
            createdAt = optLong("createdAt", now),
            updatedAt = optLong("updatedAt", now),
            isDeleted = optBoolean("isDeleted", false)
        )
    }

    private fun optIntOrSize(json: JSONObject, fallback: Int): Int =
        json.optNullableInt("sizeBytes")?.takeIf { it > 0 } ?: fallback

    private fun JSONObject.optNullableString(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }

    private fun JSONObject.optNullableLong(key: String): Long? =
        if (isNull(key)) null else optLong(key)

    private fun JSONObject.optNullableInt(key: String): Int? =
        if (isNull(key) || !has(key)) null else optInt(key)

    private fun JSONObject.optNullableDouble(key: String): Double? =
        if (isNull(key) || !has(key)) null else optDouble(key).takeIf { it.isFinite() }

    companion object {
        const val CURRENT_SCHEMA_VERSION = 10
    }
}
