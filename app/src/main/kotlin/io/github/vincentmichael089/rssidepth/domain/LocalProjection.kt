package io.github.vincentmichael089.rssidepth.domain

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/** WGS84 position in degrees. */
data class GeoPoint(val latitude: Double, val longitude: Double) {
    init {
        require(latitude in -90.0..90.0) { "latitude out of range: $latitude" }
        require(longitude in -180.0..180.0) { "longitude out of range: $longitude" }
    }
}

/** Position in meters in a local planar frame: east (x) and north (y) of the reference. */
data class LocalPoint(val east: Double, val north: Double)

/**
 * Equirectangular projection around [reference]: x = R * dLon * cos(lat0), y = R * dLat.
 * Accurate to well under a percent over the few hundred meters this app works with.
 */
class LocalProjection(val reference: GeoPoint) {
    private val cosLat0 = cos(Math.toRadians(reference.latitude))

    init {
        require(cosLat0 > 1e-9) { "reference is too close to a pole" }
    }

    fun toLocal(point: GeoPoint): LocalPoint {
        val dLat = Math.toRadians(point.latitude - reference.latitude)
        val dLon = Math.toRadians(normalizeLongitudeDelta(point.longitude - reference.longitude))
        return LocalPoint(
            east = EARTH_RADIUS_M * dLon * cosLat0,
            north = EARTH_RADIUS_M * dLat,
        )
    }

    fun toGeo(local: LocalPoint): GeoPoint {
        val lat = reference.latitude + Math.toDegrees(local.north / EARTH_RADIUS_M)
        val lon = reference.longitude + Math.toDegrees(local.east / (EARTH_RADIUS_M * cosLat0))
        return GeoPoint(lat.coerceIn(-90.0, 90.0), normalizeLongitude(lon))
    }

    companion object {
        /** Mean Earth radius in meters (IUGG). */
        const val EARTH_RADIUS_M = 6_371_008.8

        /** Great-circle distance in meters. */
        fun haversine(a: GeoPoint, b: GeoPoint): Double {
            val lat1 = Math.toRadians(a.latitude)
            val lat2 = Math.toRadians(b.latitude)
            val dLat = lat2 - lat1
            val dLon = Math.toRadians(b.longitude - a.longitude)
            val s1 = sin(dLat / 2)
            val s2 = sin(dLon / 2)
            val h = s1 * s1 + cos(lat1) * cos(lat2) * s2 * s2
            return 2 * EARTH_RADIUS_M * asin(sqrt(h.coerceIn(0.0, 1.0)))
        }

        /** Wraps a longitude difference in degrees into [-180, 180). */
        fun normalizeLongitudeDelta(deltaDegrees: Double): Double =
            deltaDegrees - 360.0 * floor((deltaDegrees + 180.0) / 360.0)

        /** Wraps a longitude in degrees into [-180, 180). */
        fun normalizeLongitude(degrees: Double): Double = normalizeLongitudeDelta(degrees)
    }
}
