package io.github.vincentmichael089.rssidepth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import io.github.vincentmichael089.rssidepth.domain.DeviceFailure
import io.github.vincentmichael089.rssidepth.domain.GeoPoint
import io.github.vincentmichael089.rssidepth.domain.LocalPoint
import io.github.vincentmichael089.rssidepth.format.LengthUnit
import io.github.vincentmichael089.rssidepth.format.UnitFormatter
import io.github.vincentmichael089.rssidepth.domain.RssiDistanceModel
import io.github.vincentmichael089.rssidepth.domain.TetrahedronError
import androidx.compose.foundation.layout.padding
import io.github.vincentmichael089.rssidepth.ui.capture.CaptureScreen
import io.github.vincentmichael089.rssidepth.ui.capture.SettingsContent
import io.github.vincentmichael089.rssidepth.ui.map.MapPaneLayout
import io.github.vincentmichael089.rssidepth.ui.map.CompassButton
import io.github.vincentmichael089.rssidepth.ui.map.MapSettings
import io.github.vincentmichael089.rssidepth.ui.map.RotationMode
import io.github.vincentmichael089.rssidepth.ui.capture.GpsStatus
import io.github.vincentmichael089.rssidepth.ui.capture.GpsUnavailableReason
import io.github.vincentmichael089.rssidepth.ui.capture.DeviceOutcome
import io.github.vincentmichael089.rssidepth.ui.capture.PointState
import io.github.vincentmichael089.rssidepth.ui.capture.PointStatus
import io.github.vincentmichael089.rssidepth.ui.capture.ResultState
import io.github.vincentmichael089.rssidepth.ui.capture.UiState
import io.github.vincentmichael089.rssidepth.ui.capture.Warning
import io.github.vincentmichael089.rssidepth.ui.theme.GemasTheme

// ---- Device and theme matrix -------------------------------------------------------------

@Preview(name = "small phone", group = "light", device = "spec:width=360dp,height=640dp,dpi=420")
@Preview(name = "large phone", group = "light", device = "spec:width=411dp,height=891dp,dpi=420")
@Preview(name = "landscape", group = "light", device = "spec:width=891dp,height=411dp,dpi=420")
@Preview(name = "foldable", group = "light", device = "spec:width=673dp,height=841dp,dpi=420")
@Preview(name = "tablet", group = "light", device = "spec:width=1280dp,height=800dp,dpi=240")
@Preview(name = "font scale 2", group = "light", device = "spec:width=360dp,height=640dp,dpi=420", fontScale = 2.0f)
annotation class LightDevices

@Preview(name = "small phone dark", group = "dark", device = "spec:width=360dp,height=640dp,dpi=420", uiMode = 0x21)
@Preview(name = "large phone dark", group = "dark", device = "spec:width=411dp,height=891dp,dpi=420", uiMode = 0x21)
@Preview(name = "landscape dark", group = "dark", device = "spec:width=891dp,height=411dp,dpi=420", uiMode = 0x21)
@Preview(name = "foldable dark", group = "dark", device = "spec:width=673dp,height=841dp,dpi=420", uiMode = 0x21)
@Preview(name = "tablet dark", group = "dark", device = "spec:width=1280dp,height=800dp,dpi=240", uiMode = 0x21)
@Preview(name = "font scale 2 dark", group = "dark", device = "spec:width=360dp,height=640dp,dpi=420", fontScale = 2.0f, uiMode = 0x21)
annotation class DarkDevices

@Preview(name = "small phone", device = "spec:width=360dp,height=640dp,dpi=420")
@Preview(name = "small phone dark", device = "spec:width=360dp,height=640dp,dpi=420", uiMode = 0x21)
annotation class SmallPhoneBothThemes

// ---- Fixtures --------------------------------------------------------------------------

private val captured = PointState(
    status = PointStatus.CAPTURED,
    progress = 1f,
    position = GeoPoint(-6.2, 106.8),
    accuracyMeters = 4.0,
    deviceCount = 3,
)

private val emptyState = UiState()

// P1 recorded, P2 next.
private val partialState = UiState(
    gps = GpsStatus.Ready(23.0),
    points = listOf(captured.copy(hasBeenRecorded = true), PointState(), PointState()),
)

