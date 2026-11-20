package io.github.vincentmichael089.rssidepth.ui.capture

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.vincentmichael089.rssidepth.R
import io.github.vincentmichael089.rssidepth.demo.DemoHook
import io.github.vincentmichael089.rssidepth.demo.NoDemoHook
import io.github.vincentmichael089.rssidepth.format.UnitFormatter
import io.github.vincentmichael089.rssidepth.ui.map.MapPane
import io.github.vincentmichael089.rssidepth.ui.theme.LocalUnitFormatter
import io.github.vincentmichael089.rssidepth.ui.map.MapSettings

/** Actions that may need a runtime permission first. Saved as ints across rotation. */
private const val NO_ACTION = -1
private const val ACTION_KNOWN_DEVICES = 100
private const val ACTION_GPS = 101

/**
 * Stateful wrapper: owns the permission flow. Each permission is requested at the moment the user
 * taps the feature that needs it, after a one-line reason.
 */
@Composable
fun CaptureRoute(
    viewModel: CaptureViewModel,
    widthClass: WindowWidthSizeClass,
    modifier: Modifier = Modifier,
    showMap: Boolean = true,
    demoHook: DemoHook = NoDemoHook,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val demoActive by demoHook.active.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var pendingAction by rememberSaveable { mutableIntStateOf(NO_ACTION) }
    var showReason by rememberSaveable { mutableStateOf(false) }
    var denied by rememberSaveable { mutableStateOf(false) }
    var selectedDevice by rememberSaveable { mutableStateOf<Int?>(null) }

    fun perform(action: Int) {
        when (action) {
            ACTION_KNOWN_DEVICES -> viewModel.onEvent(UiEvent.SetKnownDevicesOptIn(true))
            ACTION_GPS -> viewModel.onEvent(UiEvent.SetLocationActive(true))
            else -> viewModel.onEvent(UiEvent.StartCapture(action))
        }
    }

    fun permissionsFor(action: Int): List<String> =
        when (action) {
            ACTION_KNOWN_DEVICES -> Permissions.forKnownDevices(Build.VERSION.SDK_INT)
            ACTION_GPS -> Permissions.forLocation()
            else -> Permissions.forCapture(Build.VERSION.SDK_INT)
        }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val action = pendingAction
        pendingAction = NO_ACTION
        if (action != NO_ACTION && grants.values.all { it }) {
            denied = false
            perform(action)
        } else {
            denied = true
        }
    }

    fun request(action: Int) {
        denied = false
        // Demo mode needs no permissions: nothing real is read.
        if (demoActive || Permissions.missing(context, permissionsFor(action)).isEmpty()) {
            perform(action)
        } else {
            pendingAction = action
            showReason = true
        }
    }

    // GPS warms up while the screen is visible and location permission is already granted.
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        val granted = demoActive || Permissions.missing(context, Permissions.forLocation()).isEmpty()
        viewModel.onEvent(UiEvent.SetLocationActive(granted))
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.onEvent(UiEvent.SetLocationActive(false)) }

    // One formatter for the whole screen; it follows the Settings choice of meters or feet.
    val formatter = remember(state.unit) { UnitFormatter(state.unit) }
    CompositionLocalProvider(LocalUnitFormatter provides formatter) {
    CaptureScreen(
        state = state,
        widthClass = widthClass,
        permissionDenied = denied,
        onCapture = { request(it) },
        onToggleKnown = { on ->
            if (on) request(ACTION_KNOWN_DEVICES) else viewModel.onEvent(UiEvent.SetKnownDevicesOptIn(false))
        },
        onEvent = viewModel::onEvent,
        modifier = modifier,
        demoAvailable = demoHook.available,
        demoActive = demoActive,
        onDemoChange = { on ->
            demoHook.setActive(on)
            viewModel.onEvent(UiEvent.Reset) // old readings would mix real and simulated data
        },
        selectedDeviceId = selectedDevice,
        onSelectDevice = { selectedDevice = it },
        mapPane = if (showMap) { m, fill ->
            MapPane(
                state, selectedDevice, { selectedDevice = it }, viewModel::onEvent,
                onGpsClick = { if (state.gps == GpsStatus.Paused) viewModel.onEvent(UiEvent.ResumeGps) else request(ACTION_GPS) },
                fillHeight = fill, modifier = m,
            )
        } else null,
        mapSettings = if (showMap) {
            { MapSettings(state.offlineMode, { viewModel.onEvent(UiEvent.SetOfflineMode(it)) }) }
        } else null,
    )
    }

    if (showReason && pendingAction != NO_ACTION) {
        PermissionReasonDialog(
            reasonRes = when (pendingAction) {
                ACTION_KNOWN_DEVICES -> R.string.permission_reason_known
                ACTION_GPS -> R.string.permission_reason_gps
                else -> R.string.permission_reason_capture
            },
            onContinue = {
                showReason = false
                launcher.launch(Permissions.missing(context, permissionsFor(pendingAction)).toTypedArray())
            },
            onCancel = {
                showReason = false
                pendingAction = NO_ACTION
            },
        )
    }
}
