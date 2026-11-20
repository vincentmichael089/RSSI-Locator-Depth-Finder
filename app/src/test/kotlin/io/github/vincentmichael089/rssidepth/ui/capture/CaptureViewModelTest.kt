package io.github.vincentmichael089.rssidepth.ui.capture

import app.cash.turbine.test
import io.github.vincentmichael089.rssidepth.domain.DeviceFailure
import io.github.vincentmichael089.rssidepth.domain.GeoPoint
import io.github.vincentmichael089.rssidepth.domain.GpsFix
import io.github.vincentmichael089.rssidepth.domain.LocalPoint
import io.github.vincentmichael089.rssidepth.domain.LocalProjection
import io.github.vincentmichael089.rssidepth.domain.RssiDistanceModel
import io.github.vincentmichael089.rssidepth.format.LengthUnit
import io.github.vincentmichael089.rssidepth.fakes.FakeBluetoothScanner
import io.github.vincentmichael089.rssidepth.fakes.FakeCompass
import io.github.vincentmichael089.rssidepth.fakes.FakeLocationSource
import io.github.vincentmichael089.rssidepth.fakes.FakePairedDevices
import io.github.vincentmichael089.rssidepth.fakes.FakeSettingsStore
import io.github.vincentmichael089.rssidepth.settings.AppSettings
import io.github.vincentmichael089.rssidepth.platform.ScannedDevice
import io.github.vincentmichael089.rssidepth.platform.SourceUnavailable
import com.google.common.truth.Truth.assertThat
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
import kotlin.math.sqrt

@OptIn(ExperimentalCoroutinesApi::class)
class CaptureViewModelTest {
    private val model = RssiDistanceModel(-59.0, 2.0)
    private val origin = GeoPoint(-6.2, 106.8)
    private val projection = LocalProjection(origin)
    private val spots = listOf(LocalPoint(0.0, 0.0), LocalPoint(10.0, 0.0), LocalPoint(3.0, 8.0))

    private lateinit var scanner: FakeBluetoothScanner
    private lateinit var location: FakeLocationSource
    private lateinit var paired: FakePairedDevices

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        scanner = FakeBluetoothScanner()
        location = FakeLocationSource()
        paired = FakePairedDevices(setOf("known"))
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val settingsStore = FakeSettingsStore()

    private fun TestScope.vm(config: CaptureConfig = CaptureConfig()) =
        CaptureViewModel(scanner, location, FakeCompass(90f), paired, config, settingsStore) { testScheduler.currentTime }

    private fun slant(spot: LocalPoint, x: Double, y: Double, depth: Double) =
        sqrt((spot.east - x) * (spot.east - x) + (spot.north - y) * (spot.north - y) + depth * depth)

    /** Runs one full capture at [index] where each device is at (x, y, depth) in the local frame. */
    private suspend fun TestScope.captureAt(
        vm: CaptureViewModel,
        index: Int,
        devices: Map<String, Triple<Double, Double, Double>>,
        accuracy: Double = 1.0,
        known: Set<String> = emptySet(),
    ) {
        vm.onEvent(UiEvent.StartCapture(index))
        runCurrent()
        val geo = projection.toGeo(spots[index])
        repeat(3) { location.fixes.emit(GpsFix(geo, accuracy)) }
        devices.forEach { (key, p) ->
            val rssi = model.rssiAt(slant(spots[index], p.first, p.second, p.third))!!
            repeat(3) { scanner.devices.emit(ScannedDevice(key, Math.round(rssi).toInt(), key in known)) }
        }
        advanceTimeBy(10_100)
        runCurrent()
    }

    @Test
    fun captureShowsProgressThenCapturedWithAccuracyAndDeviceCount() = runTest {
        val vm = vm()
        vm.onEvent(UiEvent.StartCapture(0))
        runCurrent()
        assertThat(vm.state.value.points[0].status).isEqualTo(PointStatus.CAPTURING)
        location.fixes.emit(GpsFix(origin, 3.0))
        scanner.devices.emit(ScannedDevice("a", -60, false))
        advanceTimeBy(5_000)
        runCurrent()
        assertThat(vm.state.value.points[0].progress).isWithin(0.05f).of(0.5f)
        advanceTimeBy(5_200)
        runCurrent()
        val p = vm.state.value.points[0]
        assertThat(p.status).isEqualTo(PointStatus.CAPTURED)
        assertThat(p.accuracyMeters).isWithin(1e-6).of(3.0)
        assertThat(p.deviceCount).isEqualTo(1)
        assertThat(p.progress).isEqualTo(1f)
    }

    @Test
    fun scanningStopsAfterAboutFiveSecondsAndGpsKeepsRunningUntilTheResult() = runTest {
        val vm = vm()
        vm.onEvent(UiEvent.StartCapture(0))
        runCurrent()
        assertThat(scanner.activeScans).isEqualTo(1)
        assertThat(location.activeCollectors).isEqualTo(1)
        advanceTimeBy(5_100)
        assertThat(scanner.activeScans).isEqualTo(0)
        assertThat(location.activeCollectors).isEqualTo(1) // warm GPS stays on
    }

