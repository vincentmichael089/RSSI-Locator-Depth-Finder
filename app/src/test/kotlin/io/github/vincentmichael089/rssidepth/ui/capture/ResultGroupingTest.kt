package io.github.vincentmichael089.rssidepth.ui.capture

import com.google.common.truth.Truth.assertThat
import io.github.vincentmichael089.rssidepth.domain.DeviceFailure
import io.github.vincentmichael089.rssidepth.domain.GeoPoint
import io.github.vincentmichael089.rssidepth.domain.LocalPoint
import io.github.vincentmichael089.rssidepth.domain.TetrahedronError
import org.junit.Test

class ResultGroupingTest {
    private fun located(id: Int, depth: Double, signal: Double, surfaceLimited: Boolean = false) =
        DeviceOutcome.Located(
            id, false, depth, LocalPoint(0.0, 0.0), GeoPoint(0.0, 0.0), signal, isSurfaceLimited = surfaceLimited,
        )

    private fun missing(id: Int, vararg points: Int, known: Boolean = false) =
        DeviceOutcome.Unresolved(id, known, DeviceFailure.MissingAtPoints(points.toList()))

    private fun geometry(id: Int, e: TetrahedronError) = DeviceOutcome.Unresolved(id, false, DeviceFailure.Geometry(e))

    @Test
    fun locatedAreSortedByDepthThenStrongerSignal() {
        val sorted = sortLocated(
            listOf(located(1, 3.0, -70.0), located(2, 1.0, -80.0), located(3, 3.0, -60.0), located(4, 2.0, -90.0)),
        )
        assertThat(sorted.map { it.id }).containsExactly(2, 4, 3, 1).inOrder()
    }

    @Test
    fun uncertainDepthsComeAfterKnownDepths() {
        val sorted = sortLocated(
            listOf(
                located(1, 0.0, -50.0, surfaceLimited = true), located(2, 4.0, -80.0),
                located(3, 0.0, -70.0, surfaceLimited = true), located(4, 1.0, -90.0),
            ),
        )
        assertThat(sorted.map { it.id }).containsExactly(4, 2, 1, 3).inOrder()
    }

    @Test
    fun equalDepthsToTheMillimeterFallBackToSignal() {
        val sorted = sortLocated(listOf(located(1, 2.0004, -80.0), located(2, 2.0001, -60.0)))
        assertThat(sorted.map { it.id }).containsExactly(2, 1).inOrder()
    }

    @Test
    fun failuresAreGroupedByReasonWithCounts() {
        val groups = groupFailures(
            listOf(
                missing(1, 2), missing(2, 2, known = true), missing(3, 3), missing(4, 2),
                geometry(5, TetrahedronError.InconsistentEdges), geometry(6, TetrahedronError.InconsistentEdges),
                geometry(7, TetrahedronError.DegenerateBase),
            ),
        )
        assertThat(groups.map { it.failure to it.count }).containsExactly(
            DeviceFailure.MissingAtPoints(listOf(2)) to 3,
            DeviceFailure.MissingAtPoints(listOf(3)) to 1,
            DeviceFailure.Geometry(TetrahedronError.DegenerateBase) to 1,
            DeviceFailure.Geometry(TetrahedronError.InconsistentEdges) to 2,
        ).inOrder()
        assertThat(groups.first().knownCount).isEqualTo(1)
    }

    @Test
    fun noFailuresGiveNoGroups() {
        assertThat(groupFailures(emptyList())).isEmpty()
    }
}
