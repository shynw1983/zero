package com.zero.todo.feature.execute

import com.mapbox.maps.Style
import com.zero.todo.domain.model.AtlasMapStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AtlasMapboxImageryTest {
    @Test
    fun `satellite uses the raster backed style with street labels`() {
        assertEquals(Style.STANDARD, AtlasMapStyle.STANDARD.mapboxStyleUri())
        assertEquals(Style.SATELLITE_STREETS, AtlasMapStyle.SATELLITE.mapboxStyleUri())
    }

    @Test
    fun `a raster failure before style load stays visible until imagery arrives`() {
        val imagery = AtlasMapboxImageryLoad()
        imagery.failed("imagery")
        imagery.receivedTile("streets")
        imagery.setRasterSources(setOf("imagery"))

        assertTrue(imagery.missingImagery)
        imagery.receivedTile("imagery")
        assertFalse(imagery.missingImagery)
    }

    @Test
    fun `vector failures and temporary errors after imagery arrives do not hide the map`() {
        val imagery = AtlasMapboxImageryLoad()
        imagery.setRasterSources(setOf("imagery"))
        imagery.failed("streets")
        assertFalse(imagery.missingImagery)

        imagery.receivedTile("imagery")
        imagery.failed("imagery")
        assertFalse(imagery.missingImagery)
    }

    @Test
    fun `a satellite style with no raster source reports missing imagery`() {
        val imagery = AtlasMapboxImageryLoad()
        imagery.setRasterSources(emptySet())
        assertTrue(imagery.missingImagery)
    }
}
