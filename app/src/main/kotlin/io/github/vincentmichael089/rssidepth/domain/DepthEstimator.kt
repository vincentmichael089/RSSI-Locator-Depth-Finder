package io.github.vincentmichael089.rssidepth.domain

import kotlin.math.ln
import kotlin.math.min
import kotlin.math.pow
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

    /**
     * The readings are clearly impossible: even the best-fit position leaves a residual far beyond
     * what RSSI noise explains (or the fit did not converge).
     */
    data object Impossible : DeviceFailure
}

/** How a depth was obtained, and how far to trust it. */
sealed interface EstimateQuality {
    /** About one standard deviation of the depth in meters, from RSSI noise (see [DepthEstimator]). */
    val uncertaintyMeters: Double

    /** The six edges were consistent: the exact tetrahedron solution. */
    data class Exact(override val uncertaintyMeters: Double) : EstimateQuality

    /**
     * The edges were not consistent (noise): a least-squares best fit. [uncertaintyMeters] combines
     * the RSSI-noise propagation with the fit's [rmsResidualMeters].
     */
    data class BestFit(override val uncertaintyMeters: Double, val rmsResidualMeters: Double) : EstimateQuality

    /**
     * A best fit whose optimum was pushed against the surface limit (depth >= 0): noise left no
     * consistent point below ground (on flat ground the best fit is then in the base plane). The depth is then only "somewhere from 0 m down" and
     * [DeviceEstimate.Estimated.depthMeters] (0) must not be shown as a measurement; the
     * horizontal position is still the best fit. [uncertaintyMeters] is as for [BestFit].
     */
    data class SurfaceLimited(override val uncertaintyMeters: Double, val rmsResidualMeters: Double) : EstimateQuality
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
        val quality: EstimateQuality,
    ) : DeviceEstimate

    data class Failed(override val deviceKey: String, val failure: DeviceFailure) : DeviceEstimate
}

