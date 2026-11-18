package io.github.vincentmichael089.rssidepth

import android.app.Application
import io.github.vincentmichael089.rssidepth.ui.map.configureOsmdroid

/** Configures osmdroid once, before any MapView exists, so every tile request has the user agent. */
class RssiDepthApp : Application() {
    override fun onCreate() {
        super.onCreate()
        configureOsmdroid(this)
    }
}
