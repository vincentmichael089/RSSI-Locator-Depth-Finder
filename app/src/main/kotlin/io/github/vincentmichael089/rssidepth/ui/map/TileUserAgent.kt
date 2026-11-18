package io.github.vincentmichael089.rssidepth.ui.map

import io.github.vincentmichael089.rssidepth.BuildConfig

/**
 * The OSM tile usage policy requires a user agent that identifies the application. It contains
 * the app name, version and the public project URL, and nothing about the user or the device.
 */
object TileUserAgent {
    const val APP_NAME = "RssiDepthFinder"
    const val PROJECT_URL = "https://github.com/vincentmichael089/Android-RSSI-Distance-Estimator"

    /** "RssiDepthFinder/<versionName> (+<project url>)" */
    fun format(versionName: String): String {
        val version = versionName.replace(Regex("[^A-Za-z0-9._+-]"), "_").ifEmpty { "0" }
        return "$APP_NAME/$version (+$PROJECT_URL)"
    }

    /** The value used for every tile request, built from the real version name. */
    val current: String = format(BuildConfig.VERSION_NAME)
}
