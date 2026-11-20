package io.github.vincentmichael089.rssidepth.demo

import com.google.common.truth.Truth.assertThat
import io.github.vincentmichael089.rssidepth.domain.LocalPoint
import io.github.vincentmichael089.rssidepth.domain.LocalProjection
import io.github.vincentmichael089.rssidepth.ui.capture.DeviceOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.math.abs

/**
 * Reproducible parameter sweep over the triangle side (not shipped: it lives in the debug unit
 * tests). For each side, 100 fixed seeds go through the real ViewModel on the demo sensors with
 * 2 dB RSSI noise. Run `./gradlew testDebugUnitTest --tests TriangleSizeSweepTest` and read
 * the SWEEP lines in the test output (in the XML report of this class under build/test-results). The
 * results are written up in docs/triangle-size.md.
 *
 * Depth error statistics cover only the estimates with a known depth; surface-limited ones
 * ("Depth uncertain, could be deeper") are counted in their own column.
 *
 * Variants: (A) both noise sources, targets at their fixed positions near P1; (B) both noise
 * sources, targets shifted so their centre is under the triangle's centre; (C) RSSI noise only
 * (perfect GPS), targets as in A.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TriangleSizeSweepTest {
    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private class Row(
        val side: Double,
        val successRate: Double,
        /** Share of located estimates that are surface-limited (depth unknown); not in the depth errors. */
        val surfaceLimitedRate: Double,
        val median: Double,
        val p90: Double,
        val worst: Double,
        val medianHorizontal: Double,
        val meanStated: Double,
        val poorRate: Double,
    ) {
        fun markdown() =
            "| %.0f | %.0f%% | %.0f%% | %.2f | %.2f | %.2f | %.2f | %.2f | %.0f%% |".format(
                side, successRate * 100, surfaceLimitedRate * 100, median, p90, worst, medianHorizontal, meanStated, poorRate * 100,
            )
    }

    private val truth = mapOf("demo-a" to 1.5, "demo-b" to 3.0, "demo-c" to 5.0)
    private val projection = LocalProjection(DemoScenario.DEFAULT_BASE)

    private suspend fun TestScope.measure(side: Double, gpsSigma: Double, centred: Boolean): Row {
        val errors = mutableListOf<Double>()
        val horizontal = mutableListOf<Double>()
        val stated = mutableListOf<Double>()
        var located = 0
        var surfaceLimited = 0
        var poor = 0
        for (seed in 1..SEEDS) {
            val offset = if (centred) {
                // Triangle centroid minus the centroid of the three measured targets (3.33, 4.0).
                LocalPoint(0.331 * side - 10.0 / 3.0, 0.342 * side - 4.0)
            } else {
                LocalPoint(0.0, 0.0)
            }
            val run = runDemoSession(
                seed = seed.toLong(), gpsSigma = gpsSigma, triangleSide = side, targetOffset = offset,
            )
            if (run.gpsPoor) poor++
            for ((key, depth) in truth) {
                val outcome = run.outcomes.getValue(key)
                if (outcome !is DeviceOutcome.Located) continue
                located++
                val target = run.scenario.targets.first { it.key == key }
                horizontal += LocalProjection.haversine(
                    outcome.position, projection.toGeo(LocalPoint(target.east, target.north)),
                )
                // Depth unknown ("could be deeper"): counted separately, not as a 0 m depth error.
                if (outcome.isSurfaceLimited) {
                    surfaceLimited++
                    continue
                }
                errors += abs(outcome.depthMeters - depth)
                stated += outcome.uncertaintyMeters
            }
        }
        val e = errors.sorted()
        return Row(
            side = side,
            successRate = located.toDouble() / (SEEDS * truth.size),
            surfaceLimitedRate = surfaceLimited.toDouble() / located,
            median = e[e.size / 2],
            p90 = e[e.size * 9 / 10],
            worst = e.last(),
            medianHorizontal = horizontal.sorted()[horizontal.size / 2],
            meanStated = stated.average(),
            poorRate = poor.toDouble() / SEEDS,
        )
    }

    private fun table(title: String, rows: List<Row>) {
        println("SWEEP $title")
        println("SWEEP | side (m) | located | surface-limited | median depth err (m) | p90 (m) | worst (m) | median horizontal err (m) | mean stated ± (m) | GPS-poor warning |")
        println("SWEEP |---|---|---|---|---|---|---|---|---|---|")
        rows.forEach { println("SWEEP " + it.markdown()) }
    }

    @Test
    fun sweepTheTriangleSide() = runTest {
        val a = SIDES.map { measure(it, DemoScenario.DEFAULT_GPS_SIGMA_METERS, centred = false) }
        val b = SIDES.map { measure(it, DemoScenario.DEFAULT_GPS_SIGMA_METERS, centred = true) }
        val c = SIDES.map { measure(it, 0.0, centred = false) }
        table("A: GPS error 3 m + RSSI 2 dB, targets near P1 (fixed positions)", a)
        table("B: GPS error 3 m + RSSI 2 dB, targets centred under the triangle", b)
        table("C: RSSI 2 dB only (perfect GPS), targets near P1", c)
        // Sanity only: the table is the product. Every size must still locate nearly everything.
        (a + b + c).forEach { assertThat(it.successRate).isAtLeast(0.9) }
        assertThat(a.map { it.side }).containsExactlyElementsIn(SIDES).inOrder()
    }

    private companion object {
        const val SEEDS = 100
        val SIDES = listOf(6.0, 8.0, 10.0, 12.0, 15.0, 20.0)
    }
}