// P1 recorded and P2's signal readings are done, waiting for a GPS position.
private val waitingState = UiState(
    gps = GpsStatus.Searching(5),
    points = listOf(captured.copy(hasBeenRecorded = true), PointState(PointStatus.WAITING_FOR_GPS, 1f, hasBeenRecorded = false), PointState()),
)

// P2 was recorded, redone, and is the next target ("Record point 2 again").
private val redoState = UiState(
    gps = GpsStatus.Ready(4.0),
    points = listOf(captured.copy(hasBeenRecorded = true), PointState(hasBeenRecorded = true), captured.copy(hasBeenRecorded = true)),
)

private val capturingState = UiState(
    headingDegrees = 30f,
    gps = GpsStatus.Searching(7),
    points = listOf(captured, PointState(PointStatus.CAPTURING, 0.45f, liveDeviceCount = 3, secondsLeft = 6), PointState()),
)

private val resultState = UiState(
    headingDegrees = 30f,
    gps = GpsStatus.Paused,
    points = listOf(captured, captured, captured),
    knownDevicesOptIn = true,
    warnings = setOf(Warning.DeviceLost(1)),
    result = ResultState(
        pointPositions = listOf(GeoPoint(-6.2, 106.8), GeoPoint(-6.2, 106.80009), GeoPoint(-6.19993, 106.80003)),
        sidesMeters = Triple(10.0, 8.5, 11.0),
        devices = listOf(
            DeviceOutcome.Located(1, true, 1.8, LocalPoint(4.0, 3.0), GeoPoint(-6.199973, 106.800036), -62.0, uncertaintyMeters = 0.3),
            DeviceOutcome.Located(2, false, 5.2, LocalPoint(8.0, 2.0), GeoPoint(-6.199982, 106.800072), -70.0, uncertaintyMeters = 1.2, isBestFit = true),
            DeviceOutcome.Located(3, false, 0.0, LocalPoint(2.0, 5.0), GeoPoint(-6.199955, 106.800018), -75.0, uncertaintyMeters = 1.5, isSurfaceLimited = true),
            DeviceOutcome.Unresolved(4, false, DeviceFailure.MissingAtPoints(listOf(2))),
            DeviceOutcome.Unresolved(5, false, DeviceFailure.Geometry(TetrahedronError.InconsistentEdges)),
        ),
        gpsPoor = false,
    ),
)

// About 20 devices: 14 located (shallowest first) and 6 that could not be located.
private val manyDevicesState = resultState.let { base ->
    val depths = listOf(0.8, 1.2, 1.5, 1.9, 2.4, 2.4, 3.0, 3.3, 3.9, 4.4, 4.8, 5.2, 5.9, 6.5)
    val located = depths.mapIndexed { i, d ->
        DeviceOutcome.Located(
            i + 1, i == 2, d, LocalPoint(1.0 + i, 2.0), GeoPoint(-6.19998 - i * 1e-6, 106.80001 + i * 1e-6), -60.0 - i,
            uncertaintyMeters = 0.2 + i * 0.1, isBestFit = i % 3 == 1,
        )
    }
    val failed = listOf(
        DeviceOutcome.Unresolved(15, false, DeviceFailure.MissingAtPoints(listOf(2))),
        DeviceOutcome.Unresolved(16, false, DeviceFailure.MissingAtPoints(listOf(2))),
        DeviceOutcome.Unresolved(17, true, DeviceFailure.MissingAtPoints(listOf(2))),
        DeviceOutcome.Unresolved(18, false, DeviceFailure.MissingAtPoints(listOf(3))),
        DeviceOutcome.Unresolved(19, false, DeviceFailure.MissingAtPoints(listOf(1, 2))),
        DeviceOutcome.Unresolved(20, false, DeviceFailure.Geometry(TetrahedronError.InconsistentEdges)),
    )
    base.copy(
        warnings = setOf(Warning.DeviceLost(4)),
        result = base.result!!.copy(devices = located + failed),
    )
}

@Composable
private fun widthClassForScreen(): WindowWidthSizeClass {
    val w = LocalConfiguration.current.screenWidthDp
    return when {
        w < 600 -> WindowWidthSizeClass.Compact
        w < 840 -> WindowWidthSizeClass.Medium
        else -> WindowWidthSizeClass.Expanded
    }
}

/**
 * Stand-in for the osmdroid map, which cannot render in layoutlib. It uses the real pane layout
 * (north arrow, hint, zoom buttons, legend) and draws the two things osmdroid draws itself, the
 * scale bar and the attribution, at the same places, so overlaps would show up here.
 */
