package art.plume.anvil

import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.view.View
import art.plume.core.Camera
import art.plume.core.Document
import art.plume.core.GuideScene
import art.plume.core.Rgba
import art.plume.core.Sketch
import java.io.ByteArrayInputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * NOTHING ON THE SHELF IS LOST BY LOOKING AFTER IT.
 *
 * Opening a file, starting a new note, lightening one and deleting one all
 * destroyed drawings that nobody had asked to destroy, and none of them said
 * so. Each test here is one of those, done the way a person would do it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-xhdpi")
class ShelfSafetyTest {

    @Suppress("UNCHECKED_CAST")
    private fun <T> f(target: Any, name: String): T {
        val fl = generateSequence<Class<*>>(target.javaClass) { it.superclass }
            .mapNotNull { runCatching { it.getDeclaredField(name) }.getOrNull() }.first()
        fl.isAccessible = true
        return fl.get(target) as T
    }

    private fun call(target: Any, name: String, vararg args: Any): Any? =
        target.javaClass.declaredMethods.first { it.name == name && it.parameterCount == args.size }
            .also { it.isAccessible = true }.invoke(target, *args)

    private fun settle(act: MainActivity) = repeat(4) {
        for (q in listOf("worker", "reader", "io")) {
            f<java.util.concurrent.ExecutorService>(act, q).submit {}.get()
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun launch(): MainActivity =
        Robolectric.buildActivity(MainActivity::class.java).setup().get().also { settle(it) }

    private fun draw(act: MainActivity, y: Float) {
        act.onDrawBegin(400f, y, 0.5f, 0f, 0f)
        for (i in 1..20) act.onDrawMove(400f + i * 15f, y + i % 3 * 8f, 0.5f, 0f, 0f)
        act.onDrawEnd()
    }

    private fun chrome(act: MainActivity) = f<Chrome>(act, "chrome")
    private fun sketch(act: MainActivity) = f<Sketch>(act, "sketch")
    private fun current(act: MainActivity) = call(act, "autosaveFile") as File
    private fun idOf(file: File) = file.name.removeSuffix(".plume.json")

    /** A new note with a guide and two curves, on disk. */
    private fun note(act: MainActivity): File {
        chrome(act).onOpenWork(null)
        draw(act, 400f); draw(act, 390f); draw(act, 410f)
        assertEquals(2, sketch(act).strokes.size)
        call(act, "writeAutosave")
        settle(act)
        return current(act).also { assertTrue(it.exists()) }
    }

    private class Read(val sketch: Sketch, val guides: GuideScene, val camera: Camera, val r: Document.Restored)

    private fun read(file: File): Read {
        val s = Sketch(); val g = GuideScene(); val c = Camera()
        return Read(s, g, c, Document.restore(file.readText(), s, g, c)).also { assertTrue(it.r.ok) }
    }

    private fun pick(act: MainActivity, request: Int, text: String, name: String = "holiday.plume.json") {
        val uri = Uri.parse("content://files/$name")
        shadowOf(act.contentResolver).registerInputStream(uri, ByteArrayInputStream(text.toByteArray()))
        act.javaClass.getDeclaredMethod(
            "onActivityResult", Int::class.java, Int::class.java, Intent::class.java,
        ).also { it.isAccessible = true }.invoke(act, request, android.app.Activity.RESULT_OK, Intent().setData(uri))
        settle(act)
    }

    private fun ask(act: MainActivity) = f<View>(chrome(act), "askCard").visibility == View.VISIBLE
    private fun yes(act: MainActivity) = f<View>(chrome(act), "askYes").performClick()

    @Test
    fun `opening a file leaves the drawing you were in alone`() {
        val act = launch()
        val mine = note(act)
        val before = mine.readText()
        val other = Document.toJsonText(Sketch(), GuideScene(), Camera())

        pick(act, 2, other)
        call(act, "writeAutosave"); settle(act)

        assertNotEquals("it was opened into the same note", mine, current(act))
        assertEquals("the drawing on screen was replaced on disk", read(mine).sketch.strokes.size, 2)
        assertEquals(before.length, mine.readText().length)
        assertEquals("holiday", f<Map<String, String>>(act, "noteName")[idOf(current(act))])
    }

    @Test
    fun `a file that is not a sketch changes nothing`() {
        val act = launch()
        val mine = note(act)
        val shelf = mine.parentFile!!.list()!!.toSet()
        pick(act, 2, "GIF89a, and nothing like JSON", "cat.gif")
        assertEquals(mine, current(act))
        assertEquals(2, sketch(act).strokes.size)
        assertEquals(shelf, mine.parentFile!!.list()!!.toSet())
    }

    @Test
    fun `New starts another note and keeps this one`() {
        val act = launch()
        val mine = note(act)
        chrome(act).onAction(Action.NEW)
        settle(act)
        assertNotEquals(mine, current(act))
        assertEquals(0, sketch(act).strokes.size)
        assertEquals(2, read(mine).sketch.strokes.size)
    }

    @Test
    fun `notes made in the same second are different notes`() {
        val act = launch()
        val ids = List(5) { call(act, "newWorkId") as String }
        assertEquals(5, ids.toSet().size)
        // and every one of them still says when it was made
        for (id in ids) assertTrue((call(act, "createdOf", id) as Long) > 0L)
    }

    @Test
    fun `a new note does not come up in the last one's light`() {
        val act = launch()
        note(act)
        chrome(act).onBackground(android.graphics.Color.rgb(200, 30, 30))
        chrome(act).onMirrorAxis("X")
        chrome(act).onRadial(6)
        assertTrue(f<Set<String>>(act, "mirrorAxes").isNotEmpty())
        chrome(act).onOpenWork(null)
        assertTrue("the mirror came with it", f<Set<String>>(act, "mirrorAxes").isEmpty())
        assertEquals("the radial came with it", 1, f<Int>(act, "radial"))
        assertTrue(f<art.plume.core.DocumentEnv>(act, "docEnv").background.g > 0.5)
    }

    @Test
    fun `a note opens where it was left, with its own brush on the rail`() {
        val act = launch()
        val mine = note(act)
        val cam = f<Camera>(act, "camera")
        cam.theta = 2.0; cam.radius = 3.21; cam.apply()
        chrome(act).onSizeMm(47.0); chrome(act).setSize(47.0)
        chrome(act).onOpenWork(null)
        chrome(act).onSizeMm(5.0); chrome(act).setSize(5.0)
        cam.theta = 0.1; cam.apply()
        chrome(act).onOpenWork(idOf(mine))
        assertEquals("it did not open where it was left", 2.0, cam.theta, 1e-3)
        assertEquals(3.21, cam.radius, 1e-3)
        assertEquals("the rail shows the last note's brush", 47.0, f<Double>(chrome(act), "sizeMm"), 1e-6)
    }

    @Test
    fun `lightening a note takes points and nothing else`() {
        val act = launch()
        val mine = note(act)
        f<Sketch>(act, "sketch").strokes.first().let { s ->
            // a pen held still lays points on top of each other
            val p = s.pts[3]
            repeat(40) { s.pts.add(4, art.plume.core.StrokePoint(p.p.copy(), pressure = p.pressure)) }
        }
        chrome(act).onBackground(android.graphics.Color.rgb(12, 90, 40))
        f<Camera>(act, "camera").theta = 1.75
        call(act, "writeAutosave"); settle(act)
        val before = read(mine)
        chrome(act).onOpenWork(null)

        chrome(act).onHomeLighten(listOf(idOf(mine)))
        settle(act)

        val after = read(mine)
        assertEquals(2, after.sketch.strokes.size)
        assertTrue(
            "nothing was lightened",
            after.sketch.strokes.sumOf { it.pts.size } < before.sketch.strokes.sumOf { it.pts.size },
        )
        assertNotNull("the guide is gone", after.guides.active)
        assertEquals("the page is another colour", before.r.env.background.g, after.r.env.background.g, 1e-6)
        assertEquals("the view moved", 1.75, after.camera.theta, 1e-3)
        assertEquals("the brush changed", before.r.tool.sizeMM, after.r.tool.sizeMM, 1e-6)
    }

    @Test
    fun `the open note can be lightened, and is saved lightened`() {
        val act = launch()
        val mine = note(act)
        val before = sketch(act).strokes.sumOf { it.pts.size }
        chrome(act).onHomeLighten(listOf(idOf(mine)))
        settle(act)
        val now = sketch(act).strokes.sumOf { it.pts.size }
        assertTrue(now <= before)
        assertEquals(now, read(mine).sketch.strokes.sumOf { it.pts.size })
        assertNotNull(read(mine).guides.active)
    }

    @Test
    fun `delete asks first, and a no is a no`() {
        val act = launch()
        val mine = note(act)
        chrome(act).onHomeDelete(listOf(idOf(mine)))
        settle(act)
        assertTrue("it did not ask", ask(act))
        assertTrue("it deleted before it was answered", mine.exists())
        chrome(act).closeTop()
        settle(act)
        assertFalse(ask(act))
        assertTrue(mine.exists())
    }

    @Test
    fun `the only note there is can be deleted, and stays deleted`() {
        val act = launch()
        val mine = note(act)
        chrome(act).onHomeDelete(listOf(idOf(mine)))
        yes(act)
        settle(act)
        assertFalse(mine.exists())
        assertEquals("its curves are still on the canvas", 0, sketch(act).strokes.size)
        // the saves that come after must not write it back
        call(act, "writeAutosave"); settle(act)
        chrome(act).onOpenWork(null); settle(act)
        assertFalse("a save brought it back", mine.exists())
    }

    @Test
    fun `deleting the folder you are in takes you out of it`() {
        val act = launch()
        call(act, "newFolder"); settle(act)
        val folder = f<Map<String, Any>>(act, "folders").keys.single()
        chrome(act).onHomeEnter(folder)
        val mine = note(act)
        assertEquals(folder, f<Map<String, String>>(act, "noteFolder")[idOf(mine)])
        chrome(act).onHomeDelete(listOf(folder)); yes(act); settle(act)
        assertFalse("the note inside survived its folder", mine.exists())
        assertNull(f<String?>(act, "homeFolder"))
    }

    @Test
    fun `a model that is not one says so and the app goes on`() {
        val act = launch()
        note(act)
        for (bad in listOf("", "f 1 2 3\nf 9 9 9", "v nan nan nan\nv 1 1 1\nv 2 2 2\nf 1 2 3", "solid x\nfacet normal")) {
            pick(act, 8, bad, "broken${bad.length}.obj")
        }
        assertEquals(2, sketch(act).strokes.size)
        assertEquals(0, f<GuideScene>(act, "guides").resources.size)
    }

    @Test
    fun `an autosave still in the queue cannot land on top of a newer save`() {
        val act = launch()
        val mine = note(act)
        val gate = java.util.concurrent.CountDownLatch(1)
        val io = f<java.util.concurrent.ExecutorService>(act, "io")
        io.submit { gate.await() }
        call(act, "writeAutosave")          // two curves, waiting in the queue
        draw(act, 420f)                      // and a third, drawn since
        assertEquals(3, sketch(act).strokes.size)
        Thread { Thread.sleep(150); gate.countDown() }.start()
        chrome(act).onOpenWork(null)
        settle(act)
        assertEquals("the older save won", 3, read(mine).sketch.strokes.size)
    }

    @Test
    fun `Settings opened from Home is there, and has nothing in it that acts on a drawing`() {
        val act = launch()
        val c = chrome(act)
        c.setGallery(true)
        c.onAction(Action.MENU)
        val menu = f<View>(c, "sysMenu")
        var v: View? = menu
        while (v != null) {
            assertEquals("${v.javaClass.simpleName} hides it", View.VISIBLE, v.visibility)
            v = v.parent as? View
        }
        for (row in f<List<View>>(c, "canvasSettings")) assertEquals(View.GONE, row.visibility)
        c.setMenu(false); c.setGallery(false); c.setMenu(true)
        for (row in f<List<View>>(c, "canvasSettings")) assertEquals(View.VISIBLE, row.visibility)
    }

    @Test
    fun `Back goes from the canvas to Home and never takes ink with it`() {
        val act = launch()
        note(act)
        call(act, "endWalk")
        act.onBackPressedDispatcher.onBackPressed()
        assertTrue(chrome(act).galleryOpen())
        assertEquals(2, sketch(act).strokes.size)
        assertFalse(act.isFinishing)
    }

    @Test
    fun `turned into another activity, it comes back to the canvas it was on`() {
        val ctl = Robolectric.buildActivity(MainActivity::class.java).setup()
        settle(ctl.get())
        val mine = note(ctl.get())
        ctl.recreate()
        settle(ctl.get())
        assertFalse("it dropped back to Home", chrome(ctl.get()).galleryOpen())
        assertEquals(mine, current(ctl.get()))
        assertEquals(2, sketch(ctl.get()).strokes.size)
    }

    @Test
    fun `how you like to work is remembered`() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup()
        chrome(a.get()).onInput(InputToggle.ACTION_PILL)
        chrome(a.get()).onInput(InputToggle.FINGER)
        val finger = f<Gestures>(a.get(), "gestures").fingerDraws
        a.pause().stop().destroy()
        val b = launch()
        assertFalse(f(b, "actionPillOn"))
        assertEquals(finger, f<Gestures>(b, "gestures").fingerDraws)
    }
}
