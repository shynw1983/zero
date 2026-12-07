package com.zero.todo.feature.tasklist

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.zero.todo.core.common.SyncedPreferencesCodec
import com.zero.todo.core.common.TaskTemplateBuilder
import com.zero.todo.core.designsystem.ZeroAccent
import com.zero.todo.core.nlp.QuickInputParser
import com.zero.todo.data.backup.ZeroBackupManager
import com.zero.todo.data.cloud.CloudState
import com.zero.todo.data.local.ZeroDatabase
import com.zero.todo.data.preferences.NotificationPreferences
import com.zero.todo.data.preferences.SavedVaultFilterView
import com.zero.todo.data.preferences.UserPreferences
import com.zero.todo.data.repository.FocusRepositoryImpl
import com.zero.todo.data.repository.FolderRepositoryImpl
import com.zero.todo.data.repository.TagRepositoryImpl
import com.zero.todo.data.repository.TaskRepositoryImpl
import com.zero.todo.domain.model.CalendarWeekStart
import com.zero.todo.domain.model.ExecuteTheme
import com.zero.todo.domain.model.TagItem
import com.zero.todo.domain.model.TaskCommentKind
import com.zero.todo.domain.model.TaskItem
import com.zero.todo.domain.model.TaskPriority
import com.zero.todo.domain.model.TaskTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class V233FeaturesTest {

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

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `quick input parses 4-language recurrence phrases and event prefixes`() {
        val now = LocalDateTime.of(2026, 12, 6, 9, 0)
        val zone = ZoneId.of("UTC")

        val en = QuickInputParser.parse("Standup every weekday !1 #work", now, zone)
        assertEquals("FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR", en.recurrenceRule)
        assertFalse(en.isEvent)
        assertEquals(TaskPriority.URGENT, en.priority)
        assertEquals("Standup", en.title)

        val zhEvent = QuickInputParser.parse("日程：团队周会 每周 15:00", now, zone)
        assertTrue(zhEvent.isEvent)
        assertEquals("FREQ=WEEKLY", zhEvent.recurrenceRule)
        assertEquals("团队周会", zhEvent.title)

        val jaEvery3 = QuickInputParser.parse("植物に水やり 3日ごと", now, zone)
        assertEquals("FREQ=DAILY;INTERVAL=3", jaEvery3.recurrenceRule)
        assertEquals("植物に水やり", jaEvery3.title)

        val koEvent = QuickInputParser.parse("일정: 치과 검진 매달", now, zone)
        assertTrue(koEvent.isEvent)
        assertEquals("FREQ=MONTHLY", koEvent.recurrenceRule)
        assertEquals("치과 검진", koEvent.title)
    }

    @Test
    fun `template builder captures subtree and instantiates with shifted dates and unchecked list`() {
        val zone = ZoneId.of("UTC")
        val rootDue = LocalDate.of(2026, 12, 3).atStartOfDay(zone).toInstant().toEpochMilli()
        val childDue = LocalDate.of(2026, 12, 4).atStartOfDay(zone).toInstant().toEpochMilli()
        val root = TaskItem(
            id = "root",
            title = "Release",
            description = "Notes\n- [x] Build",
            priority = TaskPriority.HIGH,
            plannedDate = "2026-12-01",
            dueDate = rootDue,
            tags = listOf(TagItem(id = "tag1", name = "Work"))
        )
        val child = TaskItem(
            id = "child",
            parentTaskId = "root",
            title = "Publish",
            description = "- [x] Upload APK",
            plannedDate = "2026-12-02",
            dueDate = childDue
        )

        val tpl = TaskTemplateBuilder.fromSubtree(root, listOf(child), "Release Flow", zone)
        val created = TaskTemplateBuilder.instantiate(tpl, LocalDate.of(2026, 12, 10), "folder1", zone)
        assertEquals(2, created.size)
        val newRoot = created[0]
        val newChild = created[1]
        assertEquals("folder1", newRoot.folderId)
        assertEquals(null, newRoot.parentTaskId)
        assertEquals(LocalDate.of(2026, 12, 10), newRoot.plannedDate)
        assertEquals(newRoot.id, newChild.parentTaskId)
        assertEquals(LocalDate.of(2026, 12, 11), newChild.plannedDate)
        assertEquals("- [ ] Upload APK", newChild.description)
        assertEquals(listOf("Work"), newRoot.tagNames)
    }

    @Test
    fun `synced preferences codec round-trips prefs and saved filters`() {
        val prefs = UserPreferences(
            isDarkTheme = false,
            accent = ZeroAccent.Sage,
            executeTheme = ExecuteTheme.RUNWAY,
            calendarWeekStart = CalendarWeekStart.SUNDAY,
            hideCompletedTasks = false,
            dailyCapacityMinutes = 300,
            notifications = NotificationPreferences(defaultAllDayReminderMinutes = 480)
        )
        val encodedPrefs = SyncedPreferencesCodec.encodePrefs(prefs)
        val decodedPrefs = SyncedPreferencesCodec.decodePrefs(encodedPrefs)
        assertNotNull(decodedPrefs)
        assertEquals(CalendarWeekStart.SUNDAY, decodedPrefs?.weekStart)
        assertEquals(480, decodedPrefs?.allDayReminderMinutes)
        assertEquals(300, decodedPrefs?.dailyCapacityMinutes)
        assertEquals(false, decodedPrefs?.hideCompletedTasks)
        assertEquals(ZeroAccent.Sage, decodedPrefs?.accent)

        val filters = listOf(SavedVaultFilterView(id = "v1", name = "Overdue", filterJson = """{"status":"OPEN","date":"OVERDUE","tags":[]}"""))
        val decodedFilters = SyncedPreferencesCodec.decodeFilters(SyncedPreferencesCodec.encodeFilters(filters))
        assertEquals(filters, decodedFilters)
    }

    @Test
    fun `undated template roots keep reachable descendant day offsets`() {
        val zone = ZoneId.of("Asia/Tokyo")
        val root = TaskItem(id = "root", title = "Root")
        val child = TaskItem(id = "child", title = "Plan", parentTaskId = root.id, plannedDate = "2026-12-04")
        val deadline = LocalDate.of(2026, 12, 2).atStartOfDay(zone).toInstant().toEpochMilli()
        val leaf = TaskItem(id = "leaf", title = "Due", parentTaskId = child.id, dueDate = deadline)
        val outside = child.copy(id = "outside", parentTaskId = null, plannedDate = "2025-12-01")
        val template = TaskTemplateBuilder.fromSubtree(root, listOf(outside, child, leaf), "Tree", zone)
        val start = LocalDate.of(2027, 1, 1)
        val nodes = TaskTemplateBuilder.instantiate(template, start, null, zone)
        assertEquals(3, nodes.size)
        assertEquals(null, nodes[0].plannedDate)
        assertEquals(null, nodes[0].dueDateMillis)
        assertEquals(start.plusDays(2), nodes[1].plannedDate)
        assertEquals(start.atStartOfDay(zone).toInstant().toEpochMilli(), nodes[2].dueDateMillis)
    }

    @Test
    fun `web saved views override obsolete native aliases without losing native settings`() {
        val native = """{"status":"ALL","date":"ALL","tags":["work"],"current":false}"""
        val web = JSONObject("""{"status":"done","date":"late","assigned":true,"priority":"2"}""")
        val entry = JSONObject().put("id", "v").put("filter", native).put("webFilters", web).put("sort", "due")
        val decoded = SyncedPreferencesCodec.decodeFilters(org.json.JSONArray().put(entry).toString())!!
        val filter = JSONObject(decoded.single().filterJson)
        assertEquals("COMPLETE", filter.getString("status"))
        assertEquals("OVERDUE", filter.getString("date"))
        assertTrue(filter.getBoolean("assignedToMe"))
        assertEquals("work", filter.getJSONArray("tags").getString(0))
        assertFalse(filter.getBoolean("current"))
        val row = org.json.JSONArray(SyncedPreferencesCodec.encodeFilters(decoded)).getJSONObject(0)
        assertEquals("due", row.getString("sort"))
        assertEquals(web.toString(), row.getJSONObject("webFilters").toString())
    }

    @Test
    fun `mixed bulk operations preserve read-only tasks and move eligible branches once`() = runBlocking(Dispatchers.Default) {
        val parent = taskRepository.createTask(title = "Mixed")
        val locked = taskRepository.createTask(title = "Read only", parentTaskId = parent.id)
        val branch = taskRepository.createTask(title = "Editable")
        val middle = taskRepository.createTask(title = "Middle", parentTaskId = branch.id)
        val leaf = taskRepository.createTask(title = "Leaf", parentTaskId = middle.id)
        val state = database.cloudState()
        state.put(CloudState("account", "qa"))
        state.put(CloudState("session", "signed in"))
        state.put(CloudState("sharing-qa", """{"readOnlyIds":["${locked.id}"]}"""))
        val before = database.taskDao().getTaskById(locked.id)
        val selected = listOf(parent.id, locked.id, branch.id, leaf.id)
        val folder = folderRepository.createFolder("Target")
        val tag = tagRepository.createTag("Review")
        taskRepository.moveTasksToFolder(selected, folder.id)
        tagRepository.attachTagToTasks(selected, tag.id)
        taskRepository.rescheduleTasksToDate(selected, LocalDate.of(2027, 1, 12))
        assertEquals(before, database.taskDao().getTaskById(locked.id))
        assertTrue(tagRepository.observeTagsForTask(locked.id).first().isEmpty())
        assertEquals(null, taskRepository.getTaskById(parent.id)!!.folderId)
        assertEquals(folder.id, taskRepository.getTaskById(leaf.id)!!.folderId)
        assertEquals(middle.id, taskRepository.getTaskById(leaf.id)!!.parentTaskId)
        assertNotNull(taskRepository.getTaskById(branch.id)!!.dueDate)
        assertEquals(tag.id, tagRepository.observeTagsForTask(branch.id).first().single().id)
    }

    @Test
    fun `v10 backup preserves extra reminders, assignee, files, templates, synced prefs and comments`() = runBlocking(Dispatchers.Default) {
        withTimeout(5000) {
            val r1 = 1_760_000_000_000L
            val r2 = 1_760_003_600_000L
            val task = taskRepository.createTask(
                title = "Review PR",
                priority = TaskPriority.HIGH,
                reminderAt = r1,
                extraReminders = listOf(r2)
            )
            taskRepository.updateTask(task.id) {
                it.copy(assigneeId = "user-1", assigneeName = "Alice")
            }

            taskRepository.addTaskFile(
                taskId = task.id,
                fileName = "spec.pdf",
                mimeType = "application/pdf",
                data = "JVBERi0=".toByteArray()
            )
            taskRepository.saveTaskTemplate(
                TaskTemplate(
                    id = "tpl1",
                    name = "Weekly",
                    description = "Desc",
                    itemsJson = "[]",
                    createdAt = 1000L,
                    updatedAt = 1000L,
                    isDeleted = false
                )
            )
            taskRepository.upsertSyncedPreference(
                id = "prefs",
                valueJson = """{"weekStart":"sunday"}""",
                updatedAt = 2000L
            )
            taskRepository.addTaskComment(
                taskId = task.id,
                authorName = "Alice",
                body = "Looks good",
                kind = TaskCommentKind.COMMENT
            )

            val json = backupManager.exportJson()
            val root = JSONObject(json)
            assertEquals(ZeroBackupManager.CURRENT_SCHEMA_VERSION, root.getInt("schemaVersion"))
            assertEquals(1, root.getJSONArray("taskFiles").length())
            assertEquals(1, root.getJSONArray("taskTemplates").length())
            assertEquals(1, root.getJSONArray("syncedPreferences").length())
            assertEquals(1, root.getJSONArray("taskComments").length())

            backupManager.importJson(json, replaceExisting = true)

            val restoredTask = taskRepository.getTaskById(task.id)!!
            assertEquals("Alice", restoredTask.assigneeName)
            assertEquals("user-1", restoredTask.assigneeId)
            assertEquals(listOf(r2), restoredTask.extraReminders)
            assertEquals(1, taskRepository.observeTaskFiles(task.id).first().size)
            assertEquals(1, taskRepository.observeTaskTemplates().first().size)
            assertEquals("Looks good", taskRepository.observeTaskComments(task.id).first().first().body)
            assertTrue(taskRepository.observeSyncedPreferences().first().any { it.id == "prefs" })
        }
    }
}
