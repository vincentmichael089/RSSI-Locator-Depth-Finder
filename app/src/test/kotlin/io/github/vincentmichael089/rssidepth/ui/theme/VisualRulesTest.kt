package io.github.vincentmichael089.rssidepth.ui.theme

import androidx.compose.ui.text.TextStyle
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/** Guards the "Visual design" rules in CLAUDE.md that a test can check. */
class VisualRulesTest {
    private val styles: List<TextStyle> = with(AppTypography) {
        listOf(
            displayLarge, displayMedium, displaySmall, headlineLarge, headlineMedium, headlineSmall,
            titleLarge, titleMedium, titleSmall, bodyLarge, bodyMedium, bodySmall, labelLarge, labelMedium, labelSmall,
        )
    }

    @Test
    fun atMostFourTextSizes() {
        assertThat(styles.map { it.fontSize.value }.toSet()).containsExactly(24f, 16f, 14f, 12f)
    }

    @Test
    fun atMostTwoWeights() {
        assertThat(styles.map { it.fontWeight!!.weight }.toSet()).containsExactly(400, 700)
    }

    @Test
    fun valueStylesAreBiggerThanTheirLabelStyles() {
        // Result depth = titleMedium, its label = bodyMedium (regular, secondary colour).
        assertThat(AppTypography.titleMedium.fontSize.value).isGreaterThan(AppTypography.bodyMedium.fontSize.value)
        assertThat(AppTypography.titleMedium.fontWeight!!.weight).isGreaterThan(AppTypography.bodyMedium.fontWeight!!.weight)
    }

    @Test
    fun tabularStyleTurnsOnEqualWidthDigits() {
        assertThat(AppTypography.titleMedium.tabular().fontFeatureSettings).isEqualTo("tnum")
    }

    private val uiSources = File("src/main/kotlin/io/github/vincentmichael089/rssidepth/ui").walkTopDown()
        .filter { it.isFile && it.extension == "kt" }.toList()

    @Test
    fun noAdHocTextSizesInComposables() {
        val offenders = uiSources.filter { it.name != "Theme.kt" }
            .filter { Regex("""fontSize\s*=|\b\d+(\.\d+)?\.sp\b""").containsMatchIn(it.readText()) }.map { it.name }
        assertThat(offenders).isEmpty()
    }

    @Test
    fun paddingAndSpacingStayOnTheFourEightGrid() {
        val grid = setOf(0.0, 4.0, 8.0, 12.0, 16.0, 24.0, 32.0, 48.0)
        val offenders = uiSources.flatMap { file ->
            file.readLines().withIndex().filter { (_, line) -> Regex("""\b(padding|spacedBy|absolutePadding)\(""").containsMatchIn(line) }
                .flatMap { (i, line) ->
                    Regex("""(\d+(?:\.\d+)?)\.dp""").findAll(line)
                        .filter { it.groupValues[1].toDouble() !in grid }
                        .map { "${file.name}:${i + 1}: ${line.trim()}" }.toList()
                }
        }
        assertThat(offenders).isEmpty()
    }

    @Test
    fun interactiveTargetsAreAtLeast56dpNot48() {
        val offenders = uiSources.flatMap { f ->
                f.readLines().withIndex()
                    .filter { (_, l) -> Regex("""(heightIn\(min = 4\d\.dp\)|size\(4\d\.dp\))""").containsMatchIn(l) }
                    .map { (i, l) -> "${f.name}:${i + 1}: ${l.trim()}" }
            }
        assertThat(offenders).isEmpty()
    }
}
