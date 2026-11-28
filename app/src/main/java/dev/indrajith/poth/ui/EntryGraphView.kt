package dev.indrajith.poth.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import dev.indrajith.poth.R
import dev.indrajith.poth.data.Book
import dev.indrajith.poth.data.BookFiles
import dev.indrajith.poth.data.Entry
import dev.indrajith.poth.data.Prefs
import dev.indrajith.poth.data.Scope
import dev.indrajith.poth.dictionary.EntryGraph
import dev.indrajith.poth.dictionary.GraphPhysics
import dev.indrajith.poth.dictionary.Mentions
import dev.indrajith.poth.epub.EpubBook
import dev.indrajith.poth.epub.TextBlock
import dev.indrajith.poth.reader.OpenBook
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A place whose entries make one graph: a shelf, with its books' entries too, or a book on no
 * shelf. Its [books] in reading order.
 */
class GraphPlace(val key: String, val name: String, val entries: List<Entry>, val books: List<Book>)

/**
 * The dictionary's links as a graph, one place at a time (chosen by the chips at the top when
 * there is more than one), with or without the entries that link nowhere. With [around], only
 * that entry and the ones a step or two from it ([onAround] null goes back to the whole place).
 * Searching lights up the entries whose names match, and playing grows the graph in the order the
 * entries were written. The entries are coloured by kind, or by the
 * book each was first written in ([origins]); tapping a colour in the legend lights up its entries.
 * They are sized by their links, or by how often the place's books ([files]) name them. Tapping an
 * entry opens its card ([onOpen]), which leaves the graph usable above it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GraphScreen(
    places: List<GraphPlace>,
    origins: Map<Long, String>,
    files: BookFiles,
    prefs: Prefs,
    focused: Set<Long>,
    around: Long?,
    onAround: (Long?) -> Unit,
    onOpen: (Long) -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit,
) {
    var placeKey by rememberSaveable { mutableStateOf<String?>(null) }
    val root = around?.let { id -> places.firstNotNullOfOrNull { place -> place.entries.firstOrNull { it.id == id } } }
    // The place of the entry it is around, or the one picked, or the fullest.
    val place = places.firstOrNull { place -> root != null && root in place.entries }
        ?: places.firstOrNull { it.key == placeKey }
        ?: places.maxByOrNull { it.entries.size }
    var unlinked by remember { mutableStateOf(prefs.graphUnlinked) }
    var byBook by remember { mutableStateOf(prefs.graphByBook) }
    var byMentions by remember { mutableStateOf(prefs.graphByMentions) }
    // Counted once a place's graph is sized by them; until then, sized by links.
    val mentions = produceState<Map<Long, Int>?>(null, place, byMentions) {
        value = if (byMentions && place != null) withContext(Dispatchers.Default) { mentions(files, place) } else null
    }.value
    var showingDisplay by rememberSaveable { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var steps by rememberSaveable { mutableIntStateOf(1) }
    val shown = remember(place, root, steps) {
        if (root == null) place?.entries else place?.entries?.let { EntryGraph.around(it, root.id, steps) }
    }
    val camera = remember(place?.key, root?.id, steps) { GraphCamera() }
    val scope = rememberCoroutineScope()
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val matched = remember(shown, query) {
        query.trim().takeIf { it.isNotEmpty() }?.let { q ->
            shown.orEmpty().filter { entry -> entry.terms.any { it.contains(q, ignoreCase = true) } }.map { it.id }.toSet()
        }
    }
    val colors = MaterialTheme.colorScheme
    val groups = remember(place, shown, byBook, origins, colors) {
        if (place == null || shown == null) emptyList() else groups(shown, byBook, place, origins, colors)
    }
    var picked by remember(groups) { mutableStateOf<GraphGroup?>(null) }
    val highlighted = matched ?: picked?.ids
    val colorOf = remember(groups) { groups.flatMap { group -> group.ids.map { it to group.color } }.toMap() }
    // The keyboard goes before a card comes up, which it would cover.
    val focus = LocalFocusManager.current
    val open: (Long) -> Unit = { id ->
        focus.clearFocus()
        onOpen(id)
    }
    BackHandler(enabled = searching) {
        searching = false
        query = ""
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (searching) {
                        val field = remember { FocusRequester() }
                        LaunchedEffect(Unit) { field.requestFocus() }
                        TextField(
                            query,
                            { query = it },
                            placeholder = { Text("Find an entry") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            // One match: searching opens it.
                            keyboardActions = KeyboardActions(onSearch = { matched?.singleOrNull()?.let(open) ?: focus.clearFocus() }),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                            ),
                            modifier = Modifier.fillMaxWidth().focusRequester(field),
                        )
                    } else {
                        Text(if (places.size == 1 || root != null) place!!.name else "Graph", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_back), contentDescription = "Back") }
                },
                actions = {
                    if (searching) {
                        IconButton(
                            onClick = {
                                searching = false
                                query = ""
                            },
                        ) { Icon(painterResource(R.drawable.ic_close), contentDescription = "Stop searching") }
                    } else {
                        if (camera.moved) TextButton(onClick = { scope.launch { camera.showAll() } }) { Text("Show all") }
                        IconButton(onClick = { playing = !playing }) {
                            if (playing) {
                                Icon(painterResource(R.drawable.ic_stop), contentDescription = "Stop")
                            } else {
                                Icon(painterResource(R.drawable.ic_play), contentDescription = "Watch it grow")
                            }
                        }
                        IconButton(onClick = { searching = true }) { Icon(painterResource(R.drawable.ic_search), contentDescription = "Find an entry") }
                        IconButton(onClick = { showingDisplay = true }) { Icon(painterResource(R.drawable.ic_tune), contentDescription = "Display") }
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (root != null) {
                    InputChip(
                        selected = true,
                        onClick = { onAround(null) },
                        label = { Text("Around ${root.headword}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        trailingIcon = {
                            Icon(painterResource(R.drawable.ic_close), contentDescription = "Whole graph", modifier = Modifier.size(InputChipDefaults.IconSize))
                        },
                    )
                    Toggle("2 steps", steps == 2) { steps = if (steps == 2) 1 else 2 }
                } else {
                    if (places.size > 1) {
                        for (each in places) {
                            FilterChip(
                                selected = each == place,
                                onClick = {
                                    placeKey = each.key
                                    onClear()
                                },
                                label = { Text(each.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            )
                        }
                    }
                }
            }
            if (place != null && shown != null) {
                // Clipped: the graph goes on past its edges, under the chips and the bar.
                Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                    key(place.key, root?.id, steps) {
                        EntryGraphView(
                            shown,
                            unlinked = unlinked || root != null,
                            camera,
                            focused,
                            root = root?.id,
                            highlighted,
                            colorOf,
                            mentions,
                            playing,
                            onPlayed = { playing = false },
                            open,
                            onClear,
                            Modifier.fillMaxSize(),
                        )
                    }
                    // One colour needs no names.
                    if (groups.size > 1) Legend(groups, picked, { picked = it }, Modifier.align(Alignment.BottomStart))
                    if (byMentions && mentions == null) {
                        Text(
                            "Counting mentions…",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.TopCenter).padding(8.dp),
                        )
                    }
                }
            }
        }
    }
    if (showingDisplay) {
        ModalBottomSheet(onDismissRequest = { showingDisplay = false }) {
            Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Choice("Colour by", listOf("Kind", "Book written in"), if (byBook) 1 else 0) {
                    byBook = it == 1
                    prefs.graphByBook = byBook
                }
                Choice("Size by", listOf("Links", "Mentions in books"), if (byMentions) 1 else 0) {
                    byMentions = it == 1
                    prefs.graphByMentions = byMentions
                }
                if (root == null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Entries that link nowhere", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Switch(
                            unlinked,
                            {
                                unlinked = it
                                prefs.graphUnlinked = it
                            },
                        )
                    }
                }
            }
        }
    }
}

/** A setting with a few [options], one of them [selected]. */
@Composable
private fun Choice(label: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { i, option ->
                SegmentedButton(
                    selected = i == selected,
                    onClick = { onSelect(i) },
                    shape = SegmentedButtonDefaults.itemShape(i, options.size),
                ) { Text(option, maxLines = 1) }
            }
        }
    }
}

