package com.zero.todo.feature.taskdetail

import android.os.Looper
import android.os.SystemClock
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsOwner
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.zero.todo.core.common.InstallmentRule
import com.zero.todo.core.common.InstallmentTitle
import com.zero.todo.R
import com.zero.todo.core.common.ZeroDateFormatter
import com.zero.todo.core.designsystem.ZeroAccent
import com.zero.todo.core.designsystem.ZeroTheme
import com.zero.todo.domain.model.TaskItem
import com.zero.todo.feature.tasklist.LocalSharedTaskIds
import com.zero.todo.feature.tasklist.TaskCardTitleWithProjectMonth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ja-w320dp-h780dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TaskPlanRowTest {
    @Test
    @Config(qualifiers = "ja-w250dp-h780dp-mdpi")
    fun `weekly reminder choices wrap on a narrow Japanese panel and schedule the displayed date`() {
        val zone = java.time.ZoneId.of("Asia/Tokyo")
        val date = LocalDate.of(2027, 2, 1)
        val task = TaskItem(id = "tax", title = "住民税", dueDate = date.atStartOfDay(zone).toInstant().toEpochMilli())
        var picked: Long? = null
        withRow(250, 1.5f, false, content = { TaskDeadlineReminder(task, 540, zone) { picked = it } }) { activity, owner ->
            val buttons = owner.getAllSemanticsNodes(mergingEnabled = true)
                .filter { it.config.getOrNull(SemanticsActions.OnClick) != null }
            buttons.forEach {
                val bounds = it.boundsInRoot
                assertTrue("Reminder bounds at 250dp: $bounds", bounds.left >= 0 && bounds.right <= 250 &&
                    bounds.height >= 44 && bounds.width >= 44)
            }
            assertTrue(buttons.map { it.boundsInRoot.top }.distinct().size > 1)
            for ((days, label) in listOf(7L to R.string.reminder_7d_before, 14L to R.string.reminder_14d_before)) {
                val chip = buttons.single { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == activity.getString(label) } == true }
                chip.config[SemanticsActions.OnClick].action!!.invoke()
                assertEquals(date.minusDays(days).atTime(9, 0).atZone(zone).toInstant().toEpochMilli(), picked)
            }
        }
    }

    @Test
    fun `undated task with pending installment reminder allows turning off or changing preset`() {
        val zone = java.time.ZoneId.of("Asia/Tokyo")
        val task = TaskItem(id = "tax-next", title = "FY27 Q1", installmentReminderRule = "preset:10080:510")
        var pickedReminder: Long? = 123L
        var updatedRule: String? = null
        withRow(280, 1.2f, false, content = {
            TaskDeadlineReminder(
                task = task,
                defaultAllDayReminderMinutes = 540,
                zoneId = zone,
                onSetPendingReminderRule = { updatedRule = it }
            ) { pickedReminder = it }
        }) { activity, owner ->
            val buttons = owner.getAllSemanticsNodes(mergingEnabled = true)
                .filter { it.config.getOrNull(SemanticsActions.OnClick) != null }
            buttons.forEach {
                val bounds = it.boundsInRoot
                assertTrue("Pending reminder bounds: $bounds", bounds.height >= 44 && bounds.width >= 44)
            }
            val offChip = buttons.single {
                it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == activity.getString(R.string.reminder_off) } == true
            }
            offChip.config[SemanticsActions.OnClick].action!!.invoke()
            assertEquals(null, pickedReminder)
            val twoWeeksChip = buttons.single {
                it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == activity.getString(R.string.reminder_14d_before) } == true
            }
            twoWeeksChip.config[SemanticsActions.OnClick].action!!.invoke()
            assertEquals("preset:20160:540", updatedRule)
        }
    }

    @Test
    fun `installment menu remembers the annual count within the same account and series`() {
        val task = TaskItem(id = "term", parentTaskId = "tax", title = "令和8年度第４期")
        val title = InstallmentTitle(task.title)
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        InstallmentPreferences(context, "first", task).save(title, InstallmentRule(0, 1, 4))
        assertTrue(InstallmentPreferences(context, "other", task).read().isEmpty())
        assertTrue(InstallmentPreferences(context, "first", task.copy(parentTaskId = "other")).read().isEmpty())
        withRow(320, 1f, false, content = { InstallmentMenuLabel(task, title, "first") }) { activity, owner ->
            val texts = owner.getAllSemanticsNodes(mergingEnabled = true)
                .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
            assertEquals(activity.getString(R.string.installment_menu_preview, "令和9年度第１期"), texts.single().text)
        }
    }

    @Test
    fun `Japanese detail shows an unset plan as a single compact action`() {
        checkRow(320, 1f, false, null, null) { getString(R.string.plan_unset) }
    }

    @Test
    fun `Japanese detail displays the saved date and start time`() {
        val date = LocalDate.now().withMonth(11).withDayOfMonth(29)
        checkRow(320, 1f, false, date, 18 * 60 + 45) {
            val locale = resources.configuration.locales[0]
            val displayDate = ZeroDateFormatter.formatMonthDayWeekday(date, locale)
            val displayTime = LocalTime.of(18, 45).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))
            getString(R.string.plan_date_and_time, displayDate, displayTime)
        }
    }

    @Test
    @Config(qualifiers = "en-rUS-w240dp-h780dp-mdpi")
    fun `narrow dark detail gives a full scheduled date room at large font scale`() {
        val date = LocalDate.now().plusYears(1).withMonth(11).withDayOfMonth(29)
        checkRow(240, 1.8f, true, date, 18 * 60 + 45) {
            val locale = resources.configuration.locales[0]
            val displayDate = date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
            val displayTime = LocalTime.of(18, 45).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))
            getString(R.string.plan_date_and_time, displayDate, displayTime)
        }
    }

    @Test
    fun `project month stays to the right of the title when space permits`() {
        checkProjectMonth(width = 320, fontScale = 1f, belowTitle = false)
    }

    @Test
    @Config(qualifiers = "ja-w240dp-h780dp-mdpi")
    fun `large project title keeps space in the narrow detail column`() {
        checkProjectMonth(width = 240, fontScale = 1.8f, belowTitle = true)
    }

    @Test
    @Config(qualifiers = "ja-w240dp-h780dp-mdpi")
    fun `a long note link fits and opens from a narrow editor shortcut`() {
        val url = "https://example.org/events/maizuru-flea-market-2027-01-10/"
        var opened: String? = null
        withRow(240, 1.8f, darkTheme = true, content = {
            MarkdownNoteLinkRows(markdownNoteLinks(url)) { opened = it }
        }) { _, semantics ->
            val link = semantics.getAllSemanticsNodes(mergingEnabled = true).single {
                it.config.getOrNull(SemanticsProperties.Role) == Role.Button
            }
            assertEquals(url, link.config.getOrNull(SemanticsProperties.Text)?.single()?.text)
            assertTrue(link.boundsInRoot.right <= 240f)
            assertTrue(link.boundsInRoot.height >= 44f)
            assertTrue(link.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true)
            assertEquals(url, opened)
        }
    }

    @Test
    fun `task checklist responds to touch targets while notes are being edited`() {
        val original = "仕入先の情報\n- [ ] 牛すじ *2.5kg"
        var saved = original
        withRow(320, 1f, darkTheme = false, content = {
            TaskChecklistSection(
                taskId = "task",
                items = markdownChecklistItems(original),
                onAdd = { saved = appendChecklistRows(saved, it) },
                onToggle = { saved = toggleMarkdownChecklistItem(saved, it) },
                onRename = { _, _ -> },
                onRemove = {},
                onOpenLink = {}
            )
        }) { _, semantics ->
            val nodes = semantics.getAllSemanticsNodes(mergingEnabled = true)
            val checkbox = nodes.single { it.config.getOrNull(SemanticsProperties.Role) == Role.Checkbox }
            assertTrue(checkbox.boundsInRoot.width >= 48f && checkbox.boundsInRoot.height >= 48f)
            assertEquals(ToggleableState.Off, checkbox.config.getOrNull(SemanticsProperties.ToggleableState))
            assertTrue(checkbox.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true)
            val amount = nodes.single { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "2.5 kg" } == true
            }
            assertTrue(amount.config.getOrNull(SemanticsActions.OnClick) != null)
            assertTrue(amount.boundsInRoot.width >= 44f && amount.boundsInRoot.height >= 44f)
            val input = nodes.single { it.config.getOrNull(SemanticsActions.SetText) != null }
            assertTrue(input.config.getOrNull(SemanticsActions.SetText)?.action?.invoke(AnnotatedString("牛バラ ＊３パック\n豚バラ ×500g")) == true)
            assertTrue(input.config.getOrNull(SemanticsActions.OnImeAction)?.action?.invoke() == true)
            assertEquals("仕入先の情報\n- [x] 牛すじ *2.5kg\n- [ ] 牛バラ ＊３パック\n- [ ] 豚バラ ×500g", saved)
        }
    }

    @Test
    @Config(qualifiers = "ja-w260dp-h780dp-mdpi")
    fun `large font keeps long schedule values readable in three full width rows`() {
        val labels = listOf("Work plan", "Deadline", "Estimate")
        val values = listOf("December 30, 2027, 11:45 PM", "January 3, 2028", "120 min")
        withRow(260, 1.6f, true, content = {
            TaskTimingGrid {
                labels.forEachIndexed { i, label -> TaskSummaryField(label, values[i], true) {} }
            }
        }) { _, owner ->
            val buttons = owner.getAllSemanticsNodes(mergingEnabled = true)
                .filter { it.config.getOrNull(SemanticsProperties.Role) == Role.Button }.sortedBy { it.boundsInRoot.top }
            assertEquals(3, buttons.size)
            buttons.forEachIndexed { i, button ->
                assertEquals(listOf(labels[i], values[i]), button.config.getOrNull(SemanticsProperties.Text)?.map { it.text })
                assertEquals(260f, button.boundsInRoot.width, 1f)
                assertTrue(button.boundsInRoot.height >= 52f)
                if (i > 0) assertEquals(buttons[i - 1].boundsInRoot.bottom, button.boundsInRoot.top, 1f)
            }
        }
    }

    private fun checkProjectMonth(width: Int, fontScale: Float, belowTitle: Boolean) {
        val project = TaskItem(id = "project", title = "福岡新店の開店準備", projectStartMonth = YearMonth.of(2027, 1))
        var edits = 0
        withRow(width, fontScale, darkTheme = belowTitle, content = {
            CompositionLocalProvider(LocalSharedTaskIds provides setOf(project.id)) {
                TaskCardTitleWithProjectMonth(project, checkNotNull(project.rootProjectStartMonth), enabled = true) {
                    edits++
                }
            }
        }) { activity, semantics ->
            val nodes = semantics.getAllSemanticsNodes(mergingEnabled = false)
            val title = nodes.single {
                it.config.getOrNull(SemanticsProperties.Text)?.any { label -> label.text == project.title } == true
            }.boundsInRoot
            val people = nodes.single {
                it.config.getOrNull(SemanticsProperties.ContentDescription) == listOf(activity.getString(R.string.task_shared))
            }
            assertTrue(people.boundsInRoot.width >= 16f)
            assertTrue(people.boundsInRoot.right <= title.left)
            val badge = nodes.single {
                it.config.getOrNull(SemanticsProperties.ContentDescription) ==
                    listOf(activity.getString(R.string.project_month_value, "2027/01"))
            }
            assertTrue(badge.boundsInRoot.height >= 44f)
            assertTrue(badge.boundsInRoot.right <= width)
            if (belowTitle) {
                assertTrue(badge.boundsInRoot.top >= title.bottom)
            } else {
                assertTrue(badge.boundsInRoot.left >= title.right)
                assertTrue(badge.boundsInRoot.top < title.bottom)
            }
            assertTrue(badge.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true)
            assertEquals(1, edits)
        }
    }

    private fun checkRow(
        width: Int,
        fontScale: Float,
        darkTheme: Boolean,
        date: LocalDate?,
        startMinute: Int?,
        expectedSummary: ComponentActivity.() -> String
    ) {
        var edits = 0
        withRow(width, fontScale, darkTheme, content = { TaskPlanRow(date, startMinute) { edits++ } }) { activity, semantics ->
            val button = semantics.getAllSemanticsNodes(mergingEnabled = true).single {
                it.config.getOrNull(SemanticsActions.OnClick) != null
            }
            val title = activity.getString(R.string.plan_task_title)
            val summary = activity.expectedSummary()
            assertEquals(Role.Button, button.config.getOrNull(SemanticsProperties.Role))
            assertEquals(listOf(title, summary), button.config.getOrNull(SemanticsProperties.Text)?.map { it.text })
            assertTrue(button.boundsInRoot.height >= 48f)
            val nodes = semantics.getAllSemanticsNodes(mergingEnabled = false)
            val (titleNode, summaryNode) = listOf(title, summary).map { text ->
                nodes.single { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true }
            }
            val titleBounds = titleNode.boundsInRoot
            val summaryBounds = summaryNode.boundsInRoot
            assertTrue(summaryBounds.right <= width && summaryBounds.bottom <= button.boundsInRoot.bottom)
            assertTrue(summaryBounds.left >= titleBounds.right || summaryBounds.top >= titleBounds.bottom)
            if (fontScale == 1f) {
                assertTrue("Plan button ${button.boundsInRoot}, title $titleBounds, value $summaryBounds", button.boundsInRoot.height <= 54f)
                assertTrue("The summary value sits below its label", summaryBounds.top >= titleBounds.bottom)
            }
            val textLayouts = mutableListOf<TextLayoutResult>()
            assertTrue(summaryNode.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(textLayouts) == true)
            val layout = textLayouts.single()
            val lastLine = layout.lineCount - 1
            assertEquals(summary.length, layout.getLineEnd(lastLine, visibleEnd = true))
            // Android fallback fonts can round a line's extents to the next physical pixel.
            for (line in 0..lastLine) {
                assertTrue(layout.getLineRight(line) <= summaryBounds.width + 1f)
                assertTrue(layout.getLineBottom(line) <= summaryBounds.height + 1f)
            }
            assertTrue(button.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true)
            assertEquals(1, edits)
        }
    }

    private fun withRow(
        width: Int,
        fontScale: Float,
        darkTheme: Boolean,
        content: @Composable () -> Unit,
        check: (ComponentActivity, SemanticsOwner) -> Unit
    ) {
        ShadowChoreographer.setPaused(true)
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val frameClock = BroadcastFrameClock()
        val uiContext = Dispatchers.Main.immediate + frameClock
        val recomposer = Recomposer(uiContext)
        val job = CoroutineScope(uiContext).launch { recomposer.runRecomposeAndApplyChanges() }
        try {
            val activity = controller.get()
            val view = ComposeView(activity).apply {
                setParentCompositionContext(recomposer)
                setContent {
                    CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                        ZeroTheme(darkTheme = darkTheme, accent = ZeroAccent.Sage, hapticsEnabled = false) {
                            Column(Modifier.fillMaxWidth()) {
                                content()
                            }
                        }
                    }
                }
            }
            activity.setContentView(view)
            view.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(780, View.MeasureSpec.EXACTLY)
            )
            view.layout(0, 0, width, 780)
            val looper = shadowOf(Looper.getMainLooper())
            repeat(10) {
                looper.idleFor(Duration.ofMillis(16))
                frameClock.sendFrame(SystemClock.uptimeMillis() * 1_000_000)
                looper.idle()
            }

            val semantics = (view.getChildAt(0) as ViewRootForTest).semanticsOwner
            check(activity, semantics)
        } finally {
            controller.pause().stop().destroy()
            job.cancel()
            recomposer.cancel()
            ShadowChoreographer.setPaused(false)
        }
    }
}
