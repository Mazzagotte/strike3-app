package dev.mazzagotte.strike3.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import dev.mazzagotte.strike3.R
import dev.mazzagotte.strike3.data.Card
import dev.mazzagotte.strike3.ui.easeOut
import dev.mazzagotte.strike3.ui.seg
import dev.mazzagotte.strike3.util.Media
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * A vertical video (1080×1920) of the card being pulled from a Strike III foil pack: the pack drops in, its top
 * tears off, the card rises out bars first and spins to its front, then to its back. 1/1s come in a gold pack.
 * No sound, so music can be added in Instagram.
 */
object PackRip {
    private const val W = SpinReel.W
    private const val H = SpinReel.H
    private const val FPS = SpinReel.FPS

    // The pack art (res/drawable-nodpi/pack_*.webp) and where it tears, down from its top
    private const val PW = 760f
    private const val PH = 1080f
    private const val TEAR = 104f
    private const val PACK_Y = 350f
    private const val CARD_Y = 812f

    private const val TEAR_FROM = 1.95f
    private const val TEAR_TO = 2.95f
    private const val RISE = 2.95f
    private const val OUT = 4.1f
    private const val SPIN = 4.25f
    private const val WORDS = 5.35f
    private const val SLAM = 5.95f
    private const val BACK = 8.3f
    private const val END = 9.2f
    private const val END_WITH_BACK = 12.2f

    /** The words under the card, and which pack it comes in. */
    internal class Text(val name: String, val line: String, val slam: String?, val gold: Boolean)

    internal fun text(card: Card): Text {
        val serial = card.serial.trim()
        val oneOfOne = Regex("""(^|\D)0*1\s*/\s*0*1(\D|$)""").containsMatchIn(serial) || Regex("""^(1 of 1|one of one)$""", RegexOption.IGNORE_CASE).matches(serial)
        // The rarest thing about it: its number, else what kind of card it is
        val slam = when {
            oneOfOne -> "1/1"
            serial.any { it.isDigit() } -> serial.replace(" ", "")
            card.isAuto -> "AUTO"
            card.isPatch -> "RELIC"
            card.isRookie -> "ROOKIE"
            else -> null
        }
        val line = listOfNotNull(
            listOf(card.year.trim(), card.setName.trim()).filter { it.isNotEmpty() }.joinToString(" "),
            card.parallel.trim(),
            "AUTO".takeIf { card.isAuto && slam != "AUTO" },
            "RELIC".takeIf { card.isPatch && slam != "RELIC" },
            "ROOKIE".takeIf { card.isRookie && slam != "ROOKIE" },
        ).filter { it.isNotEmpty() }.joinToString("  ·  ")
        return Text(card.player.trim().uppercase(), line.uppercase(), slam, oneOfOne)
    }

    /** Makes the video, saves it to Movies/Strike III and returns it. */
    suspend fun make(context: Context, card: Card, progress: (Float) -> Unit): Uri {
        val file = File(context.cacheDir, "pack-rip.mp4")
        try {
            withContext(Dispatchers.Default) {
                val photos = SpinReel.photos(context, card)
                if (photos.isEmpty()) error("Couldn't open this card's photo.")
                val painter = Painter(context, photos, text(card))
                val frames = (painter.seconds * FPS).roundToInt()
                SpinReel.encode(file, frames) { i, canvas ->
                    ensureActive()
                    painter.draw(canvas, i / FPS.toFloat())
                    if (i % 6 == 0) withContext(Dispatchers.Main) { progress(i / frames.toFloat()) }
                }
            }
            return withContext(Dispatchers.IO) { Media.saveVideo(context, file, "strike3-pack-" + Media.stamp()) }
        } finally {
            file.delete()
        }
    }

    private class Bit(val at: Float, val vx: Float, val vy: Float, val size: Float, val spin: Float, val turn: Float, val gold: Boolean)
    private class Mote(val x: Float, val y: Float, val v: Float, val r: Float, val spin: Float)

