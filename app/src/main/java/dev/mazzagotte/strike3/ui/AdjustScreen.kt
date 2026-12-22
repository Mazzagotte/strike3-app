package dev.mazzagotte.strike3.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Rotate90DegreesCcw
import androidx.compose.material.icons.filled.Rotate90DegreesCw
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.mazzagotte.strike3.Strike3App
import dev.mazzagotte.strike3.data.Card
import dev.mazzagotte.strike3.render.Adjust
import dev.mazzagotte.strike3.render.EditParams
import dev.mazzagotte.strike3.render.PhotoFix
import dev.mazzagotte.strike3.render.PhotoTools
import dev.mazzagotte.strike3.render.SourceStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** Words that should be printed on this card, to tell which way is up. */
internal fun Card.printedWords() = listOf(player, team, setName)

/**
 * Saves how a card's photo is shown. The front's old quarter turn (kept with the post settings) moves into the
 * adjustment, so there's one place that says which way it goes.
 */
internal suspend fun saveAdjustment(app: Strike3App, card: Card, back: Boolean, a: Adjust) {
    val path = (if (back) card.backPath else card.sourcePath) ?: return
    withContext(Dispatchers.IO) { SourceStore.saveAdjust(path, a) }
    if (!back && card.editParams != null) {
        val p = EditParams.fromJson(card.editParams)
        if (p.rotation != 0) app.repo.update(card.copy(editParams = p.copy(rotation = 0).toJson()))
    }
}

/** How the photo is shown now, with the front's old quarter turn included. */
internal fun currentAdjust(card: Card, back: Boolean): Adjust {
    val turn = if (back) 0 else EditParams.fromJson(card.editParams).rotation
    val saved = SourceStore.adjustOf(if (back) card.backPath else card.sourcePath)
    return (saved ?: Adjust(base = turn)).turned(turn / 90)
}

private const val PAD = .07f
private enum class Grab { TL, TR, BL, BR, L, T, R, B, ALL }

