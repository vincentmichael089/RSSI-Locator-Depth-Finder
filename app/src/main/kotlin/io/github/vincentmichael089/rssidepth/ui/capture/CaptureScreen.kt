package io.github.vincentmichael089.rssidepth.ui.capture

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import io.github.vincentmichael089.rssidepth.R
import io.github.vincentmichael089.rssidepth.domain.DeviceFailure
import io.github.vincentmichael089.rssidepth.ui.theme.DeviceColors
import io.github.vincentmichael089.rssidepth.ui.theme.LocalUnitFormatter

/** Minimum touch target for capture buttons: gloves, dirty or cracked screens. */
private val CaptureButtonMinHeight = 56.dp

/**
 * Stateless main screen. Compact width: map (when present) above the controls, all scrolling
 * together so large font scales still work. Medium and expanded: map and controls side by side.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CaptureScreen(
    state: UiState,
    widthClass: WindowWidthSizeClass,
    permissionDenied: Boolean,
    onCapture: (Int) -> Unit,
    onToggleKnown: (Boolean) -> Unit,
    onEvent: (UiEvent) -> Unit,
    modifier: Modifier = Modifier,
    onEnableGps: () -> Unit = {},
    selectedDeviceId: Int? = null,
    onSelectDevice: (Int?) -> Unit = {},
    mapPane: (@Composable (Modifier, Boolean) -> Unit)? = null,
    mapSettings: (@Composable () -> Unit)? = null,
    pointsExpandedInitially: Boolean = false,
) {
    var showGuide by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(stringResource(R.string.screen_title), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                },
                actions = {
                    TextButton(
                        onClick = { showGuide = true },
                        modifier = Modifier.heightIn(min = CaptureButtonMinHeight),
                    ) { Text(stringResource(R.string.action_guide)) }
                },
            )
        },
    ) { padding ->
        val controls: @Composable (Modifier) -> Unit = { m ->
            Controls(
                state, permissionDenied, onCapture, onToggleKnown, onEvent, selectedDeviceId, onSelectDevice,
                mapSettings, widthClass == WindowWidthSizeClass.Compact, pointsExpandedInitially, m,
            )
        }
        Column(Modifier.padding(padding)) {
            GpsChip(state.gps, onEnableGps, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            if (widthClass == WindowWidthSizeClass.Compact || mapPane == null) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    mapPane?.invoke(Modifier.fillMaxWidth(), false)
                    controls(Modifier.fillMaxWidth())
                }
            } else {
                Row(Modifier.fillMaxSize()) {
                    mapPane(Modifier.weight(1f).fillMaxSize(), true)
                    controls(Modifier.weight(1f).verticalScroll(rememberScrollState()))
                }
            }
        }
    }
    if (showGuide) GuideDialog { showGuide = false }
}

/** On phones the three point cards collapse into one summary row once a result exists. */
internal fun shouldCollapsePoints(compact: Boolean, hasResult: Boolean): Boolean = compact && hasResult

/** The largest GPS accuracy (meters) among recorded points, or null when none is recorded. */
internal fun worstAccuracy(points: List<PointState>): Double? = points.mapNotNull { it.accuracyMeters }.maxOrNull()

@Composable
private fun Controls(
    state: UiState,
    permissionDenied: Boolean,
    onCapture: (Int) -> Unit,
    onToggleKnown: (Boolean) -> Unit,
    onEvent: (UiEvent) -> Unit,
    selectedDeviceId: Int?,
    onSelectDevice: (Int?) -> Unit,
    mapSettings: (@Composable () -> Unit)?,
    compact: Boolean,
    pointsExpandedInitially: Boolean,
    modifier: Modifier,
) {
    val collapse = shouldCollapsePoints(compact, state.result != null)
    var pointsExpanded by rememberSaveable { mutableStateOf(pointsExpandedInitially) }
    Column(modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!collapse) Text(stringResource(R.string.instructions), style = MaterialTheme.typography.bodyLarge)
        Banners(state, permissionDenied)
        // Collapsed: the result sits right under the map and the points are one expandable row.
        if (collapse) state.result?.let { ResultCard(it, selectedDeviceId, onSelectDevice) }
        if (collapse) {
            PointsSummary(state, pointsExpanded) { pointsExpanded = !pointsExpanded }
        }
        if (!collapse || pointsExpanded) {
            state.points.forEachIndexed { i, point ->
                PointCard(i, point, state.capturing, onCapture, onEvent)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = { onEvent(UiEvent.Compute) },
                enabled = state.allCaptured,
                modifier = Modifier.weight(1f).heightIn(min = CaptureButtonMinHeight),
            ) { Text(stringResource(R.string.action_compute)) }
            OutlinedButton(
                onClick = { onEvent(UiEvent.Reset) },
                modifier = Modifier.weight(1f).heightIn(min = CaptureButtonMinHeight),
            ) { Text(stringResource(R.string.action_reset)) }
        }
        if (!collapse) state.result?.let { ResultCard(it, selectedDeviceId, onSelectDevice) }
        mapSettings?.invoke()
        KnownDevicesToggle(state.knownDevicesOptIn, onToggleKnown)
    }
}

