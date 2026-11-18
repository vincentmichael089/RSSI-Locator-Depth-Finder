package io.github.vincentmichael089.rssidepth.platform

import app.cash.turbine.test
import io.github.vincentmichael089.rssidepth.domain.GeoPoint
import io.github.vincentmichael089.rssidepth.fakes.FakeBluetoothScanner
import io.github.vincentmichael089.rssidepth.fakes.FakeLocationSource
import io.github.vincentmichael089.rssidepth.fakes.FakePairedDevices
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test

class PlatformTest {
    @Test
    fun toGpsFixUsesReportedAccuracy() {
        val fix = toGpsFix(-6.2, 106.8, hasAccuracy = true, accuracy = 4.5f)!!
        assertThat(fix.accuracyMeters).isEqualTo(4.5)
        assertThat(fix.position).isEqualTo(GeoPoint(-6.2, 106.8))
    }

    @Test
    fun toGpsFixAssumesPessimisticAccuracyWhenMissing() {
        assertThat(toGpsFix(1.0, 2.0, hasAccuracy = false, accuracy = 0f)!!.accuracyMeters)
            .isEqualTo(UNKNOWN_ACCURACY_M)
    }

    @Test
    fun toGpsFixRejectsInvalidCoordinates() {
        assertThat(toGpsFix(Double.NaN, 0.0, true, 1f)).isNull()
        assertThat(toGpsFix(95.0, 0.0, true, 1f)).isNull()
        assertThat(toGpsFix(0.0, 200.0, true, 1f)).isNull()
    }

    @Test
    fun azimuthIsWrappedIntoZeroTo360() {
        assertThat(azimuthToDegrees(0f)).isWithin(1e-4f).of(0f)
        assertThat(azimuthToDegrees(-Math.PI.toFloat() / 2)).isWithin(1e-3f).of(270f)
        assertThat(azimuthToDegrees(Math.PI.toFloat())).isWithin(1e-3f).of(180f)
    }

    @Test
    fun scannedDeviceToStringDoesNotLeakTheAddress() {
        assertThat(ScannedDevice("AA:BB:CC:DD:EE:FF", -60, false).toString()).doesNotContain("AA:BB")
    }

    @Test
    fun fakeScannerEmitsPushedDevicesAndReportsActiveScan() = runTest {
        val scanner = FakeBluetoothScanner()
        scanner.scan().test {
            scanner.devices.emit(ScannedDevice("a", -60, true))
            assertThat(awaitItem().rssi).isEqualTo(-60)
            assertThat(scanner.activeScans).isEqualTo(1)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun fakeLocationSourcePropagatesFailure() = runTest {
        val source = FakeLocationSource()
        source.failure = SourceUnavailable.Disabled("GPS")
        source.fixes().test {
            assertThat(awaitError()).isInstanceOf(SourceUnavailable.Disabled::class.java)
        }
    }

    @Test
    fun fakePairedDevicesReturnsKeysOnlyAfterOptIn() {
        val paired = FakePairedDevices(setOf("k"))
        assertThat(paired.bondedKeys()).isEmpty()
        paired.setOptIn(true)
        assertThat(paired.bondedKeys()).containsExactly("k")
    }
}
