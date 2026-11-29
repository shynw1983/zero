package com.zero.todo.feature.execute

import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.zero.todo.R
import com.zero.todo.core.designsystem.ZeroTheme
import com.zero.todo.domain.model.TagItem
import com.zero.todo.domain.model.TagPlace
import com.zero.todo.domain.model.TaskItem
import com.zero.todo.domain.model.TaskPriority
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ja-w320dp-h780dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AtlasTaskSelectorLayoutTest {
    @Test
    fun `single and multiple task controls align with hold to complete`() = checkSelectors(1f)

    @Test
    fun `large Japanese text keeps the same paging targets and height`() = checkSelectors(1.6f)

    private fun checkSelectors(fontScale: Float) {
        val first = TaskItem(id = "first", title = "資料まとめ")
        val second = TaskItem(id = "second", title = "レターパック購入")
        val groups = listOf(listOf(first), listOf(second, first))
        val place = TagPlace("store", "tag", "清水店", latitude = 33.56, longitude = 130.42)
        val tag = TagItem(id = "tag", name = "コンビニ")
        val actions = mutableListOf<String>()
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val view = ComposeView(activity).apply {
                setContent {
                    CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                        ZeroTheme(darkTheme = true, hapticsEnabled = false) {
                            Column {
                                groups.forEach { tasks ->
                                    AtlasQuestHudCard(
                                        navigationLabel = "Google マップでナビ",
                                        marker = AtlasQuestMarker(place, tag, tag.name, tasks, 200, true, false, TaskPriority.NONE),
                                        taskIndex = 0, focusedTask = tasks.first(), currentDate = LocalDate.of(2026, 11, 29),
                                        surfaceBg = Color.Black, surfaceBorder = Color.Gray, primaryText = Color.White,
                                        secondaryText = Color.LightGray, accentColor = Color.Red,
                                        onPrevTask = { actions += "previous" }, onNextTask = { actions += "next" },
                                        onNavigate = {}, onOpenTaskDetail = { actions += tasks.first().id },
                                        onHoldProgressChange = {}, onCompleteTask = {}
                                    )
                                }
                            }
                        }
                    }
                }
            }
            activity.setContentView(view)
            val width = View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.EXACTLY)
            val height = View.MeasureSpec.makeMeasureSpec(780, View.MeasureSpec.EXACTLY)
            repeat(3) {
                view.measure(width, height)
                view.layout(0, 0, 320, 780)
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(32))
            }
            val buttons = (view.getChildAt(0) as ViewRootForTest).semanticsOwner
                .getAllSemanticsNodes(mergingEnabled = true)
                .filter { it.config.getOrNull(SemanticsActions.OnClick) != null }
            val selectors = listOf(first, second).map { task ->
                buttons.single { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == task.title } }
            }
            val completeButtons = buttons.filter { it.config.getOrNull(SemanticsActions.OnClick)?.label == activity.getString(R.string.action_done) }
                .sortedBy { it.boundsInRoot.top }
            assertEquals(2, completeButtons.size)
            selectors.zip(completeButtons).forEach { (selector, complete) ->
                assertEquals(44f, selector.boundsInRoot.height, 0f)
                assertEquals(complete.boundsInRoot.top, selector.boundsInRoot.top, 0f)
                assertEquals(complete.boundsInRoot.bottom, selector.boundsInRoot.bottom, 0f)
                assertTrue(selector.config[SemanticsActions.OnClick].action!!.invoke())
            }
            for (label in listOf(R.string.atlas_previous_task, R.string.atlas_next_task)) {
                val arrow = buttons.single { activity.getString(label) in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
                assertEquals(selectors.last().boundsInRoot.top, arrow.boundsInRoot.top, 0f)
                assertEquals(44f, arrow.boundsInRoot.height, 0f)
                assertEquals(44f, arrow.boundsInRoot.width, 0f)
                assertTrue(arrow.config[SemanticsActions.OnClick].action!!.invoke())
            }
            assertEquals(listOf("first", "second", "previous", "next"), actions)
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
