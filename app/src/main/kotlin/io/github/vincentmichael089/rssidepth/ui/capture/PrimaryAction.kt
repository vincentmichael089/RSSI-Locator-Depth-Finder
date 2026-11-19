package io.github.vincentmichael089.rssidepth.ui.capture

/** What the single primary button does (or shows) in the current state. */
sealed interface PrimaryAction {
    /** Record point [pointIndex] (0-based). [again] is true when that point was recorded before. */
    data class Record(val pointIndex: Int, val again: Boolean) : PrimaryAction

    /** A capture is running: the button is not clickable and fills with [progress] (0..1) while showing the seconds left. */
    data class Recording(val pointIndex: Int, val secondsLeft: Int, val progress: Float = 0f) : PrimaryAction

    /** Signal readings are done and the point waits for GPS: the button is disabled. */
    data class WaitingForGps(val pointIndex: Int) : PrimaryAction

    /**
     * All three points are recorded and the result is shown (it is computed automatically when the
     * third point completes, and again after a redo). There is no more recording to do.
     */
    data object Done : PrimaryAction
}

/**
 * The next step is always the lowest-numbered point that is not recorded, so after a redo of
 * point N the target is N again and the remaining points follow. Pure, so it is unit tested.
 */
fun primaryAction(state: UiState): PrimaryAction {
    state.points.forEachIndexed { i, p ->
        when (p.status) {
            PointStatus.CAPTURING -> return PrimaryAction.Recording(i, p.secondsLeft, p.progress)
            PointStatus.WAITING_FOR_GPS -> return PrimaryAction.WaitingForGps(i)
            else -> Unit
        }
    }
    if (state.result != null) return PrimaryAction.Done
    val next = state.points.indexOfFirst { it.status == PointStatus.EMPTY }
    return if (next >= 0) {
        PrimaryAction.Record(next, again = state.points[next].hasBeenRecorded)
    } else {
        PrimaryAction.Done // all recorded: the result is computed automatically
    }
}
