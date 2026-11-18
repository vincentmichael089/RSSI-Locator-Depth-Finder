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
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.cachemanager.CacheManager
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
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

/** Smallest map that still fits arrow, three buttons, legend and scale bar without touching. */
private val MapHeightMin = 340.dp

/** Before anything is known: a world view (zoom 3) with an explanatory hint on top of it. */
private const val DEFAULT_ZOOM = 3.0
private const val GPS_ZOOM = 17.0
private const val CAPTURE_ZOOM = 18.0
private const val MESSAGE_MILLIS = 3_000L
private const val NORTH_ANIMATION_MS = 300

sealed interface SaveStatus {
    data object Idle : SaveStatus
    data class Saving(val percent: Int) : SaveStatus
    data object Done : SaveStatus
    data object Failed : SaveStatus
    data object TooLarge : SaveStatus
}

/**
 * Connects the map to the controls: the map registers its view here and the "Save this area"
 * button in the controls pane uses it. Keeps the map pane free of buttons, so nothing can overlap.
 */
@Stable
class MapHandle {
    internal var mapView: MapView? = null
    var saveStatus by mutableStateOf<SaveStatus>(SaveStatus.Idle)
        private set

    fun saveArea(context: Context) {
        val view = mapView
        if (view == null) saveStatus = SaveStatus.Failed else saveArea(context, view) { saveStatus = it }
    }
}

private var osmdroidConfigured = false

/**
 * osmdroid configuration: private storage, bounded cache and the policy-compliant user agent.
 * Idempotent. Called from [io.github.vincentmichael089.rssidepth.RssiDepthApp] before any MapView
 * exists; the tile downloader of the view and the one used by "Save this area" both read this value.
 */
internal fun configureOsmdroid(context: Context) {
    if (osmdroidConfigured) return
    val config = Configuration.getInstance()
    config.load(context, context.getSharedPreferences("osmdroid", Context.MODE_PRIVATE))
    config.userAgentValue = TileUserAgent.current
    val base = File(context.filesDir, "osmdroid")
    config.osmdroidBasePath = base
    config.osmdroidTileCache = File(base, "tiles")
    config.tileFileSystemCacheMaxBytes = 50L * 1024 * 1024
    config.tileFileSystemCacheTrimBytes = 40L * 1024 * 1024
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
    handle: MapHandle,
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
    handle.mapView = mapView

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
            if (handle.mapView === mapView) handle.mapView = null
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
                    MapDevice(it.id, it.isKnown, fmt.format(it.depthMeters), OsmGeoPoint(it.position.latitude, it.position.longitude))
                }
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
    Box(
        (if (fillHeight) modifier.heightIn(min = MapHeightMin) else modifier.height(compactMapHeight())).clipToBounds(),
    ) {
        mapContent()
        GpsStatusOverlay(
            state.gps, onGpsClick,
            Modifier.align(Alignment.TopStart).padding(top = 8.dp, start = 8.dp, end = EndButtonsInset),
        )
        CompassButton(mode, orientationDegrees, state.compassAvailable, onCompassClick, Modifier.align(Alignment.TopEnd).padding(8.dp))
        Column(Modifier.align(Alignment.CenterEnd).padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ZoomButton("+", stringResource(R.string.map_zoom_in), onZoomIn)
            ZoomButton("\u2212", stringResource(R.string.map_zoom_out), onZoomOut)
            MyLocationButton(onMyLocation)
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
        MapLegend(Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = LegendBottomInset))
    }
}

/** Space kept free at the right edge for the button column (56 dp + padding). */
private val EndButtonsInset = 72.dp

/** The scale bar label sits at about this height above the bottom; the callout stays above it. */
private val CalloutBottomInset = 110.dp

/** The attribution is about 20 dp tall at the bottom edge; the legend sits above it. */
private val LegendBottomInset = 28.dp

/**
 * GPS status as a small translucent dark container with a status dot, readable on any tiles and in
 * sunlight (white on a near-black translucent fill, far above 4.5:1). Tappable when tapping helps.
 */
