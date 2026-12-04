package com.zero.todo.feature.main

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.zero.todo.feature.folder.NavigationDestination
import android.os.Looper
import android.os.SystemClock
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.Role
import com.zero.todo.feature.calendar.CalendarViewMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.window.core.layout.WindowWidthSizeClass
import com.zero.todo.R
import com.zero.todo.core.designsystem.ZeroTheme
import com.zero.todo.domain.model.TaskPriority
import com.zero.todo.domain.model.TaskItem
import com.zero.todo.domain.model.WorkspaceMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-w400dp-h950dp-mdpi")
class VaultDrawerBackTest {
    private val frameClock = BroadcastFrameClock()

    @Test
    fun `compact drawer consumes back while opening and after it opens`() =
        withVault(WindowWidthSizeClass.COMPACT) { view, back, events ->
            view.openDrawer()
            advanceFrames(4)
            assertFalse(view.isDrawerOpen())
            back()
            advanceFrames()
            assertFalse(view.isDrawerOpen())
            assertEquals(0, events.fallbackBacks)

            view.openDrawer()
            advanceFrames()
            assertTrue(view.isDrawerOpen())
            back()
            advanceFrames()
            assertFalse(view.isDrawerOpen())
            assertEquals(0, events.fallbackBacks)

            back()
            assertEquals(1, events.fallbackBacks)
        }

