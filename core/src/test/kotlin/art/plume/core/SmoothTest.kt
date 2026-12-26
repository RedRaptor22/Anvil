package art.plume.core

import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * THE SMOOTH TOOL, WHICH LAGGED AND THEN TOOK THE APP DOWN WITH IT.
 *
 * It moved the points under the brush and then re-snapped THE WHOLE CURVE to
 * the guide — a nearest-point query against a twelve-thousand-triangle mesh
 * for every point of every curve it had touched, on every motion sample, on
 * the UI thread. Measured on a desktop over a large sketch: 23.3ms a sample
 * with the reprojection against 0.62ms without it. A stylus reports faster
 * than the display refreshes, so the queue never drained.
 *
 * The timings are not asserted here — a wall clock in CI measures the runner,
 * not the code. What is asserted is the WORK, which is what actually changed:
 * a sample may only touch the points under the brush. That is also the
 * correctness half of the same bug, and the reason to prefer it as the
 * measurement: re-snapping a point that had not moved dragged it to wherever
 * the surface had got to, so a tool aimed at one end of a curve was quietly
 * editing the other.
 */
class SmoothTest {

    private class Scene {
        val cam = Camera().apply { resize(1440, 2560); radius = 4.0; apply() }
        val guide: Guide = Guides.createFromStroke(
            (0 until 24).map {
                val a = -0.9 + it / 23.0 * 1.8
                Vec3(a * 0.35, sin(a * 1.4) * 0.18, 0.0)
            },
            Vec3(0.0, 0.0, -1.0), Vec3(1.0, 0.0, 0.0), 4.0,
        )!!
        val mesh: SurfaceMesh get() = guide.surface!!.mesh
        val sketch = Sketch()

        /** A long curve laid across the guide, deliberately jagged. */
        fun addWobblyStroke(points: Int = 200): Stroke {
            val st = Stroke(brush = "pen", baseRadius = 7.0 * MM)
            st.guideId = guide.id
            st.group = sketch.ensureGroup().id
            for (j in 0 until points) {
                val u = j.toDouble() / (points - 1)
                val p = Vec3(-0.30 + u * 0.60, (if (j % 2 == 0) 0.004 else -0.004), 0.0)
                mesh.nearestPoint(p, p)
                val n = GuidePainting.project(guide, Ray(cam.eye.copy(), (p - cam.eye).normalize()))!!.normal
                st.pts.add(StrokePoint(p.copy(), pressure = 1.0, nrm = n))
            }
            Nib.freezeFrames(st)
            sketch.add(st)
            return st
        }

        fun reproject(): (Stroke) -> SurfaceMesh? = { st -> if (st.guideId != null) mesh else null }

        /** Where a point sits on screen. */
        fun screen(p: Vec3): Vec3 = Vec3().also { cam.worldToScreen(p, it) }
    }

    private fun jaggedness(st: Stroke): Double {
        var total = 0.0
        for (j in 1 until st.pts.size - 1) {
            val a = st.pts[j - 1].p
            val b = st.pts[j].p
            val c = st.pts[j + 1].p
            val mx = (a.x + c.x) * 0.5 - b.x
            val my = (a.y + c.y) * 0.5 - b.y
            val mz = (a.z + c.z) * 0.5 - b.z
            total += kotlin.math.sqrt(mx * mx + my * my + mz * mz)
        }
        return total
    }

    @Test
    fun `it still smooths`() {
        val sc = Scene()
        val st = sc.addWobblyStroke()
        val before = jaggedness(st)
        val at = sc.screen(st.pts[st.pts.size / 2].p)
        repeat(20) {
            Editing.smoothStep(sc.sketch, sc.cam, at.x, at.y, 160.0, Editing.NO_MASK, sc.reproject())
        }
        val after = jaggedness(st)
        assertTrue(after < before * 0.7, "jaggedness went $before -> $after; the tool did nothing")
    }

