package io.github.vincentmichael089.rssidepth.ui.map

import io.github.vincentmichael089.rssidepth.domain.GeoPoint
import io.github.vincentmichael089.rssidepth.domain.LocalPoint
import io.github.vincentmichael089.rssidepth.domain.LocalProjection
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.tan

/** Axis-aligned geographic box. */
data class GeoBounds(val north: Double, val south: Double, val east: Double, val west: Double)

/** Dot position on screen before overlap handling. */
data class DotInput(val id: Int, val x: Float, val y: Float)

/** Where a dot is finally drawn. [anchor] is the cluster centre when the dot was fanned out. */
data class PlacedDot(
    val id: Int,
    val x: Float,
    val y: Float,
    val anchorX: Float,
    val anchorY: Float,
    /** Number of dots hidden behind this one when collapsed, else 0. */
    val stackedCount: Int,
    /** False for dots stacked under the front dot of a collapsed cluster. */
    val visible: Boolean,
)

/** A text label's box: top-left corner and size, in pixels. */
data class LabelBox(val x: Float, val y: Float, val width: Float, val height: Float) {
    fun overlaps(o: LabelBox, margin: Float = 0f): Boolean =
        x < o.x + o.width + margin && o.x < x + width + margin &&
            y < o.y + o.height + margin && o.y < y + height + margin
}

/** Pure geometry for the map overlay and for the "Save this area" plan. No Android types. */
object MapMath {
    /** Save-area policy: small zone only, in line with the OSM tile usage policy. */
    const val SAVE_RADIUS_METERS = 300.0
    const val SAVE_ZOOM_MIN = 15
    const val SAVE_ZOOM_MAX = 18
    const val SAVE_MAX_TILES = 250

    /** Largest 1, 2 or 5 times a power of ten that is at most [maxMeters]; 0 for invalid input. */
    fun niceLength(maxMeters: Double): Double {
        if (!maxMeters.isFinite() || maxMeters <= 0.0) return 0.0
        val pow = 10.0.pow(floor(log10(maxMeters)))
        return listOf(5.0, 2.0, 1.0).map { it * pow }.first { it <= maxMeters * (1 + 1e-12) }
    }

    /** Box of +/- [radiusMeters] around [center], clamped to valid latitudes. */
    fun boundingBox(center: GeoPoint, radiusMeters: Double): GeoBounds {
        val projection = LocalProjection(GeoPoint(center.latitude.coerceIn(-85.0, 85.0), center.longitude))
        val ne = projection.toGeo(LocalPoint(radiusMeters, radiusMeters))
        val sw = projection.toGeo(LocalPoint(-radiusMeters, -radiusMeters))
        return GeoBounds(
            north = ne.latitude.coerceAtMost(MAX_MERCATOR_LAT),
            south = sw.latitude.coerceAtLeast(-MAX_MERCATOR_LAT),
            east = ne.longitude,
            west = sw.longitude,
        )
    }

    /** Number of slippy-map tiles covering [box] for zoom levels [zoomMin]..[zoomMax]. */
    fun tileCount(box: GeoBounds, zoomMin: Int, zoomMax: Int): Int {
        var total = 0
        for (z in zoomMin..zoomMax) {
            val n = 1 shl z
            val yTop = tileY(box.north, z)
            val yBottom = tileY(box.south, z)
            val rows = abs(yBottom - yTop) + 1
            val xWest = tileX(box.west, z)
            val xEast = tileX(box.east, z)
            val cols = if (xWest <= xEast) xEast - xWest + 1 else (n - xWest) + (xEast + 1) // antimeridian
            total += rows * cols
        }
        return total
    }

    private const val MAX_MERCATOR_LAT = 85.0511

    private fun tileX(lon: Double, z: Int): Int {
        val n = 1 shl z
        return floor((lon + 180.0) / 360.0 * n).toInt().coerceIn(0, n - 1)
    }

    private fun tileY(lat: Double, z: Int): Int {
        val n = 1 shl z
        val rad = Math.toRadians(lat.coerceIn(-MAX_MERCATOR_LAT, MAX_MERCATOR_LAT))
        val y = (1.0 - ln(tan(rad) + 1.0 / cos(rad)) / PI) / 2.0 * n
        return floor(y).toInt().coerceIn(0, n - 1)
    }

