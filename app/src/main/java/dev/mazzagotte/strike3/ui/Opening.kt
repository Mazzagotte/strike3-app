package dev.mazzagotte.strike3.ui

import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/*
 * The app opening: three strikes land as the III bars (silver, silver, gold), the gold card frame
 * draws around them, then it flies through the bars into the app. About 2.3 seconds.
 * Plays once per fresh start of the app, not when switching back to it. Tap to skip.
 */

private var played = false

@Composable
fun WithOpening(fresh: Boolean, content: @Composable () -> Unit) {
    val context = LocalContext.current
    var show by remember {
        // Honors the phone's "Remove animations" setting
        val scale = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        mutableStateOf(fresh && !played && scale > 0f)
    }
    Box(Modifier.fillMaxSize()) {
        content()
        if (show) Opening { show = false }
    }
}

/** When things happen, in seconds. */
internal class Moves(
    /** When each strike lands. */
    val hit: FloatArray,
    /** How long a strike takes to fly in. */
    val fly: Float,
    val frameFrom: Float,
    val frameTo: Float,
    val shine: Float,
    /** Gold light gathers from here until the third strike (only in the long version). */
    val gather: Float? = null,
)

private const val ZOOM = 1.85f
private const val DONE = 2.3f
private val opening = BarsScene(Moves(floatArrayOf(.30f, .58f, .95f), fly = .11f, frameFrom = 1.05f, frameTo = 1.5f, shine = 1.3f))

@Composable
private fun Opening(onDone: () -> Unit) {
    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        played = true
        // Let the screen underneath draw first; a slow frame pauses the clock instead of skipping ahead
        var last = 0L
        repeat(2) { withFrameNanos { last = it } }
        while (t < DONE) withFrameNanos { now ->
            t += min((now - last) / 1e9f, .034f)
            last = now
        }
        onDone()
    }
    Canvas(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = 1f - zoomIn(t) }
            .pointerInput(Unit) { detectTapGestures { onDone() } },
    ) {
        val k = min(size.width / 1000f, size.height / 1330f) * (1f + 5f * zoomIn(t))
        with(opening) { scene(t, k, Offset(size.width / 2, size.height / 2)) }
    }
}

