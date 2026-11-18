package io.github.vincentmichael089.rssidepth.ui.capture

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CollapseTest {
    @Test
    fun collapsesOnlyOnPhonesWithAResult() {
        assertThat(shouldCollapsePoints(compact = true, hasResult = true)).isTrue()
        assertThat(shouldCollapsePoints(compact = true, hasResult = false)).isFalse()
        assertThat(shouldCollapsePoints(compact = false, hasResult = true)).isFalse()
        assertThat(shouldCollapsePoints(compact = false, hasResult = false)).isFalse()
    }

    @Test
    fun worstAccuracyIsTheLargestRecordedValue() {
        val points = listOf(
            PointState(accuracyMeters = 3.0),
            PointState(),
            PointState(accuracyMeters = 8.5),
        )
        assertThat(worstAccuracy(points)).isEqualTo(8.5)
        assertThat(worstAccuracy(List(3) { PointState() })).isNull()
    }
}
