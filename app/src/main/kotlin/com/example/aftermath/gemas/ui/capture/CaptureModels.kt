package com.example.aftermath.gemas.ui.capture

import com.example.aftermath.gemas.domain.DeviceFailure
import com.example.aftermath.gemas.domain.GeoPoint
import com.example.aftermath.gemas.domain.LocalPoint
import com.example.aftermath.gemas.domain.RssiDistanceModel

/** Timing of one capture. Defaults follow CLAUDE.md: about 5 s RSSI, about 10 s GPS, 5 min session. */
data class CaptureConfig(
    val rssiDurationMs: Long = 5_000,
    val gpsDurationMs: Long = 10_000,
    val sessionMaxAgeMs: Long = 5 * 60_000,
    val progressStepMs: Long = 100,
)

enum class PointStatus { EMPTY, CAPTURING, CAPTURED }

data class PointState(
    val status: PointStatus = PointStatus.EMPTY,
    /** 0..1 while capturing. */
    val progress: Float = 0f,
    /** Height of this spot relative to P1 in meters (default 0). */
    val heightOffsetMeters: Double = 0.0,
    val position: GeoPoint? = null,
    val accuracyMeters: Double? = null,
    val deviceCount: Int = 0,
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
    data object NoGpsFix : Problem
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

data class UiState(
    val points: List<PointState> = List(3) { PointState() },
    val knownDevicesOptIn: Boolean = false,
    /** When true the map must not touch the network (cached tiles and the meter grid only). */
    val offlineMode: Boolean = false,
    val calibration: RssiDistanceModel = RssiDistanceModel(),
    val result: ResultState? = null,
    val warnings: Set<Warning> = emptySet(),
    val problem: Problem? = null,
    val headingDegrees: Float? = null,
) {
    val allCaptured: Boolean get() = points.all { it.status == PointStatus.CAPTURED }
    val capturing: Boolean get() = points.any { it.status == PointStatus.CAPTURING }
}

sealed interface UiEvent {
    data class StartCapture(val pointIndex: Int) : UiEvent
    data class SetHeightOffset(val pointIndex: Int, val meters: Double) : UiEvent
    data class RedoPoint(val pointIndex: Int) : UiEvent
    data object Reset : UiEvent
    data object Compute : UiEvent
    data class SetKnownDevicesOptIn(val enabled: Boolean) : UiEvent
    data class SetOfflineMode(val enabled: Boolean) : UiEvent
    data class SetCalibration(val txPower: Double, val pathLossExponent: Double) : UiEvent
    data class SetCompassActive(val active: Boolean) : UiEvent
    data object DismissProblem : UiEvent
}
