package io.github.vincentmichael089.rssidepth.ui.map

import io.github.vincentmichael089.rssidepth.domain.GeoPoint
import io.github.vincentmichael089.rssidepth.ui.capture.MyLocation

/** What the "My location" button does. */
sealed interface MyLocationAction {
    /** Centre the map on [position]. */
    data class Centre(val position: GeoPoint) : MyLocationAction

    /** There is no GPS position yet: show a short message instead. */
    data object NoFix : MyLocationAction
}

/** The button is always enabled; with no fix it explains why nothing moved. */
fun myLocationAction(location: MyLocation?): MyLocationAction =
    if (location == null) MyLocationAction.NoFix else MyLocationAction.Centre(location.position)

/** Zoom to use when centring on the user: close enough to see the triangle, never zooming out. */
fun zoomForCentring(currentZoom: Double, minZoom: Double = 17.0): Double = maxOf(currentZoom, minZoom)

/**
 * Radius in pixels of the translucent accuracy circle. Never smaller than [minPx], so a very good
 * fix is still visible around the arrow; 0 when the scale is unknown.
 */
fun accuracyRadiusPx(accuracyMeters: Double, metersPerPixel: Double, minPx: Float): Float {
    if (!accuracyMeters.isFinite() || !metersPerPixel.isFinite() || metersPerPixel <= 0.0) return 0f
    return maxOf((accuracyMeters / metersPerPixel).toFloat(), minPx)
}
