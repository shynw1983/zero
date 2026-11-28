package com.zero.todo.feature.execute

import android.content.Context
import android.graphics.Color
import android.os.Build
import android.os.Process
import android.util.LruCache
import android.view.MotionEvent
import android.widget.FrameLayout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.amap.api.maps.AMap
import com.amap.api.maps.AMapOptions
import com.amap.api.maps.CameraUpdateFactory
import com.amap.api.maps.CoordinateConverter
import com.amap.api.maps.MapsInitializer
import com.amap.api.maps.TextureMapView
import com.amap.api.maps.model.BitmapDescriptorFactory
import com.amap.api.maps.model.CameraPosition as AmapPosition
import com.amap.api.maps.model.GroundOverlayOptions
import com.amap.api.maps.model.LatLng as AmapLatLng
import com.amap.api.maps.model.Marker
import com.amap.api.maps.model.MarkerOptions
import com.amap.api.maps.model.PolylineOptions
import com.amap.api.services.core.ServiceSettings
import com.amap.apis.utils.core.api.AMapUtilCoreApi
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.zero.todo.domain.model.TaskPriority
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

internal fun isAtlasAmapSupported(): Boolean {
    val abis = if (Process.is64Bit()) Build.SUPPORTED_64_BIT_ABIS else Build.SUPPORTED_32_BIT_ABIS
    return abis.firstOrNull() in listOf("arm64-v8a", "armeabi-v7a")
}

internal fun revokeAtlasAmapPrivacy(context: Context) {
    if (isAtlasAmapSupported()) {
        runCatching { MapsInitializer.updatePrivacyAgree(context.applicationContext, false) }
        runCatching { ServiceSettings.updatePrivacyAgree(context.applicationContext, false) }
    }
}

