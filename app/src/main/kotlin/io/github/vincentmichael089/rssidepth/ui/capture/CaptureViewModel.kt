package io.github.vincentmichael089.rssidepth.ui.capture

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.vincentmichael089.rssidepth.domain.AggregatedFix
import io.github.vincentmichael089.rssidepth.domain.CapturedPoint
import io.github.vincentmichael089.rssidepth.domain.DepthEstimator
import io.github.vincentmichael089.rssidepth.domain.DeviceEstimate
import io.github.vincentmichael089.rssidepth.domain.EstimateQuality
import io.github.vincentmichael089.rssidepth.domain.GpsFix
import io.github.vincentmichael089.rssidepth.domain.ReadingAggregator
import io.github.vincentmichael089.rssidepth.domain.RssiDistanceModel
import io.github.vincentmichael089.rssidepth.platform.BluetoothScanner
import io.github.vincentmichael089.rssidepth.platform.Compass
import io.github.vincentmichael089.rssidepth.platform.LocationSource
import io.github.vincentmichael089.rssidepth.platform.PairedDevices
import io.github.vincentmichael089.rssidepth.platform.SourceUnavailable
import io.github.vincentmichael089.rssidepth.settings.AppSettings
import io.github.vincentmichael089.rssidepth.settings.CalibrationRules
import io.github.vincentmichael089.rssidepth.settings.InMemorySettingsStore
import io.github.vincentmichael089.rssidepth.settings.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Holds the whole session in memory (never persisted) and survives rotation as a ViewModel.
 * Device addresses live only in [captures]; the UI state carries anonymous ids.
 */
