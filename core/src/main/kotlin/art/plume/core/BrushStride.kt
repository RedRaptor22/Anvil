package art.plume.core

/**
 * HOW OFTEN A SWEEPING TOOL SHOULD ACTUALLY BITE.
 *
 * Drawing wants every sample the pen reports, and the gesture layer says why:
 * at 240Hz the pen reports far faster than the display refreshes, and dropping
 * the history visibly corners a fast curve. Each of those samples becomes a
 * POINT, so each one carries shape.
 *
 * A tool that sweeps a disc over the drawing is not like that. Its samples are
 * not shape, they are repeated applications of a brush, and four applications
 * a frame at the same spot cost four times as much as one and look the same.
 * Worse, it made the tool's strength a property of the HARDWARE: the same drag
 * with the same brush smoothed four times as hard on a 240Hz pen as on a 60Hz
 * finger, which is not something anybody chose.
 *
 * So a sweep bites on one of two conditions, and the pair is the whole design:
 *
 *  - IT HAS TRAVELLED FAR ENOUGH. An eighth of the brush radius, so successive
 *    bites overlap heavily and a fast drag cannot leave gaps between them.
 *    This is what keeps a quick sweep continuous, and it ignores the clock
 *    entirely — however fast you move, coverage is by distance.
 *  - OR ENOUGH TIME HAS PASSED. Holding still is a real way to ask for more,
 *    and cutting it off would be taking a tool away rather than fixing one. It
 *    is capped at one bite a frame, because a second bite the display never
 *    shows is work nobody can see.
 *
 * The clock is passed in rather than read, so the rule can be tested without
 * waiting for real time to go by.
 */
class BrushStride(
    /** Fraction of the brush radius that counts as far enough. */
    private val stride: Double = 0.125,
    /** The floor on the interval when the pen is not travelling. */
    private val minIntervalNs: Long = 16_000_000L,
) {
    private var lastX = 0.0
    private var lastY = 0.0
    private var lastNs = Long.MIN_VALUE
    private var fresh = true

    /** A new sweep: the first sample of it always bites. */
    fun reset() {
        fresh = true
    }

    /**
     * Whether to apply the tool at ([x], [y]) now, and RECORD that decision —
     * so this is called once per sample and its answer acted on.
     */
    fun bite(x: Double, y: Double, radiusPx: Double, nowNs: Long): Boolean {
        if (!fresh) {
            val dx = x - lastX
            val dy = y - lastY
            val far = radiusPx * stride
            if (dx * dx + dy * dy < far * far && nowNs - lastNs < minIntervalNs) return false
        }
        fresh = false
        lastX = x
        lastY = y
        lastNs = nowNs
        return true
    }
}
