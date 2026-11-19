package io.github.vincentmichael089.rssidepth.demo

import io.github.vincentmichael089.rssidepth.domain.GeoPoint
import io.github.vincentmichael089.rssidepth.domain.GpsFix
import io.github.vincentmichael089.rssidepth.domain.LocalPoint
import io.github.vincentmichael089.rssidepth.domain.LocalProjection
import io.github.vincentmichael089.rssidepth.domain.RssiDistanceModel
import java.util.Random
import kotlin.math.sqrt

/** A simulated device at a fixed local position, [depthMeters] below the standing level. */
data class DemoTarget(
    val key: String,
    val east: Double,
    val north: Double,
    val depthMeters: Double,
    val isKnown: Boolean,
    /** Points (0-based) at which this device is heard; the others never see it. */
    val visibleAtPoints: Set<Int>,
)

/**
 * The simulated world: P1 at the base position, P2 about 15 m east, P3 about 15 m north, three
 * targets at 1.5, 3.0 and 5.0 m depth plus two transient devices. Pure and seeded, so tests are
 * repeatable. RSSI comes from the true 3D distance through the app's own model, plus Gaussian
 * noise of [sigmaDb] dB.
 */
class DemoScenario(
    private val baseProvider: () -> GeoPoint?,
    private val currentPoint: () -> Int,
    val sigmaDb: Double = 2.0,
    val gpsJitterMeters: Double = 0.3,
    seed: Long = 42L,
    private val model: RssiDistanceModel = RssiDistanceModel(),
    /** Side of the triangle in meters (P2 about this far east of P1, P3 about this far north). */
    val triangleSideMeters: Double = DEFAULT_TRIANGLE_SIDE_METERS,
    /**
     * Standard deviation per axis of the GPS position error of each point, in meters. The phone
     * truly stands at the triangle vertices (RSSI is computed from there) while the app sees fixes
     * shifted by this error, as in reality. 0 gives perfect fixes.
     */
    val gpsSigmaMeters: Double = DEFAULT_GPS_SIGMA_METERS,
    /** Shifts all targets (used by the triangle-size sweep to centre them under the triangle). */
    targetOffset: LocalPoint = LocalPoint(0.0, 0.0),
) {
    private val rng = Random(seed)

    /**
     * Where the user truly stands: the vertices of the triangle (small fixed offsets from a perfect
     * square corner, "about [triangleSideMeters] m").
     */
    val spots = listOf(
        LocalPoint(0.0, 0.0),
        LocalPoint(triangleSideMeters * 1.0267, triangleSideMeters * 0.04),
        LocalPoint(-triangleSideMeters * 0.0333, triangleSideMeters * 0.9867),
    )

    // The GPS error of the point being recorded: drawn again whenever the simulated phone moves to
    // another point (a redo of the same point keeps its error).
    private var errorPoint = -1
    private var gpsError = LocalPoint(0.0, 0.0)

    private fun gpsErrorFor(point: Int): LocalPoint {
        if (point != errorPoint) {
            errorPoint = point
            gpsError = if (gpsSigmaMeters > 0) {
                LocalPoint(rng.nextGaussian() * gpsSigmaMeters, rng.nextGaussian() * gpsSigmaMeters)
            } else {
                LocalPoint(0.0, 0.0)
            }
        }
        return gpsError
    }

    private val baseTargets = listOf(
        DemoTarget("demo-a", 3.0, 2.5, 1.5, isKnown = true, visibleAtPoints = setOf(0, 1, 2)),
        DemoTarget("demo-b", 5.0, 4.0, 3.0, isKnown = false, visibleAtPoints = setOf(0, 1, 2)),
        DemoTarget("demo-c", 2.0, 5.5, 5.0, isKnown = false, visibleAtPoints = setOf(0, 1, 2)),
        // Seen at P1 and P2 only: shows up as "lost between points".
        DemoTarget("demo-t1", 6.0, 1.0, 2.0, isKnown = false, visibleAtPoints = setOf(0, 1)),
        // Seen at P3 only.
        DemoTarget("demo-t2", 1.0, 3.0, 4.0, isKnown = false, visibleAtPoints = setOf(2)),
    )

    val targets = baseTargets.map { it.copy(east = it.east + targetOffset.east, north = it.north + targetOffset.north) }

    /** Which point is being recorded (or is next); the fake phone "stands" there. */
    fun point(): Int = currentPoint().coerceIn(0, 2)

    private fun projection() = LocalProjection(baseProvider() ?: DEFAULT_BASE)

    /** A noisy RSSI sample (whole dBm, as the platform reports) of [target], or null if unheard here. */
    fun rssi(target: DemoTarget, pointIndex: Int = point()): Int? {
        if (pointIndex !in target.visibleAtPoints) return null
        val spot = spots[pointIndex]
        val dx = spot.east - target.east
        val dy = spot.north - target.north
        val distance = sqrt(dx * dx + dy * dy + target.depthMeters * target.depthMeters)
        val noisy = model.rssiAt(distance)!! + if (sigmaDb > 0) rng.nextGaussian() * sigmaDb else 0.0
        return Math.round(noisy).toInt().coerceAtMost(-1)
    }

    /**
     * A GPS fix for the current point: the true spot plus this point's GPS error plus a little
     * per-fix jitter. The reported accuracy is consistent with the error: about 1.5 sigma, the
     * 68% radius of a 2D Gaussian (3 m when there is no simulated error).
     */
    fun fix(): GpsFix {
        val point = point()
        val spot = spots[point]
        val error = gpsErrorFor(point)
        val jitter = gpsJitterMeters
        val local = LocalPoint(
            spot.east + error.east + if (jitter > 0) rng.nextGaussian() * jitter else 0.0,
            spot.north + error.north + if (jitter > 0) rng.nextGaussian() * jitter else 0.0,
        )
        val base = if (gpsSigmaMeters > 0) GPS_ACCURACY_PER_SIGMA * gpsSigmaMeters else 3.0
        val accuracy = (base + rng.nextGaussian() * 0.3).coerceIn(base - 0.9, base + 0.9)
        return GpsFix(projection().toGeo(local), accuracy)
    }

    companion object {
        /** Used when no real GPS fix has been seen yet. */
        val DEFAULT_BASE = GeoPoint(-6.1754, 106.8272)

        const val DEFAULT_TRIANGLE_SIDE_METERS = 15.0

        /** Tunable: GPS position error per axis (meters). */
        const val DEFAULT_GPS_SIGMA_METERS = 3.0

        /** Reported accuracy / sigma: the 68% radius of a 2D Gaussian is about 1.51 sigma. */
        const val GPS_ACCURACY_PER_SIGMA = 1.5
    }
}
