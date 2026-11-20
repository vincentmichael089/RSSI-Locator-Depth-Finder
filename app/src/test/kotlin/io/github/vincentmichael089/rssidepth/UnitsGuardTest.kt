package io.github.vincentmichael089.rssidepth

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/**
 * Guards the Units rule in CLAUDE.md: lengths are turned into text only by UnitFormatter, so the
 * meters/feet setting switches everything. No unit symbol or word may hide in UI code or strings.
 */
class UnitsGuardTest {
    private val unitWord = Regex("""\b(m|km|ft|mi|meters?|metres?|feet|foot|miles?)\b""", RegexOption.IGNORE_CASE)

    @Test
    fun kotlinSourcesHaveNoUnitTextOutsideTheFormatter() {
        val offenders = File("src/main").walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name != "UnitFormatter.kt" }
            .flatMap { file ->
                file.readLines().withIndex()
                    .filter { (_, line) -> !line.trimStart().startsWith("//") && !line.trimStart().startsWith("*") && !line.trimStart().startsWith("/*") }
                    // String literals only; the code and the comments are not user-visible text.
                    .filter { (_, line) -> Regex(""""[^"]*"""").findAll(line).any { unitWord.containsMatchIn(it.value) } }
                    .map { (i, line) -> "${file.name}:${i + 1}: ${line.trim()}" }
            }.toList()
        assertThat(offenders).isEmpty()
    }

    /**
     * Strings must not carry a length with a unit ("15 m") or a unit word. The calibration texts
     * are the one exception: "1 m" there is the fixed physical distance of the calibration
     * procedure, not a displayed result.
     */
    @Test
    fun stringResourcesHaveNoHardCodedLengths() {
        val strings = File("src/main/res/values/strings.xml").readText()
        val offenders = Regex("""<string name="(\w+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL).findAll(strings)
            .filter { !it.groupValues[1].startsWith("calibration_") && !it.groupValues[1].startsWith("units_") }
            .filter { unitWord.containsMatchIn(it.groupValues[2]) }
            .map { it.groupValues[1] }.toList()
        assertThat(offenders).isEmpty()
    }

    @Test
    fun guideLengthComesFromTheFormatter() {
        val strings = File("src/main/res/values/strings.xml").readText()
        val guide = Regex("""name="guide_2">([^<]*)</string>""").find(strings)!!.groupValues[1]
        assertThat(guide).contains("%1\$s")
    }
}
