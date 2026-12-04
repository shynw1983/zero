package com.zero.todo.feature.calendar

import android.os.Looper
import android.os.SystemClock
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsOwner
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.zero.todo.R
import com.zero.todo.core.designsystem.ZeroAccent
import com.zero.todo.core.designsystem.ZeroTheme
import com.zero.todo.core.nlp.ParsedQuickInput
import com.zero.todo.domain.model.AntiMisclickMode
import com.zero.todo.domain.model.TaskSwipeActions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ja-w480dp-h900dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CalendarNavigationTest {

    @Test
    fun `stepping months and weeks past initial date updates repeatedly without stalling`() {
        ShadowChoreographer.setPaused(true)
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val frameClock = BroadcastFrameClock()
        val uiContext = Dispatchers.Main.immediate + frameClock
        val recomposer = Recomposer(uiContext)
        val job = CoroutineScope(uiContext).launch { recomposer.runRecomposeAndApplyChanges() }
        try {
            val activity = controller.get()
            var selectedDate by mutableStateOf(LocalDate.of(2026, 12, 4))
            var viewMode by mutableStateOf(CalendarViewMode.MONTH)

            val view = ComposeView(activity).apply {
                setParentCompositionContext(recomposer)
                setContent {
                    CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                        ZeroTheme(darkTheme = false, accent = ZeroAccent.Sage, hapticsEnabled = false) {
                            CalendarPane(
                                currentDate = LocalDate.of(2026, 12, 4),
                                selectedDate = selectedDate,
                                viewMode = viewMode,
                                allActiveTasks = emptyList(),
                                folderNameById = emptyMap(),
                                selectedTaskId = null,
                                antiMisclickMode = AntiMisclickMode.HOLD_CONFIRM,
                                taskSwipeActions = TaskSwipeActions(),
                                quickInputText = "",
                                parsedQuickInput = ParsedQuickInput(rawInput = "", title = ""),
                                folderSuggestions = emptyList(),
                                continuousEntryEnabled = false,
                                undoBanner = null,
                                quickInputFocusRequester = remember { FocusRequester() },
                                showDrawerButton = false,
                                showTreeToggleButton = false,
                                onOpenDrawer = {},
                                onToggleTreePanel = {},
                                onSelectDate = { selectedDate = it },
                                onSelectViewMode = { viewMode = it },
                                onToggleTaskComplete = {},
                                onDeleteTask = {},
                                onSelectTask = {},
                                onSelectTag = {},
                                onQuickInputEdit = {},
                                onQuickInputSubmit = {},
                                onToggleContinuousEntry = {},
                                onVoiceInputRecognized = {},
                                onUndo = {},
                                onUndoTimeout = {},
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
            activity.setContentView(view)
            view.measure(
                View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY)
            )
            view.layout(0, 0, 480, 900)

            val looper = shadowOf(Looper.getMainLooper())
            fun pumpFrames() {
                repeat(8) {
                    looper.idleFor(Duration.ofMillis(16))
                    frameClock.sendFrame(SystemClock.uptimeMillis() * 1_000_000)
                    looper.idle()
                }
            }

            fun semantics(): SemanticsOwner = (view.getChildAt(0) as ViewRootForTest).semanticsOwner

            fun clickByContentDescription(desc: String) {
                val node = semantics().getAllSemanticsNodes(mergingEnabled = true).firstOrNull { node ->
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(desc) == true &&
                        node.config.getOrNull(SemanticsActions.OnClick) != null
                }
                assertNotNull("Expected button with description '$desc'", node)
                assertTrue(node!!.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true)
                pumpFrames()
            }

            fun assertHasText(expected: String) {
                val found = semantics().getAllSemanticsNodes(mergingEnabled = false).any { node ->
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == expected } == true
                }
                assertTrue("Expected text '$expected' in calendar header", found)
            }

            pumpFrames()
            assertHasText("2026.12")

            val prevDesc = activity.getString(R.string.cd_prev_period)
            val nextDesc = activity.getString(R.string.cd_next_period)

            clickByContentDescription(prevDesc)
            assertEquals(LocalDate.of(2026, 11, 4), selectedDate)
            assertHasText("2026.11")

            clickByContentDescription(prevDesc)
            assertEquals(LocalDate.of(2026, 10, 4), selectedDate)
            assertHasText("2026.10")

            clickByContentDescription(prevDesc)
            assertEquals(LocalDate.of(2026, 9, 4), selectedDate)
            assertHasText("2026.09")

            repeat(4) { clickByContentDescription(nextDesc) }
            assertEquals(LocalDate.of(2027, 1, 4), selectedDate)
            assertHasText("2027.01")

            viewMode = CalendarViewMode.WEEK
            pumpFrames()
            clickByContentDescription(prevDesc)
            assertEquals(LocalDate.of(2026, 12, 28), selectedDate)
            clickByContentDescription(prevDesc)
            assertEquals(LocalDate.of(2026, 12, 21), selectedDate)
        } finally {
            controller.pause().stop().destroy()
            job.cancel()
            recomposer.cancel()
            ShadowChoreographer.setPaused(false)
        }
    }
}