    internal class Painter(context: Context, photos: List<Bitmap>, private val text: Text) {
        val seconds = if (photos.size > 1) END_WITH_BACK else END
        private val cards = SpinReel.CardSpin(photos)
        private val bebas = ResourcesCompat.getFont(context, R.font.bebas_neue)
        private val oswald = ResourcesCompat.getFont(context, R.font.oswald_medium)
        private val pack = art(context, if (text.gold) R.drawable.pack_gold else R.drawable.pack_black)
        private val shine = art(context, R.drawable.pack_shine)

        // The ragged tear: how far it strays from the line, every 8 pixels across
        private val edge = FloatArray(96)
        private val bits: List<Bit>
        private val motes: List<Mote>
        private val body: Bitmap
        private val strip: Bitmap
        private val cardShadow: Bitmap

        private val p = Paint()
        private val screen = PorterDuffXfermode(PorterDuff.Mode.SCREEN)

        init {
            // The same "random" every time
            var seed = 77L
            fun r(): Float { seed = seed * 16807 % 2147483647; return seed / 2147483647f }
            var j = 0f
            for (i in edge.indices) {
                j = j * .72f + (r() - .5f) * 9
                edge[i] = j + (if (i % 2 == 1) 2.2f else -2.2f) * r() * 1.6f
            }
            bits = List(150) { Bit(r(), (r() - .42f) * 620, -(180 + r() * 900), (3 + r() * 11) * (.6f + r() * .9f), r() * 6.3f, 4 + r() * 11, r() < .5f) }
            motes = List(60) { Mote(r() * W, r() * H, 8 + r() * 26, 1 + r() * 2.6f, r() * 6.3f) }
            body = cut { moveTo(-5f, PH + 20); for (i in edge.indices) lineTo(ex(i), TEAR + edge[i]); lineTo(PW + 5, PH + 20) }
            strip = Bitmap.createBitmap(
                cut { moveTo(-5f, -20f); for (i in edge.indices) lineTo(ex(i), TEAR + edge[i]); lineTo(PW + 5, -20f) }, 0, 0, PW.toInt(), 130,
            )
            cardShadow = Bitmap.createBitmap(450, 550, Bitmap.Config.ARGB_8888).also {
                Canvas(it).drawRoundRect(
                    RectF(55f, 55f, 395f, 495f), 20f, 20f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x8C000000.toInt(); maskFilter = BlurMaskFilter(34f, BlurMaskFilter.Blur.NORMAL) },
                )
            }
        }

        private fun art(context: Context, id: Int): Bitmap =
            BitmapFactory.decodeResource(context.resources, id, BitmapFactory.Options().apply { inScaled = false })

        private fun ex(i: Int) = i * PW / 95

