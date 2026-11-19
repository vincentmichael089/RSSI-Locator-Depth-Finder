package io.github.vincentmichael089.rssidepth.ui.capture

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PointListFormatTest {
    @Test
    fun oneTwoAndThreePoints() {
        assertThat(joinPointNumbers(listOf(2), "and")).isEqualTo("2")
        assertThat(joinPointNumbers(listOf(1, 2), "and")).isEqualTo("1 and 2")
        assertThat(joinPointNumbers(listOf(1, 2, 3), "and")).isEqualTo("1, 2 and 3")
    }

    @Test
    fun ordersAndDeduplicates() {
        assertThat(joinPointNumbers(listOf(3, 1, 3, 2), "and")).isEqualTo("1, 2 and 3")
    }

    @Test
    fun usesTheGivenWordForOtherLanguages() {
        assertThat(joinPointNumbers(listOf(1, 3), "dan")).isEqualTo("1 dan 3")
    }

    @Test
    fun emptyGivesAnEmptyString() {
        assertThat(joinPointNumbers(emptyList(), "and")).isEqualTo("")
    }
}
