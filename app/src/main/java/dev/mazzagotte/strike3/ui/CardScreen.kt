package dev.mazzagotte.strike3.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.material3.Surface
import dev.mazzagotte.strike3.util.money
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.text.style.TextOverflow
import dev.mazzagotte.strike3.render.EditParams
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import dev.mazzagotte.strike3.render.FrameCrop
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.AutoAwesomeMotion
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.mazzagotte.strike3.Strike3App
import dev.mazzagotte.strike3.data.Card
import dev.mazzagotte.strike3.render.PhotoTools
import dev.mazzagotte.strike3.render.PostComposer
import dev.mazzagotte.strike3.render.SourceStore
import dev.mazzagotte.strike3.util.Media
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import dev.mazzagotte.strike3.util.CaptionStyle
import dev.mazzagotte.strike3.util.Captions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import android.widget.Toast
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.CropRotate
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import dev.mazzagotte.strike3.data.Extras
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material.icons.filled.PhotoCamera
import dev.mazzagotte.strike3.render.PostRenderer
import dev.mazzagotte.strike3.render.SpinReel
import dev.mazzagotte.strike3.render.PackRip
import dev.mazzagotte.strike3.util.CardSearch
import kotlinx.coroutines.withContext

private enum class Slot(val label: String) { FRONT("front"), BACK("back"), CLOSE_UP("close-up") }