    @Test
    fun gpsStopsAfterTheResultIsComputed() = runTest {
        val vm = vm()
        val d = mapOf("a" to Triple(4.0, 3.0, 5.0))
        captureAt(vm, 0, d)
        captureAt(vm, 1, d)
        assertThat(location.activeCollectors).isEqualTo(1)
        captureAt(vm, 2, d) // the result appears by itself and the GPS pauses
        assertThat(vm.state.value.result).isNotNull()
        assertThat(location.activeCollectors).isEqualTo(0)
        assertThat(vm.state.value.gps).isEqualTo(GpsStatus.Paused)
        // Starting over lets the screen wake the GPS again.
        vm.onEvent(UiEvent.Reset)
        runCurrent()
        assertThat(location.activeCollectors).isEqualTo(1)
    }

    @Test
    fun fullSessionRecoversKnownDeviceAndFlagsKnown() = runTest {
        val vm = vm()
        val devices = mapOf("known" to Triple(4.0, 3.0, 5.0), "other" to Triple(8.0, 2.0, 1.0))
        vm.onEvent(UiEvent.SetKnownDevicesOptIn(true))
        for (i in 0..2) captureAt(vm, i, devices, known = setOf("known"))
        assertThat(vm.state.value.allCaptured).isTrue()
        vm.onEvent(UiEvent.Compute)
        val result = vm.state.value.result!!
        val located = result.devices.filterIsInstance<DeviceOutcome.Located>()
        assertThat(located).hasSize(2)
        val knownOutcome = located.first { it.isKnown }
        // RSSI is rounded to whole dBm, so allow a small error.
        assertThat(knownOutcome.depthMeters).isWithin(1.0).of(5.0)
        assertThat(located.count { it.isKnown }).isEqualTo(1)
        assertThat(result.pointPositions).hasSize(3)
        assertThat(paired.optedIn).isTrue()
    }

    @Test
    fun deviceLostBetweenPointsRaisesWarning() = runTest {
        val vm = vm()
        captureAt(vm, 0, mapOf("a" to Triple(4.0, 3.0, 5.0), "b" to Triple(8.0, 2.0, 1.0)))
        captureAt(vm, 1, mapOf("a" to Triple(4.0, 3.0, 5.0)))
        assertThat(vm.state.value.warnings).contains(Warning.DeviceLost(1))
    }

    @Test
    fun lostDeviceIsUnresolvedNotGuessed() = runTest {
        val vm = vm()
        captureAt(vm, 0, mapOf("a" to Triple(4.0, 3.0, 5.0), "b" to Triple(8.0, 2.0, 1.0)))
        captureAt(vm, 1, mapOf("a" to Triple(4.0, 3.0, 5.0)))
        captureAt(vm, 2, mapOf("a" to Triple(4.0, 3.0, 5.0), "b" to Triple(8.0, 2.0, 1.0)))
        vm.onEvent(UiEvent.Compute)
        val unresolved = vm.state.value.result!!.devices.filterIsInstance<DeviceOutcome.Unresolved>().single()
        assertThat(unresolved.failure).isEqualTo(DeviceFailure.MissingAtPoints(listOf(2)))
    }

    @Test
    fun poorGpsRelativeToTriangleRaisesWarningAtCompute() = runTest {
        val vm = vm()
        val d = mapOf("a" to Triple(4.0, 3.0, 5.0))
        captureAt(vm, 0, d, accuracy = 8.0)
        captureAt(vm, 1, d, accuracy = 8.0)
        captureAt(vm, 2, d, accuracy = 8.0)
        vm.onEvent(UiEvent.Compute)
        assertThat(vm.state.value.warnings).contains(Warning.GpsPoor)
    }

    @Test
    fun sessionOlderThanFiveMinutesRaisesWarning() = runTest {
        val vm = vm()
        val d = mapOf("a" to Triple(4.0, 3.0, 5.0))
        captureAt(vm, 0, d)
        assertThat(vm.state.value.warnings).doesNotContain(Warning.SessionTooOld)
        advanceTimeBy(5 * 60_000L)
        captureAt(vm, 1, d)
        assertThat(vm.state.value.warnings).contains(Warning.SessionTooOld)
    }

    @Test
    fun redoClearsThePointAndTheResult() = runTest {
        val vm = vm()
        val d = mapOf("a" to Triple(4.0, 3.0, 5.0))
        for (i in 0..2) captureAt(vm, i, d)
        vm.onEvent(UiEvent.Compute)
        assertThat(vm.state.value.result).isNotNull()
        vm.onEvent(UiEvent.RedoPoint(1))
        val s = vm.state.value
        assertThat(s.result).isNull()
        assertThat(s.points[1].status).isEqualTo(PointStatus.EMPTY)
        assertThat(s.points[0].status).isEqualTo(PointStatus.CAPTURED)
    }

