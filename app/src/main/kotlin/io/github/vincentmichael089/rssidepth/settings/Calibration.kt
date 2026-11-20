package io.github.vincentmichael089.rssidepth.settings

import io.github.vincentmichael089.rssidepth.domain.RssiDistanceModel

/** Why a typed calibration value was rejected. */
enum class CalibrationError { NOT_A_NUMBER, OUT_OF_RANGE }

/** Result of checking one typed calibration value. */
sealed interface CalibrationInput {
    data class Valid(val value: Double) : CalibrationInput
    data class Invalid(val error: CalibrationError) : CalibrationInput
}

/** A named path-loss exponent. The 1 m signal is not part of a preset. */
enum class CalibrationPreset(val pathLossExponent: Double) {
    OPEN_AIR(2.0),
    INDOORS_RUBBLE(2.7),
}

/**
 * The allowed calibration values and the checks for them. Pure Kotlin so it runs on the JVM.
 * The ranges are wide enough for real phones and rubble, tight enough to catch a typo.
 */
object CalibrationRules {
    const val TX_POWER_MIN = -100.0
    const val TX_POWER_MAX = -20.0
    const val EXPONENT_MIN = 1.5
    const val EXPONENT_MAX = 4.5

    fun parseTxPower(text: String): CalibrationInput = parse(text, TX_POWER_MIN, TX_POWER_MAX)

    fun parseExponent(text: String): CalibrationInput = parse(text, EXPONENT_MIN, EXPONENT_MAX)

    fun isValid(txPower: Double, pathLossExponent: Double): Boolean =
        txPower.isFinite() && pathLossExponent.isFinite() &&
            txPower in TX_POWER_MIN..TX_POWER_MAX && pathLossExponent in EXPONENT_MIN..EXPONENT_MAX

    /** The preset whose exponent equals [pathLossExponent], or null for a custom value. */
    fun presetFor(pathLossExponent: Double): CalibrationPreset? =
        CalibrationPreset.entries.firstOrNull { kotlin.math.abs(it.pathLossExponent - pathLossExponent) < 1e-9 }

    /** Accepts "-59", "-59.5", "2,7" (decimal comma) and surrounding spaces. */
    private fun parse(text: String, min: Double, max: Double): CalibrationInput {
        val cleaned = text.trim().replace(',', '.')
        if (!cleaned.matches(NUMBER)) return CalibrationInput.Invalid(CalibrationError.NOT_A_NUMBER)
        val value = cleaned.toDoubleOrNull()?.takeIf { it.isFinite() }
            ?: return CalibrationInput.Invalid(CalibrationError.NOT_A_NUMBER)
        return if (value in min..max) CalibrationInput.Valid(value) else CalibrationInput.Invalid(CalibrationError.OUT_OF_RANGE)
    }

    private val NUMBER = Regex("[+-]?(\\d+(\\.\\d*)?|\\.\\d+)")
}

/** The distance model for these values, or the default model when they are out of range. */
fun calibrationModel(txPower: Double, pathLossExponent: Double): RssiDistanceModel =
    if (CalibrationRules.isValid(txPower, pathLossExponent)) {
        RssiDistanceModel(txPower, pathLossExponent)
    } else {
        RssiDistanceModel()
    }