// Mentions already counted: a book's text is long, and read again only once its entries' words change.
private val mentionCache = HashMap<Pair<String, List<List<String>>>, Map<Long, Int>>()

/** How often [place]'s books name each of its entries. Off the main thread. */
private suspend fun mentions(files: BookFiles, place: GraphPlace): Map<Long, Int> {
    val context = currentCoroutineContext()
    val total = HashMap<Long, Int>()
    for (book in place.books) {
        val seen = place.entries.filter { it.scope != Scope.BOOK || it.scopeId == book.id }
        val key = book.id to seen.map { listOf(it.id.toString()) + it.terms }
        val counts = synchronized(mentionCache) { mentionCache[key] } ?: try {
            OpenBook(EpubBook.open(files.of(book.id))).use { open ->
                val texts = open.readingOrder.asSequence()
                    .flatMap { spine -> context.ensureActive().let { open.chapter(spine).blocks.asSequence() } }
                    .filterIsInstance<TextBlock>()
                    .map { it.text }
                Mentions.count(seen, book.id, texts)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyMap() // a book that can't be read names nothing
        }.also { synchronized(mentionCache) { mentionCache[key] = it } }
        for ((id, n) in counts) total[id] = (total[id] ?: 0) + n
    }
    return total
}

/** Entries drawn in one colour, as the legend names them. */
private class GraphGroup(val name: String, val color: Color, val ids: Set<Long>)

/**
 * Three books' colours that can be told apart with any colour vision, against poth's black,
 * every pair of them (any two points of a graph can be side by side); a fourth would be too
 * like one of these.
 */
private val BookColors = listOf(Color(0xFF3987E5), Color(0xFFD95926), Color(0xFF199E70))

/**
 * [entries] in colours: by the book each was first written in, each of the first three of
 * [place]'s books its own and the rest together; or by kind, those for the whole shelf and those
 * for one book.
 */
private fun groups(entries: List<Entry>, byBook: Boolean, place: GraphPlace, origins: Map<Long, String>, colors: ColorScheme): List<GraphGroup> {
    if (!byBook) {
        return listOf(
            GraphGroup("Whole shelf", colors.primary, entries.filter { it.scope == Scope.SHELF }.map { it.id }.toSet()),
            GraphGroup("One book", colors.tertiary, entries.filter { it.scope != Scope.SHELF }.map { it.id }.toSet()),
        ).filter { it.ids.isNotEmpty() }
    }
    val coloured = place.books.take(BookColors.size)
    val own = coloured.mapIndexed { i, book ->
        val title = book.title.replace(Regex("""\s*\([^)]*\)$"""), "").ifEmpty { book.title }
        GraphGroup(title, BookColors[i], entries.filter { origins[it.id] == book.id }.map { it.id }.toSet())
    }
    val rest = entries.filter { entry -> coloured.none { it.id == origins[entry.id] } }
    val restName = when {
        rest.all { origins[it.id] == null } -> "Written in the dictionary"
        rest.all { origins[it.id] != null } -> "Other books"
        else -> "Others"
    }
    return (own + GraphGroup(restName, colors.outline, rest.map { it.id }.toSet())).filter { it.ids.isNotEmpty() }
}

/** The colours' names, each a chip that lights up its entries, [picked] or not. */
@Composable
private fun Legend(groups: List<GraphGroup>, picked: GraphGroup?, onPick: (GraphGroup?) -> Unit, modifier: Modifier) {
    Row(
        modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (group in groups) {
            FilterChip(
                selected = group == picked,
                onClick = { onPick(if (group == picked) null else group) },
                label = { Text(group.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 160.dp)) },
                leadingIcon = { Box(Modifier.size(10.dp).background(group.color, CircleShape)) },
                // Solid, so the lines don't show through.
                colors = FilterChipDefaults.filterChipColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        }
    }
}

/** A chip that is on or off, ticked when on. */
@Composable
private fun Toggle(label: String, on: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = on,
        onClick = onClick,
        label = { Text(label) },
        leadingIcon = if (on) {
            { Icon(painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
        } else {
            null
        },
    )
}

/** How the graph is zoomed and moved: zoom 1 and no pan show all of it. */
@Stable
class GraphCamera {
    var zoom by mutableFloatStateOf(1f)
    var pan by mutableStateOf(Offset.Zero)

    val moved get() = zoom != 1f || pan != Offset.Zero

    suspend fun showAll() {
        val fromZoom = zoom
        val fromPan = pan
        animate(0f, 1f, animationSpec = tween(250)) { t, _ ->
            zoom = lerp(fromZoom, 1f, t)
            pan = lerp(fromPan, Offset.Zero, t)
        }
    }
}

/** Where the layout's points land on a canvas of [size]: all of it fitted inside [padding], then [camera]'s zoom and pan. */
private class Projection(bounds: Rect, private val size: Size, padding: Float, camera: GraphCamera) {
    private val middle = bounds.center
    private val pan = camera.pan

    /** Pixels to a unit of the layout. */
    val scale = fitScale(bounds, size, padding) * camera.zoom

    fun at(point: EntryGraph.Point) = Offset(
        size.width / 2 + pan.x + (point.x - middle.x) * scale,
        size.height / 2 + pan.y + (point.y - middle.y) * scale,
    )

    /** The point of the layout at [offset] on the canvas. */
    fun point(offset: Offset) = EntryGraph.Point(
        middle.x + (offset.x - size.width / 2 - pan.x) / scale,
        middle.y + (offset.y - size.height / 2 - pan.y) / scale,
    )
}

private fun fitScale(bounds: Rect, size: Size, padding: Float) =
    min((size.width - 2 * padding) / max(bounds.width, 1f), (size.height - 2 * padding) / max(bounds.height, 1f)).coerceAtLeast(1f)

/** Zoomed in this far, a unit of the layout takes this much of the screen; no further. */
private val MostZoomed = 160.dp

/** A unit takes this much of the screen before every entry is named. */
private val NamedZoom = 56.dp

/** A unit takes this much of the screen before every line shows which way it goes; lit ones always do. */
private val ArrowZoom = 40.dp

private val ArrowSize = 6.dp

/**
 * The entries as a graph of their [[links]] ([EntryGraph]), moving ([GraphPhysics]): an entry
 * dragged pulls the ones it links with after it. Pinch to zoom, drag elsewhere to look around.
 * Tapping an entry opens it ([onOpen]); the entries [focused] (those on the card) stand out with
 * the ones they link with, while the rest fade back, and the graph moves to keep them above the
 * card. Tapping nothing lets them go ([onClear]). The [root] of a graph around one entry is ringed
 * and always named. While nothing is on the card, the entries [highlighted] (by a search, or a
 * colour picked) stand out instead, and the only one is moved into view. Each entry is in its
 * colour from [colorOf], and as big as its links make it, or its [mentions] when they are counted;
 * the biggest are named even zoomed out. While [playing], the entries come one by one in the order
 * they were written, each next to one it links with, under the date it was written; then [onPlayed].
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EntryGraphView(
    entries: List<Entry>,
    unlinked: Boolean,
    camera: GraphCamera,
    focused: Set<Long>,
    root: Long?,
    highlighted: Set<Long>?,
    colorOf: Map<Long, Color>,
    mentions: Map<Long, Int>?,
    playing: Boolean,
    onPlayed: () -> Unit,
    onOpen: (Long) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier,
) {
    // Kept while an edited dictionary is laid out again, so the graph doesn't blink.
    val layout = produceState<EntryGraph.Layout?>(null, entries, unlinked) {
        value = withContext(Dispatchers.Default) { EntryGraph.layout(entries, unlinked) }
    }.value
    if (layout == null) {
        Box(modifier, contentAlignment = Alignment.Center) { LoadingIndicator() }
        return
    }
    val bounds = remember(layout) {
        val points = layout.points.values
        if (points.isEmpty()) Rect(-1f, -1f, 1f, 1f) else Rect(points.minOf { it.x }, points.minOf { it.y }, points.maxOf { it.x }, points.maxOf { it.y })
    }
    val padding = with(LocalDensity.current) { 32.dp.toPx() }
    var canvas by remember { mutableStateOf(Size.Zero) }
    val open by rememberUpdatedState(onOpen)
    val clear by rememberUpdatedState(onClear)
    val played by rememberUpdatedState(onPlayed)

    // A step a frame while anything moves; drawing reads the frame, so each one is drawn.
    val physics = remember(layout) { GraphPhysics(layout) }
    var frame by remember(physics) { mutableIntStateOf(0) }
    var awake by remember(physics) { mutableStateOf(true) }
    LaunchedEffect(physics, awake) {
        if (!awake) return@LaunchedEffect
        do {
            withFrameNanos {}
            val moving = physics.step()
            frame++
        } while (moving)
        awake = false
    }

    // Growing: about 60 ms an entry, from 4 seconds for a few to 12 for many.
    var newest by remember(physics) { mutableStateOf<Entry?>(null) }
    LaunchedEffect(physics, playing) {
        if (!playing) {
            physics.showAll()
            newest = null
            awake = awake || physics.moving
            return@LaunchedEffect
        }
        val order = entries.filter { it.id in layout.points }.sortedWith(compareBy({ it.createdAt }, { it.id }))
        physics.hideAll()
        val each = (order.size * 60L).coerceIn(4_000L, 12_000L) / max(1, order.size)
        for (entry in order) {
            delay(each)
            physics.reveal(entry.id)
            newest = entry
            awake = true
        }
        delay(1_500)
        played()
    }

    // The entry on the card, moved into view above it if it's out of sight or under the card.
    val target = focused.firstOrNull { it in layout.points } ?: highlighted?.singleOrNull()
    LaunchedEffect(target, layout) {
        val point = physics.point(target ?: return@LaunchedEffect) ?: return@LaunchedEffect
        if (canvas == Size.Zero) return@LaunchedEffect
        val at = Projection(bounds, canvas, padding, camera).at(point)
        val clearOfCard = Rect(padding, padding, canvas.width - padding, canvas.height * 0.35f)
        if (clearOfCard.contains(at)) return@LaunchedEffect
        val from = camera.pan
        val to = from + Offset(canvas.width / 2, canvas.height * 0.2f) - at
        animate(0f, 1f, animationSpec = tween(300)) { t, _ -> camera.pan = lerp(from, to, t) }
    }

    val colors = MaterialTheme.colorScheme
    val labelStyle = MaterialTheme.typography.labelMedium
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val names = remember(entries) { entries.associate { it.id to it.headword } }
    val labels = remember(entries, labelStyle) { HashMap<Long, TextLayoutResult>() }
    // How big each entry is; the ten biggest are named even zoomed out.
    val weight: (Long) -> Int = if (mentions == null) layout::degree else { id -> mentions[id] ?: 0 }
    val heaviest = remember(layout, mentions) { layout.points.keys.maxOfOrNull(weight)?.coerceAtLeast(1) ?: 1 }
    val hub = remember(layout, mentions) {
        layout.points.keys.map(weight).sortedDescending().getOrNull(9)?.coerceAtLeast(if (mentions == null) 3 else 1) ?: Int.MAX_VALUE
    }
    val lit = when {
        focused.isNotEmpty() -> focused + focused.flatMap { layout.neighbours[it].orEmpty() }
        else -> highlighted
    }

    val date = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
    Box(modifier) {
        Canvas(
            Modifier
                .fillMaxSize()
                .onSizeChanged { canvas = it.toSize() }
                .pointerInput(physics) {
                    val reach = 24.dp.toPx()
                    fun nearest(at: Offset): Long? {
                        val projection = Projection(bounds, size.toSize(), padding, camera)
                        return layout.points.keys
                            .mapNotNull { id -> physics.point(id)?.let { id to (projection.at(it) - at).getDistance() } }
                            .filter { it.second <= reach }
                            .minByOrNull { it.second }
                            ?.first
                    }
                    // One finger on an entry drags it; otherwise one moves the graph and two zoom it.
                    // Lifted without moving, it was a tap.
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val under = nearest(down.position)
                        var holding: Long? = null
                        var moved = false
                        var travelled = Offset.Zero
                        var zoomed = 1f
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.none { it.pressed }) break
                            if (holding != null && event.changes.size > 1) {
                                // A second finger: zooming after all.
                                physics.release()
                                holding = null
                            }
                            val pan = event.calculatePan()
                            val zoom = event.calculateZoom()
                            if (!moved) {
                                travelled += pan
                                zoomed *= zoom
                                moved = travelled.getDistance() > viewConfiguration.touchSlop ||
                                    abs(1 - zoomed) * event.calculateCentroidSize(useCurrent = false) > viewConfiguration.touchSlop
                                if (!moved) continue
                                // Held only once it moves, so that a tap leaves the graph still.
                                if (under != null && event.changes.size == 1) {
                                    holding = under
                                    physics.hold(under)
                                    awake = true
                                }
                            }
                            val area = size.toSize()
                            if (holding != null) {
                                val finger = event.changes.first().position
                                physics.drag(Projection(bounds, area, padding, camera).point(finger))
                            } else {
                                val centroid = event.calculateCentroid(useCurrent = false)
                                val most = max(1f, MostZoomed.toPx() / fitScale(bounds, area, padding))
                                val zoomTo = (camera.zoom * zoom).coerceIn(1f, most)
                                // The point under the fingers stays under them.
                                val middle = Offset(area.width / 2, area.height / 2)
                                camera.pan = (centroid - middle) - (centroid - middle - camera.pan) * (zoomTo / camera.zoom) + pan
                                camera.zoom = zoomTo
                            }
                            event.changes.forEach { it.consume() }
                        }
                        if (holding != null) physics.release()
                        if (!moved) {
                            if (under != null) open(under) else clear()
                        }
                    }
                }
                .semantics { contentDescription = "Links between ${layout.points.size} entries. Tap an entry to open it." },
        ) {
            frame // drawn again each frame the graph moves
            val projection = Projection(bounds, size, padding, camera)
            val at = layout.points.keys.mapNotNull { id -> physics.point(id)?.let { id to projection.at(it) } }.toMap()
            val line = 1.dp.toPx()
            fun radius(id: Long) = if (mentions == null) {
                (3.dp + 1.5.dp * sqrt(layout.degree(id).toFloat())).toPx()
            } else {
                (3.dp + 9.dp * sqrt(weight(id).toFloat() / heaviest)).toPx()
            }
            val everyArrow = projection.scale >= ArrowZoom.toPx()
            val arrow = ArrowSize.toPx()

            // A head on the line from [from] at the edge of [to]'s point, if the line is long enough to show it.
            fun head(from: Offset, to: Offset, toRadius: Float, color: Color) {
                val along = to - from
                val length = along.getDistance()
                if (length < toRadius + arrow * 3) return
                val unit = along / length
                val tip = to - unit * (toRadius + 2.dp.toPx())
                val side = Offset(-unit.y, unit.x) * (arrow * 0.5f)
                val back = tip - unit * arrow
                drawPath(Path().apply { moveTo(tip.x, tip.y); lineTo(back.x + side.x, back.y + side.y); lineTo(back.x - side.x, back.y - side.y); close() }, color)
            }
            for (edge in layout.edges) {
                val a = at[edge.a] ?: continue
                val b = at[edge.b] ?: continue
                val color = when {
                    lit == null -> colors.outlineVariant
                    edge.a in focused || edge.b in focused -> colors.primary.copy(alpha = 0.8f)
                    edge.a in lit && edge.b in lit -> colors.outline
                    else -> colors.outlineVariant.copy(alpha = 0.3f)
                }
                drawLine(color, a, b, strokeWidth = line)
                // Which way the link goes: to the entry named in the other's notes.
                if (everyArrow || (lit != null && edge.a in lit && edge.b in lit)) {
                    if (edge.b in layout.links[edge.a].orEmpty()) head(a, b, radius(edge.b), color)
                    if (edge.a in layout.links[edge.b].orEmpty()) head(b, a, radius(edge.a), color)
                }
            }
            val everyName = projection.scale >= NamedZoom.toPx()
            val labelWidth = 120.dp.roundToPx()
            for ((id, point) in at) {
                val radius = radius(id)
                val faded = lit != null && id !in lit
                val color = colorOf[id] ?: colors.outline
                if (id in focused) {
                    drawCircle(colors.primary, radius + 4.dp.toPx(), point, style = Stroke(2.dp.toPx()))
                } else if (id == root) {
                    drawCircle(colors.onSurfaceVariant, radius + 4.dp.toPx(), point, style = Stroke(1.5.dp.toPx()))
                }
                drawCircle(color, radius, point, alpha = if (faded) 0.25f else 1f)
                val named = id == root || id == newest?.id || if (lit != null) id in lit else everyName || weight(id) >= hub
                if (!named || point.x < -labelWidth || point.x > size.width + labelWidth || point.y < -radius - 40 || point.y > size.height + 40) continue
                val label = labels.getOrPut(id) {
                    measurer.measure(
                        names[id].orEmpty(),
                        labelStyle,
                        overflow = TextOverflow.Ellipsis,
                        maxLines = 1,
                        constraints = Constraints(maxWidth = labelWidth),
                    )
                }
                drawText(
                    label,
                    color = if (lit != null || id == newest?.id) colors.onSurface else colors.onSurfaceVariant,
                    topLeft = Offset(point.x - label.size.width / 2f, point.y + radius + 2.dp.toPx()),
                )
            }
        }
        newest?.let { entry ->
            Text(
                Instant.ofEpochMilli(entry.createdAt).atZone(ZoneId.systemDefault()).format(date),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.TopCenter).padding(8.dp),
            )
        }
    }
}
