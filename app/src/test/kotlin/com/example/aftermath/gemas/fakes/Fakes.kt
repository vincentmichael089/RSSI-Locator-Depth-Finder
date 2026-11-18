package com.example.aftermath.gemas.fakes

import com.example.aftermath.gemas.domain.GpsFix
import com.example.aftermath.gemas.platform.BluetoothScanner
import com.example.aftermath.gemas.platform.Compass
import com.example.aftermath.gemas.platform.LocationSource
import com.example.aftermath.gemas.platform.PairedDevices
import com.example.aftermath.gemas.platform.ScannedDevice
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf

/** Emits whatever the test pushes. Counts active collectors so tests can check scans stop. */
class FakeBluetoothScanner : BluetoothScanner {
    val devices = MutableSharedFlow<ScannedDevice>(extraBufferCapacity = 256)
    var failure: Throwable? = null
    val activeScans: Int get() = devices.subscriptionCount.value

    override fun scan(): Flow<ScannedDevice> = flow {
        failure?.let { throw it }
        devices.collect { emit(it) }
    }
}

class FakeLocationSource : LocationSource {
    val fixes = MutableSharedFlow<GpsFix>(extraBufferCapacity = 256)
    var failure: Throwable? = null
    val satellites = MutableSharedFlow<Int>(extraBufferCapacity = 16)
    val activeCollectors: Int get() = fixes.subscriptionCount.value

    override fun satellites(): Flow<Int> = satellites

    override fun fixes(): Flow<GpsFix> = flow {
        failure?.let { throw it }
        fixes.collect { emit(it) }
    }
}

class FakeCompass(private val heading: Float = 0f) : Compass {
    override fun headingDegrees(): Flow<Float> = flowOf(heading)
}

class FakePairedDevices(private val bonded: Set<String> = emptySet()) : PairedDevices {
    var optedIn = false
        private set

    override fun setOptIn(enabled: Boolean) {
        optedIn = enabled
    }

    override fun bondedKeys(): Set<String> = if (optedIn) bonded else emptySet()
}
