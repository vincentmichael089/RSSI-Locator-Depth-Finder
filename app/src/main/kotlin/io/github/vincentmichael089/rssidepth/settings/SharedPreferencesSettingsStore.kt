package io.github.vincentmichael089.rssidepth.settings

import android.content.SharedPreferences

/** Stores [AppSettings] in the platform SharedPreferences. Values are written as plain strings. */
class SharedPreferencesSettingsStore(private val prefs: SharedPreferences) : SettingsStore {
    override fun load(): AppSettings = AppSettings.fromStored(
        // A damaged or hand-edited value falls back to the default instead of crashing.
        txPower = prefs.getString(KEY_TX_POWER, null)?.toDoubleOrNull(),
        pathLossExponent = prefs.getString(KEY_EXPONENT, null)?.toDoubleOrNull(),
        unitName = prefs.getString(KEY_UNIT, null),
    )

    override fun save(settings: AppSettings) {
        prefs.edit()
            .putString(KEY_TX_POWER, settings.txPower.toString())
            .putString(KEY_EXPONENT, settings.pathLossExponent.toString())
            .putString(KEY_UNIT, settings.unit.toString())
            .apply()
    }

    companion object {
        const val FILE_NAME = "settings"
        private const val KEY_TX_POWER = "tx_power_dbm"
        private const val KEY_EXPONENT = "path_loss_exponent"
        private const val KEY_UNIT = "length_unit"
    }
}
