package io.github.vincentmichael089.rssidepth.ui.capture

import io.github.vincentmichael089.rssidepth.domain.DeviceFailure
import io.github.vincentmichael089.rssidepth.domain.GeoPoint
import io.github.vincentmichael089.rssidepth.domain.LocalPoint
import io.github.vincentmichael089.rssidepth.domain.RssiDistanceModel
import io.github.vincentmichael089.rssidepth.format.LengthUnit

/** Timing of one capture. Defaults follow CLAUDE.md: about 5 s RSSI, about 10 s GPS, 5 min session. */
data class CaptureConfig(
    val rssiDurationMs: Long = 5_000,
    val gpsDurationMs: Long = 10_000,
    val sessionMaxAgeMs: Long = 5 * 60_000,
    val progressStepMs: Long = 100,
    /** How long a point waits for its first good GPS fix after the RSSI window has finished. */
    val gpsWaitTimeoutMs: Long = 60_000,
    /** A fix newer than this may stand in for a capture window in which no fix arrived. */
    val freshFixMaxAgeMs: Long = 5_000,
    /** No fix for this long turns the GPS status back to Searching. */
    val staleFixMs: Long = 15_000,
    /** The my-location marker is drawn greyed when the newest fix is older than this. */
    val markerStaleMs: Long = 30_000,
    /** How long "Start over" can be undone. */
    val undoWindowMs: Long = 5_000,
    /** The fix a waiting point accepts must be at least this accurate (meters). */
    val goodFixMaxAccuracyMeters: Double = 50.0,
)

enum class PointStatus {
    EMPTY,
    CAPTURING,

    /** Signal readings are done; the point waits for its first good GPS fix. */
    WAITING_FOR_GPS,
    CAPTURED,
}

enum class GpsUnavailableReason { NOT_STARTED, PERMISSION_MISSING, GPS_OFF }

/** What the GPS chip shows. Satellite count is null when the platform cannot report it. */
sealed interface GpsStatus {
    data class Searching(val satellites: Int? = null) : GpsStatus

    /** Stopped on purpose after the result; a tap resumes it. Not an error. */
    data object Paused : GpsStatus
    data class Ready(val accuracyMeters: Double) : GpsStatus
    data class Unavailable(val reason: GpsUnavailableReason) : GpsStatus
}

data class PointState(
    val status: PointStatus = PointStatus.EMPTY,
    /** 0..1 while capturing. */
    val progress: Float = 0f,
    val position: GeoPoint? = null,
    val accuracyMeters: Double? = null,
    val deviceCount: Int = 0,
    /** Devices heard so far while recording; independent of GPS. */
    val liveDeviceCount: Int = 0,
    /** Whole seconds of the capture window still to go, while recording. */
    val secondsLeft: Int = 0,
    /** True once this point was recorded at least once; stays true after Redo ("record again"). */
    val hasBeenRecorded: Boolean = false,
)

sealed interface Warning {
    /** Devices seen at an earlier point but missing at a later one: redo the capture. */
    data class DeviceLost(val count: Int) : Warning

    /** GPS accuracy is poor relative to the triangle: walk a wider triangle. */
    data object GpsPoor : Warning

    /** Captures older than the session limit: Bluetooth addresses may have rotated. */
    data object SessionTooOld : Warning
}

/** Something the user must act on. Never contains addresses or locations. */
sealed interface Problem {
    data class PermissionMissing(val permission: String) : Problem
    data class SourceOff(val what: String) : Problem
    data class NotSupported(val what: String) : Problem
    /** No usable GPS fix arrived within the waiting time. */
    data object GpsTimeout : Problem
    data object NotAllCaptured : Problem
}

/** A device in the result. [id] is an anonymous running number; the address never leaves the ViewModel. */
sealed interface DeviceOutcome {
    val id: Int
    val isKnown: Boolean