private val fakeMap: @Composable (Modifier, Boolean) -> Unit = { modifier, fill ->
    val state = LocalPreviewState.current
    MapPaneLayout(
        state = state,
        selected = null,
        hasTarget = state.points[0].position != null,
        fillHeight = fill,
        modifier = modifier,
        onZoomIn = {},
        onZoomOut = {},
        onMyLocation = {},
        onGpsClick = {},
        mode = RotationMode.NORTH_UP,
        orientationDegrees = 0f,
        onCompassClick = {},
        locationMessage = null,
    ) {
        Box(Modifier.matchParentSize().background(androidx.compose.ui.graphics.Color(0xFFCFE3C8)), contentAlignment = Alignment.Center) {
            Text("Map tiles")
        }
        // The scale bar the real map draws: label above the line, which is 56 dp above the bottom.
        Text(io.github.vincentmichael089.rssidepth.ui.theme.LocalUnitFormatter.current.formatScale(500.0), Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 60.dp))
        // The attribution pill the real map draws, bottom-right.
        androidx.compose.material3.Surface(
            Modifier.align(Alignment.BottomEnd).padding(end = 6.dp, bottom = 4.dp),
            color = androidx.compose.ui.graphics.Color(0xCCFFFFFF),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(6.dp),
        ) {
            Text(
                "\u00A9 OpenStreetMap contributors", Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                color = androidx.compose.ui.graphics.Color.Black,
                fontSize = with(androidx.compose.ui.platform.LocalDensity.current) { 11.dp.toSp() },
                lineHeight = with(androidx.compose.ui.platform.LocalDensity.current) { 14.dp.toSp() },
            )
        }
    }
}

private val LocalPreviewState = androidx.compose.runtime.staticCompositionLocalOf { UiState() }

@Composable
private fun Host(state: UiState, dark: Boolean, pointsExpanded: Boolean = false, demo: Boolean = false, failuresExpanded: Boolean = false) {
    GemasTheme(darkTheme = dark, unitFormatter = UnitFormatter(state.unit)) {
        androidx.compose.runtime.CompositionLocalProvider(LocalPreviewState provides state) {
        CaptureScreen(
            state = state,
            widthClass = widthClassForScreen(),
            permissionDenied = false,
            onCapture = {},
            onToggleKnown = {},
            onEvent = {},
            selectedDeviceId = 1,
            pointsExpandedInitially = pointsExpanded,
            failuresExpandedInitially = failuresExpanded,
            demoAvailable = demo,
            demoActive = demo,
            mapPane = fakeMap,
            mapSettings = { MapSettings(state.offlineMode, {}) },
            modifier = Modifier.fillMaxSize(),
        )
        }
    }
}

// ---- Tests: reference images are recorded with updateDebugScreenshotTest -----------------

@PreviewTest @LightDevices @Composable
fun ResultLight() = Host(resultState, dark = false)

@PreviewTest @DarkDevices @Composable
fun ResultDark() = Host(resultState, dark = true)

@PreviewTest @SmallPhoneBothThemes @Composable
fun EmptySmall() = Host(emptyState, dark = androidx.compose.foundation.isSystemInDarkTheme())

@PreviewTest @SmallPhoneBothThemes @Composable
fun CapturingSmall() = Host(capturingState, dark = androidx.compose.foundation.isSystemInDarkTheme())

// Tall viewports show the whole scrolling column, including the result list and the toggle.
@Preview(name = "tall phone", device = "spec:width=360dp,height=1700dp,dpi=420")
@Preview(name = "tall phone dark", device = "spec:width=360dp,height=1700dp,dpi=420", uiMode = 0x21)
@Preview(name = "tall font scale 2", device = "spec:width=360dp,height=3200dp,dpi=420", fontScale = 2.0f)
annotation class TallPhone

@PreviewTest @TallPhone @Composable
fun ResultTall() = Host(resultState.copy(offlineMode = true), dark = androidx.compose.foundation.isSystemInDarkTheme())

// ResultTall above shows the phone after "Show result" (points collapsed); this one expands them.
@Preview(name = "tall phone expanded", device = "spec:width=360dp,height=1700dp,dpi=420")
annotation class TallPhoneLight

@PreviewTest @TallPhoneLight @Composable
fun ResultExpandedTall() = Host(resultState, dark = false, pointsExpanded = true)