    @Test
    fun resetClearsEverythingButKeepsOptIn() = runTest {
        val vm = vm()
        vm.onEvent(UiEvent.SetKnownDevicesOptIn(true))
        captureAt(vm, 0, mapOf("a" to Triple(4.0, 3.0, 5.0)))
        vm.onEvent(UiEvent.Reset)
        val s = vm.state.value
        assertThat(s.points.all { it.status == PointStatus.EMPTY }).isTrue()
        assertThat(s.knownDevicesOptIn).isTrue()
        assertThat(s.warnings).isEmpty()
    }

    @Test
    fun computeBeforeAllPointsAreCapturedIsAProblem() = runTest {
        val vm = vm()
        vm.onEvent(UiEvent.Compute)
        assertThat(vm.state.value.problem).isEqualTo(Problem.NotAllCaptured)
        assertThat(vm.state.value.result).isNull()
    }

    @Test
    fun missingPermissionBecomesProblemAndPointStaysEmpty() = runTest {
        scanner.failure = SourceUnavailable.PermissionMissing("android.permission.BLUETOOTH_SCAN")
        val vm = vm()
        vm.onEvent(UiEvent.StartCapture(0))
        runCurrent()
        advanceTimeBy(100)
        runCurrent()
        val s = vm.state.value
        assertThat(s.problem).isEqualTo(Problem.PermissionMissing("android.permission.BLUETOOTH_SCAN"))
        assertThat(s.points[0].status).isEqualTo(PointStatus.EMPTY)
        vm.onEvent(UiEvent.DismissProblem)
        assertThat(vm.state.value.problem).isNull()
    }

    @Test
    fun warmGpsMakesCaptureCompleteWithoutWaiting() = runTest {
        val vm = vm()
        vm.onEvent(UiEvent.SetLocationActive(true))
        runCurrent()
        assertThat(vm.state.value.gps).isEqualTo(GpsStatus.Searching(null))
        location.fixes.emit(GpsFix(origin, 4.0))
        runCurrent()
        assertThat(vm.state.value.gps).isEqualTo(GpsStatus.Ready(4.0))
        // GPS keeps delivering fixes during the window, as a real receiver does.
        vm.onEvent(UiEvent.StartCapture(0))
        runCurrent()
        advanceTimeBy(1_000)
        location.fixes.emit(GpsFix(origin, 3.0))
        scanner.devices.emit(ScannedDevice("a", -60, false))
        advanceTimeBy(9_200)
        runCurrent()
        val p = vm.state.value.points[0]
        assertThat(p.status).isEqualTo(PointStatus.CAPTURED)
        assertThat(p.accuracyMeters).isWithin(1e-6).of(3.0)
        assertThat(vm.state.value.problem).isNull()
    }

    @Test
    fun noFixInWindowThenFixArrivesCompletesThePoint() = runTest {
        val vm = vm()
        vm.onEvent(UiEvent.StartCapture(0))
        runCurrent()
        scanner.devices.emit(ScannedDevice("a", -60, false))
        advanceTimeBy(10_100)
        runCurrent()
        // RSSI is finished and kept; the point is waiting, not failed.
        assertThat(vm.state.value.points[0].status).isEqualTo(PointStatus.WAITING_FOR_GPS)
        assertThat(vm.state.value.problem).isNull()
        assertThat(vm.state.value.capturing).isTrue()
        advanceTimeBy(20_000)
        location.fixes.emit(GpsFix(origin, 6.0))
        runCurrent()
        val p = vm.state.value.points[0]
        assertThat(p.status).isEqualTo(PointStatus.CAPTURED)
        assertThat(p.accuracyMeters).isWithin(1e-6).of(6.0)
        assertThat(p.deviceCount).isEqualTo(1)
    }

    @Test
    fun poorFixWhileWaitingIsNotAccepted() = runTest {
        val vm = vm()
        vm.onEvent(UiEvent.StartCapture(0))
        runCurrent()
        advanceTimeBy(10_100)
        runCurrent()
        location.fixes.emit(GpsFix(origin, 200.0))
        runCurrent()
        assertThat(vm.state.value.points[0].status).isEqualTo(PointStatus.WAITING_FOR_GPS)
        location.fixes.emit(GpsFix(origin, 10.0))
        runCurrent()
        assertThat(vm.state.value.points[0].status).isEqualTo(PointStatus.CAPTURED)
    }

    @Test
    fun noFixWithinSixtySecondsIsAClearTimeout() = runTest {
        val vm = vm()
        vm.onEvent(UiEvent.StartCapture(0))
        runCurrent()
        advanceTimeBy(10_100)
        runCurrent()
        assertThat(vm.state.value.points[0].status).isEqualTo(PointStatus.WAITING_FOR_GPS)
        advanceTimeBy(60_100)
        runCurrent()
        assertThat(vm.state.value.problem).isEqualTo(Problem.GpsTimeout)
        assertThat(vm.state.value.points[0].status).isEqualTo(PointStatus.EMPTY)
        assertThat(vm.state.value.capturing).isFalse()
    }

