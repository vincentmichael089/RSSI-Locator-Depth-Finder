package io.github.vincentmichael089.rssidepth.ui.map

import com.google.common.truth.Truth.assertThat
import io.github.vincentmichael089.rssidepth.BuildConfig
import org.junit.Test
import java.io.File

class TileUserAgentTest {
    @Test
    fun formatIsAppNameVersionAndProjectUrl() {
        assertThat(TileUserAgent.format("1.0")).isEqualTo(
            "RssiDepthFinder/1.0 (+https://github.com/vincentmichael089/Android-RSSI-Distance-Estimator)",
        )
    }

    @Test
    fun currentUsesTheRealVersionName() {
        assertThat(TileUserAgent.current).isEqualTo(TileUserAgent.format(BuildConfig.VERSION_NAME))
        assertThat(TileUserAgent.current).startsWith("RssiDepthFinder/${BuildConfig.VERSION_NAME} (+https://")
    }

    @Test
    fun oddVersionNamesStayHeaderSafe() {
        assertThat(TileUserAgent.format("1.0 beta/2")).isEqualTo(
            "RssiDepthFinder/1.0_beta_2 (+https://github.com/vincentmichael089/Android-RSSI-Distance-Estimator)",
        )
        assertThat(TileUserAgent.format("")).startsWith("RssiDepthFinder/0 ")
    }

    @Test
    fun containsNoPackageNameOrPersonalData() {
        assertThat(TileUserAgent.current).doesNotContain(BuildConfig.APPLICATION_ID)
    }

    @Test
    fun theUserAgentIsOnlyEverSetFromTileUserAgent() {
        val setters = File("src/main").walkTopDown().filter { it.isFile && it.extension == "kt" }
            .flatMap { f -> f.readLines().filter { "userAgentValue" in it && "=" in it }.map { f.name to it.trim() } }
            .toList()
        assertThat(setters.map { it.second }).containsExactly("config.userAgentValue = TileUserAgent.current")
    }

    @Test
    fun applicationConfiguresOsmdroidBeforeAnyMapView() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertThat(manifest).contains("android:name=\".RssiDepthApp\"")
        assertThat(File("src/main/kotlin/io/github/vincentmichael089/rssidepth/RssiDepthApp.kt").readText())
            .contains("configureOsmdroid(this)")
    }
}
