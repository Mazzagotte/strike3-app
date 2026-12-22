package dev.mazzagotte.strike3.render

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Finds how a card in its holder sits in a photo: where the holder's four corners are,
 * and which side has the III tab. Plain math on pixels (no Android), so it can be tested anywhere.
 */
object CardFinder {
    /** Three color planes, row by row. */
    class Small(val w: Int, val h: Int, val c: Array<FloatArray>) {
        fun gray() = FloatArray(w * h) { .299f * c[0][it] + .587f * c[1][it] + .114f * c[2][it] }
    }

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

    /** A line down one side of the photo: where it meets the top and bottom rows, and how much of it is really an edge. */
    private class Line(val p0: Float, val p1: Float, val seen: Float, val far: Float)

    /**
     * The four outer corners of the holder (top left, top right, bottom right, bottom left; x then y, as
     * fractions of the photo). [score] says how well they fit; under [SURE], have a person look.
     */
    class Corners(val q: List<Float>, val score: Float)

    const val SURE = 3.6f

    /**
     * Finds the holder by tracing its four sides separately, because cards are photographed standing up and at an
     * angle, so no two sides are parallel. For each side it collects the straight lines that follow an edge, then
     * picks the four that are furthest out, clearest, and together shaped like a holder.
     * Tuned on the 539 photos in the collection (Dec 2026).
     */
    fun corners(px: IntArray, w: Int, h: Int): Corners? {
        val s = shrink(px, w, h, 360)
        val f = Array(3) { blur(s.c[it], s.w, s.h) }
        val gw = s.w; val gh = s.h
        val gx = FloatArray(gw * gh); val gy = FloatArray(gw * gh)
        for (y in 0 until gh) for (x in 0 until gw) {
            val i = y * gw + x
            for (c in f) {
                if (x in 1 until gw - 1) gx[i] = max(gx[i], abs(c[i + 1] - c[i - 1]))
                if (y in 1 until gh - 1) gy[i] = max(gy[i], abs(c[i + gw] - c[i - gw]))
            }
        }
        // Every side is searched as if it were the left one
        val left = Grid(gw, gh) { x, y -> gx[y * gw + x] }
        val right = Grid(gw, gh) { x, y -> gx[y * gw + gw - 1 - x] }
        val top = Grid(gh, gw) { x, y -> gy[x * gw + y] }
        val bottom = Grid(gh, gw) { x, y -> gy[(gh - 1 - x) * gw + y] }
        val ls = lines(left); val rs = lines(right); val ts = lines(top); val bs = lines(bottom)
        // How small the card is in the photo helps choose, but says nothing about how good the fit is
        var best = -99f; var fit = 0f; var pick: Array<Line>? = null
        for (l in ls) for (r in rs) for (t in ts) for (b in bs) {
            val cw = gw - 1 - (r.p0 + r.p1) / 2 - (l.p0 + l.p1) / 2
            val ch = gh - 1 - (b.p0 + b.p1) / 2 - (t.p0 + t.p1) / 2
            if (cw <= 0 || ch <= 0) continue
            val shape = min(cw, ch) / max(cw, ch)
            val al = lean(l, gh); val ar = -lean(r, gh); val at = lean(t, gw); val ab = -lean(b, gw)
            var c = l.seen - l.far + r.seen - r.far + t.seen - t.far + b.seen - b.far
            // Graded slab, magnetic case, toploader
            c -= min(off(shape, .605f, .012f) + .04f, min(off(shape, .665f, .022f), off(shape, .745f, .015f) + .14f))
            c -= .05f * max(0f, abs(at - ab) - 3) + .04f * max(0f, abs(al - ar) - 7)
            c -= .05f * max(0f, abs((al + ar) / 2 + (at + ab) / 2) - 2)
            if (c > best) { best = c; pick = arrayOf(l, t, r, b); fit = c + l.far + r.far + t.far + b.far }
        }
        val (l, t, r, b) = pick ?: return null
        val lx = refine(left, l); val rx = refine(right, r).let { floatArrayOf(gw - 1 - it[0], gw - 1 - it[1]) }
        val ty = refine(top, t); val by = refine(bottom, b).let { floatArrayOf(gh - 1 - it[0], gh - 1 - it[1]) }
        val q = ArrayList<Float>()
        for ((v, z) in listOf(lx to ty, rx to ty, rx to by, lx to by)) {
            val m = (v[1] - v[0]) / gh; val n = (z[1] - z[0]) / gw
            val y = (z[0] + n * v[0]) / (1 - m * n)
            q += (v[0] + m * y + .5f) / gw; q += (y + .5f) / gh
        }
        return Corners(q, fit)
    }

