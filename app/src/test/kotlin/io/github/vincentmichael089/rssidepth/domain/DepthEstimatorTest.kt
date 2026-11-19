package io.github.vincentmichael089.rssidepth.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.hypot
import kotlin.math.sqrt

class DepthEstimatorTest { // flat ground; also the regression baseline for the height-offset change
    private val model = RssiDistanceModel(-59.0, 2.0)
    private val projection = LocalProjection(GeoPoint(-6.2, 106.8))

    // Base triangle in the local frame (meters east, north), ground plane z = 0.
    private val base = listOf(LocalPoint(0.0, 0.0), LocalPoint(10.0, 0.0), LocalPoint(3.0, 8.0))

    private fun slant(from: LocalPoint, x: Double, y: Double, depth: Double) =
        sqrt((from.east - x) * (from.east - x) + (from.north - y) * (from.north - y) + depth * depth)

    private fun capture(
        index: Int,
        devices: Map<String, Triple<Double, Double, Double>>,
        accuracy: Double = 1.0,
        omit: Set<String> = emptySet(),
    ): CapturedPoint {
        val rssi = devices.filterKeys { it !in omit }.mapValues { (_, pos) ->
            model.rssiAt(slant(base[index], pos.first, pos.second, pos.third))!!
        }
        return CapturedPoint(AggregatedFix(projection.toGeo(base[index]), accuracy, 10), rssi)
    }

    private fun estimator() = DepthEstimator(model)

    @Test
    fun recoversKnownDevicePosition() {
        val devices = mapOf("phone" to Triple(4.0, 3.0, 5.0))
        val report = estimator().estimate(capture(0, devices), capture(1, devices), capture(2, devices))
        val e = report.estimates.single() as DeviceEstimate.Estimated
        assertThat(e.depthMeters).isWithin(0.01).of(5.0)
        assertThat(e.local.east).isWithin(0.01).of(4.0)
        assertThat(e.local.north).isWithin(0.01).of(3.0)
        // The estimated lat/lon is the geographic position of (4, 3).
        val expected = projection.toGeo(LocalPoint(4.0, 3.0))
        assertThat(e.position.latitude).isWithin(1e-7).of(expected.latitude)
        assertThat(e.position.longitude).isWithin(1e-7).of(expected.longitude)
        assertThat(LocalProjection.haversine(e.position, expected)).isLessThan(0.02)
    }

    @Test
    fun recoversDeviceOutsideTheTriangle() {
        val devices = mapOf("watch" to Triple(-6.0, 12.0, 2.5))
        val report = estimator().estimate(capture(0, devices), capture(1, devices), capture(2, devices))
        val e = report.estimates.single() as DeviceEstimate.Estimated
        assertThat(e.depthMeters).isWithin(0.01).of(2.5)
        assertThat(e.local.east).isWithin(0.01).of(-6.0)
        assertThat(e.local.north).isWithin(0.01).of(12.0)
    }

    @Test
    fun estimatesEachDeviceIndependently() {
        val devices = mapOf("a" to Triple(4.0, 3.0, 5.0), "b" to Triple(8.0, 2.0, 1.5))
        val report = estimator().estimate(capture(0, devices), capture(1, devices), capture(2, devices))
        assertThat(report.estimates).hasSize(2)
        val byKey = report.estimates.associateBy { it.deviceKey }
        assertThat((byKey["a"] as DeviceEstimate.Estimated).depthMeters).isWithin(0.01).of(5.0)
        assertThat((byKey["b"] as DeviceEstimate.Estimated).depthMeters).isWithin(0.01).of(1.5)
    }

    @Test
    fun readingOrderMatchesPointOrder() {
        // Regression for the old 1,0,2 ordering bug: an asymmetric device pins the order.
        val devices = mapOf("x" to Triple(9.0, 1.0, 3.0))
        val report = estimator().estimate(capture(0, devices), capture(1, devices), capture(2, devices))
        val e = report.estimates.single() as DeviceEstimate.Estimated
        assertThat(e.local.east).isWithin(0.01).of(9.0)
        assertThat(e.local.north).isWithin(0.01).of(1.0)
        assertThat(e.slantMeters.first).isWithin(1e-6).of(slant(base[0], 9.0, 1.0, 3.0))
        assertThat(e.slantMeters.second).isWithin(1e-6).of(slant(base[1], 9.0, 1.0, 3.0))
    }

