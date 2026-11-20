package io.github.vincentmichael089.rssidepth.ui.capture

import io.github.vincentmichael089.rssidepth.domain.DeviceFailure
import io.github.vincentmichael089.rssidepth.domain.TetrahedronError

/**
 * Located devices with a known depth first, shallowest first; then surface-limited ones ("depth
 * uncertain"), whose stored 0 m is not a real depth. Ties (to the millimeter) by stronger signal first.
 */
fun sortLocated(devices: List<DeviceOutcome.Located>): List<DeviceOutcome.Located> =
    devices.sortedWith(
        compareBy<DeviceOutcome.Located> { it.isSurfaceLimited }
            .thenBy { Math.round(it.depthMeters * 1000.0) }
            .thenByDescending { it.signalDbm },
    )

/** Devices that could not be located for the same reason. */
data class FailureGroup(val failure: DeviceFailure, val count: Int, val knownCount: Int)

/**
 * Groups failures by reason: devices missing at the same points together, geometry errors by kind.
 * Order: missing groups by point list, then geometry groups by name; stable and easy to read.
 */
fun groupFailures(unresolved: List<DeviceOutcome.Unresolved>): List<FailureGroup> =
    unresolved.groupBy { it.failure }
        .map { (failure, list) -> FailureGroup(failure, list.size, list.count { it.isKnown }) }
        .sortedWith(compareBy({ sortKey(it.failure) }, { it.failure.toString() }))

private fun sortKey(f: DeviceFailure): String = when (f) {
    is DeviceFailure.MissingAtPoints -> "0" + f.points.joinToString("")
    DeviceFailure.Impossible -> "2"
    is DeviceFailure.Geometry -> "1" + when (f.error) {
        is TetrahedronError.InvalidInput -> "a"
        TetrahedronError.TriangleInequalityViolated -> "b"
        TetrahedronError.DegenerateBase -> "c"
        TetrahedronError.InconsistentEdges -> "d"
        is TetrahedronError.SlantShorterThanHeight -> "e"
    }
}
