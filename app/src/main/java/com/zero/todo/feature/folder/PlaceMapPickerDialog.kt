package com.zero.todo.feature.folder

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.runtime.saveable.rememberSaveable
import kotlin.math.*
import android.os.Bundle
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddLocationAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.gms.maps.GoogleMapOptions
import com.google.android.gms.maps.MapView
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MapStyleOptions
import com.zero.todo.BuildConfig
import com.zero.todo.R
import com.zero.todo.core.designsystem.ZeroCardShape
import com.zero.todo.core.designsystem.ZeroTheme
import com.zero.todo.core.designsystem.hairlineBorder
import com.zero.todo.domain.model.AtlasMapProvider
import com.zero.todo.domain.model.AtlasMapSettings
import com.zero.todo.feature.execute.AtlasAmapSurface
import com.zero.todo.feature.execute.AtlasGoogleMapCamera
import com.zero.todo.feature.execute.AtlasMainlandBoundary
import com.zero.todo.feature.execute.AtlasMapCamera
import com.zero.todo.feature.execute.AtlasMapStyles
import com.zero.todo.feature.execute.AtlasMapboxSurface
import com.zero.todo.feature.execute.isAtlasAmapSupported
import com.zero.todo.feature.execute.labelRes
import kotlinx.coroutines.delay

@Composable
internal fun PlaceMapPickerDialog(
    settings: AtlasMapSettings,
    darkTheme: Boolean,
    boundary: AtlasMainlandBoundary?,
    initialPoint: LatLng?,
    userPoint: LatLng?,
    onSetUp: (AtlasMapProvider) -> Unit,
    initialRadius: Int,
    onSelect: (LatLng, Int) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = ZeroTheme.colors
    var radius by rememberSaveable(initialRadius) { mutableIntStateOf(initialRadius) }
    val starter = remember(initialPoint) {
        CameraPosition.fromLatLngZoom(
            initialPoint ?: if (settings.provider == AtlasMapProvider.AMAP) LatLng(35.0, 105.0) else LatLng(20.0, 0.0),
            if (initialPoint == null) 3f else 16f
        )
    }
    var settled by remember(starter) { mutableStateOf(starter) }
    val inMainland = boundary?.let { it.contains(settled.target) || (userPoint != null && it.contains(userPoint)) } == true
    val provider = if (settings.prefersAmap(inMainland)) AtlasMapProvider.AMAP else settings.provider
    val supportsAmap = remember { isAtlasAmapSupported() }
    val amapKey = settings.effectiveAmapKey(BuildConfig.AMAP_API_KEY)
    val needsSetup = when (provider) {
        AtlasMapProvider.AMAP -> !supportsAmap || amapKey == null || !settings.amapPrivacyAccepted
        AtlasMapProvider.MAPBOX -> !settings.useMapbox
        AtlasMapProvider.GOOGLE_MAPS -> false
    }
    var failedAmap by remember(amapKey, provider) { mutableStateOf(false) }
    var camera by remember(provider, amapKey, settings.mapboxToken, needsSetup, failedAmap) {
        mutableStateOf<AtlasMapCamera?>(null)
    }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(camera, tick) {
        delay(280)
        camera?.let { settled = it.position }
    }
    val initialCamera = remember(provider, needsSetup, failedAmap) { settled }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().clip(ZeroCardShape).background(colors.surfaceElevated)
                .hairlineBorder(shape = ZeroCardShape),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp)) {
                Text(stringResource(R.string.place_pick_on_map), style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(provider.labelRes), style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                    RadiusPicker(radius) { radius = it }
                }
            }
            Box(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(min = 180.dp, max = 360.dp)
                    .background(colors.background),
                contentAlignment = Alignment.Center
            ) {
                when {
                    needsSetup -> TextButton(onClick = { onSetUp(provider) }) {
                        Text(stringResource(R.string.map_settings_configure_provider, stringResource(provider.labelRes)))
                    }
                    failedAmap -> TextButton(onClick = { failedAmap = false }) {
                        Text(stringResource(R.string.atlas_amap_retry))
                    }
                    provider == AtlasMapProvider.AMAP && boundary != null -> key(amapKey) {
                        AtlasAmapSurface(
                            apiKey = checkNotNull(amapKey),
                            boundary = boundary,
                            initialCamera = initialCamera,
                            isSatellite = false,
                            isDark = darkTheme,
                            is3DMode = false,
                            topPadding = 0,
                            bottomPadding = 0,
                            markers = emptyList(),
                            selectedPlaceId = null,
                            routeWaypoints = emptyList(),
                            showQuestRoute = false,
                            userLocation = null,
                            accent = colors.accent.toArgb(),
                            urgent = colors.accent.toArgb(),
                            glow = colors.accent.toArgb(),
                            onReady = { camera = it },
                            onCameraMove = { tick++ },
                            onInteraction = {},
                            onSelectPlace = { _, _ -> },
                            onFailure = { failedAmap = true }
                        )
                    }
                    provider == AtlasMapProvider.MAPBOX -> key(settings.mapboxToken) {
                        AtlasMapboxSurface(
                            accessToken = settings.mapboxToken,
                            initialCamera = initialCamera,
                            mapStyle = settings.mapboxStyle,
                            isDark = darkTheme,
                            is3DMode = false,
                            topPadding = 0,
                            bottomPadding = 0,
                            markers = emptyList(),
                            selectedPlaceId = null,
                            routeWaypoints = emptyList(),
                            showQuestRoute = false,
                            userLocation = null,
                            compassBearing = 0f,
                            accentArgb = colors.accent.toArgb(),
                            urgentArgb = colors.accent.toArgb(),
                            glowArgb = colors.accent.toArgb(),
                            onReady = { camera = it },
                            onCameraMove = { tick++ },
                            onInteraction = {},
                            onSelectPlace = { _, _ -> }
                        )
                    }
                    provider == AtlasMapProvider.GOOGLE_MAPS -> GooglePlaceMap(
                        initialCamera = initialCamera,
                        darkTheme = darkTheme,
                        onReady = { camera = it },
                        onCameraMove = { tick++ }
                    )
                }
                if (camera != null) {
                    val map = camera
                    val pixels = remember(map, tick, radius) {
                        map?.let { radiusInPixels(it, radius) }
                    }
                    if (pixels != null) Canvas(Modifier.fillMaxSize()) {
                        drawCircle(colors.accent.copy(alpha = 0.16f), pixels)
                        drawCircle(colors.accent, pixels, style = Stroke(1.5.dp.toPx()))
                    }
                    Icon(
                        Icons.Rounded.AddLocationAlt,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }
            Row(
                modifier = Modifier.align(Alignment.End).padding(end = 8.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 44.dp)) {
                    Text(stringResource(R.string.action_cancel))
                }
                TextButton(
                    enabled = camera != null,
                    onClick = { camera?.position?.target?.let { onSelect(it, radius) } },
                    modifier = Modifier.heightIn(min = 44.dp)
                ) {
                    Text(stringResource(R.string.place_use_map_point))
                }
            }
        }
    }
}

