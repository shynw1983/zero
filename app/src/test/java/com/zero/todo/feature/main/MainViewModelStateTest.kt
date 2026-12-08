package com.zero.todo.feature.main

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.zero.todo.R
import com.zero.todo.core.common.RecurrenceRule
import com.zero.todo.core.common.ZeroDateFormatter
import com.zero.todo.core.designsystem.AppIconSwitcher
import com.zero.todo.core.designsystem.HapticIntensity
import com.zero.todo.core.designsystem.ZeroAccent
import com.zero.todo.core.geofence.GeofenceEvaluator
import com.zero.todo.core.geofence.GeofenceSyncController
import com.zero.todo.core.geofence.NoOpGeofenceSyncController
import com.zero.todo.core.nlp.QuickInputParser
import com.zero.todo.core.notification.NoOpReminderScheduler
import com.zero.todo.data.ai.AiAudioPayload
import com.zero.todo.data.ai.AiBreakdownDraft
import com.zero.todo.data.ai.AiCapturedTaskDraft
import com.zero.todo.data.ai.AiConfig
import com.zero.todo.data.ai.AiEngine
import com.zero.todo.data.ai.AiImagePayload
import com.zero.todo.data.ai.AiWorkspaceContext
import com.zero.todo.data.ai.ZeroAiEngine
import com.zero.todo.data.backup.WebDavSyncManager
import com.zero.todo.data.backup.ZeroBackupManager
import com.zero.todo.data.local.ZeroDatabase
import com.zero.todo.data.preferences.InMemoryUserPreferencesRepository
import com.zero.todo.data.repository.FocusRepositoryImpl
import com.zero.todo.data.repository.FolderRepositoryImpl
import com.zero.todo.data.repository.TagRepositoryImpl
import com.zero.todo.data.repository.TaskRepositoryImpl
import com.zero.todo.domain.model.AntiMisclickMode
import com.zero.todo.domain.model.AppLanguage
import com.zero.todo.domain.model.ExecuteTheme
import com.zero.todo.domain.model.FocusMode
import com.zero.todo.domain.model.PlaceTriggerMode
import com.zero.todo.domain.model.TaskItem
import com.zero.todo.domain.model.TaskPriority
import com.zero.todo.domain.model.TaskSortMode
import com.zero.todo.domain.model.WorkspaceMode
import com.zero.todo.domain.usecase.GetFolderTreeUseCase
import com.zero.todo.feature.folder.NavigationDestination
import com.zero.todo.feature.tasklist.UndoType
import com.zero.todo.domain.model.TagTreeBuilder
import com.zero.todo.widget.NoOpWidgetRefresher
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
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
import java.time.YearMonth
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainViewModelStateTest {

    private lateinit var database: ZeroDatabase
    private lateinit var folderRepository: FolderRepositoryImpl
    private lateinit var taskRepository: TaskRepositoryImpl
    private lateinit var tagRepository: TagRepositoryImpl
    private lateinit var focusRepository: FocusRepositoryImpl
    private lateinit var preferencesRepository: InMemoryUserPreferencesRepository
    private lateinit var backupManager: ZeroBackupManager
    private lateinit var webDavSyncManager: WebDavSyncManager
    private lateinit var getFolderTreeUseCase: GetFolderTreeUseCase
    private val viewModelJobs = mutableListOf<Job>()

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Default)
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, ZeroDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        folderRepository = FolderRepositoryImpl(database, database.folderDao(), database.taskDao())
        taskRepository = TaskRepositoryImpl(database, database.taskDao(), database.folderDao())
        tagRepository = TagRepositoryImpl(database.tagDao())
        focusRepository = FocusRepositoryImpl(database.focusSessionDao())
        preferencesRepository = InMemoryUserPreferencesRepository()
        backupManager = ZeroBackupManager(
            database = database,
            folderDao = database.folderDao(),
            taskDao = database.taskDao(),
            tagDao = database.tagDao(),
            focusSessionDao = database.focusSessionDao()
        )
        webDavSyncManager = WebDavSyncManager()
        getFolderTreeUseCase = GetFolderTreeUseCase(folderRepository, taskRepository)
    }

    @After
    fun tearDown() = runBlocking {
        try {
            viewModelJobs.forEach { it.cancel() }
            withTimeout(5_000L) { viewModelJobs.joinAll() }
        } finally {
            database.close()
            Dispatchers.resetMain()
        }
    }

    private val iconSwitcher = RecordingIconSwitcher()

    private class RecordingIconSwitcher : AppIconSwitcher {
        var lastSynced: ZeroAccent? = null
        override fun syncAccentIcon(accent: ZeroAccent) {
            lastSynced = accent
        }
    }

    private fun newViewModel(
        savedStateHandle: SavedStateHandle = SavedStateHandle(),
        aiEngine: AiEngine = ZeroAiEngine(),
        geofenceController: GeofenceSyncController = NoOpGeofenceSyncController
    ): MainViewModel =
        MainViewModel(
            savedStateHandle = savedStateHandle,
            folderRepository = folderRepository,
            taskRepository = taskRepository,
            tagRepository = tagRepository,
            focusRepository = focusRepository,
            userPreferencesRepository = preferencesRepository,
            backupManager = backupManager,
            webDavSyncManager = webDavSyncManager,
            aiEngine = aiEngine,
            reminderScheduler = NoOpReminderScheduler,
            geofenceController = geofenceController,
            widgetRefresher = NoOpWidgetRefresher,
            getFolderTreeUseCase = getFolderTreeUseCase,
            appIconSwitcher = iconSwitcher,
            calendarEventRepository = com.zero.todo.data.repository.CalendarEventRepositoryImpl(database)
        ).also { viewModelJobs += it.viewModelScope.coroutineContext.job }

    @Test
    fun `opening a search result context selects its project or root task`() = runBlocking {
        val project = folderRepository.createFolder("Project")
        val parent = taskRepository.createTask("Main task", folderId = project.id)
        val child = taskRepository.createTask("Child task", folderId = project.id, parentTaskId = parent.id)
        val grandchild = taskRepository.createTask("Search result", folderId = project.id, parentTaskId = child.id)
        val vm = newViewModel()
        try {
            vm.selectDestination(NavigationDestination.Today)
            vm.setSearchOpen(true)
            vm.updateSearchQuery(grandchild.title)
            vm.selectTask(grandchild.id)

            vm.openTaskContext(grandchild, openMainTask = true)
            withTimeout(5_000L) {
                vm.uiState.first {
                    it.selectedDestination == NavigationDestination.FolderView(project.id) &&
                        it.selectedTask?.id == parent.id && !it.isSearchOpen
                }
            }

            vm.openTaskContext(grandchild, openMainTask = false)
            withTimeout(5_000L) {
                vm.uiState.first {
                    it.selectedDestination == NavigationDestination.FolderView(project.id) && it.selectedTaskId == null
                }
            }
            Unit
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    @Test
    fun `late AI breakdown replies cannot replace another task or a newer retry`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        preferencesRepository.setAiConfig(AiConfig(geminiApiKey = "unused-test-key"))
        val engine = ControlledAiEngine()
        val vm = newViewModel(aiEngine = engine)
        val firstTask = TaskItem(id = "first", title = "First task")
        val secondTask = TaskItem(id = "second", title = "Second task")
        val secondDraft = AiBreakdownDraft(firstStep = "Start the second task")

        try {
            vm.openAiBreakdown(firstTask, "en")
            runCurrent()
            vm.closeAiBreakdown()
            vm.openAiBreakdown(secondTask, "en")
            val secondSession = vm.aiBreakdownState.value.sessionId
            runCurrent()
            vm.retryAiBreakdown(secondSession, "en")
            runCurrent()

            engine.breakdownReplies[0].complete(Result.success(AiBreakdownDraft(firstStep = "Wrong task")))
            runCurrent()
            assertEquals(secondTask, vm.aiBreakdownState.value.task)
            assertTrue(vm.aiBreakdownState.value.isAnalyzing)
            assertEquals(null, vm.aiBreakdownState.value.draft)

            engine.breakdownReplies[2].complete(Result.success(secondDraft))
            runCurrent()
            val latest = vm.aiBreakdownState.value
            assertEquals(secondDraft, latest.draft)
            assertFalse(latest.isAnalyzing)

            engine.breakdownReplies[1].complete(Result.failure(IllegalStateException("Old retry")))
            runCurrent()
            assertEquals(latest, vm.aiBreakdownState.value)
        } finally {
            vm.viewModelScope.coroutineContext.job.cancelAndJoin()
        }
    }

    @Test
    fun `AI capture ignores callbacks from a closed dialog and replies to superseded requests`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val engine = ControlledAiEngine()
        val vm = newViewModel(aiEngine = engine)
        val latestDrafts = listOf(AiCapturedTaskDraft(title = "Current task"))

        try {
            vm.openAiCapture("Old capture", autoLaunchCamera = false, autoAnalyze = false)
            val oldSession = vm.aiCaptureState.value.sessionId
            vm.analyzeAiCapture(oldSession, "Old capture", image = null, languageTag = "en")
            runCurrent()
            vm.closeAiCapture()
            vm.openAiCaptureFromShare("New capture", sharedImageUri = null)
            val newSession = vm.aiCaptureState.value.sessionId
            vm.analyzeAiCapture(oldSession, "Late image", image = null, languageTag = "en")
            runCurrent()
            assertEquals(1, engine.captureReplies.size)

            vm.analyzeAiCapture(newSession, "First attempt", image = null, languageTag = "en")
            runCurrent()
            vm.analyzeAiCapture(newSession, "Second attempt", image = null, languageTag = "en")
            runCurrent()
            engine.captureReplies[2].complete(Result.success(latestDrafts))
            runCurrent()
            val latest = vm.aiCaptureState.value
            assertEquals(latestDrafts, latest.results)
            assertFalse(latest.isAnalyzing)

            engine.captureReplies[1].complete(Result.success(listOf(AiCapturedTaskDraft(title = "Stale task"))))
            engine.captureReplies[0].complete(Result.failure(IllegalStateException("Old capture")))
            runCurrent()
            assertEquals(latest, vm.aiCaptureState.value)
        } finally {
            vm.viewModelScope.coroutineContext.job.cancelAndJoin()
        }
    }

    @Test
    fun `dropping a child tag resyncs place registrations with its tasks in the new subtree`() = runBlocking {
        val destination = tagRepository.createTag("Office")
        tagRepository.updateTagPlaceConfig(destination.id, isPlaceTag = true, triggerMode = PlaceTriggerMode.ENTER)
        val oldParent = tagRepository.createTag("Old parent")
        val child = tagRepository.createTag("Errands", parentId = oldParent.id)
        val task = taskRepository.createTask("Take the sample", placeTriggerOverride = PlaceTriggerMode.EXIT)
        tagRepository.attachTagToTask(task.id, child.id)
        val modes = Channel<PlaceTriggerMode>(Channel.UNLIMITED)
        val geofenceController = object : GeofenceSyncController by NoOpGeofenceSyncController {
            override suspend fun syncAllGeofences(): Int {
                val overrides = database.tagDao().getActiveIncompleteTasksForTagTree(destination.id)
                    .map { PlaceTriggerMode.fromStorageOrNull(it.placeTriggerOverride) }
                modes.send(GeofenceEvaluator.aggregateModeForGeofence(PlaceTriggerMode.ENTER, overrides))
                return 1
            }
        }
        val vm = newViewModel(geofenceController = geofenceController)

        try {
            assertEquals(PlaceTriggerMode.ENTER, withTimeout(5_000L) { modes.receive() })
            vm.placeTag(child.id, destination.id, precedingId = null, followingId = null)
            assertEquals(PlaceTriggerMode.BOTH, withTimeout(5_000L) { modes.receive() })
            vm.placeTag(child.id, oldParent.id, precedingId = null, followingId = null)
            assertEquals(PlaceTriggerMode.ENTER, withTimeout(5_000L) { modes.receive() })
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    private class ControlledAiEngine : AiEngine {
        val captureReplies = mutableListOf<CompletableDeferred<Result<List<AiCapturedTaskDraft>>>>()
        val breakdownReplies = mutableListOf<CompletableDeferred<Result<AiBreakdownDraft>>>()

        override suspend fun testConnection(config: AiConfig): Result<String> =
            error("Unexpected connection test")

        override suspend fun captureTasks(
            config: AiConfig,
            rawText: String,
            image: AiImagePayload?,
            audio: AiAudioPayload?,
            context: AiWorkspaceContext
        ): Result<List<AiCapturedTaskDraft>> =
            CompletableDeferred<Result<List<AiCapturedTaskDraft>>>().also(captureReplies::add).await()

        override suspend fun breakdownTask(
            config: AiConfig,
            taskTitle: String,
            taskDescription: String,
            existingFolderPath: String?,
            existingTags: List<String>,
            context: AiWorkspaceContext
        ): Result<AiBreakdownDraft> =
            CompletableDeferred<Result<AiBreakdownDraft>>().also(breakdownReplies::add).await()
    }

    @Test
    fun `SavedStateHandle preserves selected folder, selected task, includeSubfolders, and quick input across recreation`() = runBlocking {
        val folder = folderRepository.createFolder("Work")
        val task = taskRepository.createTask("Draft spec", folderId = folder.id)

        val savedStateHandle = SavedStateHandle()
        val vm1 = newViewModel(savedStateHandle)
        val collectJob1 = launch(Dispatchers.Default) { vm1.uiState.collect {} }

        vm1.selectDestination(NavigationDestination.FolderView(folder.id))
        vm1.selectTask(task.id)
        vm1.toggleIncludeSubfolders()
        vm1.updateQuickInputText("明天下午3点 /Work 审核原型 !1 #设计")
        withTimeout(5_000L) {
            vm1.uiState.first {
                it.selectedTask?.id == task.id &&
                    it.includeSubfolders &&
                    it.quickInputText.isNotEmpty()
            }
        }
        collectJob1.cancel()

        val restoredHandle = SavedStateHandle(
            savedStateHandle.keys().associateWith { key -> savedStateHandle.get<Any?>(key) }
        )
        val vm2 = newViewModel(restoredHandle)
        val collectJob2 = launch(Dispatchers.Default) { vm2.uiState.collect {} }
        val state = withTimeout(5_000L) {
            vm2.uiState.first { it.selectedTask?.id == task.id }
        }
        assertEquals(NavigationDestination.FolderView(folder.id), state.selectedDestination)
        assertEquals(task.id, state.selectedTaskId)
        assertEquals("Draft spec", state.selectedTask?.title)
        assertTrue(state.includeSubfolders)
        assertEquals("明天下午3点 /Work 审核原型 !1 #设计", state.quickInputText)
        assertEquals(TaskPriority.URGENT, state.parsedQuickInput.priority)
        collectJob2.cancel()
    }

    @Test
    fun `rapid quick input shortcuts edit the latest draft and submit a clean task`() = runBlocking {
        val archive = folderRepository.createFolder("Archive")
        val work = folderRepository.createFolder("Work")
        val vm = newViewModel()
        val collectJob = launch(Dispatchers.Default) { vm.uiState.collect {} }
        withTimeout(5_000L) {
            vm.uiState.first { work.id in it.folderNameById }
        }

        vm.updateQuickInputText("Review draft /${archive.name} !2")
        repeat(3) {
            vm.editQuickInputText(QuickInputParser::startFolderQuery)
            vm.editQuickInputText { QuickInputParser.setPriorityShortcut(it, TaskPriority.URGENT) }
        }
        repeat(2) {
            vm.editQuickInputText { QuickInputParser.selectFolderSuggestion(it, work.name) }
        }
        vm.submitQuickInput()

        val task = withTimeout(5_000L) {
            taskRepository.observeTasksByFolder(work.id, includeSubfolders = false)
                .first { it.isNotEmpty() }.single()
        }
        assertEquals("Review draft", task.title)
        assertEquals(TaskPriority.URGENT, task.priority)
        collectJob.cancel()
    }

    @Test
    fun `submitQuickInput routes into nested folder path, attaches tags, and undo reverts completion`() = runBlocking {
        val vm = newViewModel()
        val collectJob = launch(Dispatchers.Default) { vm.uiState.collect {} }

        vm.updateQuickInputText("明天 15:00 提交报销 /财务/差旅 !1 #紧急 #票据")
        vm.submitQuickInput()

        assertEquals("", vm.uiState.value.quickInputText)

        val folders = withTimeout(5_000L) {
            folderRepository.observeActiveFolders().first { list ->
                list.any { it.name == "财务" && it.parentId == null } &&
                    list.any { it.name == "差旅" }
            }
        }
        val finance = folders.first { it.name == "财务" && it.parentId == null }
        val travel = folders.first { it.name == "差旅" && it.parentId == finance.id }

        val tasksInTravel = withTimeout(5_000L) {
            taskRepository.observeTasksByFolder(travel.id, includeSubfolders = false)
                .first { it.size == 1 }
        }
        val createdTask = withTimeout(5_000L) {
            taskRepository.observeTaskWithTags(tasksInTravel.single().id)
                .filterNotNull()
                .first { it.tags.size == 2 }
        }
        assertEquals("提交报销", createdTask.title)
        assertEquals(TaskPriority.URGENT, createdTask.priority)
        assertNotNull(createdTask.dueDate)
        assertFalse(createdTask.isAllDay)
        assertNotNull(createdTask.reminderAt)
        assertEquals(setOf("紧急", "票据"), createdTask.tags.map { it.name }.toSet())

        vm.toggleTaskCompletion(createdTask)
        val banner = withTimeout(5_000L) {
            vm.uiState.filter { it.undoBanner != null }.first().undoBanner!!
        }
        withTimeout(5_000L) {
            taskRepository.observeTaskWithTags(createdTask.id)
                .filterNotNull()
                .first { it.isCompleted }
        }

        vm.performUndo(banner)
        val reverted = withTimeout(5_000L) {
            taskRepository.observeTaskWithTags(createdTask.id)
                .filterNotNull()
                .first { !it.isCompleted }
        }
        assertFalse(reverted.isCompleted)
        collectJob.cancel()
    }

    @Test
    fun `planning overdue tasks today keeps deadlines and counts intact`() = runBlocking {
        val yesterday = LocalDate.now().minusDays(1)
        val today = LocalDate.now()
        val overdue = taskRepository.createTask(
            title = "Pay rent",
            dueDate = ZeroDateFormatter.startOfDayMillis(yesterday),
            isAllDay = true
        )
        val vm = newViewModel()
        val collectJob = launch(Dispatchers.Default) { vm.uiState.collect {} }

        vm.selectDestination(NavigationDestination.Today)
        val stateBefore = withTimeout(5_000L) {
            vm.uiState.first {
                it.selectedDestination == NavigationDestination.Today &&
                    it.tasks.any { t -> t.id == overdue.id } &&
                    it.smartViewCounts.overdue == 1
            }
        }
        assertEquals(1, stateBefore.smartViewCounts.overdue)

        vm.planOverdueForToday()
        val stateAfter = withTimeout(5_000L) {
            vm.uiState.first {
                it.smartViewCounts.overdue == 1 &&
                    it.tasks.any { t ->
                        t.id == overdue.id && t.plannedDate == today.toString() && t.dueDate == overdue.dueDate
                    }
            }
        }
        assertEquals(1, stateAfter.smartViewCounts.overdue)
        collectJob.cancel()
    }

    @Test
    fun `project months sort dated roots in the Vault and leave Today in its usual order`() = runBlocking<Unit> {
        val ordinary = taskRepository.createTask("Ordinary task")
        val older = taskRepository.createTask("Older project")
        val newer = taskRepository.createTask("Newer project")
        val vm = newViewModel()
        val collectJob = launch(Dispatchers.Default) { vm.uiState.collect {} }
        try {
            vm.selectDestination(NavigationDestination.All)
            vm.setProjectStartMonth(older, YearMonth.of(2026, 11))
            vm.setProjectStartMonth(newer, YearMonth.of(2027, 1))
            vm.setTaskSortMode(TaskSortMode.PROJECT_START_MONTH)

            val sorted = withTimeout(5_000L) {
                vm.uiState.first { state ->
                    state.selectedDestination == NavigationDestination.All &&
                        state.taskSortMode == TaskSortMode.PROJECT_START_MONTH &&
                        state.tasks.count { it.rootProjectStartMonth != null } == 2
                }
            }
            assertEquals(listOf(newer.id, older.id, ordinary.id), sorted.tasks.map { it.id })

            vm.selectDestination(NavigationDestination.Today)
            withTimeout(5_000L) {
                vm.uiState.first { it.selectedDestination == NavigationDestination.Today && it.taskSortMode == TaskSortMode.MANUAL }
            }
            vm.selectDestination(NavigationDestination.All)
            withTimeout(5_000L) {
                vm.uiState.first { it.selectedDestination == NavigationDestination.All && it.taskSortMode == TaskSortMode.PROJECT_START_MONTH }
            }
        } finally {
            collectJob.cancel()
        }
    }

    @Test
    fun `task moved with the picker keeps full details and appears on its own due date`() = runBlocking {
        val parent = taskRepository.createTask("Trip")
        val original = taskRepository.createTask("Book hotel")
        val vm = newViewModel()
        val collectJob = launch(Dispatchers.Default) { vm.uiState.collect {} }

        vm.openTaskParentPicker(original)
        vm.chooseTaskParent(parent.id)
        withTimeout(5_000L) { vm.taskParentPicker.first { it == null } }
        vm.selectTask(original.id)
        vm.selectDestination(NavigationDestination.Today)
        val due = ZeroDateFormatter.startOfDayMillis(LocalDate.now())
        vm.updateTaskDueDate(original, due, isAllDay = true)

        withTimeout(5_000L) {
            vm.uiState.first {
                it.selectedTask?.parentTaskId == parent.id && it.selectedTask.dueDate == due &&
                    it.selectedDestination == NavigationDestination.Today && it.tasks.any { task -> task.id == original.id } &&
                    it.runwayQueue.any { task -> task.id == original.id } &&
                    it.allActiveTasks.any { task -> task.id == original.id && task.dueDate == due }
            }
        }
        collectJob.cancel()
    }

    @Test
    fun `completing recurring task copies tags and subtasks, and Undo rolls back spawned occurrence`() = runBlocking {
        val parent = taskRepository.createTask("Household")
        val today = LocalDate.now()
        val original = taskRepository.createTask(
            title = "Weekly review",
            parentTaskId = parent.id,
            dueDate = ZeroDateFormatter.startOfDayMillis(today),
            recurrenceRule = RecurrenceRule.PRESET_WEEKLY.toRruleString()
        )
        val tag = tagRepository.getOrCreateTag("Ritual")
        tagRepository.attachTagToTask(original.id, tag.id)
        val child = taskRepository.createTask(
            title = "Clean Inbox", parentTaskId = original.id,
            dueDate = ZeroDateFormatter.startOfDayMillis(today.plusDays(1)), firstStep = "Open Inbox"
        )
        tagRepository.attachTagToTask(child.id, tag.id)

        val vm = newViewModel()
        val collectJob = launch(Dispatchers.Default) { vm.uiState.collect {} }

        val hydrated = taskRepository.getTaskById(original.id)!!
        vm.toggleTaskCompletion(hydrated)

        val banner = withTimeout(5_000L) {
            vm.uiState.filter { it.undoBanner?.spawnedTaskId != null }.first().undoBanner!!
        }
        val spawnedId = banner.spawnedTaskId!!
        val spawned = withTimeout(5_000L) {
            taskRepository.observeTaskWithTags(spawnedId).filterNotNull().first { it.tags.size == 1 }
        }
        assertEquals("Ritual", spawned.tags.single().name)
        assertEquals(parent.id, spawned.parentTaskId)
        val spawnedSubtasks = withTimeout(5_000L) {
            taskRepository.observeDescendantSubtasks(spawnedId).first { it.size == 1 }
        }
        val copiedChild = taskRepository.getTaskById(spawnedSubtasks.single().id)!!
        assertEquals("Clean Inbox", copiedChild.title)
        assertEquals("Open Inbox", copiedChild.firstStep)
        assertEquals(listOf("Ritual"), copiedChild.tags.map { it.name })
        assertEquals(
            ZeroDateFormatter.startOfDayMillis(today.plusDays(8)),
            copiedChild.dueDate
        )

        // Performing Undo reverts original AND deletes spawned duplicate cleanly
        vm.performUndo(banner)
        withTimeout(5_000L) {
            taskRepository.observeAllActiveTasks().first { list ->
                list.any { it.id == original.id && !it.isCompleted } && list.none { it.id == spawnedId }
            }
        }
        collectJob.cancel()
    }

    @Test
    fun `deleting a subtask offers undo and restores it under the same parent`() = runBlocking {
        val parent = taskRepository.createTask("Publish draft")
        val task = taskRepository.createTask("Review draft", parentTaskId = parent.id)
        val vm = newViewModel()
        val collectJob = launch(Dispatchers.Default) { vm.uiState.collect {} }

        vm.deleteTask(task)
        val banner = withTimeout(5_000L) {
            vm.uiState.first { state ->
                state.deletedTasks.any { it.id == task.id } && state.undoBanner?.taskId == task.id
            }.undoBanner!!
        }

        vm.performUndo(banner)
        withTimeout(5_000L) {
            vm.uiState.first { state ->
                state.undoBanner == null && state.deletedTasks.none { it.id == task.id } &&
                    state.allActiveTasks.any { it.id == task.id && it.parentTaskId == parent.id }
            }
        }
        collectJob.cancel()
    }

    @Test
    fun `account switching discards the previous workspace undo action`() = runBlocking {
        val parent = taskRepository.createTask("Project")
        val task = taskRepository.createTask("Action")
        val vm = newViewModel()
        vm.indentTask(task, parent.id)
        val banner = withTimeout(5_000L) {
            vm.uiState.first { it.undoBanner?.taskId == task.id }.undoBanner!!
        }

        vm.prepareAccountSwitch()
        vm.performUndo(banner)
        withTimeout(5_000L) { vm.uiState.first { it.undoBanner == null } }
        assertEquals(parent.id, taskRepository.getTaskById(task.id)?.parentTaskId)
    }

    @Test
    fun `indenting a task offers undo and restores its previous position`() = runBlocking {
        val parent = taskRepository.createTask("Plan trip")
        val task = taskRepository.createTask("Book ticket")
        val vm = newViewModel()

        vm.indentTask(task, parent.id)
        val banner = withTimeout(5_000L) {
            vm.uiState.first { state ->
                state.undoBanner?.taskId == task.id && state.allActiveTasks.any {
                    it.id == task.id && it.parentTaskId == parent.id
                }
            }.undoBanner!!
        }
        assertEquals(UndoType.RESTORE_TASK_PLACEMENT, banner.undoType)

        vm.performUndo(banner)
        val restored = withTimeout(5_000L) {
            vm.uiState.first { state ->
                state.undoBanner == null && state.allActiveTasks.any {
                    it.id == task.id && it.parentTaskId == null && it.sortOrder == task.sortOrder
                }
            }.allActiveTasks.first { it.id == task.id }
        }
        assertEquals(task.sortOrder, restored.sortOrder, 0.0)
    }

    @Test
    fun `global search, sort mode, and trash restore work end-to-end`() = runBlocking {
        val tLow = taskRepository.createTask("Alpha note", priority = TaskPriority.NONE)
        val tUrgent = taskRepository.createTask("Beta urgent", priority = TaskPriority.URGENT)
        val vm = newViewModel()
        val collectJob = launch(Dispatchers.Default) { vm.uiState.collect {} }

        // Sort by priority puts Urgent first
        vm.setTaskSortMode(TaskSortMode.PRIORITY)
        val sorted = withTimeout(5_000L) {
            vm.uiState.first {
                it.taskSortMode == TaskSortMode.PRIORITY &&
                    it.tasks.firstOrNull()?.id == tUrgent.id
            }
        }
        assertEquals(tUrgent.id, sorted.tasks.first().id)

        // Global search filters accurately
        vm.setSearchOpen(true)
        vm.updateSearchQuery("Alpha")
        val searched = withTimeout(5_000L) {
            vm.uiState.first { it.tasks.size == 1 && it.tasks.single().id == tLow.id }
        }
        assertEquals(tLow.id, searched.tasks.single().id)
        vm.setSearchOpen(false)

        // Delete moves to Trash and restore brings it back
        vm.deleteTask(tLow)
        withTimeout(5_000L) {
            vm.uiState.first { state ->
                state.smartViewCounts.trash == 1 && state.deletedTasks.any { it.id == tLow.id }
            }
        }

        vm.restoreDeletedTask(tLow.id)
        withTimeout(5_000L) {
            vm.uiState.first { it.deletedTasks.isEmpty() && it.allActiveTasks.any { t -> t.id == tLow.id } }
        }
        collectJob.cancel()
    }

    @Test
    fun `settings preferences update theme, accent, antiMisclickMode, and haptics reactively`() = runBlocking {
        val vm = newViewModel()
        val collectJob = launch(Dispatchers.Default) { vm.uiState.collect {} }

        vm.setDarkTheme(false)
        vm.setAccent(ZeroAccent.Sage)
        vm.setAntiMisclickMode(AntiMisclickMode.SWIPE_DAMPED)
        vm.setHapticsEnabled(false)

        val updated = withTimeout(5_000L) {
            vm.uiState.first {
                !it.isDarkTheme &&
                    it.activeAccent == ZeroAccent.Sage &&
                    it.antiMisclickMode == AntiMisclickMode.SWIPE_DAMPED &&
                    !it.hapticsEnabled
            }
        }
        assertFalse(updated.isDarkTheme)
        assertEquals(ZeroAccent.Sage, updated.activeAccent)
        assertEquals(AntiMisclickMode.SWIPE_DAMPED, updated.antiMisclickMode)
        assertFalse(updated.hapticsEnabled)
        assertEquals(HapticIntensity.OFF, updated.hapticIntensity)

        vm.setHapticIntensity(HapticIntensity.STRONG)
        val strongState = withTimeout(5_000L) {
            vm.uiState.first { it.hapticIntensity == HapticIntensity.STRONG && it.hapticsEnabled }
        }
        assertEquals(HapticIntensity.STRONG, strongState.hapticIntensity)
        assertTrue(strongState.hapticsEnabled)

        vm.setHapticIntensity(HapticIntensity.LIGHT)
        val lightState = withTimeout(5_000L) {
            vm.uiState.first { it.hapticIntensity == HapticIntensity.LIGHT && it.hapticsEnabled }
        }
        assertEquals(HapticIntensity.LIGHT, lightState.hapticIntensity)
        assertEquals(ZeroAccent.Sage, iconSwitcher.lastSynced)
        collectJob.cancel()
    }

    @Test
    fun `doing a future task now leaves its plan and deadline intact`() = runBlocking<Unit> {
        val today = LocalDate.now()
        val deadline = ZeroDateFormatter.startOfDayMillis(today.plusDays(5))
        val folder = folderRepository.createFolder("Project")
        val friday = today.plusDays(3)
        val task = taskRepository.createTask("Start report", folderId = folder.id, dueDate = deadline)
        taskRepository.updateTask(task.id) { it.copy(plannedDate = friday.toString(), plannedStartMinute = 14 * 60) }
        val vm = newViewModel()
        val collect = launch(Dispatchers.Default) { vm.uiState.collect {} }
        try {
            vm.startTaskNow(task)
            val state = withTimeout(5_000L) {
                vm.uiState.first { it.focusedRunwayTaskId == task.id && it.runwayQueue.firstOrNull()?.id == task.id }
            }
            assertEquals(deadline, state.runwayQueue.first().dueDate)
            assertEquals(friday.toString(), state.runwayQueue.first().plannedDate)
            assertEquals(14 * 60, state.runwayQueue.first().plannedStartMinute)
            assertEquals(0, state.smartViewCounts.today)
            vm.setWorkspaceMode(WorkspaceMode.VAULT)
            withTimeout(5_000L) { vm.uiState.first { it.workspaceMode == WorkspaceMode.VAULT && it.nowTaskRequest == null } }
        } finally {
            collect.cancel()
        }
    }

    @Test
    fun `quick capture in Today stores a plan that matches the navigation count and briefing query`() = runBlocking {
        val today = LocalDate.now()
        val vm = newViewModel()
        vm.setWorkspaceMode(WorkspaceMode.VAULT)
        vm.selectDestination(NavigationDestination.Today)
        vm.updateQuickInputText("Call the dentist")
        vm.submitQuickInput()

        val state = withTimeout(5_000L) {
            vm.uiState.first {
                it.smartViewCounts.today == 1 && it.tasks.any { task -> task.title == "Call the dentist" }
            }
        }
        val task = state.tasks.single()
        assertEquals(today.toString(), task.plannedDate)
        assertEquals(null, task.dueDate)
        assertEquals(null, task.reminderAt)
        val nextDay = ZeroDateFormatter.startOfDayMillis(today.plusDays(1))
        assertEquals(listOf(task.id), database.taskDao().getActiveTasksDueOrPlannedForToday(today.toString(), nextDay).map { it.id })
    }

    @Test
    fun `a timed overdue task enters triage immediately and planning tomorrow preserves both deadline and reminder`() = runBlocking {
        val now = System.currentTimeMillis()
        val due = now - 5L * 60_000
        val task = taskRepository.createTask(
            "Appointment", dueDate = due, isAllDay = false, reminderAt = due - 60_000
        )
        val vm = newViewModel()
        vm.openTriage()
        withTimeout(5_000L) {
            vm.uiState.first { it.smartViewCounts.overdue == 1 && it.triageSessionQueue.firstOrNull()?.id == task.id }
        }
        vm.triageDeferTomorrow(task)
        withTimeout(5_000L) { vm.uiState.first { it.triageSessionQueue.isEmpty() && it.triageQueue.isEmpty() } }
        val updated = taskRepository.getTaskById(task.id)
        assertEquals(LocalDate.now().plusDays(1).toString(), updated?.plannedDate)
        assertEquals(due, updated?.dueDate)
        assertEquals(task.reminderAt, updated?.reminderAt)
    }

    @Test
    fun `offline share keeps the current workspace until its open action is used`() = runBlocking<Unit> {
        val folder = folderRepository.createFolder("Project")
        val original = taskRepository.createTask("Original task", folderId = folder.id)
        val vm = newViewModel()
        vm.selectDestination(NavigationDestination.FolderView(folder.id))
        vm.selectTask(original.id)
        vm.setWorkspaceMode(WorkspaceMode.NOW)

        vm.saveShareToInbox(42L, "Shared note", "Shared image", loadImage = null)
        val receipt = withTimeout(5_000L) { vm.sharedCaptureReceipt.filterNotNull().first() }
        val state = withTimeout(5_000L) { vm.uiState.first { it.selectedTaskId == original.id } }
        assertEquals(WorkspaceMode.NOW, state.workspaceMode)
        assertEquals(NavigationDestination.FolderView(folder.id), state.selectedDestination)
        assertEquals("Shared note", taskRepository.getTaskById(receipt)?.description)

        vm.consumeShareReceipt(receipt, open = true)
        withTimeout(5_000L) {
            vm.uiState.first {
                it.workspaceMode == WorkspaceMode.VAULT && it.selectedDestination == NavigationDestination.Inbox &&
                    it.selectedTaskId == receipt
            }
        }
    }

    @Test
    fun `assigning the first installment deadline activates its reminder until explicitly disabled`() = runBlocking {
        val task = taskRepository.createTask("FY27 Q1", installmentReminderRule = "preset:10080:510")
        val vm = newViewModel()
        val date = LocalDate.now().plusMonths(2)
        val due = ZeroDateFormatter.startOfDayMillis(date)
        vm.updateTaskDueDate(task, due, true)
        val scheduled = withTimeout(5_000L) {
            taskRepository.observeTaskWithTags(task.id).filterNotNull().first { it.dueDate == due }
        }
        assertEquals(date.minusWeeks(1).atTime(8, 30).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(), scheduled.reminderAt)
        vm.updateTaskReminder(scheduled, null)
        withTimeout(5_000L) {
            taskRepository.observeTaskWithTags(task.id).filterNotNull().first { it.reminderDisabled && it.installmentReminderRule == null }
        }
        val later = ZeroDateFormatter.startOfDayMillis(date.plusDays(2))
        vm.updateTaskDueDate(task, later, false)
        assertEquals(null, withTimeout(5_000L) {
            taskRepository.observeTaskWithTags(task.id).filterNotNull().first { it.dueDate == later }
        }.reminderAt)
    }

    @Test
    fun `nextInstallment resyncs geofences when the inherited task has a place tag`() = runBlocking {
        val placeTag = tagRepository.createTag("Office")
        tagRepository.updateTagPlaceConfig(placeTag.id, isPlaceTag = true, triggerMode = PlaceTriggerMode.ENTER)
        val created = taskRepository.createTask("FY26 Q4", placeTriggerOverride = PlaceTriggerMode.EXIT)
        tagRepository.attachTagToTask(created.id, placeTag.id)
        val source = checkNotNull(taskRepository.getTaskById(created.id))
        val activeCounts = Channel<Int>(Channel.UNLIMITED)
        val geofenceController = object : GeofenceSyncController by NoOpGeofenceSyncController {
            override suspend fun syncAllGeofences(): Int {
                val count = database.tagDao().getActiveIncompleteTasksForTagTree(placeTag.id).size
                activeCounts.send(count)
                return count
            }
        }
        val vm = newViewModel(geofenceController = geofenceController)
        try {
            assertEquals(1, withTimeout(5_000L) { activeCounts.receive() })
            vm.nextInstallment(source, com.zero.todo.core.common.InstallmentRule(0, 1, 4))
            assertEquals(2, withTimeout(5_000L) { activeCounts.receive() })
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    @Test
    fun `editing a timed deadline preserves an explicitly disabled reminder`() = runBlocking {
        val today = LocalDate.now()
        val due = ZeroDateFormatter.startOfDayMillis(today.plusDays(1)) + 40_000L
        val task = taskRepository.createTask("Quiet task", dueDate = due, isAllDay = false, reminderAt = due)
        val vm = newViewModel()
        vm.updateTaskReminder(task, null)
        withTimeout(5_000L) {
            taskRepository.observeTaskWithTags(task.id).filterNotNull().first { it.reminderDisabled }
        }
        val nextDue = ZeroDateFormatter.startOfDayMillis(today.plusDays(2)) + 40_000L
        vm.updateTaskDueDate(task, nextDue, isAllDay = false)
        val updated = withTimeout(5_000L) {
            taskRepository.observeTaskWithTags(task.id).filterNotNull().first { it.dueDate == nextDue }
        }
        assertTrue(updated.reminderDisabled)
        assertEquals(null, updated.reminderAt)
    }

    @Test
    fun `updating due date on recurring task synchronizes recurrenceAnchor`() = runBlocking {
        val nov30 = ZeroDateFormatter.startOfDayMillis(LocalDate.of(2026, 11, 30))
        val dec31 = ZeroDateFormatter.startOfDayMillis(LocalDate.of(2026, 12, 31))
        val task = taskRepository.createTask(
            title = "Monthly anchor sync",
            dueDate = nov30,
            recurrenceRule = RecurrenceRule.PRESET_MONTHLY.toRruleString()
        )
        val vm = newViewModel()
        vm.updateTaskDueDate(task, dec31, isAllDay = true)
        val updated = withTimeout(5_000L) {
            taskRepository.observeTaskWithTags(task.id).filterNotNull().first { it.dueDate == dec31 }
        }
        assertEquals(dec31, updated.recurrenceAnchor)
    }

    @Test
    fun `triage skip advances only within the open session`() = runBlocking {
        val overdue = taskRepository.createTask(
            "Overdue task",
            dueDate = ZeroDateFormatter.startOfDayMillis(LocalDate.now().minusDays(1))
        )
        val unfiled = taskRepository.createTask("Inbox task")
        val vm = newViewModel()

        vm.openTriage()
        withTimeout(5_000L) {
            vm.uiState.first { it.triageSessionQueue.map(TaskItem::id) == listOf(overdue.id, unfiled.id) }
        }
        vm.triageSkip(overdue)
        val afterSkip = withTimeout(5_000L) {
            vm.uiState.first { it.triageSessionQueue.firstOrNull()?.id == unfiled.id }
        }
        assertEquals(2, afterSkip.triageQueue.size)
        assertEquals(overdue, taskRepository.getTaskById(overdue.id))

        vm.triageSkip(unfiled)
        val sessionDone = withTimeout(5_000L) {
            vm.uiState.first { it.isTriageOpen && it.triageSessionQueue.isEmpty() && it.triageQueue.size == 2 }
        }
        assertEquals(listOf(overdue.id, unfiled.id), sessionDone.triageQueue.map(TaskItem::id))
        assertEquals(unfiled, taskRepository.getTaskById(unfiled.id))

        vm.closeTriage()
        vm.openTriage()
        val reopened = withTimeout(5_000L) {
            vm.uiState.first { it.isTriageOpen && it.triageSessionQueue.firstOrNull()?.id == overdue.id }
        }
        assertEquals(listOf(overdue.id, unfiled.id), reopened.triageSessionQueue.map(TaskItem::id))
    }

    @Test
    fun `triage filing advances after success and leaves the overdue date intact`() = runBlocking {
        val target = folderRepository.createFolder("Target")
        val overdue = taskRepository.createTask(
            "Overdue task",
            dueDate = ZeroDateFormatter.startOfDayMillis(LocalDate.now().minusDays(1))
        )
        val unfiled = taskRepository.createTask("Inbox task")
        val vm = newViewModel()

        vm.openTriage()
        withTimeout(5_000L) {
            vm.uiState.first { it.triageSessionQueue.firstOrNull()?.id == overdue.id }
        }
        vm.triageMoveToFolder(overdue, "missing-folder")
        val failed = withTimeout(5_000L) { vm.uiState.first { it.triageFilingFailed } }
        assertEquals(overdue.id, failed.triageSessionQueue.first().id)
        assertFalse(failed.isTriageFiling)

        vm.triageMoveToFolder(overdue, target.id)
        val filed = withTimeout(5_000L) {
            vm.uiState.first { state ->
                state.triageSessionQueue.firstOrNull()?.id == unfiled.id &&
                    state.triageQueue.firstOrNull()?.folderId == target.id
            }
        }
        assertFalse(filed.triageFilingFailed)
        assertEquals(overdue.dueDate, filed.triageQueue.first().dueDate)

        vm.triageMoveToFolder(unfiled, target.id)
        val inboxFiled = withTimeout(5_000L) {
            vm.uiState.first { it.triageQueue.map(TaskItem::id) == listOf(overdue.id) }
        }
        assertTrue(inboxFiled.triageSessionQueue.isEmpty())

        vm.closeTriage()
        vm.openTriage()
        val reopened = withTimeout(5_000L) {
            vm.uiState.first { it.isTriageOpen && it.triageSessionQueue.isNotEmpty() }
        }
        assertEquals(listOf(overdue.id), reopened.triageSessionQueue.map(TaskItem::id))
    }

    @Test
    fun `ZERO 2_0 NOW runway skip, first-step flow momentum, day budget, triage, and global tag delete work end-to-end`() = runBlocking {
        val todayMillis = ZeroDateFormatter.startOfDayMillis(LocalDate.now())
        val t1 = taskRepository.createTask("Write Q4 review", priority = TaskPriority.URGENT, dueDate = todayMillis)
        val t2 = taskRepository.createTask("Reply client email", priority = TaskPriority.HIGH, dueDate = todayMillis)
        val unfiled = taskRepository.createTask("Random inbox thought")
        val tag = tagRepository.getOrCreateTag("DeepWork")
        tagRepository.attachTagToTask(t1.id, tag.id)

        val vm = newViewModel()
        val collectJob = launch(Dispatchers.Default) { vm.uiState.collect {} }

        // Default workspaceMode is NOW, runway contains today tasks ordered by priority
        val initial = withTimeout(5_000L) {
            vm.uiState.first {
                it.workspaceMode == WorkspaceMode.NOW &&
                    it.runwayQueue.size == 2 &&
                    it.triageQueue.any { item -> item.id == unfiled.id }
            }
        }
        assertEquals(t1.id, initial.runwayQueue.first().id)

        // Guilt-free skip moves t1 behind t2
        vm.skipTaskInRunway(t1)
        val afterSkip = withTimeout(5_000L) {
            vm.uiState.first { it.runwayQueue.firstOrNull()?.id == t2.id }
        }
        assertEquals(t2.id, afterSkip.runwayQueue.first().id)

        // ADHD Blind Draw / Shuffle moves a different queued task to the top spotlight
        vm.shuffleRunway()
        val afterShuffle = withTimeout(5_000L) {
            vm.uiState.first { it.runwayQueue.firstOrNull()?.id == t1.id }
        }
        assertEquals(t1.id, afterShuffle.runwayQueue.first().id)

        // Completing a runway task increments todayCompletedCount for Today Rhythm Dots
        vm.toggleTaskCompletion(t2)
        val afterComplete = withTimeout(5_000L) {
            vm.uiState.first { it.todayCompletedCount == 1 }
        }
        assertEquals(1, afterComplete.todayCompletedCount)
        val completedT2 = afterComplete.allActiveTasks.first { it.id == t2.id }
        vm.toggleTaskCompletion(completedT2)
        withTimeout(5_000L) {
            vm.uiState.first { it.todayCompletedCount == 0 && it.runwayQueue.size == 2 }
        }

        // Setting effort updates Day Budget scheduledTodayMinutes
        vm.updateTaskEffort(t1, 60)
        vm.updateTaskEffort(t2, 25)
        val budgeted = withTimeout(5_000L) {
            vm.uiState.first { it.scheduledTodayMinutes == 85 }
        }
        assertEquals(85, budgeted.scheduledTodayMinutes)

        // Setting First Step and completing it starts Forward Momentum Stopwatch focus
        vm.updateTaskFirstStep(t1, "Open doc and type title")
        val withStep = withTimeout(5_000L) {
            taskRepository.observeTaskWithTags(t1.id).filterNotNull().first { it.firstStep == "Open doc and type title" }
        }
        vm.completeFirstStepAndStartFlow(withStep)
        val inFlow = withTimeout(5_000L) {
            vm.uiState.first { it.focusState.isActive && it.focusState.mode == FocusMode.STOPWATCH }
        }
        assertEquals(t1.id, inFlow.focusState.task?.id)
        vm.exitFocus()

        vm.openTriage()
        vm.triageScheduleToday(unfiled)
        withTimeout(5_000L) {
            vm.uiState.first { it.triageQueue.none { item -> item.id == unfiled.id } }
        }
        val planned = taskRepository.getTaskById(unfiled.id)
        assertEquals(LocalDate.now().toString(), planned?.plannedDate)
        assertEquals(null, planned?.dueDate)

        // Global Tag rename & delete
        vm.renameTag(tag.id, "DeepFocus")
        withTimeout(5_000L) {
            vm.uiState.first { it.tagsWithCounts.any { tc -> tc.tag.id == tag.id && tc.tag.name == "DeepFocus" } }
        }
        vm.deleteTag(tag.id)
        withTimeout(5_000L) {
            vm.uiState.first { it.tagsWithCounts.none { tc -> tc.tag.id == tag.id } }
        }

        collectJob.cancel()
    }

    @Test
    fun `appLanguage hydrates initial uiState synchronously and resolves localized resources across all 4 locales`() = runBlocking {
        preferencesRepository.setAppLanguage(AppLanguage.ZH)
        val vm = newViewModel()
        // Initial frame before flow collection emits must already carry saved appLanguage
        assertEquals(AppLanguage.ZH, vm.uiState.value.appLanguage)

        val collectJob = launch(Dispatchers.Default) { vm.uiState.collect {} }
        val baseContext = ApplicationProvider.getApplicationContext<Context>()

        val expectedTitles = mapOf(
            AppLanguage.EN to "NOW · RUNWAY",
            AppLanguage.ZH to "NOW · 执行跑道",
            AppLanguage.JA to "NOW · ランウェイ",
            AppLanguage.KO to "NOW · 실행 런웨이"
        )

        expectedTitles.forEach { (lang, expected) ->
            vm.setAppLanguage(lang)
            withTimeout(5_000L) {
                vm.uiState.first { it.appLanguage == lang }
            }
            val locale = Locale.forLanguageTag(lang.languageTag!!)
            val config = Configuration(baseContext.resources.configuration).apply {
                setLocale(locale)
                setLocales(LocaleList(locale))
            }
            val localizedContext = baseContext.createConfigurationContext(config)
            assertEquals(expected, localizedContext.getString(R.string.now_header_title))
        }

        vm.setAppLanguage(AppLanguage.SYSTEM)
        withTimeout(5_000L) {
            vm.uiState.first { it.appLanguage == AppLanguage.SYSTEM }
        }
        collectJob.cancel()
    }

    @Test
    fun `Execution Theme Engine persists theme and preserves focus and draft state when switching MONOLITH and RUNWAY`() = runBlocking {
        val todayMillis = ZeroDateFormatter.startOfDayMillis(LocalDate.now())
        val first = taskRepository.createTask("First deep task", priority = TaskPriority.URGENT, dueDate = todayMillis)
        val second = taskRepository.createTask("Second quick task", priority = TaskPriority.HIGH, dueDate = todayMillis)

        val vm = newViewModel()
        val uiJob = launch(Dispatchers.Default) { vm.uiState.collect {} }
        val execJob = launch(Dispatchers.Default) { vm.executeUiState.collect {} }

        val initialExec = withTimeout(5_000L) {
            vm.executeUiState.first {
                it.executeTheme == ExecuteTheme.MONOLITH && it.runwayQueue.size == 2 && it.focusedTask?.id == first.id
            }
        }
        assertEquals(0, initialExec.focusedTaskIndex)

        // Focus next task, start 2-min starter, and keep a draft input
        vm.focusNextRunwayTask()
        vm.updateQuickInputText("keep this draft")
        vm.openFocusForTask(second, FocusMode.TWO_MIN_STARTER)
        val flowingMonolith = withTimeout(5_000L) {
            vm.executeUiState.first {
                it.focusedTask?.id == second.id &&
                    it.isInlineFlowActive &&
                    it.quickInputText == "keep this draft"
            }
        }
        assertEquals(1, flowingMonolith.focusedTaskIndex)

        // Switch Execution Theme -> RUNWAY: all shared states must stay completely intact
        vm.setExecuteTheme(ExecuteTheme.RUNWAY)
        val runwayState = withTimeout(5_000L) {
            vm.executeUiState.first { it.executeTheme == ExecuteTheme.RUNWAY }
        }
        assertEquals(second.id, runwayState.focusedTask?.id)
        assertTrue(runwayState.isInlineFlowActive)
        assertEquals("keep this draft", runwayState.quickInputText)
        assertEquals(ExecuteTheme.RUNWAY, preferencesRepository.preferences.value.executeTheme)

        vm.focusPreviousRunwayTask()
        withTimeout(5_000L) {
            vm.executeUiState.first { it.focusedTask?.id == first.id }
        }

        vm.exitFocus()
        execJob.cancel()
        uiJob.cancel()
    }

    @Test
    fun `LocalizedContextWrapper preserves Activity UiContext for WindowMetrics and resolves localized strings`() {
        val activity = org.robolectric.Robolectric.buildActivity(androidx.activity.ComponentActivity::class.java)
            .setup()
            .get()
        val resolvedStrings = mutableSetOf<String>()

        for (tag in listOf("en", "zh", "ja", "ko")) {
            val locale = java.util.Locale.forLanguageTag(tag)
            val config = Configuration(activity.resources.configuration).apply {
                setLocale(locale)
                setLocales(LocaleList(locale))
            }
            val localizedResources = activity.createConfigurationContext(config).resources
            val wrapped = LocalizedContextWrapper(activity, localizedResources)

            org.junit.Assert.assertSame(activity, wrapped.baseContext)
            val metrics = androidx.window.layout.WindowMetricsCalculator.getOrCreate()
                .computeCurrentWindowMetrics(wrapped)
            assertTrue(metrics.bounds.width() > 0)
            assertTrue(metrics.bounds.height() > 0)

            val label = wrapped.getString(R.string.now_header_title)
            assertTrue(label.isNotBlank())
            resolvedStrings.add(label)
        }

        assertTrue(resolvedStrings.size >= 3)
    }

    @Test
    fun `buildRunwayEntries omits limit line under capacity and inserts limit rail before overflowing task`() {
        val t1 = com.zero.todo.domain.model.TaskItem(id = "t1", title = "Task 1", estimatedMinutes = 15)
        val t2 = com.zero.todo.domain.model.TaskItem(id = "t2", title = "Task 2", estimatedMinutes = 15)

        val underEntries = com.zero.todo.feature.execute.buildRunwayEntries(
            queue = listOf(t1, t2),
            dailyCapacityMinutes = 240
        )
        assertEquals(3, underEntries.size)
        val underFirst = underEntries[0] as com.zero.todo.feature.execute.RunwayListEntry.TaskBlock
        val underSecond = underEntries[1] as com.zero.todo.feature.execute.RunwayListEntry.TaskBlock
        val summary = underEntries[2] as com.zero.todo.feature.execute.RunwayListEntry.CapacityFooterSummary
        assertEquals(0, underFirst.slot.startMinutes)
        assertEquals(15, underSecond.slot.startMinutes)
        assertTrue(!underFirst.slot.isOverCapacity)
        assertTrue(!underSecond.slot.isOverCapacity)
        assertEquals(30, summary.allocatedMinutes)
        assertEquals(240, summary.capacityMinutes)
        assertTrue(underEntries.none { it is com.zero.todo.feature.execute.RunwayListEntry.CapacityLimitLine })

        val big1 = com.zero.todo.domain.model.TaskItem(id = "b1", title = "Deep 1", estimatedMinutes = 120)
        val big2 = com.zero.todo.domain.model.TaskItem(id = "b2", title = "Deep 2", estimatedMinutes = 120)
        val big3 = com.zero.todo.domain.model.TaskItem(id = "b3", title = "Overflow", estimatedMinutes = 60)

        val overEntries = com.zero.todo.feature.execute.buildRunwayEntries(
            queue = listOf(big1, big2, big3),
            dailyCapacityMinutes = 240
        )
        assertEquals(4, overEntries.size)
        val b1 = overEntries[0] as com.zero.todo.feature.execute.RunwayListEntry.TaskBlock
        val b2 = overEntries[1] as com.zero.todo.feature.execute.RunwayListEntry.TaskBlock
        val limit = overEntries[2] as com.zero.todo.feature.execute.RunwayListEntry.CapacityLimitLine
        val b3 = overEntries[3] as com.zero.todo.feature.execute.RunwayListEntry.TaskBlock
        assertTrue(!b1.slot.isOverCapacity)
        assertTrue(!b2.slot.isOverCapacity)
        assertEquals(240, limit.limitMinutes)
        assertTrue(b3.slot.isOverCapacity)
    }

    @Test
    fun `structural folder tag task and batch moves undo in LIFO stack after banner dismissal`() = runBlocking {
        val folderA = folderRepository.createFolder("Folder A")
        val folderB = folderRepository.createFolder("Folder B")
        val tag1 = tagRepository.createTag("Tag 1")
        val tag2 = tagRepository.createTag("Tag 2")
        val rootTask = taskRepository.createTask("Project Root", folderId = folderA.id)
        val subTask = taskRepository.createTask("Child Task", folderId = folderA.id, parentTaskId = rootTask.id)
        val soloTask = taskRepository.createTask("Solo Task", folderId = folderA.id)
        tagRepository.attachTagToTask(rootTask.id, tag1.id)

        val vm = newViewModel()
        val collectJob = launch(Dispatchers.Default) { vm.uiState.collect {} }

        // 1. Move folderB under folderA -> undo banner appears
        vm.placeFolder(folderB.id, parentId = folderA.id, precedingId = null, followingId = null)
        val folderBanner = withTimeout(5_000L) {
            vm.uiState.first { it.undoBanner?.undoType == UndoType.RESTORE_FOLDER_PLACEMENT }.undoBanner!!
        }
        assertEquals(folderA.id, folderRepository.getFolderById(folderB.id)?.parentId)

        // 2. Move tag2 under tag1
        vm.placeTag(tag2.id, parentId = tag1.id, precedingId = null, followingId = null)
        withTimeout(5_000L) {
            vm.uiState.first { it.undoBanner?.undoType == UndoType.RESTORE_TAG_PLACEMENT }
        }
        assertEquals(tag1.id, database.tagDao().getActiveTagsSnapshot().first { it.id == tag2.id }.parentId)

        // 3. Move soloTask to folderB
        vm.moveTaskToFolder(soloTask.id, folderB.id)
        withTimeout(5_000L) {
            vm.uiState.first { it.undoBanner?.taskId == soloTask.id && it.undoBanner?.undoType == UndoType.RESTORE_TASK_PLACEMENT }
        }
        assertEquals(folderB.id, taskRepository.getTaskById(soloTask.id)?.folderId)

        // 4. Batch tag rootTask & soloTask with tag1 (rootTask already had tag1)
        vm.tagVaultTasks(listOf(rootTask.id, soloTask.id), tag1.id)
        withTimeout(5_000L) {
            vm.uiState.first { it.undoBanner?.undoType == UndoType.RESTORE_BATCH_TAGGED }
        }
        assertTrue(taskRepository.getTaskById(soloTask.id)?.tags?.any { it.id == tag1.id } == true)

        // 5. Batch move rootTask & soloTask to folderB
        vm.moveVaultTasks(listOf(rootTask.id, soloTask.id), folderB.id)
        withTimeout(5_000L) {
            vm.uiState.first { it.undoBanner?.undoType == UndoType.RESTORE_BATCH_MOVED }
        }
        assertEquals(folderB.id, taskRepository.getTaskById(rootTask.id)?.folderId)
        assertEquals(folderB.id, taskRepository.getTaskById(subTask.id)?.folderId)

        // 6. Batch reschedule soloTask
        val targetDate = LocalDate.now().plusDays(4)
        vm.rescheduleVaultTasks(listOf(soloTask.id), targetDate)
        val lastBanner = withTimeout(5_000L) {
            vm.uiState.first { it.undoBanner?.undoType == UndoType.RESTORE_BATCH_RESCHEDULED }.undoBanner!!
        }
        assertEquals(ZeroDateFormatter.startOfDayMillis(targetDate), taskRepository.getTaskById(soloTask.id)?.dueDate)

        // Dismiss banner timeout (must NOT clear multi-step undo stack)
        vm.dismissUndoBanner(lastBanner.id)
        withTimeout(5_000L) { vm.uiState.first { it.undoBanner == null } }

        // Undo 6: batch reschedule
        assertTrue(vm.undoLastAction())
        withTimeout(5_000L) {
            while (taskRepository.getTaskById(soloTask.id)?.dueDate != null) kotlinx.coroutines.delay(20)
        }

        // Undo 5: batch move
        assertTrue(vm.undoLastAction())
        withTimeout(5_000L) {
            while (taskRepository.getTaskById(rootTask.id)?.folderId != folderA.id) kotlinx.coroutines.delay(20)
        }
        assertEquals(folderA.id, taskRepository.getTaskById(subTask.id)?.folderId)

        // Undo 4: batch tag (removes from soloTask, preserves pre-existing tag1 on rootTask)
        assertTrue(vm.undoLastAction())
        withTimeout(5_000L) {
            while (taskRepository.getTaskById(soloTask.id)?.tags?.any { it.id == tag1.id } == true) kotlinx.coroutines.delay(20)
        }
        assertTrue(taskRepository.getTaskById(rootTask.id)?.tags?.any { it.id == tag1.id } == true)

        // Undo 3: single task folder move
        assertTrue(vm.undoLastAction())
        withTimeout(5_000L) {
            while (taskRepository.getTaskById(soloTask.id)?.folderId != folderA.id) kotlinx.coroutines.delay(20)
        }

        // Undo 2: tag placement
        assertTrue(vm.undoLastAction())
        withTimeout(5_000L) {
            while (database.tagDao().getActiveTagsSnapshot().first { it.id == tag2.id }.parentId != null) kotlinx.coroutines.delay(20)
        }

        // Undo 1: folder placement
        assertTrue(vm.undoLastAction())
        withTimeout(5_000L) {
            while (folderRepository.getFolderById(folderB.id)?.parentId != null) kotlinx.coroutines.delay(20)
        }

        // Stack is now empty; double-undo on old banner is a safe no-op
        assertFalse(vm.undoLastAction())
        vm.performUndo(folderBanner)
        assertEquals(null, folderRepository.getFolderById(folderB.id)?.parentId)

        // Clearing account switch wipes remaining undo stack
        vm.moveTaskToFolder(soloTask.id, folderB.id)
        withTimeout(5_000L) { vm.uiState.first { it.undoBanner != null } }
        vm.prepareAccountSwitch()
        assertFalse(vm.undoLastAction())

        collectJob.cancel()
    }

    @Test
    fun `folder and tag placement undo ignores conflicted external modifications`() = runBlocking {
        val folderA = folderRepository.createFolder("A")
        val folderB = folderRepository.createFolder("B")
        val change = requireNotNull(
            folderRepository.reorderFolderBetweenWithUndo(folderB.id, folderA.id, null, null)
        )
        // Simulate newer external sync modification moving folderB back to root or renaming/reordering it
        folderRepository.reorderFolderBetween(folderB.id, null, null, folderA.id)
        val currentOrder = folderRepository.getFolderById(folderB.id)?.sortOrder
        assertFalse(folderRepository.undoFolderPlacement(change))
        assertEquals(currentOrder, folderRepository.getFolderById(folderB.id)?.sortOrder)
    }
}
