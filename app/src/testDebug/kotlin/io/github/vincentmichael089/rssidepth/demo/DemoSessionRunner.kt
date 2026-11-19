package io.github.vincentmichael089.rssidepth.demo

import io.github.vincentmichael089.rssidepth.domain.LocalPoint
import io.github.vincentmichael089.rssidepth.fakes.FakeCompass
import io.github.vincentmichael089.rssidepth.fakes.FakePairedDevices
import io.github.vincentmichael089.rssidepth.ui.capture.CaptureViewModel
import io.github.vincentmichael089.rssidepth.ui.capture.DeviceOutcome
import io.github.vincentmichael089.rssidepth.ui.capture.UiEvent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent

/** One complete simulated session: the real ViewModel on the demo sensors, in virtual time. */
internal class DemoRun(
    val scenario: DemoScenario,
    /** The result by true device key (looked up through the ViewModel, since ids follow the depth order). */
    val outcomes: Map<String, DeviceOutcome>,
    val vm: CaptureViewModel,
) {
    val gpsPoor: Boolean get() = vm.state.value.result!!.gpsPoor

    fun depth(key: String) = (outcomes.getValue(key) as DeviceOutcome.Located).depthMeters
}

/** Records the three points one after the other (10 s each) and returns the automatic result. */
@OptIn(ExperimentalCoroutinesApi::class)
internal suspend fun TestScope.runDemoSession(
    sigmaDb: Double = 2.0,
    jitter: Double = 0.3,
    seed: Long = 42L,
    gpsSigma: Double = 0.0,
    triangleSide: Double = DemoScenario.DEFAULT_TRIANGLE_SIDE_METERS,
    targetOffset: LocalPoint = LocalPoint(0.0, 0.0),
): DemoRun {
    lateinit var vm: CaptureViewModel
    val scenario = DemoScenario(
        baseProvider = { null },
        currentPoint = { currentPointOf(vm.state.value) },
        sigmaDb = sigmaDb,
        gpsJitterMeters = jitter,
        seed = seed,
        triangleSideMeters = triangleSide,
        gpsSigmaMeters = gpsSigma,
        targetOffset = targetOffset,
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
    val outcomes = vm.state.value.result!!.devices.associateBy { vm.deviceKeyForId(it.id)!! }
    return DemoRun(scenario, outcomes, vm)
}
