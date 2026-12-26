package art.plume.anvil

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.MotionEvent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import art.plume.core.Camera
import art.plume.core.GuideEditing
import art.plume.core.GuideScene
import art.plume.core.Guides
import art.plume.core.Rgba
import art.plume.core.Sketch
import art.plume.core.Stroke
import art.plume.core.Vec3
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Test
import org.junit.runner.RunWith

/**
 * USE THE APP, WITH TOUCHES.
 *
 * Every event goes in at the window and through the whole of the app's own
 * input path. They are dispatched in process because `adb shell input` starts
 * a virtual machine per event, and on a slow emulator a pen that moves once in
 * four seconds is not drawing: every stroke turns into hold-to-shape.
 */
@RunWith(AndroidJUnit4::class)
class DriveTest {

    private val inst = InstrumentationRegistry.getInstrumentation()

    private fun log(s: String) = android.util.Log.i("ANVILDRIVE", s)

    private fun <T> grab(target: Any, name: String): T {
        val f = generateSequence<Class<*>>(target.javaClass) { it.superclass }
            .mapNotNull { runCatching { it.getDeclaredField(name) }.getOrNull() }.first()
        f.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        return f.get(target) as T
    }

    private fun set(target: Any, name: String, v: Any) {
        val f = generateSequence<Class<*>>(target.javaClass) { it.superclass }
            .mapNotNull { runCatching { it.getDeclaredField(name) }.getOrNull() }.first()
        f.isAccessible = true
        f.set(target, v)
    }

    private fun call(target: Any, name: String) {
        val m = generateSequence<Class<*>>(target.javaClass) { it.superclass }
            .mapNotNull { runCatching { it.getDeclaredMethod(name) }.getOrNull() }.first()
        m.isAccessible = true
        m.invoke(target)
    }

