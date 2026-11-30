package com.zero.todo.widget

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.appwidget.AppWidgetHostView
import android.widget.ListView
import android.widget.TextView
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.test.core.app.ApplicationProvider
import com.zero.todo.R
import com.zero.todo.core.common.ZeroDateFormatter
import com.zero.todo.core.designsystem.ZeroAccent
import com.zero.todo.data.local.entity.TaskEntity
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-mdpi")
class WidgetCollectionTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val anchor = LocalDate.of(2026, 11, 29)
    private val tasks = (1..32).map { TaskEntity(id = "task-$it", title = "Task $it", plannedDate = anchor.toString()) }

    private fun model(mode: WidgetViewMode, width: Int, height: Int, day: Boolean = false, page: Int = 0,
        source: List<TaskEntity> = tasks, date: LocalDate = anchor, undo: String? = null): TaskWidgetFrame {
        val config = ZeroWidgetConfig(viewMode = mode, filterScope = WidgetFilterScope.ALL_ACTIVE)
        val state = mutablePreferencesOf(CALENDAR_DATE to date.toEpochDay(), CALENDAR_DAY_OPEN to day, TASK_PAGE to page)
        return taskWidgetFrame(context, WidgetBinding(321, 0, "A"), config, state, DpSize(width.dp, height.dp),
            resolveWidgetPalette(config, true, ZeroAccent.Sage), "Tasks", source, anchor, undo)
    }

    private fun frame(mode: WidgetViewMode, width: Int, height: Int, day: Boolean = false, page: Int = 0,
        source: List<TaskEntity> = tasks, date: LocalDate = anchor, undo: String? = null) =
        model(mode, width, height, day, page, source, date, undo).views(context)

    private fun render(mode: WidgetViewMode, width: Int, height: Int, day: Boolean = false, page: Int = 0, source: List<TaskEntity> = tasks): View {
        val views = frame(mode, width, height, day, page, source)
        val root = views.apply(context, AppWidgetHostView(context))
        val measure = View.MeasureSpec.EXACTLY
        root.measure(View.MeasureSpec.makeMeasureSpec(width, measure), View.MeasureSpec.makeMeasureSpec(height, measure))
        root.layout(0, 0, width, height)
        return root
    }

    private fun collection(mode: WidgetViewMode, width: Int, height: Int, day: Boolean = false, page: Int = 0, source: List<TaskEntity> = tasks): ListView =
        descendants(render(mode, width, height, day, page, source)).filterIsInstance<ListView>().single { it.visibility == View.VISIBLE }

    private fun descendants(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(descendants(view.getChildAt(i)))
    }

    @Test fun normalCompactAndFocusListsExposeLastTaskInLauncherCollection() {
        for (mode in listOf(WidgetViewMode.LIST, WidgetViewMode.COMPACT, WidgetViewMode.FOCUS_NOW)) {
            val list = collection(mode, 256, 160)
            val adapter = list.adapter
            assertEquals(if (mode == WidgetViewMode.FOCUS_NOW) 33 else 32, adapter.count)
            assertEquals(widgetRowId("task-32"), adapter.getItemId(adapter.count - 1))
            val last = adapter.getView(adapter.count - 1, null, list)
            val titles = descendants(last).filterIsInstance<TextView>().map { it.text.toString() }.toList()
            assertTrue("$mode last row: $titles", "Task 32" in titles)
            assertTrue(list.height in 1 until 160)
        }
    }

    @Test fun veryLongCollectionKeepsItsLastPageReachableAfterTasksAreRemoved() {
        val many = (1..95).map { TaskEntity(id = "t-$it", title = "Task $it") }
        val first = collection(WidgetViewMode.LIST, 256, 160, source = many)
        val last = collection(WidgetViewMode.LIST, 256, 160, page = 2, source = many)
        assertEquals(41, first.adapter.count)
        assertEquals(16, last.adapter.count)
        assertEquals(widgetRowId("t-95"), last.adapter.getItemId(15))
        val reduced = collection(WidgetViewMode.LIST, 256, 160, page = 2, source = many.take(41))
        assertEquals(widgetRowId("t-41"), reduced.adapter.getItemId(1))
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun weekShowsSevenColumnsWithTaskTitlesInBothWeekModes() {
        val week = widgetWeek(anchor)
        val source = week.mapIndexed { index, date -> TaskEntity(id = "day-$index",
            title = "T$index", plannedDate = date.toString()) } + tasks
        for ((mode, width, height) in listOf(Triple(WidgetViewMode.CALENDAR, 260, 160),
            Triple(WidgetViewMode.WEEK, 180, 110), Triple(WidgetViewMode.WEEK, 390, 320))) {
            val root = render(mode, width, height, source = source)
            val views = descendants(root).toList()
            val board = views.filterIsInstance<ListView>().single { it.visibility == View.VISIBLE }
            assertEquals(1, board.adapter.count)
            assertFalse("Week must fit without scrolling", board.canScrollVertically(1))
            val text = views.filterIsInstance<TextView>()
            val titles = week.indices.map { i -> text.single { it.text.toString() == "T$i" } }
            fun position(v: View, x: Boolean): Int = generateSequence(v) { it.parent as? View }
                .sumOf { if (x) it.left else it.top }
            val xs = titles.map { position(it, true) }
            assertTrue("$width: $xs", xs.zipWithNext().all { (a, b) -> b > a })
            assertEquals(1, titles.map { position(it, false) }.distinct().size)
            assertTrue("$width x $height: " + titles.map { "${it.width},${position(it, false)},${it.height}" },
                titles.all { it.width >= width / 7 - 8 && position(it, false) + it.height <= height })
            titles.forEachIndexed { index, title ->
                val day = views.single { it.contentDescription?.toString()?.lineSequence()?.drop(1)?.firstOrNull() == "T$index" }
                assertTrue(generateSequence(day) { it.parent as? View }.any { it.hasOnClickListeners() })
                val dateLabel = ZeroDateFormatter.formatMonthDayWeekday(week[index], context.resources.configuration.locales[0])
                val expectedCount = if (index == 6) 33 else 1
                assertEquals(context.getString(R.string.widget_date_count, dateLabel, expectedCount),
                    day.contentDescription.toString().lineSequence().first())
                assertTrue(position(day, true) <= position(title, true))
            }
            val extraTitles = text.count { it.text.startsWith("Task ") }
            val expectedOverflow = context.getString(R.string.widget_week_overflow, 32 - extraTitles)
            val overflow = text.firstOrNull { it.text.toString() == expectedOverflow }
                ?: error("Missing $expectedOverflow at ${width}dp: ${text.map { it.text }}")
            assertTrue("Overflow clipped at ${width}dp", position(overflow, false) + overflow.height <= height)
            if (height >= 160) assertTrue(extraTitles > 0)
        }
    }

    @Config(sdk = [28, 34])
    @Test fun launcherReusesShellAndControlsAcrossConsecutiveFrames() {
        val host = AppWidgetHostView(context)
        val provider = android.appwidget.AppWidgetProviderInfo().apply {
            this.provider = android.content.ComponentName(context, TodayTasksWidgetReceiver::class.java)
            org.robolectric.util.ReflectionHelpers.setField(this, "providerInfo",
                context.packageManager.getReceiverInfo(this.provider, 0))
        }
        host.setAppWidget(321, provider)
        org.robolectric.util.ReflectionHelpers.setField(host, "mInfo", provider)
        fun display(mode: WidgetViewMode, date: LocalDate = anchor, day: Boolean = false,
            source: List<TaskEntity> = tasks, undo: String? = null) {
            val next = frame(mode, 360, 420, day = day, source = source, date = date, undo = undo)
            // The Robolectric host shadow unconditionally reinflates. Exercise Android's host implementation.
            org.robolectric.shadow.api.Shadow.directlyOn<Void?, AppWidgetHostView>(host, AppWidgetHostView::class.java, "updateAppWidget",
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(android.widget.RemoteViews::class.java, next))
        }
        display(WidgetViewMode.LIST)
        val root = host.getChildAt(0)
        val collection = descendants(root).filterIsInstance<ListView>().single { it.visibility == View.VISIBLE }
        val settings = root.findViewById<View>(R.id.wt_settings)
        fun reused() {
            assertSame(root, host.getChildAt(0))
            assertTrue("The settings button was reinflated", descendants(root).any { it === settings })
            assertSame(collection, descendants(root).filterIsInstance<ListView>().single { it.visibility == View.VISIBLE })
            if (android.os.Build.VERSION.SDK_INT >= 31) assertTrue(collection.adapter.count > 0)
        }
        for (mode in WidgetViewMode.entries) { display(mode); reused() }
        display(WidgetViewMode.WEEK, anchor.plusWeeks(1)); reused()
        display(WidgetViewMode.CALENDAR, day = true); reused()
        display(WidgetViewMode.CALENDAR, anchor.plusDays(1), day = true); reused()
        display(WidgetViewMode.LIST, source = emptyList(), undo = "test"); reused()
        display(WidgetViewMode.LIST); reused()
    }

    @Test fun collectionTapsSendDirectBroadcastsAndCalendarSwitchStaysOnHome() {
        val app = org.robolectric.Shadows.shadowOf(context as android.app.Application)
        val root = render(WidgetViewMode.CALENDAR, 360, 420)
        val list = root.findViewById<ListView>(R.id.wt_list)
        val template = list.tag as android.app.PendingIntent
        assertTrue(org.robolectric.Shadows.shadowOf(template).isBroadcast)
        assertEquals(WidgetNavigationReceiver::class.java.name,
            org.robolectric.Shadows.shadowOf(template).savedIntent.component!!.className)
        val date = descendants(root).first { it.contentDescription?.toString()?.contains("tasks") == true && it.id == R.id.wt_day_0 }
        date.performClick()
        assertEquals(WidgetMove.SELECT.name, app.broadcastIntents.last().getStringExtra("move"))
        root.findViewById<View>(R.id.wt_next).performClick()
        assertEquals(WidgetMove.MONTH.name, app.broadcastIntents.last().getStringExtra("move"))
        root.findViewById<View>(R.id.wt_switch).performClick()
        assertEquals(WidgetMove.SWITCH.name, app.broadcastIntents.last().getStringExtra("move"))
        val taskRoot = render(WidgetViewMode.LIST, 360, 420)
        taskRoot.findViewById<View>(R.id.wt_done).performClick()
        assertEquals(WidgetClick.COMPLETE.name, app.broadcastIntents.last().getStringExtra("kind"))
        taskRoot.findViewById<View>(R.id.wt_summary).performClick()
        assertEquals(WidgetClick.DETAIL.name, app.broadcastIntents.last().getStringExtra("kind"))
        val daily = render(WidgetViewMode.CALENDAR, 360, 420, day = true)
        daily.findViewById<View>(R.id.wt_cell).performClick()
        assertEquals(WidgetMove.OVERVIEW.name, app.broadcastIntents.last().getStringExtra("move"))
        assertNull(app.nextStartedActivity)
    }

    @Test fun navigationPatchesAnInstalledFrameAndDoesNotSendUnchangedFrames() {
        val size = DpSize(360.dp, 420.dp)
        fun dated(date: LocalDate) = mapOf(size to model(WidgetViewMode.CALENDAR, 360, 420, true, date = date))
        val first = dated(anchor)
        val second = dated(anchor.plusDays(1))
        var root: View? = null
        var patches = 0
        publishTaskFrames(context, emptyMap(), first,
            { views -> val host = AppWidgetHostView(context); root = views.apply(context, host); host.addView(root) }, { fail("First installation needs a full layout") })
        val title = root!!.findViewById<TextView>(R.id.wt_title)
        val original = title.text.toString()
        val list = root!!.findViewById<ListView>(R.id.wt_list)
        publishTaskFrames(context, first, second, { fail("Date sent a full update") },
            { patches++; it.reapply(context, root) })
        assertNotEquals(original, title.text.toString())
        assertSame(list, root!!.findViewById(R.id.wt_list))
        assertEquals(2, list.adapter.count)
        publishTaskFrames(context, second, second, { fail() }, { fail() })
        assertEquals(1, patches)
    }

    @Test fun adaptiveCalendarRendersMonthGridAndSelectedDay() {
        val large = collection(WidgetViewMode.CALENDAR, 360, 420)
        fun labels(list: ListView): List<String> = (0 until list.adapter.count).flatMap { i ->
            descendants(list.adapter.getView(i, null, list)).filterIsInstance<TextView>().map { it.text.toString() }.toList()
        }
        assertTrue("30" in labels(large))
        assertTrue("Task 32" in labels(collection(WidgetViewMode.CALENDAR, 360, 420, day = true)))
    }
}