/** One row replacing the three point cards after "Show result" on phones; tap to expand. */
@Composable
private fun PointsSummary(state: UiState, expanded: Boolean, onToggle: () -> Unit) {
    val fmt = LocalUnitFormatter.current
    Card(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = CaptureButtonMinHeight).padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                Text(stringResource(R.string.points_summary_title), style = MaterialTheme.typography.titleMedium)
                worstAccuracy(state.points)?.let {
                    Text(
                        stringResource(R.string.points_summary_accuracy, fmt.formatAccuracy(it)),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            TextButton(onClick = onToggle, modifier = Modifier.heightIn(min = CaptureButtonMinHeight)) {
                Text(stringResource(if (expanded) R.string.points_hide else R.string.points_show))
            }
        }
    }
}

@Composable
private fun Banners(state: UiState, permissionDenied: Boolean) {
    val problemText: String? = when (val p = state.problem) {
        null -> null
        is Problem.PermissionMissing -> stringResource(R.string.problem_permission)
        is Problem.SourceOff -> stringResource(R.string.problem_source_off, p.what)
        is Problem.NotSupported -> stringResource(R.string.problem_not_supported, p.what)
        Problem.GpsTimeout -> stringResource(R.string.problem_gps_timeout)
        Problem.NotAllCaptured -> stringResource(R.string.problem_not_all)
    }
    problemText?.let { Banner(it, isError = true) }
    if (permissionDenied) Banner(stringResource(R.string.permission_denied), isError = true)
    state.warnings.forEach { w ->
        val text = when (w) {
            is Warning.DeviceLost -> pluralStringResource(R.plurals.warning_device_lost, w.count, w.count)
            Warning.GpsPoor -> stringResource(R.string.warning_gps_poor)
            Warning.SessionTooOld -> stringResource(R.string.warning_session_old)
        }
        Banner(text, isError = false)
    }
}

@Composable
private fun Banner(text: String, isError: Boolean) {
    val container = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer
    val content = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer
    Card(colors = CardDefaults.cardColors(containerColor = container, contentColor = content), modifier = Modifier.fillMaxWidth()) {
        Text(text, Modifier.padding(12.dp), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun PointCard(
    index: Int,
    point: PointState,
    anyCapturing: Boolean,
    onCapture: (Int) -> Unit,
    onEvent: (UiEvent) -> Unit,
) {
    val fmt = LocalUnitFormatter.current
    val number = index + 1
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.point_title, number), style = MaterialTheme.typography.titleMedium)
            Text(
                when (point.status) {
                    PointStatus.EMPTY -> stringResource(R.string.point_status_empty)
                    PointStatus.CAPTURING -> pluralStringResource(
                        R.plurals.point_status_scanning, point.liveDeviceCount, point.liveDeviceCount,
                    )
                    PointStatus.WAITING_FOR_GPS -> stringResource(R.string.point_status_waiting_gps)
                    PointStatus.CAPTURED -> pluralStringResource(
                        R.plurals.point_status_captured,
                        point.deviceCount,
                        fmt.formatAccuracy(point.accuracyMeters ?: 0.0),
                        point.deviceCount,
                    )
                },
                style = MaterialTheme.typography.bodyLarge,
            )
            if (point.status == PointStatus.CAPTURING || point.status == PointStatus.WAITING_FOR_GPS) {
                LinearProgressIndicator(progress = { point.progress }, modifier = Modifier.fillMaxWidth())
            }
            val captured = point.status == PointStatus.CAPTURED
            Button(
                onClick = { if (captured) onEvent(UiEvent.RedoPoint(index)) else onCapture(index) },
                enabled = !anyCapturing,
                modifier = Modifier.fillMaxWidth().heightIn(min = CaptureButtonMinHeight),
            ) {
                Text(
                    stringResource(if (captured) R.string.point_redo else R.string.point_record, number),
                    fontWeight = FontWeight.Bold,
                )
            }
            if (index == 0) {
                Text(stringResource(R.string.point_reference_level), style = MaterialTheme.typography.bodyMedium)
            } else {
                HeightStepper(index, point.heightOffsetMeters, onEvent)
            }
        }
    }
}

@Composable
private fun HeightStepper(index: Int, offsetMeters: Double, onEvent: (UiEvent) -> Unit) {
    val fmt = LocalUnitFormatter.current
    val step = fmt.offsetStepMeters
    val lower = stringResource(R.string.point_height_lower, index + 1)
    val raise = stringResource(R.string.point_height_raise, index + 1)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.point_height_label), style = MaterialTheme.typography.bodyMedium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = { onEvent(UiEvent.SetHeightOffset(index, offsetMeters - step)) },
                modifier = Modifier.size(CaptureButtonMinHeight).semantics { contentDescription = lower },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
            ) { Text("−", style = MaterialTheme.typography.titleLarge) }
            Text(
                fmt.formatSigned(offsetMeters),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            FilledTonalButton(
                onClick = { onEvent(UiEvent.SetHeightOffset(index, offsetMeters + step)) },
                modifier = Modifier.size(CaptureButtonMinHeight).semantics { contentDescription = raise },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
            ) { Text("+", style = MaterialTheme.typography.titleLarge) }
        }
    }
}

