package io.github.vincentmichael089.rssidepth.settings

import io.github.vincentmichael089.rssidepth.domain.RssiDistanceModel
import io.github.vincentmichael089.rssidepth.format.LengthUnit

/**
 * The user's saved settings. Only preferences live here: never device addresses, readings or
 * locations. Distances are not stored either, only the calibration numbers.
 */
data class AppSettings(
    val txPower: Double = RssiDistanceModel.DEFAULT_TX_POWER,
    val pathLossExponent: Double = RssiDistanceModel.DEFAULT_PATH_LOSS_EXPONENT,
    /** Display unit only. Distances inside the app and in storage stay in meters. */
    val unit: LengthUnit = LengthUnit.METERS,
) {
    val model: RssiDistanceModel get() = calibrationModel(txPower, pathLossExponent)

    companion object {
        /** Settings from raw stored numbers; a missing or out-of-range number becomes its default. */
        fun fromStored(txPower: Double?, pathLossExponent: Double?, unitName: String? = null): AppSettings {
            val defaults = AppSettings()
            return AppSettings(
                txPower = txPower?.takeIf { it in CalibrationRules.TX_POWER_MIN..CalibrationRules.TX_POWER_MAX }
                    ?: defaults.txPower,
                pathLossExponent = pathLossExponent?.takeIf { it in CalibrationRules.EXPONENT_MIN..CalibrationRules.EXPONENT_MAX }
                    ?: defaults.pathLossExponent,
                unit = LengthUnit.entries.firstOrNull { it.toString() == unitName } ?: defaults.unit,
            )
        }
    }
}

/** Persistence for [AppSettings]; behind an interface so tests can use a fake. */
interface SettingsStore {
    /** The saved settings. Anything missing or out of range comes back as the default. */
    fun load(): AppSettings
    fun save(settings: AppSettings)
}

/** Keeps settings for the life of the process only. Default for tests and previews. */
class InMemorySettingsStore(private var current: AppSettings = AppSettings()) : SettingsStore {
    override fun load(): AppSettings = current
    override fun save(settings: AppSettings) {
        current = settings
    }
}
