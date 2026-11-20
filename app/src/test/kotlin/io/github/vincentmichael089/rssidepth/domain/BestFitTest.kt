package io.github.vincentmichael089.rssidepth.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.util.Random
import kotlin.math.abs
import kotlin.math.sqrt

class BestFitTest {
    private val model = RssiDistanceModel(-59.0, 2.0)
    private val projection = LocalProjection(GeoPoint(-6.2, 106.8))
    private val spots = listOf(LocalPoint(0.0, 0.0), LocalPoint(8.2, 0.4), LocalPoint(-0.3, 7.7))

    private fun captured(index: Int, rssi: Double) = CapturedPoint(
        AggregatedFix(projection.toGeo(spots[index]), 3.0, 10),
        mapOf("d" to rssi),
        heightOffsetMeters = heights[index],
    )

    /** Standing heights relative to P1; flat unless a test sets them. */
    private var heights = listOf(0.0, 0.0, 0.0)

    private fun distance(index: Int, x: Double, y: Double, depth: Double): Double {
        val dx = spots[index].east - x
        val dy = spots[index].north - y
        val dz = depth + heights[index] // the device is `depth` below P1, the spot is `heights` above it
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    private fun estimate(rssi: List<Double>): DeviceEstimate =
        DepthEstimator(model).estimate(captured(0, rssi[0]), captured(1, rssi[1]), captured(2, rssi[2])).estimates.single()

    private fun noiseFree(x: Double, y: Double, depth: Double) =
        List(3) { model.rssiAt(distance(it, x, y, depth))!! }

    @Test
    fun consistentReadingsStayOnTheExactPath() {
        val e = estimate(noiseFree(3.0, 2.5, 3.0)) as DeviceEstimate.Estimated
        assertThat(e.quality).isInstanceOf(EstimateQuality.Exact::class.java)
        assertThat(e.depthMeters).isWithin(0.01).of(3.0)
        assertThat(e.local.east).isWithin(0.01).of(3.0)
        assertThat(e.local.north).isWithin(0.01).of(2.5)
        assertThat(e.quality.uncertaintyMeters).isGreaterThan(0.0)
    }

    @Test
    fun theFitRecoversTheTruthFromConsistentDistances() {
        val pts = listOf(Vec3(0.0, 0.0, 0.0), Vec3(8.2, 0.4, 0.0), Vec3(-0.3, 7.7, 0.0))
        val truth = Vec3(3.0, 2.5, -4.0)
        val d = pts.map { it.distanceTo(truth) }
        val fit = TrilaterationFit.fit(pts, d, TrilaterationFit.defaultSeeds(pts, d))!!
        assertThat(fit.point.distanceTo(truth)).isLessThan(1e-4)
        assertThat(fit.rmsResidualMeters).isLessThan(1e-6)
    }

    @Test
    fun theFitNeverGoesAboveTheP1Level() {
        val pts = listOf(Vec3(0.0, 0.0, 0.0), Vec3(8.0, 0.0, 0.0), Vec3(0.0, 8.0, 0.0))
        val d = listOf(2.0, 7.0, 7.0)
        val fit = TrilaterationFit.fit(pts, d, TrilaterationFit.defaultSeeds(pts, d))!!
        assertThat(fit.point.z).isAtMost(0.0)
    }

    @Test
    fun aFitPinnedAtTheSurfaceLimitIsFlagged() {
        // Distances too short for any point below the plane: the best fit lies in the plane (z = 0).
        val pts = listOf(Vec3(0.0, 0.0, 0.0), Vec3(8.0, 0.0, 0.0), Vec3(0.0, 8.0, 0.0))
        val d = listOf(1.0, 1.0, 1.0)
        val fit = TrilaterationFit.fit(pts, d, TrilaterationFit.defaultSeeds(pts, d))!!
        assertThat(fit.point.z).isEqualTo(0.0)
        assertThat(fit.atSurface).isTrue()
    }

    @Test
    fun aFitBelowGroundIsNotSurfaceLimitedEvenWhenShallow() {
        val pts = listOf(Vec3(0.0, 0.0, 0.0), Vec3(8.2, 0.4, 0.0), Vec3(-0.3, 7.7, 0.0))
        val truth = Vec3(3.0, 2.5, -0.01) // only 1 cm deep
        val d = pts.map { it.distanceTo(truth) }
        val fit = TrilaterationFit.fit(pts, d, TrilaterationFit.defaultSeeds(pts, d))!!
        assertThat(fit.atSurface).isFalse()
    }

    @Test
    fun noisyShallowFlatReadingsAreSurfaceLimited() {
        // On flat ground inconsistent edges put the optimum in the base plane: depth is unknown, not 0 m.
        var found: DeviceEstimate.Estimated? = null
        val rng = Random(7)
        for (i in 0 until 500) {
            val e = estimate(noiseFree(3.0, 2.5, 1.0).map { it + rng.nextGaussian() * 2.0 })
            if (e is DeviceEstimate.Estimated && e.quality is EstimateQuality.SurfaceLimited) { found = e; break }
        }
        val s = found!!
        val q = s.quality as EstimateQuality.SurfaceLimited
        assertThat(s.depthMeters).isEqualTo(0.0)
        assertThat(q.rmsResidualMeters).isGreaterThan(0.0)
        assertThat(q.uncertaintyMeters).isAtLeast(q.rmsResidualMeters)
    }

    @Test
    fun nearlyConsistentReadingsBelowGroundGiveAnExplicitBestFit() {
        // On sloped ground (height offsets) a noisy case can have its best fit below ground: BestFit.
        heights = listOf(0.0, 2.0, -1.5)
        var found: DeviceEstimate.Estimated? = null
        val rng = Random(7)
        for (i in 0 until 500) {
            val e = estimate(noiseFree(3.0, 2.5, 1.0).map { it + rng.nextGaussian() * 2.0 })
            if (e is DeviceEstimate.Estimated && e.quality is EstimateQuality.BestFit) { found = e; break }
        }
        val best = found!!
        val q = best.quality as EstimateQuality.BestFit
        assertThat(q.rmsResidualMeters).isGreaterThan(0.0)
        assertThat(q.uncertaintyMeters).isAtLeast(q.rmsResidualMeters)
        assertThat(best.depthMeters).isGreaterThan(0.0)
    }

    @Test
    fun exactResultsAreNeverSurfaceLimited() {
        val e = estimate(noiseFree(3.0, 2.5, 0.2)) as DeviceEstimate.Estimated
        assertThat(e.quality).isInstanceOf(EstimateQuality.Exact::class.java)
    }

    @Test
    fun noisySyntheticCasesMostlySucceedOverManySeeds() {
        val runs = 200
        val sigmaDb = 2.0
        var success = 0
        var bestFit = 0
        val errors = mutableListOf<Double>()
        val relativeToUncertainty = mutableListOf<Double>()
        for (seed in 1..runs) {
            val rng = Random(seed.toLong())
            val x = -3.0 + rng.nextDouble() * 13.0
            val y = -3.0 + rng.nextDouble() * 13.0
            val depth = 1.0 + rng.nextDouble() * 5.0
            val rssi = noiseFree(x, y, depth).map { it + rng.nextGaussian() * sigmaDb }
            val e = estimate(rssi)
            if (e is DeviceEstimate.Estimated) {
                success++
                if (e.quality is EstimateQuality.BestFit) bestFit++
                val err = abs(e.depthMeters - depth)
                errors += err
                relativeToUncertainty += err / maxOf(e.quality.uncertaintyMeters, 1e-9)
            }
        }
        errors.sort()
        val rate = success.toDouble() / runs
        val median = errors[errors.size / 2]
        val p90 = errors[(errors.size * 9) / 10]
        val within2 = relativeToUncertainty.count { it <= 2.0 }.toDouble() / relativeToUncertainty.size
        println("STATS noisy sigma=2dB runs=$runs success=${"%.3f".format(rate)} bestFit=$bestFit median=${"%.2f".format(median)} p90=${"%.2f".format(p90)} within2sigma=${"%.2f".format(within2)}")
        assertThat(rate).isAtLeast(SUCCESS_RATE_BOUND)
        assertThat(median).isLessThan(MEDIAN_ERROR_BOUND)
        assertThat(p90).isLessThan(P90_ERROR_BOUND)
    }

    @Test
    fun withoutTheFallbackTheSameCasesWouldFailOften() {
        // Documents why the fallback exists: the exact tetrahedron alone rejects many noisy cases.
        var exactFailures = 0
        for (seed in 1..200) {
            val rng = Random(seed.toLong())
            val x = -3.0 + rng.nextDouble() * 13.0
            val y = -3.0 + rng.nextDouble() * 13.0
            val depth = 1.0 + rng.nextDouble() * 5.0
            val rssi = noiseFree(x, y, depth).map { it + rng.nextGaussian() * 2.0 }
            val d = rssi.map { model.distanceMeters(it)!! }
            val r = Tetrahedron.solve(
                Math.hypot(8.2, 0.4), Math.hypot(0.3, 7.7), Math.hypot(8.5, 7.3), d[0], d[1], d[2],
            )
            if (r is TetrahedronResult.Failure) exactFailures++
        }
        println("STATS exact-only failures out of 200 = $exactFailures")
        assertThat(exactFailures).isGreaterThan(10)
    }

    @Test
    fun trulyImpossibleReadingsStillFail() {
        // Same strong signal (about 0.35 m) at three points 8 m apart.
        assertThat((estimate(listOf(-40.0, -40.0, -40.0)) as DeviceEstimate.Failed).failure)
            .isEqualTo(DeviceFailure.Impossible)
        // One reading says "very close", the others about 3.5 m: the two far spheres are 11 m apart
        // and cannot both touch a point 0.35 m from P1, however the noise falls.
        assertThat((estimate(listOf(-40.0, -70.0, -70.0)) as DeviceEstimate.Failed).failure)
            .isEqualTo(DeviceFailure.Impossible)
    }

    @Test
    fun realGeometryProblemsAreNotHiddenByTheFallback() {
        val line = listOf(LocalPoint(0.0, 0.0), LocalPoint(5.0, 0.0), LocalPoint(10.0, 0.0))
        val pts = line.map { CapturedPoint(AggregatedFix(projection.toGeo(it), 1.0, 5), mapOf("d" to -70.0)) }
        val e = DepthEstimator(model).estimate(pts[0], pts[1], pts[2]).estimates.single() as DeviceEstimate.Failed
        assertThat(e.failure).isEqualTo(DeviceFailure.Geometry(TetrahedronError.DegenerateBase))
    }

    private companion object {
        /**
         * Measured over 200 seeds with 2 dB noise on single readings (no median over samples):
         * success 100% (39% of them via the best fit; the exact tetrahedron alone fails 78 of 200),
         * median depth error 1.87 m, 90th percentile 4.45 m, 88% within twice the stated uncertainty.
         * The bounds leave margin above those values.
         */
        const val SUCCESS_RATE_BOUND = 0.95
        const val MEDIAN_ERROR_BOUND = 2.5
        const val P90_ERROR_BOUND = 5.5
    }
}
