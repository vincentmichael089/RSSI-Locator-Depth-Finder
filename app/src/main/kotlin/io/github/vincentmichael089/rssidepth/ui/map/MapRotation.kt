package io.github.vincentmichael089.rssidepth.ui.map

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** How the map orientation is controlled. */
enum class RotationMode {
    /** The user rotated the map by hand; it stays where they left it. */
    FREE,

    /** North is up. */
    NORTH_UP,

    /** The map rotates with the phone compass, so "up" is where the phone points. */
    FOLLOW_HEADING,
}

/** Pure angle and mode logic for map rotation. Orientation = degrees the map is turned clockwise. */
object MapRotation {
    /** Wraps any angle into [0, 360). */
    fun normalize(degrees: Double): Double = ((degrees % 360.0) + 360.0) % 360.0

    /** The signed turn from [from] to [to] with the smallest size, in (-180, 180]. */
    fun shortestDelta(from: Double, to: Double): Double {
        val d = normalize(to - from)
        return if (d > 180.0) d - 360.0 else d
    }

    /**
     * The tap cycle: free to north-up, north-up to follow heading, follow heading back to north-up.
     * Without a compass there is no follow mode: north-up stays north-up (a reset).
     */
    fun nextMode(mode: RotationMode, compassAvailable: Boolean): RotationMode = when (mode) {
        RotationMode.FREE -> RotationMode.NORTH_UP
        RotationMode.NORTH_UP -> if (compassAvailable) RotationMode.FOLLOW_HEADING else RotationMode.NORTH_UP
        RotationMode.FOLLOW_HEADING -> RotationMode.NORTH_UP
    }

    /** Map orientation that puts the phone's [headingDegrees] (clockwise from north) at the top. */
    fun orientationForHeading(headingDegrees: Double): Double = normalize(-headingDegrees)

    /** Angle on screen (clockwise from up) of a compass [bearingDegrees] on a map turned by [mapOrientation]. */
    fun onScreenAngle(bearingDegrees: Double, mapOrientation: Double): Double =
        normalize(bearingDegrees + mapOrientation)

    /** True north on screen is the map orientation itself. */
    fun northArrowAngle(mapOrientation: Double): Double = normalize(mapOrientation)

    /**
     * True when the map orientation differs from the last one we set ourselves, which means the user
     * rotated it with a gesture.
     */
    fun isManualRotation(current: Double, lastProgrammatic: Double, toleranceDegrees: Double = 1.5): Boolean =
        abs(shortestDelta(lastProgrammatic, current)) > toleranceDegrees

    /**
     * Rotation to apply before drawing text so that it reads upright. On the rotated map canvas text
     * must be turned back by the map orientation; in screen space (scale bar, attribution) the canvas
     * is already upright, so any extra turn would tilt the text.
     */
    fun textCompensation(inScreenSpace: Boolean, mapOrientation: Float): Float =
        if (inScreenSpace) 0f else -mapOrientation

    /** Rotates the vector (x, y) clockwise by [degrees] in screen coordinates (y points down). */
    fun rotateVector(x: Float, y: Float, degrees: Float): Pair<Float, Float> {
        val r = Math.toRadians(degrees.toDouble())
        val c = cos(r).toFloat()
        val s = sin(r).toFloat()
        return (x * c - y * s) to (x * s + y * c)
    }
}

/**
 * Low-pass filter for compass headings that works across the 0/360 wrap and limits how often the
 * map is turned, so it does not jitter. [update] returns the new smoothed heading, or null when the
 * call came too soon after the previous accepted one.
 */
class HeadingSmoother(private val alpha: Double = 0.2, private val minIntervalMs: Long = 100L) {
    private var value: Double? = null
    private var lastAcceptedMs = Long.MIN_VALUE

    init {
        require(alpha > 0.0 && alpha <= 1.0) { "alpha must be in (0, 1]" }
    }

    fun update(rawDegrees: Double, nowMs: Long): Double? {
        val current = value
        if (current == null) {
            value = MapRotation.normalize(rawDegrees)
            lastAcceptedMs = nowMs
            return value
        }
        if (nowMs - lastAcceptedMs < minIntervalMs) return null
        lastAcceptedMs = nowMs
        val next = MapRotation.normalize(current + alpha * MapRotation.shortestDelta(current, rawDegrees))
        value = next
        return next
    }

    fun reset() {
        value = null
        lastAcceptedMs = Long.MIN_VALUE
    }
}
