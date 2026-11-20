package io.github.vincentmichael089.rssidepth.settings

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CalibrationRulesTest {
    private fun tx(text: String) = CalibrationRules.parseTxPower(text)
    private fun n(text: String) = CalibrationRules.parseExponent(text)

    @Test
    fun txPowerAcceptsTheWholeRangeIncludingEdges() {
        assertThat(tx("-59")).isEqualTo(CalibrationInput.Valid(-59.0))
        assertThat(tx("-100")).isEqualTo(CalibrationInput.Valid(-100.0))
        assertThat(tx("-20")).isEqualTo(CalibrationInput.Valid(-20.0))
        assertThat(tx(" -59,5 ")).isEqualTo(CalibrationInput.Valid(-59.5))
    }

    @Test
    fun txPowerRejectsOutOfRange() {
        for (text in listOf("-101", "-19.9", "0", "59", "-1000")) {
            assertThat(tx(text)).isEqualTo(CalibrationInput.Invalid(CalibrationError.OUT_OF_RANGE))
        }
    }

    @Test
    fun exponentAcceptsTheWholeRangeIncludingEdges() {
        assertThat(n("2")).isEqualTo(CalibrationInput.Valid(2.0))
        assertThat(n("1.5")).isEqualTo(CalibrationInput.Valid(1.5))
        assertThat(n("4.5")).isEqualTo(CalibrationInput.Valid(4.5))
        assertThat(n("2,7")).isEqualTo(CalibrationInput.Valid(2.7))
    }

    @Test
    fun exponentRejectsOutOfRange() {
        for (text in listOf("1.4", "4.6", "0", "-2", "10")) {
            assertThat(n(text)).isEqualTo(CalibrationInput.Invalid(CalibrationError.OUT_OF_RANGE))
        }
    }

    @Test
    fun junkIsNotANumber() {
        for (text in listOf("", " ", "-", "abc", "2.0.1", "NaN", "Infinity", "1e1", "--5", "2 m")) {
            assertThat(tx(text)).isEqualTo(CalibrationInput.Invalid(CalibrationError.NOT_A_NUMBER))
            assertThat(n(text)).isEqualTo(CalibrationInput.Invalid(CalibrationError.NOT_A_NUMBER))
        }
    }

    @Test
    fun pairValidityAndNonFiniteValues() {
        assertThat(CalibrationRules.isValid(-59.0, 2.0)).isTrue()
        assertThat(CalibrationRules.isValid(-59.0, 0.0)).isFalse()
        assertThat(CalibrationRules.isValid(Double.NaN, 2.0)).isFalse()
        assertThat(CalibrationRules.isValid(-59.0, Double.POSITIVE_INFINITY)).isFalse()
    }

    @Test
    fun presetsMatchTheirExponentOnly() {
        assertThat(CalibrationRules.presetFor(2.0)).isEqualTo(CalibrationPreset.OPEN_AIR)
        assertThat(CalibrationRules.presetFor(2.7)).isEqualTo(CalibrationPreset.INDOORS_RUBBLE)
        assertThat(CalibrationRules.presetFor(3.1)).isNull()
        assertThat(CalibrationPreset.OPEN_AIR.pathLossExponent).isEqualTo(2.0)
        assertThat(CalibrationPreset.INDOORS_RUBBLE.pathLossExponent).isEqualTo(2.7)
    }

    @Test
    fun defaultsAreMinus59AndTwo() {
        assertThat(AppSettings().txPower).isEqualTo(-59.0)
        assertThat(AppSettings().pathLossExponent).isEqualTo(2.0)
    }

    @Test
    fun storedValuesOutOfRangeOrMissingFallBackToDefaults() {
        assertThat(AppSettings.fromStored(-50.0, 3.0)).isEqualTo(AppSettings(-50.0, 3.0))
        assertThat(AppSettings.fromStored(null, null)).isEqualTo(AppSettings())
        assertThat(AppSettings.fromStored(5.0, 3.0)).isEqualTo(AppSettings(-59.0, 3.0))
        assertThat(AppSettings.fromStored(-50.0, Double.NaN)).isEqualTo(AppSettings(-50.0, 2.0))
    }

    @Test
    fun settingsBuildTheDistanceModel() {
        assertThat(AppSettings(-50.0, 3.0).model.distanceMeters(-80.0)).isWithin(1e-9).of(10.0)
    }
}
