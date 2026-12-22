package dev.mazzagotte.strike3.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.mazzagotte.strike3.Strike3App
import dev.mazzagotte.strike3.data.Card
import dev.mazzagotte.strike3.render.Adjust
import dev.mazzagotte.strike3.render.PhotoFix
import dev.mazzagotte.strike3.render.SourceStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One photo the app would change. */
data class PhotoChange(val card: Card, val back: Boolean, val path: String, val before: Adjust, val after: Adjust, val sure: Boolean, val on: Boolean = sure) {
    val key get() = "${card.id}$back"
    val why: String
        get() = listOfNotNull(
            when ((after.turn - before.turn + 360) % 360) { 90 -> "turn right"; 180 -> "flip"; 270 -> "turn left"; else -> null },
            "square up",
        ).joinToString(", ").replaceFirstChar { it.uppercase() }
}

/** Checks the collection's photos. Keeps going (and keeps its list) while you look at other screens. */
class FixPhotosViewModel(private val app: Application) : AndroidViewModel(app) {
    val changes = mutableStateListOf<PhotoChange>()
    var done by mutableIntStateOf(0); private set
    var total by mutableIntStateOf(0); private set
    var running by mutableStateOf(false); private set
    var finished by mutableStateOf(false); private set
    var saving by mutableStateOf(false); private set
    var result by mutableStateOf<String?>(null)

    /** Show only the ones it wasn't sure about. */
    var unsureOnly by mutableStateOf(false)
    private var job: Job? = null

