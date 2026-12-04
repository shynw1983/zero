package com.zero.todo.data.repository

import com.zero.todo.widget.encode
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.zero.todo.core.common.ZeroDateFormatter
import com.zero.todo.data.local.ZeroDatabase
import com.zero.todo.domain.model.FocusMode
import com.zero.todo.domain.model.TagTreeBuilder
import com.zero.todo.domain.model.TaskPriority
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class TaskAndTagRepositoryTest {

    private lateinit var database: ZeroDatabase
    private lateinit var folderRepository: FolderRepositoryImpl
    private lateinit var taskRepository: TaskRepositoryImpl
    private lateinit var tagRepository: TagRepositoryImpl
    private lateinit var focusRepository: FocusRepositoryImpl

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
    }

    @Test
    fun `next installment opens the same sibling and leaves scheduling empty`() = runBlocking {
        val parent = taskRepository.createTask("住民税")
        val source = taskRepository.createTask("令和8年度第4期", parentTaskId = parent.id, dueDate = 12345, recurrenceRule = "FREQ=YEARLY")
        taskRepository.createTask("令和9年度第1期")
        val rule = com.zero.todo.core.common.InstallmentRule(0, 1, 4)
        val next = requireNotNull(taskRepository.nextInstallment(source, rule))
        assertEquals("令和9年度第1期", next.title)
        assertEquals(parent.id, next.parentTaskId)
        assertNull(next.dueDate)
        assertNull(next.plannedDate)
        assertNull(next.recurrenceRule)
        taskRepository.setTaskCompleted(next.id, true)
        assertEquals(next.id, taskRepository.nextInstallment(source, rule)?.id)
        assertEquals(2, taskRepository.observeSubtasks(parent.id).first().size)
        taskRepository.updateTask(source.id) { it.copy(title = "renamed") }
        assertNull(taskRepository.nextInstallment(source, rule))
    }

    @Test
    fun `reuse creates an unscheduled sibling and keeps the source checklist`() = runBlocking {
        val parent = taskRepository.createTask("発注")
        val note = "memo\n- [x] 米 *3袋"
        val task = taskRepository.createTask("今日", parentTaskId = parent.id, dueDate = 12345, description = note)
        val next = requireNotNull(taskRepository.reuseChecklist(task.id, "明日", "- [ ] 米 *3袋"))
        assertEquals(parent.id, next.parentTaskId)
        assertNull(next.dueDate)
        assertFalse(next.isCompleted)
        assertEquals("- [ ] 米 *3袋", next.description)
        assertEquals(note, taskRepository.getTaskById(task.id)?.description)
        taskRepository.softDeleteTask(task.id)
        assertNull(taskRepository.reuseChecklist(task.id, "別の日", "- [ ] 米 *3袋"))
    }

    @Test
    fun `undated installments inherit the saved reminder and currently attached tags only once`() = runBlocking {
        val due = LocalDate.of(2027, 2, 1)
        fun midnight(date: LocalDate) = ZeroDateFormatter.startOfDayMillis(date)
        val alarm = due.minusWeeks(2).atTime(8, 30).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val source = taskRepository.createTask("2026年度第4期", dueDate = midnight(due), reminderAt = alarm,
            priority = TaskPriority.HIGH, estimatedMinutes = 25, firstStep = "打开账单")
        val tag = tagRepository.createTag("納税")
        tagRepository.attachTagToTask(source.id, tag.id)
        val rule = com.zero.todo.core.common.InstallmentRule(0, 1, 4)
        val next = requireNotNull(taskRepository.nextInstallment(source, rule, 510))
        assertEquals(listOf(tag.id), next.tags.map { it.id })
        assertEquals("打开账单", next.firstStep)
        assertEquals(TaskPriority.HIGH, next.priority)
        assertEquals(25, next.estimatedMinutes)
        assertNull(next.dueDate)
        assertNull(next.reminderAt)
        assertEquals("preset:20160:510", next.installmentReminderRule)
        val following = requireNotNull(taskRepository.nextInstallment(next, rule))
        assertEquals(next.installmentReminderRule, following.installmentReminderRule)
        val actual = LocalDate.of(2027, 6, 30)
        taskRepository.rescheduleTasksToDate(listOf(next.id), actual)
        val expected = actual.minusWeeks(2).atTime(8, 30).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertEquals(expected, taskRepository.getTaskById(next.id)?.reminderAt)
        tagRepository.detachTagFromTask(next.id, tag.id)
        assertTrue(requireNotNull(taskRepository.nextInstallment(source, rule)).tags.isEmpty())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `trash confirmation covers hidden descendants and rejects stale scope`() = runBlocking {
        val root = taskRepository.createTask("Project")
        val child = taskRepository.createTask("Child", parentTaskId = root.id)
        taskRepository.softDeleteTask(root.id)
        assertEquals(setOf(root.id, child.id), taskRepository.trashTreeIds(root.id))
        assertFalse(taskRepository.deleteConfirmedTree(root.id, setOf(root.id)))
        taskRepository.restoreTask(root.id)
        assertFalse(taskRepository.deleteConfirmedTree(root.id, setOf(root.id, child.id)))
        taskRepository.softDeleteTask(root.id)
        assertTrue(taskRepository.deleteConfirmedTree(root.id, setOf(root.id, child.id)))
        assertTrue(taskRepository.trashTreeIds(root.id).isEmpty())
    }

    @Test
    fun `widget undo reopens a standalone task only once`() = runBlocking {
        val task = taskRepository.createTask("Read notes")
        val (receipt, copies) = requireNotNull(taskRepository.completeWithReceipt(task.id))
        assertTrue(copies.isEmpty())
        assertTrue(taskRepository.undoCompletion(receipt))
        assertFalse(taskRepository.undoCompletion(receipt))
        assertFalse(requireNotNull(taskRepository.getTaskById(task.id)).isCompleted)
    }

    @Test
    fun `widget undo restores an occurrence and removes only its unmodified copies`() = runBlocking {
        val root = taskRepository.createTask("Repeat", recurrenceRule = "FREQ=DAILY")
        taskRepository.createTask("Subtask", parentTaskId = root.id)
        val (receipt, copies) = requireNotNull(taskRepository.completeWithReceipt(root.id))
        assertEquals(receipt, com.zero.todo.widget.completionReceipt(receipt.encode()))
        assertEquals(2, copies.size)
        assertTrue(taskRepository.undoCompletion(receipt))
        assertFalse(taskRepository.undoCompletion(receipt))
        assertFalse(requireNotNull(taskRepository.getTaskById(root.id)).isCompleted)
        assertTrue(copies.all { taskRepository.getTaskById(it.id) == null })
        val (next, newCopies) = requireNotNull(taskRepository.completeWithReceipt(root.id))
        taskRepository.createTask("User added child", parentTaskId = newCopies.first().id)
        assertFalse(taskRepository.undoCompletion(next))
        assertTrue(newCopies.all { taskRepository.getTaskById(it.id) != null })
    }

    @Test
    fun `monthly series retains month end anchor after a short month and late completion catches up`() = runBlocking {
        val january = java.time.LocalDate.of(2026, 1, 31)
        fun day(date: java.time.LocalDate) = com.zero.todo.core.common.ZeroDateFormatter.startOfDayMillis(date)
        val first = taskRepository.createTask("Monthly report", dueDate = day(january), recurrenceRule = "FREQ=MONTHLY")
        val february = checkNotNull(taskRepository.completeTask(first.id, january)).single()
        assertEquals(day(java.time.LocalDate.of(2026, 2, 28)), february.dueDate)
        val april = java.time.LocalDate.of(2026, 4, 1)
        val next = checkNotNull(taskRepository.completeTask(february.id, april)).single()
        assertEquals(day(java.time.LocalDate.of(2026, 4, 30)), next.dueDate)
        assertEquals(day(january), next.recurrenceAnchor)
    }

    @Test
    fun `month end BYMONTHDAY=-1 and completion-based recurrence compute expected next occurrences`() = runBlocking {
        fun day(date: java.time.LocalDate) = ZeroDateFormatter.startOfDayMillis(date)
        val nov30 = LocalDate.of(2026, 11, 30)
        val dec03 = LocalDate.of(2026, 12, 3)

        val monthEndTask = taskRepository.createTask(
            title = "Month end bill",
            dueDate = day(nov30),
            recurrenceRule = "FREQ=MONTHLY;BYMONTHDAY=-1"
        )
        val nextMonthEnd = checkNotNull(taskRepository.completeTask(monthEndTask.id, nov30)).single()
        assertEquals(day(LocalDate.of(2026, 12, 31)), nextMonthEnd.dueDate)

        val intervalTask = taskRepository.createTask(
            title = "Replace filter",
            dueDate = day(nov30),
            recurrenceRule = "FREQ=MONTHLY;X-ZERO-FROM=COMPLETION"
        )
        val nextAfterCompletion = checkNotNull(taskRepository.completeTask(intervalTask.id, dec03)).single()
        val jan03 = day(LocalDate.of(2027, 1, 3))
        assertEquals(jan03, nextAfterCompletion.dueDate)
        assertEquals(jan03, nextAfterCompletion.recurrenceAnchor)
    }

    @Test
    fun `tag drop keeps its subtree and task links when inserted into a collapsed parent`() = runBlocking {
        val source = tagRepository.createTag("Source")
        val leaf = tagRepository.createTag("Leaf", parentId = source.id)
        val destination = tagRepository.createTag("Destination")
        val first = tagRepository.createTag("First", parentId = destination.id)
        val last = tagRepository.createTag("Last", parentId = destination.id)
        val task = taskRepository.createTask("Tagged")
        tagRepository.attachTagToTask(task.id, leaf.id)
        tagRepository.setTagExpanded(destination.id, false)

        assertFalse(tagRepository.moveTagBetween(source.id, leaf.id, null, null))
        assertFalse(tagRepository.moveTagBetween(source.id, destination.id, null, leaf.id))
        assertTrue(tagRepository.moveTagBetween(source.id, destination.id, first.id, null))
        assertFalse(tagRepository.moveTagBetween(last.id, destination.id, null, first.id))

        val tree = TagTreeBuilder.buildTree(tagRepository.observeActiveTagsWithCounts().first())
        val parent = tree.single()
        assertEquals(destination.id, parent.tag.id)
        assertTrue(parent.tag.isExpanded)
        assertEquals(listOf(last.id, first.id, source.id), parent.children.map { it.tag.id })
        assertEquals(leaf.id, parent.children.last().children.single().tag.id)
        assertEquals(listOf(task.id), tagRepository.observeTasksByTag(leaf.id).first().map { it.id })
    }

    @Test
    fun `skipping a missed occurrence advances its subtree and undo restores it`() = runBlocking {
        val today = LocalDate.of(2026, 11, 28)
        val previousDue = ZeroDateFormatter.startOfDayMillis(today.minusDays(3))
        val todayDue = ZeroDateFormatter.startOfDayMillis(today)
        val reminderOffset = 8 * 60 * 60_000L
        val task = taskRepository.createTask(
            title = "Daily",
            recurrenceRule = "FREQ=DAILY",
            dueDate = previousDue,
            reminderAt = previousDue + reminderOffset,
            estimatedMinutes = 120
        )
        val child = taskRepository.createTask("Step", parentTaskId = task.id, dueDate = previousDue)
        taskRepository.setTaskCompleted(child.id, true)

        val change = checkNotNull(taskRepository.skipTaskOccurrence(task, today))
        val next = checkNotNull(taskRepository.getTaskById(task.id))
        assertEquals(todayDue, next.dueDate)
        assertEquals(todayDue + reminderOffset, next.reminderAt)
        assertEquals(120, next.estimatedMinutes)
        assertFalse(next.isCompleted)
        val nextChild = checkNotNull(taskRepository.getTaskById(child.id))
        assertEquals(todayDue, nextChild.dueDate)
        assertFalse(nextChild.isCompleted)
        assertNull(taskRepository.skipTaskOccurrence(task, today))

        assertTrue(taskRepository.undoSkipTaskOccurrence(change))
        assertEquals(previousDue, taskRepository.getTaskById(task.id)?.dueDate)
        assertTrue(checkNotNull(taskRepository.getTaskById(child.id)).isCompleted)
    }

    @Test
    fun `task ordering, completion undo, and subtask cascading soft delete work cleanly`() = runTest {
        val t1 = taskRepository.createTask("First", priority = TaskPriority.URGENT)
        val t2 = taskRepository.createTask("Second", priority = TaskPriority.HIGH)
        val t3 = taskRepository.createTask("Third")
        val sub = taskRepository.createTask("Subtask of First", parentTaskId = t1.id)

        // Reorder Third before First
        taskRepository.reorderTask(
            taskId = t3.id,
            targetFolderId = null,
            beforeTaskId = null,
            afterTaskId = t1.id
        )
        assertEquals(
            listOf("Third", "First", "Second"),
            taskRepository.observeInboxTasks().first().map { it.title }
        )

        // Complete First -> moves after incomplete tasks & records completedAt
        taskRepository.setTaskCompleted(t1.id, isCompleted = true)
        val completed = taskRepository.getTaskById(t1.id)!!
        assertTrue(completed.isCompleted)
        assertNotNull(completed.completedAt)
        assertEquals(
            listOf("Third", "Second", "First"),
            taskRepository.observeInboxTasks().first().map { it.title }
        )

        // Undo completion -> restores original order
        taskRepository.setTaskCompleted(t1.id, isCompleted = false)
        assertFalse(taskRepository.getTaskById(t1.id)!!.isCompleted)
        assertNull(taskRepository.getTaskById(t1.id)!!.completedAt)
        assertEquals(
            listOf("Third", "First", "Second"),
            taskRepository.observeInboxTasks().first().map { it.title }
        )

        // Soft delete First cascades to its subtask
        taskRepository.softDeleteTask(t1.id)
        assertNull(taskRepository.getTaskById(t1.id))
        assertNull(taskRepository.getTaskById(sub.id))
        assertTrue(taskRepository.observeSubtasks(t1.id).first().isEmpty())

        // Restore First also restores its subtask
        taskRepository.restoreTask(t1.id)
        assertNotNull(taskRepository.getTaskById(t1.id))
        assertEquals(listOf(sub.id), taskRepository.observeSubtasks(t1.id).first().map { it.id })
    }

    @Test
    fun `tags deduplicate by case-insensitive name, attach to tasks, and filter soft-deleted tags`() = runTest {
        val work = folderRepository.createFolder("Work")
        val task = taskRepository.createTask("Prepare Q4 deck", folderId = work.id)

        val tag1 = tagRepository.getOrCreateTag("Urgent", "#FF4D00")
        val tag1Duplicate = tagRepository.getOrCreateTag("urgent")
        val tag2 = tagRepository.getOrCreateTag("Design")

        assertEquals(tag1.id, tag1Duplicate.id)

        tagRepository.attachTagToTask(task.id, tag1.id)
        tagRepository.attachTagToTask(task.id, tag2.id)

        val loadedWithTags = taskRepository.observeTaskWithTags(task.id).first()!!
        assertEquals(setOf("Urgent", "Design"), loadedWithTags.tags.map { it.name }.toSet())

        val tasksWithUrgent = tagRepository.observeTasksByTag(tag1.id).first()
        assertEquals(listOf(task.id), tasksWithUrgent.map { it.id })

        // Soft deleting tag hides it from active tag queries and task-with-tags mapping
        tagRepository.softDeleteTag(tag2.id)
        val afterDelete = taskRepository.observeTaskWithTags(task.id).first()!!
        assertEquals(listOf("Urgent"), afterDelete.tags.map { it.name })
    }

    @Test
    fun `focus sessions record Pomodoro and 2-Minute Starter runs and aggregate totals`() = runTest {
        val task = taskRepository.createTask("Write architecture doc")
        val baseTime = 1_700_000_000_000L

        focusRepository.recordSession(
            taskId = task.id,
            durationSeconds = 120,
            mode = FocusMode.TWO_MIN_STARTER,
            completedAt = baseTime + 1_000L
        )
        focusRepository.recordSession(
            taskId = task.id,
            durationSeconds = 1500,
            mode = FocusMode.POMODORO,
            completedAt = baseTime + 2_000L
        )

        val sessions = focusRepository.observeSessionsForTask(task.id).first()
        assertEquals(2, sessions.size)
        assertEquals(FocusMode.POMODORO, sessions.first().mode)

        val totalSeconds = focusRepository.observeTotalFocusSecondsBetween(
            startMillis = baseTime,
            endMillis = baseTime + 10_000L
        ).first()
        assertEquals(1620, totalSeconds)
    }

    @Test
    fun `moving a task under a parent preserves its attributes and prevents cycles`() = runTest {
        val folder = folderRepository.createFolder("Personal")
        val parent = taskRepository.createTask("Holiday")
        val task = taskRepository.createTask(
            title = "Book hotel", folderId = folder.id, description = "Compare prices", priority = TaskPriority.HIGH,
            dueDate = 2_000_000L, isAllDay = false, reminderAt = 1_900_000L, recurrenceRule = "FREQ=WEEKLY",
            firstStep = "Check dates", estimatedMinutes = 25
        )
        val child = taskRepository.createTask("Check availability", parentTaskId = task.id)
        val tag = tagRepository.getOrCreateTag("Travel")
        tagRepository.attachTagToTask(task.id, tag.id)
        val before = taskRepository.getTaskById(task.id)!!

        assertFalse(taskRepository.moveTaskUnderParent(task.id, task.id))
        assertFalse(taskRepository.moveTaskUnderParent(task.id, child.id))
        assertTrue(taskRepository.moveTaskUnderParent(task.id, parent.id))
        assertFalse(taskRepository.moveTaskUnderParent(parent.id, child.id))
        val nested = taskRepository.getTaskById(task.id)!!

        assertEquals(before.copy(folderId = null, parentTaskId = parent.id, sortOrder = nested.sortOrder, updatedAt = nested.updatedAt), nested)
        assertEquals(task.id, taskRepository.getTaskById(child.id)?.parentTaskId)
        assertNull(nested.folderId)
        assertNull(taskRepository.getTaskById(child.id)!!.folderId)
        assertNull(taskRepository.promoteSubtaskToTopLevel(task.id)!!.folderId)
        assertEquals(task.id, taskRepository.getTaskById(child.id)?.parentTaskId)
    }

    @Test
    fun `dragging a task before the first child inserts it there and undo restores its original position`() = runTest {
        val first = taskRepository.createTask("Task 1")
        val second = taskRepository.createTask("Task 2")
        val third = taskRepository.createTask("Task 3", description = "Keep these notes", priority = TaskPriority.HIGH)
        assertNotNull(taskRepository.placeTaskInList(second.id, first.id))

        val move = taskRepository.placeTaskInList(third.id, first.id, beforeTaskId = second.id)!!
        val children = taskRepository.getDescendantSubtasksSnapshot(first.id)
        assertEquals(listOf(third.id, second.id), children.map { it.id })
        assertEquals("Keep these notes", children.first().description)
        assertEquals(TaskPriority.HIGH, children.first().priority)
        assertNull(taskRepository.placeTaskInList(first.id, third.id))
        assertTrue(taskRepository.undoTaskPlacement(move))
        assertNull(taskRepository.getTaskById(third.id)?.parentTaskId)
        assertEquals(third.sortOrder, taskRepository.getTaskById(third.id)?.sortOrder)
        assertEquals(listOf(second.id), taskRepository.getDescendantSubtasksSnapshot(first.id).map { it.id })
    }

    @Test
    fun `nesting files the whole branch and undo restores each folder including Inbox`() = runTest {
        val shop = folderRepository.createFolder("新店舗")
        val other = folderRepository.createFolder("Other")
        val project = taskRepository.createTask("福岡麻辣湯新店舗", folderId = shop.id)
        val moving = taskRepository.createTask("物件申込み")
        val child = taskRepository.createTask("資料", parentTaskId = moving.id)
        val leaf = taskRepository.createTask("Review", parentTaskId = child.id)
        taskRepository.moveTaskToFolder(leaf.id, other.id)
        val change = taskRepository.placeTaskInList(moving.id, project.id)!!
        assertEquals(shop.id, taskRepository.getTaskById(moving.id)!!.folderId)
        assertEquals(listOf(shop.id, shop.id), taskRepository.getDescendantSubtasksSnapshot(moving.id).map { it.folderId })
        assertTrue(taskRepository.undoTaskPlacement(change))
        assertNull(taskRepository.getTaskById(moving.id)!!.parentTaskId)
        assertNull(taskRepository.getTaskById(moving.id)!!.folderId)
        assertNull(taskRepository.getTaskById(child.id)!!.folderId)
        assertEquals(other.id, taskRepository.getTaskById(leaf.id)!!.folderId)

        val again = taskRepository.placeTaskInList(moving.id, project.id)!!
        taskRepository.moveTaskToFolder(leaf.id, other.id)
        assertFalse(taskRepository.undoTaskPlacement(again))
        assertEquals(project.id, taskRepository.getTaskById(moving.id)!!.parentTaskId)
        assertEquals(other.id, taskRepository.getTaskById(leaf.id)!!.folderId)
        taskRepository.outdentTask(moving.id)
        assertEquals(shop.id, taskRepository.getTaskById(moving.id)!!.folderId)
        assertNull(taskRepository.getTaskById(moving.id)!!.parentTaskId)
    }

    @Test
    fun `legacy folder repair fills only gaps from the nearest filed ancestor`() = runTest {
        val shop = folderRepository.createFolder("新店舗")
        val other = folderRepository.createFolder("Archive")
        val root = taskRepository.createTask("Project", folderId = shop.id)
        val inherited = taskRepository.createTask("仕様確認", parentTaskId = root.id)
        assertEquals(shop.id, inherited.folderId)
        val gap = taskRepository.createTask("物件申込み", parentTaskId = root.id)
        val nested = taskRepository.createTask("Nested", parentTaskId = gap.id)
        val explicit = taskRepository.createTask("Explicit", parentTaskId = nested.id)
        taskRepository.moveTaskToFolder(explicit.id, other.id)
        val leaf = taskRepository.createTask("Leaf", parentTaskId = explicit.id)
        val inbox = taskRepository.createTask("Inbox")
        database.taskDao().updateFolderForTasks(listOf(gap.id, nested.id, leaf.id), null, 1L)

        database.taskDao().fillMissingSubtaskFolders(2L)
        assertEquals(listOf(shop.id, shop.id, other.id), listOf(gap, nested, leaf).map { taskRepository.getTaskById(it.id)!!.folderId })
        assertEquals(other.id, taskRepository.getTaskById(explicit.id)!!.folderId)
        assertEquals(inherited, taskRepository.getTaskById(inherited.id))
        assertNull(taskRepository.getTaskById(inbox.id)!!.folderId)
        database.taskDao().fillMissingSubtaskFolders(3L)
        assertEquals(2L, taskRepository.getTaskById(gap.id)!!.updatedAt)
    }

    @Test
    fun `outdenting a nested task moves it up one level immediately after its former parent`() = runTest {
        val root = taskRepository.createTask("Project")
        val parent = taskRepository.createTask("Preparation", parentTaskId = root.id)
        val next = taskRepository.createTask("Review", parentTaskId = root.id)
        val task = taskRepository.createTask("Draft", parentTaskId = parent.id)
        val child = taskRepository.createTask("Notes", parentTaskId = task.id)

        val change = taskRepository.outdentTask(task.id)!!
        assertEquals(root.id, taskRepository.getTaskById(task.id)?.parentTaskId)
        assertEquals(task.id, taskRepository.getTaskById(child.id)?.parentTaskId)
        assertEquals(listOf(parent.id, task.id, next.id, child.id),
            taskRepository.getDescendantSubtasksSnapshot(root.id).map { it.id })
        assertTrue(taskRepository.undoTaskPlacement(change))
        assertEquals(parent.id, taskRepository.getTaskById(task.id)?.parentTaskId)
    }

    @Test
    fun `manual order across folders preserves folders and undo restores tied ranks`() = runTest {
        val work = folderRepository.createFolder("Work")
        val personal = folderRepository.createFolder("Personal")
        val first = taskRepository.createTask("Work task", folderId = work.id)
        val second = taskRepository.createTask("Personal task", folderId = personal.id)
        val moving = taskRepository.createTask("Another work task", folderId = work.id)
        val original = taskRepository.observeAllActiveTopLevelTasks().first()
        assertEquals(first.sortOrder, second.sortOrder, 0.0)

        val change = taskRepository.placeTaskInList(moving.id, null, beforeTaskId = original[1].id, acrossFolders = true)!!
        val reordered = taskRepository.observeAllActiveTopLevelTasks().first()
        assertEquals(listOf(original[0].id, moving.id, original[1].id), reordered.map { it.id })
        assertEquals(work.id, reordered.single { it.id == moving.id }.folderId)
        assertEquals(personal.id, reordered.single { it.id == second.id }.folderId)

        assertTrue(taskRepository.undoTaskPlacement(change))
        assertEquals(original.map { it.id to it.sortOrder },
            taskRepository.observeAllActiveTopLevelTasks().first().map { it.id to it.sortOrder })
    }

    @Test
    fun `infinite nested subtasks and one-click promoteSubtaskToTopLevel preserve parent folder`() = runTest {
        val work = folderRepository.createFolder("Work")
        val rootTask = taskRepository.createTask("Launch ZERO v1", folderId = work.id)
        val subL1 = taskRepository.createTask("Build Phase 3", parentTaskId = rootTask.id)
        val subL2 = taskRepository.createTask("Add Glance widgets", parentTaskId = subL1.id)
        val subL3 = taskRepository.createTask("Verify 1x1 capsule", parentTaskId = subL2.id)

        val descendants = taskRepository.observeDescendantSubtasks(rootTask.id).first()
        assertEquals(listOf(subL1.id, subL2.id, subL3.id), descendants.map { it.id })

        // Promote deep L3 subtask to top-level task
        val promoted = taskRepository.promoteSubtaskToTopLevel(subL3.id)
        assertNotNull(promoted)
        assertNull(promoted!!.parentTaskId)
        assertEquals(work.id, promoted.folderId)

        // Verify promoted task now appears in Work folder top-level tasks and is no longer a descendant
        val workTasks = taskRepository.observeTasksByFolder(work.id, includeSubfolders = false).first()
        assertEquals(setOf(rootTask.id, subL3.id), workTasks.map { it.id }.toSet())
        val remainingDescendants = taskRepository.observeDescendantSubtasks(rootTask.id).first()
        assertEquals(listOf(subL1.id, subL2.id), remainingDescendants.map { it.id })
    }
}
