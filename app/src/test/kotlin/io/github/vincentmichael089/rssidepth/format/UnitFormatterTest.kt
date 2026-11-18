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
        assertThat(en.format(Double.NaN)).isEqualTo("- m")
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