        private fun cut(shape: Path.() -> Unit): Bitmap {
            val b = Bitmap.createBitmap(PW.toInt(), PH.toInt(), Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            val q = Paint(Paint.ANTI_ALIAS_FLAG)
            c.drawPath(Path().apply { shape(); close() }, q)
            q.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            c.drawBitmap(pack, 0f, 0f, q)
            return b
        }

        // ---- Small helpers ----

        private fun mix(a: Float, b: Float, k: Float) = a + (b - a) * k
        private fun smooth(x: Float) = x * x * (3 - 2 * x)
        private fun argb(a: Float, rgb: Int) = ((a.coerceIn(0f, 1f) * 255).roundToInt() shl 24) or rgb
        private fun fresh(mode: PorterDuffXfermode? = null): Paint = p.apply {
            reset(); isAntiAlias = true; isFilterBitmap = true; isDither = true; xfermode = mode
        }

        /** A round glow. */
        private fun glow(c: Canvas, x: Float, y: Float, r: Float, rgb: Int, a: Float, mode: PorterDuffXfermode? = null) {
            if (a <= 0f) return
            fresh(mode).shader = RadialGradient(
                x, y, r, intArrayOf(argb(a, rgb), argb(a.coerceAtMost(1f) * .42f, rgb), rgb), floatArrayOf(0f, .35f, 1f), Shader.TileMode.CLAMP,
            )
            c.drawCircle(x, y, r, p)
        }

        /** A band of light sweeping across the foil's creases. */
        private fun sheen(c: Canvas, at: Float, amount: Float) {
            if (at < -260 || at > PW + 260) return
            val layer = c.saveLayer(0f, 0f, PW, PH, fresh(screen))
            c.drawBitmap(shine, 0f, 0f, fresh())
            fresh(PorterDuffXfermode(PorterDuff.Mode.SRC_IN)).shader = LinearGradient(
                at - 260, 0f, at + 260, 200f, intArrayOf(0x00FFF0CD, argb(amount, 0xFFF0CD), 0x00FFF0CD), null, Shader.TileMode.CLAMP,
            )
            c.drawRect(0f, 0f, PW, PH, p)
            c.restoreToCount(layer)
        }

        // ---- One frame ----

        fun draw(c: Canvas, t: Float) {
            c.drawColor(0xFF0A0B0D.toInt())
            val tear = smooth(seg(t, TEAR_FROM, TEAR_TO))
            val burst = seg(t, RISE - .1f, RISE + .18f) * (1 - seg(t, RISE + .35f, RISE + 1.7f))
            val rise = smooth(seg(t, RISE + .1f, OUT))
            val gone = seg(t, RISE + .45f, OUT + .25f)
            val torn = -20 + tear * (PW + 40)

            glow(c, 540f, 640f, 1050f, 0x464E5C, .36f)
            glow(c, 540f, 900f, 820f, 0xFFBE46, .05f + .05f * tear + .42f * burst + .10f * rise)
            c.save()
            c.translate(540f, 1560f); c.scale(1f, .17f)
            glow(c, 0f, 0f, 720f, 0x96A0B4, .16f * (1 - gone) + .10f)
            c.restore()

            c.save()
            // The slam jolts everything
            val jolt = seg(t, SLAM, SLAM + .35f)
            if (text.slam != null && jolt > 0 && jolt < 1) c.translate(0f, sin(jolt * 20) * 11 * (1 - jolt).pow(2))

            // Where the pack is: it drops in, shakes twice, tears, then falls away
            var dx = 0f
            val k1 = seg(t, 1.25f, 1.45f); val k2 = seg(t, 1.55f, 1.8f)
            if (k1 > 0 && k1 < 1) dx = sin(k1 * 12.6f) * 7 * (1 - k1)
            if (k2 > 0 && k2 < 1) dx = sin(k2 * 18.8f) * 12 * (1 - k2)
            if (tear > 0 && tear < 1) dx += sin(t * 95) * 2.2f
            val land = easeOut(seg(t, .15f, .95f))
            val drop = gone * gone * 1500
            val py = mix(-1300f, PACK_Y, land) + sin(seg(t, .85f, 1.3f) * PI.toFloat()) * 16 + sin(t * 1.5f) * 3 + drop
            val lean = mix(-.16f, -.012f, land) + sin(t * 1.2f) * .006f + dx * .0009f - gone * .10f
            val here = drop < 1450
            fun inPack(draw: () -> Unit) {
                c.save()
                c.translate(540 + dx, py + PH / 2)
                c.rotate(Math.toDegrees(lean.toDouble()).toFloat())
                c.translate(-PW / 2, -PH / 2)
                draw()
                c.restore()
            }

            if (tear > 0 && gone < 1) inPack { rays(c, t, torn, max(tear * .55f, burst), 1 - gone) }
            if (tear > 0 && here) inPack { mouth(c, torn, tear, 1 - gone) }
            if (t > RISE) card(c, t, py - drop + PH / 2 + 40, rise, lean, burst)
            if (here) {
                inPack {
                    if (tear <= 0) c.drawBitmap(pack, 0f, 0f, fresh())
                    else {
                        c.drawBitmap(body, 0f, 0f, fresh())
                        if (tear < 1) {
                            // Not torn yet on the right
                            c.save(); c.clipRect(torn, 0f, PW, PH); c.drawBitmap(pack, 0f, 0f, fresh()); c.restore()
                        }
                    }
                    if (t < 1.75f) sheen(c, mix(-300f, 1100f, seg(t, .75f, 1.7f)), .75f)
                    if (tear > 0) {
                        if (tear < 1) sheen(c, torn, .8f)
                        // Light catches the torn edge
                        val lip = Path()
                        for (i in edge.indices) if (ex(i) <= torn) { if (i == 0) lip.moveTo(0f, TEAR + edge[0]) else lip.lineTo(ex(i), TEAR + edge[i]) }
                        fresh().apply { style = Paint.Style.STROKE; strokeWidth = 3.2f; color = 0xF2FFF6DC.toInt() }
                        c.drawPath(lip, p)
                    }
                }
                val fly = seg(t, TEAR_TO, TEAR_TO + 1f)
                if (tear > 0 && fly < 1) inPack { strip(c, torn, tear, fly) }
            }
            if (tear > 0 && tear < 1) inPack {
                glow(c, torn, TEAR, 210f, 0xFFE196, .95f, screen)
                glow(c, torn, TEAR, 60f, 0xFFFFF0, 1f, screen)
            }
            bits(c, t)
            glow(c, 540f, 450f, 1300f, 0xFFDE96, .62f * burst * burst, screen)
            fresh()
            for (m in motes) {
                val y = ((m.y - m.v * t) % H + H) % H
                p.color = argb((.10f + .22f * sin(m.spin + t * 1.3f).pow(2)) * (.35f + .65f * seg(t, 2.9f, 4f)), 0xFFDC96)
                c.drawCircle(m.x + sin(t * .5f + m.spin) * 14, y, m.r, p)
            }
            words(c, t)
            c.restore()

            val dark = max(1 - seg(t, 0f, .2f), seg(t, seconds - .35f, seconds))
            if (dark > 0) c.drawColor(argb(dark, 0x0A0B0D))
        }

        private fun rays(c: Canvas, t: Float, torn: Float, lit: Float, left: Float) {
            for (i in 0 until 15) {
                val x = PW * (i + .5f) / 15
                if (x > torn) continue
                val a = (x / PW - .5f) * 1.25f + sin(t * .9f + i * 2.1f) * .09f
                val len = (420 + 330 * abs(sin(i * 1.9f + t * .8f))) * (.5f + lit * 1.15f)
                val near = 13 + 9 * sin(i * 3.7f)
                val far = 60 + 30 * sin(i * 2.3f)
                val tx = x + sin(a) * len
                val ty = TEAR - cos(a) * len
                fresh(screen).shader = LinearGradient(
                    x, TEAR, tx, ty, argb(.30f * lit * left * (.6f + .4f * sin(i * 5.1f + t * 2.3f)), 0xFFE296), 0x00FFBE50, Shader.TileMode.CLAMP,
                )
                c.drawPath(Path().apply { moveTo(x - near, TEAR + 20); lineTo(tx - far, ty); lineTo(tx + far, ty); lineTo(x + near, TEAR + 20); close() }, p)
            }
        }

        /** The inside of the pack, seen over the torn edge. */
        private fun mouth(c: Canvas, torn: Float, tear: Float, left: Float) {
            val back = Path().apply {
                moveTo(3f, TEAR + 160)
                for (i in edge.indices) {
                    val x = ex(i)
                    if (x > torn) break
                    lineTo(x, TEAR + edge[95 - i] * .8f - 20 * max(0f, sin(PI.toFloat() * x / PW)).pow(.6f) * seg(torn - x, 0f, 160f))
                }
                lineTo(min(torn, PW - 3).coerceAtLeast(3f), TEAR + 160)
                close()
            }
            fresh().shader = LinearGradient(
                0f, TEAR - 25, 0f, TEAR + 60, intArrayOf(0xFFE8DCC0.toInt(), 0xFF8D8370.toInt(), 0xFF2A2620.toInt()), null, Shader.TileMode.CLAMP,
            )
            c.drawPath(back, p)
            glow(c, PW / 2, TEAR + 30, 430f, 0xFFCD6E, .55f * tear * left, screen)
        }

        /** The top of the pack, curling up as it tears and then flying off. */
        private fun strip(c: Canvas, torn: Float, tear: Float, fly: Float) {
            c.save()
            c.translate(PW + fly * 560, -(620 * fly - 1500 * fly * fly))
            c.rotate(Math.toDegrees((fly * 2.6f + tear * .05f).toDouble()).toFloat())
            c.translate(-PW, 0f)
            val n = 76
            val v = FloatArray((n + 1) * 4)
            for (i in 0..n) {
                val x = i * PW / n
                val d = ((torn - x) / PW).coerceIn(0f, 1f)
                val lift = -175 * d.pow(1.7f) * tear
                val sx = PW - (PW - x) * (1 - .10f * d)
                v[2 * i] = sx; v[2 * i + 1] = lift
                v[2 * (n + 1 + i)] = sx; v[2 * (n + 1 + i) + 1] = lift + strip.height
            }
            c.drawBitmapMesh(strip, n, 1, v, 0, null, 0, fresh())
            c.restore()
        }

        /** The card, rising out of the pack and spinning. */
        private fun card(c: Canvas, t: Float, from: Float, rise: Float, lean: Float, burst: Float) {
            val y = mix(from, CARD_Y, rise)
            val s = mix(.93f, 1.08f, smooth(seg(t, RISE + .5f, OUT + .15f)))
            val back = cards.last > 0 && t >= BACK
            val a = t - if (back) BACK else SPIN
            // Once it has settled it keeps drifting a little
            val angle = if (t < SPIN) 0f else cards.angle(a) + .045f * sin((a - 1.75f) * 1.3f) * seg(a, 1.75f, 2.75f) * (if (back || cards.last == 0) 1f else 1 - seg(t, BACK - .4f, BACK))
            glow(c, 540f, y, 900f, 0xFFBE46, .20f * seg(rise, .3f, 1f))
            c.save()
            c.translate(540f, y)
            c.rotate(Math.toDegrees(mix(lean, 0f, rise).toDouble()).toFloat())
            c.scale(s, s)
            val wide = abs(cos(angle))
            c.drawBitmap(cardShadow, null, RectF(-450 * wide + 14, -510f, 450 * wide + 14, 590f), fresh())
            cards.draw(c, if (back) 1 else 0, angle)
            c.restore()
        }

        /** Scraps of foil. */
        private fun bits(c: Canvas, t: Float) {
            for (b in bits) {
                val u = t - (TEAR_FROM + b.at * (TEAR_TO - TEAR_FROM))
                if (u < 0 || u > 2.2f) continue
                val flat = abs(cos(b.spin + b.turn * u))
                val l = .35f + .65f * flat
                c.save()
                c.translate(540 - PW / 2 + b.at * PW + b.vx * u * .75f, PACK_Y + TEAR + b.vy * u + 900 * u * u)
                c.rotate(Math.toDegrees((b.spin + u * b.turn * .4f).toDouble()).toFloat())
                c.scale(1f, max(.12f, flat))
                val (r, g, bl) = if (b.gold) Triple(255, 205, 100) else Triple(235, 238, 245)
                fresh().color = argb(1 - seg(u, 1.5f, 2.2f), ((r * l).toInt() shl 16) or ((g * l).toInt() shl 8) or (bl * l).toInt())
                c.drawRect(-b.size / 2, -b.size * .35f, b.size / 2, b.size * .35f, p)
                c.restore()
            }
        }

        // ---- Words ----

        private fun words(c: Canvas, t: Float) {
            val up = easeOut(seg(t, WORDS, WORDS + .5f))
            if (up > 0 && text.name.isNotEmpty()) name(c, up)

            val faded = seg(t, WORDS + .35f, WORDS + .8f)
            if (faded > 0 && text.line.isNotEmpty()) {
                val q = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = oswald; textSize = 36f; letterSpacing = .14f; textAlign = Paint.Align.CENTER; color = argb(faded, 0xA9AFB8) }
                val wide = q.measureText(text.line)
                if (wide > 960) q.textSize = max(27f, 36 * 960 / wide)
                c.drawText(TextUtils.ellipsize(text.line, q, 970f, TextUtils.TruncateAt.END).toString(), 540f, 1546f, q)
            }

            val hit = seg(t, SLAM - .16f, SLAM)
            if (hit > 0 && text.slam != null) slam(c, t, hit, text.slam)
        }