    private class Grid(val w: Int, val h: Int, at: (Int, Int) -> Float) {
        val g = FloatArray(w * h) { at(it % w, it / w) }
    }

    private fun lean(l: Line, n: Int) = Math.toDegrees(atan2((l.p1 - l.p0).toDouble(), n.toDouble())).toFloat()
    private fun off(v: Float, mid: Float, ok: Float) = 8 * max(0f, abs(v - mid) - ok)

    /** The best few edge-following lines in the outer 30% of the left side. */
    private fun lines(e: Grid): List<Line> {
        val w = e.w; val h = e.h
        val n = (.30f * w).toInt()
        val far = .13f * h
        val rows = IntArray(64) { ((.06f + .88f * it / 63) * h).toInt() }
        // How strongly each spot counts: faint plastic edges count some, clear ones count fully. A pixel of slack.
        val v = Array(64) { r ->
            FloatArray(w) { x ->
                var m = 0f
                for (d in -1..1) if (x + d in 0 until w) m = max(m, e.g[rows[r] * w + x + d])
                .35f * min(m / 9, 1f) + .65f * min(m / 20, 1f)
            }
        }
        val score = Array(n) { a ->
            FloatArray(n) { b ->
                if (abs(a - b) > far) 0f else {
                    var sum = 0f
                    for (r in 0 until 64) {
                        val at = .06f + .88f * r / 63
                        sum += v[r][(a * (1 - at) + b * at + .5f).toInt().coerceIn(0, w - 1)]
                    }
                    sum / 64
                }
            }
        }
        val out = ArrayList<Line>()
        repeat(9) {
            var top = 0f; var ta = 0; var tb = 0
            for (a in 0 until n) for (b in 0 until n) if (score[a][b] > top) { top = score[a][b]; ta = a; tb = b }
            if (top < .3f) return out
            out += Line(ta.toFloat(), tb.toFloat(), top, .9f * (ta + tb) / 2 / w)
            for (a in 0 until n) for (b in 0 until n) {
                if ((abs(a - ta) < 4 && abs(b - tb) < 4) || abs(a + b - ta - tb) < 6) score[a][b] = 0f
            }
        }
        return out
    }

    /** Slides a line's ends by up to 3 pixels to sit right on the edge. */
    private fun refine(e: Grid, l: Line): FloatArray {
        var best = -1f; var p0 = l.p0; var p1 = l.p1
        val y0 = (.05f * e.h).toInt(); val y1 = (.95f * e.h).toInt()
        for (i in -6..6) for (j in -6..6) {
            val a = l.p0 + i / 2f; val b = l.p1 + j / 2f
            var sum = 0f; var y = y0
            while (y < y1) {
                val x = (a + (b - a) * y / e.h).coerceIn(0f, e.w - 1.01f)
                val k = x.toInt(); val t = x - k
                sum += min(e.g[y * e.w + k] * (1 - t) + e.g[y * e.w + k + 1] * t, 45f)
                y += 2
            }
            if (sum > best) { best = sum; p0 = a; p1 = b }
        }
        return floatArrayOf(p0, p1)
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
