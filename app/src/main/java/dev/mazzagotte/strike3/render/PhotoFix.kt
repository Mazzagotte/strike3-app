package dev.mazzagotte.strike3.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * How a saved photo is turned, leveled and cropped when it's shown. It's kept beside the photo and applied on
 * opening, so the photo itself never changes and Reset always works. The card is only turned and trimmed,
 * never stretched.
 */
data class Adjust(
    /** Quarter turn clockwise: 0, 90, 180, 270. Applied first. */
    val turn: Int = 0,
    /** Small clockwise turn in degrees, to level the card. */
    val angle: Float = 0f,
    /** Crop in the turned photo, as fractions of its width and height (can reach past the photo's edges). */
    val l: Float = 0f,
    val t: Float = 0f,
    val r: Float = 1f,
    val b: Float = 1f,
    /** The quarter turn the photo had before it was adjusted; Reset goes back to it. */
    val base: Int = 0,
) {
    val isNothing get() = turn == 0 && angle == 0f && l == 0f && t == 0f && r == 1f && b == 1f

    /** The same crop on the photo turned another quarter ([quarters] clockwise). */
    fun turned(quarters: Int): Adjust {
        var a = this
        repeat(((quarters % 4) + 4) % 4) { a = a.copy(turn = (a.turn + 90) % 360, l = 1 - a.b, t = a.l, r = 1 - a.t, b = a.r) }
        return a
    }

    fun toJson(): String = JSONObject().put("turn", turn).put("angle", angle.toDouble()).put("l", l.toDouble())
        .put("t", t.toDouble()).put("r", r.toDouble()).put("b", b.toDouble()).put("base", base).toString()

    companion object {
        fun fromJson(s: String): Adjust? = runCatching {
            val o = JSONObject(s)
            Adjust(
                o.getInt("turn"), o.getDouble("angle").toFloat(), o.getDouble("l").toFloat(), o.getDouble("t").toFloat(),
                o.getDouble("r").toFloat(), o.getDouble("b").toFloat(), o.optInt("base"),
            ).takeIf { it.r - it.l > .05f && it.b - it.t > .05f }
        }.getOrNull()
    }
}

object PhotoFix {
    fun apply(src: Bitmap, a: Adjust): Bitmap {
        if (a.isNothing) return src
        val bmp = PhotoTools.rotate(src, a.turn)
        if (a.angle == 0f && a.l == 0f && a.t == 0f && a.r == 1f && a.b == 1f) return bmp
        val w = max(1, ((a.r - a.l) * bmp.width).roundToInt())
        val h = max(1, ((a.b - a.t) * bmp.height).roundToInt())
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(surround(bmp))
        c.translate(-a.l * bmp.width, -a.t * bmp.height)
        c.rotate(a.angle, bmp.width / 2f, bmp.height / 2f)
        c.drawBitmap(bmp, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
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

    /**
     * Works out the whole fix for a photo: level it, find the holder, and turn it upright.
     * [words]: things known to be printed on the card (player, team, set), which settle which way is up.
     */
    suspend fun find(photo: Bitmap, words: List<String> = emptyList()): Adjust = withContext(Dispatchers.Default) {
        val src = small(photo, 1500)
        val tiny = small(src, 640)
        val angle = CardFinder.tilt(pixels(tiny), tiny.width, tiny.height).let { if (abs(it) < .3f) 0f else it }
        // Leveling swings the corners out, so look on a canvas big enough to hold them
        val rad = abs(angle) * PI.toFloat() / 180
        val ex = ((cos(rad) + src.height.toFloat() / src.width * sin(rad)) - 1) / 2
        val ey = ((cos(rad) + src.width.toFloat() / src.height * sin(rad)) - 1) / 2
        val open = Adjust(angle = angle, l = -max(0f, ex), t = -max(0f, ey), r = 1 + max(0f, ex), b = 1 + max(0f, ey))
        val level = apply(tiny, open)
        val box = CardFinder.box(pixels(level), level.width, level.height)
        val fit = if (box == null) open else {
            // The same margin all around that posts expect, but no made-up background past the photo
            val m = PhotoTools.TRIM_MARGIN * max((box.r - box.l) * level.width, (box.b - box.t) * level.height)
            val mx = m / level.width; val my = m / level.height
            fun x(v: Float) = open.l + v.coerceIn(0f, 1f) * (open.r - open.l)
            fun y(v: Float) = open.t + v.coerceIn(0f, 1f) * (open.b - open.t)
            open.copy(l = x(box.l - mx), t = y(box.t - my), r = x(box.r + mx), b = y(box.b + my))
        }
        val card = apply(src, fit)
        fit.turned(upright(card, words) / 90)
    }

    /** Is it enough of a change to be worth showing? */
    fun worthIt(a: Adjust, before: Int): Boolean =
        a.turn != before || abs(a.angle) >= .6f || (a.r - a.l) * (a.b - a.t) < .88f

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
