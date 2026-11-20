package io.github.vincentmichael089.rssidepth.ui.capture

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.ui.graphics.Path
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.animation.core.animateFloat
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
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import io.github.vincentmichael089.rssidepth.R
import io.github.vincentmichael089.rssidepth.domain.DeviceFailure
import io.github.vincentmichael089.rssidepth.ui.theme.DeviceColors
import io.github.vincentmichael089.rssidepth.domain.RssiDistanceModel
import io.github.vincentmichael089.rssidepth.format.LengthUnit
import io.github.vincentmichael089.rssidepth.ui.theme.LocalUnitFormatter
import io.github.vincentmichael089.rssidepth.ui.theme.emphasizedValue
import io.github.vincentmichael089.rssidepth.ui.theme.tabular

/** Minimum touch target for capture buttons: gloves, dirty or cracked screens. */
internal val CaptureButtonMinHeight = 56.dp

/** Height stepper buttons: same 56 dp touch target as the capture buttons. */
private val StepperButtonSize = 56.dp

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
    selectedDeviceId: Int? = null,
    onSelectDevice: (Int?) -> Unit = {},
    mapPane: (@Composable (Modifier, Boolean) -> Unit)? = null,
    mapSettings: (@Composable () -> Unit)? = null,
    pointsExpandedInitially: Boolean = false,
    failuresExpandedInitially: Boolean = false,
    demoAvailable: Boolean = false,
    demoActive: Boolean = false,
    onDemoChange: (Boolean) -> Unit = {},
) {
    var showSettings by rememberSaveable { mutableStateOf(false) }
    val compact = widthClass == WindowWidthSizeClass.Compact || mapPane == null
    val action = primaryAction(state)

    // "Points cleared" with Undo for as long as the ViewModel offers it (about 5 s).
    val snackbarHostState = remember { SnackbarHostState() }
    val clearedText = stringResource(R.string.points_cleared)
    val undoLabel = stringResource(R.string.action_undo)
    LaunchedEffect(state.undoAvailable) {
        if (state.undoAvailable) {
            val result = snackbarHostState.showSnackbar(clearedText, undoLabel, duration = SnackbarDuration.Indefinite)
            if (result == SnackbarResult.ActionPerformed) onEvent(UiEvent.UndoStartOver)
        } else {
            snackbarHostState.currentSnackbarData?.dismiss()
        }
    }
    Scaffold(
        modifier = modifier,
        snackbarHost = { if (compact) SnackbarHost(snackbarHostState) },
        // Compact: the bottom bar (Start over icon + the one capture button) is pinned to the screen bottom.
        bottomBar = { if (compact) BottomBar(state, action, onCapture, onEvent) },
        topBar = {
            Column {
            TopAppBar(
                title = {
                    Text(stringResource(R.string.screen_title), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                },
                actions = {
                    val description = stringResource(R.string.action_settings)
                    IconButton(
                        onClick = { showSettings = true },
                        modifier = Modifier.size(CaptureButtonMinHeight).semantics { contentDescription = description },
                    ) { SettingsGearIcon(MaterialTheme.colorScheme.onSurface) }
                },
            )
            // In the top bar slot the banner takes layout space: everything below is pushed down.
            if (demoActive) DemoBanner()
            }
        },
    ) { padding ->
        val controls: @Composable (Modifier) -> Unit = { m ->
            Controls(
                state, permissionDenied, onCapture, onEvent, selectedDeviceId, onSelectDevice,
                widthClass == WindowWidthSizeClass.Compact, pointsExpandedInitially, failuresExpandedInitially, m,
            )
        }
        Column(Modifier.padding(padding)) {
            if (compact) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    mapPane?.invoke(Modifier.fillMaxWidth(), false)
                    controls(Modifier.fillMaxWidth())
                }
            } else {
                Row(Modifier.fillMaxSize()) {
                    mapPane!!(Modifier.weight(1f).fillMaxSize(), true)
                    // Medium and expanded: the button sits at the bottom of the controls pane.
                    Column(Modifier.weight(1f).fillMaxSize()) {
                        controls(Modifier.weight(1f).verticalScroll(rememberScrollState()))
                        SnackbarHost(snackbarHostState)
                        BottomBar(state, action, onCapture, onEvent)
                    }
                }
            }
        }
    }
    if (showSettings) {
        SettingsSheet(
            knownDevices = state.knownDevicesOptIn,
            onToggleKnown = onToggleKnown,
            demoAvailable = demoAvailable,
            demoActive = demoActive,
            onDemoChange = onDemoChange,
            mapSettings = mapSettings,
            calibration = state.calibration,
            unit = state.unit,
            onEvent = onEvent,
            onDismiss = { showSettings = false },
        )
    }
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
    onEvent: (UiEvent) -> Unit,
    selectedDeviceId: Int?,
    onSelectDevice: (Int?) -> Unit,
    compact: Boolean,
    pointsExpandedInitially: Boolean,
    failuresExpandedInitially: Boolean,
    modifier: Modifier,
) {
    val collapse = shouldCollapsePoints(compact, state.result != null)
    var pointsExpanded by rememberSaveable { mutableStateOf(pointsExpandedInitially) }
    Column(modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (!collapse) Text(stringResource(R.string.instructions), style = MaterialTheme.typography.bodyLarge)
        Banners(state, permissionDenied)
        // Collapsed: the result sits right under the map and the points are one expandable row.
        if (collapse) state.result?.let { ResultCard(it, selectedDeviceId, onSelectDevice, failuresExpandedInitially) }
        if (collapse) {
            PointsSummary(state, pointsExpanded) { pointsExpanded = !pointsExpanded }
        }
        if (!collapse || pointsExpanded) PointsCard(state, onEvent)
        if (!collapse) state.result?.let { ResultCard(it, selectedDeviceId, onSelectDevice, failuresExpandedInitially) }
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
                        emphasizedValue(R.string.points_summary_accuracy, fmt.formatAccuracy(it)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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

/**
 * The bottom bar. While recording: just the wide primary button (Redo on each point row covers
 * correcting a point). After the result: one full-width "Start over" button with Undo.
 */
@Composable
private fun BottomBar(state: UiState, action: PrimaryAction, onCapture: (Int) -> Unit, onEvent: (UiEvent) -> Unit) {
    androidx.compose.material3.Surface(tonalElevation = 3.dp, shadowElevation = 3.dp) {
        Row(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (action == PrimaryAction.Done) {
                Button(
                    onClick = { onEvent(UiEvent.StartOver) },
                    modifier = Modifier.weight(1f).heightIn(min = CaptureButtonMinHeight),
                ) { Text(stringResource(R.string.action_reset), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            } else {
                when (action) {
                    is PrimaryAction.Record -> Button(
                        onClick = { onCapture(action.pointIndex) },
                        modifier = Modifier.weight(1f).heightIn(min = CaptureButtonMinHeight),
                    ) {
                        Text(
                            stringResource(if (action.again) R.string.primary_record_again else R.string.primary_record, action.pointIndex + 1),
                            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                        )
                    }
                    // Recording: the container fills left to right with the elapsed time.
                    is PrimaryAction.Recording -> ProgressButton(
                        stringResource(R.string.primary_recording, action.pointIndex + 1, action.secondsLeft),
                        action.progress, Modifier.weight(1f),
                    )
                    // Waiting for GPS: a band sweeps across, no known end.
                    is PrimaryAction.WaitingForGps -> ProgressButton(stringResource(R.string.primary_waiting_gps), null, Modifier.weight(1f))
                    PrimaryAction.Done -> Unit
                }
            }
        }
    }
}

/**
 * A button-shaped progress display, not clickable. The empty part uses the primary container with
 * its own text colour and the filled part the primary colour with its text colour, so the label has
 * at least 4.5:1 contrast over either (checked in ContrastTest), also in sunlight. [progress] 0..1
 * fills from the left; null shows an indeterminate band that sweeps across.
 */
@Composable
private fun ProgressButton(label: String, progress: Float?, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val (start, end) = if (progress != null) {
        ProgressFill.determinate(progress)
    } else {
        val phase by androidx.compose.animation.core.rememberInfiniteTransition(label = "sweep").animateFloat(
            initialValue = 0.25f,
            targetValue = 1f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                androidx.compose.animation.core.tween(1400, easing = androidx.compose.animation.core.LinearEasing),
            ),
            label = "sweepPhase",
        )
        ProgressFill.sweep(phase)
    }
    val fillShape = remember(start, end) {
        object : androidx.compose.ui.graphics.Shape {
            override fun createOutline(
                size: androidx.compose.ui.geometry.Size,
                layoutDirection: androidx.compose.ui.unit.LayoutDirection,
                density: androidx.compose.ui.unit.Density,
            ) = androidx.compose.ui.graphics.Outline.Rectangle(
                androidx.compose.ui.geometry.Rect(size.width * start, 0f, size.width * end, size.height),
            )
        }
    }
    val textStyle = MaterialTheme.typography.titleMedium.tabular()
    Box(
        modifier
            .heightIn(min = CaptureButtonMinHeight)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(CaptureButtonMinHeight / 2))
            .background(scheme.primaryContainer)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                disabled()
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = scheme.onPrimaryContainer, style = textStyle, fontWeight = FontWeight.Bold)
        Box(Modifier.matchParentSize().clip(fillShape).background(scheme.primary), contentAlignment = Alignment.Center) {
            Text(label, color = scheme.onPrimary, style = textStyle, fontWeight = FontWeight.Bold)
        }
    }
}

/** Compact status rows, one per point: status, a small Redo once recorded, height stepper for P2/P3. */
@Composable
private fun PointsCard(state: UiState, onEvent: (UiEvent) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column {
            state.points.forEachIndexed { i, point ->
                if (i > 0) HorizontalDivider()
                PointRow(i, point, state.capturing, onEvent)
            }
        }
    }
}

@Composable
private fun PointRow(index: Int, point: PointState, anyCapturing: Boolean, onEvent: (UiEvent) -> Unit) {
    val fmt = LocalUnitFormatter.current
    val number = index + 1
    val text = when (point.status) {
        PointStatus.EMPTY -> stringResource(R.string.point_row_empty, number)
        PointStatus.CAPTURING -> pluralStringResource(
            R.plurals.point_row_scanning, point.liveDeviceCount, number, point.liveDeviceCount,
        )
        PointStatus.WAITING_FOR_GPS -> stringResource(R.string.point_row_waiting, number)
        PointStatus.CAPTURED -> pluralStringResource(
            R.plurals.point_row_captured, point.deviceCount,
            number, fmt.formatAccuracy(point.accuracyMeters ?: 0.0), point.deviceCount,
        )
    }
    val redoDescription = stringResource(R.string.point_redo_description, number)
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.heightIn(min = CaptureButtonMinHeight), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge.tabular())
            if (point.status == PointStatus.CAPTURED) {
                TextButton(
                    onClick = { onEvent(UiEvent.RedoPoint(index)) },
                    enabled = !anyCapturing,
                    modifier = Modifier.heightIn(min = CaptureButtonMinHeight).semantics { contentDescription = redoDescription },
                ) { Text(stringResource(R.string.point_redo)) }
            }
        }
        if (point.status == PointStatus.CAPTURING || point.status == PointStatus.WAITING_FOR_GPS) {
            LinearProgressIndicator(progress = { point.progress }, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun ResultCard(result: ResultState, selectedId: Int?, onSelect: (Int?) -> Unit, failuresExpandedInitially: Boolean) {
    val fmt = LocalUnitFormatter.current
    val located = result.devices.filterIsInstance<DeviceOutcome.Located>()
    val unresolved = result.devices.filterIsInstance<DeviceOutcome.Unresolved>()
    var failuresExpanded by rememberSaveable { mutableStateOf(failuresExpandedInitially) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.result_title),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (located.isEmpty() && unresolved.isEmpty()) Text(stringResource(R.string.result_empty), style = MaterialTheme.typography.bodyLarge)
            located.forEach { d ->
                val selected = d.id == selectedId
                val description = if (d.isSurfaceLimited) {
                    stringResource(
                        if (d.isKnown) R.string.result_row_description_known_uncertain else R.string.result_row_description_unknown_uncertain,
                        d.id,
                    )
                } else {
                    stringResource(
                        if (d.isKnown) R.string.result_row_description_known else R.string.result_row_description_unknown,
                        d.id,
                        fmt.formatSpoken(d.depthMeters, d.uncertaintyMeters),
                    ) + if (d.isBestFit) ". " + stringResource(R.string.result_best_fit) else ""
                }
                // One compact row: colour dot, depth in bold, small tags. At least 56 dp for tapping.
                Column(
                    Modifier.fillMaxWidth()
                        .clickable { onSelect(if (selected) null else d.id) }
                        .semantics(mergeDescendants = true) { contentDescription = description }
                        .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent)
                        .heightIn(min = CaptureButtonMinHeight)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DeviceDot(d.isKnown)
                        Text(
                            if (d.isSurfaceLimited) stringResource(R.string.result_depth_uncertain)
                            else fmt.formatWithUncertainty(d.depthMeters, d.uncertaintyMeters),
                            style = MaterialTheme.typography.titleMedium.tabular(),
                            // The uncertain text is long: let it wrap instead of squeezing the "known" tag.
                            modifier = if (d.isSurfaceLimited) Modifier.weight(1f) else Modifier,
                        )
                        // A subtle marker for estimates from noisy readings (the full text is in the description).
                        if (d.isBestFit) {
                            Text("\u2248", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (!d.isSurfaceLimited) Spacer(Modifier.weight(1f))
                        if (d.isKnown) {
                            Text(
                                stringResource(R.string.result_known),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier
                                    .background(MaterialTheme.colorScheme.secondaryContainer, androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                    if (selected) {
                        Text(
                            emphasizedValue(R.string.result_position, fmt.formatLatLon(d.position.latitude, d.position.longitude)),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(start = 24.dp),
                        )
                    }
                }
            }
            if (unresolved.isNotEmpty()) {
                // One collapsed row for everything that could not be located, grouped by reason.
                Row(
                    Modifier.fillMaxWidth().clickable { failuresExpanded = !failuresExpanded }
                        .heightIn(min = CaptureButtonMinHeight).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        pluralStringResource(R.plurals.result_unlocated, unresolved.size, unresolved.size),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(stringResource(if (failuresExpanded) R.string.action_hide else R.string.action_show))
                }
                if (failuresExpanded) {
                    groupFailures(unresolved).forEach { g ->
                        Text(failureGroupText(g), Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun failureGroupText(g: FailureGroup): String {
    val base = when (val f = g.failure) {
        is DeviceFailure.MissingAtPoints -> stringResource(
            R.string.result_group_missing,
            pluralStringResource(R.plurals.phrase_devices, g.count, g.count),
            pluralStringResource(
                R.plurals.phrase_points, f.points.distinct().size,
                joinPointNumbers(f.points, stringResource(R.string.list_and)),
            ),
        )
        is DeviceFailure.Geometry, DeviceFailure.Impossible -> pluralStringResource(R.plurals.result_group_geometry, g.count, g.count)
    }
    return if (g.knownCount > 0) base + " " + stringResource(R.string.result_group_known, g.knownCount) else base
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
            Text(
                stringResource(R.string.known_toggle_reason),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = enabled, onCheckedChange = onToggle)
    }
}

/** Gear glyph drawn with the canvas, so no icon library is needed. */
@Composable
fun SettingsGearIcon(color: androidx.compose.ui.graphics.Color) {
    androidx.compose.foundation.Canvas(Modifier.size(24.dp)) {
        val c = center
        val outer = size.minDimension * 0.34f
        val stroke = 2.dp.toPx()
        drawCircle(color, radius = outer, style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke))
        drawCircle(color, radius = outer * 0.38f)
        for (i in 0 until 8) {
            val angle = Math.toRadians(i * 45.0)
            val dx = Math.cos(angle).toFloat()
            val dy = Math.sin(angle).toFloat()
            drawLine(
                color,
                androidx.compose.ui.geometry.Offset(c.x + dx * outer, c.y + dy * outer),
                androidx.compose.ui.geometry.Offset(c.x + dx * (outer + size.minDimension * 0.14f), c.y + dy * (outer + size.minDimension * 0.14f)),
                strokeWidth = stroke * 1.6f,
            )
        }
    }
}

/**
 * Settings in a modal bottom sheet (it is centred and width-limited on wide screens). Holds the
 * guide, offline mode with "Save this area", the known-devices opt-in and, in debug builds, demo mode.
 * Units and distance calibration have their own sections.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsSheet(
    knownDevices: Boolean,
    onToggleKnown: (Boolean) -> Unit,
    demoAvailable: Boolean,
    demoActive: Boolean,
    onDemoChange: (Boolean) -> Unit,
    mapSettings: (@Composable () -> Unit)?,
    calibration: RssiDistanceModel,
    unit: LengthUnit,
    onEvent: (UiEvent) -> Unit,
    onDismiss: () -> Unit,
) {
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        SettingsContent(
            knownDevices, onToggleKnown, demoAvailable, demoActive, onDemoChange, mapSettings,
            calibration = calibration,
            unit = unit,
            onUnitChange = { onEvent(UiEvent.SetUnit(it)) },
            onCalibrationChange = { tx, n -> onEvent(UiEvent.SetCalibration(tx, n)) },
            onCalibrationReset = { onEvent(UiEvent.ResetCalibration) },
        )
    }
}

@Composable
fun SettingsContent(
    knownDevices: Boolean,
    onToggleKnown: (Boolean) -> Unit,
    demoAvailable: Boolean,
    demoActive: Boolean,
    onDemoChange: (Boolean) -> Unit,
    mapSettings: (@Composable () -> Unit)?,
    calibration: RssiDistanceModel = RssiDistanceModel(),
    unit: LengthUnit = LengthUnit.METERS,
    onUnitChange: (LengthUnit) -> Unit = {},
    onCalibrationChange: (Double, Double) -> Unit = { _, _ -> },
    onCalibrationReset: () -> Unit = {},
    modifier: Modifier = Modifier,
    guideExpandedInitially: Boolean = false,
) {
    var guideExpanded by rememberSaveable { mutableStateOf(guideExpandedInitially) }
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.action_settings), style = MaterialTheme.typography.headlineSmall)
        UnitSection(unit, onUnitChange)
        GuideSection(guideExpanded) { guideExpanded = !guideExpanded }
        CalibrationSection(calibration, onCalibrationChange, onCalibrationReset)
        mapSettings?.invoke()
        KnownDevicesToggle(knownDevices, onToggleKnown)
        if (demoAvailable) {
            // Debug builds only: the hook reports available = false in release.
            Row(Modifier.fillMaxWidth().heightIn(min = CaptureButtonMinHeight), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.demo_toggle_title), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.demo_toggle_note),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = demoActive, onCheckedChange = onDemoChange)
            }
        }
    }
}

@Composable
private fun GuideSection(expanded: Boolean, onToggle: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onToggle).heightIn(min = CaptureButtonMinHeight),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.guide_title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(if (expanded) R.string.action_hide else R.string.action_show))
            }
            if (expanded) {
                Text(stringResource(R.string.guide_1))
                Text(stringResource(R.string.guide_2, LocalUnitFormatter.current.formatApprox(15.0)))
                Text(stringResource(R.string.guide_3), fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.guide_4), Modifier.padding(bottom = 12.dp))
            }
        }
    }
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

/** Persistent, impossible-to-miss marker while simulated data is in use (debug builds only). */
@Composable
fun DemoBanner(modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError) {
        Text(
            stringResource(R.string.demo_banner),
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
    }
}
