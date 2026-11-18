package io.github.vincentmichael089.rssidepth.ui.capture

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat

/** Which runtime permissions each feature needs. Requested only when the user taps the feature. */
object Permissions {
    private const val API_S = 31

    fun forCapture(sdkInt: Int): List<String> = buildList {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        if (sdkInt >= API_S) add(Manifest.permission.BLUETOOTH_SCAN)
    }

    /** Location only: lets the GPS warm up before the first capture. */
    fun forLocation(): List<String> = listOf(Manifest.permission.ACCESS_FINE_LOCATION)

    fun forKnownDevices(sdkInt: Int): List<String> =
        if (sdkInt >= API_S) listOf(Manifest.permission.BLUETOOTH_CONNECT) else emptyList()

    fun missing(context: Context, permissions: List<String>): List<String> =
        permissions.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
}
