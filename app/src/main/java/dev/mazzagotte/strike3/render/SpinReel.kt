package dev.mazzagotte.strike3.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.res.ResourcesCompat
import dev.mazzagotte.strike3.R
import dev.mazzagotte.strike3.data.Card
import dev.mazzagotte.strike3.ui.BarsScene
import dev.mazzagotte.strike3.ui.Moves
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
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * A vertical video (1080×1920) for a card: the III bars land, the gold frame draws, then the card
 * spins to show the front, and again to show the back. No sound, so music can be added in Instagram.
 */
object SpinReel {
    internal const val W = 1080
    internal const val H = 1920
    internal const val FPS = 30

    // The card in its own coordinates, centered on 0,0 (same as the opening)
    internal const val HALF_W = 345f
    internal const val HALF_H = 430f
    internal const val PAD = 8f
    private const val SCALE = 1.08f

    private const val WORDS = 2.85f
    private const val SPIN = 4.1f
    internal const val TURN = 1.7f
    private const val HOLD = 2.3f

    internal val scene = BarsScene(
        Moves(floatArrayOf(.6f, 1.2f, 2.2f), fly = .16f, frameFrom = 2.5f, frameTo = 3.2f, shine = 3.3f, gather = 1.45f),
    )

    /** Makes the video, saves it to Movies/Strike III and returns it. */
    suspend fun make(context: Context, card: Card, progress: (Float) -> Unit): Uri {
        val file = File(context.cacheDir, "spin-reel.mp4")
        try {
            withContext(Dispatchers.Default) {
                val photos = photos(context, card)
                if (photos.isEmpty()) error("Couldn't open this card's photo.")
                val painter = Painter(context, photos)
                val seconds = SPIN + photos.size * (TURN + HOLD)
                val frames = (seconds * FPS).roundToInt()
                encode(file, frames) { i, canvas ->
                    ensureActive()
                    painter.draw(canvas, i / FPS.toFloat(), seconds)
                    if (i % 6 == 0) withContext(Dispatchers.Main) { progress(i / frames.toFloat()) }
                }
            }
            return withContext(Dispatchers.IO) { Media.saveVideo(context, file, "strike3-reel-" + Media.stamp()) }
        } finally {
            file.delete()
        }
    }

    internal fun photos(context: Context, card: Card): List<Bitmap> {
        val turn = EditParams.fromJson(card.editParams).rotation
        val front = SourceStore.loadScaled(card.sourcePath, 1400)?.let { PhotoTools.rotate(it, turn) }
            ?: card.postUri?.let { Media.thumbnail(context, Uri.parse(it), 1400) }?.copy(Bitmap.Config.ARGB_8888, false)
        return listOfNotNull(front, SourceStore.loadScaled(card.backPath, 1400))
    }

    /** The card's faces (the bars, then its photos) and how it looks part way through a spin. */
    internal class CardSpin(photos: List<Bitmap>) {
        private val faces: List<Bitmap> = listOf(face { bars() }) + photos.map { p -> face { photo(p) } }
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val matrix = Matrix()

        // ---- Card faces, drawn once ----

        private fun face(content: DrawScope.() -> Unit): Bitmap {
            val w = ((HALF_W + PAD) * 2 * SCALE).roundToInt()
            val h = ((HALF_H + PAD) * 2 * SCALE).roundToInt()
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            c.translate(w / 2f, h / 2f)
            c.scale(SCALE, SCALE)
            c.clipPath(Path().apply { addRoundRect(RectF(-HALF_W - 6, -HALF_H - 6, HALF_W + 6, HALF_H + 6), 46f, 46f, Path.Direction.CW) })
            c.drawColor(0xFF15181C.toInt())
            CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(c), Size(HALF_W * 2, HALF_H * 2)) { content() }
            return b
        }

        private fun DrawScope.bars() = with(scene) {
            cardFrame(50f)
            for (i in 0..2) bar(i, 50f)
        }

        /** The whole photo, never cropped or stretched, inside the gold frame. */
        private fun DrawScope.photo(p: Bitmap) = drawIntoCanvas {
            val c = it.nativeCanvas
            val s = min((HALF_W * 2 - 40) / p.width, (HALF_H * 2 - 40) / p.height)
            val r = RectF(-p.width * s / 2, -p.height * s / 2, p.width * s / 2, p.height * s / 2)
            c.drawColor(0xFF0C0D10.toInt())
            c.save()
            c.clipPath(Path().apply { addRoundRect(r, 18f, 18f, Path.Direction.CW) })
            c.drawBitmap(p, null, r, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            c.restore()
            c.drawRoundRect(
                RectF(-HALF_W, -HALF_H, HALF_W, HALF_H), 40f, 40f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 12f
                    shader = LinearGradient(-HALF_W, -HALF_H, HALF_W, HALF_H, GOLD, STOPS, Shader.TileMode.CLAMP)
                },
            )
        }

        // ---- The spin ----

        /** Spins that can be made: 0 goes from the bars to the front, 1 from the front to the back. */
        val last get() = faces.size - 2

