package io.github.vincentmichael089.rssidepth.domain

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

/** One GPS fix with the horizontal accuracy (meters) the platform reported. */
data class GpsFix(val position: GeoPoint, val accuracyMeters: Double) {
    init {
        require(accuracyMeters.isFinite() && accuracyMeters >= 0.0) { "invalid accuracy: $accuracyMeters" }
    }
}

/** Mean of several fixes at one capture point. */
data class AggregatedFix(
    val position: GeoPoint,
    /** Horizontal accuracy estimate in meters, see [ReadingAggregator.meanFix]. */
    val accuracyMeters: Double,
    val sampleCount: Int,
)

object ReadingAggregator {
    /**
     * Median of RSSI samples in dBm, or null when there are no valid samples.
     * Non-finite and non-negative values are ignored. The median resists the
     * outliers that are common in Bluetooth RSSI.
     */
    fun medianRssi(samples: List<Int>): Double? = medianRssiDouble(samples.map { it.toDouble() })

    fun medianRssiDouble(samples: List<Double>): Double? {
        val valid = samples.filter { it.isFinite() && it < 0.0 }.sorted()
        if (valid.isEmpty()) return null
        val mid = valid.size / 2
        return if (valid.size % 2 == 1) valid[mid] else (valid[mid - 1] + valid[mid]) / 2.0
    }

    /** Median per device; devices without any valid sample are left out. */
    fun medianRssiPerDevice(samples: Map<String, List<Int>>): Map<String, Double> =
        samples.mapNotNull { (id, list) -> medianRssi(list)?.let { id to it } }.toMap()

    /**
     * Mean position of [fixes], or null when empty.
     *
     * The mean is taken in a local planar frame around the first fix, so it is correct across
     * the antimeridian. Accuracy is deliberately conservative: GPS errors over a few seconds are
     * strongly correlated, so averaging is NOT assumed to shrink the error by sqrt(N). It is the
     * larger of the RMS of the reported accuracies and the RMS scatter of the fixes around
     * their mean.
     */
    fun meanFix(fixes: List<GpsFix>): AggregatedFix? {
        if (fixes.isEmpty()) return null
        val projection = LocalProjection(fixes.first().position)
        val locals = fixes.map { projection.toLocal(it.position) }
        val meanEast = locals.sumOf { it.east } / locals.size
        val meanNorth = locals.sumOf { it.north } / locals.size
        val scatter = sqrt(locals.sumOf { hypot(it.east - meanEast, it.north - meanNorth).let { d -> d * d } } / locals.size)
        val reportedRms = sqrt(fixes.sumOf { it.accuracyMeters * it.accuracyMeters } / fixes.size)
        return AggregatedFix(
            position = projection.toGeo(LocalPoint(meanEast, meanNorth)),
            accuracyMeters = max(scatter, reportedRms),
            sampleCount = fixes.size,
        )
    }
}
