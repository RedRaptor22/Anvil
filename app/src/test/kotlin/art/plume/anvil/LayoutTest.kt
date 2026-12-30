package art.plume.anvil

import android.graphics.Rect
import android.view.View
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * NOTHING IN THE TOP-RIGHT COLUMN MAY SIT ON THE NAVIGATION GLOBE.
 *
 * The globe was dropped into a corner that already had tenants: the tool pill
 * at the top, and the mirror bar under it. It cleared the pill and clipped the
 * mirror bar by five pixels — the kind of thing that is invisible in a review
 * and obvious the moment somebody turns the mirror on.
 *
 * `diag` and `stagePanel` are deliberately left out. They are the same slot as
 * each other and have always overlapped it; that is the existing design, not
 * something the globe introduced.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-xhdpi")
class LayoutTest {

    @Suppress("UNCHECKED_CAST")
    private fun <T> f(target: Any, name: String): T {
        val fl = generateSequence(target.javaClass as Class<*>) { it.superclass }
            .mapNotNull { runCatching { it.getDeclaredField(name) }.getOrNull() }.first()
        fl.isAccessible = true
        return fl.get(target) as T
    }

    private fun rectOf(v: View): Rect {
        val p = IntArray(2); v.getLocationInWindow(p)
        return Rect(p[0], p[1], p[0] + v.width, p[1] + v.height)
    }

