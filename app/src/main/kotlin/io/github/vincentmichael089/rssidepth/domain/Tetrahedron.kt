package io.github.vincentmichael089.rssidepth.domain

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/** Why a tetrahedron could not be solved. Nothing is silently corrected. */
sealed interface TetrahedronError {
    /** An edge is NaN, infinite, negative, or a base edge is zero. */
    data class InvalidInput(val reason: String) : TetrahedronError

    /** One base edge is longer than the sum of the other two. */
    data object TriangleInequalityViolated : TetrahedronError

    /** The three base points are (nearly) on one line, so the base has no area. */
    data object DegenerateBase : TetrahedronError

    /** The six edges cannot be realised in 3D (Cayley-Menger determinant is negative). */
    data object InconsistentEdges : TetrahedronError

    /** The slant edge to base point [pointIndex] (1..3) is shorter than the height. */
    data class SlantShorterThanHeight(val pointIndex: Int) : TetrahedronError
}

/** Horizontal distances from the apex's vertical projection to base points P1, P2, P3. */
data class HorizontalDistances(val toP1: Double, val toP2: Double, val toP3: Double)

data class TetrahedronGeometry(
    val volume: Double,
    val baseArea: Double,
    /** Height of the apex above the base plane: 3V / A. */
    val height: Double,
    val horizontal: HorizontalDistances,
)

sealed interface TetrahedronResult {
    data class Success(val geometry: TetrahedronGeometry) : TetrahedronResult
    data class Failure(val error: TetrahedronError) : TetrahedronResult
}

/**
 * Tetrahedron with a triangular base P1 P2 P3 and an apex (the device).
 * Base edges are named after their end points, slant edges after the base point they reach.
 */
object Tetrahedron {
    /** Relative tolerance for floating point noise at exact boundaries (collinear, flat). */
    private const val EPS = 1e-9

    /** Base area below this fraction of longest_edge^2 counts as collinear (about 1 ppm). */
    private const val DEGENERATE_AREA_RATIO = 1e-6

    fun solve(
        p1p2: Double,
        p1p3: Double,
        p2p3: Double,
        slantP1: Double,
        slantP2: Double,
        slantP3: Double,
    ): TetrahedronResult {
        val all = doubleArrayOf(p1p2, p1p3, p2p3, slantP1, slantP2, slantP3)
        if (all.any { it.isNaN() || it.isInfinite() }) {
            return fail(TetrahedronError.InvalidInput("edge is NaN or infinite"))
        }
        if (all.any { it < 0.0 }) {
            return fail(TetrahedronError.InvalidInput("edge is negative"))
        }
        if (p1p2 == 0.0 || p1p3 == 0.0 || p2p3 == 0.0) {
            return fail(TetrahedronError.InvalidInput("base edge is zero"))
        }

        val longest = max(p1p2, max(p1p3, p2p3))
        val tolerance = EPS * longest
        if (p1p2 > p1p3 + p2p3 + tolerance ||
            p1p3 > p1p2 + p2p3 + tolerance ||
            p2p3 > p1p2 + p1p3 + tolerance
        ) {
            return fail(TetrahedronError.TriangleInequalityViolated)
        }

        val area = heronArea(p1p2, p1p3, p2p3)
        // Area of a degenerate triangle is ~0 relative to longest^2.
        if (area <= DEGENERATE_AREA_RATIO * longest * longest) return fail(TetrahedronError.DegenerateBase)

        val v2 = cayleyMengerVolumeSquared(p1p2, p1p3, p2p3, slantP1, slantP2, slantP3)
        val scale = squareSum(all)
        val volumeSquared = when {
            v2 >= 0.0 -> v2
            v2 >= -EPS * scale * scale * scale -> 0.0 // flat apex lying in the base plane
            else -> return fail(TetrahedronError.InconsistentEdges)
        }
        val volume = sqrt(volumeSquared)
        val height = 3.0 * volume / area

        val d1 = horizontalDistance(slantP1, height)
        val d2 = horizontalDistance(slantP2, height)
        val d3 = horizontalDistance(slantP3, height)
        val shorter = when {
            d1 == null -> 1
            d2 == null -> 2
            d3 == null -> 3
            else -> return TetrahedronResult.Success(
                TetrahedronGeometry(volume, area, height, HorizontalDistances(d1, d2, d3)),
            )
        }
        return fail(TetrahedronError.SlantShorterThanHeight(shorter))
    }

    /** Heron's formula. Callers must have checked the triangle inequality. */
    fun heronArea(a: Double, b: Double, c: Double): Double {
        val s = (a + b + c) / 2.0
        return sqrt(max(0.0, s * (s - a) * (s - b) * (s - c)))
    }

    /**
     * Horizontal distance sqrt(slant^2 - height^2), or null when the slant edge is shorter
     * than the height (beyond rounding noise). No abs(): a bad geometry stays visible.
     */
    fun horizontalDistance(slant: Double, height: Double): Double? {
        val diff = slant * slant - height * height
        val tolerance = EPS * max(slant * slant, height * height)
        return when {
            diff >= 0.0 -> sqrt(diff)
            diff >= -tolerance -> 0.0
            else -> null
        }
    }

    /**
     * V^2 from the six edges via the Cayley-Menger determinant (288 V^2 = det).
     * Opposite edge pairs: (slantP1, p2p3), (slantP2, p1p3), (slantP3, p1p2).
     */
    private fun cayleyMengerVolumeSquared(
        p1p2: Double, p1p3: Double, p2p3: Double,
        slantP1: Double, slantP2: Double, slantP3: Double,
    ): Double {
        // Vertices: 0 = apex, 1..3 = P1..P3. Squared distances matrix.
        val sq = Array(4) { DoubleArray(4) }
        fun set(i: Int, j: Int, d: Double) {
            sq[i][j] = d * d
            sq[j][i] = d * d
        }
        set(0, 1, slantP1); set(0, 2, slantP2); set(0, 3, slantP3)
        set(1, 2, p1p2); set(1, 3, p1p3); set(2, 3, p2p3)
        val m = Array(5) { DoubleArray(5) }
        for (i in 1..4) {
            m[0][i] = 1.0
            m[i][0] = 1.0
            for (j in 1..4) m[i][j] = sq[i - 1][j - 1]
        }
        return determinant(m) / 288.0
    }

    /** Determinant by Gaussian elimination with partial pivoting. */
    private fun determinant(matrix: Array<DoubleArray>): Double {
        val n = matrix.size
        val a = Array(n) { matrix[it].copyOf() }
        var det = 1.0
        for (col in 0 until n) {
            var pivot = col
            for (r in col + 1 until n) if (abs(a[r][col]) > abs(a[pivot][col])) pivot = r
            if (a[pivot][col] == 0.0) return 0.0
            if (pivot != col) {
                val tmp = a[pivot]; a[pivot] = a[col]; a[col] = tmp
                det = -det
            }
            det *= a[col][col]
            for (r in col + 1 until n) {
                val f = a[r][col] / a[col][col]
                for (c in col until n) a[r][c] -= f * a[col][c]
            }
        }
        return det
    }

    private fun squareSum(edges: DoubleArray) = edges.sumOf { it * it }

    private fun fail(error: TetrahedronError) = TetrahedronResult.Failure(error)
}