internal fun seg(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
internal fun easeOut(x: Float) = 1f - (1f - x).pow(3)
internal fun easeInOut(x: Float) = if (x < .5f) 4f * x * x * x else 1f - (-2f * x + 2f).pow(3) / 2f
private fun zoomIn(t: Float) = seg(t, ZOOM, DONE).pow(3)
internal fun rnd(s: Float): Float {
    val x = sin(s * 127.1 + 311.7) * 43758.5453
    return (x - kotlin.math.floor(x)).toFloat()
}

// Same geometry as the icon, centered on 0,0
private const val BAR_W = 105f
private const val LEAN = 105f
private const val TOP = -240f
private const val BOTTOM = 240f
private val BAR_X = floatArrayOf(-240f, -105f, 30f) // left edge at the bottom
internal val CARD = Rect(-345f, -430f, 345f, 430f)

internal val SILVER_STOPS = arrayOf(
    0f to Color(0xFFF4F6F8), .45f to Color(0xFFB9BEC6), .55f to Color(0xFFDDE1E6), 1f to Color(0xFF8E949C),
)
internal val GOLD_STOPS = arrayOf(
    0f to Color(0xFFF6D77A), .42f to Color(0xFFD4A531), .58f to Color(0xFFE9C25A), 1f to Color(0xFF9C7416),
)
private val COOL = Color(0xFFBED7FF)
private val WARM = Color(0xFFFFBE46)

/** Point down the middle of a bar. p = 0 is its top, 1 its bottom; negative is above it, along the lean. */
private fun along(i: Int, p: Float) =
    Offset(BAR_X[i] + BAR_W / 2 + LEAN * (1 - p), TOP + (BOTTOM - TOP) * p)

private fun barPath(i: Int, p: Float) = Path().apply {
    val x = BAR_X[i]
    val y = TOP + (BOTTOM - TOP) * p
    val xb = x + LEAN * (1 - p)
    moveTo(x + LEAN, TOP)
    lineTo(x + LEAN + BAR_W, TOP)
    lineTo(xb + BAR_W, y)
    lineTo(xb, y)
    close()
}

/** Draws the bars landing and the card frame. The opening and the Spin Reel both use it. */
internal class BarsScene(private val m: Moves) {

    /** Where the flying light is: comes in from above the screen and stops at the bar's bottom. */
    private fun head(i: Int, t: Float) = -3f + 4f * seg(t, m.hit[i] - m.fly, m.hit[i])

    /**
         * The whole picture at [t] seconds: [k] is the scale and [center] where the card's middle goes.
         * [over] draws in the card's own coordinates, on top of the bars; [hideCard] leaves the card out (while it spins).
         */
        fun DrawScope.scene(t: Float, k: Float, center: Offset, hideCard: Boolean = false, over: DrawScope.() -> Unit = {}) {
        drawRect(
            Brush.radialGradient(
                listOf(Color(0xFF22262C), Ink),
                center = Offset(size.width / 2, size.height * .45f),
                radius = max(size.width, size.height) * .72f,
            ),
        )
        var sx = 0f
        var sy = 0f
        m.hit.forEachIndexed { i, h ->
            val a = t - h
            if (a > 0f && a < .6f) {
                val amp = (if (i == 2) 34f else 13f) * exp(-a * 8f)
                sx += amp * sin(a * 83f)
                sy += amp * cos(a * 71f)
            }
        }
        withTransform({
            translate(center.x, center.y)
            scale(k, k, Offset.Zero)
            translate(sx, sy)
        }) {
            strikeZone(t)
            if (!hideCard) cardFrame(t)
            ring(t)
            if (!hideCard) for (i in 0..2) bar(i, t)
            for (i in 0..2) {
                streak(i, t)
                sparks(i, t)
            }
            gathering(t)
            over()
        }
        val flash = 1f - seg(t, m.hit[2], m.hit[2] + .28f)
        if (t >= m.hit[2] && flash > 0f) drawRect(Color(0xFFFFF0CD).copy(alpha = .75f * flash * flash))
    }

    internal fun DrawScope.glow(at: Offset, r: Float, c: Color, a: Float) {
        if (a <= 0f) return
        val alpha = a.coerceAtMost(1f)
        drawCircle(
            Brush.radialGradient(
                0f to c.copy(alpha = alpha), .35f to c.copy(alpha = alpha * .35f), 1f to c.copy(alpha = 0f),
                center = at, radius = r,
            ),
            radius = r, center = at, blendMode = BlendMode.Plus,
        )
    }

    private fun DrawScope.strikeZone(t: Float) {
        val a = easeOut(seg(t, 0f, .25f)) * (1f - seg(t, m.hit[2], m.hit[2] + .12f))
        if (a <= 0f) return
        val c = Color(0xFFC8D2E1)
        drawRect(c.copy(alpha = .2f * a), Offset(-270f, -270f), Size(540f, 540f), style = Stroke(2f))
        for (d in floatArrayOf(-90f, 90f)) {
            drawLine(c.copy(alpha = .09f * a), Offset(d, -270f), Offset(d, 270f), 2f)
            drawLine(c.copy(alpha = .09f * a), Offset(-270f, d), Offset(270f, d), 2f)
        }
    }

    fun DrawScope.cardFrame(t: Float) {
        val p = easeInOut(seg(t, m.frameFrom, m.frameTo))
        if (p <= 0f) return
        val card = Path().apply { addRoundRect(RoundRect(CARD, CornerRadius(40f))) }
        drawPath(card, Color(0xFF111317).copy(alpha = .75f * p))
        val part = Path()
        PathMeasure().apply {
            setPath(card, false)
            getSegment(0f, length * p, part, true)
        }
        drawPath(
            part,
            Brush.linearGradient(*GOLD_STOPS, start = CARD.topLeft, end = CARD.bottomRight),
            style = Stroke(12f),
        )
        drawRoundRect(
            Color(0xFFE9C25A).copy(alpha = .35f * seg(t, m.frameTo - .2f, m.frameTo + .2f)),
            Offset(CARD.left + 30, CARD.top + 30), Size(CARD.width - 60, CARD.height - 60),
            CornerRadius(20f), Stroke(2f),
        )
    }

    private fun DrawScope.ring(t: Float) {
        val a = seg(t, m.hit[2], m.hit[2] + .75f)
        if (a <= 0f || a >= 1f) return
        drawCircle(
            Color(0xFFFFD682).copy(alpha = (1 - a) * (1 - a) * .8f),
            60f + easeOut(a) * 900f, along(2, .6f), style = Stroke(26f * (1 - a) + 1f),
        )
    }

    fun DrawScope.bar(i: Int, t: Float) {
        val p = head(i, t).coerceIn(0f, 1f)
        if (p <= 0f) return
        val gold = i == 2
        val heat = 1f - seg(t, m.hit[i], m.hit[i] + if (gold) .8f else .6f)
        glow(
            along(i, .5f), if (gold) 620f else 420f, if (gold) WARM else COOL,
            heat * (if (gold) .6f else .35f) + (if (gold) .1f else 0f),
        )
        val path = barPath(i, p)
        withTransform({ translate(5f, 16f) }) { drawPath(path, Color.Black.copy(alpha = .5f)) }
        val x = BAR_X[i]
        drawPath(
            path,
            Brush.linearGradient(
                *(if (gold) GOLD_STOPS else SILVER_STOPS),
                start = Offset(x, TOP), end = Offset(x + BAR_W + LEAN, BOTTOM),
            ),
        )
        clipPath(path) {
            // brushed metal
            for (n in 0 until 34) {
                val lx = x + rnd(n + i * 50f) * (BAR_W + 4)
                val c = if (rnd(n + 9f) > .5f) Color.White else Color.Black
                drawLine(c.copy(alpha = .09f), Offset(lx + LEAN, TOP), Offset(lx, BOTTOM), 1f)
            }
            val s = seg(t, m.shine + i * .1f, m.shine + .45f + i * .1f)
            if (s > 0f && s < 1f) {
                val y = TOP - 160 + (BOTTOM - TOP + 320) * s
                drawRect(
                    Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0f), .5f to Color.White.copy(alpha = .85f), 1f to Color.White.copy(alpha = 0f),
                        startY = y - 110, endY = y + 110,
                    ),
                    Offset(x, TOP), Size(BAR_W + LEAN, BOTTOM - TOP),
                )
            }
            if (heat > 0f) {
                val c = if (gold) Color(0xFFFFF6D6) else Color.White
                drawRect(c.copy(alpha = heat.pow(1.6f)), Offset(x - 5, TOP - 5), Size(BAR_W + LEAN + 10, BOTTOM - TOP + 10))
            }
        }
        // bevel: bright on the left and top, dark on the right and bottom
        val y = TOP + (BOTTOM - TOP) * p
        val xb = x + LEAN * (1 - p)
        val xt = x + LEAN
        drawPath(
            Path().apply {
                moveTo(xb + 1.5f, y); lineTo(xt + 1.5f, TOP + 1.5f); lineTo(xt + BAR_W, TOP + 1.5f)
            },
            Color.White.copy(alpha = .75f), style = Stroke(3f),
        )
        drawPath(
            Path().apply {
                moveTo(xt + BAR_W - 1.5f, TOP); lineTo(xb + BAR_W - 1.5f, y - 1.5f); lineTo(xb, y - 1.5f)
            },
            if (gold) Color(0x99503405) else Color(0x8C282E38), style = Stroke(3f),
        )
    }

    private fun DrawScope.streak(i: Int, t: Float) {
        if (t <= m.hit[i] - m.fly || t >= m.hit[i]) return
        val p = head(i, t)
        val tip = along(i, p)
        val tail = along(i, p - 1.5f)
        val c = if (i == 2) Color(0xFFFFC85A) else Color(0xFFE1EBFF)
        drawLine(
            Brush.linearGradient(listOf(c.copy(alpha = 0f), c.copy(alpha = .95f)), start = tail, end = tip),
            tail, tip, 88f, StrokeCap.Round, blendMode = BlendMode.Plus,
        )
        glow(tip, 260f, c, .7f)
    }

    private fun DrawScope.sparks(i: Int, t: Float) {
        val gold = i == 2
        val life = if (gold) 1.4f else .8f
        val a = t - m.hit[i]
        if (a < 0f || a > life) return
        val o = along(i, 1f)
        for (j in 0 until if (gold) 110 else 36) {
            val s = j + i * 500f + 1f
            val len = life * (.35f + .65f * rnd(s))
            if (a > len) continue
            val angle = -PI.toFloat() * rnd(s + .3f)
            val v = (if (gold) 1150f else 620f) * (.2f + .8f * rnd(s + .6f))
            fun at(u: Float): Offset {
                val f = v * (1f - exp(-2.6f * u)) / 2.6f
                return Offset(o.x + cos(angle) * f, o.y + sin(angle) * f + 450f * u * u)
            }
            val c = if (gold) Color(1f, .75f + .19f * rnd(s), .39f) else Color(0xFFD7E4FF)
            drawLine(
                c.copy(alpha = 1f - a / len), at(max(0f, a - .03f)), at(a),
                1.5f + 3f * rnd(s + .9f), StrokeCap.Round, blendMode = BlendMode.Plus,
            )
        }
    }

    private fun DrawScope.gathering(t: Float) {
        val from = m.gather ?: return
        val to = m.hit[2] - m.fly
        if (t <= from || t >= to) return
        val u = seg(t, from, to)
        val e = easeOut((u * 1.5f).coerceAtMost(1f))
        val at = along(2, -.62f)
        val pulse = 1f + .08f * sin(t * 22f) * u
        glow(at, (120f + 300f * e) * pulse, WARM, .55f * e)
        glow(at, (24f + 50f * u) * pulse, Color(0xFFFFF5D7), e)
        for (j in 0 until 26) {
            val c = (u * 2.2f + rnd(j + 70f)) % 1f
            val angle = rnd(j + 40f) * 2f * PI.toFloat()
            val r = (1f - c * c) * (170f + 130f * rnd(j.toFloat()))
            val q = r + 26f * c + 6f
            val dir = Offset(cos(angle), sin(angle))
            drawLine(
                Color(0xFFFFD47D).copy(alpha = (.8f * c * e * seg(r, 8f, 40f)).coerceIn(0f, 1f)),
                at + dir * q, at + dir * r, 1.5f + 2f * rnd(j + 5f), StrokeCap.Round, blendMode = BlendMode.Plus,
            )
        }
    }
}
