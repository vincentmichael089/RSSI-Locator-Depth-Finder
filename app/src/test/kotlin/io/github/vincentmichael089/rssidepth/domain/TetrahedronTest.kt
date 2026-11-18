package io.github.vincentmichael089.rssidepth.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.sqrt

class TetrahedronTest {
    private fun success(r: TetrahedronResult): TetrahedronGeometry {
        assertThat(r).isInstanceOf(TetrahedronResult.Success::class.java)
        return (r as TetrahedronResult.Success).geometry
    }

    private fun error(r: TetrahedronResult): TetrahedronError {
        assertThat(r).isInstanceOf(TetrahedronResult.Failure::class.java)
        return (r as TetrahedronResult.Failure).error
    }

    @Test
    fun regularTetrahedronEdgeOneHasVolumeSqrt2Over12() {
        val g = success(Tetrahedron.solve(1.0, 1.0, 1.0, 1.0, 1.0, 1.0))
        assertThat(g.volume).isWithin(1e-12).of(sqrt(2.0) / 12.0)
        assertThat(g.baseArea).isWithin(1e-12).of(sqrt(3.0) / 4.0)
        assertThat(g.height).isWithin(1e-12).of(sqrt(2.0 / 3.0))
        // Apex projects to the centroid: circumradius of the unit triangle.
        val r = 1.0 / sqrt(3.0)
        assertThat(g.horizontal.toP1).isWithin(1e-9).of(r)
        assertThat(g.horizontal.toP2).isWithin(1e-9).of(r)
        assertThat(g.horizontal.toP3).isWithin(1e-9).of(r)
    }

    @Test
    fun rightAngleCornerBuiltFrom3dCoordinates() {
        // P1=(0,0,0) P2=(3,0,0) P3=(0,4,0), apex=(0,0,5): V = 3*4/2*5/3 = 10, height 5.
        val g = success(
            Tetrahedron.solve(
                p1p2 = 3.0, p1p3 = 4.0, p2p3 = 5.0,
                slantP1 = 5.0, slantP2 = sqrt(34.0), slantP3 = sqrt(41.0),
            ),
        )
        assertThat(g.baseArea).isWithin(1e-12).of(6.0)
        assertThat(g.volume).isWithin(1e-9).of(10.0)
        assertThat(g.height).isWithin(1e-9).of(5.0)
        assertThat(g.horizontal.toP1).isWithin(1e-6).of(0.0)
        assertThat(g.horizontal.toP2).isWithin(1e-6).of(3.0)
        assertThat(g.horizontal.toP3).isWithin(1e-6).of(4.0)
    }

    @Test
    fun apexInBasePlaneGivesZeroHeight() {
        // Apex at (1,1,0) inside base plane: slants are planar distances.
        val g = success(
            Tetrahedron.solve(3.0, 4.0, 5.0, sqrt(2.0), sqrt(5.0), sqrt(10.0)),
        )
        assertThat(g.height).isWithin(1e-6).of(0.0)
    }

    @Test
    fun nanInputIsRejected() {
        val e = error(Tetrahedron.solve(Double.NaN, 1.0, 1.0, 1.0, 1.0, 1.0))
        assertThat(e).isInstanceOf(TetrahedronError.InvalidInput::class.java)
    }

    @Test
    fun infiniteInputIsRejected() {
        val e = error(Tetrahedron.solve(1.0, 1.0, 1.0, Double.POSITIVE_INFINITY, 1.0, 1.0))
        assertThat(e).isInstanceOf(TetrahedronError.InvalidInput::class.java)
    }

    @Test
    fun negativeInputIsRejectedNotAbsolute() {
        val e = error(Tetrahedron.solve(1.0, 1.0, 1.0, -1.0, 1.0, 1.0))
        assertThat(e).isInstanceOf(TetrahedronError.InvalidInput::class.java)
    }

    @Test
    fun zeroBaseEdgeIsRejected() {
        val e = error(Tetrahedron.solve(0.0, 1.0, 1.0, 1.0, 1.0, 1.0))
        assertThat(e).isInstanceOf(TetrahedronError.InvalidInput::class.java)
    }

    @Test
    fun triangleInequalityViolationIsReported() {
        val e = error(Tetrahedron.solve(1.0, 1.0, 5.0, 3.0, 3.0, 3.0))
        assertThat(e).isEqualTo(TetrahedronError.TriangleInequalityViolated)
    }

    @Test
    fun collinearBaseIsDegenerate() {
        val e = error(Tetrahedron.solve(3.0, 4.0, 7.0, 5.0, 5.0, 5.0))
        assertThat(e).isEqualTo(TetrahedronError.DegenerateBase)
    }

    @Test
    fun nearlyCollinearBaseIsDegenerate() {
        val e = error(Tetrahedron.solve(10.0, 10.0, 20.0 - 1e-12, 12.0, 12.0, 12.0))
        assertThat(e).isEqualTo(TetrahedronError.DegenerateBase)
    }

    @Test
    fun inconsistentSlantEdgesAreReported() {
        // Apex distances of 1 m from points 10 m apart cannot meet.
        val e = error(Tetrahedron.solve(10.0, 10.0, 10.0, 1.0, 1.0, 1.0))
        assertThat(e).isEqualTo(TetrahedronError.InconsistentEdges)
    }

    @Test
    fun slantShorterThanHeightYieldsNoHorizontalDistance() {
        assertThat(Tetrahedron.horizontalDistance(slant = 2.0, height = 3.0)).isNull()
        assertThat(Tetrahedron.horizontalDistance(slant = 5.0, height = 3.0)!!).isWithin(1e-12).of(4.0)
        assertThat(Tetrahedron.horizontalDistance(slant = 3.0, height = 3.0)!!).isWithin(1e-12).of(0.0)
    }

    @Test
    fun heronAreaOfRightTriangle() {
        assertThat(Tetrahedron.heronArea(3.0, 4.0, 5.0)).isWithin(1e-12).of(6.0)
    }
}
