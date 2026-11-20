package io.github.vincentmichael089.rssidepth.domain

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Least-squares 3D trilateration: finds X that minimises the sum over i of (|X - Pi| - di)^2, with
 * the constraint that X lies at or below the P1 level (z <= 0, i.e. depth >= 0).
 *
 * Levenberg-Marquardt with Marquardt scaling, projected onto z <= 0 after every step, started from
 * several seeds so that the clamped solution is not missed. Used only when the six edges are not
 * consistent (noisy readings); the exact tetrahedron remains the primary path.
 */
internal object TrilaterationFit {
    /**
     * [atSurface] is true when the constrained optimum sits on the z = 0 limit, i.e. no
     * consistent point lies below the P1 level and the depth is only known to be >= 0.
     */
    class Fit(val point: Vec3, val rmsResidualMeters: Double) {
        val atSurface: Boolean get() = point.z > -SURFACE_EPSILON_METERS
    }

    /**
     * The projection sets z to exactly 0.0, so a pinned fit is exact. 1 micrometer only adds slack
     * for a free optimum that converges onto the plane from below; it is far below any physical
     * meaning, so a genuinely shallow device (even 1 cm) is never flagged.
     */
    const val SURFACE_EPSILON_METERS = 1e-6

    private const val MAX_ITERATIONS = 200
    private const val MAX_DAMPING_TRIES = 12

    fun fit(points: List<Vec3>, distances: List<Double>, seeds: List<Vec3>): Fit? {
        var best: Fit? = null
        for (seed in seeds) {
            val candidate = levenbergMarquardt(points, distances, seed) ?: continue
            if (best == null || candidate.rmsResidualMeters < best.rmsResidualMeters) best = candidate
        }
        return best
    }

    /** Seeds below the centroid of the points at a few depths scaled to the measured distances. */
    fun defaultSeeds(points: List<Vec3>, distances: List<Double>): List<Vec3> {
        val cx = points.map { it.x }.average()
        val cy = points.map { it.y }.average()
        val meanD = distances.average()
        return listOf(0.5, 1.0, 2.0).map { Vec3(cx, cy, -max(0.5, meanD * it)) }
    }

    private fun cost(x: Vec3, points: List<Vec3>, d: List<Double>): Double {
        var c = 0.0
        for (i in points.indices) {
            val r = x.distanceTo(points[i]) - d[i]
            c += r * r
        }
        return c
    }

    private fun levenbergMarquardt(points: List<Vec3>, d: List<Double>, seed: Vec3): Fit? {
        var x = Vec3(seed.x, seed.y, min(seed.z, 0.0))
        var current = cost(x, points, d)
        if (!current.isFinite()) return null
        var lambda = 1e-2
        var iteration = 0
        while (iteration < MAX_ITERATIONS) {
            iteration++
            // Normal equations J^T J and J^T r.
            val a = Array(3) { DoubleArray(3) }
            val g = DoubleArray(3)
            for (i in points.indices) {
                val diff = x - points[i]
                val len = diff.length()
                val j = if (len < 1e-9) doubleArrayOf(0.0, 0.0, -1.0) else doubleArrayOf(diff.x / len, diff.y / len, diff.z / len)
                val r = len - d[i]
                for (p in 0..2) {
                    g[p] += j[p] * r
                    for (q in 0..2) a[p][q] += j[p] * j[q]
                }
            }
            var improved = false
            var tries = 0
            while (!improved && tries < MAX_DAMPING_TRIES) {
                tries++
                val damped = Array(3) { p -> DoubleArray(3) { q -> a[p][q] + if (p == q) lambda * (a[p][p] + 1e-9) else 0.0 } }
                val step = solve3(damped, doubleArrayOf(-g[0], -g[1], -g[2]))
                if (step == null) {
                    lambda *= 10.0
                    continue
                }
                val candidate = Vec3(x.x + step[0], x.y + step[1], min(x.z + step[2], 0.0))
                val c2 = cost(candidate, points, d)
                if (c2.isFinite() && c2 < current) {
                    val moved = candidate.distanceTo(x)
                    x = candidate
                    val gain = current - c2
                    current = c2
                    lambda = max(lambda / 3.0, 1e-9)
                    improved = true
                    if (moved < 1e-9 || gain < 1e-14) return Fit(x, sqrt(current / points.size))
                } else {
                    lambda *= 4.0
                }
            }
            if (!improved) break // no step lowers the cost: converged (or stuck at the z = 0 boundary)
        }
        return if (current.isFinite()) Fit(x, sqrt(current / points.size)) else null
    }

    /** Solves the 3x3 system A s = b by Gaussian elimination with partial pivoting; null if singular. */
    private fun solve3(a: Array<DoubleArray>, b: DoubleArray): DoubleArray? {
        val m = Array(3) { i -> doubleArrayOf(a[i][0], a[i][1], a[i][2], b[i]) }
        for (col in 0..2) {
            var pivot = col
            for (r in col + 1..2) if (abs(m[r][col]) > abs(m[pivot][col])) pivot = r
            if (abs(m[pivot][col]) < 1e-14) return null
            val tmp = m[pivot]; m[pivot] = m[col]; m[col] = tmp
            for (r in col + 1..2) {
                val f = m[r][col] / m[col][col]
                for (c in col..3) m[r][c] -= f * m[col][c]
            }
        }
        val s = DoubleArray(3)
        for (i in 2 downTo 0) {
            var v = m[i][3]
            for (c in i + 1..2) v -= m[i][c] * s[c]
            s[i] = v / m[i][i]
        }
        return s
    }
}
