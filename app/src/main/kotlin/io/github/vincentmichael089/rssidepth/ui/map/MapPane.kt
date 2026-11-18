package io.github.vincentmichael089.rssidepth.ui.map

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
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
import org.osmdroid.views.overlay.CopyrightOverlay
import java.io.File
import org.osmdroid.util.GeoPoint as OsmGeoPoint

private val MapButtonSize = 56.dp
private const val DEFAULT_ZOOM = 2.0
private const val CAPTURE_ZOOM = 18.0

private sealed interface SaveStatus {
    data object Idle : SaveStatus
    data class Saving(val percent: Int) : SaveStatus
    data object Done : SaveStatus
    data object Failed : SaveStatus
    data object TooLarge : SaveStatus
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
 * Map with the result overlay. [fillHeight] true: the map takes the remaining height (side-by-side
 * layouts); false: a fixed comfortable height (compact layouts, inside a scrolling column).
 */
@SuppressLint("ClickableViewAccessibility")
@Composable
fun MapPane(
    state: UiState,
    selectedDeviceId: Int?,
    onSelectDevice: (Int?) -> Unit,
    onEvent: (UiEvent) -> Unit,
    fillHeight: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val fmt = LocalUnitFormatter.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Viewport and expanded dots survive rotation.
    var viewport by rememberSaveable { mutableStateOf(doubleArrayOf(0.0, 0.0, DEFAULT_ZOOM)) }
    var centeredOn by rememberSaveable { mutableStateOf(doubleArrayOf()) }
    var expanded by rememberSaveable { mutableStateOf(intArrayOf()) }
    var saveStatus by remember { mutableStateOf<SaveStatus>(SaveStatus.Idle) }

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
            overlays.add(CopyrightOverlay(context))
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
                    viewport = doubleArrayOf(c.latitude, c.longitude, zoomLevelDouble)
                    return false
                }

                override fun onZoom(event: ZoomEvent?): Boolean {
                    val c = mapCenter
                    viewport = doubleArrayOf(c.latitude, c.longitude, zoomLevelDouble)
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
        ).also { mapView.overlays.add(it) }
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

    // Centre once on P1 when it is first known.
    val p1 = state.points[0].position
    LaunchedEffect(p1) {
        if (p1 != null && !(centeredOn.size == 2 && centeredOn[0] == p1.latitude && centeredOn[1] == p1.longitude)) {
            centeredOn = doubleArrayOf(p1.latitude, p1.longitude)
            mapView.controller.setZoom(CAPTURE_ZOOM)
            mapView.controller.setCenter(OsmGeoPoint(p1.latitude, p1.longitude))
        }
    }

    val located = state.result?.devices.orEmpty().filterIsInstance<DeviceOutcome.Located>()
    val selected = located.firstOrNull { it.id == selectedDeviceId }

    Column(modifier) {
        Box(
            if (fillHeight) Modifier.weight(1f).fillMaxWidth() else Modifier.fillMaxWidth().height(320.dp),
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
                    overlay.selectedId = selectedDeviceId
                    overlay.expandedIds = expanded.toSet()
                    overlay.showGrid = state.offlineMode
                    view.setUseDataConnection(!state.offlineMode)
                    view.invalidate()
                },
            )
            NorthArrow(state.headingDegrees, Modifier.align(Alignment.TopEnd).padding(8.dp))
            Column(Modifier.align(Alignment.CenterStart).padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ZoomButton("+", stringResource(R.string.map_zoom_in)) { mapView.controller.zoomIn() }
                ZoomButton("−", stringResource(R.string.map_zoom_out)) { mapView.controller.zoomOut() }
            }
            Legend(Modifier.align(Alignment.BottomEnd).padding(8.dp))
            selected?.let {
                Surface(
                    Modifier.align(Alignment.TopStart).padding(8.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(
                        stringResource(R.string.result_position, fmt.formatLatLon(it.position.latitude, it.position.longitude)),
                        Modifier.padding(8.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
        MapControls(
            offline = state.offlineMode,
            status = saveStatus,
            onOffline = { onEvent(UiEvent.SetOfflineMode(it)) },
            onSave = { saveArea(context, mapView) { saveStatus = it } },
        )
    }
}

@Composable
private fun ZoomButton(symbol: String, description: String, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        modifier = Modifier.size(MapButtonSize).semantics { contentDescription = description },
        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
    ) { Text(symbol, style = MaterialTheme.typography.titleLarge) }
}

/** Arrow pointing to true north relative to the top of the phone, from the compass heading. */
@Composable
private fun NorthArrow(headingDegrees: Float?, modifier: Modifier) {
    if (headingDegrees == null) return
    val description = stringResource(R.string.map_north_arrow)
    Surface(
        modifier.size(48.dp).semantics { contentDescription = description },
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
    ) {
        val arrowColor = MaterialTheme.colorScheme.onSurface
        Canvas(Modifier.size(48.dp)) {
            rotate(-headingDegrees, pivot = center) {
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

@Composable
private fun Legend(modifier: Modifier) {
    Surface(
        modifier,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        shape = MaterialTheme.shapes.small,
    ) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DeviceDot(isKnown = true)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.legend_known), style = MaterialTheme.typography.bodySmall)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                DeviceDot(isKnown = false)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.legend_unknown), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun MapControls(offline: Boolean, status: SaveStatus, onOffline: (Boolean) -> Unit, onSave: () -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = MapButtonSize),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.map_offline_mode), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Switch(checked = offline, onCheckedChange = onOffline)
        }
        Button(
            onClick = onSave,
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
        if (offline) Text(stringResource(R.string.map_offline_note), style = MaterialTheme.typography.bodyMedium)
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
