package io.github.vincentmichael089.rssidepth.format

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.util.Locale

class UnitFormatterTest {
    private val en = UnitFormatter(LengthUnit.METERS, Locale.US)
    private val id = UnitFormatter(LengthUnit.METERS, Locale.forLanguageTag("id-ID"))

    @Test
    fun formatsMetersWithOneDecimal() {
        assertThat(en.format(1.84)).isEqualTo("1.8 m")
        assertThat(en.format(12.0)).isEqualTo("12.0 m")
    }

    @Test
    fun usesLocaleDecimalSeparator() {
        assertThat(id.format(1.84)).isEqualTo("1,8 m")
    }

    @Test
    fun signedFormatShowsPlusMinusAndNeverNegativeZero() {
        assertThat(en.formatSigned(1.0)).isEqualTo("+1.0 m")
        assertThat(en.formatSigned(-0.5)).isEqualTo("-0.5 m")
        assertThat(en.formatSigned(0.0)).isEqualTo("0.0 m")
        assertThat(en.formatSigned(-0.01)).isEqualTo("0.0 m")
    }

    @Test
    fun nonFiniteShowsDash() {
        assertThat(en.format(Double.NaN)).isEqualTo("-")
    }

    @Test
    fun accuracyHasNoDecimals() {
        assertThat(en.formatAccuracy(4.4)).isEqualTo("±4 m")
    }

    @Test
    fun stepIsHalfAMeter() {
        assertThat(en.offsetStepMeters).isEqualTo(0.5)
    }
}

class KilometerFormatTest {
    private val en = UnitFormatter(LengthUnit.METERS, Locale.US)

    @Test
    fun switchesToKilometersFromOneThousandMeters() {
        assertThat(en.format(999.0)).isEqualTo("999.0 m")
        assertThat(en.format(1000.0)).isEqualTo("1.0 km")
        assertThat(en.format(2_000_000.0)).isEqualTo("2000 km")
    }

    @Test
    fun roundingIsDoneBeforeChoosingTheUnit() {
        assertThat(en.format(999.96)).isEqualTo("1.0 km")
        assertThat(en.format(999.96, 0)).isEqualTo("1 km")
    }

    @Test
    fun kilometerDecimalsAreSensible() {
        assertThat(en.format(1840.0)).isEqualTo("1.8 km")
        assertThat(en.format(12_400.0)).isEqualTo("12.4 km")
        assertThat(en.format(123_456.0)).isEqualTo("123 km")
        assertThat(en.formatAccuracy(2500.0)).isEqualTo("\u00B13 km")
    }

    @Test
    fun negativeKilometersKeepTheirSign() {
        assertThat(en.formatSigned(-1500.0)).isEqualTo("-1.5 km")
        assertThat(en.formatSigned(2500.0)).isEqualTo("+2.5 km")
    }

    @Test
    fun scaleLengthsHaveNoTrailingZerosAndNeverFiveDigitMeters() {
        assertThat(en.formatScale(0.2)).isEqualTo("0.2 m")
        assertThat(en.formatScale(1.0)).isEqualTo("1 m")
        assertThat(en.formatScale(50.0)).isEqualTo("50 m")
        assertThat(en.formatScale(500.0)).isEqualTo("500 m")
        assertThat(en.formatScale(1000.0)).isEqualTo("1 km")
        assertThat(en.formatScale(2000.0)).isEqualTo("2 km")
        assertThat(en.formatScale(2_000_000.0)).isEqualTo("2000 km")
        assertThat(en.formatScale(5000.0)).isEqualTo("5 km")
    }

    @Test
    fun scaleOfInvalidInputIsADash() {
        assertThat(en.formatScale(0.0)).isEqualTo("-")
        assertThat(en.formatScale(Double.NaN)).isEqualTo("-")
    }

    @Test
    fun scaleUsesTheLocaleDecimalSeparator() {
        val id = UnitFormatter(LengthUnit.METERS, Locale.forLanguageTag("id-ID"))
        assertThat(id.formatScale(0.5)).isEqualTo("0,5 m")
    }
}

class LengthParserTest {
    private val parser = LengthParser()

    @Test
    fun parsesPlainAndSignedNumbers() {
        assertThat(parser.parseMeters("1.5")).isEqualTo(1.5)
        assertThat(parser.parseMeters("+1.5")).isEqualTo(1.5)
        assertThat(parser.parseMeters("-0.5")).isEqualTo(-0.5)
        assertThat(parser.parseMeters(".5")).isEqualTo(0.5)
    }

    @Test
    fun acceptsCommaDecimalAndUnitSuffixAndSpaces() {
        assertThat(parser.parseMeters(" 2,5 m ")).isEqualTo(2.5)
        assertThat(parser.parseMeters("3M")).isEqualTo(3.0)
    }

    @Test
    fun rejectsJunk() {
        assertThat(parser.parseMeters("")).isNull()
        assertThat(parser.parseMeters("abc")).isNull()
        assertThat(parser.parseMeters("NaN")).isNull()
        assertThat(parser.parseMeters("Infinity")).isNull()
        assertThat(parser.parseMeters("1.2.3")).isNull()
        assertThat(parser.parseMeters("1e400")).isNull()
        assertThat(parser.parseMeters("--1")).isNull()
    }

