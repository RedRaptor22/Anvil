package art.plume.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The rule that stops a sweeping tool doing 240 applications a second of work
 * the display shows 60 of. Both halves are asserted, because either one alone
 * is a different tool: distance only would make holding still do nothing at
 * all, and time only would let a fast drag skip over ground it never smoothed.
 */
class BrushStrideTest {

    private val ms = 1_000_000L

    @Test
    fun `the first sample of a sweep always bites`() {
        val s = BrushStride()
        s.reset()
        assertTrue(s.bite(100.0, 100.0, 60.0, 0), "the pen-down did nothing")
    }

    @Test
    fun `samples raining in at one spot are capped at one a frame`() {
        val s = BrushStride()
        s.reset()
        var bites = 0
        /* a quarter of a second of a 240Hz pen held still: sixty samples, and
           at most a frame's worth of them should do any work */
        for (i in 0 until 60) {
            if (s.bite(100.0, 100.0, 60.0, i * 4L * ms)) bites++
        }
        assertTrue(bites in 2..16, "$bites bites out of 60 samples over 240ms")
    }

    @Test
    fun `holding still still smooths, just not sixty times over`() {
        val s = BrushStride()
        s.reset()
        var bites = 0
        for (i in 0 until 60) if (s.bite(7.0, 7.0, 60.0, i * 4L * ms)) bites++
        assertTrue(bites > 1, "holding still stopped working entirely")
    }

    @Test
    fun `a fast drag bites all the way along, whatever the clock says`() {
        val s = BrushStride()
        s.reset()
        var bites = 0
        /* the whole sweep inside a single frame, which is what a 240Hz pen
           travelling quickly actually delivers */
        for (i in 0 until 40) {
            if (s.bite(i * 20.0, 0.0, 60.0, 0)) bites++
        }
        /* 20px steps against a 60px brush: every step is beyond the stride, so
           none of them may be dropped or the sweep has holes in it */
        assertEquals(40, bites, "a fast drag was thinned out and would leave gaps")
    }

    @Test
    fun `coverage never gaps by more than the stride`() {
        val s = BrushStride()
        s.reset()
        var last: Double? = null
        var worst = 0.0
        for (i in 0 until 400) {
            val x = i * 1.5
            if (s.bite(x, 0.0, 60.0, 0)) {
                last?.let { worst = maxOf(worst, x - it) }
                last = x
            }
        }
        assertTrue(worst <= 60.0 * 0.125 + 1.5, "bites were $worst apart on a 60px brush")
    }
}
