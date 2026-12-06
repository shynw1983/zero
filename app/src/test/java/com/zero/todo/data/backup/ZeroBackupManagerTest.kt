package com.zero.todo.data.backup

import android.content.Context
import android.database.CursorWindow
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.zero.todo.data.cloud.CloudState
import com.zero.todo.data.cloud.changesSince
import com.zero.todo.data.local.entity.TaskCommentEntity
import com.zero.todo.data.local.ZeroDatabase
import com.zero.todo.data.local.dao.FolderDao
import com.zero.todo.data.repository.FocusRepositoryImpl
import com.zero.todo.data.repository.FolderRepositoryImpl
import com.zero.todo.data.repository.TagRepositoryImpl
import com.zero.todo.data.repository.TaskRepositoryImpl
import com.zero.todo.domain.model.FocusMode
import com.zero.todo.domain.model.TaskPriority
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.time.ZoneId
import java.time.YearMonth

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ZeroBackupManagerTest {

    private lateinit var database: ZeroDatabase
    private lateinit var folderRepository: FolderRepositoryImpl
    private lateinit var taskRepository: TaskRepositoryImpl
    private lateinit var tagRepository: TagRepositoryImpl
    private lateinit var focusRepository: FocusRepositoryImpl
    private lateinit var backupManager: ZeroBackupManager

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, ZeroDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        folderRepository = FolderRepositoryImpl(database, database.folderDao(), database.taskDao())
        taskRepository = TaskRepositoryImpl(database, database.taskDao(), database.folderDao())
        tagRepository = TagRepositoryImpl(database.tagDao())
        focusRepository = FocusRepositoryImpl(database.focusSessionDao())
        backupManager = ZeroBackupManager(
            database = database,
            folderDao = database.folderDao(),
            taskDao = database.taskDao(),
            tagDao = database.tagDao(),
            focusSessionDao = database.focusSessionDao(),
            context = context
        )
    }

    @Test
    fun webDavDestinationAndSnapshotsFollowTheActiveWorkspace() = runBlocking {
        val store = WebDavWorkspace(database, seal = { it }, open = { it })
        val dao = database.cloudState()
        suspend fun signIn(id: String) {
            dao.put(CloudState("account", id))
            dao.put(CloudState("session", "session"))
            dao.put(CloudState("nickname", id))
        }
        signIn("alice")
        val config = store.configs.first().copy(serverUrl = "https://dav.example.test", username = "a", autoBackupIntervalHours = 24)
        store.save(config)
        assertEquals(config, store.activeConfig("alice"))
        dao.remove("account")
        dao.remove("session")
        dao.remove("nickname")
        assertEquals(null, backupManager.webDavExport("alice", automatic = true))
        dao.put(CloudState("offline_mode", "1"))
        assertEquals(WebDavConfig(ownerScope = "guest"), store.configs.first())
        signIn("bob")
        assertEquals(WebDavConfig(ownerScope = "bob"), store.configs.first())
        assertEquals(null, backupManager.webDavExport("alice", automatic = true))
        val previousWorkspace = backupManager.exportJson()
        val bobTask = taskRepository.createTask("Bob private task")
        val staleRestore = runCatching { backupManager.importJson(previousWorkspace, expectedWebDavScope = "alice") }
        assertTrue(staleRestore.exceptionOrNull() is IllegalStateException)
        assertTrue(database.taskDao().getAllTasksSnapshot().any { it.id == bobTask.id })
        store.save(config.copy(username = "stale draft"))
        store.recordSuccess(config)
        signIn("alice")
        assertEquals(config, store.activeConfig("alice"))
    }

    @Test
    fun oldBackupKeepsTeamCommentsAndActivityWithTheSharedTask() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val task = taskRepository.createTask("Shared")
        val baseline = java.io.File(ctx.noBackupFilesDir, "cloud-base-restore-test-a.json")
        val dao = database.cloudState()
        dao.put(CloudState("account", "restore-test"))
        dao.put(CloudState("base-restore-test", "a"))
        baseline.writeText(JSONObject().put("rows", JSONArray().put(JSONObject()
            .put("kind", "tasks").put("project", "project").put("id", task.id))).toString())
        try {
            val oldBackup = JSONObject(backupManager.exportJson()).apply {
                remove("taskComments")
                put("schemaVersion", 9)
            }
            val comments = listOf("COMMENT", "ACTIVITY").map { kind ->
                TaskCommentEntity(taskId = task.id, authorName = "Member", body = kind, kind = kind)
            }
            database.taskCommentDao().upsertComments(comments)
            backupManager.importJson(oldBackup.toString(), keepSharedTasks = true)
            assertEquals(comments.toSet(), database.taskCommentDao().getAllCommentsSnapshot().toSet())
        } finally {
            baseline.delete()
        }
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    @Config(sdk = [29, 34])
    fun historicalBlobFitsSmallCursorWindowsInDetailsDuplicationBackupAndCloudChanges() = runBlocking {
        val task = taskRepository.createTask("Historical PDF")
        val bytes = kotlin.random.Random(2332).nextBytes(2 * 1024 * 1024 + 513 * 1024 + 17)
        val originalSize = ReflectionHelpers.getStaticField<Int>(CursorWindow::class.java, "sCursorWindowSize")
        ReflectionHelpers.setStaticField(CursorWindow::class.java, "sCursorWindowSize", 1024 * 1024)
        try {
            database.openHelper.writableDatabase.execSQL(
                "INSERT INTO task_files(id,taskId,fileName,mimeType,sizeBytes,data,createdAt) VALUES(?,?,?,?,?,?,?)",
                arrayOf("legacy-pdf", task.id, "archive.pdf", "application/pdf", bytes.size, bytes, 123L)
            )
            val visible = taskRepository.observeTaskFiles(task.id).first().single()
            assertEquals("archive.pdf", visible.fileName)
            assertArrayEquals(bytes, visible.data)
            val json = backupManager.exportJson()
            val changes = changesSince(JSONObject(json), null)
            val fileChange = (0 until changes.length()).map(changes::getJSONObject)
                .single { it.getString("kind") == "taskFiles" }.getJSONObject("after")
            assertArrayEquals(bytes, android.util.Base64.decode(fileChange.getString("data"), android.util.Base64.DEFAULT))
            val copy = requireNotNull(taskRepository.duplicateTaskSubtree(task.id, "copy"))
            assertArrayEquals(bytes, database.taskFileDao().getFilesForTask(copy.id).single().data)
            backupManager.importJson(json)
            val restored = database.taskFileDao().getAllFilesSnapshot().single()
            assertEquals("legacy-pdf", restored.id)
            assertArrayEquals(bytes, restored.data)
            val limit = kotlin.random.Random(33).nextBytes(3 * 1024 * 1024)
            taskRepository.addTaskFile(task.id, "limit.bin", "application/octet-stream", limit)
            assertArrayEquals(limit, database.taskFileDao().getFilesForTask(task.id).last().data)

            // A cloud restore can replace an attachment while its detail screen is open.
            val firstRead = CompletableDeferred<Unit>()
            val replacement = byteArrayOf(8, 9)
            withTimeout(10_000) {
                val refreshed = async {
                    taskRepository.observeTaskFiles(task.id).first { files ->
                        firstRead.complete(Unit)
                        files.any { it.id == restored.id && it.data.contentEquals(replacement) }
                    }
                }
                firstRead.await()
                database.taskFileDao().upsertFile(restored.copy(data = replacement, sizeBytes = replacement.size))
                assertEquals(2, refreshed.await().size)
            }
        } finally {
            ReflectionHelpers.setStaticField(CursorWindow::class.java, "sCursorWindowSize", originalSize)
        }
    }

    @Test
    fun `full JSON export and restore preserves nested folders, subtasks, tags, and focus sessions`() = runTest {
        val work = folderRepository.createFolder("工作")
        val finance = folderRepository.createFolder("财务", parentId = work.id)
        val reimburse = folderRepository.createFolder("报销", parentId = finance.id)

        val inboxTask = taskRepository.createTask("买咖啡豆", priority = TaskPriority.MEDIUM)
        val nestedTask = taskRepository.createTask(
            title = "提交 Q4 差旅报销",
            folderId = reimburse.id,
            description = "附上高铁与酒店电子发票",
            priority = TaskPriority.URGENT,
            recurrenceRule = "FREQ=MONTHLY"
        )
        val sub1 = taskRepository.createTask("整理发票 PDF", parentTaskId = nestedTask.id)
        val sub2 = taskRepository.createTask("合并成单个文件", parentTaskId = sub1.id)

        val tagUrgent = tagRepository.getOrCreateTag("紧急", "#FF4D00")
        tagRepository.attachTagToTask(nestedTask.id, tagUrgent.id)

        focusRepository.recordSession(
            taskId = nestedTask.id,
            durationSeconds = 120,
            mode = FocusMode.TWO_MIN_STARTER
        )
        focusRepository.recordSession(
            taskId = nestedTask.id,
            durationSeconds = 1500,
            mode = FocusMode.POMODORO
        )

        val jsonBackup = backupManager.exportJson()

        // Reverse folder and task arrays in JSON to prove topological parent-first restore works
        val parsedRoot = JSONObject(jsonBackup)
        parsedRoot.put("folders", reverseJsonArray(parsedRoot.getJSONArray("folders")))
        parsedRoot.put("tasks", reverseJsonArray(parsedRoot.getJSONArray("tasks")))
        val reversedJson = parsedRoot.toString()

        // Wipe database completely and restore from reversed JSON
        val summary = backupManager.importJson(reversedJson, replaceExisting = true)
        assertEquals(3, summary.foldersCount)
        assertEquals(4, summary.tasksCount) // inboxTask + nestedTask + sub1 + sub2
        assertEquals(1, summary.tagsCount)
        assertEquals(2, summary.focusSessionsCount)

        // Verify full folder ancestry restored
        val ancestors = folderRepository.getAncestors(reimburse.id)
        assertEquals(listOf("工作", "财务", "报销"), ancestors.map { it.name })

        // Verify nested task, tags, recurrence, and 2-level subtasks restored
        val restoredTask = taskRepository.getTaskById(nestedTask.id)!!
        assertEquals("提交 Q4 差旅报销", restoredTask.title)
        assertEquals(TaskPriority.URGENT, restoredTask.priority)
        assertEquals("FREQ=MONTHLY", restoredTask.recurrenceRule)
        assertEquals(listOf("紧急"), restoredTask.tags.map { it.name })

        val restoredSubtasks = taskRepository.observeDescendantSubtasks(nestedTask.id).first()
        assertEquals(listOf(sub1.id, sub2.id), restoredSubtasks.map { it.id })

        val restoredInbox = taskRepository.observeInboxTasks().first()
        assertEquals(listOf(inboxTask.id), restoredInbox.map { it.id })

        val restoredSessions = focusRepository.observeSessionsForTask(nestedTask.id).first()
        assertEquals(2, restoredSessions.size)
    }

    @Test
    fun `export keeps folder references consistent while another transaction creates a task`() = runBlocking {
        val folderRead = CompletableDeferred<Unit>()
        val continueExport = CompletableDeferred<Unit>()
        val folderDao = database.folderDao()
        val exportManager = ZeroBackupManager(
            database = database,
            folderDao = object : FolderDao by folderDao {
                override suspend fun getAllFoldersSnapshot() =
                    folderDao.getAllFoldersSnapshot().also {
                        assertTrue(database.inTransaction())
                        folderRead.complete(Unit)
                        continueExport.await()
                    }
            },
            taskDao = database.taskDao(),
            tagDao = database.tagDao(),
            focusSessionDao = database.focusSessionDao()
        )

        withTimeout(5_000L) {
            val export = async { exportManager.exportJson() }
            folderRead.await()
            val write = async(start = CoroutineStart.UNDISPATCHED) {
                val folder = folderRepository.createFolder("Concurrent folder")
                taskRepository.createTask("Concurrent task", folderId = folder.id)
            }
            continueExport.complete(Unit)

            val snapshot = JSONObject(export.await())
            assertEquals(0, snapshot.getJSONArray("folders").length())
            assertEquals(0, snapshot.getJSONArray("tasks").length())

            val task = write.await()
            val nextSnapshot = JSONObject(backupManager.exportJson())
            assertEquals(task.folderId, nextSnapshot.getJSONArray("folders").getJSONObject(0).getString("id"))
            assertEquals(task.folderId, nextSnapshot.getJSONArray("tasks").getJSONObject(0).getString("folderId"))
        }
    }

    @Test
    fun `malformed backups leave the local database intact`() = runBlocking {
        val folder = folderRepository.createFolder("Local folder")
        val task = taskRepository.createTask("Local task", folderId = folder.id)
        val backup = backupManager.exportJson()
        val requiredTables = listOf("folders", "tasks", "tags", "tagPlaces", "taskTagCrossRefs", "focusSessions")
        val invalidBackups = buildList {
            for (table in requiredTables) {
                add(JSONObject(backup).apply { remove(table) }.toString())
            }
            add(JSONObject(backup).put("tasks", JSONObject.NULL).toString())
            add(JSONObject(backup).put("tasks", JSONObject()).toString())
            add(JSONObject(backup).put("tasks", JSONArray().put(JSONObject())).toString())
            add(JSONObject(backup).put("schemaVersion", 2.5).toString())
            add(JSONObject(backup).put("app", "Other").toString())
            val incompleteV3 = JSONObject(backup).apply {
                put("schemaVersion", 3)
                remove("tagPlaces")
            }
            add(incompleteV3.toString())
            add("{")
        }

        for (invalidBackup in invalidBackups) {
            val failure = runCatching { backupManager.importJson(invalidBackup) }.exceptionOrNull()
            assertTrue("Expected invalid backup, got $failure", failure is InvalidBackupException)
            assertEquals(task, taskRepository.getTaskById(task.id))
            assertEquals(folder, folderRepository.getFolderById(folder.id))
        }
    }

    @Test
    fun `restore previews changes and saves a reversible snapshot including attachments`() = runBlocking {
        val oldTask = taskRepository.createTask("Old backup task")
        val olderBackup = backupManager.exportJson()
        taskRepository.updateTask(oldTask.id) { it.copy(title = "Edited locally") }
        val image = byteArrayOf(1, 2, 3, 4)
        val shared = taskRepository.createSharedTask("Shared image", "Original", image)
        val planDate = "2026-11-29"
        taskRepository.updateTask(shared.id) {
            it.copy(plannedDate = planDate, plannedStartMinute = 9 * 60, reminderDisabled = true)
        }

        val preview = backupManager.previewRestore(olderBackup)
        assertEquals(0, preview.newTasks)
        assertEquals(1, preview.localTasksMissingFromBackup)
        assertEquals(1, preview.differingTasks)
        assertEquals("Edited locally", taskRepository.getTaskById(oldTask.id)?.title)

        backupManager.importJson(olderBackup, saveRestorePoint = true)
        assertEquals(null, taskRepository.getTaskById(shared.id))
        val restorePoint = checkNotNull(backupManager.readRestorePoint())
        backupManager.importJson(restorePoint, saveRestorePoint = true)
        assertEquals("Edited locally", taskRepository.getTaskById(oldTask.id)?.title)
        val restored = checkNotNull(taskRepository.getTaskById(shared.id))
        assertEquals(planDate, restored.plannedDate)
        assertEquals(9 * 60, restored.plannedStartMinute)
        assertTrue(restored.reminderDisabled)
        val restoredImage = checkNotNull(database.taskDao().getAttachment(shared.id))
        assertTrue(image.contentEquals(restoredImage))
    }

    @Test
    fun `project month survives a backup and reparenting without becoming editable on a child`() = runBlocking {
        val parent = taskRepository.createTask("Parent")
        val planned = taskRepository.createTask("Launch", dueDate = 1_800_000_000_000L)
        val start = YearMonth.of(2027, 1)

        taskRepository.setProjectStartMonth(planned.id, start)
        assertEquals(start, taskRepository.getTaskById(planned.id)?.rootProjectStartMonth)
        assertTrue(taskRepository.moveTaskUnderParent(planned.id, parent.id))
        taskRepository.setProjectStartMonth(planned.id, YearMonth.of(2028, 4))

        val backup = backupManager.exportJson()
        assertEquals(ZeroBackupManager.CURRENT_SCHEMA_VERSION, JSONObject(backup).getInt("schemaVersion"))
        backupManager.importJson(backup)
        val child = checkNotNull(taskRepository.getTaskById(planned.id))
        assertEquals(start, child.projectStartMonth)
        assertEquals(null, child.rootProjectStartMonth)
        assertEquals(planned.dueDate, child.dueDate)
        assertEquals(start, taskRepository.promoteSubtaskToTopLevel(planned.id)?.rootProjectStartMonth)
        taskRepository.setProjectStartMonth(planned.id, null)
        assertEquals(null, taskRepository.getTaskById(planned.id)?.projectStartMonth)
    }

    @Test
    fun `older backups can omit place data and a complete empty backup can replace tasks`() = runBlocking {
        val emptyBackup = backupManager.exportJson()
        val task = taskRepository.createTask("Legacy task")
        val currentBackup = backupManager.exportJson()

        for (version in listOf(1, 2, 6, 8)) {
            val legacyBackup = JSONObject(currentBackup).apply {
                put("schemaVersion", version)
                remove("tagPlaces")
                getJSONArray("tasks").getJSONObject(0).remove("placeTriggerOverride")
                if (version >= 6) put("tagPlaces", JSONArray())
                getJSONArray("tasks").getJSONObject(0).remove("projectStartMonth")
            }.toString()
            assertEquals(1, backupManager.importJson(legacyBackup).tasksCount)
            assertEquals(task, taskRepository.getTaskById(task.id))
        }

        assertEquals(0, backupManager.importJson(emptyBackup).tasksCount)
        assertEquals(null, taskRepository.getTaskById(task.id))
    }

    @Test
    fun `hierarchical Markdown export organizes Inbox, nested folders, subtasks, tags, and notes`() = runTest {
        val work = folderRepository.createFolder("工作")
        val finance = folderRepository.createFolder("财务", parentId = work.id)

        taskRepository.createTask("阅读论文")
        val report = taskRepository.createTask(
            title = "提交月报",
            folderId = finance.id,
            description = "汇总 KPI 数据",
            priority = TaskPriority.URGENT,
            recurrenceRule = "FREQ=MONTHLY"
        )
        val sub = taskRepository.createTask("核对营收", parentTaskId = report.id)
        taskRepository.setTaskCompleted(sub.id, true)
        val tag = tagRepository.getOrCreateTag("重点")
        tagRepository.attachTagToTask(report.id, tag.id)

        val markdown = backupManager.exportMarkdown(
            zoneId = ZoneId.of("UTC"),
            locale = java.util.Locale.SIMPLIFIED_CHINESE
        )

        assertTrue(markdown.contains("# ZERO Export"))
        assertTrue(markdown.contains("## 收集箱 (Inbox)"))
        assertTrue(markdown.contains("- [ ] 阅读论文"))
        assertTrue(markdown.contains("## 工作"))
        assertTrue(markdown.contains("### 财务"))
        assertTrue(markdown.contains("- [ ] 提交月报  [P1] ↻ 每月 #重点"))
        assertTrue(markdown.contains("  > 汇总 KPI 数据"))
        assertTrue(markdown.contains("  - [x] 核对营收"))
    }

    @Test
    fun `calendar events round-trip through JSON backup and export to ICS with location`() = runBlocking {
        val zone = ZoneId.of("Asia/Tokyo")
        val start = java.time.LocalDate.of(2026, 12, 10).atTime(14, 0).atZone(zone).toInstant().toEpochMilli()
        val end = java.time.LocalDate.of(2026, 12, 10).atTime(15, 30).atZone(zone).toInstant().toEpochMilli()
        val event = com.zero.todo.data.local.entity.CalendarEventEntity(
            id = "ev-1",
            title = "Design Review",
            startMillis = start,
            endMillis = end,
            isAllDay = false,
            location = "Shibuya Scramble Square",
            locationLatitude = 35.6585,
            locationLongitude = 139.7023,
            notes = "Bring prototype",
            url = "https://zero2do.vercel.app",
            colorKey = "SAGE",
            recurrenceRule = "FREQ=WEEKLY",
            reminderMinutesBefore = 15,
            createdAt = 1000L,
            updatedAt = 2000L
        )
        database.calendarEventDao().upsertEvent(event)

        val backup = backupManager.exportJson()
        val ics = backupManager.exportIcs(zoneId = zone, nowMillis = 1_700_000_000_000L)
        assertTrue(ics.contains("SUMMARY:Design Review"))
        assertTrue(ics.contains("LOCATION:Shibuya Scramble Square"))
        assertTrue(ics.contains("RRULE:FREQ=WEEKLY"))

        database.calendarEventDao().deleteAllEvents()
        backupManager.importJson(backup)
        val restored = checkNotNull(database.calendarEventDao().getEventById("ev-1"))
        assertEquals("Design Review", restored.title)
        assertEquals("Shibuya Scramble Square", restored.location)
        assertEquals("SAGE", restored.colorKey)
        assertEquals(35.6585, restored.locationLatitude!!, 0.0001)
    }

    private fun reverseJsonArray(source: JSONArray): JSONArray {
        val reversed = JSONArray()
        for (i in source.length() - 1 downTo 0) {
            reversed.put(source.get(i))
        }
        return reversed
    }
}
