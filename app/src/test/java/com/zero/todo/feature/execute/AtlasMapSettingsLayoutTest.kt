package com.zero.todo.feature.execute

import android.os.Looper
import android.os.SystemClock
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.zero.todo.R
import com.zero.todo.core.designsystem.ZeroTheme
import com.zero.todo.domain.model.AtlasMapProvider
import com.zero.todo.domain.model.AtlasMapSettings
import com.zero.todo.domain.model.AtlasMapStyle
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ja-w320dp-h780dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AtlasMapSettingsLayoutTest {
    private val savedSettings = AtlasMapSettings(
        provider = AtlasMapProvider.MAPBOX,
        mapboxStyle = AtlasMapStyle.SATELLITE,
        mapboxToken = "pk.sample.mapbox",
        amapKey = "ab".repeat(16),
        amapPrivacyAccepted = true
    )

    @Test
    fun `the three Japanese providers stay adjacent on the narrow overview`() {
        withContent(width = 320, fontScale = 1.6f) {
            val providers = AtlasMapProvider.entries.map { radio(it.labelRes) }
            assertEquals(3, radioNodes().size)
            assertEquals(listOf(false, true, false), providers.map { it.config.getOrNull(SemanticsProperties.Selected) })
            providers.forEach { provider ->
                val bounds = provider.boundsInRoot
                assertEquals("Providers share the compact pane gutter", 16f, bounds.left, 1f)
                assertTrue("Target stays inside compact sheet: $bounds", bounds.right <= 304f)
                assertTrue("Target stays at least 48 dp tall: $bounds", bounds.height >= 48f)
            }
            providers.zipWithNext().forEach { (previous, next) ->
                assertEquals(previous.boundsInRoot.bottom, next.boundsInRoot.top, 1f)
            }
            assertFalse(hasEditableField())
            click(radio(R.string.atlas_amap_title))
            render()
            assertEquals(3, radioNodes().size)
            assertTrue(radio(R.string.atlas_amap_title).config.getOrNull(SemanticsProperties.Selected) == true)
            assertFalse(hasEditableField())
        }
    }

    @Test
    fun `Mapbox style and token appear only on its configuration page`() {
        withContent(width = 320, fontScale = 1f) {
            click(describedBy(activity.getString(R.string.map_settings_configure_provider, "Mapbox")))
            render()
            assertEquals(radioNodes().joinToString { "${it.config}" }, 2, radioNodes().size)
            assertTrue(hasEditableField())
            assertTrue(radio(R.string.atlas_map_satellite).config.getOrNull(SemanticsProperties.Selected) == true)

            click(radio(R.string.atlas_map_standard))
            render()
            click(button(R.string.action_save))
            assertEquals(listOf(savedSettings.copy(mapboxStyle = AtlasMapStyle.STANDARD)), saved)
        }
    }

    @Test
    @Config(qualifiers = "ja-w700dp-h780dp-mdpi")
    fun `system back from configuration restores the three providers and the overview selection`() {
        withContent(width = 700, fontScale = 1f) {
            click(radio(R.string.atlas_map_google))
            render()
            click(describedBy(activity.getString(R.string.map_settings_configure_provider, "Mapbox")))
            render()
            click(radio(R.string.atlas_map_standard))
            render()

            activity.onBackPressedDispatcher.onBackPressed()
            render()
            assertEquals(3, radioNodes().size)
            assertFalse(hasEditableField())
            assertTrue(radio(R.string.atlas_map_google).config.getOrNull(SemanticsProperties.Selected) == true)

            val amap = activity.getString(R.string.atlas_amap_title)
            click(describedBy(activity.getString(R.string.map_settings_configure_provider, amap)))
            render()
            assertTrue(radioNodes().isEmpty())
            assertTrue(hasEditableField())
            click(describedBy(activity.getString(R.string.map_settings_back)))
            render()
            click(button(R.string.action_save))
            assertEquals(listOf(savedSettings.copy(provider = AtlasMapProvider.GOOGLE_MAPS)), saved)
        }
    }

    private fun withContent(width: Int, fontScale: Float, check: Content.() -> Unit) {
        ShadowChoreographer.setPaused(true)
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val frameClock = BroadcastFrameClock()
        val context = Dispatchers.Main.immediate + frameClock
        val recomposer = Recomposer(context)
        val recomposition = CoroutineScope(context).launch { recomposer.runRecomposeAndApplyChanges() }
        try {
            val activity = controller.get()
            val saved = mutableListOf<AtlasMapSettings>()
            val view = ComposeView(activity).apply {
                setParentCompositionContext(recomposer)
                setContent {
                    CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                        ZeroTheme(darkTheme = false, hapticsEnabled = false) {
                            AtlasMapSettingsContent(
                                settings = savedSettings,
                                onDismiss = {},
                                onSave = { saved += it },
                                modifier = Modifier.fillMaxWidth().background(ZeroTheme.colors.surfaceElevated)
                            )
                        }
                    }
                }
            }
            activity.setContentView(view)
            Content(activity, view, frameClock, width, saved).apply {
                render()
                check()
            }
        } finally {
            controller.pause().stop().destroy()
            recomposition.cancel()
            recomposer.cancel()
            ShadowChoreographer.setPaused(false)
        }
    }

    private class Content(
        val activity: ComponentActivity,
        val view: ComposeView,
        val frameClock: BroadcastFrameClock,
        val width: Int,
        val saved: List<AtlasMapSettings>
    ) {
        fun render() {
            val looper = shadowOf(Looper.getMainLooper())
            Snapshot.sendApplyNotifications()
            repeat(8) {
                looper.idleFor(Duration.ofMillis(16))
                frameClock.sendFrame(SystemClock.uptimeMillis() * 1_000_000)
                looper.idle()
                view.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(680, View.MeasureSpec.EXACTLY)
                )
                view.layout(0, 0, width, 680)
            }
        }

        private fun nodes() = (view.getChildAt(0) as ViewRootForTest).semanticsOwner
            .getAllSemanticsNodes(mergingEnabled = true)

        fun radioNodes() = nodes().filter { it.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton }

        fun radio(resource: Int) = radioNodes().single { it.hasText(activity.getString(resource)) }

        fun button(resource: Int) = nodes().single {
            it.config.getOrNull(SemanticsActions.OnClick) != null && it.hasText(activity.getString(resource))
        }

        fun describedBy(description: String) = nodes().single {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(description) == true
        }

        fun hasEditableField() = nodes().any { it.config.getOrNull(SemanticsActions.SetText) != null }

        fun click(node: SemanticsNode) {
            assertTrue(node.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true)
        }

        private fun SemanticsNode.hasText(label: String) =
            config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true

    }
}
