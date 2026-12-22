package dev.mazzagotte.strike3.render

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Finds how a card in its holder sits in a photo: how far it's tilted, where the holder's edges are,
 * and which side has the III tab. Plain math on pixels (no Android), so it can be tested anywhere.
 */
object CardFinder {
    /** Edges as fractions of the photo's width and height. */
    data class Box(val l: Float, val t: Float, val r: Float, val b: Float)

    /** Three color planes, row by row. */
    class Small(val w: Int, val h: Int, val c: Array<FloatArray>) {
        fun gray() = FloatArray(w * h) { .299f * c[0][it] + .587f * c[1][it] + .114f * c[2][it] }
    }

    private const val SIDE = 320

    /** Shrinks ARGB pixels so the long side is [side], averaging, so fine texture doesn't look like edges. */
    fun shrink(px: IntArray, w: Int, h: Int, side: Int): Small {
        val k = min(1f, side.toFloat() / max(w, h))
        val sw = max(8, (w * k).toInt())
        val sh = max(8, (h * k).toInt())
        val out = Array(3) { FloatArray(sw * sh) }
        for (y in 0 until sh) {
            val y0 = y * h / sh
            val y1 = max(y0 + 1, (y + 1) * h / sh)
            for (x in 0 until sw) {
                val x0 = x * w / sw
                val x1 = max(x0 + 1, (x + 1) * w / sw)
                var r = 0; var g = 0; var b = 0
                for (yy in y0 until y1) for (xx in x0 until x1) {
                    val p = px[yy * w + xx]
                    r += (p shr 16) and 255; g += (p shr 8) and 255; b += p and 255
                }
                val n = ((y1 - y0) * (x1 - x0)).toFloat()
                val i = y * sw + x
                out[0][i] = r / n; out[1][i] = g / n; out[2][i] = b / n
            }
        }
        return Small(sw, sh, out)
    }

