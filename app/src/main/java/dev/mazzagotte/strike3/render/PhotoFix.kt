package dev.mazzagotte.strike3.render

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * How a saved photo is turned and squared up when it's shown. It's kept beside the photo and applied on opening,
 * so the photo itself never changes and Reset always works.
 */
data class Adjust(
    /** Quarter turn clockwise: 0, 90, 180, 270. Applied first. */
    val turn: Int = 0,
    /** The holder's corners in the turned photo: top left, top right, bottom right, bottom left (x, y as fractions). */
    val q: List<Float> = WHOLE,
    /** The quarter turn the photo had before it was adjusted; Reset goes back to it. */
    val base: Int = 0,
    /** From the first version, which only leveled: [q] is a straight box on the photo turned by this many degrees. */
    val tilt: Float = 0f,
    val old: Boolean = false,
) {
    val isNothing get() = turn == 0 && tilt == 0f && q == WHOLE

    /** The same corners on the photo turned another quarter ([quarters] clockwise). */
    fun turned(quarters: Int): Adjust {
        var a = this
        repeat(((quarters % 4) + 4) % 4) {
            val c = a.q
            a = a.copy(turn = (a.turn + 90) % 360, q = listOf(1 - c[7], c[6], 1 - c[1], c[0], 1 - c[3], c[2], 1 - c[5], c[4]))
        }
        return a
    }

    /** The same thing as four plain corners, for a turned photo [w] by [h]. */
    fun plain(w: Int, h: Int): Adjust {
        if (tilt == 0f) return this
        val c = cos(tilt * PI / 180).toFloat(); val s = sin(tilt * PI / 180).toFloat()
        val o = ArrayList<Float>()
        for (i in 0..3) {
            val x = (q[2 * i] - .5f) * w; val y = (q[2 * i + 1] - .5f) * h
            o += (x * c + y * s) / w + .5f; o += (-x * s + y * c) / h + .5f
        }
        return copy(q = o, tilt = 0f)
    }

    fun toJson(): String = JSONObject().put("turn", turn).put("base", base).put("tilt", tilt.toDouble()).put("old", old)
        .put("q", JSONArray(q.map { it.toDouble() })).toString()

    companion object {
        val WHOLE = listOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f)

        fun fromJson(s: String): Adjust? = runCatching {
            val o = JSONObject(s)
            val a = o.optJSONArray("q")
            if (a != null) {
                Adjust(o.getInt("turn"), List(8) { a.getDouble(it).toFloat() }, o.optInt("base"), o.optDouble("tilt", 0.0).toFloat(), o.optBoolean("old"))
            } else {
                val l = o.getDouble("l").toFloat(); val t = o.getDouble("t").toFloat()
                val r = o.getDouble("r").toFloat(); val b = o.getDouble("b").toFloat()
                Adjust(o.getInt("turn"), listOf(l, t, r, t, r, b, l, b), o.optInt("base"), o.getDouble("angle").toFloat(), old = true)
            }
        }.getOrNull()
    }
}