class CaptureViewModel(
    private val scanner: BluetoothScanner,
    private val location: LocationSource,
    private val compass: Compass,
    private val pairedDevices: PairedDevices,
    private val config: CaptureConfig = CaptureConfig(),
    private val settings: SettingsStore = InMemorySettingsStore(),
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    /** Raw material of one captured point; the address keys never go into [UiState]. */
    private data class Capture(
        val fix: AggregatedFix,
        val rssiByDevice: Map<String, Double>,
        val knownKeys: Set<String>,
    )

    private val _state = MutableStateFlow(
        settings.load().let { saved ->
            UiState(compassAvailable = compass.isAvailable, calibration = saved.model, unit = saved.unit)
        },
    )
    val state: StateFlow<UiState> = _state

    private val captures = arrayOfNulls<Capture>(3)
    private var sessionStartMs: Long? = null
    private var captureJob: Job? = null
    private var compassJob: Job? = null

    // GPS runs while the screen is visible, so a cold start can finish before the first capture.
    private var gpsJob: Job? = null
    private var staleJob: Job? = null
    private var markerStaleJob: Job? = null

    /** Everything "Start over" cleared, kept briefly so Undo can restore it exactly. */
    private class Snapshot(
        val captures: List<Capture?>,
        val sessionStartMs: Long?,
        val points: List<PointState>,
        val result: ResultState?,
    )

    /** Anonymous result id to internal device key. Never shown or stored; for tests only. */
    private var keyById: Map<Int, String> = emptyMap()

    /** The internal key behind a result id, so tests can compare estimates with the true devices. */
    internal fun deviceKeyForId(id: Int): String? = keyById[id]

    private var snapshot: Snapshot? = null
    private var undoJob: Job? = null
    private var locationWanted = false
    private var gpsResumed = false
    private var lastFix: GpsFix? = null
    private var lastFixAtMs = 0L
    private var lastSatellites: Int? = null
    private val fixEvents = MutableSharedFlow<GpsFix>(extraBufferCapacity = 64)

    fun onEvent(event: UiEvent) {
        when (event) {
            is UiEvent.StartCapture -> startCapture(event.pointIndex)
            is UiEvent.RedoPoint -> redo(event.pointIndex)
            UiEvent.Reset -> reset()
            UiEvent.StartOver -> startOver()
            UiEvent.UndoStartOver -> undoStartOver()
            UiEvent.ResumeGps -> {
                gpsResumed = true
                updateGps()
            }
            UiEvent.Compute -> compute()
            is UiEvent.SetKnownDevicesOptIn -> {
                pairedDevices.setOptIn(event.enabled)
                _state.update { it.copy(knownDevicesOptIn = event.enabled) }
            }
            is UiEvent.SetLocationActive -> {
                locationWanted = event.active
                updateGps()
            }
            is UiEvent.SetOfflineMode -> _state.update { it.copy(offlineMode = event.enabled) }
            is UiEvent.SetCalibration -> setCalibration(event.txPower, event.pathLossExponent)
            is UiEvent.SetUnit -> {
                settings.save(settings.load().copy(unit = event.unit))
                _state.update { it.copy(unit = event.unit) }
            }
            UiEvent.ResetCalibration -> setCalibration(AppSettings().txPower, AppSettings().pathLossExponent)
            is UiEvent.SetCompassActive -> setCompassActive(event.active)
            UiEvent.DismissProblem -> _state.update { it.copy(problem = null) }
        }
    }

    private fun startCapture(index: Int) {
        if (index !in 0..2 || _state.value.capturing) return
        clearUndo()
        if (sessionStartMs == null) sessionStartMs = clock()
        locationWanted = true
        updateGps()
        updatePoint(index) {
            PointState(
                status = PointStatus.CAPTURING,
                secondsLeft = secondsLeft(maxOf(config.rssiDurationMs, config.gpsDurationMs), 0),
                hasBeenRecorded = it.hasBeenRecorded,
            )
        }
        _state.update { it.copy(result = null, problem = null) }
        refreshWarnings()
        captureJob = viewModelScope.launch { runCapture(index) }
    }

    private suspend fun runCapture(index: Int) {
        val rssiSamples = mutableMapOf<String, MutableList<Int>>()
        val known = mutableSetOf<String>()
        val windowFixes = mutableListOf<GpsFix>()
        val total = maxOf(config.rssiDurationMs, config.gpsDurationMs)
        try {
            coroutineScope {
                launch {
                    withTimeoutOrNull(config.rssiDurationMs) {
                        scanner.scan().collect { d ->
                            rssiSamples.getOrPut(d.key) { mutableListOf() }.add(d.rssi)
                            if (d.isKnown) known.add(d.key)
                            updatePoint(index) { it.copy(liveDeviceCount = rssiSamples.size) }
                        }
                    }
                }
                launch {
                    // Fixes that arrive during this point's window, from the already running GPS.
                    withTimeoutOrNull(config.gpsDurationMs) { fixEvents.collect { windowFixes.add(it) } }
                }
                launch {
                    var elapsed = 0L
                    while (elapsed < total) {
                        delay(config.progressStepMs)
                        elapsed += config.progressStepMs
                        val p = (elapsed.toFloat() / total).coerceIn(0f, 1f)
                        updatePoint(index) { it.copy(progress = p, secondsLeft = secondsLeft(total, elapsed)) }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: SourceUnavailable) {
            failCapture(index, e.toProblem())
            return
        }

        val fix = fixForPoint(index, windowFixes)
        if (fix == null) {
            failCapture(index, Problem.GpsTimeout)
            return
        }
        val medians = ReadingAggregator.medianRssiPerDevice(rssiSamples.mapValues { it.value.toList() })
        captures[index] = Capture(fix, medians, known)
        updatePoint(index) {
            it.copy(
                status = PointStatus.CAPTURED,
                progress = 1f,
                position = fix.position,
                accuracyMeters = fix.accuracyMeters,
                deviceCount = medians.size,
                hasBeenRecorded = true,
            )
        }
        refreshWarnings()
        // The third point finished (also after a GPS wait, or a redo after the result): show the result.
        if (_state.value.allCaptured) compute()
    }

    /**
     * Fixes collected in the window if any; else a very recent fix; else the point waits (RSSI is
     * already done) for the first good fix until the timeout. Null on timeout.
     */
    private suspend fun fixForPoint(index: Int, windowFixes: List<GpsFix>): AggregatedFix? {
        ReadingAggregator.meanFix(windowFixes)?.let { return it }
        lastFix?.let { f ->
            if (clock() - lastFixAtMs <= config.freshFixMaxAgeMs) {
                return ReadingAggregator.meanFix(listOf(f))
            }
        }
        updatePoint(index) { it.copy(status = PointStatus.WAITING_FOR_GPS, progress = 1f) }
        val first = withTimeoutOrNull(config.gpsWaitTimeoutMs) {
            fixEvents.first { it.accuracyMeters <= config.goodFixMaxAccuracyMeters }
        }
        return first?.let { ReadingAggregator.meanFix(listOf(it)) }
    }

    private fun secondsLeft(totalMs: Long, elapsedMs: Long): Int =
        Math.ceil((totalMs - elapsedMs).coerceAtLeast(0L) / 1000.0).toInt()

    private fun failCapture(index: Int, problem: Problem) {
        captures[index] = null
        updatePoint(index) { PointState(hasBeenRecorded = it.hasBeenRecorded) }
        _state.update { it.copy(problem = problem) }
        refreshWarnings()
    }

    private fun redo(index: Int) {
        if (index !in 0..2) return
        clearUndo()
        if (_state.value.points[index].let { it.status == PointStatus.CAPTURING || it.status == PointStatus.WAITING_FOR_GPS }) {
            captureJob?.cancel()
        }
        captures[index] = null
        updatePoint(index) { PointState(hasBeenRecorded = it.hasBeenRecorded) }
        _state.update { it.copy(result = null, problem = null) }
        refreshWarnings()
        updateGps()
    }

    /** Clears everything like [reset], but keeps a snapshot for the undo window and offers Undo. */
    private fun startOver() {
        val st = _state.value
        val anything = st.result != null || st.points.any { it.status != PointStatus.EMPTY }
        if (!anything) return
        val snap = Snapshot(captures.toList(), sessionStartMs, st.points, st.result)
        reset()
        snapshot = snap
        _state.update { it.copy(undoAvailable = true) }
        undoJob = viewModelScope.launch {
            delay(config.undoWindowMs)
            clearUndo()
        }
    }

    private fun undoStartOver() {
        val snap = snapshot ?: return
        clearUndo()
        captureJob?.cancel()
        for (i in 0..2) captures[i] = snap.captures[i]
        sessionStartMs = snap.sessionStartMs
        _state.update {
            it.copy(
                // A capture that was still running when the user started over is not resumed.
                points = snap.points.map { p ->
                    if (p.status == PointStatus.CAPTURING || p.status == PointStatus.WAITING_FOR_GPS) {
                        PointState(hasBeenRecorded = p.hasBeenRecorded)
                    } else p
                },
                result = snap.result,
                problem = null,
            )
        }
        refreshWarnings()
        updateGps()
    }

    private fun clearUndo() {
        undoJob?.cancel()
        undoJob = null
        snapshot = null
        if (_state.value.undoAvailable) _state.update { it.copy(undoAvailable = false) }
    }

    private fun reset() {
        clearUndo()
        gpsResumed = false
        captureJob?.cancel()
        captures.fill(null)
        sessionStartMs = null
        _state.update {
            UiState(
                knownDevicesOptIn = it.knownDevicesOptIn,
                offlineMode = it.offlineMode,
                calibration = it.calibration,
                unit = it.unit,
                headingDegrees = it.headingDegrees,
                gps = it.gps,
                firstFixPosition = it.firstFixPosition,
                myLocation = it.myLocation,
                compassAvailable = it.compassAvailable,
            )
        }
        updateGps()
    }

    private fun compute() {
        val data = captures.toList()
        val st = _state.value
        if (st.capturing || data.any { it == null }) {
            _state.update { it.copy(problem = Problem.NotAllCaptured) }
            return
        }
        val points = data.mapIndexed { i, c ->
            // The height offset is hidden from the UI for now: always 0 (the domain still supports it).
            CapturedPoint(c!!.fix, c.rssiByDevice, heightOffsetMeters = 0.0)
        }
        val report = DepthEstimator(st.calibration).estimate(points[0], points[1], points[2])
        val knownKeys = data.flatMap { it!!.knownKeys }.toSet()
        val signals = report.estimates.associate { e ->
            e.deviceKey to data.mapNotNull { it!!.rssiByDevice[e.deviceKey] }.maxOrNull()
        }
        // Located devices first (shallowest first), then the ones that could not be located.
        // Anonymous ids are assigned after sorting, so "Device 1" is the shallowest known depth;
        // "depth uncertain" devices come after all known depths.
        val keyed = report.estimates.filterIsInstance<DeviceEstimate.Estimated>().map { e ->
            e.deviceKey to DeviceOutcome.Located(
                0, e.deviceKey in knownKeys, e.depthMeters, e.local, e.position, signals[e.deviceKey] ?: -100.0,
                uncertaintyMeters = e.quality.uncertaintyMeters,
                isBestFit = e.quality is EstimateQuality.BestFit,
                isSurfaceLimited = e.quality is EstimateQuality.SurfaceLimited,
            )
        }
        val located = keyed.map { it.second }
        val failed = report.estimates.filterIsInstance<DeviceEstimate.Failed>()
        val ids = mutableMapOf<Int, String>()
        val sortedLocated = sortLocated(located).mapIndexed { i, d ->
            ids[i + 1] = keyed.first { it.second === d }.first
            d.copy(id = i + 1)
        }
        val outcomes: List<DeviceOutcome> = sortedLocated +
            failed.mapIndexed { i, f ->
                ids[located.size + i + 1] = f.deviceKey
                DeviceOutcome.Unresolved(located.size + i + 1, f.deviceKey in knownKeys, f.failure)
            }
        keyById = ids
        _state.update {
            it.copy(
                problem = null,
                result = ResultState(
                    pointPositions = points.map { p -> p.fix.position },
                    sidesMeters = report.sides,
                    devices = outcomes,
                    gpsPoor = report.gpsAccuracyPoor,
                ),
            )
        }
        refreshWarnings()
        updateGps() // the result is final: no need to keep the GPS awake
    }

    /**
     * Out-of-range values are ignored (the last valid value stays). A valid change is saved and the
     * shown result is recomputed from the stored readings; nothing needs to be captured again.
     */
    private fun setCalibration(txPower: Double, n: Double) {
        if (!CalibrationRules.isValid(txPower, n)) return
        val model = RssiDistanceModel(txPower, n)
        if (model == _state.value.calibration) return
        settings.save(settings.load().copy(txPower = txPower, pathLossExponent = n))
        _state.update { it.copy(calibration = model) }
        recomputeOrClear()
    }

    /** After an input changed: recompute the shown result when everything is recorded, else drop it. */
    private fun recomputeOrClear() {
        if (_state.value.allCaptured && !_state.value.capturing) {
            compute()
        } else {
            _state.update { it.copy(result = null) }
            updateGps()
        }
    }

    /** GPS runs while the screen wants it and no final result exists yet (or the user resumed it). */
    private fun updateGps() {
        val shouldRun = locationWanted && (_state.value.result == null || gpsResumed)
        if (shouldRun && gpsJob?.isActive != true) {
            startGps()
        } else if (!shouldRun) {
            if (gpsJob != null) stopGps()
            // After the result the GPS is paused on purpose, which is shown differently from "not started".
            val paused = locationWanted && _state.value.result != null
            _state.update {
                it.copy(gps = if (paused) GpsStatus.Paused else GpsStatus.Unavailable(GpsUnavailableReason.NOT_STARTED))
            }
        }
    }

    private fun startGps() {
        _state.update { it.copy(gps = GpsStatus.Searching(lastSatellites)) }
        gpsJob = viewModelScope.launch {
            launch {
                location.satellites().catch { }.collect { n ->
                    lastSatellites = n
                    _state.update { s -> if (s.gps is GpsStatus.Searching) s.copy(gps = GpsStatus.Searching(n)) else s }
                }
            }
            try {
                location.fixes().collect { fix ->
                    lastFix = fix
                    lastFixAtMs = clock()
                    fixEvents.tryEmit(fix)
                    _state.update {
                        it.copy(
                            gps = GpsStatus.Ready(fix.accuracyMeters),
                            firstFixPosition = it.firstFixPosition ?: fix.position,
                            myLocation = MyLocation(fix.position, fix.accuracyMeters),
                        )
                    }
                    // Not cancelled by stopGps: after the result the marker just greys out.
                    markerStaleJob?.cancel()
                    markerStaleJob = viewModelScope.launch {
                        delay(config.markerStaleMs)
                        _state.update { s -> s.copy(myLocation = s.myLocation?.copy(stale = true)) }
                    }
                    staleJob?.cancel()
                    staleJob = viewModelScope.launch {
                        delay(config.staleFixMs)
                        _state.update { s -> s.copy(gps = GpsStatus.Searching(lastSatellites)) }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SourceUnavailable) {
                val reason = if (e is SourceUnavailable.PermissionMissing) GpsUnavailableReason.PERMISSION_MISSING
                else GpsUnavailableReason.GPS_OFF
                _state.update { it.copy(gps = GpsStatus.Unavailable(reason)) }
            }
        }
    }

    private fun stopGps() {
        gpsJob?.cancel()
        gpsJob = null
        staleJob?.cancel()
        staleJob = null
        lastFix = null
    }

    private fun setCompassActive(active: Boolean) {
        compassJob?.cancel()
        compassJob = null
        if (!active) return
        compassJob = viewModelScope.launch {
            compass.headingDegrees()
                .catch { /* no compass: the north arrow is simply hidden */ }
                .collect { h -> _state.update { it.copy(headingDegrees = h) } }
        }
    }

    private fun updatePoint(index: Int, change: (PointState) -> PointState) {
        _state.update { s ->
            s.copy(points = s.points.mapIndexed { i, p -> if (i == index) change(p) else p })
        }
    }

    private fun refreshWarnings() {
        val warnings = mutableSetOf<Warning>()
        val lost = lostDevices()
        if (lost > 0) warnings += Warning.DeviceLost(lost)
        val start = sessionStartMs
        if (start != null && clock() - start > config.sessionMaxAgeMs) warnings += Warning.SessionTooOld
        if (_state.value.result?.gpsPoor == true) warnings += Warning.GpsPoor
        _state.update { it.copy(warnings = warnings) }
    }

    /** Devices seen at some point and missing at a later captured point. */
    private fun lostDevices(): Int {
        val lost = mutableSetOf<String>()
        for (i in 0..2) {
            val a = captures[i] ?: continue
            for (j in i + 1..2) {
                val b = captures[j] ?: continue
                lost += a.rssiByDevice.keys - b.rssiByDevice.keys
            }
        }
        return lost.size
    }

    private fun SourceUnavailable.toProblem(): Problem = when (this) {
        is SourceUnavailable.PermissionMissing -> Problem.PermissionMissing(permission)
        is SourceUnavailable.Disabled -> Problem.SourceOff(what)
        is SourceUnavailable.NotSupported -> Problem.NotSupported(what)
    }
}
