package com.zero.todo.feature.execute

import com.zero.todo.core.designsystem.ZeroActionPill
import com.zero.todo.core.designsystem.ZeroActionPillStyle
import com.zero.todo.core.designsystem.ZeroDimens
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import android.Manifest
import com.zero.todo.core.common.ZeroDateFormatter
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.saveable.rememberSaveable
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.GoogleMapOptions
import com.google.android.gms.maps.MapView
import com.google.android.gms.maps.MapsInitializer
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.GroundOverlay
import com.google.android.gms.maps.model.GroundOverlayOptions
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import com.zero.todo.R
import com.zero.todo.BuildConfig
import com.zero.todo.core.designsystem.ZeroCapsuleShape
import com.zero.todo.core.designsystem.ZeroSmallShape
import com.zero.todo.core.designsystem.ZeroTheme
import com.zero.todo.core.designsystem.hairlineBorder
import com.zero.todo.core.designsystem.rememberZeroHaptics
import com.zero.todo.core.geofence.PlaceSearchEngine
import com.zero.todo.domain.model.AtlasMapProvider
import com.zero.todo.domain.model.TaskItem
import com.zero.todo.domain.model.TaskPriority
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.pow

private const val PLAYER_MARKER_TAG = "__zero_player__"
private const val ATLAS_LOCATION_GRACE_MS = 2_500L
private const val ATLAS_HOLD_DURATION_MS = 300L
private const val ATLAS_HOLD_PROGRESS_INTERVAL_MS = 16L

private data class AtlasShockwave(
    val id: Long,
    val lat: Double,
    val lng: Double
)