object PhotoFix {
    /**
     * Turns the photo and squares up the holder: its four corners become a straight rectangle, like a scan.
     * [margin]: extra space to keep all around, as a fraction of the long side.
     */
    fun apply(src: Bitmap, a: Adjust, margin: Float = 0f): Bitmap {
        if (a.isNothing) return src
        val bmp = PhotoTools.rotate(src, a.turn)
        if (a.tilt == 0f && a.q == Adjust.WHOLE) return bmp
        val q = a.plain(bmp.width, bmp.height).q
        val p = FloatArray(8) { q[it] * if (it % 2 == 0) bmp.width else bmp.height }
        fun side(i: Int, j: Int) = hypot(p[2 * i] - p[2 * j], p[2 * i + 1] - p[2 * j + 1])
        val w = max(1, ((side(0, 1) + side(3, 2)) / 2).roundToInt())
        val h = max(1, ((side(0, 3) + side(1, 2)) / 2).roundToInt())
        val m = Matrix()
        val e = (margin * max(w, h)).roundToInt()
        val x0 = e.toFloat(); val x1 = (e + w).toFloat(); val y1 = (e + h).toFloat()
        val to = floatArrayOf(x0, x0, x1, x0, x1, y1, x0, y1)
        if (!m.setPolyToPoly(p, 0, to, 0, 4)) return bmp
        val out = Bitmap.createBitmap(w + 2 * e, h + 2 * e, Bitmap.Config.ARGB_8888)
        // Past the photo's edge, its last pixels carry on, so there's no flat patch
        val shade = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(m) }
        Canvas(out).drawPaint(Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { shader = shade })
        return out
    }

    /** The table's color (middle value around the photo's rim), for corners that turning leaves empty. */
    fun surround(bmp: Bitmap): Int {
        val r = ArrayList<Int>(); val g = ArrayList<Int>(); val b = ArrayList<Int>()
        fun add(x: Int, y: Int) { val p = bmp.getPixel(x, y); r += Color.red(p); g += Color.green(p); b += Color.blue(p) }
        for (i in 0 until 60) {
            val x = i * (bmp.width - 1) / 59; val y = i * (bmp.height - 1) / 59
            add(x, 0); add(x, bmp.height - 1); add(0, y); add(bmp.width - 1, y)
        }
        fun mid(v: ArrayList<Int>) = v.sorted()[v.size / 2]
        return Color.rgb(mid(r), mid(g), mid(b))
    }

    private fun pixels(b: Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }

    private fun small(b: Bitmap, side: Int): Bitmap {
        val k = side.toFloat() / max(b.width, b.height)
        return if (k >= 1f) b else Bitmap.createScaledBitmap(b, max(1, (b.width * k).roundToInt()), max(1, (b.height * k).roundToInt()), true)
    }

    /** What to do with a photo, and whether the holder was clear enough to trust it. */
    data class Found(val adjust: Adjust, val sure: Boolean)

    /**
     * Works out the whole fix for a photo: find the holder's corners, square it up, and turn it upright.
     * [words]: things known to be printed on the card (player, team, set), which settle which way is up.
     */
    suspend fun find(photo: Bitmap, words: List<String> = emptyList()): Found = withContext(Dispatchers.Default) {
        val src = small(photo, 1500)
        val tiny = small(src, 1080)
        val got = CardFinder.corners(pixels(tiny), tiny.width, tiny.height)
        val fit = if (got == null) Adjust() else Adjust(q = roomy(got.q))
        val sure = got != null && got.score >= CardFinder.SURE
        // Read the whole photo when the holder isn't clear, in case the corners cut the text off
        val turn = upright(if (sure) apply(src, fit) else src, words)
        Found(fit.turned(turn / 90), sure)
    }

    /** A sliver of space around the holder, without reaching past the photo. */
    private fun roomy(q: List<Float>): List<Float> {
        val m = .008f
        val cx = (q[0] + q[2] + q[4] + q[6]) / 4; val cy = (q[1] + q[3] + q[5] + q[7]) / 4
        return q.mapIndexed { i, v ->
            val out = v + (v - if (i % 2 == 0) cx else cy) * 2 * m
            if (out < 0f) min(v, 0f) else if (out > 1f) max(v, 1f) else out
        }
    }

    /** The corners of the holder in a photo that [apply] squared up with a [margin]. */
    fun inside(w: Int, h: Int, margin: Float): Adjust {
        val e = margin * max(w, h) / (1 + 2 * margin)
        val x = e / w; val y = e / h
        return Adjust(q = listOf(x, y, 1 - x, y, 1 - x, 1 - y, x, 1 - y))
    }

    /** Is it enough of a change to be worth showing? */
    fun worthIt(a: Adjust, before: Adjust, photo: Bitmap): Boolean {
        val side = a.turn % 180 != 0
        val w = if (side) photo.height else photo.width; val h = if (side) photo.width else photo.height
        val was = before.turned((a.turn - before.turn) / 90).plain(w, h).q
        return a.turn != before.turn || a.q.indices.any { abs(a.q[it] - was[it]) > .012f }
    }

    /**
     * Clockwise turn (0, 90, 180, 270) that makes the card read upright. Reads it all four ways and goes with
     * the one where the most text comes out level; if that's not clear, the III tab goes to the top.
     */
    private suspend fun upright(card: Bitmap, words: List<String>): Int {
        val look = words.flatMap { it.lowercase().split(Regex("[^a-z]+")) }.filter { it.length >= 4 }.toSet()
        val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val score = IntArray(4)
        try {
            for (q in intArrayOf(0, 1, 3, 2)) {
                val text = client.process(InputImage.fromBitmap(PhotoTools.rotate(card, q * 90), 0)).await()
                var letters = 0; var known = false
                for (line in text.textBlocks.flatMap { it.lines }) {
                    val p = line.cornerPoints ?: continue
                    val n = line.text.count { it.isLetter() }
                    if (p.size < 2 || n < 3) continue
                    if (abs(Math.toDegrees(atan2((p[1].y - p[0].y).toDouble(), (p[1].x - p[0].x).toDouble()))) > 25) continue
                    letters += n
                    if (line.text.lowercase().split(Regex("[^a-z]+")).any { it in look }) known = true
                }
                score[q] = letters + if (known) 40 else 0
                if (known || (q == 0 && letters >= 60)) return q * 90
            }
        } catch (_: Exception) {
            // The reader isn't ready yet; the tab can still tell
        } finally {
            client.close()
        }
        val order = score.indices.sortedByDescending { score[it] }
        if (score[order[0]] >= 10 && score[order[0]] >= 1.6f * score[order[1]]) return order[0] * 90
        val s = small(card, 700)
        val tab = CardFinder.tabSide(pixels(s), s.width, s.height) ?: return 0
        return (4 - tab) % 4 * 90
    }
}
