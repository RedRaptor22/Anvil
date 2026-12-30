package art.plume.anvil

import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import art.plume.core.GuideEditing
import art.plume.core.GuideScene
import art.plume.core.Guides
import art.plume.core.Rgba
import art.plume.core.Sketch
import art.plume.core.Stroke
import art.plume.core.StrokePoint
import art.plume.core.Vec3
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Test
import org.junit.runner.RunWith

/**
 * EVERY SCREEN, ONCE, PHOTOGRAPHED.
 *
 * Not a check that anything is right: a way to LOOK at all of it after a
 * change, on whatever size of screen it is run on. Most of what was wrong with
 * this app was plain to see and nobody had seen it. The pictures land in the
 * app's own files, under `tour/`; docs/RELEASE.md says how to fetch them.
 */
@RunWith(AndroidJUnit4::class)
class TourTest {

    private val inst = InstrumentationRegistry.getInstrumentation()

    @Suppress("UNCHECKED_CAST")
    private fun <T> grab(target: Any, name: String): T {
        val f = generateSequence<Class<*>>(target.javaClass) { it.superclass }
            .mapNotNull { runCatching { it.getDeclaredField(name) }.getOrNull() }.first()
        f.isAccessible = true
        return f.get(target) as T
    }

    private fun call(target: Any, name: String) {
        generateSequence<Class<*>>(target.javaClass) { it.superclass }
            .mapNotNull { runCatching { it.getDeclaredMethod(name) }.getOrNull() }.first()
            .also { it.isAccessible = true }.invoke(target)
    }

