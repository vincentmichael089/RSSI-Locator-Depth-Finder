package io.github.vincentmichael089.rssidepth.ui.capture

import com.google.common.truth.Truth.assertThat
import io.github.vincentmichael089.rssidepth.domain.GeoPoint
import org.junit.Test

class PrimaryActionTest {
    private val captured = PointState(PointStatus.CAPTURED, hasBeenRecorded = true)
    private val empty = PointState()

    private fun state(vararg p: PointState, result: ResultState? = null) =
        UiState(points = p.toList(), result = result)

    private val result = ResultState(emptyList<GeoPoint>(), Triple(1.0, 1.0, 1.0), emptyList(), false)

    @Test
    fun startsWithPointOne() {
        assertThat(primaryAction(state(empty, empty, empty))).isEqualTo(PrimaryAction.Record(0, again = false))
    }

    @Test
    fun movesOnThroughThePointsInOrder() {
        assertThat(primaryAction(state(captured, empty, empty))).isEqualTo(PrimaryAction.Record(1, again = false))
        assertThat(primaryAction(state(captured, captured, empty))).isEqualTo(PrimaryAction.Record(2, again = false))
    }

    @Test
    fun allThreeRecordedMeansDoneBecauseTheResultIsAutomatic() {
        assertThat(primaryAction(state(captured, captured, captured))).isEqualTo(PrimaryAction.Done)
    }

    @Test
    fun afterRedoOfAMiddlePointTheTargetIsThatPointAgain() {
        val redone = PointState(hasBeenRecorded = true)
        assertThat(primaryAction(state(captured, redone, captured))).isEqualTo(PrimaryAction.Record(1, again = true))
    }

    @Test
    fun afterRedoOfPointOneItIsFirstThenTheRemainingPoints() {
        val redone = PointState(hasBeenRecorded = true)
        assertThat(primaryAction(state(redone, captured, empty))).isEqualTo(PrimaryAction.Record(0, again = true))
        // Point 1 done again: continue with the first point that is still empty.
        assertThat(primaryAction(state(captured, captured, empty))).isEqualTo(PrimaryAction.Record(2, again = false))
    }

    @Test
    fun lowestNumberedMissingPointWinsWhenSeveralAreEmpty() {
        assertThat(primaryAction(state(captured, empty, PointState(hasBeenRecorded = true))))
            .isEqualTo(PrimaryAction.Record(1, again = false))
    }

    @Test
    fun whileCapturingItShowsTheSecondsLeft() {
        val recording = PointState(PointStatus.CAPTURING, progress = 0.3f, secondsLeft = 7)
        assertThat(primaryAction(state(captured, recording, empty))).isEqualTo(PrimaryAction.Recording(1, 7, 0.3f))
    }

    @Test
    fun whileWaitingForGpsItSaysSo() {
        val waiting = PointState(PointStatus.WAITING_FOR_GPS)
        assertThat(primaryAction(state(waiting, empty, empty))).isEqualTo(PrimaryAction.WaitingForGps(0))
    }

    @Test
    fun noButtonOnceTheResultIsShown() {
        assertThat(primaryAction(state(captured, captured, captured, result = result))).isEqualTo(PrimaryAction.Done)
    }

    @Test
    fun capturingTakesPriorityOverAResult() {
        val recording = PointState(PointStatus.CAPTURING, secondsLeft = 3)
        assertThat(primaryAction(state(recording, captured, captured, result = result)))
            .isEqualTo(PrimaryAction.Recording(0, 3, 0f))
    }
}