@Composable
fun GpsStatusOverlay(status: GpsStatus, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val fmt = LocalUnitFormatter.current
    val tappable = status == GpsStatus.Paused ||
        (status is GpsStatus.Unavailable && status.reason != GpsUnavailableReason.GPS_OFF)
    val dot = when (status) {
        is GpsStatus.Searching -> Color(0xFFFFB300) // amber
        is GpsStatus.Ready -> Color(0xFF4CAF50) // green
        else -> Color(0xFFB0B0B0) // grey: paused, off, not started
    }
    val text = when (status) {
        is GpsStatus.Searching ->
            if (status.satellites == null) stringResource(R.string.gps_ov_searching)
            else pluralStringResource(R.plurals.gps_ov_searching_sats, status.satellites, status.satellites)
        is GpsStatus.Ready -> fmt.formatAccuracy(status.accuracyMeters)
        GpsStatus.Paused -> stringResource(R.string.gps_ov_paused)
        is GpsStatus.Unavailable ->
            if (status.reason == GpsUnavailableReason.GPS_OFF) stringResource(R.string.gps_ov_off)
            else stringResource(R.string.gps_ov_start)
    }
    val description = stringResource(R.string.gps_ov_description, text)
    val shape = RoundedCornerShape(16.dp)
    val base = modifier.semantics { contentDescription = description }
    Surface(
        modifier = if (tappable) base.heightIn(min = 48.dp) else base,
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
 * Compact legend. At large font scales it shrinks to the two dots, with a content description, so
 * it stays small on the map.
 */
@Composable
private fun MapLegend(modifier: Modifier) {
    val dotsOnly = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.5f
    val full = stringResource(R.string.legend_known) + ", " + stringResource(R.string.legend_unknown)
    Surface(
        modifier.semantics { contentDescription = full },
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
        shape = MaterialTheme.shapes.small,
    ) {
        if (dotsOnly) {
            Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DeviceDot(isKnown = true)
                DeviceDot(isKnown = false)
            }
        } else {
            Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}

/** A crosshair button: centres the map on the latest GPS position. 56 dp, like the zoom buttons. */
@Composable
private fun MyLocationButton(onClick: () -> Unit) {
    val description = stringResource(R.string.my_location)
    FilledTonalButton(
        onClick = onClick,
        modifier = Modifier.size(MapButtonSize).semantics { contentDescription = description },
        contentPadding = PaddingValues(0.dp),
    ) {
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

@Composable
private fun ZoomButton(symbol: String, description: String, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        modifier = Modifier.size(MapButtonSize).semantics { contentDescription = description },
        contentPadding = PaddingValues(0.dp),
    ) { Text(symbol, style = MaterialTheme.typography.titleLarge) }
}

/**
 * North arrow as a button (48 dp). The arrow always points to true north relative to the current
 * map rotation. Tap: free -> north-up -> follow heading -> north-up (no follow mode without a
 * compass). In follow mode the arrow is drawn in the primary colour.
 */
@Composable
fun CompassButton(
    mode: RotationMode,
    orientationDegrees: Float,
    compassAvailable: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(
        when (mode) {
            RotationMode.FREE -> R.string.compass_free
            RotationMode.NORTH_UP -> if (compassAvailable) R.string.compass_north_up else R.string.compass_north_up_only
            RotationMode.FOLLOW_HEADING -> R.string.compass_follow
        },
    )
    Surface(
        onClick = onClick,
        modifier = modifier.size(48.dp).semantics { contentDescription = description },
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
    ) {
        val arrowColor = if (mode == RotationMode.FOLLOW_HEADING) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        Canvas(Modifier.size(48.dp)) {
            rotate(MapRotation.northArrowAngle(orientationDegrees.toDouble()).toFloat(), pivot = center) {
                val path = Path().apply {
                    moveTo(center.x, center.y - size.height * 0.38f)
                    lineTo(center.x + size.width * 0.16f, center.y + size.height * 0.2f)
                    lineTo(center.x, center.y + size.height * 0.1f)
                    lineTo(center.x - size.width * 0.16f, center.y + size.height * 0.2f)
                    close()
                }
                drawPath(path, arrowColor)
            }
        }
    }
}

/** Offline switch with a visible label, and "Save this area". Lives in the controls, not on the map. */
@Composable
fun MapSettings(
    offline: Boolean,
    handle: MapHandle,
    onOffline: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val status = handle.saveStatus
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = MapButtonSize),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.map_offline_mode), style = MaterialTheme.typography.titleMedium)
                    if (offline) Text(stringResource(R.string.map_offline_note), style = MaterialTheme.typography.bodyMedium)
                }
                Switch(checked = offline, onCheckedChange = onOffline)
            }
            Button(
                onClick = { handle.saveArea(context) },
                enabled = !offline && status !is SaveStatus.Saving,
                modifier = Modifier.fillMaxWidth().heightIn(min = MapButtonSize),
            ) { Text(stringResource(R.string.map_save_area)) }
            val text = when (status) {
                SaveStatus.Idle -> null
                is SaveStatus.Saving -> stringResource(R.string.map_saving, status.percent)
                SaveStatus.Done -> stringResource(R.string.map_saved)
                SaveStatus.Failed -> stringResource(R.string.map_save_failed)
                SaveStatus.TooLarge -> stringResource(R.string.map_save_too_large)
            }
            text?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

/** Pre-downloads a small zone around the map centre. Small on purpose: OSM tile usage policy. */
private fun saveArea(context: Context, mapView: MapView, report: (SaveStatus) -> Unit) {
    val c = mapView.mapCenter
    val box = MapMath.boundingBox(GeoPoint(c.latitude.coerceIn(-90.0, 90.0), c.longitude.coerceIn(-180.0, 180.0)), MapMath.SAVE_RADIUS_METERS)
    if (MapMath.tileCount(box, MapMath.SAVE_ZOOM_MIN, MapMath.SAVE_ZOOM_MAX) > MapMath.SAVE_MAX_TILES) {
        report(SaveStatus.TooLarge)
        return
    }
    try {
        report(SaveStatus.Saving(0))
        CacheManager(mapView).downloadAreaAsyncNoUI(
            context,
            BoundingBox(box.north, box.east, box.south, box.west),
            MapMath.SAVE_ZOOM_MIN,
            MapMath.SAVE_ZOOM_MAX,
            object : CacheManager.CacheManagerCallback {
                private var total = 1
                override fun onTaskComplete() = report(SaveStatus.Done)
                override fun onTaskFailed(errors: Int) = report(SaveStatus.Failed)
                override fun updateProgress(progress: Int, currentZoomLevel: Int, zoomMin: Int, zoomMax: Int) =
                    report(SaveStatus.Saving((progress * 100 / total.coerceAtLeast(1)).coerceIn(0, 100)))
                override fun downloadStarted() = Unit
                override fun setPossibleTilesInArea(total: Int) {
                    this.total = total
                }
            },
        )
    } catch (e: Exception) {
        report(SaveStatus.Failed)
    }
}
