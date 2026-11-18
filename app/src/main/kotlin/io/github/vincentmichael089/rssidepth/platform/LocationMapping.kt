package io.github.vincentmichael089.rssidepth.platform

import io.github.vincentmichael089.rssidepth.domain.GeoPoint
import io.github.vincentmichael089.rssidepth.domain.GpsFix

/** Pure conversion from platform location values to a domain fix; null when unusable. */
internal fun toGpsFix(latitude: Double, longitude: Double, hasAccuracy: Boolean, accuracy: Float): GpsFix? {
    if (!latitude.isFinite() || !longitude.isFinite()) return null
    if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return null
    val acc = if (hasAccuracy && accuracy.isFinite() && accuracy >= 0f) accuracy.toDouble() else UNKNOWN_ACCURACY_M
    return GpsFix(GeoPoint(latitude, longitude), acc)
}

/** Assumed accuracy when the platform reports none: deliberately pessimistic. */
internal const val UNKNOWN_ACCURACY_M = 100.0

/** Normalises radians from SensorManager.getOrientation into 0 until 360 degrees. */
internal fun azimuthToDegrees(azimuthRadians: Float): Float {
    val deg = Math.toDegrees(azimuthRadians.toDouble()).toFloat()
    return ((deg % 360f) + 360f) % 360f
}
