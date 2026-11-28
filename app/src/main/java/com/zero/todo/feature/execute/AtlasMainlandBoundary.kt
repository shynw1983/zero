package com.zero.todo.feature.execute

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.maps.model.LatLng
import com.zero.todo.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.Reader

internal enum class AtlasAmapStatus { OUTSIDE, SETUP, READY, RETRY }

@Composable
internal fun rememberMainlandBoundary(): State<AtlasMainlandBoundary?> {
    val context = LocalContext.current.applicationContext
    return produceState<AtlasMainlandBoundary?>(null, context) {
        value = withContext(Dispatchers.IO) { AtlasMainlandBoundary.load(context) }
    }
}

internal fun atlasAmapStatus(
    inMainland: Boolean,
    key: String?,
    consent: Boolean,
    failedKey: String?
): AtlasAmapStatus = when {
    !inMainland -> AtlasAmapStatus.OUTSIDE
    key == null || !consent -> AtlasAmapStatus.SETUP
    key == failedKey -> AtlasAmapStatus.RETRY
    else -> AtlasAmapStatus.READY
}

internal class AtlasMainlandBoundary private constructor(private val rings: List<Ring>) {
    fun contains(point: LatLng): Boolean {
        if (point.latitude !in 17.5..54.0 || point.longitude !in 73.0..136.0) return false
        // Even-odd containment supports both separate islands and holes in the geometry.
        var inside = false
        for (ring in rings) {
            if (ring.crosses(point.latitude, point.longitude)) inside = !inside
        }
        return inside
    }

    private class Ring(private val coordinates: DoubleArray) {
        private val minLat = (1 until coordinates.size step 2).minOf { coordinates[it] }
        private val maxLat = (1 until coordinates.size step 2).maxOf { coordinates[it] }
        private val minLng = (0 until coordinates.size step 2).minOf { coordinates[it] }
        private val maxLng = (0 until coordinates.size step 2).maxOf { coordinates[it] }

        fun crosses(latitude: Double, longitude: Double): Boolean {
            if (latitude !in minLat..maxLat || longitude !in minLng..maxLng) return false
            var inside = false
            var previous = coordinates.size - 2
            for (current in 0 until coordinates.size step 2) {
                val currentLat = coordinates[current + 1]
                val previousLat = coordinates[previous + 1]
                if ((currentLat > latitude) != (previousLat > latitude)) {
                    val currentLng = coordinates[current]
                    val previousLng = coordinates[previous]
                    val crossingLng = currentLng +
                        (previousLng - currentLng) * (latitude - currentLat) / (previousLat - currentLat)
                    if (longitude < crossingLng) inside = !inside
                }
                previous = current
            }
            return inside
        }
    }

    companion object {
        @Volatile private var cached: AtlasMainlandBoundary? = null

        fun load(context: Context): AtlasMainlandBoundary = cached ?: synchronized(this) {
            cached ?: context.resources.openRawResource(R.raw.atlas_mainland_boundary)
                .bufferedReader().use(::read).also { cached = it }
        }

        fun read(reader: Reader): AtlasMainlandBoundary {
            val rings = JSONObject(reader.readText()).getJSONArray("rings")
            return AtlasMainlandBoundary(List(rings.length()) { index ->
                val ring = rings.getJSONArray(index)
                Ring(DoubleArray(ring.length()) { coordinate -> ring.getDouble(coordinate) })
            })
        }
    }
}
