package io.github.vincentmichael089.rssidepth.demo

import com.google.common.truth.Truth.assertThat
import io.github.vincentmichael089.rssidepth.BuildConfig
import org.junit.Test

/**
 * Runs in the debug AND the release unit-test variant (./gradlew test does both): the simulation
 * classes must exist in debug and must be absent from release builds.
 */
class DemoIsDebugOnlyTest {
    private val simulationClasses = listOf(
        "DemoScenario", "DemoBluetoothScanner", "DemoLocationSource",
        "SwitchingBluetoothScanner", "SwitchingLocationSource", "DebugDemoHook",
    )

    private fun exists(name: String) =
        runCatching { Class.forName("io.github.vincentmichael089.rssidepth.demo.$name") }.isSuccess

    @Test
    fun simulationClassesExistInDebugOnly() {
        simulationClasses.forEach { assertThat(exists(it)).isEqualTo(BuildConfig.DEBUG) }
    }

    @Test
    fun demoIsOnlyAvailableInDebug() {
        assertThat(DemoHookFactory.create().available).isEqualTo(BuildConfig.DEBUG)
    }

    @Test
    fun theNoOpHookNeverSwitchesAnythingOn() {
        NoDemoHook.setActive(true)
        assertThat(NoDemoHook.active.value).isFalse()
        assertThat(NoDemoHook.available).isFalse()
    }
}