    data class Located(
        override val id: Int,
        override val isKnown: Boolean,
        val depthMeters: Double,
        val local: LocalPoint,
        val position: GeoPoint,
        /** Strongest median RSSI (dBm) over the three points: a tie-breaker when sorting. */
        val signalDbm: Double,
        /** About one standard deviation of the depth in meters (from RSSI noise). */
        val uncertaintyMeters: Double = 0.0,
        /** True when the depth is a least-squares best fit of noisy readings, not the exact solution. */
        val isBestFit: Boolean = false,
        /**
         * True when the fit ended at the surface limit: the depth is unknown ("could be deeper"),
         * [depthMeters] (0) must not be shown as a measurement. The position is still the best fit.
         */
        val isSurfaceLimited: Boolean = false,
    ) : DeviceOutcome

    data class Unresolved(
        override val id: Int,
        override val isKnown: Boolean,
        val failure: DeviceFailure,
    ) : DeviceOutcome
}

data class ResultState(
    val pointPositions: List<GeoPoint>,
    val sidesMeters: Triple<Double, Double, Double>,
    val devices: List<DeviceOutcome>,
    val gpsPoor: Boolean,
)

/** Latest GPS position for the "my location" marker on the map. */
data class MyLocation(val position: GeoPoint, val accuracyMeters: Double, val stale: Boolean = false)

data class UiState(
    val points: List<PointState> = List(3) { PointState() },
    val knownDevicesOptIn: Boolean = false,
    /** When true the map must not touch the network (cached tiles and the meter grid only). */
    val offlineMode: Boolean = false,
    /** First GPS position seen, so the map can centre on the user before point 1 exists. */
    val firstFixPosition: GeoPoint? = null,
    val myLocation: MyLocation? = null,
    val gps: GpsStatus = GpsStatus.Unavailable(GpsUnavailableReason.NOT_STARTED),
    val calibration: RssiDistanceModel = RssiDistanceModel(),
    /** Display unit for every length; the values themselves stay in meters. */
    val unit: LengthUnit = LengthUnit.METERS,
    val result: ResultState? = null,
    val warnings: Set<Warning> = emptySet(),
    val problem: Problem? = null,
    val headingDegrees: Float? = null,
    /** Whether the phone has a compass sensor at all (decides if "follow heading" is offered). */
    val compassAvailable: Boolean = false,
    /** True for a few seconds after "Start over": the snackbar offers Undo. */
    val undoAvailable: Boolean = false,
) {
    val allCaptured: Boolean get() = points.all { it.status == PointStatus.CAPTURED }
    val capturing: Boolean
        get() = points.any { it.status == PointStatus.CAPTURING || it.status == PointStatus.WAITING_FOR_GPS }
}

sealed interface UiEvent {
    data class StartCapture(val pointIndex: Int) : UiEvent
    data class RedoPoint(val pointIndex: Int) : UiEvent
    data object Reset : UiEvent

    /** "Start over" with Undo: clears everything but keeps a snapshot for [CaptureConfig.undoWindowMs]. */
    data object StartOver : UiEvent

    /** Restores the snapshot taken by [StartOver], if it has not expired. */
    data object UndoStartOver : UiEvent

    /** Wakes the GPS again after the result (the user tapped the paused chip). */
    data object ResumeGps : UiEvent
    data object Compute : UiEvent
    data class SetKnownDevicesOptIn(val enabled: Boolean) : UiEvent
    /** The screen is visible and location permission is granted: GPS may run. */
    data class SetLocationActive(val active: Boolean) : UiEvent
    data class SetOfflineMode(val enabled: Boolean) : UiEvent
    data class SetCalibration(val txPower: Double, val pathLossExponent: Double) : UiEvent
    data object ResetCalibration : UiEvent
    data class SetUnit(val unit: LengthUnit) : UiEvent
    data class SetCompassActive(val active: Boolean) : UiEvent
    data object DismissProblem : UiEvent
}
