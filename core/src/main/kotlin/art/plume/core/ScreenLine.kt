package art.plume.core

import kotlin.math.hypot

/**
 * A line with a WIDTH ON SCREEN, as triangles.
 *
 * GL ES draws lines one pixel wide on most phones whatever you ask for, and on
 * a tablet with three hundred of them to the inch a one-pixel orange line on a
 * blue guide is there only in the sense that you can find it if you know. The
 * other way to make a line fat is a tube, which has a width in the world and
 * thins to nothing as you back away. A landmark wants neither: the same few
 * millimetres of glass at any zoom.
 */
object ScreenLine {

    private const val NEAR_W = 1e-4

    /**
     * [points] (x, y, z triples in the world) through the column-major [mvp]
     * onto a [w] x [h] viewport, as triangles in PIXELS, y down, z zero.
     *
     * Each segment is a rectangle lengthened by half its width at both ends,
     * so consecutive ones overlap at a corner instead of leaving a notch.
     * What is behind the eye is cut off at it, not mirrored through it.
     */
    fun ribbon(points: FloatArray, mvp: FloatArray, w: Int, h: Int, widthPx: Float): FloatArray {
        val n = points.size / 3
        if (n < 2) return FloatArray(0)
        val clip = FloatArray(n * 3)
        for (i in 0 until n) {
            val x = points[i * 3]; val y = points[i * 3 + 1]; val z = points[i * 3 + 2]
            clip[i * 3] = mvp[0] * x + mvp[4] * y + mvp[8] * z + mvp[12]
            clip[i * 3 + 1] = mvp[1] * x + mvp[5] * y + mvp[9] * z + mvp[13]
            clip[i * 3 + 2] = mvp[3] * x + mvp[7] * y + mvp[11] * z + mvp[15]
        }
        val out = FloatArray((n - 1) * 18)
        var at = 0
        val r = widthPx / 2
        for (i in 0 until n - 1) {
            var ax = clip[i * 3]; var ay = clip[i * 3 + 1]; var aw = clip[i * 3 + 2]
            var bx = clip[i * 3 + 3]; var by = clip[i * 3 + 4]; var bw = clip[i * 3 + 5]
            if (aw < NEAR_W && bw < NEAR_W) continue
            if (aw < NEAR_W) {
                val t = ((NEAR_W - aw) / (bw - aw)).toFloat()
                ax += (bx - ax) * t; ay += (by - ay) * t; aw = NEAR_W.toFloat()
            } else if (bw < NEAR_W) {
                val t = ((NEAR_W - bw) / (aw - bw)).toFloat()
                bx += (ax - bx) * t; by += (ay - by) * t; bw = NEAR_W.toFloat()
            }
            ax = (ax / aw * 0.5f + 0.5f) * w; ay = (0.5f - ay / aw * 0.5f) * h
            bx = (bx / bw * 0.5f + 0.5f) * w; by = (0.5f - by / bw * 0.5f) * h
            val len = hypot(bx - ax, by - ay)
            if (!(len > 1e-3f) || !len.isFinite()) continue
            val dx = (bx - ax) / len * r; val dy = (by - ay) / len * r
            ax -= dx; ay -= dy; bx += dx; by += dy
            for ((x, y) in arrayOf(
                ax - dy to ay + dx, ax + dy to ay - dx, bx + dy to by - dx,
                ax - dy to ay + dx, bx + dy to by - dx, bx - dy to by + dx,
            )) { out[at++] = x; out[at++] = y; out[at++] = 0f }
        }
        return out.copyOf(at)
    }
}