    /**
     * Places dots, grouping dots closer than 2 * [dotRadius] into clusters (single linkage).
     * A collapsed cluster shows one visible dot with a stacked count. A cluster containing any id in
     * [expandedIds] is fanned out on a circle of [fanRadius] around its centre.
     */
    fun layoutDots(
        dots: List<DotInput>,
        dotRadius: Float,
        fanRadius: Float,
        expandedIds: Set<Int>,
    ): List<PlacedDot> {
        val clusters = cluster(dots, 2 * dotRadius)
        val placed = mutableListOf<PlacedDot>()
        for (members in clusters) {
            val cx = members.map { dots[it].x }.average().toFloat()
            val cy = members.map { dots[it].y }.average().toFloat()
            if (members.size == 1) {
                val d = dots[members[0]]
                placed += PlacedDot(d.id, d.x, d.y, d.x, d.y, 0, true)
                continue
            }
            val expanded = members.any { dots[it].id in expandedIds }
            if (expanded) {
                members.forEachIndexed { k, idx ->
                    val angle = -PI / 2 + 2 * PI * k / members.size
                    placed += PlacedDot(
                        dots[idx].id,
                        cx + (fanRadius * cos(angle)).toFloat(),
                        cy + (fanRadius * sin(angle)).toFloat(),
                        cx, cy, 0, true,
                    )
                }
            } else {
                members.forEachIndexed { k, idx ->
                    placed += PlacedDot(dots[idx].id, cx, cy, cx, cy, if (k == 0) members.size - 1 else 0, k == 0)
                }
            }
        }
        return placed
    }

    /** The id of the visible placed dot nearest to the tap within [radius], or null. */
    fun hitTest(placed: List<PlacedDot>, x: Float, y: Float, radius: Float): Int? =
        placed.filter { it.visible && hypot(it.x - x, it.y - y) <= radius }
            .minByOrNull { hypot(it.x - x, it.y - y) }?.id

    /** All ids that share a cluster with [id] (including itself). */
    fun clusterOf(placed: List<PlacedDot>, id: Int): Set<Int> {
        val me = placed.firstOrNull { it.id == id } ?: return emptySet()
        return placed.filter { it.anchorX == me.anchorX && it.anchorY == me.anchorY }.map { it.id }.toSet()
    }

    private fun cluster(dots: List<DotInput>, maxDistance: Float): List<List<Int>> {
        val parent = IntArray(dots.size) { it }
        fun find(i: Int): Int {
            var r = i
            while (parent[r] != r) r = parent[r]
            return r
        }
        for (i in dots.indices) for (j in i + 1 until dots.size) {
            if (hypot(dots[i].x - dots[j].x, dots[i].y - dots[j].y) < maxDistance) parent[find(i)] = find(j)
        }
        return dots.indices.groupBy { find(it) }.values.toList()
    }

    @Suppress("unused")
    private fun mercatorLat(y: Double) = Math.toDegrees(atan(sinh(y)))

    /**
     * Places one label per triangle corner so labels do not overlap each other or the corners.
     * Each label starts outward from the centroid (away from the triangle's interior); if that
     * collides it is tried at other angles and distances. [sizes] are (width, height) per label.
     * Result boxes are in the same order as [anchors].
     */
    fun placeLabels(
        anchors: List<Pair<Float, Float>>,
        sizes: List<Pair<Float, Float>>,
        gap: Float,
    ): List<LabelBox> {
        require(anchors.size == sizes.size) { "one size per anchor" }
        if (anchors.isEmpty()) return emptyList()
        val cx = anchors.map { it.first }.average().toFloat()
        val cy = anchors.map { it.second }.average().toFloat()
        val placed = mutableListOf<LabelBox>()
        anchors.forEachIndexed { i, (ax, ay) ->
            var dx = ax - cx
            var dy = ay - cy
            val len = hypot(dx, dy)
            // A corner on the centroid (coincident points): spread the labels around instead.
            val baseAngle = if (len < 1e-3f) -PI / 2 + 2 * PI * i / anchors.size else kotlin.math.atan2(dy, dx).toDouble()
            val (w, h) = sizes[i]
            val candidates = buildList {
                for (distance in listOf(1f, 2f, 3f)) {
                    for (turn in listOf(0.0, 40.0, -40.0, 80.0, -80.0, 120.0, -120.0, 180.0)) {
                        add(boxAt(ax, ay, baseAngle + Math.toRadians(turn), gap * distance, w, h))
                    }
                }
            }
            val corners = anchors.map { (px, py) -> LabelBox(px - gap / 2, py - gap / 2, gap, gap) }
            val chosen = candidates.firstOrNull { c ->
                placed.none { it.overlaps(c, 2f) } && corners.none { it.overlaps(c) }
            } ?: candidates.last()
            placed += chosen
        }
        return placed
    }

    /** A box whose nearest edge point is [distance] from the anchor in direction [angle]. */
    private fun boxAt(ax: Float, ay: Float, angle: Double, distance: Float, w: Float, h: Float): LabelBox {
        val ux = cos(angle).toFloat()
        val uy = sin(angle).toFloat()
        val centerX = ax + ux * distance + ux * w / 2
        val centerY = ay + uy * distance + uy * h / 2
        return LabelBox(centerX - w / 2, centerY - h / 2, w, h)
    }
}
