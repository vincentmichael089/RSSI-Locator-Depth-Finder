package io.github.vincentmichael089.rssidepth.ui.map

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import androidx.compose.foundation.Canvas
import io.github.vincentmichael089.rssidepth.ui.capture.GpsUnavailableReason
import io.github.vincentmichael089.rssidepth.ui.capture.GpsStatus
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.vincentmichael089.rssidepth.R
import io.github.vincentmichael089.rssidepth.domain.GeoPoint
import io.github.vincentmichael089.rssidepth.ui.capture.DeviceDot
import io.github.vincentmichael089.rssidepth.ui.capture.DeviceOutcome
import io.github.vincentmichael089.rssidepth.ui.capture.UiEvent
import io.github.vincentmichael089.rssidepth.ui.capture.UiState
import io.github.vincentmichael089.rssidepth.ui.theme.LocalUnitFormatter
import io.github.vincentmichael089.rssidepth.ui.theme.emphasizedValue
import androidx.compose.ui.text.AnnotatedString
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.gestures.RotationGestureOverlay
import java.io.File
import org.osmdroid.util.GeoPoint as OsmGeoPoint

private val MapButtonSize = 56.dp
/** On phones the map takes about 60% of the screen height (settings moved off the main screen). */
@Composable
private fun compactMapHeight(): androidx.compose.ui.unit.Dp =
    (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.6f).dp.coerceIn(320.dp, 560.dp)

/** Smallest map that still fits the compass, three compact buttons, the dots-only legend and the scale bar. */
private val MapHeightMin = 280.dp

/** Below this map height the buttons shrink to 48 dp and the legend to its dots. */
private val ShortMapHeight = 360.dp

/** Before anything is known: a world view (zoom 3) with an explanatory hint on top of it. */
private const val DEFAULT_ZOOM = 3.0
private const val GPS_ZOOM = 17.0
private const val CAPTURE_ZOOM = 18.0
private const val MESSAGE_MILLIS = 3_000L
private const val NORTH_ANIMATION_MS = 300

/** osmdroid tile cache limits: trimmed down to 180 MB once 200 MB is exceeded. */
internal const val TILE_CACHE_MAX_BYTES = 200L * 1024 * 1024
internal const val TILE_CACHE_TRIM_BYTES = 180L * 1024 * 1024

private var osmdroidConfigured = false

/**
 * osmdroid configuration: private storage, bounded cache and the policy-compliant user agent.
 * Idempotent. Called from [io.github.vincentmichael089.rssidepth.RssiDepthApp] before any MapView
 * exists; the map view's tile downloader reads this value.
 */
internal fun configureOsmdroid(context: Context) {
    if (osmdroidConfigured) return
    val config = Configuration.getInstance()
    config.load(context, context.getSharedPreferences("osmdroid", Context.MODE_PRIVATE))
    config.userAgentValue = TileUserAgent.current
    val base = File(context.filesDir, "osmdroid")
    config.osmdroidBasePath = base
    config.osmdroidTileCache = File(base, "tiles")
    // Passive cache of the tiles the user has viewed: up to about 200 MB in private storage.
    config.tileFileSystemCacheMaxBytes = TILE_CACHE_MAX_BYTES
    config.tileFileSystemCacheTrimBytes = TILE_CACHE_TRIM_BYTES
    osmdroidConfigured = true
}

/**
 * The map with its overlays (see [MapPaneLayout]) and two-finger rotation. [fillHeight] true: the
 * map takes the remaining height (side-by-side layouts); false: a fixed height (compact layouts,
 * inside a scrolling column).
 */
