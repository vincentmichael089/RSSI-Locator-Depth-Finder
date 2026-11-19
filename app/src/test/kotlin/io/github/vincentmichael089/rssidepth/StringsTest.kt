package io.github.vincentmichael089.rssidepth

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/** Counts in user-visible text must use plural resources, never "device(s)". */
class StringsTest {
    private val strings = File("src/main/res/values/strings.xml").readText()

    @Test
    fun noPluralPlaceholdersLikeDeviceS() {
        assertThat(Regex("""\w\(s\)""").findAll(strings).map { it.value }.toList()).isEmpty()
    }

    @Test
    fun everyPluralHasOneAndOther() {
        val plurals = Regex("""<plurals name="(\w+)">(.*?)</plurals>""", RegexOption.DOT_MATCHES_ALL).findAll(strings).toList()
        assertThat(plurals).isNotEmpty()
        plurals.forEach {
            assertThat(it.groupValues[2]).contains("quantity=\"one\"")
            assertThat(it.groupValues[2]).contains("quantity=\"other\"")
        }
    }

    @Test
    fun countedMessagesAreDefinedAsPlurals() {
        listOf("point_row_captured", "warning_device_lost", "result_unlocated", "phrase_devices", "phrase_points", "result_group_geometry", "gps_ov_searching_sats", "point_row_scanning")
            .forEach { assertThat(strings).contains("<plurals name=\"$it\">") }
    }
}
