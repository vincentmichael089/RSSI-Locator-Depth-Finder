package io.github.vincentmichael089.rssidepth.domain

import kotlin.math.log10
import kotlin.math.pow

/**
 * Log-distance path loss model: d = 10^((txPower - rssi) / (10 * n)).
 *
 * @property txPower RSSI in dBm measured at 1 m (negative).
 * @property pathLossExponent n: about 2 outdoors, 2.5 to 3 indoors or under rubble.
 */
data class RssiDistanceModel(
    val txPower: Double = DEFAULT_TX_POWER,
    val pathLossExponent: Double = DEFAULT_PATH_LOSS_EXPONENT,
) {
    init {
        require(txPower.isFinite() && txPower < 0.0) { "txPower must be a finite negative dBm value" }
        require(pathLossExponent.isFinite() && pathLossExponent > 0.0) {
            "pathLossExponent must be finite and positive"
        }
    }

    /**
     * Distance in meters for [rssi] in dBm, or null when the reading is not a valid RSSI
     * (NaN, infinite, zero or positive).
     */
    fun distanceMeters(rssi: Double): Double? {
        if (!rssi.isFinite() || rssi >= 0.0) return null
        return 10.0.pow((txPower - rssi) / (10.0 * pathLossExponent))
    }

    /** Inverse of [distanceMeters]; used to synthesise RSSI in tests and simulations. */
    fun rssiAt(distanceMeters: Double): Double? {
        if (!distanceMeters.isFinite() || distanceMeters <= 0.0) return null
        return txPower - 10.0 * pathLossExponent * log10(distanceMeters)
    }

    companion object {
        const val DEFAULT_TX_POWER = -59.0
        const val DEFAULT_PATH_LOSS_EXPONENT = 2.0
    }
}
