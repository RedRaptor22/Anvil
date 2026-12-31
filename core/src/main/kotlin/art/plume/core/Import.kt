package art.plume.core

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Reading a mesh someone else made, so it can be drawn on as a guide.
 *
 * FACT (C.1): models act as CURVED guides, which means the imported triangles
 * go straight into the same [SurfaceMesh] query the swept guides use. There is
 * no arc-length grid — an arbitrary mesh has no single parameterisation — so a
 * model guide can be painted on but not filled, exactly like a primitive.
 */
object Import {

    /**
     * How big a thing may be, in metres, and still be believed.
     *
     * Neither OBJ nor STL says what its numbers are, so the size is the only
     * evidence there is. Under 2 cm there is nothing to put a pen on; over
     * 20 m and you are standing inside it.
     */
    private const val SMALLEST = 0.02
    private const val LARGEST = 20.0

    private val SPACE = Regex("\\s+")

    /** What this app writes at the top of its own files, both of them. */
    private val SAYS_MM = Regex("^\\s*#\\s*units?\\s*[:=]?\\s*(mm|millimet)", RegexOption.IGNORE_CASE)

    /**
     * What to multiply a file's numbers by to get world units.
     *
     * OBJ and STL are written in millimetres by nearly everything that prints
     * or machines, this app included, and in metres by most things that
     * render. Read as metres, a 40 mm figure is forty metres tall, and it used
     * to come in that way: a model exported from here and brought back filled
     * the sky.
     *
     * A file that says is believed. One that does not is taken as it stands if
     * that is a size a person could draw on, as millimetres if THAT is, and
     * otherwise made one metre across, because arriving at the wrong size is
     * better than not being findable at all.
     */
    fun unitScale(largest: Double, saysMm: Boolean): Double = when {
        !(largest > 0.0) || !largest.isFinite() -> 1.0
        saysMm -> MM
        largest in SMALLEST..LARGEST -> 1.0
        largest * MM in SMALLEST..LARGEST -> MM
        else -> 1.0 / largest
    }

    /**
     * Wavefront OBJ.
     *
     * Face references come in four shapes — `v`, `v/vt`, `v//vn`, `v/vt/vn` —
     * and any index may be NEGATIVE, meaning "counted back from the end". A
     * parser that assumes the positive form reads a large minority of real
     * files as an empty mesh.
     */
    fun parseOBJ(text: String): GuideSurface? {
        val v = ArrayList<Float>()
        val vn = ArrayList<Float>()
        val pos = ArrayList<Float>()
        val nor = ArrayList<Float>()

        var saysMm = false

        /** The vertex a reference names, or -1 for one the file never gave. */
        fun vertexOf(ref: String): Int {
            val n = ref.substringBefore('/').toIntOrNull() ?: return -1
            val vi = if (n < 0) v.size / 3 + n else n - 1
            return if (vi in 0 until v.size / 3) vi else -1
        }

        fun emit(ref: String, vi: Int) {
            val parts = ref.split('/')
            pos.add(v[vi * 3]); pos.add(v[vi * 3 + 1]); pos.add(v[vi * 3 + 2])

            val ni = if (parts.size > 2) parts[2].toIntOrNull() else null
            if (ni != null) {
                val k = if (ni < 0) vn.size / 3 + ni else ni - 1
                if (k >= 0 && k * 3 + 2 < vn.size) {
                    nor.add(vn[k * 3]); nor.add(vn[k * 3 + 1]); nor.add(vn[k * 3 + 2])
                    return
                }
            }
            nor.add(0f); nor.add(0f); nor.add(0f)     // filled in below
        }

        /*
         * ALL THREE CORNERS, OR NONE.
         *
         * Each corner used to be written as it was read, and one that named a
         * vertex the file does not have was skipped on its own. Every triangle
         * after it was then built from the wrong three points, so one bad face
         * near the top of a file turned the whole model into shards.
         */
        fun triangle(a: String, b: String, c: String) {
            val ia = vertexOf(a); val ib = vertexOf(b); val ic = vertexOf(c)
            if (ia < 0 || ib < 0 || ic < 0) return
            emit(a, ia); emit(b, ib); emit(c, ic)
        }

        for (raw in text.lineSequence()) {
            val ln = raw.trim()
            if (ln.isEmpty()) continue
            if (ln[0] == '#') { if (SAYS_MM.containsMatchIn(ln)) saysMm = true; continue }
            val t = ln.split(SPACE)
            when (t[0]) {
                "v" -> if (t.size >= 4) {
                    v.add(t[1].toFloatOrNull() ?: Float.NaN)
                    v.add(t[2].toFloatOrNull() ?: Float.NaN)
                    v.add(t[3].toFloatOrNull() ?: Float.NaN)
                }
                "vn" -> if (t.size >= 4) {
                    vn.add(t[1].toFloatOrNull() ?: 0f)
                    vn.add(t[2].toFloatOrNull() ?: 0f)
                    vn.add(t[3].toFloatOrNull() ?: 0f)
                }
                // a triangle fan over the polygon, so quads and n-gons load
                "f" -> for (k in 2 until t.size - 1) {
                    triangle(t[1], t[k], t[k + 1])
                }
            }
        }
        if (pos.isEmpty()) return null
        return build(pos.toFloatArray(), nor.toFloatArray(), saysMm)
    }

