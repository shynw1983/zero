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
import androidx.glance.GlanceId
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.compose
import androidx.glance.appwidget.provideContent
import androidx.test.core.app.ApplicationProvider
import com.zero.todo.R
import com.zero.todo.core.common.ZeroDateFormatter
import com.zero.todo.core.designsystem.ZeroAccent
import com.zero.todo.data.local.entity.TaskEntity
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-mdpi")
@OptIn(ExperimentalGlanceApi::class)
class WidgetCollectionTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val anchor = LocalDate.of(2026, 11, 29)
    private val tasks = (1..32).map { TaskEntity(id = "task-$it", title = "Task $it", plannedDate = anchor.toString()) }

    private fun render(mode: WidgetViewMode, width: Int, height: Int, day: Boolean = false, page: Int = 0, source: List<TaskEntity> = tasks): View {
        val config = ZeroWidgetConfig(viewMode = mode, filterScope = WidgetFilterScope.ALL_ACTIVE)
        val widget = object : GlanceAppWidget() {
            override suspend fun provideGlance(context: Context, id: GlanceId) {
                provideContent {
                    ZeroTasksWidgetContent(context, 321, config, resolveWidgetPalette(config, true, ZeroAccent.Sage),
                        "Tasks", null, source)
                }
            }
        }
        val state = mutablePreferencesOf(CALENDAR_DATE to anchor.toEpochDay(), CALENDAR_DAY_OPEN to day, TASK_PAGE to page)
        val views = runBlocking {
            withTimeout(60_000) { widget.compose(context, size = DpSize(width.dp, height.dp), state = state) }
        }
        val root = views.apply(context, AppWidgetHostView(context))
        val measure = View.MeasureSpec.EXACTLY
        root.measure(View.MeasureSpec.makeMeasureSpec(width, measure), View.MeasureSpec.makeMeasureSpec(height, measure))
        root.layout(0, 0, width, height)
        return root
    }

    private fun collection(mode: WidgetViewMode, width: Int, height: Int, day: Boolean = false, page: Int = 0, source: List<TaskEntity> = tasks): ListView =
        descendants(render(mode, width, height, day, page, source)).filterIsInstance<ListView>().single()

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
            assertFalse(views.any { it is ListView })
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
                assertTrue(day.hasOnClickListeners() || generateSequence(day) { it.parent as? View }.any { it.hasOnClickListeners() })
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

    @Test fun adaptiveCalendarRendersMonthGridAndSelectedDay() {
        val large = collection(WidgetViewMode.CALENDAR, 360, 420)
        fun labels(list: ListView): List<String> = (0 until list.adapter.count).flatMap { i ->
            descendants(list.adapter.getView(i, null, list)).filterIsInstance<TextView>().map { it.text.toString() }.toList()
        }
        assertTrue("30" in labels(large))
        assertTrue("Task 32" in labels(collection(WidgetViewMode.CALENDAR, 360, 420, day = true)))
    }
}
