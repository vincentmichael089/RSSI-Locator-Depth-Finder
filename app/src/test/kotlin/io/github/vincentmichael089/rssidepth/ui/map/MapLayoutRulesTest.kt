package io.github.vincentmichael089.rssidepth.ui.map

import com.google.common.truth.Truth.assertThat
import io.github.vincentmichael089.rssidepth.ui.capture.GpsStatus
import io.github.vincentmichael089.rssidepth.ui.capture.GpsUnavailableReason
import org.junit.Test

class MapLayoutRulesTest {
    @Test
    fun dotIsGreenOnlyUpToTenMeters() {
        assertThat(MapLayoutRules.GPS_GOOD_ACCURACY_METERS).isEqualTo(10.0)
        assertThat(MapLayoutRules.gpsDot(GpsStatus.Ready(4.0))).isEqualTo(GpsDot.GREEN)
        assertThat(MapLayoutRules.gpsDot(GpsStatus.Ready(10.0))).isEqualTo(GpsDot.GREEN)
        assertThat(MapLayoutRules.gpsDot(GpsStatus.Ready(10.1))).isEqualTo(GpsDot.AMBER)
        assertThat(MapLayoutRules.gpsDot(GpsStatus.Ready(23.0))).isEqualTo(GpsDot.AMBER)
    }

    @Test
    fun dotIsAmberWhileSearchingAndGreyWhenPausedOrOff() {
        assertThat(MapLayoutRules.gpsDot(GpsStatus.Searching(7))).isEqualTo(GpsDot.AMBER)
        assertThat(MapLayoutRules.gpsDot(GpsStatus.Searching(null))).isEqualTo(GpsDot.AMBER)
        assertThat(MapLayoutRules.gpsDot(GpsStatus.Paused)).isEqualTo(GpsDot.GREY)
        for (reason in GpsUnavailableReason.entries) {
            assertThat(MapLayoutRules.gpsDot(GpsStatus.Unavailable(reason))).isEqualTo(GpsDot.GREY)
        }
    }

    @Test
    fun legendKeepsItsTextOnNormalPhonesAndDropsItWhenCrowded() {
        assertThat(MapLayoutRules.legendFits(360f, 1.0f)).isTrue() // small phone
        assertThat(MapLayoutRules.legendFits(411f, 1.0f)).isTrue()
        assertThat(MapLayoutRules.legendFits(500f, 1.0f)).isTrue() // landscape half / tablet
        assertThat(MapLayoutRules.legendFits(360f, 1.3f)).isFalse() // larger font: dots only
        assertThat(MapLayoutRules.legendFits(360f, 2.0f)).isFalse()
        assertThat(MapLayoutRules.legendFits(300f, 1.0f)).isFalse() // narrow map
    }

    @Test
    fun largeFontOnAWideMapCanStillShowText() {
        assertThat(MapLayoutRules.legendFits(640f, 2.0f)).isTrue()
    }
}