@Composable
private fun GooglePlaceMap(
    initialCamera: CameraPosition,
    darkTheme: Boolean,
    onReady: (AtlasMapCamera) -> Unit,
    onCameraMove: () -> Unit
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val ready by rememberUpdatedState(onReady)
    val moved by rememberUpdatedState(onCameraMove)
    var view by remember { mutableStateOf<MapView?>(null) }
    AndroidView(
        factory = { context ->
            MapView(context, GoogleMapOptions().camera(initialCamera)).also {
                it.onCreate(Bundle())
                view = it
            }
        },
        onRelease = { it.onDestroy() },
        modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 360.dp)
    )
    view?.let { mapView ->
        DisposableEffect(mapView, lifecycle) {
            var active = true
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> mapView.onStart()
                    Lifecycle.Event.ON_RESUME -> mapView.onResume()
                    Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                    Lifecycle.Event.ON_STOP -> mapView.onStop()
                    else -> Unit
                }
            }
            lifecycle.addObserver(observer)
            mapView.getMapAsync { map ->
                if (active) {
                    val style = if (darkTheme) AtlasMapStyles.OBSIDIAN_DARK_STYLE_JSON else AtlasMapStyles.COOL_PAPER_LIGHT_STYLE_JSON
                    map.setMapStyle(MapStyleOptions(style))
                    map.uiSettings.apply {
                        isMapToolbarEnabled = false
                        isTiltGesturesEnabled = false
                        isRotateGesturesEnabled = false
                    }
                    map.setOnCameraIdleListener { moved() }
                    ready(AtlasGoogleMapCamera(map))
                }
            }
            onDispose {
                active = false
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onPause()
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStop()
                lifecycle.removeObserver(observer)
            }
        }
    }
}

// At zero tilt the projected distance to a point due east gives the fence radius in screen pixels.
private fun radiusInPixels(camera: AtlasMapCamera, radius: Int): Float? {
    val project = camera.projection() ?: return null
    val point = camera.position.target
    val lat = Math.toRadians(point.latitude)
    val arc = radius / 6371008.8
    val edge = LatLng(Math.toDegrees(asin(sin(lat) * cos(arc))),
        point.longitude + Math.toDegrees(atan2(sin(arc), cos(lat) * cos(arc))))
    val center = project(point) ?: return null
    val projectedEdge = project(edge) ?: return null
    return (projectedEdge - center).getDistance().takeIf { it.isFinite() && it > 0f }
}