@Composable
fun AtlasThemeView(
    state: ExecuteUiState,
    isMapDark: Boolean = state.isDarkTheme,
    onToggleMapDark: () -> Unit = {},
    bottomModeBarHeight: Dp = 64.dp,
    isQuickInputExpanded: Boolean = false,
    onToggleQuickInput: () -> Unit = {},
    onOpenTriage: () -> Unit = {},
    onOpenThemePicker: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenMapSettings: () -> Unit = {},
    onCompleteTask: (TaskItem) -> Unit,
    onOpenTaskDetail: (TaskItem) -> Unit,
    onSwitchToVault: () -> Unit,
    modifier: Modifier = Modifier,
    bottomPanel: @Composable () -> Unit = {}
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptics = rememberZeroHaptics()
    val colors = ZeroTheme.colors
    val scope = rememberCoroutineScope()

    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        )
    }
    var userLocation by remember { mutableStateOf<LatLng?>(null) }
    val userLat = userLocation?.latitude
    val userLng = userLocation?.longitude
    var waitingForInitialLocation by remember { mutableStateOf(hasLocationPermission) }
    LaunchedEffect(waitingForInitialLocation, userLocation) {
        if (!waitingForInitialLocation) return@LaunchedEffect
        if (userLocation == null) delay(ATLAS_LOCATION_GRACE_MS)
        waitingForInitialLocation = false
    }
    var compassBearing by remember { mutableFloatStateOf(0f) }

    var is3DMode by remember { mutableStateOf(true) }
    var showQuestRoute by remember { mutableStateOf(true) }
    var showOnlyToday by rememberSaveable { mutableStateOf(false) }
    var selectedPlaceId by remember { mutableStateOf<String?>(null) }
    var focusedTaskIdxInPlace by remember(selectedPlaceId) { mutableIntStateOf(0) }
    var showAnywhereSheet by remember { mutableStateOf(false) }
    var lastNowTaskRequest by rememberSaveable { mutableStateOf<Long?>(null) }
    var requestedMarkerTask by remember { mutableStateOf<String?>(null) }

    var cameraMoveTick by remember { mutableLongStateOf(0L) }

    // 60fps Organic Breathing & Spatial Choreography states
    var chromeEntered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { chromeEntered = true }
    val chromeMotion by animateFloatAsState(
        targetValue = if (chromeEntered) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = 360f),
        label = "atlas_chrome_spring"
    )
    var activeHoldProgress by remember { mutableFloatStateOf(0f) }
    var shockwaveEvent by remember { mutableStateOf<AtlasShockwave?>(null) }
    val shockwaveProgress = remember { Animatable(0f) }
    LaunchedEffect(shockwaveEvent?.id) {
        if (shockwaveEvent != null) {
            shockwaveProgress.snapTo(0f)
            shockwaveProgress.animateTo(1f, tween(durationMillis = 880, easing = FastOutSlowInEasing))
            shockwaveEvent = null
        }
    }

    val sineEase = remember { CubicBezierEasing(0.37f, 0f, 0.63f, 1f) }
    val motionTransition = rememberInfiniteTransition(label = "atlas_spatial_motion")
    val breathePhase by motionTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = sineEase),
            repeatMode = RepeatMode.Reverse
        ),
        label = "atlas_breathe_phase"
    )
    val streamPhase by motionTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "atlas_stream_phase"
    )
    val statusDotPulse by motionTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "atlas_status_dot"
    )

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        hasLocationPermission = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
    }

    // Live GPS updates
    @SuppressLint("MissingPermission")
    DisposableEffect(hasLocationPermission) {
        if (!hasLocationPermission) return@DisposableEffect onDispose {}

        val initJob = scope.launch {
            PlaceSearchEngine.fetchCurrentLocation(context)?.let { (lat, lng) ->
                if (userLocation == null) userLocation = LatLng(lat, lng)
            }
        }

        val gmsAvailable = runCatching {
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
        }.getOrDefault(false)

        var gmsClient: com.google.android.gms.location.FusedLocationProviderClient? = null
        var gmsCallback: LocationCallback? = null
        var lm: LocationManager? = null
        var lmListener: LocationListener? = null

        if (gmsAvailable) {
            val client = LocationServices.getFusedLocationProviderClient(context)
            val callback = object : LocationCallback() {
                override fun onLocationResult(result: LocationResult) {
                    val loc = result.lastLocation ?: return
                    userLocation = LatLng(loc.latitude, loc.longitude)
                }
            }
            val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 4_000L)
                .setMinUpdateIntervalMillis(2_000L)
                .setMinUpdateDistanceMeters(4f)
                .build()
            runCatching {
                client.requestLocationUpdates(request, callback, Looper.getMainLooper())
            }
            gmsClient = client
            gmsCallback = callback
        } else {
            val manager = context.getSystemService(LocationManager::class.java)
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    userLocation = LatLng(location.latitude, location.longitude)
                }
            }
            listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).forEach { provider ->
                runCatching {
                    manager?.requestLocationUpdates(provider, 4_000L, 4f, listener, Looper.getMainLooper())
                }
            }
            lm = manager
            lmListener = listener
        }

        onDispose {
            initJob.cancel()
            if (gmsClient != null && gmsCallback != null) {
                runCatching { gmsClient.removeLocationUpdates(gmsCallback) }
            }
            if (lm != null && lmListener != null) {
                runCatching { lm.removeUpdates(lmListener) }
            }
        }
    }

    // Smooth azimuth compass for directional sector
    DisposableEffect(Unit) {
        val sensorManager = context.getSystemService(SensorManager::class.java)
        val rotationSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (sensorManager == null || rotationSensor == null) {
            return@DisposableEffect onDispose {}
        }
        val rotMatrix = FloatArray(9)
        val orientation = FloatArray(3)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                if (event.sensor.type != Sensor.TYPE_ROTATION_VECTOR) return
                SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                SensorManager.getOrientation(rotMatrix, orientation)
                val deg = ((Math.toDegrees(orientation[0].toDouble()).toFloat() + 360f) % 360f)
                val diff = abs(deg - compassBearing).let { if (it > 180f) 360f - it else it }
                if (diff >= 5f) {
                    compassBearing = deg
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        sensorManager.registerListener(listener, rotationSensor, SensorManager.SENSOR_DELAY_UI)
        onDispose {
            sensorManager.unregisterListener(listener)
        }
    }

    val snapshot = remember(
        state.allActiveTasks,
        state.todayActionTaskIds,
        state.nowTaskRequest,
        showOnlyToday,
        state.tagsWithCounts,
        state.tagPathById,
        state.runwayQueue,
        userLat,
        userLng
    ) {
        AtlasQuestBuilder.build(
            allActiveTasks = if (showOnlyToday) {
                state.allActiveTasks.filter { it.id in state.todayActionTaskIds || it.id == state.nowTaskRequest?.taskId }
            } else {
                state.allActiveTasks
            },
            tagsWithCounts = state.tagsWithCounts,
            tagPathById = state.tagPathById,
            runwayQueue = if (showOnlyToday) {
                state.runwayQueue.filter { it.id in state.todayActionTaskIds || it.id == state.nowTaskRequest?.taskId }
            } else {
                state.runwayQueue
            },
            userLat = userLat,
            userLng = userLng
        )
    }

    LaunchedEffect(state.nowTaskRequest, snapshot.markers, snapshot.anywhereTasks) {
        val request = state.nowTaskRequest ?: return@LaunchedEffect
        if (lastNowTaskRequest == request.requestId) return@LaunchedEffect
        val marker = snapshot.markers.firstOrNull { place -> place.tasks.any { it.id == request.taskId } }
        if (marker != null) {
            requestedMarkerTask = request.taskId
            selectedPlaceId = marker.place.id
            lastNowTaskRequest = request.requestId
        } else if (snapshot.anywhereTasks.any { it.id == request.taskId }) {
            showAnywhereSheet = true
            lastNowTaskRequest = request.requestId
        }
    }

    val selectedMarker = remember(snapshot.markers, selectedPlaceId) {
        snapshot.markers.firstOrNull { it.place.id == selectedPlaceId }
            ?: snapshot.markers.firstOrNull()
    }
    LaunchedEffect(snapshot.markers) {
        if (selectedPlaceId != null && snapshot.markers.none { it.place.id == selectedPlaceId }) {
            selectedPlaceId = snapshot.markers.firstOrNull()?.place?.id
        }
    }

    val taskLocation = snapshot.markers.firstOrNull()?.place?.let { LatLng(it.latitude, it.longitude) }
    val startupTarget = atlasStartupCameraTarget(userLocation, taskLocation, waitingForInitialLocation)
    val initialTarget = if (startupTarget != null) remember { startupTarget } else null
    var settledCamera by remember { mutableStateOf<CameraPosition?>(null) }
    val amapSupported = remember { isAtlasAmapSupported() }
    val boundary by rememberMainlandBoundary()
    val regionTarget = settledCamera?.target ?: startupTarget?.point
    val userInMainland = userLocation?.let { boundary?.contains(it) } == true
    val cameraInMainland = regionTarget?.let { boundary?.contains(it) } == true
    val wantsAmap = state.atlasMapSettings.prefersAmap(userInMainland || cameraInMainland)
    val amapKey = state.atlasMapSettings.effectiveAmapKey(BuildConfig.AMAP_API_KEY).takeIf { amapSupported }
    var failedAmapKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(wantsAmap, amapKey) {
        if (!wantsAmap || amapKey != failedAmapKey) failedAmapKey = null
    }
    val amapStatus = atlasAmapStatus(wantsAmap, amapKey, state.atlasMapSettings.amapPrivacyAccepted, failedAmapKey)
    val activeAmapKey = amapKey.takeIf { amapStatus == AtlasAmapStatus.READY }
    val mapboxToken = state.atlasMapSettings.mapboxToken.takeIf {
        activeAmapKey == null && state.atlasMapSettings.useMapbox
    }
    val amapAction = when (amapStatus) {
        AtlasAmapStatus.SETUP -> R.string.atlas_amap_setup
        AtlasAmapStatus.RETRY -> R.string.atlas_amap_retry
        else -> null
    }

    var googleMapRef by remember(mapboxToken, activeAmapKey) { mutableStateOf<GoogleMap?>(null) }
    var mapboxCamera by remember(mapboxToken) { mutableStateOf<AtlasMapCamera?>(null) }
    var amapCamera by remember(activeAmapKey) { mutableStateOf<AtlasMapCamera?>(null) }
    val googleCamera = remember(googleMapRef) { googleMapRef?.let(::AtlasGoogleMapCamera) }
    val mapCamera = when {
        activeAmapKey != null -> amapCamera
        mapboxToken != null -> mapboxCamera
        else -> googleCamera
    }
    var playerMarkerRef by remember(googleMapRef) { mutableStateOf<Marker?>(null) }
    var headingOverlayRef by remember(googleMapRef) { mutableStateOf<GroundOverlay?>(null) }

    val initialCamera = if (initialTarget != null) {
        remember(mapboxToken, activeAmapKey, initialTarget) {
            settledCamera ?: (startupTarget ?: initialTarget).cameraPosition(is3DMode)
        }
    } else null
    val showGoogleMap = state.atlasMapSettings.provider != AtlasMapProvider.AMAP &&
        mapboxToken == null && activeAmapKey == null
    val mapView = if (showGoogleMap && initialCamera != null) {
        remember(initialCamera) {
            runCatching { MapsInitializer.initialize(context, MapsInitializer.Renderer.LATEST) {} }
            MapView(context, GoogleMapOptions().camera(initialCamera))
        }
    } else {
        null
    }
    var appliedCameraSource by remember(initialTarget) { mutableStateOf(initialTarget?.source) }
    var applied3DMode by remember(initialTarget) { mutableStateOf(is3DMode) }
    var hasCameraInteraction by remember(initialTarget) { mutableStateOf(false) }

    LaunchedEffect(mapCamera, boundary) {
        val camera = mapCamera ?: return@LaunchedEffect
        // Camera change events also arrive during pans and animations. Hand off when the position settles.
        snapshotFlow { cameraMoveTick }.drop(1).collectLatest {
            delay(250)
            runCatching { camera.position }.getOrNull()?.let { settledCamera = it }
        }
    }

    DisposableEffect(lifecycleOwner, mapView) {
        if (mapView == null) return@DisposableEffect onDispose {}
        var stage = 0
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_CREATE -> if (stage < 1) {
                    mapView.onCreate(Bundle())
                    stage = 1
                }
                Lifecycle.Event.ON_START -> {
                    if (stage < 1) {
                        mapView.onCreate(Bundle())
                        stage = 1
                    }
                    if (stage < 2) {
                        mapView.onStart()
                        stage = 2
                    }
                }
                Lifecycle.Event.ON_RESUME -> {
                    if (stage < 1) {
                        mapView.onCreate(Bundle())
                        stage = 1
                    }
                    if (stage < 2) {
                        mapView.onStart()
                        stage = 2
                    }
                    if (stage < 3) {
                        mapView.onResume()
                        stage = 3
                    }
                }
                Lifecycle.Event.ON_PAUSE -> if (stage >= 3) {
                    mapView.onPause()
                    stage = 2
                }
                Lifecycle.Event.ON_STOP -> if (stage >= 2) {
                    mapView.onStop()
                    stage = 1
                }
                Lifecycle.Event.ON_DESTROY -> if (stage >= 1) {
                    mapView.onDestroy()
                    stage = 0
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (stage >= 3) mapView.onPause()
            if (stage >= 2) mapView.onStop()
            if (stage >= 1) mapView.onDestroy()
            googleMapRef = null
        }
    }

    LaunchedEffect(googleMapRef, isMapDark) {
        val gMap = googleMapRef ?: return@LaunchedEffect
        val json = if (isMapDark) AtlasMapStyles.OBSIDIAN_DARK_STYLE_JSON else AtlasMapStyles.COOL_PAPER_LIGHT_STYLE_JSON
        runCatching { gMap.setMapStyle(MapStyleOptions(json)) }
    }

    fun animateCameraTo(
        lat: Double,
        lng: Double,
        zoom: Float? = null,
        orbitParallax: Boolean = false
    ) {
        val camera = mapCamera ?: return
        hasCameraInteraction = true
        val targetZoom = zoom ?: if (is3DMode) 17.2f else 15.2f
        val curBearing = camera.position.bearing
        val targetBearing = when {
            !is3DMode -> 0f
            orbitParallax -> (curBearing + 14f) % 360f
            else -> 22f
        }
        val cam = CameraPosition.Builder()
            .target(LatLng(lat, lng))
            .zoom(targetZoom)
            .tilt(if (is3DMode) 62f else 0f)
            .bearing(targetBearing)
            .build()
        camera.animate(cam, if (orbitParallax) 650 else 480)
    }

    LaunchedEffect(mapCamera, userLocation, taskLocation, waitingForInitialLocation, is3DMode) {
        val camera = mapCamera ?: return@LaunchedEffect
        // Upgrade a fallback once a better target arrives, unless the user has taken over the map.
        val target = if (hasCameraInteraction) null else atlasStartupCameraTarget(
            userLocation, taskLocation, waitingForInitialLocation, appliedCameraSource
        )
        if (target != null) {
            camera.move(target.cameraPosition(is3DMode))
            appliedCameraSource = target.source
        } else if (applied3DMode != is3DMode) {
            val cur = camera.position
            val updated = CameraPosition.Builder(cur)
                .tilt(if (is3DMode) 62f else 0f)
                .bearing(if (is3DMode && cur.bearing == 0f) 22f else if (!is3DMode) 0f else cur.bearing)
                .zoom(if (is3DMode) cur.zoom.coerceAtLeast(16.7f) else cur.zoom.coerceAtMost(15.6f))
                .build()
            camera.animate(updated, 420)
        }
        applied3DMode = is3DMode
    }

    val accentArgb = colors.accent.toArgb()
    val urgentArgb = colors.priorityUrgent.toArgb()

    // Cached pixel-smooth deeper Gaussian glow bitmaps created only after GoogleMap initializes
    val deepGlowArgb = 0xFFE54300.toInt()
    val geofenceBitmaps = remember(googleMapRef, accentArgb, urgentArgb, isMapDark) {
        if (googleMapRef == null) {
            null
        } else {
            val insideAlpha = if (isMapDark) 192 else 174
            val selectedAlpha = if (isMapDark) 168 else 152
            val normalAlpha = if (isMapDark) 92 else 78
            mapOf(
                (accentArgb to 2) to createFeatheredGeofenceBitmap(deepGlowArgb, insideAlpha),
                (accentArgb to 1) to createFeatheredGeofenceBitmap(deepGlowArgb, selectedAlpha),
                (accentArgb to 0) to createFeatheredGeofenceBitmap(deepGlowArgb, normalAlpha),
                (urgentArgb to 2) to createFeatheredGeofenceBitmap(urgentArgb, insideAlpha),
                (urgentArgb to 1) to createFeatheredGeofenceBitmap(urgentArgb, selectedAlpha),
                (urgentArgb to 0) to createFeatheredGeofenceBitmap(urgentArgb, normalAlpha)
            ).mapValues { (_, bitmap) -> BitmapDescriptorFactory.fromBitmap(bitmap) }
        }
    }
    val headingSpotlightBitmap = remember(googleMapRef, accentArgb, isMapDark) {
        googleMapRef?.let {
            BitmapDescriptorFactory.fromBitmap(createFeatheredHeadingBitmap(deepGlowArgb, if (isMapDark) 132 else 110))
        }
    }

    // Effect 1: Seamless continuous-gradient 3D geofence GroundOverlays & architectural pins
    LaunchedEffect(
        googleMapRef,
        snapshot,
        selectedMarker?.place?.id,
        isMapDark,
        accentArgb,
        geofenceBitmaps
    ) {
        val gMap = googleMapRef ?: return@LaunchedEffect
        val bitmapCache = geofenceBitmaps ?: return@LaunchedEffect
        gMap.clear()
        playerMarkerRef = null
        headingOverlayRef = null

        snapshot.markers.forEach { qMarker ->
            val isSelected = qMarker.place.id == selectedMarker?.place?.id
            val center = LatLng(qMarker.place.latitude, qMarker.place.longitude)
            val baseColor = if (qMarker.highestPriority == TaskPriority.URGENT) urgentArgb else accentArgb
            val tier = when {
                qMarker.isInsideGeofence -> 2
                isSelected -> 1
                else -> 0
            }
            bitmapCache[baseColor to tier]?.let { glowDesc ->
                val diameterMeters = (qMarker.place.radiusMeters * 2f).coerceAtLeast(36f)
                gMap.addGroundOverlay(
                    GroundOverlayOptions()
                        .position(center, diameterMeters)
                        .image(glowDesc)
                        .zIndex(1f)
                )
            }

            val pinIcon = createQuestPinBitmap(
                density = context.resources.displayMetrics.density,
                count = qMarker.tasks.size,
                label = qMarker.place.label,
                isSelected = isSelected,
                isNearest = qMarker.isNearestBranchForTag,
                isInside = qMarker.isInsideGeofence,
                isMapDark = isMapDark,
                accentColor = baseColor
            )
            gMap.addMarker(
                MarkerOptions()
                    .position(center)
                    .icon(BitmapDescriptorFactory.fromBitmap(pinIcon))
                    .anchor(0.5f, 1.0f)
                    .alpha(if (isSelected || qMarker.isNearestBranchForTag || qMarker.isInsideGeofence) 1f else 0.84f)
                    .zIndex(if (isSelected) 5f else 3f)
            )?.apply {
                tag = qMarker.place.id
            }
        }
        cameraMoveTick++
    }

    // Effect 2: In-place Player Dot & pixel-smooth 3D directional spotlight GroundOverlay
    LaunchedEffect(
        googleMapRef,
        userLat,
        userLng,
        compassBearing,
        isMapDark,
        accentArgb,
        headingSpotlightBitmap,
        snapshot,
        selectedMarker?.place?.id
    ) {
        val gMap = googleMapRef ?: return@LaunchedEffect
        val pLat = userLat ?: return@LaunchedEffect
        val pLng = userLng ?: return@LaunchedEffect
        val playerLatLng = LatLng(pLat, pLng)

        val spotlightDesc = headingSpotlightBitmap
        if (spotlightDesc != null) {
            val existingSpotlight = headingOverlayRef
            if (existingSpotlight == null) {
                headingOverlayRef = gMap.addGroundOverlay(
                    GroundOverlayOptions()
                        .position(playerLatLng, 130f)
                        .anchor(0.5f, 0.5f)
                        .bearing(compassBearing)
                        .image(spotlightDesc)
                        .zIndex(4f)
                )
            } else {
                existingSpotlight.setPosition(playerLatLng)
                existingSpotlight.bearing = compassBearing
            }
        }

        val playerBitmap = createPlayerDotBitmap(
            density = context.resources.displayMetrics.density,
            accentColor = accentArgb
        )
        val playerIcon = BitmapDescriptorFactory.fromBitmap(playerBitmap)
        val existingMarker = playerMarkerRef
        if (existingMarker == null) {
            playerMarkerRef = gMap.addMarker(
                MarkerOptions()
                    .position(playerLatLng)
                    .icon(playerIcon)
                    .anchor(0.5f, 0.5f)
                    .zIndex(6f)
            )?.apply {
                tag = PLAYER_MARKER_TAG
            }
        } else {
            existingMarker.position = playerLatLng
            existingMarker.setIcon(playerIcon)
        }
        cameraMoveTick++
    }

    val surfaceBg = if (isMapDark) Color(0xEB12151D) else Color(0xF5FFFFFF)
    val surfaceBorder = if (isMapDark) Color.White.copy(alpha = 0.11f) else Color.Black.copy(alpha = 0.08f)
    val primaryText = if (isMapDark) Color(0xFFF3F4F6) else Color(0xFF111827)
    val secondaryText = if (isMapDark) Color(0xFF9CA3AF) else Color(0xFF6B7280)

    var toolbarHeightPx by remember { mutableIntStateOf(0) }
    var bottomContentHeightPx by remember { mutableIntStateOf(0) }
    val bottomChromeOffset = bottomModeBarHeight + 8.dp

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWideScreen = maxWidth >= 600.dp
        val statusTopPx = WindowInsets.safeDrawing.getTop(density)
        val navBottomPx = WindowInsets.navigationBars.getBottom(density)
        val mapTopPadPx = toolbarHeightPx + statusTopPx
        val mapBottomPadPx = with(density) {
            val desiredPadding = (bottomChromeOffset + 10.dp).roundToPx() + navBottomPx + bottomContentHeightPx
            val availablePadding = (constraints.maxHeight - mapTopPadPx - 48.dp.roundToPx()).coerceAtLeast(0)
            desiredPadding.coerceAtMost(availablePadding)
        }
        LaunchedEffect(googleMapRef, mapTopPadPx, mapBottomPadPx) {
            googleMapRef?.setPadding(0, mapTopPadPx, 0, mapBottomPadPx)
        }

        // 1. 3D map surface
        val mainlandBoundary = boundary
        if (activeAmapKey != null && initialCamera != null && mainlandBoundary != null) {
            key(activeAmapKey) {
                AtlasAmapSurface(
                    apiKey = activeAmapKey,
                    boundary = mainlandBoundary,
                    initialCamera = initialCamera,
                    isSatellite = false,
                    isDark = isMapDark,
                    is3DMode = is3DMode,
                    topPadding = mapTopPadPx,
                    bottomPadding = mapBottomPadPx,
                    markers = snapshot.markers,
                    selectedPlaceId = selectedMarker?.place?.id,
                    routeWaypoints = snapshot.routeWaypoints,
                    showQuestRoute = showQuestRoute,
                    userLocation = userLocation,
                    accent = accentArgb,
                    urgent = urgentArgb,
                    glow = deepGlowArgb,
                    onReady = { amapCamera = it },
                    onCameraMove = { cameraMoveTick++ },
                    onInteraction = { hasCameraInteraction = true },
                    onSelectPlace = { id, point ->
                        haptics.reorderTick()
                        selectedPlaceId = id
                        animateCameraTo(point.latitude, point.longitude, orbitParallax = true)
                    },
                    onFailure = { failedAmapKey = activeAmapKey }
                )
            }
        } else if (mapboxToken != null && initialCamera != null) {
            key(mapboxToken) {
                AtlasMapboxSurface(
                    accessToken = mapboxToken,
                    initialCamera = initialCamera,
                    mapStyle = state.atlasMapSettings.mapboxStyle,
                    isDark = isMapDark,
                    is3DMode = is3DMode,
                    topPadding = mapTopPadPx,
                    bottomPadding = mapBottomPadPx,
                    markers = snapshot.markers,
                    selectedPlaceId = selectedMarker?.place?.id,
                    routeWaypoints = snapshot.routeWaypoints,
                    showQuestRoute = showQuestRoute,
                    userLocation = userLocation,
                    compassBearing = compassBearing,
                    accentArgb = accentArgb,
                    urgentArgb = urgentArgb,
                    glowArgb = deepGlowArgb,
                    onReady = { mapboxCamera = it },
                    onCameraMove = { cameraMoveTick++ },
                    onInteraction = { hasCameraInteraction = true },
                    onSelectPlace = { id, point ->
                        haptics.reorderTick()
                        selectedPlaceId = id
                        animateCameraTo(point.latitude, point.longitude, orbitParallax = true)
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        } else if (mapView != null) {
            AndroidView(
                factory = {
                    mapView.getMapAsync { gMap ->
                        gMap.isBuildingsEnabled = true
                        gMap.isTrafficEnabled = false
                        gMap.uiSettings.apply {
                            isCompassEnabled = false
                            isMapToolbarEnabled = false
                            isMyLocationButtonEnabled = false
                            isTiltGesturesEnabled = true
                            isRotateGesturesEnabled = true
                            isZoomControlsEnabled = false
                        }
                        gMap.setOnCameraMoveStartedListener { reason ->
                            if (reason == GoogleMap.OnCameraMoveStartedListener.REASON_GESTURE) {
                                hasCameraInteraction = true
                            }
                        }
                        gMap.setOnCameraMoveListener { cameraMoveTick++ }
                        gMap.setOnCameraIdleListener { cameraMoveTick++ }
                        gMap.setOnMarkerClickListener { clicked ->
                            val id = clicked.tag as? String
                            if (id != null && id != PLAYER_MARKER_TAG) {
                                haptics.reorderTick()
                                selectedPlaceId = id
                                animateCameraTo(
                                    lat = clicked.position.latitude,
                                    lng = clicked.position.longitude,
                                    orbitParallax = true
                                )
                                true
                            } else {
                                false
                            }
                        }
                        googleMapRef = gMap
                    }
                    mapView
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = stringResource(R.string.place_fetching_location),
                style = MaterialTheme.typography.labelMedium,
                color = secondaryText,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        // 2. 60fps GPU Spatial Motion Layer (Continuous Luminous Ribbon + Borderless Breathing Glows)
        AtlasSpatialMotionOverlay(
            camera = mapCamera,
            cameraMoveTick = cameraMoveTick,
            userLat = userLat,
            userLng = userLng,
            selectedMarker = selectedMarker,
            routeWaypoints = snapshot.routeWaypoints,
            showQuestRoute = showQuestRoute,
            breathePhase = breathePhase,
            streamPhase = streamPhase,
            holdProgress = activeHoldProgress,
            shockwave = shockwaveEvent,
            shockwaveProgress = shockwaveProgress.value,
            isMapDark = isMapDark,
            accentColor = colors.accent,
            modifier = Modifier.fillMaxSize()
        )

        AtlasTopChrome(
            placeCount = snapshot.markers.size,
            distance = selectedMarker?.distanceMeters?.let(AtlasQuestBuilder::formatDistance),
            statusDotAlpha = statusDotPulse,
            anywhereCount = snapshot.anywhereTasks.size,
            triageCount = state.triageCount,
            showOnlyToday = showOnlyToday,
            hasLocationPermission = hasLocationPermission,
            isQuickInputExpanded = isQuickInputExpanded,
            bg = surfaceBg,
            border = surfaceBorder,
            primaryText = primaryText,
            secondaryText = secondaryText,
            accent = colors.accent,
            locationBorder = colors.priorityMedium,
            onToggleScope = {
                haptics.reorderTick()
                showOnlyToday = !showOnlyToday
            },
            onOpenAnywhere = {
                haptics.reorderTick()
                showAnywhereSheet = true
            },
            onOpenTriage = {
                haptics.confirm()
                onOpenTriage()
            },
            onRequestLocation = {
                locationPermissionLauncher.launch(
                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                )
            },
            onToggleQuickInput = {
                haptics.reorderTick()
                onToggleQuickInput()
            },
            onOpenThemePicker = {
                haptics.reorderTick()
                onOpenThemePicker()
            },
            onOpenSettings = {
                haptics.reorderTick()
                onOpenSettings()
            },
            amapAction = amapAction,
            onAmapAction = {
                haptics.reorderTick()
                if (amapStatus == AtlasAmapStatus.RETRY) failedAmapKey = null else onOpenMapSettings()
            },
            onToolbarHeightChanged = { toolbarHeightPx = it },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .graphicsLayer {
                    alpha = chromeMotion
                    translationY = (1f - chromeMotion) * -14.dp.toPx()
                }
        ) {
            val providerName = when {
                activeAmapKey != null -> stringResource(R.string.atlas_amap_title)
                mapboxToken != null -> stringResource(R.string.atlas_map_mapbox)
                showGoogleMap -> stringResource(R.string.atlas_map_google)
                else -> stringResource(R.string.atlas_amap_setup)
            }
            AtlasControlDock(
                providerLabel = if (activeAmapKey != null && state.atlasMapSettings.provider != AtlasMapProvider.AMAP)
                    stringResource(R.string.map_region_active, providerName) else providerName,
                isMapDark = isMapDark,
                is3DMode = is3DMode,
                showQuestRoute = showQuestRoute,
                bg = surfaceBg,
                border = surfaceBorder,
                primaryText = primaryText,
                secondaryText = secondaryText,
                accentColor = colors.accent,
                onToggleMapDark = {
                    haptics.reorderTick()
                    onToggleMapDark()
                },
                onToggle3D = {
                    haptics.reorderTick()
                    is3DMode = !is3DMode
                },
                onToggleRoute = {
                    haptics.reorderTick()
                    showQuestRoute = !showQuestRoute
                },
                onRecenter = {
                    haptics.reorderTick()
                    if (!hasLocationPermission) {
                        locationPermissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                        return@AtlasControlDock
                    }
                    val location = userLocation
                    if (location != null) {
                        animateCameraTo(location.latitude, location.longitude)
                    } else {
                        scope.launch {
                            PlaceSearchEngine.fetchCurrentLocation(context)?.let { (lat, lng) ->
                                val resolvedLocation = userLocation ?: LatLng(lat, lng).also { userLocation = it }
                                animateCameraTo(resolvedLocation.latitude, resolvedLocation.longitude)
                            }
                        }
                    }
                }
            )
        }

        val showMissionCard = !isQuickInputExpanded
        val cardWidth = if (isWideScreen) 312.dp else 380.dp
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = ZeroDimens.PaneGutter, end = ZeroDimens.PaneGutter, bottom = bottomChromeOffset)
                .onSizeChanged { bottomContentHeightPx = it.height }
        ) {
            AnimatedVisibility(
                visible = showMissionCard,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(140)),
                modifier = Modifier
                    .align(if (isWideScreen) Alignment.Start else Alignment.CenterHorizontally)
                    .widthIn(max = cardWidth)
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = chromeMotion
                        translationY = (1f - chromeMotion) * 18.dp.toPx()
                    }
            ) {
                if (selectedMarker != null) {
                    val requestedIndex = selectedMarker.tasks.indexOfFirst { it.id == requestedMarkerTask }
                    val safeTaskIdx = if (requestedIndex >= 0) {
                        requestedIndex
                    } else {
                        focusedTaskIdxInPlace.coerceIn(0, selectedMarker.tasks.lastIndex)
                    }
                    val focusedTask = selectedMarker.tasks[safeTaskIdx]
                    val destination = LatLng(selectedMarker.place.latitude, selectedMarker.place.longitude)
                    val destinationInMainland = boundary?.contains(destination) == true
                    val navigateWithAmap = state.atlasMapSettings.prefersAmap(userInMainland || destinationInMainland)
                    AtlasQuestHudCard(
                        navigationLabel = stringResource(R.string.map_route_with, stringResource(
                            if (navigateWithAmap) R.string.atlas_amap_title else R.string.atlas_map_google)),
                        marker = selectedMarker,
                        taskIndex = safeTaskIdx,
                        focusedTask = focusedTask,
                        currentDate = state.currentDate,
                        surfaceBg = surfaceBg,
                        surfaceBorder = surfaceBorder,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        accentColor = colors.accent,
                        onPrevTask = {
                            haptics.reorderTick()
                            requestedMarkerTask = null
                            focusedTaskIdxInPlace = (safeTaskIdx - 1 + selectedMarker.tasks.size) % selectedMarker.tasks.size
                        },
                        onNextTask = {
                            haptics.reorderTick()
                            requestedMarkerTask = null
                            focusedTaskIdxInPlace = (safeTaskIdx + 1) % selectedMarker.tasks.size
                        },
                        onNavigate = {
                            haptics.confirm()
                            val intents = navigationIntents(
                                destination,
                                selectedMarker.place.label,
                                navigateWithAmap,
                                destinationInMainland
                            )
                            val opened = launchMapNavigation(context, intents) {
                                Toast.makeText(context, if (navigateWithAmap) R.string.map_web_fallback else R.string.map_system_fallback, Toast.LENGTH_SHORT).show()
                            }
                            if (!opened) {
                                Toast.makeText(context, R.string.map_navigation_unavailable, Toast.LENGTH_SHORT).show()
                            }
                        },
                        onOpenTaskDetail = { onOpenTaskDetail(focusedTask) },
                        onHoldProgressChange = { activeHoldProgress = it },
                        onCompleteTask = {
                            shockwaveEvent = AtlasShockwave(
                                id = System.currentTimeMillis(),
                                lat = selectedMarker.place.latitude,
                                lng = selectedMarker.place.longitude
                            )
                            activeHoldProgress = 0f
                            onCompleteTask(focusedTask)
                        }
                    )
                } else {
                    AtlasEmptyQuestCard(
                        surfaceBg = surfaceBg,
                        surfaceBorder = surfaceBorder,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        accentColor = colors.accent,
                        onOpenVault = onSwitchToVault
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = if (showMissionCard && state.undoBanner != null) 8.dp else 0.dp),
                contentAlignment = Alignment.Center
            ) {
                bottomPanel()
            }
        }
    }

    if (showAnywhereSheet) {
        AtlasAnywhereTasksSheet(
            tasks = snapshot.anywhereTasks,
            onSelectTask = { task ->
                showAnywhereSheet = false
                onOpenTaskDetail(task)
            },
            onCompleteTask = { task ->
                haptics.confirm()
                onCompleteTask(task)
            },
            onDismiss = { showAnywhereSheet = false }
        )
    }
}

/**
 * High-precision 60fps Compose Canvas overlay synced directly to GoogleMap [Projection].
 * Renders one continuous silk-smooth luminous ribbon route, deeper borderless radial breathing
 * glows (zero hard strokes), warm hold-to-complete bloom, and feathered completion mist.
 */
@Composable
private fun AtlasSpatialMotionOverlay(
    camera: AtlasMapCamera?,
    cameraMoveTick: Long,
    userLat: Double?,
    userLng: Double?,
    selectedMarker: AtlasQuestMarker?,
    routeWaypoints: List<Pair<Double, Double>>,
    showQuestRoute: Boolean,
    breathePhase: Float,
    streamPhase: Float,
    holdProgress: Float,
    shockwave: AtlasShockwave?,
    shockwaveProgress: Float,
    isMapDark: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (camera == null) return@Canvas
        @Suppress("UNUSED_VARIABLE")
        val tick = cameraMoveTick
        val projection = camera.projection() ?: return@Canvas
        fun project(lat: Double, lng: Double): Offset? = projection(LatLng(lat, lng))

        // Smooth bell wave function [0..1] peaking at traveling crest across a continuous route
        fun crestWeight(t: Float, center: Float, halfWidth: Float = 0.34f): Float {
            val d = abs(t - center) / halfWidth
            if (d >= 1f) return 0f
            val u = 1f - d
            return u * u * (3f - 2f * u)
        }

        // 1. Continuous Fluid Luminous Ribbon (zero "bullet" dots, continuous shader glow)
        if (showQuestRoute && routeWaypoints.size >= 2) {
            val screenPts = routeWaypoints.map { project(it.first, it.second) }
            if (screenPts.size >= 2) {
                var totalLen = 0f
                val segLens = FloatArray(screenPts.size - 1)
                for (i in 0 until screenPts.lastIndex) {
                    val a = screenPts[i] ?: continue
                    val b = screenPts[i + 1] ?: continue
                    val segLen = hypot(
                        (b.x - a.x).toDouble(),
                        (b.y - a.y).toDouble()
                    ).toFloat()
                    segLens[i] = segLen
                    totalLen += segLen
                }

                if (totalLen > 12f) {
                    val waveCenter = -0.35f + streamPhase * 1.70f
                    var accumDist = 0f
                    val outerBase = if (isMapDark) 0.14f else 0.11f
                    val outerPeak = if (isMapDark) 0.28f else 0.24f
                    val coreBase = if (isMapDark) 0.42f else 0.35f
                    val corePeak = if (isMapDark) 0.56f else 0.58f

                    for (i in segLens.indices) {
                        val a = screenPts[i] ?: continue
                        val b = screenPts[i + 1] ?: continue
                        val segLen = segLens[i]
                        val tStart = accumDist / totalLen
                        val tEnd = (accumDist + segLen) / totalLen
                        accumDist += segLen
                        if (segLen <= 1.5f) continue

                        val outerStops = Array(7) { s ->
                            val frac = s / 6f
                            val w = crestWeight(tStart + frac * (tEnd - tStart), waveCenter)
                            frac to accentColor.copy(alpha = outerBase + w * outerPeak)
                        }
                        drawLine(
                            brush = Brush.linearGradient(*outerStops, start = a, end = b),
                            start = a,
                            end = b,
                            strokeWidth = 7.5.dp.toPx(),
                            cap = StrokeCap.Round
                        )

                        val coreStops = Array(7) { s ->
                            val frac = s / 6f
                            val w = crestWeight(tStart + frac * (tEnd - tStart), waveCenter)
                            frac to accentColor.copy(alpha = coreBase + w * corePeak)
                        }
                        drawLine(
                            brush = Brush.linearGradient(*coreStops, start = a, end = b),
                            start = a,
                            end = b,
                            strokeWidth = 2.4.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }
            }
        }

        // Helper for truly borderless, pixel-smooth Gaussian radial luminescence
        fun drawFeatheredGlow(center: Offset, radiusPx: Float, peakAlpha: Float) {
            if (radiusPx <= 1f || peakAlpha <= 0.005f) return
            val p = peakAlpha.coerceIn(0f, 1f)
            drawCircle(
                brush = Brush.radialGradient(
                    0.00f to accentColor.copy(alpha = p),
                    0.24f to accentColor.copy(alpha = p * 0.68f),
                    0.50f to accentColor.copy(alpha = p * 0.30f),
                    0.76f to accentColor.copy(alpha = p * 0.08f),
                    1.00f to Color.Transparent,
                    center = center,
                    radius = radiusPx
                ),
                radius = radiusPx,
                center = center
            )
        }

        // 2. Player Deeper Borderless Sinusoidal Breathing Glow
        if (userLat != null && userLng != null) {
            project(userLat, userLng)?.let { playerPt ->
                val radiusPx = (24f + breathePhase * 12f).dp.toPx()
                val peakAlpha = (if (isMapDark) 0.46f else 0.38f) + breathePhase * 0.24f
                drawFeatheredGlow(center = playerPt, radiusPx = radiusPx, peakAlpha = peakAlpha)
            }
        }

        // 3. Target Building Breathing Ember & Warm Hold-to-Complete Bloom
        selectedMarker?.let { sel ->
            project(sel.place.latitude, sel.place.longitude)?.let { tgtPt ->
                val holdBoost = holdProgress.coerceIn(0f, 1f)
                val radiusPx = (26f + breathePhase * 12f + holdBoost * 36f).dp.toPx()
                val baseGlow = (if (isMapDark) 0.44f else 0.36f) +
                    (if (sel.isInsideGeofence) 0.12f else 0f) +
                    breathePhase * 0.18f +
                    holdBoost * 0.34f
                drawFeatheredGlow(center = tgtPt, radiusPx = radiusPx, peakAlpha = baseGlow)
            }
        }

        // 4. Completion Borderless Expanding Light Mist (zero hard edges or sticks)
        if (shockwave != null && shockwaveProgress < 1f) {
            project(shockwave.lat, shockwave.lng)?.let { swPt ->
                val fade = (1f - shockwaveProgress).coerceIn(0f, 1f)
                val outerR = (18f + shockwaveProgress * 92f).dp.toPx()
                val peakStop = (0.34f + shockwaveProgress * 0.36f).coerceIn(0.18f, 0.76f)
                val innerFadeStop = (peakStop - 0.24f).coerceAtLeast(0.02f)
                val outerFadeStop = (peakStop + 0.18f).coerceAtMost(0.96f)
                val mistAlpha = fade * (if (isMapDark) 0.62f else 0.52f)
                drawCircle(
                    brush = Brush.radialGradient(
                        0.00f to Color.Transparent,
                        innerFadeStop to Color.Transparent,
                        peakStop to accentColor.copy(alpha = mistAlpha),
                        outerFadeStop to accentColor.copy(alpha = mistAlpha * 0.28f),
                        1.00f to Color.Transparent,
                        center = swPt,
                        radius = outerR
                    ),
                    radius = outerR,
                    center = swPt
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AtlasTopChrome(
    placeCount: Int,
    distance: String?,
    statusDotAlpha: Float,
    anywhereCount: Int,
    triageCount: Int,
    showOnlyToday: Boolean,
    hasLocationPermission: Boolean,
    isQuickInputExpanded: Boolean,
    bg: Color,
    border: Color,
    primaryText: Color,
    secondaryText: Color,
    accent: Color,
    locationBorder: Color,
    onToggleScope: () -> Unit,
    onOpenAnywhere: () -> Unit,
    onOpenTriage: () -> Unit,
    onRequestLocation: () -> Unit,
    onToggleQuickInput: () -> Unit,
    onOpenThemePicker: () -> Unit,
    onOpenSettings: () -> Unit,
    onToolbarHeightChanged: (Int) -> Unit,
    amapAction: Int? = null,
    onAmapAction: () -> Unit = {},
    modifier: Modifier = Modifier,
    mapControls: @Composable () -> Unit
) {
    val statusCount = stringResource(R.string.atlas_places_count, placeCount)
    val distanceStyle = ZeroTheme.tabularTypography.dateCompact.toSpanStyle().copy(color = accent)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = ZeroDimens.PaneGutter)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { onToolbarHeightChanged(it.height) }
                .padding(top = 10.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier
                            .atlasToolbarCapsule(bg, border)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(accent.copy(alpha = statusDotAlpha)))
                        Text(
                            text = stringResource(R.string.atlas_brand),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = primaryText,
                            maxLines = 1
                        )
                        Text(
                            text = buildAnnotatedString {
                                append("· ")
                                append(statusCount)
                                if (distance != null) {
                                    append("  ")
                                    withStyle(distanceStyle) { append(distance) }
                                }
                            },
                            modifier = Modifier.weight(1f, fill = false),
                            style = MaterialTheme.typography.labelMedium,
                            color = secondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    modifier = Modifier.atlasToolbarCapsule(bg, border).padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TopIconAction(onToggleQuickInput) {
                        Icon(
                            imageVector = if (isQuickInputExpanded) Icons.Rounded.Close else Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.shortcut_quick_input),
                            tint = if (isQuickInputExpanded) accent else primaryText,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    TopIconAction(onOpenThemePicker) {
                        Icon(
                            imageVector = Icons.Rounded.Palette,
                            contentDescription = stringResource(R.string.cd_switch_execute_theme),
                            tint = accent,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    TopIconAction(onOpenSettings) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = stringResource(R.string.cd_open_settings),
                            tint = secondaryText,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AtlasToolbarChip(bg, border, onToggleScope) {
                    Text(
                        text = stringResource(if (showOnlyToday) R.string.atlas_scope_today else R.string.atlas_scope_all),
                        style = MaterialTheme.typography.labelMedium,
                        color = primaryText
                    )
                }
                if (anywhereCount > 0) {
                    AtlasToolbarChip(bg, border, onOpenAnywhere) {
                        Text(
                            text = stringResource(R.string.atlas_anywhere_chip, anywhereCount),
                            style = MaterialTheme.typography.labelMedium,
                            color = primaryText
                        )
                    }
                }
                if (triageCount > 0) {
                    AtlasToolbarChip(bg, border, onOpenTriage) {
                        Icon(
                            imageVector = Icons.Rounded.Layers,
                            contentDescription = stringResource(R.string.triage_title),
                            tint = accent,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = triageCount.toString(),
                            style = ZeroTheme.tabularTypography.dateCompact,
                            color = accent
                        )
                    }
                }
                if (!hasLocationPermission) {
                    AtlasToolbarChip(bg, locationBorder.copy(alpha = 0.55f), onRequestLocation) {
                        Icon(
                            imageVector = Icons.Rounded.MyLocation,
                            contentDescription = null,
                            tint = locationBorder,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = stringResource(R.string.atlas_gps_need_perm),
                            style = MaterialTheme.typography.labelMedium,
                            color = primaryText
                        )
                        Text(
                            text = stringResource(R.string.atlas_grant_gps),
                            style = MaterialTheme.typography.labelMedium,
                            color = accent
                        )
                    }
                }
                if (amapAction != null) {
                    AtlasToolbarChip(bg, border, onAmapAction) {
                        Text(
                            text = stringResource(amapAction),
                            style = MaterialTheme.typography.labelMedium,
                            color = accent
                        )
                    }
                }
            }
        }
        Box(Modifier.align(Alignment.End)) {
            mapControls()
        }
    }
}

private fun Modifier.atlasToolbarCapsule(bg: Color, border: Color): Modifier = this
    .heightIn(min = 44.dp)
    .shadow(8.dp, ZeroCapsuleShape, clip = false)
    .clip(ZeroCapsuleShape)
    .background(bg)
    .hairlineBorder(shape = ZeroCapsuleShape, color = border)

@Composable
private fun AtlasToolbarChip(
    bg: Color,
    border: Color,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Row(
        modifier = Modifier
            .atlasToolbarCapsule(bg, border)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        content()
    }
}

@Composable
private fun TopIconAction(
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
internal fun AtlasControlDock(
    providerLabel: String = "",
    isMapDark: Boolean,
    is3DMode: Boolean,
    showQuestRoute: Boolean,
    bg: Color,
    border: Color,
    primaryText: Color,
    secondaryText: Color,
    accentColor: Color,
    onToggleMapDark: () -> Unit,
    onToggle3D: () -> Unit,
    onToggleRoute: () -> Unit,
    onRecenter: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = modifier
            .width(44.dp)
            .shadow(8.dp, shape, clip = false)
            .clip(shape)
            .background(bg)
            .hairlineBorder(shape = shape, color = border),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        var displayMenu by remember { mutableStateOf(false) }
        Box {
            DockButton(onClick = { displayMenu = true }) {
                Icon(Icons.Rounded.Layers, stringResource(R.string.map_display), tint = primaryText)
            }
            DropdownMenu(expanded = displayMenu, onDismissRequest = { displayMenu = false }) {
                if (providerLabel.isNotBlank()) {
                    Text(providerLabel, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DropdownMenuItem(text = { Text(stringResource(if (isMapDark) R.string.settings_theme_light else R.string.settings_theme_dark)) },
                    onClick = { displayMenu = false; onToggleMapDark() })
                DropdownMenuItem(text = { Text(stringResource(if (is3DMode) R.string.atlas_mode_2d else R.string.atlas_mode_3d)) },
                    onClick = { displayMenu = false; onToggle3D() })
            }
        }
        DockDivider(border)
        DockButton(onClick = onToggleRoute) {
            Icon(
                imageVector = Icons.Rounded.Route,
                contentDescription = stringResource(R.string.atlas_toggle_route),
                tint = if (showQuestRoute) accentColor else secondaryText,
                modifier = Modifier.size(17.dp)
            )
        }
        DockDivider(border)
        DockButton(onClick = onRecenter) {
            Icon(
                imageVector = Icons.Rounded.MyLocation,
                contentDescription = stringResource(R.string.atlas_recenter),
                tint = accentColor,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

@Composable
private fun DockButton(
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun DockDivider(color: Color) {
    Box(
        modifier = Modifier
            .width(20.dp)
            .height(0.5.dp)
            .background(color)
    )
}

@Composable
internal fun AtlasQuestHudCard(
    navigationLabel: String,
    marker: AtlasQuestMarker,
    taskIndex: Int,
    focusedTask: TaskItem,
    currentDate: java.time.LocalDate,
    surfaceBg: Color,
    surfaceBorder: Color,
    primaryText: Color,
    secondaryText: Color,
    accentColor: Color,
    onPrevTask: () -> Unit,
    onNextTask: () -> Unit,
    onNavigate: () -> Unit,
    onOpenTaskDetail: () -> Unit,
    onHoldProgressChange: (Float) -> Unit,
    onCompleteTask: () -> Unit
) {
    val haptics = rememberZeroHaptics()
    val tabular = ZeroTheme.tabularTypography
    val currentHaptics by rememberUpdatedState(haptics)
    val currentOnHoldProgressChange by rememberUpdatedState(onHoldProgressChange)
    val currentOnCompleteTask by rememberUpdatedState(onCompleteTask)
    val completeLabel = stringResource(R.string.action_done)
    val activeLocale = LocalConfiguration.current.locales[0]
    var holdProgress by remember(marker.place.id, focusedTask.id) { mutableFloatStateOf(0f) }
    val animatedHold by animateFloatAsState(
        targetValue = holdProgress,
        animationSpec = tween(durationMillis = 40),
        label = "atlas_hold_progress"
    )
    val cardShape = RoundedCornerShape(18.dp)
    val taskActionHeight = 44.dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(12.dp, cardShape, clip = false)
            .clip(cardShape)
            .background(surfaceBg)
            .hairlineBorder(
                shape = cardShape,
                color = if (marker.isInsideGeofence) accentColor.copy(alpha = 0.65f) else surfaceBorder
            )
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Row 1: Place Title + Metadata + Circular Navigate Icon
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = marker.place.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = "#${marker.tagPath}",
                        style = MaterialTheme.typography.labelSmall,
                        color = secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (marker.isInsideGeofence) {
                        Text(
                            text = "· ${stringResource(R.string.atlas_inside_geofence)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = accentColor
                        )
                    } else if (marker.distanceMeters != null) {
                        Text(
                            text = "· ${AtlasQuestBuilder.formatDistance(marker.distanceMeters)}",
                            style = tabular.dateCompact,
                            color = accentColor
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            ZeroActionPill(
                label = navigationLabel,
                onClick = onNavigate,
                style = ZeroActionPillStyle.Tinted,
                leadingIcon = Icons.Rounded.NearMe,
                accentOverride = accentColor,
                minTouchHeight = 48.dp,
                pillHeight = 32.dp,
                modifier = Modifier.widthIn(max = 176.dp)
            )
        }

        focusedTask.dueDate?.let { due ->
            Text(
                text = stringResource(R.string.atlas_task_deadline, ZeroDateFormatter.formatDueDate(
                    dueDateMillis = due,
                    isAllDay = focusedTask.isAllDay,
                    now = currentDate.atStartOfDay(),
                    locale = activeLocale
                )),
                color = secondaryText,
                style = MaterialTheme.typography.labelSmall
            )
        }

        // Row 2: Fluid Animated Task Title + Switcher + Inline Hold-to-Complete Pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(taskActionHeight)
                    .clip(ZeroSmallShape)
                    .background(primaryText.copy(alpha = 0.045f))
                    .clickable(onClick = onOpenTaskDetail)
                    .padding(horizontal = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AnimatedContent(
                    targetState = focusedTask,
                    transitionSpec = {
                        (fadeIn(tween(180)) + slideInHorizontally(tween(180)) { it / 6 }) togetherWith
                            (fadeOut(tween(130)) + slideOutHorizontally(tween(130)) { -it / 6 })
                    },
                    modifier = Modifier.weight(1f),
                    label = "atlas_task_swap"
                ) { task ->
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.bodySmall,
                        color = primaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (marker.tasks.size > 1) {
                    IconButton(onClick = onPrevTask, modifier = Modifier.size(taskActionHeight)) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                            contentDescription = stringResource(R.string.atlas_previous_task),
                            tint = secondaryText,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Text(
                        text = stringResource(
                            R.string.atlas_open_tasks_at_place,
                            taskIndex + 1,
                            marker.tasks.size
                        ),
                        maxLines = 1,
                        softWrap = false,
                        style = tabular.dateCompact,
                        color = secondaryText
                    )
                    IconButton(onClick = onNextTask, modifier = Modifier.size(taskActionHeight)) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.atlas_next_task),
                            tint = secondaryText,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .height(taskActionHeight)
                    .widthIn(min = 84.dp)
                    .semantics {
                        role = Role.Button
                        onClick(label = completeLabel) {
                            currentHaptics.confirm()
                            currentOnCompleteTask()
                            true
                        }
                    }
                    .clip(ZeroCapsuleShape)
                    .background(accentColor.copy(alpha = 0.14f))
                    .hairlineBorder(shape = ZeroCapsuleShape, color = accentColor.copy(alpha = 0.48f))
                    .atlasHoldToComplete(
                        placeId = marker.place.id,
                        taskId = focusedTask.id,
                        onPress = { currentHaptics.reorderTick() },
                        onProgress = { progress ->
                            holdProgress = progress
                            currentOnHoldProgressChange(progress)
                        },
                        onComplete = {
                            currentHaptics.confirm()
                            currentOnCompleteTask()
                        }
                    ),
                contentAlignment = Alignment.CenterStart
            ) {
                if (animatedHold > 0.01f) {
                    Box(modifier = Modifier.matchParentSize()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(animatedHold)
                                .fillMaxHeight()
                                .background(accentColor.copy(alpha = 0.45f))
                        )
                    }
                }
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = stringResource(
                            if (holdProgress > 0.05f) R.string.atlas_keep_holding else R.string.atlas_hold_short
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = accentColor
                    )
                }
            }
        }
    }
}

internal fun Modifier.atlasHoldToComplete(
    placeId: String,
    taskId: String,
    onPress: () -> Unit,
    onProgress: (Float) -> Unit,
    onComplete: () -> Unit
): Modifier = pointerInput(placeId, taskId) {
    detectTapGestures(onPress = {
        coroutineScope {
            val startedAt = SystemClock.uptimeMillis()
            onPress()
            val charge = launch {
                var remaining = ATLAS_HOLD_DURATION_MS
                while (remaining > 0L) {
                    delay(minOf(ATLAS_HOLD_PROGRESS_INTERVAL_MS, remaining))
                    remaining = (ATLAS_HOLD_DURATION_MS - (SystemClock.uptimeMillis() - startedAt))
                        .coerceAtLeast(0L)
                    onProgress(1f - remaining.toFloat() / ATLAS_HOLD_DURATION_MS)
                }
                onComplete()
            }
            try {
                tryAwaitRelease()
            } finally {
                charge.cancel()
                onProgress(0f)
            }
        }
    })
}

@Composable
private fun AtlasEmptyQuestCard(
    surfaceBg: Color,
    surfaceBorder: Color,
    primaryText: Color,
    secondaryText: Color,
    accentColor: Color,
    onOpenVault: () -> Unit
) {
    val cardShape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(12.dp, cardShape, clip = false)
            .clip(cardShape)
            .background(surfaceBg)
            .hairlineBorder(shape = cardShape, color = surfaceBorder)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = stringResource(R.string.atlas_empty_title),
            style = MaterialTheme.typography.titleSmall,
            color = primaryText
        )
        Text(
            text = stringResource(R.string.atlas_empty_desc),
            style = MaterialTheme.typography.bodySmall,
            color = secondaryText,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .clip(ZeroCapsuleShape)
                .background(accentColor.copy(alpha = 0.14f))
                .hairlineBorder(shape = ZeroCapsuleShape, color = accentColor.copy(alpha = 0.45f))
                .clickable(onClick = onOpenVault),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stringResource(R.string.atlas_open_vault_tags),
                style = MaterialTheme.typography.labelMedium,
                color = accentColor
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AtlasAnywhereTasksSheet(
    tasks: List<TaskItem>,
    onSelectTask: (TaskItem) -> Unit,
    onCompleteTask: (TaskItem) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = ZeroTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surfaceElevated,
        contentColor = colors.textPrimary
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = ExecuteMaxContentWidth)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.atlas_anywhere_sheet_title, tasks.size),
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary
            )
            if (tasks.isEmpty()) {
                Text(
                    text = stringResource(R.string.atlas_anywhere_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(items = tasks, key = { it.id }) { task ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(ZeroSmallShape)
                                .background(colors.surface)
                                .hairlineBorder(shape = ZeroSmallShape)
                                .clickable { onSelectTask(task) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(colors.accent.copy(alpha = 0.14f))
                                    .hairlineBorder(shape = CircleShape, color = colors.accent.copy(alpha = 0.55f))
                                    .clickable { onCompleteTask(task) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = stringResource(R.string.action_done),
                                    tint = colors.accent,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Text(
                                text = task.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

internal fun createPlayerDotBitmap(density: Float, accentColor: Int): Bitmap {
    val sizePx = (26f * density).toInt().coerceAtLeast(36)
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val cx = sizePx / 2f
    val cy = sizePx / 2f

    val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x28000000
        style = Paint.Style.FILL
    }
    canvas.drawCircle(cx, cy + 1f * density, sizePx * 0.34f, shadowPaint)

    val whiteRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        style = Paint.Style.FILL
    }
    canvas.drawCircle(cx, cy, sizePx * 0.32f, whiteRingPaint)

    val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = accentColor
        style = Paint.Style.FILL
    }
    canvas.drawCircle(cx, cy, sizePx * 0.21f, corePaint)

    return bmp
}

/**
 * Clean floating architectural pill pin with a tiny 5dp triangular pointer tail (`anchor(0.5f, 1.0f)`).
 */
internal fun createQuestPinBitmap(
    density: Float,
    count: Int,
    label: String,
    isSelected: Boolean,
    isNearest: Boolean,
    isInside: Boolean,
    isMapDark: Boolean,
    accentColor: Int
): Bitmap {
    val highlighted = isSelected || isInside
    val showLabel = highlighted || isNearest
    val shortTitle = if (showLabel && label.isNotBlank()) {
        val trimmed = label.trim()
        if (trimmed.length > 10) trimmed.take(10) + "…" else trimmed
    } else {
        null
    }

    val titleColor = when {
        highlighted -> 0xFFFFFFFF.toInt()
        isMapDark -> 0xFFF3F4F6.toInt()
        else -> 0xFF111827.toInt()
    }
    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = titleColor
        textSize = 11.5f * density
        isFakeBoldText = highlighted
    }
    val countPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (highlighted) accentColor else 0xFFFFFFFF.toInt()
        textSize = 10.5f * density
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    val badgeSize = 19f * density
    val pillPadH = 6f * density
    val titleW = shortTitle?.let { titlePaint.measureText(it) } ?: 0f
    val pillW = if (shortTitle != null) {
        pillPadH + badgeSize + 5f * density + titleW + pillPadH + 2f * density
    } else {
        badgeSize + 6f * density
    }
    val pillH = 26f * density
    val tailH = 5f * density
    val pad = 4f * density

    val widthPx = (pillW + pad * 2f).toInt().coerceAtLeast((30f * density).toInt())
    val heightPx = (pillH + tailH + pad * 2f).toInt().coerceAtLeast((36f * density).toInt())

    val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val cx = widthPx / 2f
    val pillTop = pad
    val pillBottom = pillTop + pillH
    val pillRect = RectF(cx - pillW / 2f, pillTop, cx + pillW / 2f, pillBottom)
    val corner = pillH / 2f

    val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x33000000
        style = Paint.Style.FILL
    }
    val shadowRect = RectF(pillRect).apply { offset(0f, 1.5f * density) }
    canvas.drawRoundRect(shadowRect, corner, corner, shadowPaint)

    val fillCol = when {
        highlighted -> accentColor
        isMapDark -> 0xF2151923.toInt()
        else -> 0xFAFFFFFF.toInt()
    }
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = fillCol
        style = Paint.Style.FILL
    }
    canvas.drawRoundRect(pillRect, corner, corner, bgPaint)

    val tailPath = Path().apply {
        moveTo(cx - 4.5f * density, pillBottom - 0.5f * density)
        lineTo(cx, pillBottom + tailH)
        lineTo(cx + 4.5f * density, pillBottom - 0.5f * density)
        close()
    }
    canvas.drawPath(tailPath, bgPaint)

    val borderCol = when {
        highlighted -> 0x33FFFFFF
        isMapDark -> 0x24FFFFFF
        else -> 0x16000000
    }
    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = borderCol
        style = Paint.Style.STROKE
        strokeWidth = 0.8f * density
    }
    canvas.drawRoundRect(pillRect, corner, corner, borderPaint)

    val badgeCx = if (shortTitle != null) pillRect.left + pillPadH + badgeSize / 2f else cx
    val badgeCy = pillTop + pillH / 2f
    val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (highlighted) 0xFFFFFFFF.toInt() else accentColor
        style = Paint.Style.FILL
    }
    canvas.drawCircle(badgeCx, badgeCy, badgeSize / 2f, badgeBgPaint)

    val countStr = count.coerceAtMost(99).toString()
    val countY = badgeCy - (countPaint.descent() + countPaint.ascent()) / 2f
    canvas.drawText(countStr, badgeCx, countY, countPaint)

    if (shortTitle != null) {
        val textX = pillRect.left + pillPadH + badgeSize + 5.5f * density
        val textY = badgeCy - (titlePaint.descent() + titlePaint.ascent()) / 2f
        canvas.drawText(shortTitle, textX, textY, titlePaint)
    }

    return bmp
}

/**
 * Generates a high-resolution, zero-banding 3D GroundOverlay radial gradient glow texture.
 */
internal fun createFeatheredGeofenceBitmap(accentColor: Int, peakAlpha: Int): Bitmap {
    val size = 256
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val c = size / 2f
    val radius = size * 0.49f

    val stops = floatArrayOf(0.00f, 0.14f, 0.30f, 0.46f, 0.62f, 0.76f, 0.88f, 0.96f, 1.00f)
    val factors = floatArrayOf(1.00f, 0.92f, 0.78f, 0.58f, 0.39f, 0.22f, 0.10f, 0.03f, 0.00f)
    val cols = IntArray(stops.size) { i ->
        ColorUtils.setAlphaComponent(accentColor, (peakAlpha * factors[i]).toInt().coerceIn(0, 255))
    }

    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
        shader = RadialGradient(c, c, radius, cols, stops, Shader.TileMode.CLAMP)
    }
    canvas.drawCircle(c, c, radius, paint)
    return bmp
}

/**
 * Generates a pixel-smooth North-facing radial x angular spotlight GroundOverlay texture
 * anchored at the center so bearing updates rotate cleanly around the player dot.
 */
internal fun createFeatheredHeadingBitmap(accentColor: Int, peakAlpha: Int): Bitmap {
    val size = 256
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val pixels = IntArray(size * size)
    val half = size / 2f
    val maxR = half - 4f
    val maxHalfAngleRad = Math.toRadians(40.0)
    val baseRgb = accentColor and 0x00FFFFFF

    for (y in 0 until size) {
        val dy = half - y // Positive upward (North = 0 deg)
        for (x in 0 until size) {
            if (dy <= 0f) continue
            val dx = x - half
            val r = hypot(dx.toDouble(), dy.toDouble())
            if (r >= maxR) continue

            val angle = abs(atan2(dx.toDouble(), dy.toDouble()))
            if (angle >= maxHalfAngleRad) continue

            val tAngle = 1.0 - (angle / maxHalfAngleRad)
            val angFalloff = (tAngle * tAngle * (3.0 - 2.0 * tAngle)).toFloat()

            val normR = (r / maxR).toFloat()
            val tRad = (1f - normR).coerceIn(0f, 1f)
            val radFalloff = tRad.pow(1.65f)

            val alpha = (peakAlpha * angFalloff * radFalloff).toInt().coerceIn(0, 255)
            if (alpha > 0) {
                pixels[y * size + x] = (alpha shl 24) or baseRgb
            }
        }
    }
    bmp.setPixels(pixels, 0, size, 0, 0, size, size)
    return bmp
}
