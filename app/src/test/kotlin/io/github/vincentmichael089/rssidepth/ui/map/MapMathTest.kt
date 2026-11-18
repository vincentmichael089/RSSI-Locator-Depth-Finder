package io.github.vincentmichael089.rssidepth.ui.map

import io.github.vincentmichael089.rssidepth.domain.GeoPoint
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.hypot

class MapMathTest {
    @Test
    fun niceLengthPicksOneTwoFive() {
        assertThat(MapMath.niceLength(7.0)).isEqualTo(5.0)
        assertThat(MapMath.niceLength(2.4)).isEqualTo(2.0)
        assertThat(MapMath.niceLength(1.0)).isEqualTo(1.0)
        assertThat(MapMath.niceLength(130.0)).isEqualTo(100.0)
        assertThat(MapMath.niceLength(0.35)).isWithin(1e-12).of(0.2)
        assertThat(MapMath.niceLength(9999.0)).isEqualTo(5000.0)
    }

    @Test
    fun niceLengthRejectsInvalid() {
        assertThat(MapMath.niceLength(0.0)).isEqualTo(0.0)
        assertThat(MapMath.niceLength(-3.0)).isEqualTo(0.0)
        assertThat(MapMath.niceLength(Double.NaN)).isEqualTo(0.0)
    }

    @Test
    fun boundingBoxIsAboutSixHundredMetersWide() {
        val box = MapMath.boundingBox(GeoPoint(0.0, 0.0), 300.0)
        val metersPerDegree = Math.toRadians(1.0) * 6_371_008.8
        assertThat((box.north - box.south) * metersPerDegree).isWithin(0.5).of(600.0)
        assertThat((box.east - box.west) * metersPerDegree).isWithin(0.5).of(600.0)
    }

    @Test
    fun saveAreaStaysSmallAtEveryLatitude() {
        for (lat in listOf(0.0, 45.0, -45.0, 70.0, -6.2)) {
            val box = MapMath.boundingBox(GeoPoint(lat, 106.8), MapMath.SAVE_RADIUS_METERS)
            val count = MapMath.tileCount(box, MapMath.SAVE_ZOOM_MIN, MapMath.SAVE_ZOOM_MAX)
            assertThat(count).isAtMost(MapMath.SAVE_MAX_TILES)
            assertThat(count).isAtLeast(4)
        }
    }

    @Test
    fun tileCountGrowsWithZoomRange() {
        val box = MapMath.boundingBox(GeoPoint(10.0, 20.0), 300.0)
        assertThat(MapMath.tileCount(box, 15, 18)).isGreaterThan(MapMath.tileCount(box, 15, 16))
    }

    @Test
    fun tileCountWholeWorldAtZoomOneIsFour() {
        assertThat(MapMath.tileCount(GeoBounds(85.0, -85.0, 179.9, -179.9), 1, 1)).isEqualTo(4)
    }

    @Test
    fun tileCountHandlesAntimeridian() {
        val box = MapMath.boundingBox(GeoPoint(0.0, 179.9999), 300.0)
        assertThat(box.west).isGreaterThan(box.east) // wrapped
        assertThat(MapMath.tileCount(box, 15, 15)).isAtMost(8)
    }

    @Test
    fun farApartDotsStayAlone() {
        val placed = MapMath.layoutDots(
            listOf(DotInput(1, 0f, 0f), DotInput(2, 200f, 0f)), 20f, 60f, emptySet(),
        )
        assertThat(placed.map { it.stackedCount }).containsExactly(0, 0)
        assertThat(placed.all { it.visible }).isTrue()
    }

    @Test
    fun overlappingDotsCollapseIntoOneWithCount() {
        val placed = MapMath.layoutDots(
            listOf(DotInput(1, 0f, 0f), DotInput(2, 10f, 0f), DotInput(3, 5f, 5f)), 20f, 60f, emptySet(),
        )
        assertThat(placed.count { it.visible }).isEqualTo(1)
        assertThat(placed.first { it.visible }.stackedCount).isEqualTo(2)
    }