    @Test
    fun redoWhileWaitingForGpsCancelsTheWait() = runTest {
        val vm = vm()
        vm.onEvent(UiEvent.StartCapture(0))
        runCurrent()
        advanceTimeBy(10_100)
        runCurrent()
        vm.onEvent(UiEvent.RedoPoint(0))
        runCurrent()
        location.fixes.emit(GpsFix(origin, 3.0))
        runCurrent()
        assertThat(vm.state.value.points[0].status).isEqualTo(PointStatus.EMPTY)
    }

    @Test
    fun gpsStatusShowsSatellitesThenReadyThenSearchingWhenStale() = runTest {
        val vm = vm()
        vm.onEvent(UiEvent.SetLocationActive(true))
        runCurrent()
        location.satellites.emit(7)
        runCurrent()
        assertThat(vm.state.value.gps).isEqualTo(GpsStatus.Searching(7))
        location.fixes.emit(GpsFix(origin, 5.0))
        runCurrent()
        assertThat(vm.state.value.gps).isEqualTo(GpsStatus.Ready(5.0))
        advanceTimeBy(15_100)
        assertThat(vm.state.value.gps).isEqualTo(GpsStatus.Searching(7))
    }

    @Test
    fun gpsStopsWhenTheScreenIsNoLongerVisible() = runTest {
        val vm = vm()
        vm.onEvent(UiEvent.SetLocationActive(true))
        runCurrent()
        assertThat(location.activeCollectors).isEqualTo(1)
        vm.onEvent(UiEvent.SetLocationActive(false))
        runCurrent()
        assertThat(location.activeCollectors).isEqualTo(0)
        assertThat(vm.state.value.gps).isEqualTo(GpsStatus.Unavailable(GpsUnavailableReason.NOT_STARTED))
    }

    @Test
    fun gpsFailuresBecomeUnavailableReasons() = runTest {
        location.failure = SourceUnavailable.PermissionMissing("p")
        val vm = vm()
        vm.onEvent(UiEvent.SetLocationActive(true))
        runCurrent()
        assertThat(vm.state.value.gps).isEqualTo(GpsStatus.Unavailable(GpsUnavailableReason.PERMISSION_MISSING))
        location.failure = SourceUnavailable.Disabled("GPS")
        vm.onEvent(UiEvent.SetLocationActive(false))
        vm.onEvent(UiEvent.SetLocationActive(true))
        runCurrent()
        assertThat(vm.state.value.gps).isEqualTo(GpsStatus.Unavailable(GpsUnavailableReason.GPS_OFF))
    }

    @Test
    fun liveDeviceCountGrowsWhileRecordingAndIsIndependentOfGps() = runTest {
        val vm = vm()
        vm.onEvent(UiEvent.StartCapture(0))
        runCurrent()
        assertThat(vm.state.value.points[0].liveDeviceCount).isEqualTo(0)
        scanner.devices.emit(ScannedDevice("a", -60, false))
        scanner.devices.emit(ScannedDevice("a", -61, false))
        scanner.devices.emit(ScannedDevice("b", -70, false))
        runCurrent()
        assertThat(vm.state.value.points[0].liveDeviceCount).isEqualTo(2)
        assertThat(vm.state.value.gps).isEqualTo(GpsStatus.Searching(null)) // no GPS fix yet
    }

    @Test
    fun secondStartWhileCapturingIsIgnored() = runTest {
        val vm = vm()
        vm.onEvent(UiEvent.StartCapture(0))
        runCurrent()
        vm.onEvent(UiEvent.StartCapture(1))
        runCurrent()
        assertThat(vm.state.value.points[1].status).isEqualTo(PointStatus.EMPTY)
    }

