package art.plume.anvil

import android.os.Looper
import art.plume.core.Document
import art.plume.core.Sketch
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * OPENING THE APP WHEN THERE IS WORK IN IT.
 *
 * Every other test here starts from an empty shelf, and so did every attempt
 * to reproduce "it only shows a black screen when I open it". On an empty
 * shelf it does not happen. It took a drawing's worth of saved work to see
 * that the app read all of it before showing anything.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-xhdpi")
class LibraryFlowTest {

    @Suppress("UNCHECKED_CAST")
    private fun <T> f(target: Any, name: String): T {
        val fl = generateSequence<Class<*>>(target.javaClass) { it.superclass }
            .mapNotNull { runCatching { it.getDeclaredField(name) }.getOrNull() }.first()
        fl.isAccessible = true
        return fl.get(target) as T
    }

    private fun call(target: Any, name: String): Any? =
        target.javaClass.getDeclaredMethod(name).also { it.isAccessible = true }.invoke(target)

    private fun launch() = Robolectric.buildActivity(MainActivity::class.java).setup().get()

    /**
     * As far as onCreate and no further: Robolectric's setup() goes on to run
     * everything that was posted, and what these are asking about is the time
     * before any of it has.
     */
    private fun justCreated() = Robolectric.buildActivity(MainActivity::class.java).create().get()

    /** Let the background reads finish and their results come back. */
    private fun settle(act: MainActivity) = repeat(3) {
        f<java.util.concurrent.ExecutorService>(act, "reader").submit {}.get()
        f<java.util.concurrent.ExecutorService>(act, "io").submit {}.get()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun draw(act: MainActivity, y: Float) {
        act.onDrawBegin(400f, y, 0.5f, 0f, 0f)
        for (i in 1..20) act.onDrawMove(400f + i * 15f, y + i % 3 * 8f, 0.5f, 0f, 0f)
        act.onDrawEnd()
    }

    /** A note with a guide and two curves, saved, and its file. */
    private fun savedNote(): File {
        val act = launch()
        settle(act)
        f<Chrome>(act, "chrome").onOpenWork(null)
        draw(act, 400f); draw(act, 390f); draw(act, 410f)
        assertEquals(2, f<Sketch>(act, "sketch").strokes.size)
        call(act, "writeAutosave")
        settle(act)
        return call(act, "autosaveFile") as File
    }

    @Test
    fun `the last note arrives after the app has opened`() {
        savedNote()
        val act = justCreated()
        assertTrue("onCreate waited for the drawing", f<Any?>(act, "opening") != null)
        settle(act)
        assertEquals(2, f<Sketch>(act, "sketch").strokes.size)
        assertTrue("its guide did not come with it", f<art.plume.core.GuideScene>(act, "guides").active != null)
    }

    /** Swiped away before it had loaded, which is what a slow launch invites. */
    @Test
    fun `leaving before it has loaded does not save the empty canvas over it`() {
        val file = savedNote()
        val whole = file.readText()
        val act = justCreated()
        call(act, "writeAutosave")
        settle(act)
        assertEquals("the drawing was overwritten", whole, file.readText())
    }

    @Test
    fun `touching the canvas before it has loaded waits for it`() {
        savedNote()
        val act = justCreated()
        f<Chrome>(act, "chrome").setGallery(false)
        act.onDrawBegin(400f, 395f, 0.5f, 0f, 0f)
        assertEquals("the pen went down on an empty canvas", 2, f<Sketch>(act, "sketch").strokes.size)
    }

    /**
     * Reading the shelf shared a queue with saving, for one evening: every
     * note drawn while it was still reading was gone when the app closed.
     */
    @Test
    fun `reading the shelf never touches the queue that saves`() {
        val id = savedNote().name.removeSuffix(".plume.json")
        val act = launch()
        settle(act)
        f<MutableMap<String, Any>>(act, "known").clear()
        val busy = java.util.concurrent.CountDownLatch(1)
        f<java.util.concurrent.ExecutorService>(act, "io").submit { busy.await() }
        try {
            call(act, "listWorks")
            f<java.util.concurrent.ExecutorService>(act, "reader").submit {}.get()
            assertTrue(
                "it was read on the thread that saves drawings",
                id in f<MutableMap<String, Any>>(act, "known"),
            )
        } finally { busy.countDown() }
    }

    @Test
    fun `a note that cannot be read is kept, not replaced by nothing`() {
        val file = savedNote()
        val half = file.readText().let { it.substring(0, it.length / 2) }
        file.writeText(half)
        val act = launch()
        settle(act)
        call(act, "writeAutosave")
        settle(act)
        assertFalse("an empty note was written in its place", file.exists())
        assertEquals("what was left of it is gone", half, File(file.path + ".unreadable").readText())
    }

    @Test
    fun `the shelf is remembered from one launch to the next`() {
        val file = savedNote()
        val id = file.name.removeSuffix(".plume.json")
        @Suppress("UNCHECKED_CAST")
        fun shelf(act: MainActivity) = call(act, "listWorks") as List<MainActivity.Work>

        val act = launch()
        settle(act)
        assertEquals(2, shelf(act).single { it.id == id }.curves)

        val next = justCreated()
        assertFalse("the next launch had to read it all again", f(next, "indexing"))
        assertEquals(2, shelf(next).single { it.id == id }.curves)
    }

    @Test
    fun `a summary is what the document says`() {
        val file = savedNote()
        val s = Document.summary(file.readText())
        assertEquals(2, s.curves)
        assertEquals(0, Document.summary("{ not a document").curves)
    }
}