    private fun shoot(name: String): Bitmap {
        Thread.sleep(2500)
        val bmp = inst.uiAutomation.takeScreenshot() ?: error("no screenshot")
        val dir = File(inst.targetContext.filesDir, "shots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        log("shot $name")
        return bmp.copy(Bitmap.Config.ARGB_8888, false)
    }

    /** How many pixels in the middle of the picture [test] is true of. */
    private fun Bitmap.count(test: (r: Int, g: Int, b: Int) -> Boolean): Int {
        var n = 0
        for (y in height / 8 until height * 3 / 4 step 2) for (x in width / 8 until width * 3 / 4 step 2) {
            val c = getPixel(x, y)
            if (test(c shr 16 and 255, c shr 8 and 255, c and 255)) n++
        }
        return n
    }

    private fun orange(r: Int, g: Int, b: Int) = r > 230 && g in 100..170 && b < 90

    /** One pen stroke. Each event carries [batch] samples, as a fast pen's do. */
    private fun ActivityScenario<MainActivity>.pen(
        path: List<Pair<Float, Float>>, batch: Int = 1, stepMs: Long = 8, beforeLift: () -> Unit = {},
    ): Long {
        val down = SystemClock.uptimeMillis()
        var worst = 0L
        fun send(action: Int, pts: List<Pair<Float, Float>>) = onActivity { act ->
            val at = SystemClock.uptimeMillis()
            val e = MotionEvent.obtain(down, at, action, pts[0].first, pts[0].second, 0)
            for (p in pts.drop(1)) e.addBatch(at, p.first, p.second, 1f, 1f, 0)
            act.window.decorView.dispatchTouchEvent(e)
            e.recycle()
            worst = maxOf(worst, SystemClock.uptimeMillis() - at)
        }
        send(MotionEvent.ACTION_DOWN, path.take(1))
        for (c in path.drop(1).chunked(batch)) { send(MotionEvent.ACTION_MOVE, c); Thread.sleep(stepMs) }
        beforeLift()
        send(MotionEvent.ACTION_UP, path.takeLast(1))
        return worst
    }

    private fun line(x0: Float, y0: Float, x1: Float, y1: Float, n: Int, f: (Float) -> Float = { 0f }) =
        (0..n).map { val t = it / n.toFloat(); (x0 + (x1 - x0) * t) to (y0 + (y1 - y0) * t + f(t)) }

    private fun open(block: ActivityScenario<MainActivity>.() -> Unit) =
        ActivityScenario.launch(MainActivity::class.java).use { sc ->
            sc.onActivity { act ->
                grab<Chrome>(act, "chrome").onOpenWork(null)
                call(act, "endWalk")
                call(act, "resetView")
                call(act, "pushCamera")
            }
            Thread.sleep(1500)
            sc.block()
        }

    private fun ActivityScenario<MainActivity>.tool(t: Tool) =
        onActivity { grab<Chrome>(it, "chrome").onTool(t); grab<Chrome>(it, "chrome").setTool(t) }

    private fun doughnut(act: MainActivity) {
        val scene = grab<GuideScene>(act, "guides")
        val prof = (0 until 40).map { val a = it / 39.0 * 2 * PI; Vec3(cos(a) * 0.18, sin(a) * 0.18, 0.0) }
        val g = Guides.createFromStroke(prof, Vec3(0.0, 0.0, -1.0), Vec3(1.0, 0.0, 0.0), 4.0)!!
        val rim = g.anchorRow!!.first()
        GuideEditing.bend(g, (0 until 64).map {
            val th = it / 63.0 * 2 * PI
            Vec3(rim.x + sin(th) * 0.6, rim.y, rim.z + (cos(th) - 1.0) * 0.6)
        })
        scene.setActive(g)
        call(act, "pushGuides")
    }

    private fun ActivityScenario<MainActivity>.orbit(dx: Double, dy: Double) =
        onActivity { grab<Chrome>(it, "chrome").onNavOrbit(dx, dy) }

    /** Draw a guide, paint on it, turn it, and use the eraser. */
    @Test
    fun a_draw(): Unit = open {
        tool(Tool.GUIDE)
        pen(line(380f, 420f, 900f, 420f, 60) { sin(it * 6f) * 90f }) { shoot("a1-guide-under-pen") }
        shoot("a2-guide-made")
        onActivity { set(it, "sizeMM", 40.0) }
        for (k in 0 until 4) pen(line(450f, 380f + k * 26f, 820f, 380f + k * 26f, 50) { sin(it * 6f) * 60f })
        onActivity { log("curves drawn: ${grab<Sketch>(it, "sketch").strokes.size}") }
        shoot("a3-painted")
        orbit(160.0, 60.0)
        shoot("a4-painted-turned")
        tool(Tool.ERASE)
        pen(line(600f, 300f, 620f, 560f, 40))
        shoot("a5-eraser-panel")
    }

    /** Fill a doughnut and look at it from both sides. */
    @Test
    fun b_fill(): Unit = open {
        onActivity { act ->
            doughnut(act)
            set(act, "color", Rgba(0.35, 0.55, 0.95))
            call(act, "fillActiveGuide")
            grab<GuideScene>(act, "guides").close()
            call(act, "pushGuides")
        }
        /* it has to turn up ON ITS OWN: the surface only draws when it is
           asked to, and nothing after this asks */
        var paint = 0
        for (i in 0 until 10) {
            paint = shoot("b1-fill").count { r, g, b -> b > 180 && b > r + 90 }
            log("fill, look $i: $paint painted pixels")
            if (paint > 5000) break
        }
        check(paint > 5000) { "the fill never appeared ($paint)" }
        orbit(500.0, -120.0)
        shoot("b2-fill-turned")
    }

    /**
     * See-through curves in front of see-through curves, the far ones drawn
     * LAST. Where they cross, the near colour has to win; before
     * [SketchRenderer.drawSeeThrough] the last one drawn did.
     */
    @Test
    fun c_overlap(): Unit = open {
        onActivity { act ->
            val sketch = grab<Sketch>(act, "sketch")
            val cam = grab<Camera>(act, "camera")
            val fwd = Vec3(); cam.forward(fwd)
            val group = sketch.ensureGroup().id
            val near = Rgba(0.10, 0.65, 0.25); val far = Rgba(0.90, 0.15, 0.15)
            val right = Vec3(); val up = Vec3(); val back = Vec3(); cam.basis(right, up, back)
            for ((k, colour) in listOf(-0.4 to near, 0.4 to far)) for (i in 0 until 9) {
                val s = Stroke(brush = "pen", color = colour, baseRadius = 0.05, opacity = 0.7)
                s.group = group; s.pressureTarget = "none"
                for (j in 0..20) {
                    val u = -0.7 + j * 0.07; val v = -0.4 + i * 0.1
                    val (a, b) = if (k < 0) u to v else v * 1.4 to u
                    s.pts.add(art.plume.core.StrokePoint(
                        cam.pivot + right * a + up * b + fwd * k, pressure = 1.0))
                }
                sketch.add(s)
            }
            call(act, "refreshScene")
        }
        val seen = shoot("c1-seethrough")
        // both layers together are darker than either one over the page
        val near = seen.count { r, g, b -> g > r + 20 && g > b + 20 && r + g + b < 330 }
        val far = seen.count { r, g, b -> r > g + 20 && r > b + 20 && r + g + b < 330 }
        log("overlap: near over far $near, far over near $far")
        check(near > 500) { "the crossings are not in the picture ($near, $far)" }
        check(far * 20 < near) { "ink behind was painted over the ink in front ($far against $near)" }
    }

    /** Smooth hard over a heavy drawing, with a 240Hz pen. */
    @Test
    fun d_smooth(): Unit = open {
        onActivity { act ->
            val scene = grab<GuideScene>(act, "guides")
            val cam = grab<Camera>(act, "camera")
            val fwd = Vec3(); cam.forward(fwd)
            val right = Vec3(); val up = Vec3(); val back = Vec3(); cam.basis(right, up, back)
            val g = Guides.createFromStroke(
                (0 until 40).map { cam.pivot + right * (-0.9 + it * 0.046) + up * (sin(it * 0.16) * 0.15) },
                fwd, right, cam.radius,
            )!!
            scene.setActive(g); call(act, "pushGuides")
            val sketch = grab<Sketch>(act, "sketch"); val group = sketch.ensureGroup().id
            val span = art.plume.core.GuidePainting.surfaceSpan(g)!!
            for (i in 0 until 40) {
                val s = Stroke(brush = "pen", color = Rgba(0.2, 0.3, 0.8), baseRadius = 0.004)
                s.group = group; s.guideId = g.id
                for (j in 0 until 200) {
                    val h = art.plume.core.GuidePainting.sampleSurface(
                        g, span.lu * (0.02 + j * 0.0048),
                        span.lv * (0.1 + i * 0.02) + (if (j % 2 == 0) 0.006 else -0.006),
                    ) ?: continue
                    s.pts.add(art.plume.core.StrokePoint(h.point.copy(), pressure = 1.0, nrm = h.normal.copy()))
                }
                art.plume.core.Nib.freezeFrames(s); sketch.add(s)
            }
            set(act, "sizeMM", 60.0)
            call(act, "refreshScene")
        }
        orbit(160.0, 60.0)
        shoot("d1-before-smooth")
        tool(Tool.SMOOTH)
        val t0 = SystemClock.uptimeMillis()
        var worst = 0L
        worst = pen(line(380f, 450f, 700f, 450f, 60), batch = 4, stepMs = 16)
        val points = IntArray(1)
        onActivity { points[0] = grab<Sketch>(it, "sketch").strokes.sumOf { s -> s.pts.size } }
        log("smooth over ${points[0]} points: ${SystemClock.uptimeMillis() - t0}ms for the drag, worst event ${worst}ms")
        shoot("d2-after-smooth")
    }

    /** Leave the app and come back, which takes the GL context away. */
    @Test
    fun e_away(): Unit = open {
        tool(Tool.GUIDE)
        pen(line(380f, 420f, 900f, 420f, 60) { sin(it * 6f) * 90f })
        for (k in 0 until 3) pen(line(450f, 380f + k * 30f, 820f, 380f + k * 30f, 50) { sin(it * 6f) * 60f })
        val before = shoot("e1-before").count(::orange)
        moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        Thread.sleep(2000)
        moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        /* the window comes back in its own time; what is being asked is
           whether the line ever does */
        var after = 0
        for (i in 0 until 6) {
            Thread.sleep(2000)
            after = shoot("e2-back-again").count(::orange)
            if (after > before / 2) break
        }
        log("starting line: $before orange pixels before, $after after")
        check(before > 40) { "no starting line to lose ($before)" }
        check(after > before / 2) { "the starting line did not come back ($before, then $after)" }
    }
}
