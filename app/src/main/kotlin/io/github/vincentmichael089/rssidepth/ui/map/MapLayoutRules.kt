package io.github.vincentmichael089.rssidepth.ui.map

import io.github.vincentmichael089.rssidepth.ui.capture.GpsStatus

/** Colour of the GPS status dot. */
enum class GpsDot { GREEN, AMBER, GREY }

/** Pure decisions for the map overlay layout, so they are unit tested. */
object MapLayoutRules {
    /** The GPS dot is green only when the accuracy is this good (meters) or better. */
    const val GPS_GOOD_ACCURACY_METERS = 10.0

    /** Green: accuracy at or below the limit. Amber: worse accuracy, or still searching. Grey: paused, off, not started. */
    fun gpsDot(status: GpsStatus): GpsDot = when (status) {
        is GpsStatus.Ready ->
            if (status.accuracyMeters <= GPS_GOOD_ACCURACY_METERS) GpsDot.GREEN else GpsDot.AMBER
        is GpsStatus.Searching -> GpsDot.AMBER
        GpsStatus.Paused, is GpsStatus.Unavailable -> GpsDot.GREY
    }

    /** Estimated width in dp of the legend row "dot Known  dot Unknown" at font scale 1. */
    const val LEGEND_TEXT_WIDTH_DP = 130f

    /** Width in dp reserved for the attribution pill at the bottom-right and the paddings. */
    const val ATTRIBUTION_AND_PADDING_DP = 215f

    /**
     * True when the full legend (with text) fits beside the attribution on a map [mapWidthDp] wide at
     * [fontScale]; otherwise the legend shows only its two dots.
     */
    fun legendFits(mapWidthDp: Float, fontScale: Float): Boolean =
        mapWidthDp - ATTRIBUTION_AND_PADDING_DP >= LEGEND_TEXT_WIDTH_DP * fontScale
}
