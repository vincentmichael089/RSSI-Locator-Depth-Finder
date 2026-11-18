package io.github.vincentmichael089.rssidepth.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ReadingAggregatorTest {
    @Test
    fun medianOfOddCountIsMiddleValue() {
        assertThat(ReadingAggregator.medianRssi(listOf(-70, -60, -90))).isEqualTo(-70.0)
    }

    @Test
    fun medianOfEvenCountIsMeanOfMiddleTwo() {
        assertThat(ReadingAggregator.medianRssi(listOf(-80, -60, -70, -90))).isEqualTo(-75.0)
    }

    @Test
    fun medianIgnoresOutlier() {
        assertThat(ReadingAggregator.medianRssi(listOf(-65, -66, -64, -100, -65))).isEqualTo(-65.0)
    }

    @Test
    fun medianOfEmptyOrInvalidIsNull() {
        assertThat(ReadingAggregator.medianRssi(emptyList())).isNull()
        assertThat(ReadingAggregator.medianRssi(listOf(0, 5))).isNull()
        assertThat(ReadingAggregator.medianRssiDouble(listOf(Double.NaN))).isNull()
    }

    @Test
    fun invalidSamplesAreSkippedNotCounted() {
        assertThat(ReadingAggregator.medianRssiDouble(listOf(Double.NaN, -70.0, 0.0, -72.0))).isEqualTo(-71.0)
    }

    @Test
    fun medianPerDeviceDropsDevicesWithoutSamples() {
        val result = ReadingAggregator.medianRssiPerDevice(
            mapOf("a" to listOf(-60, -62, -64), "b" to emptyList()),
        )
        assertThat(result).containsExactly("a", -62.0)
    }

    @Test
    fun meanFixOfSingleFixIsThatFix() {
        val fix = GpsFix(GeoPoint(-6.2, 106.8), 4.0)
        val mean = ReadingAggregator.meanFix(listOf(fix))!!
        assertThat(mean.position.latitude).isWithin(1e-12).of(-6.2)
        assertThat(mean.position.longitude).isWithin(1e-12).of(106.8)
        assertThat(mean.accuracyMeters).isWithin(1e-9).of(4.0)
        assertThat(mean.sampleCount).isEqualTo(1)
    }

    @Test
    fun meanFixAveragesPositions() {
        val mean = ReadingAggregator.meanFix(
            listOf(
                GpsFix(GeoPoint(10.0000, 20.0000), 3.0),
                GpsFix(GeoPoint(10.0002, 20.0002), 3.0),
            ),
        )!!
        assertThat(mean.position.latitude).isWithin(1e-9).of(10.0001)
        assertThat(mean.position.longitude).isWithin(1e-9).of(20.0001)
    }

    @Test
    fun meanFixAccuracyIsRmsOfReportedWhenFixesAreTight() {
        val mean = ReadingAggregator.meanFix(
            listOf(GpsFix(GeoPoint(0.0, 0.0), 3.0), GpsFix(GeoPoint(0.0, 0.0), 4.0)),
        )!!
        assertThat(mean.accuracyMeters).isWithin(1e-9).of(Math.sqrt(12.5))
    }

    @Test
    fun meanFixAccuracyGrowsWithScatterBeyondReportedAccuracy() {
        // Two fixes about 22 m apart north-south, both claiming 1 m: scatter ~11 m dominates.
        val mean = ReadingAggregator.meanFix(
            listOf(GpsFix(GeoPoint(0.0, 0.0), 1.0), GpsFix(GeoPoint(0.0002, 0.0), 1.0)),
        )!!
        assertThat(mean.accuracyMeters).isWithin(0.05).of(11.1)
    }

    @Test
    fun meanFixWorksAcrossAntimeridian() {
        val mean = ReadingAggregator.meanFix(
            listOf(GpsFix(GeoPoint(0.0, 179.9999), 2.0), GpsFix(GeoPoint(0.0, -179.9999), 2.0)),
        )!!
        assertThat(Math.abs(mean.position.longitude)).isWithin(1e-9).of(180.0)
    }

    @Test
    fun meanFixOfEmptyIsNull() {
        assertThat(ReadingAggregator.meanFix(emptyList())).isNull()
    }

    @Test(expected = IllegalArgumentException::class)
    fun negativeAccuracyIsRejected() {
        GpsFix(GeoPoint(0.0, 0.0), -1.0)
    }
}
