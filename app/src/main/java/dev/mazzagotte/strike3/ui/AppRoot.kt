package dev.mazzagotte.strike3.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel

sealed interface Screen {
    data object Collection : Screen
    /** catalog: shoot the front for the collection only, no post yet. */
    data class Capture(val catalog: Boolean = false) : Screen
    data object Editor : Screen
    /** editId == null: new card, from the post just made or (catalog) from the front photo only. */
    data class Details(val editId: Long?, val catalog: Boolean = false) : Screen
    /** [ids]: the collection results it was opened from, for swiping between cards. */
    data class CardView(val id: Long, val ids: List<Long> = listOf(id)) : Screen
    data object Settings : Screen
    data object Batch : Screen
    data object Stats : Screen
    data object Value : Screen
    /** "Do I have this?": photo of a card -> matches in the collection. */
    data object Lookup : Screen
    data object DisplayCase : Screen
    /** Turn, level and crop one photo */
    data class AdjustPhoto(val id: Long, val back: Boolean) : Screen
    /** Straighten the whole collection */
    data object FixPhotos : Screen
    data object Chase : Screen
}

class NavViewModel : ViewModel() {
    private val stack = mutableStateListOf<Screen>(Screen.Collection)
    val current: Screen get() = stack.last()
    val canGoBack: Boolean get() = stack.size > 1

    fun go(s: Screen) { stack.add(s) }
    /** Swaps the screen on top without adding to the back stack (e.g. which card is showing). */
    fun replaceTop(s: Screen) { stack[stack.lastIndex] = s }
    fun back() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    fun resetTo(s: Screen) {
        stack.clear()
        stack.add(Screen.Collection)
        if (s != Screen.Collection) stack.add(s)
    }
}

@Composable
fun AppRoot(
    nav: NavViewModel = viewModel(),
    editor: EditorViewModel = viewModel(),
    collection: CollectionViewModel = viewModel(),
    batch: BatchViewModel = viewModel(),
    lookup: LookupViewModel = viewModel(),
    fixPhotos: FixPhotosViewModel = viewModel(),
) {
    BackHandler(enabled = nav.canGoBack) { nav.back() }
    var adding by remember { mutableStateOf(false) }
    val onTab: (Tab) -> Unit = { tab ->
        when (tab) {
            Tab.CARDS -> nav.resetTo(Screen.Collection)
            Tab.VALUE -> nav.resetTo(Screen.Value)
            Tab.STATS -> nav.resetTo(Screen.Stats)
            Tab.GOT_IT -> {
                lookup.reset()
                nav.go(Screen.Lookup)
            }
        }
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        when (val s = nav.current) {
            Screen.Collection -> CollectionScreen(
                onTab = onTab,
                onAdd = { adding = true },
                onDisplayCase = { nav.go(Screen.DisplayCase) },
                onChase = { nav.go(Screen.Chase) },
                vm = collection,
                onOpen = { id, ids -> nav.go(Screen.CardView(id, ids)) },
                onSettings = { nav.go(Screen.Settings) },
            )
            Screen.DisplayCase -> DisplayCaseScreen(onOpen = { id -> nav.go(Screen.CardView(id)) }, onBack = nav::back)
            Screen.Chase -> ChaseScreen(onOpen = { id -> nav.go(Screen.CardView(id)) }, onBack = nav::back)
            is Screen.Capture -> CaptureScreen(
                onPhoto = { uri, frame ->
                    editor.load(uri, frame)
                    nav.go(if (s.catalog) Screen.Details(null, catalog = true) else Screen.Editor)
                },
                onBack = nav::back,
            )
            Screen.Editor -> EditorScreen(
                vm = editor,
                onNext = { nav.go(Screen.Details(null)) },
                onSavedEdit = nav::back,
                onBack = nav::back,
            )
            is Screen.Details -> DetailsScreen(
                editId = s.editId,
                catalog = s.catalog,
                editor = editor,
                onDone = { id -> nav.resetTo(Screen.CardView(id)) },
                onBack = nav::back,
            )
            Screen.Batch -> BatchScreen(
                vm = batch,
                onDone = { added ->
                    // Show what still needs details
                    if (added > 0) {
                        collection.clearFilters()
                        collection.query = ""
                        collection.needsReview = true
                    }
                    nav.resetTo(Screen.Collection)
                },
            )
            Screen.Stats -> StatsScreen(
                onTab = onTab,
                onAdd = { adding = true },
                onOpen = { id -> nav.go(Screen.CardView(id)) },
                onFilter = { apply ->
                    collection.clearFilters()
                    collection.query = ""
                    apply(collection)
                    nav.resetTo(Screen.Collection)
                },
                onValue = { nav.resetTo(Screen.Value) },
            )
            Screen.Value -> ValueScreen(
                onTab = onTab,
                onAdd = { adding = true },
                onOpen = { id, ids -> nav.go(Screen.CardView(id, ids)) },
                onFilter = { apply ->
                    collection.clearFilters()
                    collection.query = ""
                    apply(collection)
                    nav.resetTo(Screen.Collection)
                },
            )
            is Screen.CardView -> CardPagerScreen(
                onAdjust = { id, back -> nav.go(Screen.AdjustPhoto(id, back)) },
                ids = s.ids,
                startId = s.id,
                // Remember which card is showing, so coming back from editing lands on it
                onPageChange = { id -> if (id != s.id && nav.current == s) nav.replaceTop(s.copy(id = id)) },
                onEdit = { id -> nav.go(Screen.Details(id)) },
                onEditPost = { card ->
                    editor.loadForCard(card)
                    nav.go(Screen.Editor)
                },
                onBack = nav::back,
                onShowPlayer = { player ->
                    collection.showPlayer(player)
                    nav.resetTo(Screen.Collection)
                },
            )
            Screen.Settings -> SettingsScreen(onFixPhotos = { nav.go(Screen.FixPhotos) }, onBack = nav::back)
            is Screen.AdjustPhoto -> AdjustScreen(s.id, s.back, onDone = nav::back)
            Screen.FixPhotos -> FixPhotosScreen(fixPhotos, onAdjust = { id, back -> nav.go(Screen.AdjustPhoto(id, back)) }, onBack = nav::back)
            Screen.Lookup -> LookupScreen(
                vm = lookup,
                onOpen = { id, ids -> nav.go(Screen.CardView(id, ids)) },
                onAdd = { uri, frame ->
                    editor.load(uri, frame)
                    nav.go(Screen.Details(null, catalog = true))
                },
                onBack = nav::back,
            )
        }
    }
    if (adding) {
        AddSheet(
            onOne = { nav.go(Screen.Capture(catalog = true)) },
            onStack = {
                batch.start()
                nav.go(Screen.Batch)
            },
            onPost = { nav.go(Screen.Capture()) },
            onClose = { adding = false },
        )
    }
}
