package art.plume.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GridTest {

    @Test
    fun `the grid is one line per metre across forty metres, flat on the ground`() {
        val g = Grid.build(Rgba(0.925, 0.918, 0.953))
        // 41 lines each way, a segment to a cell, two vertices each
        assertEquals((Tune.GRID_DIVISIONS + 1) * Tune.GRID_DIVISIONS * 2 * 2, g.vertexCount)
        /* no segment long enough to have one end in front of you and the
           other behind, bar the few you are standing on */
        for (i in 0 until g.vertexCount step 2) {
            val dx = g.positions[i * 3 + 3] - g.positions[i * 3]
            val dz = g.positions[i * 3 + 5] - g.positions[i * 3 + 2]
            assertEquals(1f, dx + dz, 1e-4f, "segment $i is not one metre")
        }
        for (i in 0 until g.vertexCount) {
            assertEquals(0f, g.positions[i * 3 + 1], "grid vertex $i is off the ground plane")
            assertTrue(kotlin.math.abs(g.positions[i * 3]) <= Tune.GRID_EXTENT / 2 + 1e-6)
            assertTrue(kotlin.math.abs(g.positions[i * 3 + 2]) <= Tune.GRID_EXTENT / 2 + 1e-6)
        }
    }

    @Test
    fun `grid lines contrast against the page, whichever way the page goes`() {
        val light = Rgba(0.925, 0.918, 0.953)
        val dark = Rgba(0.09, 0.09, 0.11)

        val (lMajor, lMinor) = Grid.gridColors(light)
        assertTrue(Grid.luminance(lMajor) < Grid.luminance(light), "light page needs darker lines")
        assertTrue(Grid.luminance(lMinor) < Grid.luminance(light))
        // the centre line is the stronger of the two
        assertTrue(Grid.luminance(lMajor) < Grid.luminance(lMinor))

        val (dMajor, dMinor) = Grid.gridColors(dark)
        assertTrue(Grid.luminance(dMajor) > Grid.luminance(dark), "dark page needs lighter lines")
        assertTrue(Grid.luminance(dMajor) > Grid.luminance(dMinor))
    }

    @Test
    fun `the two centre lines are the ones picked out`() {
        val bg = Rgba(0.925, 0.918, 0.953)
        val (major, _) = Grid.gridColors(bg)
        val g = Grid.build(bg)
        var majorVertices = 0
        for (i in 0 until g.vertexCount) {
            if (kotlin.math.abs(g.colors[i * 4] - major.r.toFloat()) < 1e-6) majorVertices++
        }
        // one line through the origin in each direction, two vertices to a cell
        assertEquals(Tune.GRID_DIVISIONS * 2 * 2, majorVertices)
    }

    @Test
    fun `the grid is whole where you draw and gone by its edge`() {
        val g = Grid.build(Rgba(0.925, 0.918, 0.953))
        for (i in 0 until g.vertexCount) {
            val r = Math.hypot(g.positions[i * 3].toDouble(), g.positions[i * 3 + 2].toDouble())
            val a = g.colors[i * 4 + 3]
            if (r <= 8.0) assertEquals(0.85f, a, 1e-6f, "faded at $r m")
            if (r >= 20.0) assertEquals(0f, a, 1e-6f, "still there at $r m")
        }
    }

    @Test
    fun `the axis is red green blue through the origin`() {
        val a = Grid.axis()
        val per = a.vertexCount / 3
        // X is reddest, Y greenest, Z bluest
        for (axis in 0..2) for (other in 0..2) if (other != axis) {
            assertTrue(a.colors[axis * per * 4 + axis] > a.colors[axis * per * 4 + other])
        }
        // and each runs, without a gap, symmetrically through zero
        for (axis in 0..2) {
            val first = axis * per * 3
            val last = first + (per - 1) * 3
            for (c in 0..2) assertEquals(
                -a.positions[first + c], a.positions[last + c], 1e-5f,
                "axis $axis component $c is not symmetric about the origin",
            )
            assertEquals(-Tune.AXIS_LENGTH.toFloat(), a.positions[first + axis], 1e-5f)
            for (v in 1 until per - 1 step 2) assertEquals(
                a.positions[first + v * 3 + axis], a.positions[first + v * 3 + 3 + axis], 1e-5f,
                "a gap in axis $axis",
            )
        }
    }
}
