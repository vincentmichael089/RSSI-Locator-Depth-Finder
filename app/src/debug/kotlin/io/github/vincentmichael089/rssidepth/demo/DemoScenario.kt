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
) {
    private val rng = Random(seed)

    /** The three standing spots in the local frame (small fixed offsets, "about 15 m"). */
    val spots = listOf(LocalPoint(0.0, 0.0), LocalPoint(15.4, 0.6), LocalPoint(-0.5, 14.8))

    val targets = listOf(
        DemoTarget("demo-a", 3.0, 2.5, 1.5, isKnown = true, visibleAtPoints = setOf(0, 1, 2)),
        DemoTarget("demo-b", 5.0, 4.0, 3.0, isKnown = false, visibleAtPoints = setOf(0, 1, 2)),
        DemoTarget("demo-c", 2.0, 5.5, 5.0, isKnown = false, visibleAtPoints = setOf(0, 1, 2)),
        // Seen at P1 and P2 only: shows up as "lost between points".
        DemoTarget("demo-t1", 6.0, 1.0, 2.0, isKnown = false, visibleAtPoints = setOf(0, 1)),
        // Seen at P3 only.
        DemoTarget("demo-t2", 1.0, 3.0, 4.0, isKnown = false, visibleAtPoints = setOf(2)),
    )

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

    /** A GPS fix at the current spot: accuracy about 3 m, a little position jitter. */
    fun fix(): GpsFix {
        val spot = spots[point()]
        val jitter = gpsJitterMeters
        val local = LocalPoint(
            spot.east + if (jitter > 0) rng.nextGaussian() * jitter else 0.0,
            spot.north + if (jitter > 0) rng.nextGaussian() * jitter else 0.0,
        )
        val accuracy = (3.0 + rng.nextGaussian() * 0.4).coerceIn(1.5, 5.0)
        return GpsFix(projection().toGeo(local), accuracy)
    }

    companion object {
        /** Used when no real GPS fix has been seen yet. */
        val DEFAULT_BASE = GeoPoint(-6.1754, 106.8272)
    }
}
