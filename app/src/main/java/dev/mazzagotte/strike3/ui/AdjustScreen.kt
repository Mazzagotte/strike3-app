package dev.mazzagotte.strike3.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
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

/** Drag the holder's corners into place; the app squares up what's inside them. The photo itself is kept as it was, so Reset always works. */
@Composable
fun AdjustScreen(id: Long, back: Boolean, onDone: () -> Unit) {
    val app = LocalContext.current.applicationContext as Strike3App
    val scope = rememberCoroutineScope()
    var card by remember { mutableStateOf<Card?>(null) }
    var raw by remember { mutableStateOf<Bitmap?>(null) }
    var fix by remember { mutableStateOf(Adjust()) }
    var busy by remember { mutableStateOf(true) }
    var problem by remember { mutableStateOf<String?>(null) }
    var held by remember { mutableStateOf<List<Int>>(emptyList()) }
    var showResult by remember { mutableStateOf(false) }

    LaunchedEffect(id, back) {
        val c = app.repo.get(id)
        val b = withContext(Dispatchers.IO) { SourceStore.loadRawScaled(if (back) c?.backPath else c?.sourcePath, 1400) }
        if (c == null || b == null) problem = "This card's photo isn't in the app."
        else {
            val a = currentAdjust(c, back)
            val side = a.turn % 180 != 0
            fix = a.plain(if (side) b.height else b.width, if (side) b.width else b.height)
            card = c; raw = b
        }
        busy = false
    }
    val turned = remember(raw, fix.turn) { raw?.let { PhotoTools.rotate(it, fix.turn) } }
    val image = remember(turned) { turned?.asImageBitmap() }
    val result by produceState<Bitmap?>(null, raw, fix, showResult) {
        value = if (showResult) raw?.let { r -> withContext(Dispatchers.Default) { PhotoFix.apply(r, fix) } } else null
    }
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
                val done = result
                if (showResult && done != null) {
                    Image(done.asImageBitmap(), "Squared up", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(12.dp))
                } else if (img != null && !showResult) {
                    // Photo fractions to screen spots: the whole photo plus a rim, as big as fits
                    fun place(w: Float, h: Float): Rect {
                        val k = min(w / (img.width * (1 + 2 * PAD)), h / (img.height * (1 + 2 * PAD)))
                        return Rect(Offset((w - img.width * k) / 2, (h - img.height * k) / 2), Size(img.width * k, img.height * k))
                    }
                    fun corner(p: Rect, i: Int) = Offset(p.left + fix.q[2 * i] * p.width, p.top + fix.q[2 * i + 1] * p.height)
                    Canvas(
                        Modifier.fillMaxSize().pointerInput(img) {
                            detectDragGestures(
                                onDragStart = { at ->
                                    val p = place(size.width.toFloat(), size.height.toFloat())
                                    val c = List(4) { corner(p, it) }
                                    val near = (0..3).minBy { (c[it] - at).getDistance() }
                                    // A corner; else the middle of a side moves both its corners; else the whole outline
                                    val edge = (0..3).minBy { ((c[it] + c[(it + 1) % 4]) / 2f - at).getDistance() }
                                    val mid = (c[edge] + c[(edge + 1) % 4]) / 2f
                                    held = when {
                                        (c[near] - at).getDistance() < 48.dp.toPx() -> listOf(near)
                                        (mid - at).getDistance() < 48.dp.toPx() -> listOf(edge, (edge + 1) % 4)
                                        else -> listOf(0, 1, 2, 3)
                                    }
                                },
                                onDragEnd = { held = emptyList() },
                                onDragCancel = { held = emptyList() },
                            ) { change, d ->
                                change.consume()
                                val p = place(size.width.toFloat(), size.height.toFloat())
                                val dx = d.x / p.width; val dy = d.y / p.height
                                val q = fix.q.toMutableList()
                                for (i in held) {
                                    q[2 * i] = (q[2 * i] + dx).coerceIn(-PAD, 1 + PAD)
                                    q[2 * i + 1] = (q[2 * i + 1] + dy).coerceIn(-PAD, 1 + PAD)
                                }
                                // Corners can't cross over
                                val gap = .15f
                                val ok = min(q[2], q[4]) - maxOf(q[0], q[6]) > gap && min(q[5], q[7]) - maxOf(q[1], q[3]) > gap
                                if (ok) fix = fix.copy(q = q)
                            }
                        },
                    ) {
                        val p = place(size.width, size.height)
                        val stage = Rect(p.left - PAD * p.width, p.top - PAD * p.height, p.right + PAD * p.width, p.bottom + PAD * p.height)
                        fun photo(at: Rect) = drawImage(
                            img, dstOffset = IntOffset(at.left.roundToInt(), at.top.roundToInt()),
                            dstSize = IntSize(at.width.roundToInt(), at.height.roundToInt()), filterQuality = FilterQuality.Medium,
                        )
                        drawRect(fill, stage.topLeft, stage.size)
                        photo(p)
                        val c = List(4) { corner(p, it) }
                        val outline = Path().apply { moveTo(c[0].x, c[0].y); for (i in 1..3) lineTo(c[i].x, c[i].y); close() }
                        clipPath(outline, ClipOp.Difference) { drawRect(Color(0x99000000), stage.topLeft, stage.size) }
                        drawPath(outline, Gold, style = Stroke(2.dp.toPx()))
                        for (i in 0..3) {
                            drawCircle(Color(0x66000000), 12.dp.toPx(), c[i])
                            drawCircle(Gold, 12.dp.toPx(), c[i], style = Stroke(3.dp.toPx()))
                        }
                        // A magnifier for the corner under your finger, on the other side of the photo
                        if (held.size == 1) {
                            val i = held[0]
                            val r = 62.dp.toPx(); val zoom = 3.5f
                            val at = Offset(if (i == 0 || i == 3) size.width - r - 4.dp.toPx() else r + 4.dp.toPx(), if (i < 2) size.height - r - 4.dp.toPx() else r + 4.dp.toPx())
                            fun big(o: Offset) = at + (o - c[i]) * zoom
                            val round = Path().apply { addOval(Rect(at, r)) }
                            clipPath(round) {
                                drawRect(fill, at - Offset(r, r), Size(2 * r, 2 * r))
                                photo(Rect(big(p.topLeft), big(p.bottomRight)))
                                drawLine(Gold, at, big(c[(i + 1) % 4]), 1.5.dp.toPx())
                                drawLine(Gold, at, big(c[(i + 3) % 4]), 1.5.dp.toPx())
                            }
                            drawCircle(Gold, r, at, style = Stroke(2.dp.toPx()))
                        }
                    }
                }
                if (busy) CircularProgressIndicator()
                problem?.let { Text(it, textAlign = TextAlign.Center, modifier = Modifier.padding(24.dp)) }
            }
            val ready = raw != null && !busy
            SlantTabs(listOf(false, true), showResult, { if (it) "Result" else "Corners" }, Modifier.fillMaxWidth()) { showResult = it }
            Text(
                if (showResult) "This is how the card will look." else "Drag each corner to the corner of the holder.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(onClick = { fix = fix.turned(3) }, enabled = ready) { Icon(Icons.Filled.Rotate90DegreesCcw, "Turn left") }
                IconButton(onClick = { fix = fix.turned(1) }, enabled = ready) { Icon(Icons.Filled.Rotate90DegreesCw, "Turn right") }
                SteelButton(
                    onClick = {
                        val b = raw ?: return@SteelButton
                        busy = true
                        scope.launch {
                            try {
                                fix = PhotoFix.find(b, card?.printedWords().orEmpty()).adjust.copy(base = fix.base)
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