    @Test
    fun `what it smooths stays on the guide`() {
        val sc = Scene()
        val st = sc.addWobblyStroke()
        val before = Editing.snapshot(listOf(st))
        val at = sc.screen(st.pts[st.pts.size / 2].p)
        repeat(20) {
            Editing.smoothStep(sc.sketch, sc.cam, at.x, at.y, 160.0, Editing.NO_MASK, sc.reproject())
        }
        val probe = Vec3()
        /* while the pen is down it may stray by less than anyone can see */
        for (pt in st.pts) {
            assertTrue(sc.mesh.nearestPoint(pt.p, probe).distanceTo(pt.p) < 0.5 * MM)
        }
        Editing.settle(listOf(st), before, sc.reproject())
        for (pt in st.pts) {
            sc.mesh.nearestPoint(pt.p, probe)
            assertTrue(
                probe.distanceTo(pt.p) < 1e-6,
                "a smoothed point drifted ${probe.distanceTo(pt.p)} off the guide",
            )
        }
    }

    /**
     * THE ONE THAT CAUGHT IT. A brush over one end of a curve must leave the
     * other end alone — byte for byte, because "close enough" is exactly what
     * a stray reprojection looks like.
     */
    @Test
    fun `a brush at one end of a curve does not touch the other`() {
        val sc = Scene()
        val st = sc.addWobblyStroke()
        val before = st.pts.map { it.p.copy() }

        val radiusPx = 90.0
        val at = sc.screen(st.pts[6].p)
        Editing.smoothStep(sc.sketch, sc.cam, at.x, at.y, radiusPx, Editing.NO_MASK, sc.reproject())

        var moved = 0
        var movedOutside = 0
        for (j in st.pts.indices) {
            val s = sc.screen(before[j])
            val dx = s.x - at.x
            val dy = s.y - at.y
            val inside = dx * dx + dy * dy <= radiusPx * radiusPx
            if (st.pts[j].p.distanceTo(before[j]) > 0.0) {
                moved++
                if (!inside) movedOutside++
            }
        }
        assertTrue(moved > 2, "only $moved points moved; the probe is not smoothing anything")
        assertEquals(
            0, movedOutside,
            "$movedOutside points outside the brush were moved — that is the whole-curve " +
                "reprojection, which is both the cost and the wrong behaviour",
        )
    }

    /**
     * The other cost, and the one the first fix missed because it was measured
     * with the guide's protection switched off: whether the guide hides a
     * point is a ray against the whole mesh, asked per point per sample.
     */
    @Test
    fun `a drag asks what the guide hides once per point`() {
        val sc = Scene()
        val st = sc.addWobblyStroke()
        val at = sc.screen(st.pts[st.pts.size / 2].p)
        var asked = 0
        val mask = Editing.oncePerPoint { asked++; false }
        repeat(30) {
            Editing.smoothStep(sc.sketch, sc.cam, at.x, at.y, 400.0, mask, sc.reproject())
        }
        assertTrue(asked in 1..st.pts.size, "asked $asked times about ${st.pts.size} points")
    }

    @Test
    fun `only curves that changed are counted as changed`() {
        val sc = Scene()
        val a = sc.addWobblyStroke()
        val b = sc.addWobblyStroke()
        val before = Editing.snapshot(listOf(a, b))
        b.pts[5].p.x += 0.001
        assertEquals(listOf(1), Editing.changedSince(listOf(a, b), before))
    }

    /**
     * And the ends of a curve are never moved at all: the average that drives
     * the smoothing needs a neighbour on each side.
     */
    @Test
    fun `the two end points are left where they are`() {
        val sc = Scene()
        val st = sc.addWobblyStroke()
        val first = st.pts.first().p.copy()
        val last = st.pts.last().p.copy()
        for (i in 0 until 10) {
            val at = sc.screen(st.pts[i * (st.pts.size - 1) / 9].p)
            Editing.smoothStep(sc.sketch, sc.cam, at.x, at.y, 400.0, Editing.NO_MASK, sc.reproject())
        }
        assertEquals(0.0, st.pts.first().p.distanceTo(first), 0.0)
        assertEquals(0.0, st.pts.last().p.distanceTo(last), 0.0)
    }
}