// ---- The single capture button in each of its states --------------------------------------

@PreviewTest @SmallPhoneBothThemes @Composable
fun PartialSmall() = Host(partialState, dark = androidx.compose.foundation.isSystemInDarkTheme())

@PreviewTest @SmallPhoneBothThemes @Composable
fun WaitingGpsSmall() = Host(waitingState, dark = androidx.compose.foundation.isSystemInDarkTheme())

@PreviewTest @SmallPhoneBothThemes @Composable
fun RedoSmall() = Host(redoState, dark = androidx.compose.foundation.isSystemInDarkTheme())

@PreviewTest @TallPhone @Composable
fun CapturingTall() = Host(capturingState, dark = androidx.compose.foundation.isSystemInDarkTheme())

@PreviewTest @TallPhone @Composable
fun RedoTall() = Host(redoState, dark = androidx.compose.foundation.isSystemInDarkTheme())

// Demo mode (debug builds only): the persistent banner above everything else.
@PreviewTest @SmallPhoneBothThemes @Composable
fun DemoSmall() = Host(partialState, dark = androidx.compose.foundation.isSystemInDarkTheme(), demo = true)

// The "My location" button with the no-fix message (the map itself is a stand-in).
@Composable
private fun MyLocationMessage(dark: Boolean) {
    GemasTheme(darkTheme = dark) {
        androidx.compose.material3.Surface {
            MapPaneLayout(
                state = UiState(headingDegrees = 30f), selected = null, hasTarget = true, fillHeight = false,
                modifier = Modifier.fillMaxSize(), onZoomIn = {}, onZoomOut = {}, onMyLocation = {}, onGpsClick = {},
                mode = RotationMode.NORTH_UP, orientationDegrees = 0f, onCompassClick = {},
                locationMessage = "No GPS position yet",
            ) {
                Box(Modifier.matchParentSize().background(androidx.compose.ui.graphics.Color(0xFFCFE3C8)))
            }
        }
    }
}

@PreviewTest @SmallPhoneBothThemes @Composable
fun MyLocationNoFix() = MyLocationMessage(dark = androidx.compose.foundation.isSystemInDarkTheme())

// Twenty devices: located ones listed shallowest first, failures in one collapsed row.
@Preview(name = "very tall phone", device = "spec:width=360dp,height=2600dp,dpi=420")
@Preview(name = "very tall phone dark", device = "spec:width=360dp,height=2600dp,dpi=420", uiMode = 0x21)
annotation class VeryTallPhone

@PreviewTest @VeryTallPhone @Composable
fun ManyDevicesTall() = Host(manyDevicesState, dark = androidx.compose.foundation.isSystemInDarkTheme())

// The Settings sheet content (the real ModalBottomSheet opens a window that layoutlib cannot draw).
@Preview(name = "settings small phone", device = "spec:width=360dp,height=900dp,dpi=420")
@Preview(name = "settings landscape", device = "spec:width=891dp,height=700dp,dpi=420")
@Preview(name = "settings font scale 2", device = "spec:width=360dp,height=1700dp,dpi=420", fontScale = 2.0f)
annotation class SettingsDevices

@Composable
private fun SettingsHost(
    dark: Boolean,
    offline: Boolean = false,
    guideOpen: Boolean = false,
    calibration: RssiDistanceModel = RssiDistanceModel(),
    unit: LengthUnit = LengthUnit.METERS,
) {
    GemasTheme(darkTheme = dark, unitFormatter = UnitFormatter(unit)) {
        androidx.compose.material3.Surface(Modifier.fillMaxSize()) {
            SettingsContent(
                knownDevices = true, onToggleKnown = {}, demoAvailable = true, demoActive = false, onDemoChange = {},
                mapSettings = { MapSettings(offline, {}) },
                calibration = calibration,
                unit = unit,
                guideExpandedInitially = guideOpen,
            )
        }
    }
}

@PreviewTest @SettingsDevices @Composable
fun SettingsSheet() = SettingsHost(dark = false, guideOpen = true)

@Preview(name = "settings small phone dark", device = "spec:width=360dp,height=900dp,dpi=420", uiMode = 0x21)
annotation class SettingsDark

@PreviewTest @SettingsDark @Composable
fun SettingsSheetDark() = SettingsHost(dark = true, offline = true)

