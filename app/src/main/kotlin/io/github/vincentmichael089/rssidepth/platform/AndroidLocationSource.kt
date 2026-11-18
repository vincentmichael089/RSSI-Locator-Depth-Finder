package io.github.vincentmichael089.rssidepth.platform

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.GnssStatus
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import io.github.vincentmichael089.rssidepth.domain.GpsFix
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** GPS_PROVIDER only: no Fused provider, no Play Services, no network location. */
class AndroidLocationSource(context: Context) : LocationSource {
    private val appContext = context.applicationContext

    @SuppressLint("MissingPermission") // checked right below
    override fun fixes(): Flow<GpsFix> = callbackFlow {
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            close(SourceUnavailable.PermissionMissing(Manifest.permission.ACCESS_FINE_LOCATION))
            return@callbackFlow
        }
        val manager = appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        if (!manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            close(SourceUnavailable.Disabled("GPS"))
            return@callbackFlow
        }
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                toGpsFix(location.latitude, location.longitude, location.hasAccuracy(), location.accuracy)
                    ?.let { trySend(it) }
            }

            // Required on older API levels, where these have no default implementation.
            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit
        }
        try {
            manager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER, UPDATE_INTERVAL_MS, 0f, listener, Looper.getMainLooper(),
            )
        } catch (e: SecurityException) {
            close(SourceUnavailable.PermissionMissing(Manifest.permission.ACCESS_FINE_LOCATION))
            return@callbackFlow
        }
        awaitClose { manager.removeUpdates(listener) }
    }

    override fun satellites(): Flow<Int> = callbackFlow {
        val granted = ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N || !granted) {
            close()
            return@callbackFlow
        }
        val manager = appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val callback = gnssCallback { trySend(it) }
        try {
            register(manager, callback)
        } catch (e: SecurityException) {
            close()
            return@callbackFlow
        }
        awaitClose { unregister(manager, callback) }
    }

    @SuppressLint("MissingPermission") // permission checked by the caller
    @RequiresApi(Build.VERSION_CODES.N)
    private fun register(manager: LocationManager, callback: GnssStatus.Callback) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            manager.registerGnssStatusCallback(ContextCompat.getMainExecutor(appContext), callback)
        } else {
            @Suppress("DEPRECATION")
            manager.registerGnssStatusCallback(callback, Handler(Looper.getMainLooper()))
        }
    }

    @RequiresApi(Build.VERSION_CODES.N)
    private fun unregister(manager: LocationManager, callback: GnssStatus.Callback) {
        manager.unregisterGnssStatusCallback(callback)
    }

    @RequiresApi(Build.VERSION_CODES.N)
    private fun gnssCallback(onCount: (Int) -> Unit) = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) = onCount(status.satelliteCount)
    }

    private companion object {
        const val UPDATE_INTERVAL_MS = 1000L
    }
}