    @Test
    fun compassHeadingIsPublishedOnlyWhileActive() = runTest {
        val vm = vm()
        vm.state.test {
            assertThat(awaitItem().headingDegrees).isNull()
            vm.onEvent(UiEvent.SetCompassActive(true))
            runCurrent()
            assertThat(awaitItem().headingDegrees).isEqualTo(90f)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun invalidCalibrationIsIgnoredValidOneApplies() = runTest {
        val vm = vm()
        vm.onEvent(UiEvent.SetCalibration(-59.0, 0.0))
        assertThat(vm.state.value.calibration.pathLossExponent).isEqualTo(2.0)
        vm.onEvent(UiEvent.SetCalibration(-55.0, 2.8))
        assertThat(vm.state.value.calibration).isEqualTo(RssiDistanceModel(-55.0, 2.8))
    }

    @Test
    fun savedCalibrationIsUsedFromTheStart() = runTest {
        settingsStore.stored = AppSettings(txPower = -50.0, pathLossExponent = 2.7)
        assertThat(vm().state.value.calibration).isEqualTo(RssiDistanceModel(-50.0, 2.7))
    }

    @Test
    fun validCalibrationIsSavedInvalidIsNot() = runTest {
        val vm = vm()
        vm.onEvent(UiEvent.SetCalibration(-55.0, 2.7))
        assertThat(settingsStore.stored).isEqualTo(AppSettings(-55.0, 2.7))
        val saves = settingsStore.saveCount
        vm.onEvent(UiEvent.SetCalibration(-55.0, 9.0))
        vm.onEvent(UiEvent.SetCalibration(-10.0, 2.7))
        vm.onEvent(UiEvent.SetCalibration(Double.NaN, 2.7))
        assertThat(settingsStore.saveCount).isEqualTo(saves)
        assertThat(vm.state.value.calibration).isEqualTo(RssiDistanceModel(-55.0, 2.7))
    }

    @Test
    fun resetCalibrationRestoresAndSavesTheDefaults() = runTest {
        val vm = vm()
        vm.onEvent(UiEvent.SetCalibration(-55.0, 2.7))
        vm.onEvent(UiEvent.ResetCalibration)
        assertThat(vm.state.value.calibration).isEqualTo(RssiDistanceModel())
        assertThat(settingsStore.stored).isEqualTo(AppSettings())
    }

    @Test
    fun changingCalibrationAfterTheResultRecomputesFromTheStoredReadings() = runTest {
        val vm = vm()
        val devices = mapOf("a" to Triple(4.0, 3.0, 5.0))
        for (i in 0..2) captureAt(vm, i, devices)
        val before = vm.state.value.result!!.devices.filterIsInstance<DeviceOutcome.Located>().single().depthMeters
        vm.onEvent(UiEvent.SetCalibration(-59.0, 1.9))
        runCurrent()
        val after = vm.state.value.result!!.devices.filterIsInstance<DeviceOutcome.Located>().single().depthMeters
        assertThat(after).isNotWithin(0.2).of(before)
        // Back to the old values gives the old depth again: nothing was captured a second time.
        vm.onEvent(UiEvent.ResetCalibration)
        runCurrent()
        val again = vm.state.value.result!!.devices.filterIsInstance<DeviceOutcome.Located>().single().depthMeters
        assertThat(again).isWithin(1e-9).of(before)
    }

    @Test
    fun unitIsSavedLoadedAndSurvivesReset() = runTest {
        val vm = vm()
        assertThat(vm.state.value.unit).isEqualTo(LengthUnit.METERS)
        vm.onEvent(UiEvent.SetUnit(LengthUnit.FEET))
        assertThat(settingsStore.stored.unit).isEqualTo(LengthUnit.FEET)
        vm.onEvent(UiEvent.Reset)
        assertThat(vm.state.value.unit).isEqualTo(LengthUnit.FEET)
        assertThat(vm().state.value.unit).isEqualTo(LengthUnit.FEET)
    }

    @Test
    fun switchingUnitKeepsTheMeterValuesInTheResult() = runTest {
        val vm = vm()
        for (i in 0..2) captureAt(vm, i, mapOf("a" to Triple(4.0, 3.0, 5.0)))
        val before = vm.state.value.result
        vm.onEvent(UiEvent.SetUnit(LengthUnit.FEET))
        assertThat(vm.state.value.result).isEqualTo(before)
    }

    @Test
    fun offlineModeIsStoredAndSurvivesReset() = runTest {
        val vm = vm()
        assertThat(vm.state.value.offlineMode).isFalse()
        vm.onEvent(UiEvent.SetOfflineMode(true))
        assertThat(vm.state.value.offlineMode).isTrue()
        vm.onEvent(UiEvent.Reset)
        assertThat(vm.state.value.offlineMode).isTrue()
    }

    @Test
    fun firstFixPositionIsKeptForCentringTheMapAndSurvivesReset() = runTest {
        val vm = vm()
        vm.onEvent(UiEvent.SetLocationActive(true))
        runCurrent()
        assertThat(vm.state.value.firstFixPosition).isNull()
        location.fixes.emit(GpsFix(origin, 5.0))
        runCurrent()
        location.fixes.emit(GpsFix(GeoPoint(1.0, 2.0), 5.0))
        runCurrent()
        assertThat(vm.state.value.firstFixPosition).isEqualTo(origin)
        vm.onEvent(UiEvent.Reset)
        assertThat(vm.state.value.firstFixPosition).isEqualTo(origin)
    }

    @Test
    fun secondsLeftCountsDownWhileRecording() = runTest {
        val vm = vm()
        vm.onEvent(UiEvent.StartCapture(0))
        runCurrent()
        assertThat(vm.state.value.points[0].secondsLeft).isEqualTo(10)
        advanceTimeBy(3_100)
        assertThat(vm.state.value.points[0].secondsLeft).isEqualTo(7)
        val action = primaryAction(vm.state.value) as PrimaryAction.Recording
        assertThat(action.pointIndex).isEqualTo(0)
        assertThat(action.secondsLeft).isEqualTo(7)
        assertThat(action.progress).isWithin(0.02f).of(0.31f) // 3.1 s of 10 s
    }

    @Test
    fun primaryActionFollowsASessionIncludingARedo() = runTest {
        val vm = vm()
        val d = mapOf("a" to Triple(4.0, 3.0, 5.0))
        assertThat(primaryAction(vm.state.value)).isEqualTo(PrimaryAction.Record(0, again = false))
        captureAt(vm, 0, d)
        assertThat(primaryAction(vm.state.value)).isEqualTo(PrimaryAction.Record(1, again = false))
        captureAt(vm, 1, d)
        captureAt(vm, 2, d)
        assertThat(primaryAction(vm.state.value)).isEqualTo(PrimaryAction.Done)
        vm.onEvent(UiEvent.RedoPoint(1))
        assertThat(primaryAction(vm.state.value)).isEqualTo(PrimaryAction.Record(1, again = true))
        captureAt(vm, 1, d)
        assertThat(primaryAction(vm.state.value)).isEqualTo(PrimaryAction.Done)
        assertThat(vm.state.value.result).isNotNull()
        vm.onEvent(UiEvent.Reset)
        assertThat(primaryAction(vm.state.value)).isEqualTo(PrimaryAction.Record(0, again = false))
    }

    @Test
    fun aFailedCaptureKeepsTheRecordAgainFlagOfARedonePoint() = runTest {
        val vm = vm()
        val d = mapOf("a" to Triple(4.0, 3.0, 5.0))
        captureAt(vm, 0, d)
        vm.onEvent(UiEvent.RedoPoint(0))
        vm.onEvent(UiEvent.StartCapture(0))
        runCurrent()
        advanceTimeBy(80_000) // no GPS: waits, then times out
        runCurrent()
        assertThat(vm.state.value.problem).isEqualTo(Problem.GpsTimeout)
        assertThat(primaryAction(vm.state.value)).isEqualTo(PrimaryAction.Record(0, again = true))
    }

    @Test
    fun myLocationFollowsFixesAndGreysOutAfterThirtySeconds() = runTest {
        val vm = vm()
        assertThat(vm.state.value.myLocation).isNull()
        vm.onEvent(UiEvent.SetLocationActive(true))
        runCurrent()
        location.fixes.emit(GpsFix(origin, 4.0))
        runCurrent()
        assertThat(vm.state.value.myLocation).isEqualTo(MyLocation(origin, 4.0, stale = false))
        advanceTimeBy(29_000)
        assertThat(vm.state.value.myLocation!!.stale).isFalse()
        advanceTimeBy(1_100)
        assertThat(vm.state.value.myLocation!!.stale).isTrue()
        // A new fix makes it fresh again.
        location.fixes.emit(GpsFix(GeoPoint(1.0, 2.0), 3.0))
        runCurrent()
        assertThat(vm.state.value.myLocation).isEqualTo(MyLocation(GeoPoint(1.0, 2.0), 3.0, stale = false))
    }

    @Test
    fun myLocationStaysAfterTheResultAndStillGreysOut() = runTest {
        val vm = vm()
        val d = mapOf("a" to Triple(4.0, 3.0, 5.0))
        for (i in 0..2) captureAt(vm, i, d)
        vm.onEvent(UiEvent.Compute) // stops the GPS
        runCurrent()
        assertThat(vm.state.value.myLocation).isNotNull()
        advanceTimeBy(31_000)
        assertThat(vm.state.value.myLocation!!.stale).isTrue()
    }

    @Test
    fun gpsIsPausedNotUnavailableAfterTheResultAndResumesOnTap() = runTest {
        val vm = vm()
        val d = mapOf("a" to Triple(4.0, 3.0, 5.0))
        for (i in 0..2) captureAt(vm, i, d)
        vm.onEvent(UiEvent.Compute)
        runCurrent()
        assertThat(vm.state.value.gps).isEqualTo(GpsStatus.Paused)
        assertThat(location.activeCollectors).isEqualTo(0)
        vm.onEvent(UiEvent.ResumeGps)
        runCurrent()
        assertThat(vm.state.value.gps).isEqualTo(GpsStatus.Searching(null))
        assertThat(location.activeCollectors).isEqualTo(1)
        location.fixes.emit(GpsFix(origin, 4.0))
        runCurrent()
        assertThat(vm.state.value.gps).isEqualTo(GpsStatus.Ready(4.0))
        assertThat(vm.state.value.result).isNotNull() // the result is kept
    }

    @Test
    fun startOverClearsTheResumedFlagSoTheNextResultPausesAgain() = runTest {
        val vm = vm()
        val d = mapOf("a" to Triple(4.0, 3.0, 5.0))
        for (i in 0..2) captureAt(vm, i, d)
        vm.onEvent(UiEvent.Compute)
        vm.onEvent(UiEvent.ResumeGps)
        runCurrent()
        vm.onEvent(UiEvent.Reset)
        runCurrent()
        assertThat(location.activeCollectors).isEqualTo(1)
        for (i in 0..2) captureAt(vm, i, d)
        vm.onEvent(UiEvent.Compute)
        runCurrent()
        assertThat(vm.state.value.gps).isEqualTo(GpsStatus.Paused)
        assertThat(location.activeCollectors).isEqualTo(0)
    }

    @Test
    fun hiddenScreenAfterTheResultIsNotShownAsPaused() = runTest {
        val vm = vm()
        val d = mapOf("a" to Triple(4.0, 3.0, 5.0))
        for (i in 0..2) captureAt(vm, i, d)
        vm.onEvent(UiEvent.Compute)
        vm.onEvent(UiEvent.SetLocationActive(false))
        runCurrent()
        assertThat(vm.state.value.gps).isEqualTo(GpsStatus.Unavailable(GpsUnavailableReason.NOT_STARTED))
    }

    @Test
    fun aDeviceAtTheSurfaceIsMarkedSurfaceLimitedAndNeverClaimsDepthZero() = runTest {
        val vm = vm()
        // On the ground: whole-dBm rounding makes the six edges slightly inconsistent, so the fit
        // is pinned at the surface limit. A device clearly below ground stays a plain result.
        val devices = mapOf("surface" to Triple(3.0, 2.0, 0.0), "deep" to Triple(4.0, 3.0, 5.0))
        for (i in 0..2) captureAt(vm, i, devices)
        vm.onEvent(UiEvent.Compute)
        val located = vm.state.value.result!!.devices.filterIsInstance<DeviceOutcome.Located>()
        assertThat(located.single { it.isSurfaceLimited }.depthMeters).isEqualTo(0.0)
        assertThat(located.single { !it.isSurfaceLimited }.depthMeters).isWithin(1.0).of(5.0)
    }

    @Test
    fun resultListsLocatedDevicesShallowestFirstThenFailures() = runTest {
        val vm = vm()
        val all = mapOf(
            "deep" to Triple(4.0, 3.0, 5.0), "shallow" to Triple(8.0, 2.0, 2.0), "middle" to Triple(2.0, 6.0, 3.5),
            "lost" to Triple(5.0, 5.0, 2.5),
        )
        captureAt(vm, 0, all)
        captureAt(vm, 1, all - "lost")
        captureAt(vm, 2, all)
        vm.onEvent(UiEvent.Compute)
        val devices = vm.state.value.result!!.devices
        val located = devices.filterIsInstance<DeviceOutcome.Located>()
        assertThat(located.map { it.depthMeters }).isInOrder()
        assertThat(located.map { it.id }).containsExactly(1, 2, 3).inOrder()
        // The failure comes after all located devices and has the next id.
        assertThat(devices.last()).isInstanceOf(DeviceOutcome.Unresolved::class.java)
        assertThat(devices.last().id).isEqualTo(4)
        assertThat(located.all { it.signalDbm < 0 }).isTrue()
    }

    @Test
    fun compassAvailabilityIsReportedAndSurvivesReset() = runTest {
        val with = CaptureViewModel(scanner, location, FakeCompass(isAvailable = true), paired) { 0L }
        val without = CaptureViewModel(scanner, location, FakeCompass(isAvailable = false), paired) { 0L }
        assertThat(with.state.value.compassAvailable).isTrue()
        assertThat(without.state.value.compassAvailable).isFalse()
        with.onEvent(UiEvent.Reset)
        assertThat(with.state.value.compassAvailable).isTrue()
    }

    // ---- Start over with Undo, and the automatic result --------------------------------------

    @Test
    fun theResultAppearsByItselfWhenPointThreeFinishes() = runTest {
        val vm = vm()
        val d = mapOf("a" to Triple(4.0, 3.0, 5.0))
        captureAt(vm, 0, d)
        captureAt(vm, 1, d)
        assertThat(vm.state.value.result).isNull()
        captureAt(vm, 2, d)
        assertThat(vm.state.value.result).isNotNull()
        assertThat(vm.state.value.result!!.devices).isNotEmpty()
    }

    @Test
    fun theResultAlsoAppearsAfterAGpsWaitOnTheThirdPoint() = runTest {
        val vm = vm()
        val d = mapOf("a" to Triple(4.0, 3.0, 5.0))
        captureAt(vm, 0, d)
        captureAt(vm, 1, d)
        vm.onEvent(UiEvent.StartCapture(2))
        runCurrent()
        scanner.devices.emit(ScannedDevice("a", -60, false))
        advanceTimeBy(10_100) // no fix in the window: the point waits for GPS
        runCurrent()
        assertThat(vm.state.value.points[2].status).isEqualTo(PointStatus.WAITING_FOR_GPS)
        assertThat(vm.state.value.result).isNull()
        location.fixes.emit(GpsFix(projection.toGeo(spots[2]), 4.0))
        runCurrent()
        assertThat(vm.state.value.result).isNotNull()
    }

    @Test
    fun redoingAPointAfterTheResultRecomputesWhenItCompletes() = runTest {
        val vm = vm()
        val d = mapOf("a" to Triple(4.0, 3.0, 5.0))
        for (i in 0..2) captureAt(vm, i, d)
        vm.onEvent(UiEvent.RedoPoint(1))
        assertThat(vm.state.value.result).isNull()
        captureAt(vm, 1, d)
        assertThat(vm.state.value.result).isNotNull()
    }

    @Test
    fun startOverClearsAtOnceAndOffersUndo() = runTest {
        val vm = vm()
        val d = mapOf("a" to Triple(4.0, 3.0, 5.0))
        captureAt(vm, 0, d)
        captureAt(vm, 1, d)
        vm.onEvent(UiEvent.StartOver)
        val s = vm.state.value
        assertThat(s.points.all { it.status == PointStatus.EMPTY }).isTrue()
        assertThat(s.result).isNull()
        assertThat(s.undoAvailable).isTrue()
    }

    @Test
    fun undoRestoresTheCaptureStateExactly() = runTest {
        val vm = vm()
        val d = mapOf("a" to Triple(4.0, 3.0, 5.0), "b" to Triple(8.0, 2.0, 2.0))
        captureAt(vm, 0, d)
        captureAt(vm, 1, d - "b")
        val before = vm.state.value
        vm.onEvent(UiEvent.StartOver)
        vm.onEvent(UiEvent.UndoStartOver)
        val after = vm.state.value
        assertThat(after.points).isEqualTo(before.points)
        assertThat(after.warnings).isEqualTo(before.warnings)
        assertThat(after.undoAvailable).isFalse()
        // The restored captures really work: finishing point 3 gives the same kind of result.
        captureAt(vm, 2, d)
        assertThat(vm.state.value.result).isNotNull()
    }

    @Test
    fun undoRestoresAShownResultExactly() = runTest {
        val vm = vm()
        val d = mapOf("a" to Triple(4.0, 3.0, 5.0))
        for (i in 0..2) captureAt(vm, i, d)
        val result = vm.state.value.result
        vm.onEvent(UiEvent.StartOver)
        assertThat(vm.state.value.result).isNull()
        vm.onEvent(UiEvent.UndoStartOver)
        assertThat(vm.state.value.result).isEqualTo(result)
        assertThat(vm.state.value.points.all { it.status == PointStatus.CAPTURED }).isTrue()
        runCurrent()
        assertThat(vm.state.value.gps).isEqualTo(GpsStatus.Paused) // the result is back, so the GPS pauses again
    }

    @Test
    fun undoExpiresAfterFiveSeconds() = runTest {
        val vm = vm()
        val d = mapOf("a" to Triple(4.0, 3.0, 5.0))
        captureAt(vm, 0, d)
        vm.onEvent(UiEvent.StartOver)
        advanceTimeBy(4_900)
        assertThat(vm.state.value.undoAvailable).isTrue()
        advanceTimeBy(200)
        assertThat(vm.state.value.undoAvailable).isFalse()
        vm.onEvent(UiEvent.UndoStartOver) // too late: nothing happens
        assertThat(vm.state.value.points[0].status).isEqualTo(PointStatus.EMPTY)
    }

    @Test
    fun startOverWithNothingRecordedOffersNoUndo() = runTest {
        val vm = vm()
        vm.onEvent(UiEvent.StartOver)
        assertThat(vm.state.value.undoAvailable).isFalse()
    }

    @Test
    fun startingANewCaptureEndsTheUndoOffer() = runTest {
        val vm = vm()
        val d = mapOf("a" to Triple(4.0, 3.0, 5.0))
        captureAt(vm, 0, d)
        vm.onEvent(UiEvent.StartOver)
        vm.onEvent(UiEvent.StartCapture(0))
        runCurrent()
        assertThat(vm.state.value.undoAvailable).isFalse()
        vm.onEvent(UiEvent.UndoStartOver)
        assertThat(vm.state.value.points[0].status).isEqualTo(PointStatus.CAPTURING) // untouched by the late undo
    }

    @Test
    fun aPlainResetDoesNotOfferUndo() = runTest {
        val vm = vm()
        captureAt(vm, 0, mapOf("a" to Triple(4.0, 3.0, 5.0)))
        vm.onEvent(UiEvent.Reset)
        assertThat(vm.state.value.undoAvailable).isFalse()
    }

    @Test
    fun undoDuringARunningCaptureDoesNotResumeIt() = runTest {
        val vm = vm()
        val d = mapOf("a" to Triple(4.0, 3.0, 5.0))
        captureAt(vm, 0, d)
        vm.onEvent(UiEvent.StartCapture(1))
        runCurrent()
        vm.onEvent(UiEvent.StartOver)
        vm.onEvent(UiEvent.UndoStartOver)
        assertThat(vm.state.value.points[0].status).isEqualTo(PointStatus.CAPTURED)
        assertThat(vm.state.value.points[1].status).isEqualTo(PointStatus.EMPTY)
    }
}
