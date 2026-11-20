package io.github.vincentmichael089.rssidepth.format

import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow

/**
 * Display length units. Everything inside the app is meters; units exist only at the UI edge.
 * [spoken] is the plural unit name for screen readers ("meters"). From [bigThreshold] of the unit
 * up, lengths are shown in the big unit ([bigSymbol], 1000 m is 1 km, 5280 ft is 1 mi).
 */
enum class LengthUnit(
    val symbol: String,
    val metersPerUnit: Double,
    val spoken: String,
    val bigSymbol: String,
    val bigThreshold: Double,
) {
    METERS("m", 1.0, "meters", "km", 1000.0),
    FEET("ft", 0.3048, "feet", "mi", 5280.0),
}

/** The only place that turns meters into text. */
class UnitFormatter(
    val unit: LengthUnit = LengthUnit.METERS,
    private val locale: Locale = Locale.getDefault(),
) {
    /** "1.8 m", or "1.8 km" from 1000 m up. */
    fun format(meters: Double, decimals: Int = 1): String = withUnit(meters, decimals, signed = false)

    /** "+1.0 m", "-0.5 m", "0.0 m" (never "-0.0"): for height offsets. */
    fun formatSigned(meters: Double, decimals: Int = 1): String = withUnit(meters, decimals, signed = true)

    /**
     * "3.2 m ± 0.8": a value with its uncertainty, one decimal each. The uncertainty is omitted
     * when it rounds to zero, and the plain value is used from 1000 m up.
     */
    fun formatWithUncertainty(meters: Double, uncertaintyMeters: Double): String {
        if (!meters.isFinite() || !uncertaintyMeters.isFinite()) return format(meters)
        val unc = abs(uncertaintyMeters) / unit.metersPerUnit
        val value = format(meters)
        if (abs(meters) >= unit.bigThreshold || roundTo(unc, 1) <= 0.0) return value
        return value + " \u00B1 " + String.format(locale, "%.1f", unc)
    }

    /**
     * For screen readers: "2.5 meters plus or minus 2.4". The uncertainty part is left out when it
     * rounds to zero; kilometers are not spelled out (the value uses [format]).
     */
    fun formatSpoken(meters: Double, uncertaintyMeters: Double): String {
        if (!meters.isFinite()) return ""
        val unc = if (uncertaintyMeters.isFinite()) abs(uncertaintyMeters) / unit.metersPerUnit else 0.0
        val value = abs(meters) / unit.metersPerUnit
        if (value >= unit.bigThreshold) return format(meters)
        val number = String.format(locale, "%.1f", meters / unit.metersPerUnit)
        val plusMinus = if (roundTo(unc, 1) > 0.0) " plus or minus " + String.format(locale, "%.1f", unc) else ""
        return number + " " + unit.spoken + plusMinus
    }

    /** "+/-4 m" accuracy text. */
    fun formatAccuracy(meters: Double): String = "\u00B1" + format(meters, 0)

    /**
     * Round scale-bar and grid lengths (1, 2, 5 times a power of ten): "0.5 m", "50 m", "2 km",
     * never "2000000 m" and never trailing zeros.
     */
    fun formatScale(meters: Double): String {
        if (!meters.isFinite() || meters <= 0.0) return "-"
        val value = meters / unit.metersPerUnit
        return if (value >= unit.bigThreshold) {
            trimmed(value / unit.bigThreshold, 1) + " " + unit.bigSymbol
        } else {
            trimmed(value, 1) + " " + unit.symbol
        }
    }

    /**
     * A rounded length for plain-language guidance: "15 m" or "50 ft". Rounds to the nearest 5 in
     * the display unit, so 15 m reads "about 50 ft" instead of "49.2 ft".
     */
    fun formatApprox(meters: Double): String {
        if (!meters.isFinite()) return "-"
        val rounded = Math.round(meters / unit.metersPerUnit / 5.0) * 5.0
        return String.format(locale, "%.0f", rounded) + " " + unit.symbol
    }

    /** "-6.200000, 106.800000": coordinates are not lengths, so no unit conversion. */
    fun formatLatLon(latitude: Double, longitude: Double): String =
        String.format(Locale.US, "%.6f, %.6f", latitude, longitude)

    /** Step for height offset steppers (0.5 m) expressed in meters. */
    val offsetStepMeters: Double = 0.5

    private fun withUnit(meters: Double, decimals: Int, signed: Boolean): String {
        if (!meters.isFinite()) return "-"
        val value = meters / unit.metersPerUnit
        // Round first so 999.96 m with one decimal becomes "1.0 km", not "1000.0 m".
        val rounded = roundTo(abs(value), decimals)
        return if (rounded >= unit.bigThreshold) {
            val km = abs(value) / unit.bigThreshold
            val kmDecimals = if (decimals == 0 || km >= 100) 0 else 1
            signText(value, signed, String.format(locale, "%.${kmDecimals}f", km)) + " " + unit.bigSymbol
        } else {
            signText(value, signed, String.format(locale, "%.${decimals}f", abs(value))) + " " + unit.symbol
        }
    }

    /** Applies the sign; a value that rounds to zero is shown without one. */
    private fun signText(value: Double, signed: Boolean, digits: String): String {
        val isZero = digits.all { !it.isDigit() || it == '0' }
        return when {
            value < 0 && !isZero -> "-$digits"
            signed && value > 0 && !isZero -> "+$digits"
            else -> digits
        }
    }

    private fun trimmed(value: Double, maxDecimals: Int): String {
        val text = String.format(locale, "%.${maxDecimals}f", value)
        val sep = text.indexOfFirst { !it.isDigit() }
        if (sep < 0) return text
        val fraction = text.substring(sep + 1)
        return if (fraction.all { it == '0' }) text.substring(0, sep) else text
    }

    private fun roundTo(v: Double, decimals: Int): Double {
        val f = 10.0.pow(decimals)
        return Math.round(v * f) / f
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