@Composable
internal fun AtlasAmapSurface(
    apiKey: String,
    boundary: AtlasMainlandBoundary,
    initialCamera: CameraPosition,
    isSatellite: Boolean,
    isDark: Boolean,
    is3DMode: Boolean,
    topPadding: Int,
    bottomPadding: Int,
    markers: List<AtlasQuestMarker>,
    selectedPlaceId: String?,
    routeWaypoints: List<Pair<Double, Double>>,
    showQuestRoute: Boolean,
    userLocation: LatLng?,
    accent: Int,
    urgent: Int,
    glow: Int,
    onReady: (AtlasMapCamera) -> Unit,
    onCameraMove: () -> Unit,
    onInteraction: () -> Unit,
    onSelectPlace: (String, LatLng) -> Unit,
    onFailure: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val density = LocalDensity.current.density
    val onReadyNow by rememberUpdatedState(onReady)
    val onCameraMoveNow by rememberUpdatedState(onCameraMove)
    val onInteractionNow by rememberUpdatedState(onInteraction)
    val onSelectPlaceNow by rememberUpdatedState(onSelectPlace)
    val onFailureNow by rememberUpdatedState(onFailure)
    var surface by remember { mutableStateOf<AmapSurface?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(IntSize.Zero) }

    AndroidView(
        modifier = modifier.fillMaxSize().onSizeChanged { size = it },
        factory = { context ->
            var mapView: TextureMapView? = null
            try {
                val app = context.applicationContext
                // This view is created only after consent is saved in map settings.
                MapsInitializer.updatePrivacyShow(app, true, true)
                MapsInitializer.updatePrivacyAgree(app, true)
                AMapUtilCoreApi.setCollectInfoEnable(false)
                MapsInitializer.setApiKey(apiKey)
                val coordinates = AmapCoordinates(app, boundary)
                mapView = TextureMapView(context, AMapOptions().camera(coordinates.camera(initialCamera)))
                mapView.onCreate(null)
                val map = checkNotNull(mapView.map)
                map.isMyLocationEnabled = false
                map.uiSettings.apply {
                    isZoomControlsEnabled = false
                    isCompassEnabled = false
                    isScaleControlsEnabled = false
                    isMyLocationButtonEnabled = false
                }
                map.setOnMapTouchListener { if (it.actionMasked == MotionEvent.ACTION_DOWN) onInteractionNow() }
                map.setOnMapLoadedListener {
                    loaded = true
                    onCameraMoveNow()
                }
                map.setOnCameraChangeListener(object : AMap.OnCameraChangeListener {
                    override fun onCameraChange(position: AmapPosition) = onCameraMoveNow()
                    override fun onCameraChangeFinish(position: AmapPosition) = onCameraMoveNow()
                })
                surface = AmapSurface(mapView, map, coordinates)
                mapView
            } catch (_: LinkageError) {
                onFailureNow()
                FrameLayout(context)
            } catch (_: RuntimeException) {
                runCatching { mapView?.onDestroy() }
                onFailureNow()
                FrameLayout(context)
            }
        },
        onRelease = { (it as? TextureMapView)?.onDestroy() }
    )

    val current = surface ?: return
    val map = current.map
    val coordinates = current.coordinates
    DisposableEffect(lifecycle, current) {
        var resumed = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> if (!resumed) {
                    current.view.onResume()
                    resumed = true
                }
                Lifecycle.Event.ON_PAUSE -> if (resumed) {
                    current.view.onPause()
                    resumed = false
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onReadyNow(AtlasAmapCamera(map, coordinates))
        onDispose {
            lifecycle.removeObserver(observer)
            if (resumed) current.view.onPause()
        }
    }
    LaunchedEffect(current, loaded, lifecycle) {
        if (!loaded) {
            lifecycle.currentStateFlow.collectLatest { state ->
                if (state.isAtLeast(Lifecycle.State.RESUMED)) {
                    delay(15_000)
                    if (!loaded && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) onFailureNow()
                }
            }
        }
    }
    LaunchedEffect(current, isSatellite, isDark, is3DMode) {
        map.mapType = when {
            isSatellite -> AMap.MAP_TYPE_SATELLITE
            isDark -> AMap.MAP_TYPE_NIGHT
            else -> AMap.MAP_TYPE_NORMAL
        }
        map.showBuildings(is3DMode)
    }
    LaunchedEffect(current, size, topPadding, bottomPadding) {
        if (size.width > 0 && size.height > 0) {
            val centerY = ((size.height + topPadding - bottomPadding) / 2).coerceIn(0, size.height - 1)
            map.setPointToCenter(size.width / 2, centerY)
            map.uiSettings.setLogoBottomMargin(bottomPadding)
        }
    }

    val fills = remember(isDark, glow, urgent) {
        val strengths = if (isDark) listOf(92, 168, 192) else listOf(78, 152, 174)
        listOf(glow, urgent).associateWith { color -> strengths.map { createFeatheredGeofenceBitmap(color, it) } }
    }
    DisposableEffect(current, markers, selectedPlaceId, density, isDark, accent, urgent, fills) {
        val byId = mutableMapOf<String, AtlasQuestMarker>()
        val overlays = markers.map { marker ->
            val place = marker.place
            val point = coordinates.toAmap(LatLng(place.latitude, place.longitude))
            val selected = place.id == selectedPlaceId
            val isUrgent = marker.highestPriority == TaskPriority.URGENT
            val strength = when {
                marker.isInsideGeofence -> 2
                selected -> 1
                else -> 0
            }
            val pin = map.addMarker(MarkerOptions()
                .position(point)
                .anchor(0.5f, 1f)
                .zIndex(if (selected) 5f else 3f)
                .icon(BitmapDescriptorFactory.fromBitmap(createQuestPinBitmap(
                    density, marker.tasks.size, place.label, selected, marker.isNearestBranchForTag,
                    marker.isInsideGeofence, isDark, if (isUrgent) urgent else accent
                ))))
            if (pin != null) byId[pin.id] = marker
            val fill = fills.getValue(if (isUrgent) urgent else glow)[strength]
            val diameter = place.radiusMeters.coerceAtLeast(18) * 2f
            val halo = map.addGroundOverlay(GroundOverlayOptions()
                .position(point, diameter, diameter)
                .image(BitmapDescriptorFactory.fromBitmap(fill)))
            pin to halo
        }
        map.setOnMarkerClickListener { pin ->
            val marker = byId[pin.id] ?: return@setOnMarkerClickListener false
            val place = marker.place
            onSelectPlaceNow(place.id, LatLng(place.latitude, place.longitude))
            true
        }
        onDispose {
            map.setOnMarkerClickListener(null)
            overlays.forEach { (pin, halo) ->
                pin?.remove()
                halo?.remove()
            }
        }
    }
    DisposableEffect(current, routeWaypoints, showQuestRoute, accent) {
        val route = if (showQuestRoute && routeWaypoints.size >= 2) {
            val points = routeWaypoints.map { (lat, lng) -> coordinates.toAmap(LatLng(lat, lng)) }
            val lineColor = Color.argb(102, Color.red(accent), Color.green(accent), Color.blue(accent))
            map.addPolyline(PolylineOptions().addAll(points).width(5f * density).color(lineColor))
        } else null
        onDispose { route?.remove() }
    }
    val playerIcon = remember(current, density, accent) {
        BitmapDescriptorFactory.fromBitmap(createPlayerDotBitmap(density, accent))
    }
    var player by remember(current) { mutableStateOf<Marker?>(null) }
    LaunchedEffect(current, playerIcon, userLocation) {
        if (userLocation == null) {
            player?.remove()
            player = null
        } else {
            val point = coordinates.toAmap(userLocation)
            val existing = player
            if (existing == null) {
                player = map.addMarker(MarkerOptions().position(point).anchor(0.5f, 0.5f).icon(playerIcon))
            } else {
                existing.position = point
                existing.setIcon(playerIcon)
            }
        }
    }
}

private data class AmapSurface(val view: TextureMapView, val map: AMap, val coordinates: AmapCoordinates)

private class AtlasAmapCamera(private val map: AMap, private val coordinates: AmapCoordinates) : AtlasMapCamera {
    override val position: CameraPosition
        get() = map.cameraPosition.let {
            CameraPosition(coordinates.toWgs(it.target), it.zoom, it.tilt, it.bearing)
        }

    override fun move(position: CameraPosition) {
        map.moveCamera(CameraUpdateFactory.newCameraPosition(coordinates.camera(position)))
    }

    override fun animate(position: CameraPosition, durationMs: Int) {
        map.animateCamera(CameraUpdateFactory.newCameraPosition(coordinates.camera(position)), durationMs.toLong(), null)
    }

    override fun projection(): ((LatLng) -> Offset?)? {
        val projection = map.projection ?: return null
        return { point ->
            projection.toScreenLocation(coordinates.toAmap(point))?.let { Offset(it.x.toFloat(), it.y.toFloat()) }
        }
    }
}

internal class AmapCoordinates(context: Context, private val boundary: AtlasMainlandBoundary) {
    private val converter = CoordinateConverter(context).from(CoordinateConverter.CoordType.GPS)
    private val cache = LruCache<LatLng, AmapLatLng>(96)

    fun toAmap(point: LatLng): AmapLatLng {
        cache.get(point)?.let { return it }
        val raw = AmapLatLng(point.latitude, point.longitude)
        val mapped = if (boundary.contains(point)) convert(raw) else raw
        cache.put(point, mapped)
        return mapped
    }

    fun toWgs(point: AmapLatLng): LatLng {
        val raw = LatLng(point.latitude, point.longitude)
        // Outside mainland China the map displays unshifted WGS84 coordinates.
        if (!boundary.contains(raw)) return raw
        var estimate = raw
        // AMap converts WGS84 to GCJ-02. Invert that transform for the shared camera.
        repeat(3) {
            val converted = convert(AmapLatLng(estimate.latitude, estimate.longitude))
            estimate = LatLng(
                estimate.latitude + point.latitude - converted.latitude,
                estimate.longitude + point.longitude - converted.longitude
            )
        }
        return estimate.takeIf(boundary::contains) ?: raw
    }

    private fun convert(point: AmapLatLng): AmapLatLng = converter.coord(point).convert() ?: point

    fun camera(position: CameraPosition): AmapPosition =
        AmapPosition(toAmap(position.target), position.zoom, position.tilt, position.bearing)
}
