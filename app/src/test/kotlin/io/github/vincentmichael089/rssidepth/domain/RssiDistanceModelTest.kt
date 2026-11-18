package io.github.vincentmichael089.rssidepth.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RssiDistanceModelTest {
    @Test
    fun rssiEqualToTxPowerIsOneMeter() {
        assertThat(RssiDistanceModel(-59.0, 2.0).distanceMeters(-59.0)!!).isWithin(1e-12).of(1.0)
    }

    @Test
    fun twentyDbWeakerIsTenTimesFartherAtExponentTwo() {
        assertThat(RssiDistanceModel(-59.0, 2.0).distanceMeters(-79.0)!!).isWithin(1e-9).of(10.0)
    }

    @Test
    fun higherExponentGivesShorterDistanceForSameRssi() {
        // 30 dB below txPower: n=3 -> 10 m, n=2 -> 10^1.5.
        assertThat(RssiDistanceModel(-50.0, 3.0).distanceMeters(-80.0)!!).isWithin(1e-9).of(10.0)
        assertThat(RssiDistanceModel(-50.0, 2.0).distanceMeters(-80.0)!!)
            .isWithin(1e-9).of(Math.pow(10.0, 1.5))
    }

    @Test
    fun strongerThanTxPowerIsUnderOneMeter() {
        assertThat(RssiDistanceModel(-59.0, 2.0).distanceMeters(-39.0)!!).isWithin(1e-12).of(0.1)
    }

    @Test
    fun invalidRssiIsRejected() {
        val model = RssiDistanceModel()
        assertThat(model.distanceMeters(Double.NaN)).isNull()
        assertThat(model.distanceMeters(Double.NEGATIVE_INFINITY)).isNull()
        assertThat(model.distanceMeters(0.0)).isNull()
        assertThat(model.distanceMeters(12.0)).isNull()
    }

    @Test
    fun negativeRssiNoLongerProducesNaN() {
        // Regression for the old a * pow(RSSI, b) bug with negative RSSI.
        assertThat(RssiDistanceModel().distanceMeters(-70.0)!!.isNaN()).isFalse()
    }

    @Test
    fun rssiAtIsInverseOfDistance() {
        val model = RssiDistanceModel(-55.0, 2.7)
        val rssi = model.rssiAt(7.5)!!
        assertThat(model.distanceMeters(rssi)!!).isWithin(1e-9).of(7.5)
        assertThat(model.rssiAt(0.0)).isNull()
        assertThat(model.rssiAt(-1.0)).isNull()
    }

    @Test(expected = IllegalArgumentException::class)
    fun zeroExponentIsRejected() {
        RssiDistanceModel(-59.0, 0.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun negativeExponentIsRejected() {
        RssiDistanceModel(-59.0, -2.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun positiveTxPowerIsRejected() {
        RssiDistanceModel(5.0, 2.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun nanTxPowerIsRejected() {
        RssiDistanceModel(Double.NaN, 2.0)
    }
}
