package art.plume.core

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ScreenLineTest {

    private fun ribbon(radius: Double, vararg p: Float): FloatArray {
        val cam = Camera().apply { resize(1200, 800); this.radius = radius; theta = 0.0; phi = Math.PI / 2; apply() }
        val m = FloatArray(16)
        Mat4().also { Mat4.multiply(cam.projection, cam.view, it) }.into(m)
        return ScreenLine.ribbon(p, m, 1200, 800, 8f)
    }

    private fun height(r: FloatArray): Float {
        val ys = r.filterIndexed { i, _ -> i % 3 == 1 }
        return ys.max() - ys.min()
    }

    @Test
    fun `the line is as wide from across the room as from up close`() {
        for (radius in listOf(0.8, 4.0, 60.0)) {
            val r = ribbon(radius, -0.1f, 0f, 0f, 0.1f, 0f, 0f)
            assertEquals(18, r.size)
            assertTrue(abs(height(r) - 8f) < 0.05f, "at $radius it is ${height(r)}px wide")
        }
    }

    @Test
    fun `the part behind the eye is cut off and not mirrored`() {
        val behind = ribbon(4.0, 0f, 0f, 9f, 0f, 0f, 12f)
        assertEquals(0, behind.size, "all of it is behind the eye")
        val through = ribbon(4.0, 0.5f, 0f, 0f, 0.5f, 0f, 9f)
        assertTrue(through.isNotEmpty() && through.all { it.isFinite() })
        // a line on the right stays on the right all the way to the eye
        assertTrue(through.filterIndexed { i, _ -> i % 3 == 0 }.all { it > 600f })
    }
}