/** Turn, level and crop one photo. The photo itself is kept as it was, so Reset always works. */
@Composable
fun AdjustScreen(id: Long, back: Boolean, onDone: () -> Unit) {
    val app = LocalContext.current.applicationContext as Strike3App
    val scope = rememberCoroutineScope()
    var card by remember { mutableStateOf<Card?>(null) }
    var raw by remember { mutableStateOf<Bitmap?>(null) }
    var fix by remember { mutableStateOf(Adjust()) }
    var busy by remember { mutableStateOf(true) }
    var problem by remember { mutableStateOf<String?>(null) }
    var leveling by remember { mutableStateOf(false) }

    LaunchedEffect(id, back) {
        val c = app.repo.get(id)
        val b = withContext(Dispatchers.IO) { SourceStore.loadRawScaled(if (back) c?.backPath else c?.sourcePath, 1400) }
        if (c == null || b == null) problem = "This card's photo isn't in the app."
        else { fix = currentAdjust(c, back); card = c; raw = b }
        busy = false
    }
    val turned = remember(raw, fix.turn) { raw?.let { PhotoTools.rotate(it, fix.turn) } }
    val image = remember(turned) { turned?.asImageBitmap() }
    val fill = remember(turned) { turned?.let { Color(PhotoFix.surround(it)) } ?: Color.Black }

    MetalScaffold(
        topBar = {
            MetalTopBar(
                title = { Text(if (back) "Adjust back" else "Adjust front") },
                navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = { TextButton(onClick = { fix = Adjust(turn = fix.base, base = fix.base) }, enabled = !busy && raw != null) { Text("Reset") } },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val img = image
                if (img != null) {
                    val now by rememberUpdatedState(fix)
                    // Photo fractions to screen spots: the whole photo plus a rim, as big as fits
                    fun place(w: Float, h: Float): Rect {
                        val k = min(w / (img.width * (1 + 2 * PAD)), h / (img.height * (1 + 2 * PAD)))
                        return Rect(Offset((w - img.width * k) / 2, (h - img.height * k) / 2), Size(img.width * k, img.height * k))
                    }
                    Canvas(
                        Modifier.fillMaxSize().pointerInput(img) {
                            var grab = Grab.ALL
                            detectDragGestures(
                                onDragStart = { at ->
                                    val p = place(size.width.toFloat(), size.height.toFloat())
                                    val l = p.left + now.l * p.width; val r = p.left + now.r * p.width
                                    val t = p.top + now.t * p.height; val b = p.top + now.b * p.height
                                    val near = 34.dp.toPx()
                                    val nl = abs(at.x - l) < near; val nr = abs(at.x - r) < near
                                    val nt = abs(at.y - t) < near; val nb = abs(at.y - b) < near
                                    grab = when {
                                        nl && nt -> Grab.TL
                                        nr && nt -> Grab.TR
                                        nl && nb -> Grab.BL
                                        nr && nb -> Grab.BR
                                        nl -> Grab.L
                                        nr -> Grab.R
                                        nt -> Grab.T
                                        nb -> Grab.B
                                        else -> Grab.ALL
                                    }
                                },
                            ) { change, d ->
                                change.consume()
                                val p = place(size.width.toFloat(), size.height.toFloat())
                                val dx = d.x / p.width; val dy = d.y / p.height
                                val f = now
                                val least = .15f
                                fun left(v: Float) = v.coerceIn(-PAD, f.r - least)
                                fun right(v: Float) = v.coerceIn(f.l + least, 1 + PAD)
                                fun top(v: Float) = v.coerceIn(-PAD, f.b - least)
                                fun bottom(v: Float) = v.coerceIn(f.t + least, 1 + PAD)
                                fix = when (grab) {
                                    Grab.TL -> f.copy(l = left(f.l + dx), t = top(f.t + dy))
                                    Grab.TR -> f.copy(r = right(f.r + dx), t = top(f.t + dy))
                                    Grab.BL -> f.copy(l = left(f.l + dx), b = bottom(f.b + dy))
                                    Grab.BR -> f.copy(r = right(f.r + dx), b = bottom(f.b + dy))
                                    Grab.L -> f.copy(l = left(f.l + dx))
                                    Grab.R -> f.copy(r = right(f.r + dx))
                                    Grab.T -> f.copy(t = top(f.t + dy))
                                    Grab.B -> f.copy(b = bottom(f.b + dy))
                                    Grab.ALL -> {
                                        val mx = if (dx < 0) maxOf(dx, min(0f, -PAD - f.l)) else minOf(dx, maxOf(0f, 1 + PAD - f.r))
                                        val my = if (dy < 0) maxOf(dy, min(0f, -PAD - f.t)) else minOf(dy, maxOf(0f, 1 + PAD - f.b))
                                        f.copy(l = f.l + mx, r = f.r + mx, t = f.t + my, b = f.b + my)
                                    }
                                }
                            }
                        },
                    ) {
                        val p = place(size.width, size.height)
                        val stage = Rect(p.left - PAD * p.width, p.top - PAD * p.height, p.right + PAD * p.width, p.bottom + PAD * p.height)
                        clipRect(stage.left, stage.top, stage.right, stage.bottom) {
                            drawRect(fill, stage.topLeft, stage.size)
                            rotate(fix.angle, p.center) {
                                drawImage(
                                    img, dstOffset = IntOffset(p.left.roundToInt(), p.top.roundToInt()),
                                    dstSize = IntSize(p.width.roundToInt(), p.height.roundToInt()), filterQuality = FilterQuality.Medium,
                                )
                            }
                        }
                        val c = Rect(p.left + fix.l * p.width, p.top + fix.t * p.height, p.left + fix.r * p.width, p.top + fix.b * p.height)
                        val dim = Color(0xB3000000)
                        drawRect(dim, stage.topLeft, Size(stage.width, (c.top - stage.top).coerceAtLeast(0f)))
                        drawRect(dim, Offset(stage.left, c.bottom), Size(stage.width, (stage.bottom - c.bottom).coerceAtLeast(0f)))
                        drawRect(dim, Offset(stage.left, c.top), Size((c.left - stage.left).coerceAtLeast(0f), c.height))
                        drawRect(dim, Offset(c.right, c.top), Size((stage.right - c.right).coerceAtLeast(0f), c.height))
                        // Lines to level against
                        val n = if (leveling) 8 else 3
                        val line = Color.White.copy(alpha = if (leveling) .45f else .2f)
                        for (i in 1 until n) {
                            drawLine(line, Offset(c.left + c.width * i / n, c.top), Offset(c.left + c.width * i / n, c.bottom), 1.dp.toPx())
                            drawLine(line, Offset(c.left, c.top + c.height * i / n), Offset(c.right, c.top + c.height * i / n), 1.dp.toPx())
                        }
                        drawRect(Gold, c.topLeft, c.size, style = Stroke(2.dp.toPx()))
                        val len = 22.dp.toPx(); val w = 5.dp.toPx()
                        for ((x, sx) in listOf(c.left to 1f, c.right to -1f)) for ((y, sy) in listOf(c.top to 1f, c.bottom to -1f)) {
                            drawLine(Gold, Offset(x - sx * w / 2, y), Offset(x + sx * len, y), w)
                            drawLine(Gold, Offset(x, y - sy * w / 2), Offset(x, y + sy * len), w)
                        }
                    }
                }
                if (busy) CircularProgressIndicator()
                problem?.let { Text(it, textAlign = TextAlign.Center, modifier = Modifier.padding(24.dp)) }
            }
            Text(
                "Drag the corners to crop. Slide to level.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            val ready = raw != null && !busy
            Row(verticalAlignment = Alignment.CenterVertically) {
                Slider(
                    value = fix.angle, valueRange = -15f..15f, enabled = ready, modifier = Modifier.weight(1f),
                    onValueChange = { leveling = true; fix = fix.copy(angle = if (abs(it) < .25f) 0f else (it * 10).roundToInt() / 10f) },
                    onValueChangeFinished = { leveling = false },
                )
                Text("%.1f°".format(fix.angle), textAlign = TextAlign.End, modifier = Modifier.padding(start = 12.dp))
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(onClick = { fix = fix.turned(3) }, enabled = ready) { Icon(Icons.Filled.Rotate90DegreesCcw, "Turn left") }
                IconButton(onClick = { fix = fix.turned(1) }, enabled = ready) { Icon(Icons.Filled.Rotate90DegreesCw, "Turn right") }
                SteelButton(
                    onClick = {
                        val b = raw ?: return@SteelButton
                        busy = true
                        scope.launch {
                            try {
                                fix = PhotoFix.find(b, card?.printedWords().orEmpty()).copy(base = fix.base)
                            } finally {
                                busy = false
                            }
                        }
                    },
                    enabled = ready, modifier = Modifier.weight(1f),
                ) { Text("Auto") }
            }
            MetalButton(
                onClick = {
                    val c = card ?: return@MetalButton
                    busy = true
                    scope.launch {
                        saveAdjustment(app, c, back, fix)
                        onDone()
                    }
                },
                enabled = ready, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            ) { Text("Save") }
        }
    }
}