@SuppressLint("ClickableViewAccessibility")
@Composable
fun MapPane(
    state: UiState,
    selectedDeviceId: Int?,
    onSelectDevice: (Int?) -> Unit,
    onEvent: (UiEvent) -> Unit,
    onGpsClick: () -> Unit,
    fillHeight: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val fmt = LocalUnitFormatter.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Viewport and expanded dots survive rotation.
    // viewport = latitude, longitude, zoom, map orientation (degrees).
    var viewport by rememberSaveable { mutableStateOf(doubleArrayOf(0.0, 0.0, DEFAULT_ZOOM, 0.0)) }
    var modeOrdinal by rememberSaveable { mutableStateOf(RotationMode.NORTH_UP.ordinal) }
    val mode = RotationMode.entries[modeOrdinal]
    val orientationSet = remember { doubleArrayOf(viewport.getOrElse(3) { 0.0 }) } // last orientation we applied
    val smoother = remember { HeadingSmoother() }
    var orientation by remember { mutableStateOf(viewport.getOrElse(3) { 0.0 }.toFloat()) }
    var centeredOn by rememberSaveable { mutableStateOf(doubleArrayOf()) }
    var expanded by rememberSaveable { mutableStateOf(intArrayOf()) }

    val mapView = remember {
        configureOsmdroid(context)
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            isTilesScaledToDpi = true
            minZoomLevel = 3.0
            maxZoomLevel = 19.0
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            controller.setZoom(viewport[2])
            controller.setCenter(OsmGeoPoint(viewport[0], viewport[1]))
            mapOrientation = viewport.getOrElse(3) { 0.0 }.toFloat()
            // Two-finger rotation, alongside pinch zoom and pan. The attribution is drawn by ResultOverlay.
            overlays.add(RotationGestureOverlay(this))
            // Keep a parent scroll view from stealing map drags.
            setOnTouchListener { v, e ->
                if (e.action == MotionEvent.ACTION_DOWN || e.action == MotionEvent.ACTION_MOVE) {
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                }
                false
            }
            addMapListener(object : MapListener {
                override fun onScroll(event: ScrollEvent?): Boolean {
                    val c = mapCenter
                    viewport = doubleArrayOf(c.latitude, c.longitude, zoomLevelDouble, viewport.getOrElse(3) { 0.0 })
                    return false
                }

                override fun onZoom(event: ZoomEvent?): Boolean {
                    val c = mapCenter
                    viewport = doubleArrayOf(c.latitude, c.longitude, zoomLevelDouble, viewport.getOrElse(3) { 0.0 })
                    return false
                }
            })
        }
    }
    val overlay = remember {
        ResultOverlay(
            context, fmt,
            onSelect = onSelectDevice,
            onExpandedChange = { expanded = it.toIntArray() },
            onOrientation = { degrees ->
                // Called from the overlay whenever the map orientation changes.
                val n = MapRotation.normalize(degrees.toDouble())
                orientation = n.toFloat()
                viewport = viewport.copyOf(4).also { it[3] = n }
                // A rotation we did not make ourselves is the user's two-finger gesture.
                if (modeOrdinal != RotationMode.FREE.ordinal && MapRotation.isManualRotation(n, orientationSet[0])) {
                    modeOrdinal = RotationMode.FREE.ordinal
                }
            },
        ).also { mapView.overlays.add(it) }
    }
    fun applyOrientation(degrees: Double) {
        orientationSet[0] = MapRotation.normalize(degrees)
        mapView.mapOrientation = degrees.toFloat()
    }

    // North-up: turn the map back to 0 along the shorter way.
    LaunchedEffect(mode) {
        when (mode) {
            RotationMode.NORTH_UP -> {
                val start = MapRotation.normalize(mapView.mapOrientation.toDouble())
                val delta = MapRotation.shortestDelta(start, 0.0)
                if (kotlin.math.abs(delta) > 0.01) {
                    animate(0f, 1f, animationSpec = tween(NORTH_ANIMATION_MS)) { f, _ -> applyOrientation(start + delta * f) }
                }
                applyOrientation(0.0)
            }
            RotationMode.FOLLOW_HEADING -> smoother.reset()
            RotationMode.FREE -> Unit
        }
    }
    // Follow heading: smoothed and rate limited so the map does not jitter.
    LaunchedEffect(state.headingDegrees, mode) {
        val heading = state.headingDegrees
        if (mode == RotationMode.FOLLOW_HEADING && heading != null) {
            smoother.update(heading.toDouble(), android.os.SystemClock.uptimeMillis())?.let {
                applyOrientation(MapRotation.orientationForHeading(it))
            }
        }
    }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onDetach()
        }
    }
    // The compass only runs while the map is on screen.
    LifecycleEventEffect(Lifecycle.Event.ON_START) { onEvent(UiEvent.SetCompassActive(true)) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { onEvent(UiEvent.SetCompassActive(false)) }

    // Centre on P1 once it is known; before that on the first GPS position, once.
    val p1 = state.points[0].position
    val target: GeoPoint? = p1 ?: state.firstFixPosition
    LaunchedEffect(target) {
        if (target != null && !(centeredOn.size == 2 && centeredOn[0] == target.latitude && centeredOn[1] == target.longitude)) {
            centeredOn = doubleArrayOf(target.latitude, target.longitude)
            mapView.controller.setZoom(if (p1 != null) CAPTURE_ZOOM else GPS_ZOOM)
            mapView.controller.setCenter(OsmGeoPoint(target.latitude, target.longitude))
        }
    }

    var locationMessage by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(locationMessage) {
        if (locationMessage != null) {
            delay(MESSAGE_MILLIS)
            locationMessage = null
        }
    }
    val noFixText = stringResource(R.string.my_location_none)

    val located = state.result?.devices.orEmpty().filterIsInstance<DeviceOutcome.Located>()
    val depthUnknownLabel = stringResource(R.string.map_depth_unknown)
    val selected = located.firstOrNull { it.id == selectedDeviceId }

    MapPaneLayout(
        state = state,
        selected = selected,
        hasTarget = target != null,
        fillHeight = fillHeight,
        modifier = modifier,
        onZoomIn = { mapView.controller.zoomIn() },
        onZoomOut = { mapView.controller.zoomOut() },
        onGpsClick = onGpsClick,
        mode = mode,
        orientationDegrees = orientation,
        onCompassClick = { modeOrdinal = MapRotation.nextMode(mode, state.compassAvailable).ordinal },
        onMyLocation = {
            when (val action = myLocationAction(state.myLocation)) {
                is MyLocationAction.Centre -> {
                    mapView.controller.setZoom(zoomForCentring(mapView.zoomLevelDouble))
                    mapView.controller.animateTo(OsmGeoPoint(action.position.latitude, action.position.longitude))
                }
                MyLocationAction.NoFix -> locationMessage = noFixText
            }
        },
        locationMessage = locationMessage,
    ) {
        AndroidView(
            factory = { mapView },
            modifier = Modifier.matchParentSize(),
            update = { view ->
                overlay.triangle = state.result?.pointPositions?.map { OsmGeoPoint(it.latitude, it.longitude) }
                    ?: state.points.mapNotNull { it.position }.takeIf { it.size == 3 }
                        ?.map { OsmGeoPoint(it.latitude, it.longitude) }
                    ?: emptyList()
                overlay.devices = located.map {
                    MapDevice(it.id, it.isKnown, if (it.isSurfaceLimited) depthUnknownLabel else fmt.format(it.depthMeters), OsmGeoPoint(it.position.latitude, it.position.longitude))
                }
                overlay.formatter = fmt
                overlay.myLocation = state.myLocation
                overlay.heading = state.headingDegrees
                overlay.selectedId = selectedDeviceId
                overlay.expandedIds = expanded.toSet()
                overlay.showGrid = state.offlineMode
                view.setUseDataConnection(!state.offlineMode)
                view.invalidate()
            },
        )
    }
}

