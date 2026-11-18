package io.github.vincentmichael089.rssidepth.domain

import kotlin.math.min
import kotlin.math.sqrt

/** What was captured at one of the three points: an averaged fix and the median RSSI per device. */
data class CapturedPoint(
    val fix: AggregatedFix,
    /** Median RSSI in dBm by internal device key (never shown to the user). */
    val rssiByDevice: Map<String, Double>,
    /**
     * Height of the standing spot relative to P1 in meters (positive = higher). Only differences
     * between points matter, so P1 normally keeps the default 0.
     */
    val heightOffsetMeters: Double = 0.0,
) {
    init {
        require(heightOffsetMeters.isFinite()) { "invalid height offset: $heightOffsetMeters" }
    }
}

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
        /**
         * Vertical distance below P1's standing level in meters. The side of the base plane the
         * device is on is not observable, so it is assumed to be below. On steep ground this can
         * be negative (the assumed spot lies above P1's level).
         */
        val depthMeters: Double,
        /** Distance from the (possibly tilted) base plane, h = 3V / A. Equals depth on flat ground. */
        val planeDistanceMeters: Double,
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
    /** Triangle sides P1P2, P1P3, P2P3 in meters, including height differences (3D edges). */
    val sides: Triple<Double, Double, Double>,
    val estimates: List<DeviceEstimate>,
    /** True when the worst GPS accuracy is at least 1/[DepthEstimator.GPS_POOR_ACCURACY_RATIO] of the shortest side. */
    val gpsAccuracyPoor: Boolean,
)

/**
 * Combines three captured points into one estimate per device.
 * No Android dependencies: feed it the aggregated readings.
 *
 * Geometry: the three standing spots are 3D points (local east, north, height offset). The
 * tetrahedron core gives the distance h from their plane and the in-plane foot point; the apex
 * is the foot point plus h along the downward normal of that plane.
 */
class DepthEstimator(private val rssiModel: RssiDistanceModel = RssiDistanceModel()) {

    fun estimate(p1: CapturedPoint, p2: CapturedPoint, p3: CapturedPoint): DepthReport {
        val projection = LocalProjection(p1.fix.position)
        val l1 = LocalPoint(0.0, 0.0)
        val l2 = projection.toLocal(p2.fix.position)
        val l3 = projection.toLocal(p3.fix.position)
        val v1 = Vec3(0.0, 0.0, 0.0)
        val v2 = Vec3(l2.east, l2.north, p2.heightOffsetMeters - p1.heightOffsetMeters)
        val v3 = Vec3(l3.east, l3.north, p3.heightOffsetMeters - p1.heightOffsetMeters)
        val s12 = v1.distanceTo(v2)
        val s13 = v1.distanceTo(v3)
        val s23 = v2.distanceTo(v3)

        val keys = (p1.rssiByDevice.keys + p2.rssiByDevice.keys + p3.rssiByDevice.keys).sorted()
        val estimates = keys.map { key -> estimateDevice(key, p1, p2, p3, projection, v2, v3, s12, s13, s23) }

        val worstAccuracy = maxOf(p1.fix.accuracyMeters, p2.fix.accuracyMeters, p3.fix.accuracyMeters)
        val shortest = min(s12, min(s13, s23))
        return DepthReport(
            points = listOf(l1, l2, l3),
            sides = Triple(s12, s13, s23),
            estimates = estimates,
            gpsAccuracyPoor = worstAccuracy * GPS_POOR_ACCURACY_RATIO >= shortest,
        )
    }

    private fun estimateDevice(
        key: String,
        p1: CapturedPoint, p2: CapturedPoint, p3: CapturedPoint,
        projection: LocalProjection,
        v2: Vec3, v3: Vec3,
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
                val apex = apexOf(v2, v3, s12, s13, g)
                val local = LocalPoint(apex.x, apex.y)
                DeviceEstimate.Estimated(
                    deviceKey = key,
                    depthMeters = -apex.z,
                    planeDistanceMeters = g.height,
                    local = local,
                    position = projection.toGeo(local),
                    slantMeters = Triple(d1, d2, d3),
                )
            }
        }
    }

    /**
     * Apex = foot point on the base plane + h along the downward normal. P1 is the origin.
     * In-plane frame: u along P1->P2, v perpendicular to it inside the plane, towards P3.
     */
    private fun apexOf(v2: Vec3, v3: Vec3, s12: Double, s13: Double, g: TetrahedronGeometry): Vec3 {
        val eu = v2 / s12
        val a3 = v3.dot(eu) // P3 along u
        val perp = v3 - eu * a3
        val b3 = perp.length() // P3 along v, > 0 because the base is not degenerate
        val ev = perp / b3

        // Foot point in plane coordinates from the three in-plane distances.
        val r = g.horizontal
        val fu = (r.toP1 * r.toP1 - r.toP2 * r.toP2 + s12 * s12) / (2 * s12)
        val fv = (r.toP1 * r.toP1 - r.toP3 * r.toP3 + a3 * a3 + b3 * b3 - 2 * a3 * fu) / (2 * b3)
        val foot = eu * fu + ev * fv

        var normal = eu.cross(ev)
        if (normal.z > 0.0) normal = normal * -1.0 // downward
        return foot + normal * g.height
    }

    private data class Vec3(val x: Double, val y: Double, val z: Double) {
        operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
        operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
        operator fun times(k: Double) = Vec3(x * k, y * k, z * k)
        operator fun div(k: Double) = Vec3(x / k, y / k, z / k)
        fun dot(o: Vec3) = x * o.x + y * o.y + z * o.z
        fun cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
        fun length() = sqrt(dot(this))
        fun distanceTo(o: Vec3) = (this - o).length()
    }

    companion object {
        /** GPS is "poor" when worst accuracy times this ratio reaches the shortest triangle side. */
        const val GPS_POOR_ACCURACY_RATIO = 4.0
    }
}
