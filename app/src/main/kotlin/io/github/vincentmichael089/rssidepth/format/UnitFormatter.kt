package io.github.vincentmichael089.rssidepth.format

import java.util.Locale
import kotlin.math.abs

/**
 * Display length units. Everything inside the app is meters; units exist only at the UI edge.
 * Adding feet later means adding an entry here, nothing else in the domain or storage.
 */
enum class LengthUnit(val symbol: String, val metersPerUnit: Double) {
    METERS("m", 1.0),
}

/** The only place that turns meters into text. */
class UnitFormatter(
    val unit: LengthUnit = LengthUnit.METERS,
    private val locale: Locale = Locale.getDefault(),
) {
    /** "1.8 m" */
    fun format(meters: Double, decimals: Int = 1): String =
        number(meters, decimals, signed = false) + " " + unit.symbol

    /** "+1.0 m", "-0.5 m", "0.0 m" (never "-0.0"): for height offsets. */
    fun formatSigned(meters: Double, decimals: Int = 1): String =
        number(meters, decimals, signed = true) + " " + unit.symbol

    /** "+/-4 m" accuracy text. */
    fun formatAccuracy(meters: Double): String = "±" + format(meters, 0)

    /** "-6.200000, 106.800000": coordinates are not lengths, so no unit conversion. */
    fun formatLatLon(latitude: Double, longitude: Double): String =
        String.format(Locale.US, "%.6f, %.6f", latitude, longitude)

    /** Step for height offset steppers (0.5 m) expressed in meters. */
    val offsetStepMeters: Double = 0.5

    private fun number(meters: Double, decimals: Int, signed: Boolean): String {
        if (!meters.isFinite()) return "-"
        val value = meters / unit.metersPerUnit
        val text = String.format(locale, "%.${decimals}f", abs(value))
        val isZero = text.all { !it.isDigit() || it == '0' }
        val sign = when {
            value < 0 && !isZero -> "-"
            signed && value > 0 && !isZero -> "+"
            else -> ""
        }
        return sign + text
    }
}

/** Parses user input such as a height offset into meters. */
class LengthParser(val unit: LengthUnit = LengthUnit.METERS) {
    /**
     * Accepts "1.5", "1,5", "+1.5", "-0.5", optionally followed by the unit symbol.
     * Returns meters, or null for anything else (empty, NaN, infinity, junk).
     */
    fun parseMeters(input: String): Double? {
        var text = input.trim()
        if (text.endsWith(unit.symbol, ignoreCase = true)) text = text.dropLast(unit.symbol.length).trim()
        text = text.replace(',', '.')
        if (text.isEmpty() || !text.matches(NUMBER)) return null
        val value = text.toDoubleOrNull() ?: return null
        return if (value.isFinite()) value * unit.metersPerUnit else null
    }

    private companion object {
        val NUMBER = Regex("[+-]?(\\d+(\\.\\d*)?|\\.\\d+)")
    }
}