    /** Photos already squared up or adjusted are left alone; ones the first version only leveled get redone from the original. */
    fun start() {
        if (running || saving) return
        changes.clear(); done = 0; total = 0; finished = false; result = null; unsureOnly = false; running = true
        job = viewModelScope.launch {
            try {
                val cards = (app as Strike3App).repo.cards().first()
                val jobs = withContext(Dispatchers.IO) {
                    cards.flatMap { c -> listOfNotNull(c.sourcePath?.let { Triple(c, false, it) }, c.backPath?.let { Triple(c, true, it) }) }
                        .filter { SourceStore.adjustOf(it.third).let { a -> a == null || a.old } }
                }
                total = jobs.size
                for ((c, back, path) in jobs) {
                    try {
                        val raw = withContext(Dispatchers.IO) { SourceStore.loadRawScaled(path, 1400) }
                        if (raw != null) {
                            val before = currentAdjust(c, back)
                            val found = PhotoFix.find(raw, c.printedWords())
                            val after = found.adjust.copy(base = before.base)
                            if (PhotoFix.worthIt(after, before, raw)) changes += PhotoChange(c, back, path, before, after, found.sure)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // Skip a photo that won't open
                    }
                    done++
                }
                finished = true
            } finally {
                running = false
            }
        }
    }

    fun stop() {
        job?.cancel()
        finished = true
    }

    fun toggle(c: PhotoChange) {
        val i = changes.indexOfFirst { it.key == c.key }
        if (i >= 0) changes[i] = c.copy(on = !c.on)
    }

    fun setAll(on: Boolean) {
        for (i in changes.indices) if (!unsureOnly || !changes[i].sure) changes[i] = changes[i].copy(on = on)
    }

    /** Drops ones you've since adjusted by hand. */
    fun refresh() {
        viewModelScope.launch {
            val gone = withContext(Dispatchers.IO) { changes.toList().filter { SourceStore.adjustOf(it.path)?.old == false }.map { it.key }.toSet() }
            if (gone.isNotEmpty() && !saving) changes.removeAll { it.key in gone }
        }
    }

    fun apply() {
        val picked = changes.filter { it.on }
        if (picked.isEmpty() || saving) return
        saving = true
        viewModelScope.launch {
            var n = 0
            try {
                for (p in picked) {
                    // The card may have been edited since it was checked
                    val now = (app as Strike3App).repo.get(p.card.id) ?: continue
                    if ((if (p.back) now.backPath else now.sourcePath) != p.path) continue
                    saveAdjustment(app, now, p.back, p.after)
                    n++
                }
                val keys = picked.map { it.key }.toSet()
                changes.removeAll { it.key in keys }
                result = "Fixed $n photo${if (n == 1) "" else "s"}."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                result = "Stopped after $n: ${e.message}"
            } finally {
                saving = false
            }
        }
    }
}

@Composable
fun FixPhotosScreen(vm: FixPhotosViewModel, onAdjust: (Long, Boolean) -> Unit, onBack: () -> Unit) {
    LaunchedEffect(Unit) { if (!vm.running && !vm.finished) vm.start() else vm.refresh() }
    val view = LocalView.current
    DisposableEffect(vm.running) {
        view.keepScreenOn = vm.running
        onDispose { view.keepScreenOn = false }
    }
    MetalScaffold(
        topBar = {
            MetalTopBar(
                title = { Text("Straighten photos") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    if (vm.running) TextButton(onClick = vm::stop) { Text("Stop") }
                    else if (vm.finished) TextButton(onClick = vm::start, enabled = !vm.saving) { Text("Check again") }
                },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            val picked = vm.changes.count { it.on }
            val unsure = vm.changes.count { !it.sure }
            if (unsure == 0 && vm.unsureOnly) vm.unsureOnly = false
            val shown = if (vm.unsureOnly) vm.changes.filter { !it.sure } else vm.changes
            Column(Modifier.padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (vm.running) {
                    Text("Checking ${vm.done} of ${vm.total} photos. You can look through these while it works.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LinearProgressIndicator(progress = { if (vm.total == 0) 0f else vm.done / vm.total.toFloat() }, modifier = Modifier.fillMaxWidth())
                }
                vm.result?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = Color(0xFFF2C14E)) }
                if (vm.changes.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("$picked of ${vm.changes.size} picked", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        val all = shown.all { it.on }
                        TextButton(onClick = { vm.setAll(!all) }) { Text(if (all) "Pick none" else "Pick all") }
                    }
                    if (unsure > 0) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SlantChip(!vm.unsureOnly, { vm.unsureOnly = false }, { Text("All") })
                        SlantChip(vm.unsureOnly, { vm.unsureOnly = true }, { Text("Not sure ($unsure)") })
                    }
                }
            }
            if (vm.changes.isEmpty() && vm.finished) {
                Box(Modifier.weight(1f).fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text("Nothing left to fix.", textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp, 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(shown, key = { it.key }) { c -> ChangeRow(c, { vm.toggle(c) }, { onAdjust(c.card.id, c.back) }) }
                }
            }
            if (vm.changes.isNotEmpty()) {
                MetalButton(onClick = vm::apply, enabled = picked > 0 && !vm.saving, modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    Text(if (vm.saving) "Saving…" else "Fix $picked photo${if (picked == 1) "" else "s"}")
                }
            }
        }
    }
}

@Composable
private fun ChangeRow(c: PhotoChange, onToggle: () -> Unit, onAdjust: () -> Unit) {
    CardFrame(gold = false, Modifier.fillMaxWidth(), edge = 1.dp, corner = 10.dp) {
        Column(Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(c.card.title + if (c.back) " (back)" else "", style = MaterialTheme.typography.titleSmall, maxLines = 1)
                    Text(
                        if (c.sure) c.why else "Not sure. Check the edges.", style = MaterialTheme.typography.bodySmall,
                        color = if (c.sure) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFFF2C14E),
                    )
                }
                TextButton(onClick = onAdjust) { Text("Adjust") }
                Checkbox(checked = c.on, onCheckedChange = { onToggle() })
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Shot(c.path, c.before, Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, "becomes", tint = Muted, modifier = Modifier.width(36.dp))
                Shot(c.path, c.after, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Shot(path: String, a: Adjust, modifier: Modifier) {
    val bmp by produceState<Bitmap?>(null, path, a) {
        value = withContext(Dispatchers.IO) { runCatching { SourceStore.loadRawScaled(path, 420)?.let { PhotoFix.apply(it, a) } }.getOrNull() }
    }
    Box(modifier.height(190.dp).background(Color(0xFF0B0C0E)), contentAlignment = Alignment.Center) {
        bmp?.let { Image(it.asImageBitmap(), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(4.dp)) }
    }
}
