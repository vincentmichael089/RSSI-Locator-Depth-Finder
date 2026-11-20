package io.github.vincentmichael089.rssidepth.ui.theme

import androidx.compose.ui.graphics.Color
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.pow

/** WCAG contrast of the colour pairs the map controls rely on, in both themes. */
class ContrastTest {
    private fun channel(c: Float): Double = if (c <= 0.03928f) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

    private fun luminance(c: Color) = 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)

    /** Contrast ratio of two opaque colours, 1..21. */
    private fun contrast(a: Color, b: Color): Double {
        val l1 = luminance(a)
        val l2 = luminance(b)
        return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
    }

    @Test
    fun compassNorthNeedleIsReadableOnTheTonalButtonInBothThemes() {
        for (scheme in listOf(LightColors, DarkColors)) {
            assertThat(contrast(scheme.error, scheme.secondaryContainer)).isAtLeast(4.5)
        }
    }

    @Test
    fun compassSouthNeedleAndTheCrosshairAreVisibleOnTheTonalButton() {
        for (scheme in listOf(LightColors, DarkColors)) {
            assertThat(contrast(scheme.onSurfaceVariant, scheme.secondaryContainer)).isAtLeast(4.5)
            assertThat(contrast(scheme.onSecondaryContainer, scheme.secondaryContainer)).isAtLeast(4.5)
        }
    }

    @Test
    fun followHeadingNeedleIsReadableOnThePrimaryContainer() {
        for (scheme in listOf(LightColors, DarkColors)) {
            assertThat(contrast(scheme.onPrimary, scheme.primary)).isAtLeast(4.5)
            // The south half is drawn at 65% alpha over the primary colour.
            val blended = Color(
                red = scheme.onPrimary.red * 0.65f + scheme.primary.red * 0.35f,
                green = scheme.onPrimary.green * 0.65f + scheme.primary.green * 0.35f,
                blue = scheme.onPrimary.blue * 0.65f + scheme.primary.blue * 0.35f,
            )
            assertThat(contrast(blended, scheme.primary)).isAtLeast(3.0)
        }
    }

    @Test
    fun progressButtonTextIsReadableOnBothTheEmptyAndTheFilledPart() {
        for (scheme in listOf(LightColors, DarkColors)) {
            // Empty part (primary container) and filled part (primary), each with its own text colour.
            assertThat(contrast(scheme.onPrimaryContainer, scheme.primaryContainer)).isAtLeast(4.5)
            assertThat(contrast(scheme.onPrimary, scheme.primary)).isAtLeast(4.5)
        }
    }

    @Test
    fun theFilledPartStandsOutFromTheEmptyPart() {
        for (scheme in listOf(LightColors, DarkColors)) {
            assertThat(contrast(scheme.primary, scheme.primaryContainer)).isAtLeast(3.0)
        }
    }

    @Test
    fun secondaryTextMeetsAaOnEverySurfaceItIsUsedOn() {
        for (scheme in listOf(LightColors, DarkColors)) {
            for (bg in listOf(scheme.surface, scheme.background, scheme.surfaceContainerHighest, scheme.secondaryContainer)) {
                assertThat(contrast(scheme.onSurfaceVariant, bg)).isAtLeast(4.5)
            }
        }
    }
}
