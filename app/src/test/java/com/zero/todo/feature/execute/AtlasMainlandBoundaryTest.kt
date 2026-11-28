package com.zero.todo.feature.execute

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import android.content.ContextWrapper
import android.content.ActivityNotFoundException
import android.content.Intent
import com.google.android.gms.maps.model.LatLng
import com.zero.todo.BuildConfig
import com.zero.todo.R
import com.zero.todo.domain.model.AtlasMapSettings
import com.zero.todo.domain.model.AtlasMapProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AtlasMainlandBoundaryTest {
    private val boundary by lazy {
        ApplicationProvider.getApplicationContext<Context>().resources
            .openRawResource(R.raw.atlas_mainland_boundary).bufferedReader().use(AtlasMainlandBoundary::read)
    }

    @Test
    fun `mainland cities and Hainan are covered`() {
        assertTrue(boundary.contains(LatLng(39.9042, 116.4074))) // Beijing
        assertTrue(boundary.contains(LatLng(31.2304, 121.4737))) // Shanghai
        assertTrue(boundary.contains(LatLng(22.5431, 114.0579))) // Shenzhen
        assertTrue(boundary.contains(LatLng(43.8256, 87.6168))) // Urumqi
        assertTrue(boundary.contains(LatLng(20.0167, 110.3486))) // Haikou
    }

    @Test
    fun `Hong Kong Macao Taiwan and nearby countries keep the selected provider`() {
        assertFalse(boundary.contains(LatLng(22.3193, 114.1694))) // Hong Kong
        assertFalse(boundary.contains(LatLng(22.1987, 113.5439))) // Macao
        assertFalse(boundary.contains(LatLng(25.0330, 121.5654))) // Taipei
        assertFalse(boundary.contains(LatLng(33.5902, 130.4017))) // Fukuoka
        assertFalse(boundary.contains(LatLng(21.0285, 105.8542))) // Hanoi
        assertFalse(boundary.contains(LatLng(47.9185, 106.9175))) // Ulaanbaatar
    }

    @Test
    fun `automatic switching requires a configured key and consent`() {
        val key = "a1".repeat(16)
        val changedKey = "b2".repeat(16)
        assertEquals(AtlasAmapStatus.OUTSIDE, atlasAmapStatus(false, key, consent = true, failedKey = null))
        assertEquals(AtlasAmapStatus.SETUP, atlasAmapStatus(true, key, consent = false, failedKey = null))
        assertEquals(AtlasAmapStatus.SETUP, atlasAmapStatus(true, null, consent = true, failedKey = null))
        assertEquals(AtlasAmapStatus.READY, atlasAmapStatus(true, key, consent = true, failedKey = null))
        assertEquals(AtlasAmapStatus.RETRY, atlasAmapStatus(true, key, consent = true, failedKey = key))
        assertEquals(AtlasAmapStatus.READY, atlasAmapStatus(true, changedKey, consent = true, failedKey = key))
        assertNull(AtlasMapSettings().effectiveAmapKey(""))
        assertEquals(key, AtlasMapSettings(amapKey = key).effectiveAmapKey(BuildConfig.AMAP_API_KEY))
    }

    @Test
    fun `regional switching retains the preferred map outside mainland and can be disabled`() {
        val mapbox = AtlasMapSettings(provider = AtlasMapProvider.MAPBOX)
        assertTrue(mapbox.prefersAmap(inMainland = true))
        assertFalse(mapbox.prefersAmap(inMainland = false))
        assertFalse(mapbox.copy(autoAmapInMainland = false).prefersAmap(inMainland = true))
        assertTrue(mapbox.copy(provider = AtlasMapProvider.AMAP).prefersAmap(inMainland = false))
    }

    @Test
    fun `mainland directions hand off WGS84 to Amap and fall back to its web map`() {
        val destination = LatLng(31.2304, 121.4737)
        val name = "上海 & 步行"
        val detected = boundary.contains(destination)
        val intents = navigationIntents(destination, name, AtlasMapSettings().prefersAmap(detected), detected)
        val native = intents.first()
        assertEquals("com.autonavi.minimap", native.`package`)
        assertEquals("route", native.data?.host)
        assertEquals("1", native.data?.getQueryParameter("dev"))
        assertEquals("2", native.data?.getQueryParameter("t"))
        assertEquals("31.2304", native.data?.getQueryParameter("dlat"))
        assertEquals(name, native.data?.getQueryParameter("dname"))

        val tried = mutableListOf<Intent>()
        val context = object : ContextWrapper(ApplicationProvider.getApplicationContext<Context>()) {
            override fun startActivity(intent: Intent) {
                tried += intent
                if (intent.`package` != null) throw ActivityNotFoundException()
            }
        }
        assertTrue(launchMapNavigation(context, intents))
        assertEquals(intents, tried)
        assertEquals("uri.amap.com", tried.last().data?.host)
        assertEquals("121.4737,31.2304", tried.last().data?.getQueryParameter("position"))
        assertEquals("wgs84", tried.last().data?.getQueryParameter("coordinate"))
    }

    @Test
    fun `Japan opens Google by default and explicit Amap leaves the destination unshifted`() {
        val fukuoka = LatLng(33.5902, 130.4017)
        assertFalse(boundary.contains(fukuoka))
        val google = navigationIntents(fukuoka, "福岡", useAmap = false, destinationInMainland = false)
        assertEquals("com.google.android.apps.maps", google.first().`package`)
        assertEquals("google.navigation", google.first().data?.scheme)
        assertEquals("geo", google.last().data?.scheme)
        val amap = navigationIntents(fukuoka, "福岡", useAmap = true, destinationInMainland = false)
        assertEquals("com.autonavi.minimap", amap.first().`package`)
        assertEquals("0", amap.first().data?.getQueryParameter("dev"))
    }
}