    @Test
    @Config(qualifiers = "en-w720dp-h950dp-mdpi")
    fun `medium drawer closes before backing out of the selected task`() =
        withVault(WindowWidthSizeClass.MEDIUM, TaskItem(id = "task", title = "Task")) { view, back, events ->
            view.openDrawer()
            advanceFrames()
            assertTrue(view.isDrawerOpen())

            back()
            advanceFrames()
            assertFalse(view.isDrawerOpen())
            assertEquals("task", events.state.value.selectedTaskId)
            assertEquals(0, events.fallbackBacks)

            back()
            assertEquals(null, events.state.value.selectedTaskId)
            assertEquals(0, events.fallbackBacks)
        }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "ja-w320dp-h720dp-mdpi")
    fun `folder title fits beside tools on cover screen at large font scale`() =
        withVault(WindowWidthSizeClass.COMPACT, width = 320, height = 720, fontScale = 1.6f) { view, _, _ ->
            val title = view.boundsFor("新店舗")
            assertTrue("Large Japanese title bounds: $title", title.width >= 70f)
            assertTrue(title.right < 220f)
        }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "ja-w700dp-h840dp-mdpi")
    fun `folded out list has a readable title and existing checklist item appears on first screen`() {
        val task = TaskItem(id = "task", title = "物件情報整理", description = "- [ ] 資料を確認")
        withVault(WindowWidthSizeClass.MEDIUM, task, width = 700, height = 840) { view, _, _ ->
            val title = view.boundsFor("新店舗")
            assertTrue("Japanese folder title bounds: $title", title.width >= 48f)
            val item = view.boundsFor("資料を確認")
            assertTrue("Checklist bounds: $item", item.left >= 350f && item.height > 0 && item.bottom < 750f)
        }
    }

    @Test
    fun `empty task exposes its content editors and task settings on opening`() {
        val task = TaskItem(id = "empty", title = "New task")
        withVault(WindowWidthSizeClass.COMPACT, task) { view, _, _ ->
            val labels = (view.getChildAt(0) as ViewRootForTest).semanticsOwner
                .getAllSemanticsNodes(mergingEnabled = false)
                .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
                .map { it.text }
            for (id in listOf(R.string.now_first_step_label, R.string.detail_subtasks, R.string.detail_checklist_title,
                R.string.detail_markdown_notes, R.string.detail_priority, R.string.detail_estimate, R.string.detail_recurrence)) {
                val expected = view.context.getString(id)
                assertTrue("Missing detail field: $expected", expected in labels)
            }
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "ja-w720dp-h800dp-mdpi")
    fun `long task title keeps priority and dates accessible above its notes`() {
        val today = java.time.LocalDate.now()
        val task = TaskItem(
            id = "store-docs",
            title = "清水店の開店資料を整理する",
            folderId = "store",
            description = "内見の前に物件資料を確認する。\n- [ ] 図面を確認\n- [ ] 見積書を照合",
            firstStep = "物件の図面を開く",
            priority = TaskPriority.HIGH,
            plannedDate = today.toString(),
            dueDate = today.plusDays(3).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(),
            isAllDay = true,
            estimatedMinutes = 25
        )
        withVault(WindowWidthSizeClass.MEDIUM, task, width = 720, height = 800) { view, _, _ ->
            val nodes = view.semanticsNodes()
            val title = nodes.single { it.config.getOrNull(SemanticsProperties.EditableText)?.text == task.title }.boundsInRoot
            val priority = nodes.single { node ->
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any {
                    it.contains(view.context.getString(R.string.priority_label_high))
                } == true
            }.boundsInRoot
            assertTrue("Title $title / priority $priority", title.right <= priority.left && title.bottom > priority.top)
            assertTrue(priority.width >= 44f && priority.height >= 44f)
            val notes = view.boundsFor(view.context.getString(R.string.detail_markdown_notes))
            for (label in listOf(R.string.plan_task_title, R.string.deadline, R.string.detail_estimate)) {
                val field = view.boundsFor(view.context.getString(label))
                assertTrue("Schedule $field / notes $notes", field.top >= title.bottom && field.bottom <= notes.top)
            }
            val timingCells = listOf(R.string.plan_task_title, R.string.deadline, R.string.detail_estimate).map { id ->
                val label = view.context.getString(id)
                nodes.single { node -> node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true }.boundsInRoot
            }
            for ((previous, next) in timingCells.zipWithNext()) {
                assertEquals(previous.right, next.left, 1f)
                assertEquals(previous.width, next.width, 1f)
                assertEquals(previous.top, next.top, 1f)
                assertEquals(previous.bottom, next.bottom, 1f)
            }
            assertEquals(title.left, timingCells.first().left, 1f)
            assertEquals(priority.right, timingCells.last().right, 1f)
            val firstStep = view.boundsFor(view.context.getString(R.string.now_first_step_label))
            assertTrue(firstStep.top >= notes.bottom)
            assertEquals(notes.left, firstStep.left, 1f)
            System.getenv("ZERO_DETAIL_PREVIEW_PNG")?.let { path ->
                val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
                view.draw(android.graphics.Canvas(bitmap))
                val pane = android.graphics.Bitmap.createBitmap(bitmap, view.width / 2, 0, view.width / 2, view.height)
                java.io.File(path).outputStream().use { pane.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "en-w320dp-h720dp-mdpi")
    fun `narrow weekly calendar keeps date navigation and all three modes reachable at large type`() {
        withVault(WindowWidthSizeClass.COMPACT, width = 320, height = 720, fontScale = 1.6f,
            initialState = { it.copy(selectedDestination = NavigationDestination.Calendar,
                calendarSelectedDate = it.currentDate.plusWeeks(1), calendarViewMode = CalendarViewMode.WEEK) }
        ) { view, _, _ ->
            val nodes = view.semanticsNodes()
            val tabs = nodes.filter { it.config.getOrNull(SemanticsProperties.Role) == Role.Tab }
                .sortedBy { it.boundsInRoot.left }
            assertEquals(3, tabs.size)
            val next = nodes.single { it.config.getOrNull(SemanticsProperties.ContentDescription)
                ?.contains(view.context.getString(R.string.cd_next_period)) == true }.boundsInRoot
            val today = nodes.single { it.boundsInRoot.left >= 0f && it.boundsInRoot.width > 0f &&
                it.boundsInRoot.top in next.bottom..(tabs.first().boundsInRoot.bottom) &&
                it.config.getOrNull(SemanticsActions.OnClick) != null &&
                it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == view.context.getString(R.string.cal_today_short) } == true
            }.boundsInRoot
            for (tab in tabs.map { it.boundsInRoot }) {
                assertTrue(tab.height >= 44f && tab.width >= 44f)
                assertTrue(tab.top >= next.bottom && tab.right <= today.left)
                assertEquals(tabs.first().boundsInRoot.height, tab.height, 1f)
            }
            assertEquals(16f, tabs.first().boundsInRoot.left, 1f)
            assertTrue(today.right <= 305f)
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "ja-w700dp-h840dp-mdpi")
    fun `foldable tree and list toolbar actions share their top and bottom edges`() {
        withVault(WindowWidthSizeClass.MEDIUM, width = 700, height = 840) { view, _, _ ->
            val labels = listOf(R.string.cd_toggle_theme, R.string.cd_open_settings, R.string.cd_search_tasks, R.string.more_options)
            val buttons = labels.map { id ->
                val label = view.context.getString(id)
                view.semanticsNodes().single { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true &&
                    it.config.getOrNull(SemanticsActions.OnClick) != null && it.boundsInRoot.top < 60f &&
                    it.boundsInRoot.left >= 0f && it.boundsInRoot.width > 0f }.boundsInRoot
            }
            for (button in buttons) {
                assertEquals(44f, button.height, 1f)
                assertEquals(buttons.first().top, button.top, 1f)
                assertEquals(buttons.first().bottom, button.bottom, 1f)
            }
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "ja-w700dp-h840dp-mdpi")
    fun `foldable quick capture keeps the editor and each shortcut visible with the keyboard open`() {
        val task = TaskItem(id = "today", title = "資料を送る")
        withVault(WindowWidthSizeClass.MEDIUM, task, width = 700, height = 460, fontScale = 1.3f,
            initialState = { it.copy(selectedDestination = NavigationDestination.Today,
                tasks = listOf(task), quickInputPlanDate = it.currentDate) }
        ) { view, _, _ ->
            fun voiceButton() = view.semanticsNodes().single {
                it.boundsInRoot.width > 0f && it.boundsInRoot.left in 0f..350f &&
                    it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(
                        view.context.getString(R.string.cd_voice_capture)) == true
            }.boundsInRoot
            fun editor() = view.semanticsNodes().single {
                val rect = it.boundsInRoot
                it.config.getOrNull(SemanticsActions.SetText) != null && rect.width > 0f &&
                    rect.left >= 0f && rect.right <= 350f
            }
            assertTrue(editor().config[SemanticsActions.RequestFocus].action?.invoke() == true)
            repeat(3) {
                advanceFrames(18)
                view.requestLayout()
                view.measure(View.MeasureSpec.makeMeasureSpec(700, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(460, View.MeasureSpec.EXACTLY))
                view.layout(0, 0, 700, 460)
            }
            val nodes = view.semanticsNodes()
            val field = editor().boundsInRoot
            val voice = voiceButton()
            assertTrue("Editor $field / voice $voice", field.width > 44f && field.right <= voice.left && field.height >= 44f)
            val labels = listOf(view.context.getString(R.string.quick_today), view.context.getString(R.string.quick_tomorrow),
                view.context.getString(R.string.detail_pick_calendar), "!1", "/", view.context.getString(R.string.quick_continuous_short))
            System.getenv("ZERO_QUICK_PREVIEW_PNG")?.let { path ->
                val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
                view.draw(android.graphics.Canvas(bitmap))
                java.io.File(path).outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            }
            val buttons = labels.map { label ->
                val matching = nodes.filter { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true ||
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true }
                checkNotNull(matching.singleOrNull { it.config.getOrNull(SemanticsActions.OnClick) != null &&
                    it.boundsInRoot.left in 0f..350f && it.boundsInRoot.top >= voice.bottom }) {
                    "$label below $voice: " + matching.joinToString { "${it.boundsInRoot} ${it.positionInRoot} ${it.size}" }
                }
            }
            assertEquals(true, buttons.first().config.getOrNull(SemanticsProperties.Selected))
            for ((index, button) in buttons.withIndex()) {
                val rect = button.boundsInRoot
                assertTrue("Clipped shortcut ${labels[index]} $rect", rect.width >= 44f && rect.height >= 44f &&
                    rect.left >= 16f && rect.right <= 334f && rect.top >= voice.bottom + 4f && rect.bottom <= 460f)
                assertTrue(buttons.take(index).none { it.boundsInRoot.overlaps(rect) })
            }
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "en-w340dp-h720dp-mdpi")
    fun `en quick shortcuts fill the outer and wide panes`() = checkQuickShortcutWidths()

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "zh-w340dp-h720dp-mdpi")
    fun `zh quick shortcuts fill the outer and wide panes`() = checkQuickShortcutWidths()

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "ja-w340dp-h720dp-mdpi")
    fun `ja quick shortcuts fill the outer and wide panes`() = checkQuickShortcutWidths()

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "ko-w340dp-h720dp-mdpi")
    fun `ko quick shortcuts fill the outer and wide panes`() = checkQuickShortcutWidths()

    private fun checkQuickShortcutWidths() {
        for ((width, fontScale) in listOf(320 to 1f, 340 to 1f, 500 to 1f, 280 to 1.6f)) {
            withVault(WindowWidthSizeClass.COMPACT, width = width, height = 720, fontScale = fontScale,
                initialState = { it.copy(selectedDestination = NavigationDestination.Today) }
            ) { view, _, _ ->
                val editor = view.semanticsNodes().single { it.config.getOrNull(SemanticsActions.SetText) != null &&
                    it.boundsInRoot.width > 0f }
                assertTrue(editor.config[SemanticsActions.RequestFocus].action?.invoke() == true)
                repeat(3) {
                    advanceFrames(18)
                    view.requestLayout()
                    view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(460, View.MeasureSpec.EXACTLY))
                    view.layout(0, 0, width, 460)
                }
                val labels = listOf(R.string.quick_today, R.string.quick_tomorrow, R.string.detail_pick_calendar,
                    R.string.quick_continuous_short, R.string.quick_folder_token, R.string.quick_priority_token)
                    .map(view.context::getString)
                val nodes = view.semanticsNodes()
                val fieldBottom = nodes.single { it.config.getOrNull(SemanticsActions.SetText) != null &&
                    it.boundsInRoot.width > 0f }.boundsInRoot.bottom
                val buttons = labels.map { label ->
                    checkNotNull(nodes.singleOrNull { node ->
                        node.boundsInRoot.top >= fieldBottom && node.boundsInRoot.left >= 0f && node.boundsInRoot.width > 0f &&
                            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                            (node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true ||
                                node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true)
                    }) { "Missing shortcut $label in a ${width}dp pane at font scale $fontScale" }
                }
                val rows = buttons.groupBy { it.boundsInRoot.top }
                if (width >= 320) assertEquals(1, rows.size) else assertTrue(rows.size > 1)
                rows.values.forEach { row ->
                    val rects = row.map { it.boundsInRoot }.sortedBy { it.left }
                    assertEquals(16f, rects.first().left, 1f)
                    assertEquals(width - 16f, rects.last().right, 1f)
                    assertTrue(rects.all { it.width >= 44f && it.height >= 44f })
                    assertTrue(rects.zipWithNext().all { (left, right) -> left.right < right.left })
                }
            }
        }
    }

    private fun ComposeView.boundsFor(label: String) = (getChildAt(0) as ViewRootForTest)
        .semanticsOwner.getAllSemanticsNodes(mergingEnabled = false)
        .first { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true }
        .boundsInRoot

    private fun withVault(
        widthClass: WindowWidthSizeClass,
        selectedTask: TaskItem? = null,
        width: Int = if (widthClass == WindowWidthSizeClass.COMPACT) 400 else 720,
        height: Int = 950,
        fontScale: Float = 1f,
        initialState: (MainUiState) -> MainUiState = { it },
        check: (ComposeView, () -> Unit, VaultEvents) -> Unit
    ) {
        ShadowChoreographer.setPaused(true)
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val uiContext = Dispatchers.Main.immediate + frameClock
        val recomposer = Recomposer(uiContext)
        val recomposition = CoroutineScope(uiContext).launch { recomposer.runRecomposeAndApplyChanges() }
        try {
            val activity = controller.get()
            val events = VaultEvents(selectedTask)
            events.state.value = initialState(events.state.value)
            activity.onBackPressedDispatcher.addCallback(activity, object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() { events.fallbackBacks++ }
            })
            val view = ComposeView(activity).apply {
                setParentCompositionContext(recomposer)
                setContent {
                    CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                        ZeroTheme(hapticsEnabled = false) {
                            ZeroAdaptiveShell(
                                uiState = events.state.value,
                                callbacks = ZeroShellCallbacks(onSelectTask = { id ->
                                    events.state.value = events.state.value.copy(
                                        selectedTaskId = id,
                                        selectedTask = selectedTask?.takeIf { it.id == id }
                                    )
                                }),
                                windowWidthSizeClass = widthClass
                            )
                        }
                    }
                }
            }
            activity.setContentView(view)
            repeat(3) {
                view.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
                )
                view.layout(0, 0, width, height)
                advanceFrames(18)
            }
            check(view, activity.onBackPressedDispatcher::onBackPressed, events)
        } finally {
            controller.pause().stop().destroy()
            recomposition.cancel()
            recomposer.cancel()
            ShadowChoreographer.setPaused(false)
        }
    }

    private fun ComposeView.openDrawer() {
        val description = context.getString(R.string.cd_open_drawer)
        val button = semanticsNodes().first { node ->
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(description) == true
        }
        assertTrue(button.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true)
    }

    private fun ComposeView.isDrawerOpen(): Boolean = semanticsNodes().any {
        it.config.getOrNull(SemanticsActions.Dismiss) != null
    }

    private fun ComposeView.semanticsNodes() = (getChildAt(0) as ViewRootForTest)
        .semanticsOwner.getAllSemanticsNodes(mergingEnabled = true)

    private fun advanceFrames(frames: Int = 50) {
        val looper = shadowOf(Looper.getMainLooper())
        repeat(frames) {
            looper.idleFor(Duration.ofMillis(16))
            frameClock.sendFrame(SystemClock.uptimeMillis() * 1_000_000)
            looper.idle()
        }
    }

    private class VaultEvents(task: TaskItem?) {
        val state = mutableStateOf(MainUiState(
            workspaceMode = WorkspaceMode.VAULT,
            selectedDestination = NavigationDestination.FolderView("store"),
            folderNameById = mapOf("store" to "新店舗"),
            selectedTaskId = task?.id,
            selectedTask = task
        ))
        var fallbackBacks = 0
    }
}