    private fun shoot(name: String) {
        inst.waitForIdleSync()
        Thread.sleep(2200)
        val bmp = inst.uiAutomation.takeScreenshot() ?: return
        val dir = File(inst.targetContext.filesDir, "tour").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** A vase, turned, with bands of colour round it: something worth a picture. */
    private fun paint(act: MainActivity, seed: Int) {
        val sketch = grab<Sketch>(act, "sketch")
        val group = sketch.ensureGroup().id
        val ink = listOf(
            Rgba(0.95, 0.45, 0.20), Rgba(0.25, 0.45, 0.90), Rgba(0.20, 0.65, 0.45),
            Rgba(0.93, 0.72, 0.25), Rgba(0.55, 0.35, 0.80),
        )
        for (i in 0 until 34) {
            val s = Stroke(
                brush = if (i % 3 == 0) "taper" else "pen",
                color = ink[(i + seed) % ink.size], baseRadius = 0.012 + (i % 4) * 0.004,
            )
            s.group = group; s.pressureTarget = "none"
            val h = -0.6 + i * 0.037
            val r = 0.34 + 0.16 * sin((h + 0.6) * 4.2 + seed)
            for (j in 0..90) {
                val a = j / 90.0 * 2 * PI
                val wob = 0.02 * sin(a * (3 + seed) + i * 0.35)
                s.pts.add(StrokePoint(Vec3(cos(a) * (r + wob), h + wob, sin(a) * (r + wob)), pressure = 1.0))
            }
            sketch.add(s)
        }
        call(act, "resetView"); call(act, "pushCamera"); call(act, "refreshScene")
    }

    private fun guide(act: MainActivity) {
        val prof = (0 until 40).map { val a = it / 39.0; Vec3(a * 1.2 - 0.6, sin(a * 6) * 0.2, 0.0) }
        val g = Guides.createFromStroke(prof, Vec3(0.0, 0.0, -1.0), Vec3(1.0, 0.0, 0.0), 1.6)!!
        val rim = g.anchorRow!!.first()
        GuideEditing.bend(g, (0 until 32).map {
            val th = it / 31.0 * PI * 0.8
            Vec3(rim.x + sin(th) * 0.4, rim.y, rim.z + (cos(th) - 1.0) * 0.6)
        })
        grab<GuideScene>(act, "guides").setActive(g)
        call(act, "pushGuides")
    }

    @Test
    fun look_at_everything() {
        ActivityScenario.launch(MainActivity::class.java).use { sc ->
            fun step(name: String, act: (MainActivity, Chrome) -> Unit) {
                sc.onActivity { act(it, grab(it, "chrome")) }
                shoot(name)
            }
            val compact = inst.targetContext.resources.configuration.screenWidthDp < 720
            step("01-home") { _, _ -> }
            step("02-walk") { _, c -> c.onOpenWork(null) }
            step("03-canvas-empty") { a, _ -> call(a, "endWalk") }
            step("04-drawing") { a, _ -> paint(a, 0) }
            step("05-guide") { a, _ -> guide(a) }
            step("05b-primitive") { _, c -> c.onTool(Tool.PRIM); c.setTool(Tool.PRIM) }
            step("05c-eraser") { _, c -> c.onStageCancel(); c.onTool(Tool.ERASE); c.setTool(Tool.ERASE) }
            step("05d-liquify") { _, c ->
                c.onSelectAll(); c.onTool(Tool.LIQUIFY); c.setTool(Tool.LIQUIFY)
            }
            step("06-settings") { a, c -> c.onLiquifyClose(); call(a, "deselectAll"); c.onTool(Tool.DRAW); c.setTool(Tool.DRAW); if (grab<GuideScene>(a, "guides").active != null) call(a, "closeActiveGuide"); c.onAction(Action.MENU) }
            step("07-stage") { _, c -> c.setMenu(false); c.toggleStage() }
            step("08-stage-scene") { _, c -> grab<Tabs>(c, "stageTabs").let { t -> t.getChildAt(2).performClick() } }
            if (compact) {
                step("09-tools") { _, c -> c.toggleSheet(grab(c, "toolPill")) }
                step("10-brush") { _, c -> c.toggleSheet(grab(c, "brushRail")) }
            } else step("09-stage-closed") { _, c -> c.closeTop() }
            step("11-brushes") { _, c ->
                val m = c.javaClass.getDeclaredMethod("showPopover", android.view.View::class.java)
                m.isAccessible = true; m.invoke(c, grab(c, "brushGrid"))
            }
            step("12-colour") { _, c ->
                val m = c.javaClass.getDeclaredMethod("showPopover", android.view.View::class.java)
                m.isAccessible = true; m.invoke(c, grab(c, "colorCard"))
            }
            step("13-selected") { _, c -> while (c.closeTop()) Unit; c.onSelectAll() }
            if (compact) step("13a-move") { _, c -> c.toggleSheet(grab(c, "joyPanel")) }
            step("13b-export") { _, c -> c.onAction(Action.EXPORT) }
            step("14-rendered") { a, c ->
                c.closeTop(); call(a, "deselectAll"); c.onEnv(EnvToggle.RENDER)
            }
            step("15-dark-page") { _, c -> c.onEnv(EnvToggle.RENDER); c.onInput(InputToggle.THEME) }
            step("16-toast") { _, c -> c.toast(inst.targetContext.getString(R.string.group_hint)) }
            step("17-second") { a, c -> c.onOpenWork(null); paint(a, 2) }
            step("18-home-full") { _, c -> c.onAction(Action.HOME) }
            step("19-home-picked") { a, c ->
                val id = grab<List<Chrome.HomeItem>>(c, "homeItems").first().id
                grab<MutableSet<String>>(c, "homePicked").add(id); call(a, "pushHome")
            }
            step("20-delete") { _, c -> c.onHomeDelete(grab<Set<String>>(c, "homePicked").toList()) }
            step("21-rename") { _, c -> c.closeTop(); c.onHomeRename(grab<Set<String>>(c, "homePicked").toList()) }
            step("22-home-settings") { _, c -> c.closeTop(); c.clearHomePicks(); c.onAction(Action.MENU) }
            step("23-about") { _, c -> c.setMenu(false); c.onAction(Action.ABOUT) }
        }
        val night = inst.targetContext.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        android.util.Log.i("ANVILTOUR", "done, night=$night")
    }
}
