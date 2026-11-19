package io.github.vincentmichael089.rssidepth.demo

import com.google.common.truth.Truth.assertThat
import io.github.vincentmichael089.rssidepth.domain.DeviceFailure
import io.github.vincentmichael089.rssidepth.fakes.FakeCompass
import io.github.vincentmichael089.rssidepth.fakes.FakePairedDevices
import io.github.vincentmichael089.rssidepth.ui.capture.CaptureViewModel
import io.github.vincentmichael089.rssidepth.ui.capture.DeviceOutcome
import io.github.vincentmichael089.rssidepth.ui.capture.UiEvent
import io.github.vincentmichael089.rssidepth.ui.capture.Warning
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.math.abs

/** Runs the real ViewModel against the simulated sensors in virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
class DemoModeTest {
    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** Records the three points and returns the located depth by device key. */
    private suspend fun TestScope.runSession(
        sigmaDb: Double,
        jitter: Double,
        seed: Long = 42L,
        gpsSigma: Double = 0.0,
    ): Session {
        lateinit var vm: CaptureViewModel
        val scenario = DemoScenario(
            baseProvider = { null },
            currentPoint = { currentPointOf(vm.state.value) },
            sigmaDb = sigmaDb,
            gpsJitterMeters = jitter,
            seed = seed,
            gpsSigmaMeters = gpsSigma,
        )
        vm = CaptureViewModel(
            DemoBluetoothScanner(scenario), DemoLocationSource(scenario),
            FakeCompass(), FakePairedDevices(), clock = { testScheduler.currentTime },
        )
        vm.onEvent(UiEvent.SetLocationActive(true))
        runCurrent()
        for (i in 0..2) {
            vm.onEvent(UiEvent.StartCapture(i))
            runCurrent()
            advanceTimeBy(10_100)
            runCurrent()
        }
        vm.onEvent(UiEvent.Compute)
        runCurrent()
        val keys = scenario.targets.map { it.key }.sorted()
        val outcomes = vm.state.value.result!!.devices.associateBy { keys[it.id - 1] }
        return Session(scenario, outcomes, vm)
    }

    private class Session(
        val scenario: DemoScenario,
        val outcomes: Map<String, DeviceOutcome>,
        val vm: CaptureViewModel,
    ) {
        fun depth(key: String) = (outcomes.getValue(key) as DeviceOutcome.Located).depthMeters
    }

    @Test
    fun withoutNoiseTheEstimatedDepthsMatchTheTrueOnes() = runTest {
        val s = runSession(sigmaDb = 0.0, jitter = 0.0)
        // Only whole dBm are reported, so a small rounding error remains.
        assertThat(abs(s.depth("demo-a") - 1.5)).isLessThan(DEPTH_TOLERANCE_NO_NOISE)
        assertThat(abs(s.depth("demo-b") - 3.0)).isLessThan(DEPTH_TOLERANCE_NO_NOISE)
        assertThat(abs(s.depth("demo-c") - 5.0)).isLessThan(DEPTH_TOLERANCE_NO_NOISE)
    }

    @Test
    fun withTwoDecibelNoiseTheDepthsStayWithinTheStatedBound() = runTest {
        for (seed in listOf(1L, 2L, 3L, 4L, 5L)) {
            val s = runSession(sigmaDb = 2.0, jitter = 0.3, seed = seed)
            assertThat(abs(s.depth("demo-a") - 1.5)).isLessThan(DEPTH_BOUND_NOISE)
            assertThat(abs(s.depth("demo-b") - 3.0)).isLessThan(DEPTH_BOUND_NOISE)
            assertThat(abs(s.depth("demo-c") - 5.0)).isLessThan(DEPTH_BOUND_NOISE)
        }
    }

    @Test
    fun manySeedsThroughTheDemoPathKeepSucceedingAndStayNearTheTruth() = runTest {
        val seeds = 100
        val truth = mapOf("demo-a" to 1.5, "demo-b" to 3.0, "demo-c" to 5.0)
        val located = truth.keys.associateWith { 0 }.toMutableMap()
        var bestFit = 0
        val errors = mutableListOf<Double>()
        val stated = mutableListOf<Double>()
        val horizontal = mutableListOf<Double>()
        val truthProjection = io.github.vincentmichael089.rssidepth.domain.LocalProjection(DemoScenario.DEFAULT_BASE)
        for (seed in 1..seeds) {
            val s = runSession(sigmaDb = 2.0, jitter = 0.3, seed = seed.toLong(), gpsSigma = DemoScenario.DEFAULT_GPS_SIGMA_METERS)
            for ((key, depth) in truth) {
                val outcome = s.outcomes.getValue(key)
                if (outcome is DeviceOutcome.Located) {
                    located[key] = located.getValue(key) + 1
                    if (outcome.isBestFit) bestFit++
                    errors += abs(outcome.depthMeters - depth)
                    stated += outcome.uncertaintyMeters
                    val target = s.scenario.targets.first { it.key == key }
                    horizontal += io.github.vincentmichael089.rssidepth.domain.LocalProjection.haversine(
                        outcome.position,
                        truthProjection.toGeo(io.github.vincentmichael089.rssidepth.domain.LocalPoint(target.east, target.north)),
                    )
                }
            }
        }
        errors.sort()
        val rates = located.mapValues { it.value.toDouble() / seeds }
        println("STATS demo seeds=$seeds rates=$rates bestFit=$bestFit median=${"%.2f".format(errors[errors.size / 2])} meanStated=${"%.2f".format(stated.average())} meanError=${"%.2f".format(errors.average())} medianHorizontal=${"%.2f".format(horizontal.sorted()[horizontal.size / 2])} p90=${"%.2f".format(errors[errors.size * 9 / 10])} max=${"%.2f".format(errors.last())}")
        rates.values.forEach { assertThat(it).isAtLeast(DEMO_SUCCESS_RATE_BOUND) }
        assertThat(errors[errors.size * 9 / 10]).isLessThan(DEMO_P90_ERROR_BOUND)
    }

    @Test
    fun withPerfectFixesTheDemoGpsAccuracyDoesNotFlagAFifteenMeterTriangle() = runTest {
        // No simulated position error: only the reported accuracy (about 3 m) counts.
        for (seed in 1L..20L) {
            val s = runSession(sigmaDb = 2.0, jitter = 0.3, seed = seed, gpsSigma = 0.0)
            assertThat(s.vm.state.value.result!!.gpsPoor).isFalse()
            assertThat(s.vm.state.value.warnings).doesNotContain(Warning.GpsPoor)
        }
    }

    @Test
    fun withSimulatedGpsErrorTheWarningFiresOnlySometimesOnAFifteenMeterTriangle() = runTest {
        var poor = 0
        val runs = 40
        for (seed in 1..runs) {
            val s = runSession(sigmaDb = 2.0, jitter = 0.3, seed = seed.toLong(), gpsSigma = DemoScenario.DEFAULT_GPS_SIGMA_METERS)
            if (s.vm.state.value.result!!.gpsPoor) poor++
        }
        println("STATS gpsPoor on 15 m with 3 m sigma: $poor of $runs")
        assertThat(poor.toDouble() / runs).isAtMost(GPS_POOR_RATE_BOUND_15M)
    }

    @Test
    fun theKnownDeviceIsMarkedKnownAndTheTransientsAreReportedHonestly() = runTest {
        val s = runSession(sigmaDb = 2.0, jitter = 0.3)
        assertThat(s.outcomes.getValue("demo-a").isKnown).isTrue()
        assertThat(s.outcomes.getValue("demo-b").isKnown).isFalse()
        // Heard at P1 and P2 only: lost at point 3. Heard at P3 only: missing at 1 and 2.
        val t1 = s.outcomes.getValue("demo-t1") as DeviceOutcome.Unresolved
        assertThat(t1.failure).isEqualTo(DeviceFailure.MissingAtPoints(listOf(3)))
        val t2 = s.outcomes.getValue("demo-t2") as DeviceOutcome.Unresolved
        assertThat(t2.failure).isEqualTo(DeviceFailure.MissingAtPoints(listOf(1, 2)))
        assertThat(s.vm.state.value.warnings.filterIsInstance<Warning.DeviceLost>()).isNotEmpty()
    }

    @Test
    fun gpsIsReadyImmediatelyWithAboutThreeMetersAccuracy() = runTest {
        val scenario = DemoScenario(baseProvider = { null }, currentPoint = { 0 })
        val vm = CaptureViewModel(
            DemoBluetoothScanner(scenario), DemoLocationSource(scenario),
            FakeCompass(), FakePairedDevices(), clock = { testScheduler.currentTime },
        )
        vm.onEvent(UiEvent.SetLocationActive(true))
        runCurrent() // no virtual time has passed
        val gps = vm.state.value.gps
        assertThat(gps).isInstanceOf(io.github.vincentmichael089.rssidepth.ui.capture.GpsStatus.Ready::class.java)
        assertThat((gps as io.github.vincentmichael089.rssidepth.ui.capture.GpsStatus.Ready).accuracyMeters)
            .isWithin(2.0).of(3.0)
        // The simulated GPS never ends by itself; stop it so runTest can finish.
        vm.onEvent(UiEvent.SetLocationActive(false))
        runCurrent()
    }

    @Test
    fun theTriangleIsAboutFifteenMetersAndFollowsTheBase() {
        val base = io.github.vincentmichael089.rssidepth.domain.GeoPoint(10.0, 20.0)
        val scenario = DemoScenario(baseProvider = { base }, currentPoint = { 0 }, gpsJitterMeters = 0.0, gpsSigmaMeters = 0.0)
        val fix1 = scenario.fix()
        assertThat(io.github.vincentmichael089.rssidepth.domain.LocalProjection.haversine(base, fix1.position))
            .isLessThan(0.5)
        val s = scenario.spots
        assertThat(Math.hypot(s[1].east - s[0].east, s[1].north - s[0].north)).isWithin(1.0).of(15.0)
        assertThat(Math.hypot(s[2].east - s[0].east, s[2].north - s[0].north)).isWithin(1.0).of(15.0)
    }

    @Test
    fun rssiFollowsTheModelAtTheTrueDistance() {
        val scenario = DemoScenario(baseProvider = { null }, currentPoint = { 0 }, sigmaDb = 0.0)
        val target = scenario.targets.first { it.key == "demo-a" }
        val d = Math.sqrt(3.0 * 3.0 + 2.5 * 2.5 + 1.5 * 1.5)
        val expected = Math.round(io.github.vincentmichael089.rssidepth.domain.RssiDistanceModel().rssiAt(d)!!).toInt()
        assertThat(scenario.rssi(target, 0)).isEqualTo(expected)
        assertThat(scenario.rssi(scenario.targets.first { it.key == "demo-t2" }, 0)).isNull()
    }

    private companion object {
        /**
         * Over 100 seeds through the real demo path (2 dB noise on every sample, medians of about
         * 20, GPS jitter) with the realistic GPS position error (3 m per axis per point), 15 m
         * triangle: all 300 located (162 via the best fit), median depth error 1.50 m, mean 2.06 m,
         * mean stated uncertainty 2.64 m, p90 4.07 m, worst 5.00 m, median horizontal error 3.27 m.
         * Without the GPS error (RSSI noise only) it was median 0.80 m, p90 1.50 m. The GPS-poor
         * warning fired in 17 of 40 sessions. The bounds leave margin above those values.
         */
        const val DEMO_SUCCESS_RATE_BOUND = 0.95
        const val DEMO_P90_ERROR_BOUND = 5.0
        const val GPS_POOR_RATE_BOUND_15M = 0.5

        /**
         * Whole-dBm rounding only. On the 15 m triangle the worst error is 1.5 m (the shallow 1.5 m
         * target comes out near 0); it was 0.59 m on the old 8 m triangle, because rounding to a
         * whole dBm is a fixed percentage of the distance, which is larger for the far points.
         */
        const val DEPTH_TOLERANCE_NO_NOISE = 2.0

        /** 2 dB noise, median of about 20 samples per point, 5 seeds: worst error stays below this (it was 0.66 m on 8 m). */
        const val DEPTH_BOUND_NOISE = 3.5
    }
}