    private fun check(q: String) {
        org.robolectric.RuntimeEnvironment.setQualifiers(q)
        val act = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val chrome = f<Chrome>(act, "chrome")
        chrome.onOpenWork(null)
        /* the mirror bar only appears when the mirror is on, so it is turned
           on here rather than waited for */
        f<View>(chrome, "mirrorBar").visibility = View.VISIBLE

        val root = f<View>(chrome, "root")
        root.measure(
            View.MeasureSpec.makeMeasureSpec(root.width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(root.height, View.MeasureSpec.EXACTLY),
        )
        root.layout(0, 0, root.width, root.height)

        val globe = rectOf(f<View>(chrome, "navGlobe"))
        assertTrue("$q: the globe was not laid out", globe.width() > 0 && globe.height() > 0)
        assertTrue(
            "$q: the globe runs off the bottom of the screen ($globe in ${root.height})",
            globe.bottom <= root.height,
        )
        for (name in listOf("toolPill", "mirrorBar")) {
            val other = rectOf(f<View>(chrome, name))
            if (other.isEmpty) continue
            assertTrue(
                "$q: $name $other sits on the navigation globe $globe",
                !Rect.intersects(other, globe),
            )
        }
    }

    @Test fun `the globe clears its neighbours on a tablet`() = check("w1280dp-h800dp-xhdpi")

    @Test fun `the globe clears its neighbours on a phone`() = check("w411dp-h891dp-xhdpi")

    @Test fun `the globe clears its neighbours in landscape on a phone`() =
        check("w891dp-h411dp-xhdpi")

    private fun phone(q: String = "w411dp-h891dp-xhdpi"): Pair<MainActivity, Chrome> {
        org.robolectric.RuntimeEnvironment.setQualifiers(q)
        val act = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val chrome = f<Chrome>(act, "chrome")
        chrome.onOpenWork(null)
        lay(chrome)
        return act to chrome
    }

    private fun lay(chrome: Chrome) {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        val root = f<View>(chrome, "root")
        root.measure(
            View.MeasureSpec.makeMeasureSpec(root.width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(root.height, View.MeasureSpec.EXACTLY),
        )
        root.layout(0, 0, root.width, root.height)
    }

    /**
     * The app starts on Home with the canvas not laid out, so anything that
     * measured itself there measured nothing. Every sheet was meant to be off
     * the bottom of the screen by its own height, and was not.
     */
    @Test fun `the first drawing on a phone opens on the canvas and not on a sheet`() {
        val (_, chrome) = phone()
        for (name in listOf("stagePanel", "toolPill", "brushRail", "joyPanel")) {
            assertTrue("$name is open", f<View>(chrome, name).visibility != View.VISIBLE)
        }
        val dock = rectOf(f<View>(chrome, "dock"))
        assertTrue("no dock", dock.height() > 0)

        chrome.toggleStage(); lay(chrome)
        val stage = f<View>(chrome, "stagePanel")
        assertTrue("the Stage did not open", stage.visibility == View.VISIBLE && stage.translationY == 0f)
        assertTrue("the Stage is over the dock", rectOf(stage).bottom <= dock.top)

        chrome.toggleSheet(f(chrome, "brushRail")); lay(chrome)
        assertTrue("two sheets at once", stage.visibility != View.VISIBLE)
        val rail = rectOf(f<View>(chrome, "brushRail"))
        assertTrue("the brush sheet is ${rail.height()}px tall", rail.height() < dock.height() * 2)
        for (part in listOf("sizeVal", "opacityVal", "colorDot")) {
            val r = rectOf(f<View>(chrome, part))
            assertTrue("$part is off the screen at $r", r.width() > 0 && rail.contains(r))
        }
        assertTrue(chrome.closeTop()); lay(chrome)
        assertTrue("Back left it open", f<View>(chrome, "brushRail").visibility != View.VISIBLE)
    }

    /** It lay on top of the button that makes a guide. */
    @Test fun `nothing on a phone covers the guide bar`() {
        val (_, chrome) = phone()
        val bar = rectOf(f<View>(chrome, "ctxBar"))
        assertTrue("no guide bar", bar.width() > 0)
        for (name in listOf("penPill", "dock", "viewInfo", "topLeft", "navGlobe")) {
            val other = rectOf(f<View>(chrome, name))
            assertTrue("$name $other is over the guide bar $bar", !Rect.intersects(other, bar))
        }
    }

    /** Turning a phone and turning it back puts every control where it was. */
    @Test fun `the brush rail survives being a sheet`() {
        val (_, chrome) = phone("w1280dp-h800dp-xhdpi")
        val rail = f<android.widget.LinearLayout>(chrome, "brushRail")
        val before = (0 until rail.childCount).map { rail.getChildAt(it) }
        org.robolectric.RuntimeEnvironment.setQualifiers("w411dp-h891dp-xhdpi")
        chrome.applyMode()
        assertTrue(rail.childCount != before.size)
        org.robolectric.RuntimeEnvironment.setQualifiers("w1280dp-h800dp-xhdpi")
        chrome.applyMode()
        org.junit.Assert.assertEquals(before, (0 until rail.childCount).map { rail.getChildAt(it) })
    }

    /** Everything you can press that is on show, with what is around it. */
    private fun pressable(v: View, into: MutableList<View> = ArrayList()): List<View> {
        if (v.visibility != View.VISIBLE) return into
        if (v.hasOnClickListeners() || (v.isClickable && v !is android.view.ViewGroup)) into.add(v)
        /* what scrolls may be out of sight and still be reachable */
        val scrolls = v is android.widget.ScrollView || v is android.widget.HorizontalScrollView
        if (v is android.view.ViewGroup && !scrolls) {
            for (i in 0 until v.childCount) pressable(v.getChildAt(i), into)
        }
        return into
    }

    /** All of them at once: one screen usually has one cause and several states. */
    private val cutOff = ArrayList<String>()

    private fun nothingLost(chrome: Chrome, state: String, sheet: Boolean = false) {
        lay(chrome); lay(chrome)
        val root = f<View>(chrome, "root")
        val lost = pressable(f(chrome, "canvasLayer")).filter {
            val shown = Rect()
            val whole = it.width > 0 && it.height > 0 &&
                it.getGlobalVisibleRect(shown) && shown.width() == it.width && shown.height() == it.height
            !whole
        }.map {
            val said = (it as? android.widget.TextView)?.text ?: it.contentDescription ?: it.javaClass.simpleName
            "$said ${rectOf(it)}"
        }
        /* it has a name, for whoever is having the screen read to them */
        for (v in pressable(f(chrome, "canvasLayer"))) {
            var words = false
            fun look(w: View) {
                if (!w.contentDescription.isNullOrEmpty()) words = true
                if (w is android.widget.TextView && !w.text.isNullOrEmpty()) words = true
                if (w is android.view.ViewGroup) for (i in 0 until w.childCount) look(w.getChildAt(i))
            }
            look(v)
            if (v.importantForAccessibility == View.IMPORTANT_FOR_ACCESSIBILITY_NO) continue
            if (!words) cutOff.add("$state: ${v.javaClass.simpleName} at ${rectOf(v)} has no name")
        }
        /* and nothing lies on top of it. An open sheet is meant to. */
        val layer = f<android.view.ViewGroup>(chrome, "canvasLayer")
        val panels = (0 until layer.childCount).map { layer.getChildAt(it) }
            .filter { it.visibility == View.VISIBLE && pressable(it).isNotEmpty() }
        if (!sheet) for (mine in panels) for (v in pressable(mine)) {
            val r = rectOf(v)
            for (other in panels) if (other !== mine && rectOf(other).contains(r.centerX(), r.centerY())) {
                val over = other.z > mine.z || (other.z == mine.z && panels.indexOf(other) > panels.indexOf(mine))
                if (over) cutOff.add("$state: ${v.contentDescription ?: (v as? android.widget.TextView)?.text} is under a panel at ${rectOf(other)}")
            }
        }
        if (lost.isNotEmpty()) cutOff.add("$state, on ${root.width}x${root.height}: $lost")
    }

    /**
     * A BUTTON OFF THE EDGE OF THE SCREEN IS A BUTTON THAT IS NOT THERE.
     *
     * On a phone the guide bar ran off its right side, taking the way to close
     * a guide with it, and Done and Cancel for a primitive. So: every state
     * that puts controls up, at every shape of screen, and nothing cut off.
     */
    private fun walkTheStates(q: String) {
        val (act, chrome) = phone(q)
        fun call(name: String) = act.javaClass.getDeclaredMethod(name).also { it.isAccessible = true }.invoke(act)
        call("endWalk")
        nothingLost(chrome, "an empty page")
        chrome.onTool(Tool.PRIM); chrome.setTool(Tool.PRIM)
        nothingLost(chrome, "a primitive being staged")
        chrome.onStageDone()
        nothingLost(chrome, "a guide to draw on")
        for (tool in listOf(Tool.ERASE, Tool.VACUUM, Tool.LASSO, Tool.SMOOTH, Tool.FILL)) {
            chrome.onTool(tool); chrome.setTool(tool)
            nothingLost(chrome, "$tool in hand")
        }
        val sketch = f<art.plume.core.Sketch>(act, "sketch")
        repeat(3) { k ->
            val s = art.plume.core.Stroke()
            s.group = sketch.ensureGroup().id
            for (j in 0..20) s.pts.add(art.plume.core.StrokePoint(art.plume.core.Vec3(j * 0.05, k * 0.1, 0.0)))
            sketch.add(s)
        }
        chrome.onTool(Tool.SELECT); chrome.setTool(Tool.SELECT)
        chrome.onSelectAll()
        nothingLost(chrome, "a selection")
        chrome.onTool(Tool.LIQUIFY); chrome.setTool(Tool.LIQUIFY)
        nothingLost(chrome, "liquify")
        chrome.onTool(Tool.DRAW); chrome.setTool(Tool.DRAW)
        for (name in listOf("toolPill", "brushRail", "stagePanel")) {
            chrome.toggleSheet(f(chrome, name))
            nothingLost(chrome, "$name open", sheet = true)
            if (f<View>(chrome, name).visibility == View.VISIBLE) chrome.toggleSheet(f(chrome, name))
        }
        chrome.setMirrorState()
        nothingLost(chrome, "the mirror on")
        assertTrue(cutOff.joinToString("\n", "$q\n"), cutOff.isEmpty())
    }

    private fun Chrome.setMirrorState() {
        onAction(Action.MIRROR)
    }

    @Test fun `nothing is cut off on a phone`() = walkTheStates("w411dp-h891dp-xhdpi")

    @Test fun `nothing is cut off on a small phone`() = walkTheStates("w360dp-h640dp-xhdpi")

    @Test fun `nothing is cut off on a phone on its side`() = walkTheStates("w800dp-h360dp-xhdpi")

    @Test fun `nothing is cut off on a tablet`() = walkTheStates("w1280dp-h800dp-xhdpi")
}
