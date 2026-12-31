package art.plume.core

import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * THE QUERY THAT NEVER RETURNS.
 *
 * [SurfaceMesh.nearestPoint] searches by growing a radius until it has found
 * something nearer than the radius, or the radius has passed the scene. Both
 * of those are floating-point comparisons, and both are false for every value
 * of a NaN — so a single bad coordinate turned the search into an infinite
 * loop. It is called once per point per motion sample by the tools that sweep,
 * on the UI thread, which makes it the difference between a stroke in the
 * wrong place and an app that stops responding and is killed.
 *
 * Run on another thread with a deadline, because the failure mode of the thing
 * being tested is "does not finish": an assertion cannot catch that from
 * inside, and a test that hangs is no better than the bug.
 */
class NearestPointGuardTest {

    private fun mesh(): SurfaceMesh {
        val g = Guides.createFromStroke(
            (0 until 16).map { Vec3(-0.4 + it * 0.05, 0.0, 0.0) },
            Vec3(0.0, 0.0, -1.0), Vec3(1.0, 0.0, 0.0), 4.0,
        )!!
        return g.surface!!.mesh
    }

    private fun finishes(p: Vec3): Boolean {
        val m = mesh()
        var done = false
        val t = Thread {
            m.nearestPoint(p, Vec3())
            done = true
        }
        t.isDaemon = true
        t.start()
        t.join(5_000)
        return done
    }

    @Test
    fun `a query that is not a number gives up instead of spinning`() {
        for (bad in listOf(
            Vec3(Double.NaN, 0.0, 0.0),
            Vec3(0.0, Double.NaN, 0.0),
            Vec3(Double.NaN, Double.NaN, Double.NaN),
            Vec3(Double.POSITIVE_INFINITY, 0.0, 0.0),
            Vec3(0.0, 0.0, Double.NEGATIVE_INFINITY),
        )) {
            assertTrue(finishes(bad), "nearestPoint never returned for $bad")
        }
    }

    @Test
    fun `an ordinary query is nowhere near the guard`() {
        /* the bound must be slack enough that no real query can reach it, or
           it would be silently answering "not found" for honest input */
        val m = mesh()
        val out = Vec3()
        for (k in 0 until 40) {
            val p = Vec3(-1.0 + k * 0.05, 0.6, 0.3)
            m.nearestPoint(p, out)
            assertTrue(
                out.distanceTo(p) < 3.0 && m.lastTriangle >= 0,
                "an ordinary query at $p found nothing",
            )
        }
    }
}