/** A new photo, waiting for you to pick it over the one the card has. */
private class NewPhoto(val slot: Slot, val uri: Uri, val photo: Bitmap)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardScreen(
    id: Long,
    onEdit: () -> Unit,
    onEditPost: (Card) -> Unit,
    onBack: () -> Unit,
    onShowPlayer: (String) -> Unit = {},
    /** Turn, level and crop the front or (true) the back */
    onAdjust: (Boolean) -> Unit = {},
    /** "3 of 12" when swiping through search results */
    position: String? = null,
) {
    val context = LocalContext.current
    val repo = remember { (context.applicationContext as Strike3App).repo }
    val composer = remember { PostComposer(context.applicationContext) }
    val card by remember(id) { repo.card(id) }.collectAsState(initial = null)
    val allCards by remember { repo.cards() }.collectAsState(initial = emptyList())
    val displayCase by repo.extras.displayCase.collectAsState()
    val scope = rememberCoroutineScope()
    var confirmDelete by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    /** A finished video, its name and its caption, being watched before it's shared */
    var reel by remember { mutableStateOf<Triple<Uri, String, String>?>(null) }
    var chooseFor by remember { mutableStateOf<Slot?>(null) }
    var pendingSlot by remember { mutableStateOf<Slot?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    /** The side being photographed with the card guide */
    var capturing by remember { mutableStateOf<Slot?>(null) }
    var newPhoto by remember { mutableStateOf<NewPhoto?>(null) }
    var askPost by remember { mutableStateOf(false) }
    var style by remember { mutableStateOf(Captions.defaultStyle(context)) }

    /** Runs an export with a progress overlay and friendly errors. */
    fun doWork(label: String, block: suspend (Card) -> Unit) {
        val c = card ?: return
        if (working != null) return
        scope.launch {
            working = label
            try {
                block(c)
            } catch (e: Exception) {
                message = e.message ?: "Something went wrong."
            } finally {
                working = null
            }
        }
    }

    /** Saves [photo] as the card's front, back or close-up. The one it replaces leaves the app, not the gallery. */
    suspend fun usePhoto(slot: Slot, uri: Uri, photo: Bitmap) {
        val c = repo.get(id) ?: return
        val path = withContext(Dispatchers.IO) { SourceStore.save(context, photo, slot.name.lowercase() + "-" + Media.stamp()) }
        val old = when (slot) {
            Slot.FRONT -> {
                // Post settings stay, but the turn and the cut-out belonged to the old photo
                val settings = c.editParams?.let { EditParams.fromJson(it).copy(rotation = 0).toJson() }
                repo.update(c.copy(sourcePath = path, cutoutPath = null, originalUri = uri.toString(), editParams = settings))
                listOf(c.sourcePath, c.cutoutPath)
            }
            Slot.BACK -> { repo.update(c.copy(backPath = path)); listOf(c.backPath) }
            Slot.CLOSE_UP -> { repo.update(c.copy(closeUpPath = path)); listOf(c.closeUpPath) }
        }
        withContext(Dispatchers.IO) { old.forEach { SourceStore.delete(it) } }
        if (slot == Slot.FRONT && c.postUri != null) askPost = true
    }

    fun setSlotPhoto(uri: Uri, frame: FrameCrop? = null) {
        val slot = pendingSlot ?: return
        pendingSlot = null
        doWork("Adding photo…") { c ->
            // Front and back go through the card guide crop; close-ups stay as shot
            val bmp = if (slot != Slot.CLOSE_UP) loadCardPhoto(context, uri, frame)
            else withContext(Dispatchers.IO) { PhotoTools.decode(context, uri) }
            val has = when (slot) { Slot.FRONT -> c.sourcePath; Slot.BACK -> c.backPath; Slot.CLOSE_UP -> c.closeUpPath }
            // Nothing is replaced until you've seen them side by side
            if (has != null) newPhoto = NewPhoto(slot, uri, bmp) else usePhoto(slot, uri, bmp)
        }
    }

    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (uri != null) {
            if (ok) setSlotPhoto(uri) else { Media.delete(context, uri); pendingSlot = null }
        }
    }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) setSlotPhoto(uri) else { pendingSlot = null }
    }

    MetalScaffold(
        topBar = {
            MetalTopBar(
                title = {
                    position?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    val inCase = id in displayCase
                    IconButton(onClick = {
                        when {
                            inCase -> repo.extras.setCase(displayCase - id)
                            displayCase.size >= Extras.CASE_SIZE -> message = "The display case is full. Take a card out first: open it with the trophy on the Cards screen."
                            else -> {
                                repo.extras.setCase(displayCase + id)
                                Toast.makeText(context, "Added to the display case", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }) {
                        Icon(Icons.Filled.EmojiEvents, if (inCase) "Take out of the display case" else "Put in the display case", tint = if (inCase) Color(0xFFF2C14E) else LocalContentColor.current)
                    }
                    IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, "Edit details") }
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "Delete") }
                },
            )
        },
    ) { pad ->
        val c = card ?: return@MetalScaffold
        // Rebuilt when the style or card details change; hand edits last until then.
        val generated = Captions.build(c, style)
        var captionText by remember(generated) { mutableStateOf(generated) }
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                CardViewer(c, onAdjust, onReplace = { back -> capturing = if (back) Slot.BACK else Slot.FRONT }, busy = working != null)
                working?.let {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Text(it, modifier = Modifier.padding(top = 12.dp))
                    }
                }
            }

            Column {
                Text(c.title, style = MaterialTheme.typography.headlineLarge)
                val line = listOf(c.subtitle, c.team).filter { it.isNotBlank() }.joinToString(" · ")
                if (line.isNotBlank()) Text(line, color = Color(0xFFC3C8CF))
            }
            val facts = listOfNotNull(
                c.serial.takeIf { it.isNotBlank() }?.let { "Numbered" to it },
                listOfNotNull("Auto".takeIf { c.isAuto }, "RC".takeIf { c.isRookie }, "Relic".takeIf { c.isPatch })
                    .joinToString(" ").takeIf { it.isNotEmpty() }?.let { "Type" to it },
                c.cardNumber.takeIf { it.isNotBlank() }?.let { "Card #" to it },
                c.valueNumber?.let { "Value" to money(it) },
            )
            if (facts.isNotEmpty()) {
                Column {
                    HorizontalDivider(color = Color(0xFF343941))
                    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        facts.forEach { (label, v) ->
                            Column(Modifier.weight(1f)) {
                                Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    v, style = MaterialTheme.typography.titleSmall.copy(fontSize = 19.sp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    color = if (label == "Numbered" && CardSearch.isOneOfOne(c)) Color(0xFFF2C14E) else Color(0xFFE9ECEF),
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = Color(0xFF343941))
                }
            }

            if (!c.needsReview && c.unsure.isNotEmpty()) {
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(12.dp)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("The reader guessed: " + c.unsure.sorted().joinToString(", ") + ". Check them.", style = MaterialTheme.typography.bodyMedium)
                        SteelButton(onClick = onEdit, modifier = Modifier.fillMaxWidth()) { Text("Check details") }
                    }
                }
            }
            if (c.needsReview) {
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(12.dp)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Added in a batch. Check what the reader filled in and add the rest.", style = MaterialTheme.typography.bodyMedium)
                        MetalButton(onClick = onEdit, modifier = Modifier.fillMaxWidth()) { Text("Finish details") }
                    }
                }
            }

            val player = c.player.trim()
            if (player.isNotEmpty()) {
                val count = allCards.count { it.player.trim().equals(player, ignoreCase = true) }
                if (count > 1) {
                    TextButton(onClick = { onShowPlayer(player) }, modifier = Modifier.fillMaxWidth()) {
                        Text("All $count $player cards →")
                    }
                }
            }

            if (c.postUri == null) {
                // Cataloged without a post: make one from the saved front photo
                MetalButton(onClick = { onEditPost(c) }, enabled = c.sourcePath != null || c.originalUri != null, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null)
                    Text("  Make post")
                }
            } else {
                MetalButton(
                    onClick = {
                        val uri = c.postUri ?: return@MetalButton
                        Media.shareToInstagram(context, Uri.parse(uri), captionText)
                        if (!c.posted) scope.launch { repo.update(c.copy(posted = true)) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Share post") }
            }

            val making = working?.takeIf { it.startsWith("Making the") }
            if (making != null) {
                SteelButton(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Movie, contentDescription = null)
                    Text("  $making")
                }
            } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                val ready = working == null && (c.sourcePath != null || c.postUri != null)
                SteelButton(
                    onClick = {
                        doWork("Making the Spin Reel…") { card ->
                            val video = SpinReel.make(context.applicationContext, card) { done -> working = "Making the Spin Reel… ${(done * 100).toInt()}%" }
                            reel = Triple(video, "Spin Reel", captionText)
                        }
                    },
                    enabled = ready, modifier = Modifier.weight(1f),
                ) { Text("Spin Reel") }
                SteelButton(
                    onClick = {
                        doWork("Making the Pack Rip…") { card ->
                            val video = PackRip.make(context.applicationContext, card) { done -> working = "Making the Pack Rip… ${(done * 100).toInt()}%" }
                            reel = Triple(video, "Pack Rip", captionText)
                        }
                    },
                    enabled = ready, modifier = Modifier.weight(1f),
                ) { Text("Pack Rip") }
            }

            Section("Caption") {
                SlantTabs(CaptionStyle.entries, style, { it.label }, Modifier.fillMaxWidth()) {
                    style = it
                    Captions.setDefaultStyle(context, it)
                }
                OutlinedTextField(
                    value = captionText,
                    onValueChange = { captionText = it },
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "Built from the card details. Edits here are used by Share and Copy, but aren't saved.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SteelButton(onClick = { Media.copy(context, captionText) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null)
                    Text("  Copy caption")
                }
            }

            Section("More") {
                if (c.postUri != null) ActionRow(Icons.Filled.Tune, "Edit post", "Change the tag, position or look", enabled = c.editParams != null) {
                    onEditPost(c)
                }
                if (c.postUri != null) ActionRow(Icons.Filled.AutoAwesomeMotion, "Share as Story or Reel cover", "Same post at 9:16") {
                    doWork("Making Story…") { card ->
                        val bmp = composer.post(card, 1920)
                        val uri = withContext(Dispatchers.IO) { Media.saveJpeg(context, bmp, "strike3-story-" + Media.stamp()) }
                        Media.shareToInstagram(context, uri, captionText)
                    }
                }
                ActionRow(Icons.Filled.Storefront, "Listing photo", "Plain white background for selling or trading") {
                    doWork("Making listing photo…") { card ->
                        val bmp = composer.listing(card)
                        val uri = withContext(Dispatchers.IO) {
                            Media.saveJpeg(context, bmp, "strike3-listing-" + Media.stamp(), Media.LISTINGS_DIR)
                        }
                        Media.shareAnywhere(context, uri, "Share listing photo")
                    }
                }
            }

            Section(if (c.postUri == null) "Back and close-up" else "Carousel") {
                Text(
                    if (c.postUri == null) "Tap to add or change the back and a close-up. Once you make the post, they become a carousel slide."
                    else "Slide 1 is the post. Slide 2 shows the back and a close-up (serial, auto or relic) side by side.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SlotTile("Back", c.backPath, Modifier.weight(1f)) { capturing = Slot.BACK }
                    SlotTile("Close-up", c.closeUpPath, Modifier.weight(1f)) { chooseFor = Slot.CLOSE_UP }
                }
                MetalButton(
                    onClick = {
                        doWork("Making carousel…") { card ->
                            val post = card.postUri?.let(Uri::parse) ?: error("This card has no post yet.")
                            val slide = composer.slide2(card) ?: error("Add a back or close-up photo first.")
                            val slideUri = withContext(Dispatchers.IO) { Media.saveJpeg(context, slide, "strike3-slide2-" + Media.stamp()) }
                            Media.shareCarousel(context, listOf(post, slideUri), captionText)
                            if (!card.posted) repo.update(card.copy(posted = true))
                        }
                    },
                    enabled = c.postUri != null && (c.backPath != null || c.closeUpPath != null),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.ViewCarousel, contentDescription = null)
                    Text("  Share carousel")
                }
            }

            Section("Details") {
                val u = c.unsure
                Detail("Player", c.player, "player" in u)
                Detail("Year", c.year, "year" in u)
                Detail("Set", c.setName, "set" in u)
                Detail("Card #", c.cardNumber, "card" in u)
                Detail("Parallel", c.parallel, "parallel" in u)
                Detail("Serial", c.serial, "serial" in u)
                Detail("Team", c.team, "team" in u)
                Detail(
                    "Type",
                    listOfNotNull("Auto".takeIf { c.isAuto }, "Rookie".takeIf { c.isRookie }, "Relic".takeIf { c.isPatch }).joinToString(", "),
                )
                Detail("Date acquired", c.dateAcquired)
                Detail("Current value", c.valueNumber?.let { money(it) } ?: c.currentValue)
                Detail("Posted", if (c.posted) "Yes" else "Not yet")
                Detail("Notes", c.notes)
            }
            Text("", modifier = Modifier.padding(bottom = 24.dp))
        }
    }

    chooseFor?.let { slot ->
        PhotoSourceDialog(
            title = if (slot == Slot.BACK) "Photo of the back" else "Close-up photo",
            onCamera = {
                chooseFor = null
                pendingSlot = slot
                Media.newCameraUri(context)?.let { uri ->
                    pendingCameraUri = uri
                    takePhoto.launch(uri)
                }
            },
            onGallery = {
                chooseFor = null
                pendingSlot = slot
                pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onDismiss = { chooseFor = null },
        )
    }

    capturing?.let { slot ->
        BackHandler { capturing = null }
        Box(Modifier.fillMaxSize().coverPage()) {
            CaptureScreen(
                onPhoto = { uri, frame ->
                    capturing = null
                    pendingSlot = slot
                    setSlotPhoto(uri, frame)
                },
                onBack = { capturing = null },
                hint = "Line up the ${slot.label.uppercase()} of the card inside the frame. Tap to focus.",
            )
        }
    }

    newPhoto?.let { n ->
        val c = card
        ReplaceDialog(
            label = n.slot.label,
            oldPath = when (n.slot) { Slot.FRONT -> c?.sourcePath; Slot.BACK -> c?.backPath; Slot.CLOSE_UP -> c?.closeUpPath },
            oldTurn = if (n.slot == Slot.FRONT) EditParams.fromJson(c?.editParams).rotation else 0,
            photo = n.photo,
            onUse = {
                newPhoto = null
                doWork("Saving photo…") { usePhoto(n.slot, n.uri, n.photo) }
            },
            onRetake = {
                newPhoto = null
                if (n.slot == Slot.CLOSE_UP) chooseFor = n.slot else capturing = n.slot
            },
            onKeep = { newPhoto = null },
        )
    }

    if (askPost) {
        AlertDialog(
            onDismissRequest = { askPost = false },
            title = { Text("Update the post too?") },
            text = { Text("This card's post still shows the old photo. The app can remake it with the new one, using the same look. Anything already on Instagram stays as it is.") },
            confirmButton = {
                TextButton(onClick = {
                    askPost = false
                    doWork("Updating the post…") { c ->
                        val bmp = composer.post(c, PostRenderer.H)
                        val uri = withContext(Dispatchers.IO) { Media.saveJpeg(context, bmp, "strike3-" + Media.stamp()) }
                        val fresh = repo.get(c.id) ?: return@doWork
                        repo.update(fresh.copy(postUri = uri.toString()))
                        fresh.postUri?.let { old -> withContext(Dispatchers.IO) { Media.delete(context, Uri.parse(old)) } }
                    }
                }) { Text("Update post") }
            },
            dismissButton = { TextButton(onClick = { askPost = false }) { Text("Leave it") } },
        )
    }

    reel?.let { (video, title, caption) ->
        ReelPreview(
            video, title,
            onInstagram = { Media.shareVideo(context, video, caption, instagram = true) },
            onSend = { Media.shareVideo(context, video, caption, instagram = false) },
            onDelete = {
                runCatching { context.contentResolver.delete(video, null, null) }
                    .onFailure { message = "Couldn't delete the video." }
                reel = null
            },
            onClose = { reel = null },
        )
    }

    message?.let {
        AlertDialog(
            onDismissRequest = { message = null },
            confirmButton = { TextButton(onClick = { message = null }) { Text("OK") } },
            text = { Text(it) },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this card?") },
            text = { Text("It's removed from your log. The photos stay in your gallery.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    card?.let { c ->
                        scope.launch {
                            listOf(c.sourcePath, c.cutoutPath, c.backPath, c.closeUpPath).forEach { SourceStore.delete(it) }
                            repo.delete(c)
                            onBack()
                        }
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun ActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    OutlinedButton(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Icon(icon, contentDescription = null)
        Column(Modifier.weight(1f).padding(start = 12.dp, top = 4.dp, bottom = 4.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SlotTile(label: String, path: String?, modifier: Modifier, onClick: () -> Unit) {
    val bmp by produceState<Bitmap?>(initialValue = null, path) {
        value = withContext(Dispatchers.IO) { SourceStore.load(path) }
    }
    OutlinedButton(onClick = onClick, modifier = modifier.aspectRatio(0.75f), shape = RoundedCornerShape(10.dp)) {
        val b = bmp
        if (b != null) {
            Image(b.asImageBitmap(), contentDescription = label, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(32.dp))
                Text("Add $label", modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

@Composable
private fun Detail(label: String, value: String, unsure: Boolean = false) {
    if (value.isBlank()) return
    Column {
        Text(
            if (unsure) label.uppercase() + " · CHECK" else label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = if (unsure) androidx.compose.ui.graphics.Color(0xFFFFC107) else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(value, fontWeight = FontWeight.Medium)
        HorizontalDivider(Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.outline)
    }
}

/** The card's photo now beside the new one. Nothing changes until "Use new" is tapped. */
@Composable
private fun ReplaceDialog(label: String, oldPath: String?, oldTurn: Int, photo: Bitmap, onUse: () -> Unit, onRetake: () -> Unit, onKeep: () -> Unit) {
    AlertDialog(
        // A tap outside shouldn't throw the new photo away
        onDismissRequest = onKeep,
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text("Use the new $label?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Now")
                        PhotoImage(oldPath, oldTurn, 700, Modifier.fillMaxWidth().aspectRatio(.7f))
                    }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("New", color = Color(0xFFF2C14E))
                        val shown = remember(photo) { photo.asImageBitmap() }
                        Image(shown, "New photo", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().aspectRatio(.7f).padding(4.dp))
                    }
                }
                Text("The card's details stay the same.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = onUse) { Text("Use new") } },
        dismissButton = {
            Row {
                TextButton(onClick = onKeep) { Text("Keep old") }
                TextButton(onClick = onRetake) { Text("Retake") }
            }
        },
    )
}

/** Which picture the card page is showing. */
private enum class Side(val label: String) { FRONT("Front"), BACK("Back"), POST("Post") }

/**
 * Card picture with Front / Back / Post. Tap to flip between front and back, pinch to zoom
 * (drag to look around while zoomed), double-tap to zoom back out.
 */
@Composable
private fun CardViewer(c: Card, onAdjust: (Boolean) -> Unit, onReplace: (Boolean) -> Unit, busy: Boolean) {
    val sides = listOfNotNull(
        Side.FRONT.takeIf { c.sourcePath != null },
        Side.BACK.takeIf { c.backPath != null },
        Side.POST.takeIf { c.postUri != null },
    )
    var side by remember(c.id) { mutableStateOf(sides.firstOrNull() ?: Side.POST) }
    if (side !in sides && sides.isNotEmpty()) side = sides.first()
    var scale by remember(c.id, side) { mutableFloatStateOf(1f) }
    var offset by remember(c.id, side) { mutableStateOf(Offset.Zero) }
    val turn = remember(c.editParams) { EditParams.fromJson(c.editParams).rotation }

    fun flip() {
        side = when (side) {
            Side.BACK -> if (Side.FRONT in sides) Side.FRONT else Side.POST
            else -> if (Side.BACK in sides) Side.BACK else side
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        CardFrame(CardSearch.isOneOfOne(c), Modifier.fillMaxWidth(.84f), edge = 3.dp, corner = 16.dp) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1080f / 1350f)
                .clip(RoundedCornerShape(10.dp))
                .pointerInput(sides) {
                    detectTapGestures(
                        onTap = { flip() },
                        onDoubleTap = { scale = 1f; offset = Offset.Zero },
                    )
                }
                .pointerInput(c.id, side) {
                    // Two fingers to zoom; one finger pans only while zoomed, so swiping between cards still works
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            val fingers = event.changes.count { it.pressed }
                            if (fingers >= 2 || scale > 1f) {
                                val newScale = (scale * event.calculateZoom()).coerceIn(1f, 5f)
                                val maxX = (newScale - 1f) * size.width / 2f
                                val maxY = (newScale - 1f) * size.height / 2f
                                val moved = offset + event.calculatePan()
                                scale = newScale
                                offset = if (newScale == 1f) Offset.Zero
                                else Offset(moved.x.coerceIn(-maxX, maxX), moved.y.coerceIn(-maxY, maxY))
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                },
        ) {
            Crossfade(targetState = side, label = "side") { s ->
                val m = Modifier.fillMaxSize().graphicsLayer {
                    scaleX = scale; scaleY = scale
                    translationX = offset.x; translationY = offset.y
                }
                when (s) {
                    Side.FRONT -> PhotoImage(c.sourcePath, turn, 1600, m)
                    Side.BACK -> PhotoImage(c.backPath, 0, 1600, m)
                    Side.POST -> UriImage(c.postUri, 1400, m)
                }
            }
        }
        }
        if (sides.size > 1) {
            SlantTabs(sides, side, { it.label }, Modifier.fillMaxWidth()) { side = it }
        }
        if (side != Side.POST) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { onAdjust(side == Side.BACK) }, enabled = !busy) {
                    Icon(Icons.Filled.CropRotate, null, modifier = Modifier.size(20.dp))
                    Text("  Crop")
                }
                TextButton(onClick = { onReplace(side == Side.BACK) }, enabled = !busy) {
                    Icon(Icons.Filled.PhotoCamera, null, modifier = Modifier.size(20.dp))
                    Text("  Replace photo")
                }
            }
        }
        Text(
            if (Side.BACK in sides) "Tap to flip · pinch to zoom · double-tap to reset" else "Pinch to zoom · double-tap to reset",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
    }
}

/** Swipe left and right through the cards from the collection's current search. */
@Composable
fun CardPagerScreen(
    ids: List<Long>,
    startId: Long,
    onPageChange: (Long) -> Unit,
    onEdit: (Long) -> Unit,
    onEditPost: (Card) -> Unit,
    onBack: () -> Unit,
    onShowPlayer: (String) -> Unit,
    onAdjust: (Long, Boolean) -> Unit,
) {
    val list = if (startId in ids) ids else listOf(startId)
    val pager = rememberPagerState(initialPage = list.indexOf(startId)) { list.size }
    LaunchedEffect(pager.settledPage) { onPageChange(list[pager.settledPage]) }
    HorizontalPager(state = pager, key = { list[it] }) { page ->
        val id = list[page]
        // One box per page: the camera and videos open on top of the card, not beside it
        Box(Modifier.fillMaxSize()) {
        CardScreen(
            id = id,
            onAdjust = { back -> onAdjust(id, back) },
            onEdit = { onEdit(id) },
            onEditPost = onEditPost,
            onBack = onBack,
            onShowPlayer = onShowPlayer,
            position = if (list.size > 1) "${page + 1} of ${list.size}" else null,
        )
        }
    }
}
