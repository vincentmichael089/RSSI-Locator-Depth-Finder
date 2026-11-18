package io.github.vincentmichael089.rssidepth

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Guards the privacy rules in CLAUDE.md: the exact permission set, no backup, no logging. */
class ManifestTest {
    private val manifest = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        .newDocumentBuilder().parse(File("src/main/AndroidManifest.xml")).documentElement
    private val ns = "http://schemas.android.com/apk/res/android"

    private val permissions: Map<String, String?> = (0 until manifest.getElementsByTagName("uses-permission").length)
        .map { manifest.getElementsByTagName("uses-permission").item(it) as Element }
        .associate {
            it.getAttributeNS(ns, "name").removePrefix("android.permission.") to
                it.getAttributeNS(ns, "maxSdkVersion").ifEmpty { null }
        }

    @Test
    fun declaresExactlyTheAgreedPermissions() {
        assertThat(permissions.keys).containsExactly(
            "BLUETOOTH", "BLUETOOTH_ADMIN", "BLUETOOTH_SCAN", "BLUETOOTH_CONNECT",
            "ACCESS_FINE_LOCATION", "INTERNET",
        )
    }

    @Test
    fun legacyBluetoothPermissionsStopAtApi30() {
        assertThat(permissions["BLUETOOTH"]).isEqualTo("30")
        assertThat(permissions["BLUETOOTH_ADMIN"]).isEqualTo("30")
    }

    @Test
    fun scanPermissionDoesNotClaimNeverForLocation() {
        val text = File("src/main/AndroidManifest.xml").readText()
        assertThat(text).doesNotContain("usesPermissionFlags")
        assertThat(text).doesNotContain("neverForLocation\"")
    }

    @Test
    fun noPrivilegedCoarseOrBackgroundLocation() {
        assertThat(permissions.keys).containsNoneOf(
            "BLUETOOTH_PRIVILEGED", "ACCESS_COARSE_LOCATION", "ACCESS_BACKGROUND_LOCATION",
        )
    }

    @Test
    fun backupIsDisabled() {
        val app = manifest.getElementsByTagName("application").item(0) as Element
        assertThat(app.getAttributeNS(ns, "allowBackup")).isEqualTo("false")
    }

    @Test
    fun sourcesDoNotLogAnything() {
        val offenders = File("src/main").walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
            .filter { Regex("""\b(Log\.[dviwe]\(|println\(|Timber\.)""").containsMatchIn(it.readText()) }
            .map { it.name }.toList()
        assertThat(offenders).isEmpty()
    }

    /**
     * BLUETOOTH_CONNECT is opt-in only. Calls that need it (bond state, name, bonded list) may only
     * live in AndroidPairedDevices, which checks the permission first. Regression: reading
     * device.bondState in the scanner crashed the app on Android 16 on the first Classic result.
     */
    @Test
    fun connectPermissionApisOnlyInPairedDevices() {
        val offenders = File("src/main").walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name != "AndroidPairedDevices.kt" }
            .filter { Regex("""\.(bondState|getBondState\(|bondedDevices|name\b|alias\b)""").containsMatchIn(it.readText()) }
            .map { it.name }.toList()
        assertThat(offenders).isEmpty()
    }
}