// A custom calibration (no preset chip selected) and the rubble preset, small phone and font scale 2.
@PreviewTest @SettingsDevices @Composable
fun SettingsCalibrationRubble() = SettingsHost(dark = false, calibration = RssiDistanceModel(-52.0, 2.7))

@PreviewTest @SettingsDark @Composable
fun SettingsCalibrationCustomDark() = SettingsHost(dark = true, calibration = RssiDistanceModel(-65.0, 3.2))

// Everything in feet: depths, the accuracy chip and the guide text switch together.
@PreviewTest @SmallPhoneBothThemes @Composable
fun ResultFeetSmall() = Host(resultState.copy(unit = LengthUnit.FEET), dark = androidx.compose.foundation.isSystemInDarkTheme())

@PreviewTest @TallPhone @Composable
fun ResultFeetTall() = Host(resultState.copy(unit = LengthUnit.FEET, offlineMode = true), dark = androidx.compose.foundation.isSystemInDarkTheme())

@PreviewTest @SettingsDark @Composable
fun SettingsFeetDark() = SettingsHost(dark = true, guideOpen = true, unit = LengthUnit.FEET)

// The three compass button states: north-up, rotated by hand (free) and following the heading.
@Composable
private fun CompassStates(dark: Boolean) {
    GemasTheme(darkTheme = dark) {
        androidx.compose.material3.Surface(color = androidx.compose.ui.graphics.Color(0xFFCFE3C8)) {
            androidx.compose.foundation.layout.Row(
                Modifier.padding(16.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(16.dp),
            ) {
                CompassButton(RotationMode.NORTH_UP, 0f, true, {}, buttonSize = 56.dp)
                CompassButton(RotationMode.FREE, 40f, true, {}, buttonSize = 56.dp)
                CompassButton(RotationMode.FOLLOW_HEADING, 300f, true, {}, buttonSize = 56.dp)
            }
        }
    }
}

@Preview(name = "compass states", widthDp = 260, heightDp = 100)
@Preview(name = "compass states dark", widthDp = 260, heightDp = 100, uiMode = 0x21)
annotation class CompassPreviews

@PreviewTest @CompassPreviews @Composable
fun CompassButtons() = CompassStates(dark = androidx.compose.foundation.isSystemInDarkTheme())

// Demo state in landscape too: the banner pushes the map down instead of covering its overlays.
@Preview(name = "demo landscape", device = "spec:width=891dp,height=411dp,dpi=420")
annotation class DemoLandscape

@PreviewTest @DemoLandscape @Composable
fun DemoLandscapeState() = Host(partialState.copy(headingDegrees = 30f), dark = false, demo = true)

// The grouped failures expanded: "lost at point 2", "points 1 and 2", plural-aware counts.
@Preview(name = "very tall phone failures", device = "spec:width=360dp,height=2600dp,dpi=420")
annotation class VeryTallFailures

@PreviewTest @VeryTallFailures @Composable
fun ManyDevicesFailuresOpen() = Host(manyDevicesState, dark = false, failuresExpanded = true)

// The demo banner on every size: it pushes the map down; the button stack stays above the attribution.
@PreviewTest @LightDevices @Composable
fun DemoDevices() = Host(partialState.copy(headingDegrees = 30f), dark = false, demo = true)

// "Points cleared" with Undo after Start over, above the bottom bar (the real host is a SnackbarHost).
@Composable
private fun SnackbarState(dark: Boolean) {
    GemasTheme(darkTheme = dark) {
        androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
            CaptureScreen(
                state = emptyState, widthClass = widthClassForScreen(), permissionDenied = false,
                onCapture = {}, onToggleKnown = {}, onEvent = {}, mapPane = fakeMap, modifier = Modifier.fillMaxSize(),
            )
            androidx.compose.material3.Snackbar(
                Modifier.align(Alignment.BottomCenter).padding(start = 8.dp, end = 8.dp, bottom = 88.dp),
                action = {
                    androidx.compose.material3.TextButton(
                        onClick = {},
                        colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = androidx.compose.material3.SnackbarDefaults.actionColor),
                    ) { Text("Undo") }
                },
            ) { Text("Points cleared") }
        }
    }
}

@PreviewTest @SmallPhoneBothThemes @Composable
fun UndoSnackbar() = SnackbarState(dark = androidx.compose.foundation.isSystemInDarkTheme())