/**
 * Layout of the map pane, separate from osmdroid so screenshot tests can use it with a stand-in
 * map. Everything sits on the map in its own place:
 * top-left GPS status, top-right compass/north arrow, right-middle zoom and my-location buttons,
 * bottom-left the scale bar (drawn by the map) with the hint/position callout above it,
 * bottom-right the legend above the OSM attribution (drawn by the map, never covered).
 */
@Composable
fun MapPaneLayout(
    state: UiState,
    selected: DeviceOutcome.Located?,
    hasTarget: Boolean,
    fillHeight: Boolean,
    modifier: Modifier,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onMyLocation: () -> Unit,
    onGpsClick: () -> Unit,
    mode: RotationMode,
    orientationDegrees: Float,
    onCompassClick: () -> Unit,
    locationMessage: String?,
    mapContent: @Composable BoxScope.() -> Unit,
) {
    val fmt = LocalUnitFormatter.current
    androidx.compose.foundation.layout.BoxWithConstraints(
        (if (fillHeight) modifier.heightIn(min = MapHeightMin) else modifier.height(compactMapHeight())).clipToBounds(),
    ) {
        // A short map (landscape phone, demo banner on top) gets 48 dp buttons.
        val shortMap = maxHeight < ShortMapHeight
        val buttonSize = if (shortMap) 48.dp else MapButtonSize
        val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
        mapContent()
        // Top-left: GPS status. Nothing at the top-right.
        GpsStatusOverlay(
            state.gps, onGpsClick,
            Modifier.align(Alignment.TopStart).padding(top = 8.dp, start = 8.dp, end = 8.dp),
        )
        // Bottom-right, directly above the attribution: compass, zoom +, zoom -, my location.
        Column(
            Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = AttributionInset),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CompassButton(mode, orientationDegrees, state.compassAvailable, onCompassClick, buttonSize = buttonSize)
            ZoomButton("+", stringResource(R.string.map_zoom_in), buttonSize, onZoomIn)
            ZoomButton("\u2212", stringResource(R.string.map_zoom_out), buttonSize, onZoomOut)
            MyLocationButton(buttonSize, onMyLocation)
        }
        // Bottom-left, above the scale bar: the message, the selected position or the hint.
        val callout: String? = when {
            locationMessage != null -> locationMessage
            selected != null -> stringResource(
                R.string.result_position,
                fmt.formatLatLon(selected.position.latitude, selected.position.longitude),
            )
            !hasTarget -> stringResource(R.string.map_hint)
            else -> null
        }
        callout?.let {
            Surface(
                Modifier.align(Alignment.BottomStart).padding(start = 8.dp, end = EndButtonsInset, bottom = CalloutBottomInset),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                shape = MaterialTheme.shapes.small,
            ) { Text(it, Modifier.padding(8.dp), style = MaterialTheme.typography.bodyMedium) }
        }
        // Bottom-left, one row below the scale bar (which the map draws above it).
        MapLegend(
            Modifier.align(Alignment.BottomStart).padding(start = 8.dp, bottom = 8.dp),
            dotsOnly = !MapLayoutRules.legendFits(maxWidth.value, fontScale),
        )
    }
}

