package io.github.vincentmichael089.rssidepth.demo

import io.github.vincentmichael089.rssidepth.platform.BluetoothScanner
import io.github.vincentmichael089.rssidepth.platform.LocationSource
import io.github.vincentmichael089.rssidepth.ui.capture.UiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Seam for the debug-only demo mode. Main code only knows this interface; the simulated sources
 * live in the debug source set and [DemoHookFactory] returns [NoDemoHook] in release builds, so a
 * release APK contains no simulation code. Swapping happens behind the platform interfaces, the
 * ViewModel has no demo branches.
 */
interface DemoHook {
    /** True only in debug builds: whether the demo toggle may be shown. */
    val available: Boolean

    /** True while simulated data replaces the real sensors. */
    val active: StateFlow<Boolean>

    fun setActive(on: Boolean)

    /** The scanner the ViewModel should use: [real] itself in release builds. */
    fun scanner(real: BluetoothScanner): BluetoothScanner

    /** The location source the ViewModel should use: [real] itself in release builds. */
    fun location(real: LocationSource): LocationSource

    /** Lets the demo follow which point is being recorded (read only). */
    fun attach(state: StateFlow<UiState>)
}

/** Release behaviour: nothing is simulated and nothing can be switched on. */
object NoDemoHook : DemoHook {
    override val available = false
    override val active: StateFlow<Boolean> = MutableStateFlow(false)
    override fun setActive(on: Boolean) = Unit
    override fun scanner(real: BluetoothScanner) = real
    override fun location(real: LocationSource) = real
    override fun attach(state: StateFlow<UiState>) = Unit
}