@Composable
private fun ResultCard(result: ResultState, selectedId: Int?, onSelect: (Int?) -> Unit) {
    val fmt = LocalUnitFormatter.current
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.result_title), style = MaterialTheme.typography.titleMedium)
            if (result.devices.isEmpty()) Text(stringResource(R.string.result_empty))
            result.devices.forEach { d ->
                val selected = d.id == selectedId
                Column(
                    Modifier.fillMaxWidth()
                        .clickable { onSelect(if (selected) null else d.id) }
                        .heightIn(min = CaptureButtonMinHeight)
                        .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent)
                        .padding(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        DeviceDot(d.isKnown)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.result_device, d.id) + " (" +
                                stringResource(if (d.isKnown) R.string.result_known else R.string.result_unknown) + ")",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    when (d) {
                        is DeviceOutcome.Located -> {
                            Text(
                                stringResource(R.string.result_depth, fmt.format(d.depthMeters)),
                                style = MaterialTheme.typography.titleLarge,
                            )
                            if (selected) {
                                Text(
                                    stringResource(
                                        R.string.result_position,
                                        fmt.formatLatLon(d.position.latitude, d.position.longitude),
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                        is DeviceOutcome.Unresolved -> Text(
                            when (val f = d.failure) {
                                is DeviceFailure.MissingAtPoints ->
                                    pluralStringResource(R.plurals.result_missing, f.points.size, f.points.size, f.points.joinToString(", "))
                                is DeviceFailure.Geometry -> stringResource(R.string.result_geometry)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }
    }
}

/** Round marker in the known or unknown colour. */
@Composable
fun DeviceDot(isKnown: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier.size(16.dp).clip(CircleShape)
            .background(if (isKnown) DeviceColors.Known else DeviceColors.Unknown),
    )
}

@Composable
private fun KnownDevicesToggle(enabled: Boolean, onToggle: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = CaptureButtonMinHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.known_toggle_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.known_toggle_reason), style = MaterialTheme.typography.bodyMedium)
        }
        Switch(checked = enabled, onCheckedChange = onToggle)
    }
}

@Composable
private fun GuideDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.guide_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.guide_1))
                Text(stringResource(R.string.guide_2))
                Text(stringResource(R.string.guide_3), fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.guide_4))
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = CaptureButtonMinHeight)) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}

/** One-line reason shown before the system permission prompt. */
@Composable
fun PermissionReasonDialog(reasonRes: Int, onContinue: () -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.permission_title)) },
        text = { Text(stringResource(reasonRes)) },
        confirmButton = {
            TextButton(onClick = onContinue, modifier = Modifier.heightIn(min = CaptureButtonMinHeight)) {
                Text(stringResource(R.string.action_continue))
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = CaptureButtonMinHeight)) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

/** GPS state near the top. Tappable when GPS has not been started yet (asks for permission). */
@Composable
fun GpsChip(status: GpsStatus, onEnable: () -> Unit, modifier: Modifier = Modifier) {
    val fmt = LocalUnitFormatter.current
    val tappable = status is GpsStatus.Unavailable && status.reason != GpsUnavailableReason.GPS_OFF
    val text = when (status) {
        is GpsStatus.Searching ->
            if (status.satellites == null) stringResource(R.string.gps_searching)
            else stringResource(
                R.string.gps_searching_satellites,
                pluralStringResource(R.plurals.gps_satellites, status.satellites, status.satellites),
            )
        is GpsStatus.Ready -> stringResource(R.string.gps_ready, fmt.formatAccuracy(status.accuracyMeters))
        is GpsStatus.Unavailable -> when (status.reason) {
            GpsUnavailableReason.GPS_OFF -> stringResource(R.string.gps_off)
            else -> stringResource(R.string.gps_tap_to_start)
        }
    }
    val ready = status is GpsStatus.Ready
    val container = if (ready) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant
    val content = if (ready) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    val shape = MaterialTheme.shapes.large
    val body: @Composable () -> Unit = {
        Text(
            text,
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            style = MaterialTheme.typography.titleSmall,
        )
    }
    if (tappable) {
        androidx.compose.material3.Surface(
            onClick = onEnable, modifier = modifier.heightIn(min = 48.dp), shape = shape,
            color = container, contentColor = content,
        ) { body() }
    } else {
        androidx.compose.material3.Surface(modifier, shape = shape, color = container, contentColor = content) { body() }
    }
}