/** Space kept free at the right edge (the button stack, 56 dp + padding) next to the callout. */
private val EndButtonsInset = 72.dp

/** The scale bar label sits at about this height above the bottom; the callout stays above it. */
private val CalloutBottomInset = 112.dp

/** The attribution pill is about 20 dp tall at the bottom edge; the button stack sits above it. */
private val AttributionInset = 32.dp

/**
 * GPS status as a small translucent dark container with a status dot, readable on any tiles and in
 * sunlight (white on a near-black translucent fill, far above 4.5:1). Tappable when tapping helps.
 */
@Composable
fun GpsStatusOverlay(status: GpsStatus, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val fmt = LocalUnitFormatter.current
    val tappable = status == GpsStatus.Paused ||
        (status is GpsStatus.Unavailable && status.reason != GpsUnavailableReason.GPS_OFF)
    val dot = when (MapLayoutRules.gpsDot(status)) {
        GpsDot.GREEN -> Color(0xFF4CAF50)
        GpsDot.AMBER -> Color(0xFFFFB300)
        GpsDot.GREY -> Color(0xFFB0B0B0)
    }
    val text: AnnotatedString = when (status) {
        is GpsStatus.Searching -> AnnotatedString(
            if (status.satellites == null) stringResource(R.string.gps_ov_searching)
            else pluralStringResource(R.plurals.gps_ov_searching_sats, status.satellites, status.satellites),
        )
        is GpsStatus.Ready -> emphasizedValue(R.string.gps_ov_accuracy, fmt.formatAccuracy(status.accuracyMeters))
        GpsStatus.Paused -> AnnotatedString(stringResource(R.string.gps_ov_paused))
        is GpsStatus.Unavailable -> AnnotatedString(
            if (status.reason == GpsUnavailableReason.GPS_OFF) stringResource(R.string.gps_ov_off)
            else stringResource(R.string.gps_ov_start),
        )
    }
    val description = stringResource(R.string.gps_ov_description, text.text)
    val shape = RoundedCornerShape(16.dp)
    val base = modifier.semantics { contentDescription = description }
    Surface(
        modifier = if (tappable) base.heightIn(min = 56.dp) else base,
        onClick = onClick,
        enabled = tappable,
        shape = shape,
        color = Color(0xCC1B1B1F),
        contentColor = Color.White,
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(10.dp).background(dot, androidx.compose.foundation.shape.CircleShape))
            Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 2)
        }
    }
}

/**
 * One horizontal row, "● Known  ● Unknown", at the bottom-left under the scale bar. Shrinks to the
 * two dots (with a content description) when the text would not fit next to the attribution.
 */
@Composable
private fun MapLegend(modifier: Modifier, dotsOnly: Boolean) {
    val full = stringResource(R.string.legend_known) + ", " + stringResource(R.string.legend_unknown)
    Surface(
        modifier.semantics { contentDescription = full },
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
        shape = MaterialTheme.shapes.small,
    ) {
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (dotsOnly) {
                DeviceDot(isKnown = true)
                DeviceDot(isKnown = false)
            } else {
                LegendItem(isKnown = true, text = stringResource(R.string.legend_known_short))
                LegendItem(isKnown = false, text = stringResource(R.string.legend_unknown_short))
            }
        }
    }
}

@Composable
private fun LegendItem(isKnown: Boolean, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        DeviceDot(isKnown = isKnown)
        Spacer(Modifier.width(4.dp))
        Text(text, style = MaterialTheme.typography.labelSmall)
    }
}

/**
 * The one component for all four map buttons (compass, zoom +, zoom -, my location), so size,
 * shape, container colour and elevation are identical. [highlighted] gives a visibly different
 * container (the primary colour) for a mode, without changing size or shape.
 */
