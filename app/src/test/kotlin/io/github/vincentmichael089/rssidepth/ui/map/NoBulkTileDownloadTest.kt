package io.github.vincentmichael089.rssidepth.ui.map

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/**
 * The public OSM tile servers forbid bulk downloading and prefetching. osmdroid enforces that
 * (TileSourcePolicyException) and the app must not work around it: only tiles the user actually
 * views are cached, passively.
 */
class NoBulkTileDownloadTest {
    private val forbidden = listOf("CacheManager", "downloadArea", "downloadAreaAsync", "possibleTilesInArea", "TileSourcePolicy")

    @Test
    fun mainSourcesNeverReferenceABulkDownloadApi() {
        val offenders = File("src/main").walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
            .flatMap { f -> forbidden.filter { it in f.readText() }.map { "${f.name}: $it" } }
            .toList()
        assertThat(offenders).isEmpty()
    }

    @Test
    fun theTileCacheIsAboutTwoHundredMegabytes() {
        assertThat(TILE_CACHE_MAX_BYTES).isEqualTo(200L * 1024 * 1024)
        assertThat(TILE_CACHE_TRIM_BYTES).isEqualTo(180L * 1024 * 1024)
        assertThat(TILE_CACHE_TRIM_BYTES).isLessThan(TILE_CACHE_MAX_BYTES)
    }
}
