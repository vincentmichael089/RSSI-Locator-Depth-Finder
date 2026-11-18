package io.github.vincentmichael089.rssidepth.platform

import io.github.vincentmichael089.rssidepth.domain.GpsFix
import kotlinx.coroutines.flow.Flow

/**
 * One RSSI sample of one nearby device.
 *
 * [key] is the Bluetooth address, used only internally to match the same device across the three
 * capture points. It must never be displayed, logged or stored.
 */
data class ScannedDevice(val key: String, val rssi: Int, val isKnown: Boolean) {
    // Keep the address out of accidental logs and crash reports.
    override fun toString() = "ScannedDevice(rssi=$rssi, isKnown=$isKnown)"
}

/** Why a platform source cannot deliver data. */
sealed class SourceUnavailable(message: String) : Exception(message) {
    class PermissionMissing(val permission: String) : SourceUnavailable("permission missing")
    class Disabled(val what: String) : SourceUnavailable("$what is turned off")
    class NotSupported(val what: String) : SourceUnavailable("$what is not supported on this device")
}

/**
 * BLE and Classic discovery merged into one stream. Scanning runs while the flow is collected.
 * Reads only address, RSSI and type flags. Never connects or pairs.
 * Fails the flow with [SourceUnavailable] when it cannot scan.
 */
interface BluetoothScanner {
    fun scan(): Flow<ScannedDevice>
}

/** GPS fixes from the platform GPS provider only. Runs while collected. */
interface LocationSource {
    fun fixes(): Flow<GpsFix>

    /**
     * Number of satellites currently visible, for the "searching" status. The flow simply ends
     * without values when the platform cannot report it (API 23 or missing permission).
     */
    fun satellites(): Flow<Int>
}

/** Compass heading in degrees clockwise from true or magnetic north, 0 until 360. */
interface Compass {
    /** False on phones without a rotation vector sensor: the map then has no "follow heading". */
    val isAvailable: Boolean

    fun headingDegrees(): Flow<Float>
}

/** Bonded ("known") devices. Usable only after the user opted in and granted BLUETOOTH_CONNECT. */
interface PairedDevices {
    fun setOptIn(enabled: Boolean)

    /** Bonded device addresses, or an empty set when not opted in or not permitted. */
    fun bondedKeys(): Set<String>
}
