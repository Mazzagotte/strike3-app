package dev.mazzagotte.strike3.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.mazzagotte.strike3.Strike3App
import dev.mazzagotte.strike3.data.Wanted

/** Cards you're hunting. "Got it?" checks this list too, and it points out ones you've since logged. */
@Composable
fun ChaseScreen(onOpen: (Long) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val repo = remember { (context.applicationContext as Strike3App).repo }
    val chase by repo.extras.chase.collectAsState()
    val cards by remember { repo.cards() }.collectAsState(initial = emptyList())
    var editing by remember { mutableStateOf<Wanted?>(null) }

    MetalScaffold(
        topBar = {
            MetalTopBar(
                title = { Text("Chase list") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().padding(horizontal = 16.dp)) {
            if (chase.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(
                        "List the cards you're hunting. When you check a card with Got it?, the app tells you if it's one of them.",
                        textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(chase, key = { it.id }) { w ->
                        val found = remember(w, cards) { cards.firstOrNull { w.matches(it) == true } }
                        CardFrame(gold = found != null, Modifier.animateItem().fillMaxWidth(), edge = 1.dp, corner = 10.dp) {
                            Column(Modifier.fillMaxWidth().clickable { editing = w }.padding(start = 14.dp, top = 10.dp, bottom = 12.dp, end = 4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(w.title, style = MaterialTheme.typography.titleSmall)
                                        Text(w.subtitle.ifBlank { "Any card" }, color = Color(0xFFC3C8CF))
                                        if (w.note.isNotBlank()) Text(w.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    IconButton(onClick = { repo.extras.removeWanted(w) }) { Icon(Icons.Filled.Delete, "Remove ${w.title}", tint = Muted) }
                                }
                                if (found != null) Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("You got it!", style = MaterialTheme.typography.titleMedium, color = Color(0xFFF2C14E), modifier = Modifier.weight(1f))
                                    TextButton(onClick = { onOpen(found.id) }) { Text("See the card") }
                                }
                            }
                        }
                    }
                }
            }
            MetalButton(onClick = { editing = Wanted() }, modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp)) { Text("Add a card to chase") }
        }
    }

    editing?.let { start ->
        var w by remember(start.id) { mutableStateOf(start) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Card to chase") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Line("Player", w.player) { w = w.copy(player = it) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Line("Year", w.year, Modifier.weight(1f), KeyboardType.Number) { w = w.copy(year = it) }
                        Line("Card #", w.cardNumber, Modifier.weight(1f)) { w = w.copy(cardNumber = it.uppercase()) }
                    }
                    Line("Set", w.setName) { w = w.copy(setName = it) }
                    Line("Parallel", w.parallel) { w = w.copy(parallel = it) }
                    Line("Note", w.note) { w = w.copy(note = it) }
                    Text(
                        "Needs a player or a card number. Leave anything else blank if any version will do.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        repo.extras.saveWanted(
                            w.copy(player = w.player.trim(), year = w.year.trim(), setName = w.setName.trim(), cardNumber = w.cardNumber.trim(), parallel = w.parallel.trim(), note = w.note.trim()),
                        )
                        editing = null
                    },
                    enabled = w.player.isNotBlank() || w.cardNumber.isNotBlank(),
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Line(label: String, value: String, modifier: Modifier = Modifier.fillMaxWidth(), type: KeyboardType = KeyboardType.Text, onChange: (String) -> Unit) =
    OutlinedTextField(
        value, onChange, label = { Text(label) }, singleLine = true, modifier = modifier,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, keyboardType = type),
    )
