package io.github.vincentmichael089.rssidepth.platform

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/** Bonded devices, readable only after opt-in (and BLUETOOTH_CONNECT on Android 12+). */
class AndroidPairedDevices(context: Context) : PairedDevices {
    private val appContext = context.applicationContext

    @Volatile
    private var optedIn = false

    override fun setOptIn(enabled: Boolean) {
        optedIn = enabled
    }

    @SuppressLint("MissingPermission") // checked in canRead()
    override fun bondedKeys(): Set<String> {
        if (!optedIn || !canRead()) return emptySet()
        val adapter = (appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
            ?: return emptySet()
        return try {
            adapter.bondedDevices.orEmpty().map { it.address }.toSet()
        } catch (e: SecurityException) {
            emptySet()
        }
    }

    private fun canRead(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED
}
