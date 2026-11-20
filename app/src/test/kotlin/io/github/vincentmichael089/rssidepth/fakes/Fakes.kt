package io.github.vincentmichael089.rssidepth.fakes

import io.github.vincentmichael089.rssidepth.domain.GpsFix
import io.github.vincentmichael089.rssidepth.platform.BluetoothScanner
import io.github.vincentmichael089.rssidepth.platform.Compass
import io.github.vincentmichael089.rssidepth.platform.LocationSource
import io.github.vincentmichael089.rssidepth.platform.PairedDevices
import io.github.vincentmichael089.rssidepth.platform.ScannedDevice
import io.github.vincentmichael089.rssidepth.settings.AppSettings
import io.github.vincentmichael089.rssidepth.settings.SettingsStore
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

class FakeCompass(private val heading: Float = 0f, override val isAvailable: Boolean = true) : Compass {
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

/** Remembers the last saved settings and counts saves, so tests can check what was persisted. */
class FakeSettingsStore(var stored: AppSettings = AppSettings()) : SettingsStore {
    var saveCount = 0
        private set

    override fun load(): AppSettings = stored

    override fun save(settings: AppSettings) {
        stored = settings
        saveCount++
    }
}
