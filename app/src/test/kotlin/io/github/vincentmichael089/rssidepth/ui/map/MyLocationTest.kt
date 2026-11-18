package io.github.vincentmichael089.rssidepth.ui.map

import com.google.common.truth.Truth.assertThat
import io.github.vincentmichael089.rssidepth.domain.GeoPoint
import io.github.vincentmichael089.rssidepth.ui.capture.MyLocation
import org.junit.Test

class MyLocationTest {
    @Test
    fun buttonCentresOnTheLatestFix() {
        val loc = MyLocation(GeoPoint(-6.2, 106.8), 4.0)
        assertThat(myLocationAction(loc)).isEqualTo(MyLocationAction.Centre(GeoPoint(-6.2, 106.8)))
    }

    @Test
    fun buttonExplainsWhenThereIsNoFix() {
        assertThat(myLocationAction(null)).isEqualTo(MyLocationAction.NoFix)
    }

    @Test
    fun centringNeverZoomsOut() {
        assertThat(zoomForCentring(3.0)).isEqualTo(17.0)
        assertThat(zoomForCentring(18.5)).isEqualTo(18.5)
    }

    @Test
    fun accuracyCircleScalesWithMetersPerPixelAndHasAMinimum() {
        assertThat(accuracyRadiusPx(10.0, 0.5, 20f)).isWithin(1e-4f).of(20f)
        assertThat(accuracyRadiusPx(3.0, 0.5, 20f)).isEqualTo(20f) // 6 px, raised to the minimum
        assertThat(accuracyRadiusPx(50.0, 0.5, 20f)).isWithin(1e-4f).of(100f)
    }

    @Test
    fun accuracyCircleIsHiddenForInvalidScale() {
        assertThat(accuracyRadiusPx(5.0, 0.0, 20f)).isEqualTo(0f)
        assertThat(accuracyRadiusPx(5.0, Double.NaN, 20f)).isEqualTo(0f)
        assertThat(accuracyRadiusPx(Double.NaN, 1.0, 20f)).isEqualTo(0f)
    }
}