    @Test
    fun roundTripsFormatterOutput() {
        val f = UnitFormatter(LengthUnit.METERS, Locale.US)
        assertThat(parser.parseMeters(f.formatSigned(-1.5))).isEqualTo(-1.5)
    }
}

class CoordinateFormatTest {
    @Test
    fun latLonUsesDotsAndSixDecimalsInAnyLocale() {
        val f = UnitFormatter(LengthUnit.METERS, Locale.forLanguageTag("id-ID"))
        assertThat(f.formatLatLon(-6.2, 106.8)).isEqualTo("-6.200000, 106.800000")
    }
}

class UncertaintyFormatTest {
    private val en = UnitFormatter(LengthUnit.METERS, Locale.US)

    @Test
    fun showsValueWithOneDecimalUncertainty() {
        assertThat(en.formatWithUncertainty(3.2, 0.8)).isEqualTo("3.2 m \u00B1 0.8")
        assertThat(en.formatWithUncertainty(1.84, 0.26)).isEqualTo("1.8 m \u00B1 0.3")
    }

    @Test
    fun usesTheLocaleSeparatorForBothNumbers() {
        val id = UnitFormatter(LengthUnit.METERS, Locale.forLanguageTag("id-ID"))
        assertThat(id.formatWithUncertainty(3.2, 0.8)).isEqualTo("3,2 m \u00B1 0,8")
    }

    @Test
    fun omitsAnUncertaintyThatRoundsToZeroOrIsInvalid() {
        assertThat(en.formatWithUncertainty(3.2, 0.04)).isEqualTo("3.2 m")
        assertThat(en.formatWithUncertainty(3.2, 0.0)).isEqualTo("3.2 m")
        assertThat(en.formatWithUncertainty(3.2, Double.NaN)).isEqualTo("3.2 m")
        assertThat(en.formatWithUncertainty(Double.NaN, 1.0)).isEqualTo("-")
    }

    @Test
    fun largeValuesFallBackToThePlainValue() {
        assertThat(en.formatWithUncertainty(2500.0, 300.0)).isEqualTo("2.5 km")
    }

    @Test
    fun negativeValuesKeepTheirSign() {
        assertThat(en.formatWithUncertainty(-0.6, 0.5)).isEqualTo("-0.6 m \u00B1 0.5")
    }
}

class SpokenFormatTest {
    private val en = UnitFormatter(LengthUnit.METERS, Locale.US)

    @Test
    fun spokenValueWithUncertainty() {
        assertThat(en.formatSpoken(2.5, 2.4)).isEqualTo("2.5 meters plus or minus 2.4")
    }

    @Test
    fun spokenValueWithoutAnUncertaintyThatRoundsToZero() {
        assertThat(en.formatSpoken(2.5, 0.02)).isEqualTo("2.5 meters")
        assertThat(en.formatSpoken(2.5, Double.NaN)).isEqualTo("2.5 meters")
    }

    @Test
    fun spokenInvalidValueIsEmpty() {
        assertThat(en.formatSpoken(Double.NaN, 1.0)).isEqualTo("")
    }
}

class UnitFormatterFeetTest {
    private val ft = UnitFormatter(LengthUnit.FEET, Locale.US)

    @Test
    fun convertsMetersToFeetAtTheEdge() {
        assertThat(ft.format(1.0)).isEqualTo("3.3 ft")
        assertThat(ft.format(1.8)).isEqualTo("5.9 ft")
        assertThat(ft.formatSigned(-0.5)).isEqualTo("-1.6 ft")
    }

    @Test
    fun uncertaintyAccuracyAndSpokenUseFeet() {
        assertThat(ft.formatWithUncertainty(3.2, 0.8)).isEqualTo("10.5 ft ± 2.6")
        assertThat(ft.formatAccuracy(4.0)).isEqualTo("±13 ft")
        assertThat(ft.formatSpoken(2.5, 2.4)).isEqualTo("8.2 feet plus or minus 7.9")
    }

    @Test
    fun scaleBarUsesFeetAndMiles() {
        assertThat(ft.formatScale(MapMath50ft)).isEqualTo("50 ft")
        assertThat(ft.formatScale(2.0 * 5280 * 0.3048)).isEqualTo("2 mi")
    }

    @Test
    fun bigValuesSwitchToMilesNotKilometers() {
        assertThat(ft.format(1609.344)).isEqualTo("1.0 mi")
        assertThat(ft.format(1609.344)).doesNotContain("km")
    }

    @Test
    fun guideLengthIsRoundedForPeople() {
        assertThat(ft.formatApprox(15.0)).isEqualTo("50 ft")
        assertThat(UnitFormatter(LengthUnit.METERS, Locale.US).formatApprox(15.0)).isEqualTo("15 m")
    }

    @Test
    fun parserReadsFeetBackToMeters() {
        assertThat(LengthParser(LengthUnit.FEET).parseMeters("10 ft")).isWithin(1e-9).of(3.048)
    }

    private companion object {
        const val MapMath50ft = 50 * 0.3048
    }
}