    private fun blur(a: FloatArray, w: Int, h: Int): FloatArray {
        val t = FloatArray(a.size)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            t[i] = (a[y * w + max(0, x - 1)] + 2 * a[i] + a[y * w + min(w - 1, x + 1)]) / 4
        }
        val o = FloatArray(a.size)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            o[i] = (t[max(0, y - 1) * w + x] + 2 * t[i] + t[min(h - 1, y + 1) * w + x]) / 4
        }
        return o
    }

    private fun quantile(a: FloatArray, q: Float): Float {
        if (a.isEmpty()) return 0f
        val s = a.copyOf(); s.sort()
        return s[((s.size - 1) * q).toInt()]
    }

    /**
     * The turn in degrees (clockwise, within ±15) that levels the card, or 0 if nothing straight stands out.
     * The holder, the card and its border all run the same two directions, so the angle where their
     * edges line up best is the tilt.
     */
    fun tilt(px: IntArray, w: Int, h: Int): Float {
        val s = shrink(px, w, h, SIDE)
        val g = blur(s.gray(), s.w, s.h)
        val gx = FloatArray(g.size); val gy = FloatArray(g.size); val m = FloatArray(g.size)
        for (y in 1 until s.h - 1) for (x in 1 until s.w - 1) {
            val i = y * s.w + x
            gx[i] = ((g[i - s.w + 1] + 2 * g[i + 1] + g[i + s.w + 1]) - (g[i - s.w - 1] + 2 * g[i - 1] + g[i + s.w - 1])) / 4
            gy[i] = ((g[i + s.w - 1] + 2 * g[i + s.w] + g[i + s.w + 1]) - (g[i - s.w - 1] + 2 * g[i - s.w] + g[i - s.w + 1])) / 4
            m[i] = hypot(gx[i], gy[i])
        }
        val cut = max(6f, quantile(m, .8f))
        val lim = tan(20 * PI / 180).toFloat()
        // Points on near-vertical edges, then on near-horizontal ones: x, y, strength
        val v = ArrayList<FloatArray>(); val hz = ArrayList<FloatArray>()
        for (y in 0 until s.h) for (x in 0 until s.w) {
            val i = y * s.w + x
            if (m[i] <= cut) continue
            val p = floatArrayOf(x - s.w / 2f, y - s.h / 2f, min(m[i], 40f))
            if (abs(gy[i]) < lim * abs(gx[i])) v += p else if (abs(gx[i]) < lim * abs(gy[i])) hz += p
        }
        if (v.size + hz.size < 60) return 0f
        val hist = DoubleArray(2 * SIDE + 2)
        fun score(deg: Double): Double {
            val c = cos(deg * PI / 180).toFloat(); val n = sin(deg * PI / 180).toFloat()
            var total = 0.0
            hist.fill(0.0)
            for (p in v) hist[(p[0] * c - p[1] * n + SIDE).toInt()] += p[2].toDouble()
            for (q in hist) total += q * q
            hist.fill(0.0)
            for (p in hz) hist[(p[0] * n + p[1] * c + SIDE).toInt()] += p[2].toDouble()
            for (q in hist) total += q * q
            return total
        }
        val coarse = (-30..30).map { it / 2.0 }
        val scores = coarse.map { score(it) }
        var best = coarse[scores.indices.maxByOrNull { scores[it] }!!]
        val fine = (-5..5).map { best + it / 10.0 }
        val fs = fine.map { score(it) }
        best = fine[fs.indices.maxByOrNull { fs[it] }!!]
        val sure = fs.max() / max(1.0, scores.sorted()[scores.size / 2])
        return if (sure < 1.25 || abs(best) > 14.4) 0f else best.toFloat()
    }

    /**
     * The holder's outer edges in a level photo. Where an edge can't be found, that side stays at the photo's
     * own edge (0 or 1): better to keep some table than to cut the holder. Returns null if nothing was found.
     */
    fun box(px: IntArray, w: Int, h: Int): Box? {
        val s = shrink(px, w, h, SIDE)
        val f = Array(3) { blur(s.c[it], s.w, s.h) }
        fun edge(a: Int, b: Int) = max(abs(f[0][a] - f[0][b]), max(abs(f[1][a] - f[1][b]), abs(f[2][a] - f[2][b])))
        // Rows run along the edge being looked for, columns across it
        val across = Array(s.h) { y -> FloatArray(s.w - 2) { x -> edge(y * s.w + x + 2, y * s.w + x) } }
        val down = Array(s.w) { x -> FloatArray(s.h - 2) { y -> edge((y + 2) * s.w + x, y * s.w + x) } }
        val (l0, r0) = side(across, s.w)
        val (t0, b0) = side(down, s.h)
        var l = l0; var r = r0; var t = t0; var b = b0
        if (r - l < .35f) { l = 0f; r = 1f }
        if (b - t < .35f) { t = 0f; b = 1f }
        // A card in a holder is about .56 to .86 as wide as it is tall. Otherwise a side was missed.
        val bw = (r - l) * s.w; val bh = (b - t) * s.h
        if (min(bw, bh) / max(bw, bh) !in .56f..(.86f)) return null
        return Box(l, t, r, b)
    }

    private fun side(e: Array<FloatArray>, n: Int): Pair<Float, Float> {
        val m = e[0].size - 1
        val rows = e.size
        val all = FloatArray(rows * m)
        for (y in 0 until rows) for (x in 0 until m) all[y * m + x] = max(e[y][x], e[y][x + 1])
        val strong = max(7f, 1.8f * quantile(all, .5f))
        val s = FloatArray(m); val weak = FloatArray(m)
        for (y in 0 until rows) for (x in 0 until m) {
            val q = all[y * m + x]
            if (q > strong) s[x] += 1f / rows
            if (q > 3.2f) weak[x] += 1f / rows
        }
        var lo = s.indexOfFirst { it >= .33f }
        var hi = s.indexOfLast { it >= .33f }
        if (lo < 0 || lo == hi) return 0f to 1f
        // Clear plastic can be faint: look further out for a weaker line that stands out from its neighbors
        fun line(j: Int): Boolean {
            if (weak[j] < .3f) return false
            val near = ((max(0, j - 9) until max(0, j - 3)) + (min(m, j + 4) until min(m, j + 10))).map { weak[it] }
            if (near.size < 4) return false
            val sorted = near.sorted()
            val mid = if (sorted.size % 2 == 1) sorted[sorted.size / 2] else (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2
            return weak[j] - mid >= .2f
        }
        (3..lo - 4).firstOrNull { line(it) }?.let { lo = it }
        (hi + 4..m - 3).lastOrNull { line(it) }?.let { hi = it }
        return (lo + .5f) / n to (hi + 2.5f) / n
    }

    /** Which side of the holder has the III tab: 0 top, 1 right, 2 bottom, 3 left, or null if none is clear. */
    fun tabSide(px: IntArray, w: Int, h: Int): Int? {
        val s = shrink(px, w, h, 480)
        val g = s.gray()
        val score = FloatArray(4) { side ->
            val turned = side % 2 == 1
            val along = if (turned) s.h else s.w
            val depth = if (turned) s.w else s.h
            val a0 = (along * .3f).toInt(); val a1 = (along * .7f).toInt(); val d = (depth * .17f).toInt()
            val x0: Int; val y0: Int; val rw: Int; val rh: Int
            when (side) {
                0 -> { x0 = a0; y0 = 0; rw = a1 - a0; rh = d }
                1 -> { x0 = s.w - d; y0 = a0; rw = d; rh = a1 - a0 }
                2 -> { x0 = a0; y0 = s.h - d; rw = a1 - a0; rh = d }
                else -> { x0 = 0; y0 = a0; rw = d; rh = a1 - a0 }
            }
            var best = 0f
            for (f in floatArrayOf(.06f, .075f, .09f, .11f, .13f)) {
                val n = (along * f).toInt()
                if (n < 8 || n >= min(rw, rh)) continue
                best = max(best, match(g, s.w, x0, y0, rw, rh, bars(n, turned), n))
            }
            best
        }
        val order = score.indices.sortedByDescending { score[it] }
        return order[0].takeIf { score[order[0]] >= .66f && score[order[0]] - score[order[1]] >= .1f }
    }

    /** The three bars on black, [n] pixels square, with its average taken out and scaled to length 1. */
    private fun bars(n: Int, turned: Boolean): FloatArray {
        val o = FloatArray(n * n)
        val tone = floatArrayOf(235f, 225f, 170f)
        for (y in 0 until n) for (x in 0 until n) {
            var sum = 0f
            for (sy in 0..3) for (sx in 0..3) {
                val u = (x + (sx + .5f) / 4) / n * 40; val v = (y + (sy + .5f) / 4) / n * 40
                if (v < 6 || v > 34) continue
                val at = u - 7 * (34 - v) / 28
                for (i in 0..2) if (at >= 4 + i * 11 && at <= 12 + i * 11) sum += tone[i]
            }
            // Turned a quarter: the tab is on the left or right side
            o[if (turned) (n - 1 - x) * n + y else y * n + x] = sum / 16
        }
        val mean = o.average().toFloat()
        var len = 0f
        for (i in o.indices) { o[i] -= mean; len += o[i] * o[i] }
        len = sqrt(len)
        for (i in o.indices) o[i] /= len
        return o
    }

    /** Best match of [tpl] anywhere in the region, -1 to 1, regardless of brightness and contrast. */
    private fun match(g: FloatArray, w: Int, x0: Int, y0: Int, rw: Int, rh: Int, tpl: FloatArray, n: Int): Float {
        var best = 0f
        for (oy in 0..rh - n) for (ox in 0..rw - n) {
            var sum = 0f; var sq = 0f; var dot = 0f
            for (y in 0 until n) {
                var i = (y0 + oy + y) * w + x0 + ox
                var j = y * n
                for (x in 0 until n) {
                    val p = g[i++]
                    sum += p; sq += p * p; dot += p * tpl[j++]
                }
            }
            val spread = sq - sum * sum / (n * n)
            if (spread > 100f * n) best = max(best, dot / sqrt(spread))
        }
        return best
    }
}
