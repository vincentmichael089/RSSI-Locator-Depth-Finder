package io.github.vincentmichael089.rssidepth.ui.capture

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ProgressFillTest {
    @Test
    fun determinateFillsFromTheLeftUpToTheProgress() {
        assertThat(ProgressFill.determinate(0f)).isEqualTo(0f to 0f)
        assertThat(ProgressFill.determinate(0.45f)).isEqualTo(0f to 0.45f)
        assertThat(ProgressFill.determinate(1f)).isEqualTo(0f to 1f)
    }

    @Test
    fun determinateIsClampedAndNanSafe() {
        assertThat(ProgressFill.determinate(-0.5f)).isEqualTo(0f to 0f)
        assertThat(ProgressFill.determinate(1.7f)).isEqualTo(0f to 1f)
        assertThat(ProgressFill.determinate(Float.NaN)).isEqualTo(0f to 0f)
    }

    @Test
    fun sweepEntersAtTheLeftAndLeavesAtTheRight() {
        val (s0, e0) = ProgressFill.sweep(0f)
        assertThat(s0).isEqualTo(0f)
        assertThat(e0).isEqualTo(0f) // fully outside, nothing visible yet
        val (s1, e1) = ProgressFill.sweep(1f)
        assertThat(s1).isEqualTo(1f)
        assertThat(e1).isEqualTo(1f)
    }

    @Test
    fun sweepKeepsItsWidthInTheMiddleAndStaysInsideTheButton() {
        for (i in 0..20) {
            val (start, end) = ProgressFill.sweep(i / 20f)
            assertThat(start).isAtLeast(0f)
            assertThat(end).isAtMost(1f)
            assertThat(end).isAtLeast(start)
        }
        val (start, end) = ProgressFill.sweep(0.5f)
        assertThat(end - start).isWithin(1e-5f).of(0.35f)
    }
}
