package com.zero.todo.feature.tasklist

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.zero.todo.data.local.ZeroDatabase
import com.zero.todo.data.preferences.SharedPrefsUserPreferencesRepository
import com.zero.todo.data.repository.FolderRepositoryImpl
import com.zero.todo.data.repository.TagRepositoryImpl
import com.zero.todo.data.repository.TaskRepositoryImpl
import com.zero.todo.domain.model.FocusMode
import com.zero.todo.domain.model.FocusSession
import com.zero.todo.domain.model.TaskItem
import com.zero.todo.domain.model.TaskPriority
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class P1FeaturesTest {

    private lateinit var context: Context
    private lateinit var database: ZeroDatabase
    private lateinit var folderRepository: FolderRepositoryImpl
    private lateinit var taskRepository: TaskRepositoryImpl
    private lateinit var tagRepository: TagRepositoryImpl

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, ZeroDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        folderRepository = FolderRepositoryImpl(database, database.folderDao(), database.taskDao())
        taskRepository = TaskRepositoryImpl(database, database.taskDao(), database.folderDao())
        tagRepository = TagRepositoryImpl(database.tagDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `duplicateTaskSubtree copies hierarchy tags attachments and resets schedule`() = runBlocking {
        val folder = folderRepository.createFolder("Projects")
        val tag = tagRepository.createTag("DeepWork")
        val root = taskRepository.createTask(
            title = "Store Launch",
            folderId = folder.id,
            description = "Checklist\n- [ ] Permits",
            priority = TaskPriority.HIGH,
            dueDate = 1_800_000_000_000L,
            estimatedMinutes = 60,
            plannedDate = LocalDate.of(2026, 12, 10)
        )
        val child = taskRepository.createTask(
            title = "Sign lease",
            parentTaskId = root.id,
            firstStep = "Email broker"
        )
        taskRepository.setTaskCompleted(child.id, true)
        tagRepository.attachTagToTask(root.id, tag.id)
        tagRepository.attachTagToTask(child.id, tag.id)
        val jpeg = byteArrayOf(1, 2, 3, 4)
        taskRepository.saveAttachment(root.id, jpeg)

        val copy = taskRepository.duplicateTaskSubtree(root.id, " (Copy)")
        assertNotNull(copy)
        requireNotNull(copy)
        assertNotEquals(root.id, copy.id)
        assertEquals("Store Launch (Copy)", copy.title)
        assertEquals(folder.id, copy.folderId)
        assertNull(copy.dueDate)
        assertNull(copy.plannedDate)
        assertFalse(copy.isCompleted)
        assertEquals(listOf(tag.id), copy.tags.map { it.id })
        assertArrayEquals(jpeg, taskRepository.observeAttachment(copy.id).first())

        val copyChildren = taskRepository.getDescendantSubtasksSnapshot(copy.id)
        assertEquals(1, copyChildren.size)
        assertEquals("Sign lease", copyChildren[0].title)
        assertFalse(copyChildren[0].isCompleted)
        assertEquals("Email broker", copyChildren[0].firstStep)
        assertEquals(listOf(tag.id), copyChildren[0].tags.map { it.id })

        taskRepository.deleteAttachment(root.id)
        assertNull(taskRepository.observeAttachment(root.id).first())
        assertArrayEquals(jpeg, taskRepository.observeAttachment(copy.id).first())
    }

    @Test
    fun `buildWeeklyFocusCalibration rolls up project minutes and estimate bias`() {
        val start = 1_000_000L
        val end = 2_000_000L
        val project = TaskItem(id = "p1", title = "Launch", estimatedMinutes = null)
        val sub = TaskItem(id = "s1", parentTaskId = "p1", title = "Draft copy", estimatedMinutes = 20)
        val solo = TaskItem(id = "t2", title = "Taxes", estimatedMinutes = 30, isCompleted = true, completedAt = start + 500L)
        val sessions = listOf(
            FocusSession(id = "f1", taskId = "s1", durationSeconds = 30 * 60, mode = FocusMode.POMODORO, completedAt = start + 100L),
            FocusSession(id = "f2", taskId = "t2", durationSeconds = 45 * 60, mode = FocusMode.STOPWATCH, completedAt = start + 200L),
            FocusSession(id = "f3", taskId = "s1", durationSeconds = 10 * 60, mode = FocusMode.POMODORO, completedAt = start - 100L)
        )

        val cal = buildWeeklyFocusCalibration(listOf(project, sub, solo), sessions, start, end)
        assertEquals(75, cal.totalFocusMinutes)
        assertEquals(2, cal.sessionCount)
        assertEquals(listOf("t2" to 45, "p1" to 30), cal.projectBreakdown.map { it.rootTask.id to it.minutes })
        assertEquals(50, cal.totalEstimatedMinutes)
        assertEquals(85, cal.totalActualMinutes)
        assertEquals(70, cal.biasPercent)
        assertEquals(2, cal.entries.size)
    }

    @Test
    fun `SharedPrefsUserPreferencesRepository persists multiple named views and migrates legacy filter`() {
        val prefs = context.getSharedPreferences(SharedPrefsUserPreferencesRepository.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().putString("saved_vault_filter", "{\"status\":\"OPEN\"}").commit()

        val initialRepo = SharedPrefsUserPreferencesRepository(context)
        assertEquals(1, initialRepo.preferences.value.savedVaultFilters.size)
        assertEquals("legacy", initialRepo.preferences.value.savedVaultFilters.first().id)

        initialRepo.saveNamedVaultFilter("High Priority", "{\"status\":\"OPEN\",\"date\":\"OVERDUE\"}")
        initialRepo.saveNamedVaultFilter("No Date", "{\"status\":\"ALL\",\"date\":\"NO_DATE\"}")

        val reloaded = SharedPrefsUserPreferencesRepository(context)
        val views = reloaded.preferences.value.savedVaultFilters
        assertEquals(listOf("No Date", "High Priority", ""), views.map { it.name })
        assertTrue(views.any { it.name == "High Priority" })

        val highId = views.first { it.name == "High Priority" }.id
        reloaded.deleteNamedVaultFilter(highId)
        val afterDelete = SharedPrefsUserPreferencesRepository(context).preferences.value.savedVaultFilters
        assertEquals(listOf("No Date", ""), afterDelete.map { it.name })
    }
}