    @Test
    fun deviceMissingAtOnePointIsReportedNotGuessed() {
        val devices = mapOf("a" to Triple(4.0, 3.0, 5.0), "b" to Triple(8.0, 2.0, 1.5))
        val report = estimator().estimate(
            capture(0, devices),
            capture(1, devices, omit = setOf("b")),
            capture(2, devices),
        )
        val a = report.estimates.first { it.deviceKey == "a" }
        val b = report.estimates.first { it.deviceKey == "b" } as DeviceEstimate.Failed
        assertThat(a).isInstanceOf(DeviceEstimate.Estimated::class.java)
        assertThat(b.failure).isEqualTo(DeviceFailure.MissingAtPoints(listOf(2)))
    }

    @Test
    fun deviceMissingAtTwoPointsListsBoth() {
        val devices = mapOf("b" to Triple(8.0, 2.0, 1.5))
        val report = estimator().estimate(
            capture(0, devices, omit = setOf("b")),
            capture(1, devices),
            capture(2, devices, omit = setOf("b")),
        )
        val b = report.estimates.single() as DeviceEstimate.Failed
        assertThat(b.failure).isEqualTo(DeviceFailure.MissingAtPoints(listOf(1, 3)))
    }

    @Test
    fun invalidRssiCountsAsMissing() {
        val devices = mapOf("a" to Triple(4.0, 3.0, 5.0))
        val p2 = capture(1, devices).let { it.copy(rssiByDevice = mapOf("a" to 0.0)) }
        val report = estimator().estimate(capture(0, devices), p2, capture(2, devices))
        val a = report.estimates.single() as DeviceEstimate.Failed
        assertThat(a.failure).isEqualTo(DeviceFailure.MissingAtPoints(listOf(2)))
    }

    @Test
    fun collinearPointsGiveGeometryFailure() {
        val line = listOf(LocalPoint(0.0, 0.0), LocalPoint(5.0, 0.0), LocalPoint(10.0, 0.0))
        val points = line.map {
            CapturedPoint(AggregatedFix(projection.toGeo(it), 1.0, 5), mapOf("a" to -70.0))
        }
        val report = estimator().estimate(points[0], points[1], points[2])
        val a = report.estimates.single() as DeviceEstimate.Failed
        assertThat(a.failure).isEqualTo(DeviceFailure.Geometry(TetrahedronError.DegenerateBase))
    }

    @Test
    fun inconsistentRssiGivesGeometryFailureInsteadOfANumber() {
        // The same -40 dBm (0.35 m) at three points 10 m apart cannot be true.
        val points = base.map {
            CapturedPoint(AggregatedFix(projection.toGeo(it), 1.0, 5), mapOf("a" to -40.0))
        }
        val a = estimator().estimate(points[0], points[1], points[2]).estimates.single() as DeviceEstimate.Failed
        // Clearly impossible, so even the best-fit fallback refuses it.
        assertThat(a.failure).isEqualTo(DeviceFailure.Impossible)
    }

    @Test
    fun reportsTriangleSidesAndPoints() {
        val devices = mapOf("a" to Triple(4.0, 3.0, 5.0))
        val report = estimator().estimate(capture(0, devices), capture(1, devices), capture(2, devices))
        assertThat(report.sides.first).isWithin(1e-3).of(10.0)
        assertThat(report.sides.second).isWithin(1e-3).of(hypot(3.0, 8.0))
        assertThat(report.sides.third).isWithin(1e-3).of(hypot(7.0, 8.0))
        assertThat(report.points[0]).isEqualTo(LocalPoint(0.0, 0.0))
    }

    @Test
    fun flagsPoorGpsAccuracyRelativeToTriangleSize() {
        val devices = mapOf("a" to Triple(4.0, 3.0, 5.0))
        val good = estimator().estimate(capture(0, devices), capture(1, devices), capture(2, devices))
        val poor = estimator().estimate(
            capture(0, devices), capture(1, devices, accuracy = 6.0), capture(2, devices),
        )
        assertThat(good.gpsAccuracyPoor).isFalse()
        assertThat(poor.gpsAccuracyPoor).isTrue()
    }
}

class GpsPoorRatioTest {
    private val model = RssiDistanceModel(-59.0, 2.0)
    private val projection = LocalProjection(GeoPoint(-6.2, 106.8))

    // Equilateral-ish base with a shortest side of exactly 10 m.
    private val spots = listOf(LocalPoint(0.0, 0.0), LocalPoint(10.0, 0.0), LocalPoint(5.0, 8.66))

    private fun poor(accuracy: Double): Boolean {
        val points = spots.map {
            CapturedPoint(AggregatedFix(projection.toGeo(it), accuracy, 10), mapOf("a" to -65.0))
        }
        return DepthEstimator(model).estimate(points[0], points[1], points[2]).gpsAccuracyPoor
    }

