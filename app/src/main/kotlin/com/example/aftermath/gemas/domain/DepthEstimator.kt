package com.example.aftermath.gemas.domain

import kotlin.math.hypot
import kotlin.math.min

/** What was captured at one of the three points: an averaged fix and the median RSSI per device. */
data class CapturedPoint(
    val fix: AggregatedFix,
    /** Median RSSI in dBm by internal device key (never shown to the user). */
    val rssiByDevice: Map<String, Double>,
)

sealed interface DeviceFailure {
    /** The device has no usable reading at these points (1-based). Redo the capture. */
    data class MissingAtPoints(val points: List<Int>) : DeviceFailure

    /** The geometry (triangle or measured distances) is not valid. */
    data class Geometry(val error: TetrahedronError) : DeviceFailure
}

sealed interface DeviceEstimate {
    val deviceKey: String

    data class Estimated(
        override val deviceKey: String,
        /** Depth below the P1-P2-P3 plane in meters (assumed below, sign is not observable). */
        val depthMeters: Double,
        /** Horizontal position of the device in the local frame (origin P1, x east, y north). */
        val local: LocalPoint,
        val position: GeoPoint,
        val slantMeters: Triple<Double, Double, Double>,
    ) : DeviceEstimate

    data class Failed(override val deviceKey: String, val failure: DeviceFailure) : DeviceEstimate
}

data class DepthReport(
    /** The three points in the local frame (origin P1). */
    val points: List<LocalPoint>,
    /** Triangle sides P1P2, P1P3, P2P3 in meters. */
    val sides: Triple<Double, Double, Double>,
    val estimates: List<DeviceEstimate>,
    /** True when the worst GPS accuracy is at least a quarter of the shortest side. */
    val gpsAccuracyPoor: Boolean,
)

/**
 * Combines three captured points into one estimate per device.
 * No Android dependencies: feed it the aggregated readings.
 */
class DepthEstimator(private val rssiModel: RssiDistanceModel = RssiDistanceModel()) {

    fun estimate(p1: CapturedPoint, p2: CapturedPoint, p3: CapturedPoint): DepthReport {
        val projection = LocalProjection(p1.fix.position)
        val l1 = LocalPoint(0.0, 0.0)
        val l2 = projection.toLocal(p2.fix.position)
        val l3 = projection.toLocal(p3.fix.position)
        val s12 = distance(l1, l2)
        val s13 = distance(l1, l3)
        val s23 = distance(l2, l3)

        val keys = (p1.rssiByDevice.keys + p2.rssiByDevice.keys + p3.rssiByDevice.keys).sorted()
        val estimates = keys.map { key -> estimateDevice(key, p1, p2, p3, projection, l2, l3, s12, s13, s23) }

        val worstAccuracy = maxOf(p1.fix.accuracyMeters, p2.fix.accuracyMeters, p3.fix.accuracyMeters)
        val shortest = min(s12, min(s13, s23))
        return DepthReport(
            points = listOf(l1, l2, l3),
            sides = Triple(s12, s13, s23),
            estimates = estimates,
            gpsAccuracyPoor = worstAccuracy * 4.0 >= shortest,
        )
    }

    private fun estimateDevice(
        key: String,
        p1: CapturedPoint, p2: CapturedPoint, p3: CapturedPoint,
        projection: LocalProjection,
        l2: LocalPoint, l3: LocalPoint,
        s12: Double, s13: Double, s23: Double,
    ): DeviceEstimate {
        val slants = listOf(p1, p2, p3).map { point ->
            point.rssiByDevice[key]?.let { rssiModel.distanceMeters(it) }
        }
        val missing = slants.withIndex().filter { it.value == null }.map { it.index + 1 }
        if (missing.isNotEmpty()) {
            return DeviceEstimate.Failed(key, DeviceFailure.MissingAtPoints(missing))
        }
        val (d1, d2, d3) = slants.map { it!! }

        return when (val result = Tetrahedron.solve(s12, s13, s23, d1, d2, d3)) {
            is TetrahedronResult.Failure ->
                DeviceEstimate.Failed(key, DeviceFailure.Geometry(result.error))
            is TetrahedronResult.Success -> {
                val g = result.geometry
                val local = trilaterate(l2, l3, g.horizontal)
                DeviceEstimate.Estimated(
                    deviceKey = key,
                    depthMeters = g.height,
                    local = local,
                    position = projection.toGeo(local),
                    slantMeters = Triple(d1, d2, d3),
                )
            }
        }
    }

    /**
     * Horizontal position from the distances to P1 (origin), P2 and P3. The base is known to be
     * non-degenerate here, so the 2x2 system is solvable. Subtracting the circle equations
     * gives a linear system; with exact distances all three circles meet in one point.
     */
    private fun trilaterate(p2: LocalPoint, p3: LocalPoint, r: HorizontalDistances): LocalPoint {
        val a11 = 2 * p2.east
        val a12 = 2 * p2.north
        val a21 = 2 * p3.east
        val a22 = 2 * p3.north
        val b1 = r.toP1 * r.toP1 - r.toP2 * r.toP2 + p2.east * p2.east + p2.north * p2.north
        val b2 = r.toP1 * r.toP1 - r.toP3 * r.toP3 + p3.east * p3.east + p3.north * p3.north
        val det = a11 * a22 - a12 * a21
        return LocalPoint(
            east = (b1 * a22 - a12 * b2) / det,
            north = (a11 * b2 - b1 * a21) / det,
        )
    }

    private fun distance(a: LocalPoint, b: LocalPoint) = hypot(a.east - b.east, a.north - b.north)
}