    /**
     * A binary STL is exactly `84 + 50 * triangles` bytes. Where that does not
     * hold, fall back to sniffing for "solid" — which is why this build's own
     * exporter is careful NOT to begin its 80-byte header with that word.
     */
    fun looksBinarySTL(buf: ByteArray): Boolean {
        if (buf.size < 84) return false
        val tris = ByteBuffer.wrap(buf, 80, 4).order(ByteOrder.LITTLE_ENDIAN).int
        if (84 + tris.toLong() * 50 == buf.size.toLong()) return true
        val head = String(buf, 0, minOf(5, buf.size), Charsets.US_ASCII)
        return head.lowercase() != "solid"
    }

    fun parseSTL(buf: ByteArray): GuideSurface? =
        if (looksBinarySTL(buf)) parseBinarySTL(buf)
        else parseAsciiSTL(String(buf, Charsets.US_ASCII))

    private fun parseBinarySTL(buf: ByteArray): GuideSurface? {
        val b = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN)
        b.position(80)
        val tris = b.int
        if (tris <= 0 || 84 + tris.toLong() * 50 != buf.size.toLong()) return null

        val pos = FloatArray(tris * 9)
        val nor = FloatArray(tris * 9)
        for (t in 0 until tris) {
            val nx = b.float; val ny = b.float; val nz = b.float
            for (c in 0..2) {
                val o = t * 9 + c * 3
                pos[o] = b.float; pos[o + 1] = b.float; pos[o + 2] = b.float
                nor[o] = nx; nor[o + 1] = ny; nor[o + 2] = nz
            }
            b.short                                  // attribute byte count
        }
        val head = String(buf, 0, 80, Charsets.US_ASCII)
        return build(pos, nor, saysMm = "millimet" in head.lowercase())
    }

    private fun parseAsciiSTL(text: String): GuideSurface? {
        val facet = Regex("facet\\s+normal\\s+(\\S+)\\s+(\\S+)\\s+(\\S+)([\\s\\S]*?)endfacet")
        val vertex = Regex("vertex\\s+(\\S+)\\s+(\\S+)\\s+(\\S+)")
        val pos = ArrayList<Float>()
        val nor = ArrayList<Float>()

        for (m in facet.findAll(text)) {
            val nx = m.groupValues[1].toFloatOrNull() ?: 0f
            val ny = m.groupValues[2].toFloatOrNull() ?: 0f
            val nz = m.groupValues[3].toFloatOrNull() ?: 0f
            var count = 0
            for (vm in vertex.findAll(m.groupValues[4])) {
                if (count >= 3) break
                pos.add(vm.groupValues[1].toFloatOrNull() ?: Float.NaN)
                pos.add(vm.groupValues[2].toFloatOrNull() ?: Float.NaN)
                pos.add(vm.groupValues[3].toFloatOrNull() ?: Float.NaN)
                nor.add(nx); nor.add(ny); nor.add(nz)
                count++
            }
            // a facet with fewer than three vertices is not a triangle
            while (count in 1..2) {
                repeat(3) { pos.removeAt(pos.size - 1); nor.removeAt(nor.size - 1) }
                count--
            }
        }
        if (pos.isEmpty()) return null
        return build(pos.toFloatArray(), nor.toFloatArray(), saysMm = false)
    }

    /**
     * Only the triangles that are somewhere.
     *
     * A coordinate that is not a number has no place on screen, and one of
     * them poisons the bounds of everything it is grouped with: the nearest
     * point on such a mesh is NaN, and then so is the curve drawn on it.
     */
    private fun finite(pos: FloatArray, nor: FloatArray): Pair<FloatArray, FloatArray> {
        var w = 0
        var t = 0
        while (t + 8 < pos.size) {
            if ((t until t + 9).all { pos[it].isFinite() }) {
                for (k in 0 until 9) {
                    pos[w + k] = pos[t + k]
                    nor[w + k] = if (nor[t + k].isFinite()) nor[t + k] else 0f
                }
                w += 9
            }
            t += 9
        }
        return if (w == pos.size) pos to nor else pos.copyOf(w) to nor.copyOf(w)
    }

    /** The longest side of the box around them. */
    private fun largestSide(pos: FloatArray): Double {
        var side = 0.0
        for (axis in 0..2) {
            var lo = Float.POSITIVE_INFINITY; var hi = Float.NEGATIVE_INFINITY
            var i = axis
            while (i < pos.size) { lo = minOf(lo, pos[i]); hi = maxOf(hi, pos[i]); i += 3 }
            side = maxOf(side, hi.toDouble() - lo.toDouble())
        }
        return side
    }

    /**
     * Turn loose triangles into a guide surface, filling in any normal the
     * file did not give — an OBJ without `vn` is common and would otherwise
     * light as a flat black shape.
     */
    private fun build(rawPos: FloatArray, rawNor: FloatArray, saysMm: Boolean): GuideSurface? {
        val (pos, normals) = finite(rawPos, rawNor)
        val count = pos.size / 3
        if (count < 3) return null
        val scale = unitScale(largestSide(pos), saysMm)
        if (scale != 1.0) for (i in pos.indices) pos[i] = (pos[i] * scale).toFloat()
        val indices = IntArray(count) { it }

        var t = 0
        while (t + 2 < count) {
            val a = t * 3; val b = (t + 1) * 3; val c = (t + 2) * 3
            if (isZero(normals, a) || isZero(normals, b) || isZero(normals, c)) {
                val ux = pos[b] - pos[a]; val uy = pos[b + 1] - pos[a + 1]; val uz = pos[b + 2] - pos[a + 2]
                val wx = pos[c] - pos[a]; val wy = pos[c + 1] - pos[a + 1]; val wz = pos[c + 2] - pos[a + 2]
                var nx = uy * wz - uz * wy
                var ny = uz * wx - ux * wz
                var nz = ux * wy - uy * wx
                val l = kotlin.math.sqrt((nx * nx + ny * ny + nz * nz).toDouble()).toFloat()
                if (l > 0f) { nx /= l; ny /= l; nz /= l } else { nx = 0f; ny = 0f; nz = 1f }
                for (o in intArrayOf(a, b, c)) {
                    if (isZero(normals, o)) {
                        normals[o] = nx; normals[o + 1] = ny; normals[o + 2] = nz
                    }
                }
            }
            t += 3
        }

        // no arc-length grid: an arbitrary mesh has no single parameterisation,
        // which is why a model guide can be painted on but not filled
        return GuideSurface(
            pos, normals, FloatArray(count * 2), indices,
            nu = 0, nv = 0, lu = 0.0, lv = 0.0,
        )
    }

    private fun isZero(a: FloatArray, o: Int): Boolean =
        a[o] == 0f && a[o + 1] == 0f && a[o + 2] == 0f

    /** Wrap an imported mesh as a guide you can draw on. */
    fun asGuide(surface: GuideSurface, name: String = "Model"): Guide {
        val g = Guide(Guide.freshId(), GuideKind.MODEL, name)
        g.surface = surface
        return g
    }
}