        /** How far around the card is, [a] seconds into a spin. */
        fun angle(a: Float): Float {
            // A small wind-up, one and a half fast turns, then a wobble as it settles
            val wind = -.2f * sin(PI.toFloat() / 2 * seg(a, 0f, .22f)) * (1f - seg(a, .22f, .4f))
            val turn = 1f - (1f - seg(a, .22f, 1.45f)).pow(3.4f)
            val late = a - 1.15f
            val wobble = if (late > 0f) .17f * sin(late * 6f) * exp(-late * 2f) * seg(late, 0f, .25f) else 0f
            return wind + 3f * PI.toFloat() * turn + wobble
        }

        /** Draws spin [n] at [angle], centered on 0,0. */
        fun draw(c: Canvas, n: Int, angle: Float) {
            val half = (angle / PI.toFloat()).roundToInt()
            val ph = angle - half * PI.toFloat()
            val face = faces[if (half % 2 != 0) n + 1 else n]

            fun at(x: Float, y: Float, z: Float = 0f): FloatArray {
                val depth = x * sin(ph) - z * cos(ph)
                val s = 2300f / (2300f + depth)
                return floatArrayOf((x * cos(ph) + z * sin(ph)) * s, y * s)
            }

            // The slab's edge
            val side = if (ph > 0f) -HALF_W else HALF_W
            val e = listOf(at(side, -HALF_H + 30), at(side, HALF_H - 30), at(side, HALF_H - 30, -16f), at(side, -HALF_H + 30, -16f))
            paint.reset(); paint.isAntiAlias = true
            paint.color = 0xFFA87D1C.toInt()
            c.drawPath(Path().apply { moveTo(e[0][0], e[0][1]); e.drop(1).forEach { lineTo(it[0], it[1]) }; close() }, paint)

            val w = HALF_W + PAD
            val h = HALF_H + PAD
            val corners = at(-w, -h) + at(w, -h) + at(w, h) + at(-w, h)
            val fw = face.width.toFloat()
            val fh = face.height.toFloat()
            if (abs(cos(ph)) < .02f || !matrix.setPolyToPoly(floatArrayOf(0f, 0f, fw, 0f, fw, fh, 0f, fh), 0, corners, 0, 4)) return
            // Shade and light go only where the card is
            val layer = c.saveLayer(-W.toFloat(), -H.toFloat(), W.toFloat(), H.toFloat(), null)
            paint.reset(); paint.isAntiAlias = true; paint.isFilterBitmap = true
            c.drawBitmap(face, matrix, paint)
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            paint.color = ((.6f * abs(sin(ph)).pow(1.5f) * 255).toInt() shl 24)
            c.drawRect(-520f, -600f, 520f, 600f, paint)
            val light = (.5f * seg(abs(ph), .03f, .3f) * 255).toInt()
            if (light > 0) {
                val mid = -ph * 950f
                paint.color = 0xFF000000.toInt()
                paint.shader = LinearGradient(
                    mid - 150f, 0f, mid + 150f, 90f,
                    intArrayOf(0x00FFFAE6, (light shl 24) or 0xFFFAE6, 0x00FFFAE6), null, Shader.TileMode.CLAMP,
                )
                c.drawRect(-520f, -600f, 520f, 600f, paint)
            }
            c.restoreToCount(layer)
        }
    }

    private class Painter(context: Context, photos: List<Bitmap>) {
        private val scope = CanvasDrawScope()
        private val density = Density(1f)
        private val bebas = ResourcesCompat.getFont(context, R.font.bebas_neue)
        private val cards = CardSpin(photos)

        fun draw(canvas: Canvas, t: Float, end: Float) {
            scope.draw(density, LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(canvas), Size(W.toFloat(), H.toFloat())) {
                with(scene) {
                    scene(t, SCALE, Offset(W / 2f, 812f), hideCard = t >= SPIN) {
                        if (t >= SPIN) {
                            glow(Offset(82f, 0f), 620f, androidx.compose.ui.graphics.Color(0xFFFFBE46), .1f)
                            val n = ((t - SPIN) / (TURN + HOLD)).toInt().coerceAtMost(cards.last)
                            drawIntoCanvas { cards.draw(it.nativeCanvas, n, cards.angle(t - SPIN - n * (TURN + HOLD))) }
                        }
                        drawIntoCanvas { words(it.nativeCanvas, t) }
                    }
                }
            }
            val dark = maxOf(1f - seg(t, 0f, .2f), seg(t, end - .35f, end))
            if (dark > 0f) canvas.drawColor(((dark * 255).toInt() shl 24) or 0x0A0B0D)
        }

        // ---- STRIKE III CARDS ----

        /** The name leans like the bars, and its III is three bars. Cast metal: shadow, lit edge, face, one shine. */
        private fun words(c: Canvas, t: Float) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = bebas; textSize = 176f }
            val base = 618f
            val high = 123f
            val slope = .219f
            val name = "STRIKE "
            val nameW = p.measureText(name)
            val barW = 27f
            val gap = 13f
            val total = nameW + barW * 3 + gap * 2
            val x = -total / 2 - slope * high / 2
            val pass = seg(t, WORDS + 1.3f, WORDS + 2.1f)

            fun lean(y: Float) {
                c.translate(slope * y, 0f)
                c.skew(-slope, 0f)
            }
            fun metal(dy: Float, stops: IntArray, put: (Float, Float) -> Unit) {
                p.shader = null
                p.color = 0x8C000000.toInt()
                put(3f, dy + 6f)
                p.color = 0xFFFFFFFF.toInt()
                put(0f, dy)
                p.shader = LinearGradient(0f, base - high + dy, 0f, base + dy, stops, STOPS, Shader.TileMode.CLAMP)
                put(1.5f, dy + 2f)
                if (pass > 0f && pass < 1f) {
                    val at = x - 130f + (total + 260f) * pass
                    p.shader = LinearGradient(at - 90f, 0f, at + 90f, 0f, intArrayOf(0x00FFFFFF, 0xE6FFFFFF.toInt(), 0x00FFFFFF), null, Shader.TileMode.CLAMP)
                    put(1.5f, dy + 2f)
                }
                p.shader = null
            }

            val up = easeOut(seg(t, WORDS, WORDS + .5f))
            if (up > 0f) {
                c.save()
                c.clipRect(-540f, base - 150f, 540f, base + 14f)
                lean(base)
                metal(170f * (1 - up), SILVER) { dx, dy -> c.drawText(name, x + dx, base + dy, p) }
                for (i in 0..2) {
                    val q = easeOut(seg(t, WORDS + .2f + i * .12f, WORDS + .6f + i * .12f))
                    val bx = x + nameW + i * (barW + gap)
                    metal(170f * (1 - q), if (i == 2) GOLD else SILVER) { dx, dy -> c.drawRect(bx + dx, base - high + dy, bx + dx + barW, base + dy, p) }
                }
                c.restore()
            }
            val k = easeOut(seg(t, WORDS + .7f, WORDS + 1.25f))
            if (k > 0f) {
                val y = base + 92f
                p.textSize = 66f
                p.color = 0xFFFFFFFF.toInt()
                p.alpha = (k * 255).toInt()
                p.shader = LinearGradient(0f, y - 46f, 0f, y, GOLD, STOPS, Shader.TileMode.CLAMP)
                val space = 40f + 16f * (1 - k)
                val widths = "CARDS".map { p.measureText(it.toString()) }
                var cx = -(widths.sum() + space * 4) / 2 - 5f
                c.save()
                lean(y)
                "CARDS".forEachIndexed { i, ch -> c.drawText(ch.toString(), cx, y, p); cx += widths[i] + space }
                c.restore()
            }
        }
    }

    internal val GOLD = intArrayOf(0xFFF6D77A.toInt(), 0xFFD4A531.toInt(), 0xFFE9C25A.toInt(), 0xFF9C7416.toInt())
    internal val SILVER = intArrayOf(0xFFF4F6F8.toInt(), 0xFFB9BEC6.toInt(), 0xFFDDE1E6.toInt(), 0xFF8E949C.toInt())
    internal val STOPS = floatArrayOf(0f, .45f, .56f, 1f)

    // ---- Video file ----

    internal suspend fun encode(file: File, frames: Int, draw: suspend (Int, Canvas) -> Unit) {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, W, H).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 14_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        val muxer = MediaMuxer(file.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val info = MediaCodec.BufferInfo()
        var track = -1
        var written = 0
        var finished = false

        /** Moves finished frames into the file. They come out in order, so each gets its time by count. */
        fun drain(waitUs: Long) {
            while (!finished) {
                val i = codec.dequeueOutputBuffer(info, waitUs)
                when {
                    i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        track = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                    }
                    i >= 0 -> {
                        val config = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                        if (!config && info.size > 0 && track >= 0) {
                            info.presentationTimeUs = written * 1_000_000L / FPS
                            muxer.writeSampleData(track, codec.getOutputBuffer(i)!!, info)
                            written++
                        }
                        codec.releaseOutputBuffer(i, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) finished = true
                    }
                    else -> return
                }
            }
        }

        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val surface = codec.createInputSurface()
            codec.start()
            try {
                for (i in 0 until frames) {
                    val canvas = surface.lockHardwareCanvas()
                    try {
                        draw(i, canvas)
                    } finally {
                        surface.unlockCanvasAndPost(canvas)
                    }
                    drain(0)
                    // Don't get far ahead of the encoder, or it may drop frames
                    var tries = 0
                    while (i + 1 - written > 5 && tries++ < 20) drain(20_000)
                }
                codec.signalEndOfInputStream()
                var tries = 0
                while (!finished && tries++ < 200) drain(50_000)
            } finally {
                surface.release()
            }
            if (track < 0 || written == 0) error("This phone couldn't make the video.")
            muxer.stop()
        } finally {
            runCatching { codec.stop() }
            codec.release()
            runCatching { muxer.release() }
        }
    }
}
