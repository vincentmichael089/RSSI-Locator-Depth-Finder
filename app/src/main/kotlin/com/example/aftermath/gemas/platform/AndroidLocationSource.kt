package com.example.aftermath.gemas.platform

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import com.example.aftermath.gemas.domain.GpsFix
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

    private companion object {
        const val UPDATE_INTERVAL_MS = 1000L
    }
}
