package io.github.vincentmichael089.rssidepth.platform

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * BLE scan (BluetoothLeScanner) and Classic discovery at the same time, merged into one flow.
 * Only address, RSSI and the bonded flag are read from results; the advertisement payload is
 * ignored. No connection or pairing is ever attempted. Nothing here logs addresses.
 */
class AndroidBluetoothScanner(
    context: Context,
    private val pairedDevices: PairedDevices,
) : BluetoothScanner {
    private val appContext = context.applicationContext

    @SuppressLint("MissingPermission") // checked via missingPermission() before any scan call
    override fun scan(): Flow<ScannedDevice> = callbackFlow {
        missingPermission()?.let {
            close(SourceUnavailable.PermissionMissing(it))
            return@callbackFlow
        }
        val adapter = (appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
        if (adapter == null) {
            close(SourceUnavailable.NotSupported("Bluetooth"))
            return@callbackFlow
        }
        if (!adapter.isEnabled) {
            close(SourceUnavailable.Disabled("Bluetooth"))
            return@callbackFlow
        }
        val bonded = pairedDevices.bondedKeys()

        // BLE
        val bleCallback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val address = result.device.address ?: return
                trySend(ScannedDevice(address, result.rssi, address in bonded))
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                results.forEach { onScanResult(ScanSettings.CALLBACK_TYPE_ALL_MATCHES, it) }
            }
        }
        val leScanner = adapter.bluetoothLeScanner
        leScanner?.startScan(
            null,
            ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),
            bleCallback,
        )

        // Classic discovery, restarted when a round ends while we are still collecting.
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    BluetoothDevice.ACTION_FOUND -> {
                        val device = IntentCompat.getParcelableExtra(
                            intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java,
                        ) ?: return
                        val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE)
                        if (rssi == Short.MIN_VALUE) return
                        // Known-ness comes only from the opt-in bonded list: reading the bond state needs
                        // BLUETOOTH_CONNECT on Android 12+ and throws SecurityException without it.
                        val address = device.address ?: return
                        trySend(ScannedDevice(address, rssi.toInt(), address in bonded))
                    }
                    BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> runCatching { adapter.startDiscovery() }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        }
        // These are system broadcasts, so the receiver must be exported to receive them.
        ContextCompat.registerReceiver(appContext, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        if (adapter.isDiscovering) adapter.cancelDiscovery()
        adapter.startDiscovery()

        awaitClose {
            runCatching { leScanner?.stopScan(bleCallback) }
            runCatching { adapter.cancelDiscovery() }
            runCatching { appContext.unregisterReceiver(receiver) }
        }
    }

    /** The first required permission that is not granted, or null. */
    private fun missingPermission(): String? {
        val required = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.ACCESS_FINE_LOCATION)
        } else {
            listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        return required.firstOrNull {
            ContextCompat.checkSelfPermission(appContext, it) != PackageManager.PERMISSION_GRANTED
        }
    }
}