    @Test
    fun ratioIsTwoAndAHalf() {
        assertThat(DepthEstimator.GPS_POOR_ACCURACY_RATIO).isEqualTo(2.5)
    }

    @Test
    fun poorWhenAccuracyReachesFortyPercentOfTheShortestSide() {
        assertThat(poor(3.9)).isFalse() // 3.9 * 2.5 = 9.75 < 10
        assertThat(poor(4.1)).isTrue() // 4.1 * 2.5 = 10.25 >= 10
        assertThat(poor(1.0)).isFalse()
        assertThat(poor(8.0)).isTrue()
    }
}

class DepthEstimatorUnevenGroundTest {
    private val model = RssiDistanceModel(-59.0, 2.0)
    private val projection = LocalProjection(GeoPoint(-6.2, 106.8))

    // Standing spots (east, north, height offset relative to P1).
    private val spots = listOf(
        Triple(0.0, 0.0, 0.0),
        Triple(10.0, 0.0, 1.5),
        Triple(3.0, 8.0, -1.0),
    )

    private fun capture(index: Int, device: Triple<Double, Double, Double>, zOverride: Double? = null): CapturedPoint {
        val (e, n, z) = spots[index]
        val dx = e - device.first
        val dy = n - device.second
        val dz = z - device.third
        val d = sqrt(dx * dx + dy * dy + dz * dz)
        return CapturedPoint(
            fix = AggregatedFix(projection.toGeo(LocalPoint(e, n)), 1.0, 10),
            rssiByDevice = mapOf("a" to model.rssiAt(d)!!),
            heightOffsetMeters = zOverride ?: z,
        )
    }

    private fun estimate(device: Triple<Double, Double, Double>): DeviceEstimate.Estimated {
        val r = DepthEstimator(model).estimate(capture(0, device), capture(1, device), capture(2, device))
        return r.estimates.single() as DeviceEstimate.Estimated
    }

    @Test
    fun tiltedGroundRecoversKnownThreeDPosition() {
        val e = estimate(Triple(4.0, 3.0, -5.0))
        assertThat(e.depthMeters).isWithin(0.01).of(5.0)
        assertThat(e.local.east).isWithin(0.01).of(4.0)
        assertThat(e.local.north).isWithin(0.01).of(3.0)
    }

    @Test
    fun tiltedGroundDeviceOutsideTriangle() {
        val e = estimate(Triple(-5.0, 12.0, -3.0))
        assertThat(e.depthMeters).isWithin(0.01).of(3.0)
        assertThat(e.local.east).isWithin(0.01).of(-5.0)
        assertThat(e.local.north).isWithin(0.01).of(12.0)
    }

    @Test
    fun ignoringTheOffsetsGivesAVisiblyWrongDepth() {
        // Same readings, offsets left at 0: proves the offsets matter.
        val device = Triple(4.0, 3.0, -2.0)
        val wrong = DepthEstimator(model).estimate(
            capture(0, device, 0.0), capture(1, device, 0.0), capture(2, device, 0.0),
        )
        val e = wrong.estimates.single()
        val depthWithout = (e as? DeviceEstimate.Estimated)?.depthMeters
        assertThat(depthWithout == null || kotlin.math.abs(depthWithout - 2.0) > 0.05).isTrue()
    }

    @Test
    fun offsetsAreRelativeSoShiftingAllOfThemChangesNothing() {
        val device = Triple(4.0, 3.0, -5.0)
        val base = DepthEstimator(model).estimate(
            capture(0, device), capture(1, device), capture(2, device),
        ).estimates.single() as DeviceEstimate.Estimated
        val shifted = DepthEstimator(model).estimate(
            capture(0, device).copy(heightOffsetMeters = 10.0),
            capture(1, device).copy(heightOffsetMeters = 11.5),
            capture(2, device).copy(heightOffsetMeters = 9.0),
        ).estimates.single() as DeviceEstimate.Estimated
        assertThat(shifted.depthMeters).isWithin(1e-9).of(base.depthMeters)
    }

    @Test
    fun reportedSidesIncludeHeightDifference() {
        val r = DepthEstimator(model).estimate(
            capture(0, Triple(4.0, 3.0, -5.0)), capture(1, Triple(4.0, 3.0, -5.0)), capture(2, Triple(4.0, 3.0, -5.0)),
        )
        assertThat(r.sides.first).isWithin(1e-6).of(sqrt(100.0 + 1.5 * 1.5))
    }

    @Test(expected = IllegalArgumentException::class)
    fun nonFiniteOffsetIsRejected() {
        CapturedPoint(AggregatedFix(GeoPoint(0.0, 0.0), 1.0, 1), emptyMap(), Double.NaN)
    }
}
