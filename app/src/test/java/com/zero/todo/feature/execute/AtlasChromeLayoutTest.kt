package com.zero.todo.feature.execute

import android.os.Looper
import android.os.SystemClock
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.zero.todo.R
import com.zero.todo.core.designsystem.ZeroTheme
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
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ja-w320dp-h780dp-mdpi")
class AtlasChromeLayoutTest {
    @Test
    fun `Japanese cover screen keeps toolbar actions on screen`() {
        checkChrome(width = 320, fontScale = 1f)
    }

    @Test
    @Config(qualifiers = "ja-w700dp-h780dp-mdpi")
    fun `Japanese unfolded screen separates toolbar and map controls`() {
        checkChrome(width = 700, fontScale = 1f)
    }

    @Test
    fun `map dock follows wrapped chips with large text`() {
        checkChrome(width = 320, fontScale = 1.6f)
    }

    private fun checkChrome(width: Int, fontScale: Float) {
        ShadowChoreographer.setPaused(true)
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val frameClock = BroadcastFrameClock()
        val uiContext = Dispatchers.Main.immediate + frameClock
        val recomposer = Recomposer(uiContext)
        val recomposition = CoroutineScope(uiContext).launch { recomposer.runRecomposeAndApplyChanges() }
        try {
            val activity = controller.get()
            val actions = mutableListOf<Int>()
            val accent = Color(0xFFE54300)
            var toolbarHeight = 0
            val view = ComposeView(activity).apply {
                setParentCompositionContext(recomposer)
                setContent {
                    CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                        ZeroTheme(hapticsEnabled = false) {
                            AtlasTopChrome(
                                placeCount = 3,
                                distance = "10m",
                                statusDotAlpha = 1f,
                                anywhereCount = 2,
                                triageCount = 2,
                                showOnlyToday = false,
                                hasLocationPermission = false,
                                isQuickInputExpanded = false,
                                bg = Color.White,
                                border = Color.LightGray,
                                primaryText = Color.Black,
                                secondaryText = Color.DarkGray,
                                accent = accent,
                                locationBorder = accent,
                                onToggleScope = {},
                                onOpenAnywhere = {},
                                onOpenTriage = { actions += R.string.triage_title },
                                onRequestLocation = {},
                                onToggleQuickInput = { actions += R.string.shortcut_quick_input },
                                onOpenThemePicker = { actions += R.string.cd_switch_execute_theme },
                                onOpenSettings = { actions += R.string.cd_open_settings },
                                onToolbarHeightChanged = { toolbarHeight = it }
                            ) {
                                AtlasControlDock(
                                    isMapDark = false,
                                    is3DMode = true,
                                    showQuestRoute = true,
                                    bg = Color.White,
                                    border = Color.LightGray,
                                    primaryText = Color.Black,
                                    secondaryText = Color.DarkGray,
                                    accentColor = accent,
                                    onToggleMapDark = {},
                                    onToggle3D = {},
                                    onToggleRoute = {},
                                    onRecenter = {}
                                )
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

            val buttons = (view.getChildAt(0) as ViewRootForTest).semanticsOwner
                .getAllSemanticsNodes(mergingEnabled = true)
                .filter { it.config.getOrNull(SemanticsActions.OnClick) != null }
            fun describedBy(resource: Int): SemanticsNode = buttons.single {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(activity.getString(resource)) == true
            }
            fun labeledBy(label: String): SemanticsNode = buttons.single {
                it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == label } == true
            }

            val mainActions = listOf(
                R.string.shortcut_quick_input,
                R.string.cd_switch_execute_theme,
                R.string.cd_open_settings
            )
            val primaryButtons = mainActions.map(::describedBy)
            val chips = listOf(
                labeledBy(activity.getString(R.string.atlas_scope_all)),
                labeledBy(activity.getString(R.string.atlas_anywhere_chip, 2)),
                describedBy(R.string.triage_title),
                labeledBy(activity.getString(R.string.atlas_gps_need_perm))
            )
            val mapTheme = describedBy(R.string.atlas_toggle_map_theme)
            (primaryButtons + chips + mapTheme).forEach {
                val bounds = it.boundsInRoot
                assertTrue("Target must fit on screen: ${it.config} at $bounds", bounds.left >= 14f && bounds.right <= width - 14f)
                assertTrue("Target must be at least 44dp tall: ${it.config} at $bounds", bounds.height >= 44f)
            }
            assertTrue(primaryButtons.map { it.boundsInRoot.top }.distinct().size == 1)
            assertTrue(chips.minOf { it.boundsInRoot.top } > primaryButtons.maxOf { it.boundsInRoot.bottom })
            assertTrue(mapTheme.boundsInRoot.top >= toolbarHeight)
            assertTrue(mapTheme.boundsInRoot.top > chips.maxOf { it.boundsInRoot.bottom })
            (primaryButtons + describedBy(R.string.triage_title)).forEach {
                assertTrue(it.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true)
            }
            assertEquals(mainActions + R.string.triage_title, actions)
        } finally {
            controller.pause().stop().destroy()
            recomposition.cancel()
            recomposer.cancel()
            ShadowChoreographer.setPaused(false)
        }
    }
}