@Composable
private fun MapButton(
    description: String,
    buttonSize: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    content: @Composable () -> Unit,
) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.size(buttonSize).semantics { contentDescription = description },
        contentPadding = PaddingValues(0.dp),
        colors = if (highlighted) {
            androidx.compose.material3.ButtonDefaults.buttonColors()
        } else {
            androidx.compose.material3.ButtonDefaults.filledTonalButtonColors()
        },
    ) { content() }
}

@Composable
private fun ZoomButton(symbol: String, description: String, buttonSize: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    MapButton(description, buttonSize, onClick) { Text(symbol, style = MaterialTheme.typography.titleLarge) }
}

/**
 * Compass button: the same component as the other three. The icon is a slim needle (north half
 * red, south half grey) turned by the map orientation, so it always points to true north. Follow
 * heading is the same icon on a primary-coloured container with a white needle. Tap: free ->
 * north-up -> follow heading -> north-up (no follow mode without a compass).
 */
@Composable
fun CompassButton(
    mode: RotationMode,
    orientationDegrees: Float,
    compassAvailable: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    buttonSize: androidx.compose.ui.unit.Dp = 48.dp,
) {
    val description = stringResource(
        when (mode) {
            RotationMode.FREE -> R.string.compass_free
            RotationMode.NORTH_UP -> if (compassAvailable) R.string.compass_north_up else R.string.compass_north_up_only
            RotationMode.FOLLOW_HEADING -> R.string.compass_follow
        },
    )
    val following = mode == RotationMode.FOLLOW_HEADING
    val north = if (following) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.error
    val south = if (following) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.65f) else MaterialTheme.colorScheme.onSurfaceVariant
    MapButton(description, buttonSize, onClick, modifier, highlighted = following) {
        Canvas(Modifier.size(32.dp)) {
            rotate(MapRotation.northArrowAngle(orientationDegrees.toDouble()).toFloat(), pivot = center) {
                val halfWidth = size.width * 0.15f
                val reach = size.height * 0.48f
                // A slim needle: a north triangle and a south triangle meeting at the centre.
                drawPath(
                    Path().apply {
                        moveTo(center.x, center.y - reach)
                        lineTo(center.x + halfWidth, center.y)
                        lineTo(center.x - halfWidth, center.y)
                        close()
                    },
                    north,
                )
                drawPath(
                    Path().apply {
                        moveTo(center.x, center.y + reach)
                        lineTo(center.x + halfWidth, center.y)
                        lineTo(center.x - halfWidth, center.y)
                        close()
                    },
                    south,
                )
            }
        }
    }
}

/** A crosshair button: centres the map on the latest GPS position. */
@Composable
private fun MyLocationButton(buttonSize: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    val description = stringResource(R.string.my_location)
    MapButton(description, buttonSize, onClick) {
        val color = MaterialTheme.colorScheme.onSecondaryContainer
        Canvas(Modifier.size(24.dp)) {
            val r = size.minDimension * 0.28f
            drawCircle(color, radius = r, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()))
            drawCircle(color, radius = r * 0.35f)
            val tick = size.minDimension * 0.18f
            val c = center
            val reach = r + tick
            drawLine(color, androidx.compose.ui.geometry.Offset(c.x, c.y - reach), androidx.compose.ui.geometry.Offset(c.x, c.y - r), strokeWidth = 2.dp.toPx())
            drawLine(color, androidx.compose.ui.geometry.Offset(c.x, c.y + r), androidx.compose.ui.geometry.Offset(c.x, c.y + reach), strokeWidth = 2.dp.toPx())
            drawLine(color, androidx.compose.ui.geometry.Offset(c.x - reach, c.y), androidx.compose.ui.geometry.Offset(c.x - r, c.y), strokeWidth = 2.dp.toPx())
            drawLine(color, androidx.compose.ui.geometry.Offset(c.x + r, c.y), androidx.compose.ui.geometry.Offset(c.x + reach, c.y), strokeWidth = 2.dp.toPx())
        }
    }
}

/**
 * Offline switch with a visible label, and an explanation of how maps are kept for offline use.
 * There is deliberately no "download this area" button: the public OSM tile servers do not allow
 * bulk downloads or prefetching, so only tiles the user has actually viewed are cached.
 */
@Composable
fun MapSettings(
    offline: Boolean,
    onOffline: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = MapButtonSize),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.map_offline_mode), style = MaterialTheme.typography.titleMedium)
                    if (offline) {
                        Text(
                            stringResource(R.string.map_offline_note),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Switch(checked = offline, onCheckedChange = onOffline)
            }
            Text(
                stringResource(R.string.map_cache_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