    @Test
    fun expandingFansDotsAroundTheCentreAtFanRadius() {
        val dots = listOf(DotInput(1, 0f, 0f), DotInput(2, 10f, 0f))
        val placed = MapMath.layoutDots(dots, 20f, 60f, expandedIds = setOf(1))
        assertThat(placed.all { it.visible }).isTrue()
        placed.forEach {
            assertThat(hypot(it.x - it.anchorX, it.y - it.anchorY)).isWithin(1e-3f).of(60f)
        }
        // Two dots are on opposite sides.
        assertThat(placed[0].x + placed[1].x).isWithin(1e-3f).of(2 * placed[0].anchorX)
    }

    @Test
    fun hitTestFindsNearestVisibleDotAndMissesEmptySpace() {
        val placed = MapMath.layoutDots(
            listOf(DotInput(1, 0f, 0f), DotInput(2, 100f, 0f)), 20f, 60f, emptySet(),
        )
        assertThat(MapMath.hitTest(placed, 95f, 3f, 25f)).isEqualTo(2)
        assertThat(MapMath.hitTest(placed, 50f, 50f, 25f)).isNull()
    }

    @Test
    fun tappingCollapsedClusterReturnsAllMembersToExpand() {
        val placed = MapMath.layoutDots(
            listOf(DotInput(1, 0f, 0f), DotInput(2, 10f, 0f)), 20f, 60f, emptySet(),
        )
        val tapped = MapMath.hitTest(placed, 5f, 0f, 25f)!!
        assertThat(MapMath.clusterOf(placed, tapped)).containsExactly(1, 2)
    }

    private val labelSize = 30f to 20f

    @Test
    fun labelsGoOutwardFromTheCentroid() {
        val anchors = listOf(0f to 0f, 200f to 0f, 100f to 150f)
        val boxes = MapMath.placeLabels(anchors, List(3) { labelSize }, gap = 10f)
        val cx = 100f
        val cy = 50f
        anchors.forEachIndexed { i, (ax, ay) ->
            val b = boxes[i]
            val center = (b.x + b.width / 2) to (b.y + b.height / 2)
            val anchorDist = hypot(ax - cx, ay - cy)
            val labelDist = hypot(center.first - cx, center.second - cy)
            assertThat(labelDist).isGreaterThan(anchorDist)
        }
    }

    @Test
    fun separatedCornersKeepTheirFirstChoiceAndDoNotOverlap() {
        val boxes = MapMath.placeLabels(listOf(0f to 0f, 200f to 0f, 100f to 150f), List(3) { labelSize }, 10f)
        for (i in boxes.indices) for (j in i + 1 until boxes.size) {
            assertThat(boxes[i].overlaps(boxes[j])).isFalse()
        }
    }

    @Test
    fun closeCornersGetNonOverlappingLabels() {
        // Three points 12 px apart: the naive outward labels would sit on top of each other.
        val anchors = listOf(100f to 100f, 112f to 100f, 106f to 110f)
        val boxes = MapMath.placeLabels(anchors, List(3) { labelSize }, 10f)
        for (i in boxes.indices) for (j in i + 1 until boxes.size) {
            assertThat(boxes[i].overlaps(boxes[j])).isFalse()
        }
    }

    @Test
    fun labelsDoNotCoverTheCorners() {
        val anchors = listOf(100f to 100f, 108f to 100f, 104f to 108f)
        val boxes = MapMath.placeLabels(anchors, List(3) { labelSize }, 10f)
        boxes.forEach { b ->
            anchors.forEach { (ax, ay) ->
                val inside = ax > b.x && ax < b.x + b.width && ay > b.y && ay < b.y + b.height
                assertThat(inside).isFalse()
            }
        }
    }

    @Test
    fun coincidentCornersAreSpreadAround() {
        val anchors = listOf(50f to 50f, 50f to 50f, 50f to 50f)
        val boxes = MapMath.placeLabels(anchors, List(3) { labelSize }, 10f)
        for (i in boxes.indices) for (j in i + 1 until boxes.size) {
            assertThat(boxes[i].overlaps(boxes[j])).isFalse()
        }
    }

    @Test
    fun resultKeepsTheInputOrderAndHandlesEmpty() {
        assertThat(MapMath.placeLabels(emptyList(), emptyList(), 10f)).isEmpty()
        val boxes = MapMath.placeLabels(listOf(0f to 0f, 300f to 0f), listOf(10f to 10f, 50f to 20f), 5f)
        assertThat(boxes[0].width).isEqualTo(10f)
        assertThat(boxes[1].width).isEqualTo(50f)
    }
}