data class DepthReport(
    /** The three points in the local frame (origin P1). */
    val points: List<LocalPoint>,
    /** Triangle sides P1P2, P1P3, P2P3 in meters, including height differences (3D edges). */
    val sides: Triple<Double, Double, Double>,
    val estimates: List<DeviceEstimate>,
    /** True when the worst GPS accuracy is at least 1/[DepthEstimator.GPS_POOR_ACCURACY_RATIO] (40%) of the shortest side. */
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
class DepthEstimator(
    private val rssiModel: RssiDistanceModel = RssiDistanceModel(),
    /**
     * Assumed standard deviation of one RSSI reading in dB. Deliberately conservative (2 dB): the
     * app uses medians of many samples, which are better, but multipath under rubble is worse.
     */
    private val rssiSigmaDb: Double = DEFAULT_RSSI_SIGMA_DB,
) {
    /** Multiplicative distance change for a shift of one sigma in RSSI: d * f or d / f. */
    private val sigmaFactor = 10.0.pow(rssiSigmaDb / (10.0 * rssiModel.pathLossExponent))

    /** Relative standard deviation of a distance caused by [rssiSigmaDb]. */
    private val relativeSigma = ln(10.0) / (10.0 * rssiModel.pathLossExponent) * rssiSigmaDb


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

        val frame = Frame(v2, v3, s12, s13, s23)
        val d = doubleArrayOf(d1, d2, d3)
        val quality: EstimateQuality
        val apex: Vec3
        when (val result = Tetrahedron.solve(s12, s13, s23, d1, d2, d3)) {
            is TetrahedronResult.Success -> {
                // Consistent edges: the exact result stays the primary path.
                apex = apexOf(v2, v3, s12, s13, result.geometry)
                quality = EstimateQuality.Exact(depthSigma(frame, d))
            }
            is TetrahedronResult.Failure -> {
                if (!result.error.isNoiseLike()) {
                    return DeviceEstimate.Failed(key, DeviceFailure.Geometry(result.error))
                }
                // Nearly consistent edges (noise): explicit least-squares fallback, never abs().
                val fit = TrilaterationFit.fit(frame.points(), d.toList(), TrilaterationFit.defaultSeeds(frame.points(), d.toList()))
                    ?: return DeviceEstimate.Failed(key, DeviceFailure.Impossible)
                val limit = RESIDUAL_LIMIT_SIGMAS * sqrt(d.map { (it * relativeSigma) * (it * relativeSigma) }.average())
                if (!fit.rmsResidualMeters.isFinite() || fit.rmsResidualMeters > limit) {
                    return DeviceEstimate.Failed(key, DeviceFailure.Impossible)
                }
                apex = fit.point
                val sigma = depthSigma(frame, d)
                val uncertainty = sqrt(sigma * sigma + fit.rmsResidualMeters * fit.rmsResidualMeters)
                quality = if (fit.atSurface) {
                    EstimateQuality.SurfaceLimited(uncertainty, fit.rmsResidualMeters)
                } else {
                    EstimateQuality.BestFit(uncertainty, fit.rmsResidualMeters)
                }
            }
        }
        val local = LocalPoint(apex.x, apex.y)
        return DeviceEstimate.Estimated(
            deviceKey = key,
            depthMeters = 0.0 - apex.z, // not -apex.z: that would give -0.0
            planeDistanceMeters = planeDistance(v2, v3, apex),
            local = local,
            position = projection.toGeo(local),
            slantMeters = Triple(d1, d2, d3),
            quality = quality,
        )
    }

    private class Frame(val v2: Vec3, val v3: Vec3, val s12: Double, val s13: Double, val s23: Double) {
        fun points() = listOf(Vec3(0.0, 0.0, 0.0), v2, v3)
    }

    /** Only these tetrahedron errors can come from noise; the others are real geometry problems. */
    private fun TetrahedronError.isNoiseLike() =
        this == TetrahedronError.InconsistentEdges || this is TetrahedronError.SlantShorterThanHeight

    /** Exact apex when the edges are consistent, otherwise the best fit without a residual limit; null if neither. */
    private fun solveApex(f: Frame, d: DoubleArray): Vec3? {
        when (val r = Tetrahedron.solve(f.s12, f.s13, f.s23, d[0], d[1], d[2])) {
            is TetrahedronResult.Success -> return apexOf(f.v2, f.v3, f.s12, f.s13, r.geometry)
            is TetrahedronResult.Failure -> if (!r.error.isNoiseLike()) return null
        }
        val pts = f.points()
        return TrilaterationFit.fit(pts, d.toList(), TrilaterationFit.defaultSeeds(pts, d.toList()))?.point
    }

    /**
     * Standard deviation of the depth caused by RSSI noise, by propagation: each distance is moved
     * by one sigma up and down (d * f, d / f), the whole solve is repeated, and the half-differences
     * of the resulting depths are combined as a root sum of squares. Unlike a Jacobian covariance
     * this stays finite when the device is almost in the base plane.
     */
    private fun depthSigma(f: Frame, d: DoubleArray): Double {
        var sumSquares = 0.0
        for (i in 0..2) {
            val up = d.copyOf().also { it[i] *= sigmaFactor }
            val down = d.copyOf().also { it[i] /= sigmaFactor }
            val zUp = solveApex(f, up)?.z
            val zDown = solveApex(f, down)?.z
            if (zUp != null && zDown != null) {
                val half = (zUp - zDown) / 2.0
                sumSquares += half * half
            }
        }
        return sqrt(sumSquares)
    }

    /** Distance of [x] from the plane through P1 (origin), P2 and P3. */
    private fun planeDistance(v2: Vec3, v3: Vec3, x: Vec3): Double {
        val n = v2.cross(v3)
        val len = n.length()
        return if (len < 1e-12) 0.0 else kotlin.math.abs(x.dot(n)) / len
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

    companion object {
        /** GPS is "poor" when worst accuracy times this ratio reaches the shortest triangle side. */
        const val GPS_POOR_ACCURACY_RATIO = 2.5

        const val DEFAULT_RSSI_SIGMA_DB = 2.0

        /**
         * A best fit is rejected when its RMS residual exceeds this many standard deviations of the
         * assumed RSSI noise (expressed in meters): then the readings are clearly impossible.
         */
        const val RESIDUAL_LIMIT_SIGMAS = 3.0
    }
}
