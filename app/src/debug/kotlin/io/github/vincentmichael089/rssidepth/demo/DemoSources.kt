package io.github.vincentmichael089.rssidepth.demo

import io.github.vincentmichael089.rssidepth.domain.GeoPoint
import io.github.vincentmichael089.rssidepth.domain.GpsFix
import io.github.vincentmichael089.rssidepth.platform.BluetoothScanner
import io.github.vincentmichael089.rssidepth.platform.LocationSource
import io.github.vincentmichael089.rssidepth.platform.ScannedDevice
import io.github.vincentmichael089.rssidepth.ui.capture.PrimaryAction
import io.github.vincentmichael089.rssidepth.ui.capture.UiState
import io.github.vincentmichael089.rssidepth.ui.capture.primaryAction
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach

/** Several simulated samples per second for every device that is audible at the current point. */
class DemoBluetoothScanner(
    private val scenario: DemoScenario,
    private val intervalMs: Long = 250L,
) : BluetoothScanner {
    override fun scan(): Flow<ScannedDevice> = flow {
        while (true) {
            val point = scenario.point()
            for (target in scenario.targets) {
                val rssi = scenario.rssi(target, point) ?: continue
                emit(ScannedDevice(target.key, rssi, target.isKnown))
            }
            delay(intervalMs)
        }
    }
}

/** Fixes at the spot being recorded, ready immediately (first fix before the first delay). */
class DemoLocationSource(
    private val scenario: DemoScenario,
    private val intervalMs: Long = 500L,
) : LocationSource {
    override fun fixes(): Flow<GpsFix> = flow {
        while (true) {
            emit(scenario.fix())
            delay(intervalMs)
        }
    }

    override fun satellites(): Flow<Int> = flow { emit(DEMO_SATELLITES) }

    private companion object {
        const val DEMO_SATELLITES = 12
    }
}

/** Real scanner while demo is off, simulated one while on; switching mid-flow is allowed. */
@OptIn(ExperimentalCoroutinesApi::class)
class SwitchingBluetoothScanner(
    private val real: BluetoothScanner,
    private val demo: BluetoothScanner,
    private val active: StateFlow<Boolean>,
) : BluetoothScanner {
    override fun scan(): Flow<ScannedDevice> = active.flatMapLatest { if (it) demo.scan() else real.scan() }
}

/** Same for location. Remembers the last real fix, which becomes the base of the demo triangle. */
@OptIn(ExperimentalCoroutinesApi::class)
class SwitchingLocationSource(
    private val real: LocationSource,
    private val demo: LocationSource,
    private val active: StateFlow<Boolean>,
    private val onRealFix: (GpsFix) -> Unit,
) : LocationSource {
    override fun fixes(): Flow<GpsFix> =
        active.flatMapLatest { if (it) demo.fixes() else real.fixes().onEach(onRealFix) }

    override fun satellites(): Flow<Int> =
        active.flatMapLatest { if (it) demo.satellites() else real.satellites() }
}

/** Debug-build implementation of the demo seam. */
class DebugDemoHook : DemoHook {
    override val available = true
    private val _active = MutableStateFlow(false)
    override val active: StateFlow<Boolean> = _active

    @Volatile private var state: StateFlow<UiState>? = null
    @Volatile private var lastRealFix: GeoPoint? = null

    private val scenario = DemoScenario(
        baseProvider = { lastRealFix },
        currentPoint = { state?.value?.let(::currentPointOf) ?: 0 },
    )

    override fun setActive(on: Boolean) {
        _active.value = on
    }

    override fun scanner(real: BluetoothScanner): BluetoothScanner =
        SwitchingBluetoothScanner(real, DemoBluetoothScanner(scenario), active)

    override fun location(real: LocationSource): LocationSource =
        SwitchingLocationSource(real, DemoLocationSource(scenario), active) { lastRealFix = it.position }

    override fun attach(state: StateFlow<UiState>) {
        this.state = state
    }

}

/** The point being recorded, or the next one to record; the last point once the result exists. */
fun currentPointOf(state: UiState): Int = when (val a = primaryAction(state)) {
    is PrimaryAction.Record -> a.pointIndex
    is PrimaryAction.Recording -> a.pointIndex
    is PrimaryAction.WaitingForGps -> a.pointIndex
    PrimaryAction.ShowResult, PrimaryAction.Done -> 2
}
