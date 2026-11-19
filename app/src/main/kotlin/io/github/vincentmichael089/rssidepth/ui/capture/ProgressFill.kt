package io.github.vincentmichael089.rssidepth.ui.capture

/** Where the "filled" part of the progress button is, as fractions of its width: (start, end). */
object ProgressFill {
    /** Fills from the left edge up to [progress], clamped to 0..1 (NaN counts as 0). */
    fun determinate(progress: Float): Pair<Float, Float> =
        0f to (if (progress.isNaN()) 0f else progress.coerceIn(0f, 1f))

    /**
     * An indeterminate band of width [band] sweeping from the left edge to the right edge as [phase]
     * goes from 0 to 1; it enters and leaves through the edges and is always clipped to 0..1.
     */
    fun sweep(phase: Float, band: Float = 0.35f): Pair<Float, Float> {
        val p = phase.coerceIn(0f, 1f)
        val start = p * (1f + band) - band
        return start.coerceIn(0f, 1f) to (start + band).coerceIn(0f, 1f)
    }
}
