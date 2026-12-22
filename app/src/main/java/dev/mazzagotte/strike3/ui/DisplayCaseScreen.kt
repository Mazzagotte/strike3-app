package dev.mazzagotte.strike3.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.mazzagotte.strike3.Strike3App
import dev.mazzagotte.strike3.data.Card
import dev.mazzagotte.strike3.data.Extras
import dev.mazzagotte.strike3.util.CardSearch

/** Your best nine. Show opens them full screen, one at a time, to hand to someone. */
@Composable
fun DisplayCaseScreen(onOpen: (Long) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val repo = remember { (context.applicationContext as Strike3App).repo }
    val ids by repo.extras.displayCase.collectAsState()
    val all by remember { repo.cards() }.collectAsState(initial = null)
    val byId = all.orEmpty().associateBy { it.id }
    val cards = ids.mapNotNull { byId[it] }
    var showing by remember { mutableStateOf<Int?>(null) }
    var arranging by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<Long?>(null) }

    showing?.let { start ->
        if (cards.isNotEmpty()) {
            Showcase(cards, start) { showing = null }
            return
        }
    }

    BackHandler(enabled = arranging) { arranging = false; picked = null }
    MetalScaffold(
        topBar = {
            MetalTopBar(
                title = { Text("Display case") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    if (cards.isNotEmpty()) TextButton(onClick = { arranging = !arranging; picked = null }) { Text(if (arranging) "Done" else "Arrange") }
                },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().padding(horizontal = 16.dp)) {
            when {
                all == null -> Unit
                cards.isEmpty() -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(
                        "Your best ${Extras.CASE_SIZE} cards go here. Open a card and tap the trophy at the top to put it in the case.",
                        textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> {
                    Text(
                        when {
                            picked != null -> "Now tap the spot to trade with, or take it out."
                            arranging -> "Tap a card to move it or take it out."
                            else -> "${cards.size} of ${Extras.CASE_SIZE}. Tap a card to show it full screen."
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 12.dp),
                    )
                    LazyVerticalGrid(
                        GridCells.Fixed(3), Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(bottom = 16.dp),
                    ) {
                        items(cards, key = { it.id }) { c ->
                            CardFrame(
                                CardSearch.isOneOfOne(c),
                                Modifier.animateItem().fillMaxWidth().aspectRatio(1080f / 1350f)
                                    .graphicsLayer { val s = if (picked == c.id) .88f else 1f; scaleX = s; scaleY = s; alpha = if (picked == c.id) .7f else 1f }
                                    .clickable {
                                        val p = picked
                                        when {
                                            !arranging -> showing = cards.indexOf(c)
                                            p == null -> picked = c.id
                                            else -> {
                                                if (p != c.id) repo.extras.setCase(cards.map { it.id }.map { if (it == p) c.id else if (it == c.id) p else it })
                                                picked = null
                                            }
                                        }
                                    },
                                corner = 9.dp,
                            ) { CardImage(c, 420, Modifier.fillMaxSize(), preferPost = false) }
                        }
                    }
                    val p = picked
                    if (p != null) {
                        SteelButton(onClick = { repo.extras.setCase(cards.map { it.id } - p); picked = null }, modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) { Text("Take it out") }
                    } else if (!arranging) {
                        MetalButton(onClick = { showing = 0 }, modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                            Icon(Icons.Filled.Fullscreen, null)
                            Text("  Show them off")
                        }
                    }
                }
            }
        }
    }
}

/** One card at a time, nothing else on screen. Swipe for the next, tap to flip, back to leave. */
@Composable
private fun Showcase(cards: List<Card>, start: Int, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val activity = LocalContext.current as? android.app.Activity
    val view = LocalView.current
    DisposableEffect(Unit) {
        val bars = activity?.let { WindowCompat.getInsetsController(it.window, view) }
        bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars?.hide(WindowInsetsCompat.Type.systemBars())
        view.keepScreenOn = true
        onDispose {
            bars?.show(WindowInsetsCompat.Type.systemBars())
            view.keepScreenOn = false
        }
    }
    val pager = rememberPagerState(initialPage = start.coerceIn(cards.indices)) { cards.size }
    HorizontalPager(pager, Modifier.fillMaxSize().spotlight(), key = { cards[it].id }) { page ->
        val c = cards[page]
        var back by remember(c.id) { mutableStateOf(false) }
        Column(
            Modifier.fillMaxSize().padding(horizontal = 28.dp),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CardFrame(
                CardSearch.isOneOfOne(c),
                Modifier.fillMaxWidth().aspectRatio(1080f / 1350f).pointerInput(c.id) { detectTapGestures { if (c.backPath != null) back = !back } },
                edge = 3.dp, corner = 18.dp,
            ) {
                if (back) PhotoImage(c.backPath, 0, 1600, Modifier.fillMaxSize()) else CardImage(c, 1600, Modifier.fillMaxSize(), preferPost = false)
            }
            Text(c.title, style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 26.dp))
            Text(c.subtitle, color = Color(0xFFC3C8CF), textAlign = TextAlign.Center)
            if (c.serial.isNotBlank()) SerialTag(c.serial, CardSearch.isOneOfOne(c), Modifier.padding(top = 12.dp))
            BarsMark(Modifier.padding(top = 34.dp).graphicsLayer { alpha = .55f }.then(Modifier.fillMaxWidth(.09f).aspectRatio(1f)))
        }
    }
}
