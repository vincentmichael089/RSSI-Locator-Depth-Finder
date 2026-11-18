package io.github.vincentmichael089.rssidepth.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.cos
import kotlin.math.hypot

class LocalProjectionTest {
    private val metersPerDegree = Math.toRadians(1.0) * LocalProjection.EARTH_RADIUS_M

    @Test
    fun referenceMapsToOrigin() {
        val p = LocalProjection(GeoPoint(10.0, 20.0)).toLocal(GeoPoint(10.0, 20.0))
        assertThat(p.east).isEqualTo(0.0)
        assertThat(p.north).isEqualTo(0.0)
    }

    @Test
    fun atEquatorOneDegreeIsAboutOneTenthOfAMillionMeters() {
        val p = LocalProjection(GeoPoint(0.0, 0.0)).toLocal(GeoPoint(1.0, 1.0))
        assertThat(p.east).isWithin(1e-6).of(metersPerDegree)
        assertThat(p.north).isWithin(1e-6).of(metersPerDegree)
    }

    @Test
    fun atPlus45LongitudeIsScaledByCosLat() {
        val p = LocalProjection(GeoPoint(45.0, 10.0)).toLocal(GeoPoint(45.001, 10.001))
        assertThat(p.east).isWithin(1e-6).of(0.001 * metersPerDegree * cos(Math.toRadians(45.0)))
        assertThat(p.north).isWithin(1e-6).of(0.001 * metersPerDegree)
    }

    @Test
    fun atMinus45SouthernHemisphereBehavesTheSame() {
        val p = LocalProjection(GeoPoint(-45.0, 10.0)).toLocal(GeoPoint(-45.001, 10.001))
        assertThat(p.east).isWithin(1e-6).of(0.001 * metersPerDegree * cos(Math.toRadians(45.0)))
        assertThat(p.north).isWithin(1e-6).of(-0.001 * metersPerDegree)
    }

    @Test
    fun acrossTheEquatorNorthChangesSign() {
        val projection = LocalProjection(GeoPoint(0.0005, 100.0))
        val p = projection.toLocal(GeoPoint(-0.0005, 100.0))
        assertThat(p.north).isWithin(1e-6).of(-0.001 * metersPerDegree)
        assertThat(p.east).isWithin(1e-9).of(0.0)
    }

    @Test
    fun acrossTheAntimeridianEastIsSmallAndPositive() {
        val projection = LocalProjection(GeoPoint(0.0, 179.9995))
        val p = projection.toLocal(GeoPoint(0.0, -179.9995))
        assertThat(p.east).isWithin(1e-6).of(0.001 * metersPerDegree)
    }

    @Test
    fun acrossTheAntimeridianWestIsNegative() {
        val projection = LocalProjection(GeoPoint(0.0, -179.9995))
        val p = projection.toLocal(GeoPoint(0.0, 179.9995))
        assertThat(p.east).isWithin(1e-6).of(-0.001 * metersPerDegree)
    }

    @Test
    fun roundTripThroughToGeoAcrossAntimeridian() {
        val projection = LocalProjection(GeoPoint(-30.0, 179.9999))
        val geo = projection.toGeo(LocalPoint(50.0, -20.0))
        assertThat(geo.longitude).isLessThan(0.0)
        val back = projection.toLocal(geo)
        assertThat(back.east).isWithin(1e-6).of(50.0)
        assertThat(back.north).isWithin(1e-6).of(-20.0)
    }

    @Test
    fun agreesWithHaversineForShortDistances() {
        for (lat in listOf(0.0, 45.0, -45.0, 60.0)) {
            val a = GeoPoint(lat, 12.0)
            val b = GeoPoint(lat + 0.0003, 12.0004)
            val local = LocalProjection(a).toLocal(b)
            val planar = hypot(local.east, local.north)
            val great = LocalProjection.haversine(a, b)
            assertThat(planar).isWithin(great * 1e-4).of(great)
        }
    }

    @Test
    fun haversineKnownValues() {
        assertThat(LocalProjection.haversine(GeoPoint(0.0, 0.0), GeoPoint(0.0, 0.0))).isEqualTo(0.0)
        assertThat(LocalProjection.haversine(GeoPoint(0.0, 0.0), GeoPoint(0.0, 1.0)))
            .isWithin(1e-6).of(metersPerDegree)
        // Across the antimeridian the short way is 0.001 degrees.
        assertThat(LocalProjection.haversine(GeoPoint(0.0, 179.9995), GeoPoint(0.0, -179.9995)))
            .isWithin(1e-6).of(0.001 * metersPerDegree)
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidLatitudeIsRejected() {
        GeoPoint(91.0, 0.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun nanLongitudeIsRejected() {
        GeoPoint(0.0, Double.NaN)
    }
}