        private fun name(c: Canvas, up: Float) {
            val q = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = bebas; textSize = 138f; letterSpacing = .015f; textAlign = Paint.Align.CENTER }
            val wide = q.measureText(text.name)
            if (wide > 950) q.textSize = max(70f, 138 * 950 / wide)
            val name = TextUtils.ellipsize(text.name, q, 990f, TextUtils.TruncateAt.END).toString()
            val base = 1470 + 170 * (1 - up)
            c.save()
            c.clipRect(0f, 1330f, W.toFloat(), 1506f)
            // Leans like the bars
            c.translate(.219f * base, 0f)
            c.skew(-.219f, 0f)
            // It leans around its foot, so nudge it back to the middle
            val x = 540f - .219f * q.textSize * .35f
            q.color = 0x99000000.toInt(); c.drawText(name, x + 3, base + 6, q)
            q.color = 0xFFFFFFFF.toInt(); c.drawText(name, x, base, q)
            q.shader = LinearGradient(0f, base - q.textSize * .7f, 0f, base, SpinReel.SILVER, SpinReel.STOPS, Shader.TileMode.CLAMP)
            c.drawText(name, x + 1.5f, base + 2, q)
            c.restore()
        }

        private fun slam(c: Canvas, t: Float, hit: Float, word: String) {
            val q = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = bebas; textSize = 96f; letterSpacing = .04f; textAlign = Paint.Align.CENTER; color = argb(hit, 0x17130A) }
            val half = max(115f, q.measureText(word) / 2 + 48)
            val plate = Path().apply { moveTo(-half + 22, -52f); lineTo(half + 22, -52f); lineTo(half - 22, 52f); lineTo(-half - 22, 52f); close() }
            c.save()
            c.translate(540f, 1650f)
            val z = mix(3.4f, 1f, hit * hit)
            c.scale(z, z)
            fresh().apply { color = argb(hit * .6f, 0x000000) }
            c.save(); c.translate(3f, 9f); c.drawPath(plate, p); c.restore()
            fresh().apply { alpha = (hit * 255).toInt(); shader = LinearGradient(-half, -52f, half, 52f, SpinReel.GOLD, SpinReel.STOPS, Shader.TileMode.CLAMP) }
            c.drawPath(plate, p)
            fresh().apply { style = Paint.Style.STROKE; strokeWidth = 2.5f; color = argb(hit * .8f, 0xFFF8DC) }
            c.drawPath(plate, p)
            val pass = seg(t, SLAM + .5f, SLAM + 1.1f)
            if (pass > 0 && pass < 1) {
                c.save()
                c.clipPath(plate)
                val x = mix(-half - 145, half + 145, pass)
                fresh().shader = LinearGradient(x - 60, 0f, x + 60, 20f, intArrayOf(0x00FFFFFF, 0xD9FFFFFF.toInt(), 0x00FFFFFF), null, Shader.TileMode.CLAMP)
                c.drawRect(-half - 60, -60f, half + 60, 60f, p)
                c.restore()
            }
            c.drawText(word, 2f, 35f, q)
            c.restore()
            val flash = seg(t, SLAM, SLAM + .45f)
            if (flash > 0 && flash < 1) glow(c, 540f, 1650f, 480f, 0xFFD782, .75f * (1 - flash), screen)
        }
    }
}
