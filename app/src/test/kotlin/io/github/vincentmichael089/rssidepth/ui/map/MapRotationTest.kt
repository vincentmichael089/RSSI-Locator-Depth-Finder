package io.github.vincentmichael089.rssidepth.ui.map

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MapRotationTest {
    @Test
    fun normalizeWrapsIntoZeroTo360() {
        assertThat(MapRotation.normalize(-10.0)).isWithin(1e-9).of(350.0)
        assertThat(MapRotation.normalize(360.0)).isWithin(1e-9).of(0.0)
        assertThat(MapRotation.normalize(725.0)).isWithin(1e-9).of(5.0)
        assertThat(MapRotation.normalize(-370.0)).isWithin(1e-9).of(350.0)
        assertThat(MapRotation.normalize(0.0)).isEqualTo(0.0)
    }

    @Test
    fun shortestDeltaTakesTheShorterWayAcrossTheWrap() {
        assertThat(MapRotation.shortestDelta(350.0, 10.0)).isWithin(1e-9).of(20.0)
        assertThat(MapRotation.shortestDelta(10.0, 350.0)).isWithin(1e-9).of(-20.0)
        assertThat(MapRotation.shortestDelta(0.0, 180.0)).isWithin(1e-9).of(180.0)
        assertThat(MapRotation.shortestDelta(90.0, 90.0)).isWithin(1e-9).of(0.0)
    }

    @Test
    fun tapCyclesFreeToNorthUpToFollowAndBack() {
        assertThat(MapRotation.nextMode(RotationMode.FREE, true)).isEqualTo(RotationMode.NORTH_UP)
        assertThat(MapRotation.nextMode(RotationMode.NORTH_UP, true)).isEqualTo(RotationMode.FOLLOW_HEADING)
        assertThat(MapRotation.nextMode(RotationMode.FOLLOW_HEADING, true)).isEqualTo(RotationMode.NORTH_UP)
    }

    @Test
    fun withoutACompassThereIsNoFollowMode() {
        assertThat(MapRotation.nextMode(RotationMode.NORTH_UP, false)).isEqualTo(RotationMode.NORTH_UP)
        assertThat(MapRotation.nextMode(RotationMode.FREE, false)).isEqualTo(RotationMode.NORTH_UP)
    }

    @Test
    fun followHeadingTurnsTheMapTheOppositeWay() {
        // Phone points east (90): the map is turned 270 clockwise (= 90 counter-clockwise).
        assertThat(MapRotation.orientationForHeading(90.0)).isWithin(1e-9).of(270.0)
        assertThat(MapRotation.orientationForHeading(0.0)).isWithin(1e-9).of(0.0)
        assertThat(MapRotation.orientationForHeading(350.0)).isWithin(1e-9).of(10.0)
    }

    @Test
    fun northArrowFollowsTheMapOrientationAndMyArrowStaysCorrect() {
        // Map turned 30 degrees clockwise: north is 30 degrees clockwise from up.
        assertThat(MapRotation.northArrowAngle(30.0)).isWithin(1e-9).of(30.0)
        // Phone points at 90 (east) on a map turned 30: the arrow is at 120 on screen.
        assertThat(MapRotation.onScreenAngle(90.0, 30.0)).isWithin(1e-9).of(120.0)
        // Follow mode: orientation = -heading, so the phone arrow is straight up in every case.
        for (h in listOf(0.0, 45.0, 200.0, 359.0)) {
            val orientation = MapRotation.orientationForHeading(h)
            assertThat(MapRotation.onScreenAngle(h, orientation)).isWithin(1e-9).of(0.0)
        }
    }

    @Test
    fun aRotationWeDidNotMakeIsManual() {
        assertThat(MapRotation.isManualRotation(30.0, 30.0)).isFalse()
        assertThat(MapRotation.isManualRotation(30.8, 30.0)).isFalse() // float noise
        assertThat(MapRotation.isManualRotation(35.0, 30.0)).isTrue()
        assertThat(MapRotation.isManualRotation(359.5, 1.0)).isFalse() // across the wrap
        assertThat(MapRotation.isManualRotation(350.0, 10.0)).isTrue()
    }

    @Test
    fun rotatingVectorsFollowsCanvasRotation() {
        val (x, y) = MapRotation.rotateVector(1f, 0f, 90f)
        assertThat(x).isWithin(1e-5f).of(0f)
        assertThat(y).isWithin(1e-5f).of(1f) // clockwise on screen: right becomes down
        val (a, b) = MapRotation.rotateVector(3f, 4f, 0f)
        assertThat(a).isWithin(1e-5f).of(3f)
        assertThat(b).isWithin(1e-5f).of(4f)
    }

    @Test
    fun smootherFirstValuePassesThroughAndLaterOnesMoveGradually() {
        val s = HeadingSmoother(alpha = 0.5, minIntervalMs = 100)
        assertThat(s.update(100.0, 0)).isEqualTo(100.0)
        assertThat(s.update(120.0, 200)!!).isWithin(1e-9).of(110.0)
        assertThat(s.update(120.0, 400)!!).isWithin(1e-9).of(115.0)
    }

    @Test
    fun smootherGoesThroughTheWrapTheShortWay() {
        val s = HeadingSmoother(alpha = 0.5, minIntervalMs = 0)
        s.update(350.0, 0)
        // 350 -> 10 is +20: halfway is 0, not 180.
        assertThat(s.update(10.0, 1)!!).isWithin(1e-9).of(0.0)
        s.reset()
        s.update(10.0, 2)
        assertThat(s.update(350.0, 3)!!).isWithin(1e-9).of(0.0)
    }

    @Test
    fun smootherLimitsTheUpdateRate() {
        val s = HeadingSmoother(alpha = 1.0, minIntervalMs = 100)
        assertThat(s.update(10.0, 1000)).isNotNull()
        assertThat(s.update(20.0, 1050)).isNull() // too soon
        assertThat(s.update(30.0, 1100)!!).isWithin(1e-9).of(30.0)
    }

    @Test
    fun smootherResetStartsFresh() {
        val s = HeadingSmoother(alpha = 0.1, minIntervalMs = 0)
        s.update(0.0, 0)
        s.update(90.0, 1)
        s.reset()
        assertThat(s.update(200.0, 2)).isEqualTo(200.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun smootherRejectsAnInvalidAlpha() {
        HeadingSmoother(alpha = 0.0)
    }

    @Test
    fun textOnTheRotatedCanvasIsTurnedBackButScreenSpaceTextIsNot() {
        // Map turned 40 degrees: labels on the map canvas are turned back by 40.
        assertThat(MapRotation.textCompensation(inScreenSpace = false, mapOrientation = 40f)).isEqualTo(-40f)
        // The scale bar is drawn in screen space: any compensation would tilt it by -40 degrees.
        assertThat(MapRotation.textCompensation(inScreenSpace = true, mapOrientation = 40f)).isEqualTo(0f)
        assertThat(MapRotation.textCompensation(inScreenSpace = true, mapOrientation = 275f)).isEqualTo(0f)
        assertThat(MapRotation.textCompensation(inScreenSpace = false, mapOrientation = 0f)).isEqualTo(-0f)
    }
}
