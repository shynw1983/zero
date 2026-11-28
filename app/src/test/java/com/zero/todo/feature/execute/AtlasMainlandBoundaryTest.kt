package com.zero.todo.feature.execute

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import com.google.android.gms.maps.model.LatLng
import com.zero.todo.BuildConfig
import com.zero.todo.R
import com.zero.todo.domain.model.AtlasMapSettings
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
}
