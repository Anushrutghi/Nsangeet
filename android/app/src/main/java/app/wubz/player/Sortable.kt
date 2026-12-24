package app.wubz.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

fun <T> List<T>.moved(from: Int, to: Int): List<T> =
    if (from == to || from !in indices || to !in indices) this else toMutableList().apply { add(to, removeAt(from)) }

fun <T> List<T>.putBack(at: Int, item: T): List<T> = toMutableList().apply { add(at.coerceIn(0, size), item) }

/** How fast the list scrolls by itself, in pixels a second, when a row from [top] to [bottom] is held within [edge] of an end. */
fun edgeSpeed(top: Float, bottom: Float, viewTop: Float, viewBottom: Float, edge: Float, fastest: Float): Float {
    val up = ((viewTop + edge - top) / edge).coerceAtMost(1f)
    val down = ((bottom - (viewBottom - edge)) / edge).coerceAtMost(1f)
    return if (up > 0 && up >= down) -fastest * up * up else if (down > 0) fastest * down * down else 0f
}

/**
 * What goes on playing after its list was changed from [before] to [after]. Null when [playing] isn't that list.
 * The song that is [on] stays, even if it was taken out.
 */
fun followed(playing: List<Song>, before: List<Song>, after: List<Song>, on: Song?): List<Song>? {
    val known = before.map { it.id }.toSet()
    // Besides the list itself there can only be a song that was taken out while it was on.
    if (before.isEmpty() || playing.size > before.size + 1 || playing.filter { it.id in known }.map { it.id } != before.map { it.id }) return null
    val next = after.toMutableList()
    playing.forEachIndexed { i, s -> if (s.id == on?.id && next.none { it.id == s.id }) next.add(i.coerceAtMost(next.size), s) }
    return next
}

/** From where to where one item moved to turn [now] into [goal]; null when nothing did. */
fun <T> oneMove(now: List<T>, goal: List<T>): Pair<Int, Int>? {
    val first = now.indices.firstOrNull { now[it] != goal.getOrNull(it) } ?: return null
    val last = now.indices.last { now[it] != goal.getOrNull(it) }
    return if (now[first] == goal.getOrNull(last)) first to last else last to first
}

/** One row. A queue can hold a song twice, so a song's id alone isn't enough. */
class Entry(val key: String, val song: Song)

private fun entries(songs: List<Song>): List<Entry> {
    val seen = mutableMapOf<String, Int>()
    return songs.map { Entry("sort-${it.id}-${seen.merge(it.id, 1, Int::plus)}", it) }
}

/** Holds the order while a song is dragged. The real list only changes once, when the finger lets go. */
class Sorter(val list: LazyListState, private val scope: CoroutineScope, private val edge: Float, private val fastest: Float) {
    var rows by mutableStateOf(emptyList<Entry>())
        private set
    private var songs = emptyList<Song>()
    internal var onMove: (Int, Int) -> Unit = { _, _ -> }
    internal var smooth = true

    /** The song that is lifted, until it has landed. */
    var held by mutableStateOf<String?>(null)
        private set
    /** Its top in the list's window: it sticks to the finger, whatever the list does. */
    private var top by mutableFloatStateOf(0f)
    private var from = 0
    /** How many other things the list shows before the songs. */
    private var above = 0
    private var height = 0
    private var job: Job? = null

    /** A tap that ends a hold is no tap. */
    var busy = false
        private set

    fun show(now: List<Song>) {
        if (now == songs && rows.map { it.song } == now) return
        songs = now
        rows = entries(now)
        // The list changed from elsewhere, as when the next song starts: let go.
        if (busy) end()
    }

    private fun place(key: String?) = list.layoutInfo.visibleItemsInfo.find { it.key == key }

    fun shift(key: String): Float = if (key != held) 0f else place(key)?.let { top - it.offset } ?: 0f

    fun lift(key: String) {
        val at = place(key) ?: return
        job?.cancel()
        held = key
        busy = true
        top = at.offset.toFloat()
        from = rows.indexOfFirst { it.key == key }
        above = at.index - from
        height = at.size
        job = scope.launch {
            while (true) {
                // Sleeps until the song comes near an end.
                snapshotFlow { speed() != 0f }.first { it }
                var before = withFrameNanos { it }
                while (true) {
                    val time = withFrameNanos { it }
                    val by = speed() * ((time - before) / 1e9f).coerceAtMost(0.05f)
                    before = time
                    if (by == 0f) break
                    if (list.scrollBy(by) == 0f) {
                        // The end of the list: nothing to do until the finger moves.
                        val here = top
                        snapshotFlow { top }.first { it != here }
                        break
                    }
                    settleIn(key)
                }
            }
        }
    }

    private fun speed(): Float {
        val info = list.layoutInfo
        // The bars lie over the end of the list, which has that much room after it.
        val floor = info.viewportEndOffset - info.afterContentPadding
        return edgeSpeed(top, top + height, info.viewportStartOffset.toFloat(), floor.toFloat(), edge, fastest)
    }

    // Rows that were touched before end their gesture when they scroll away. Only the held one may end this one.
    fun pull(key: String, by: Float) {
        if (!busy || key != held) return
        top += by
        settleIn(key)
    }

    /** Puts the held song where its middle is, as far as rows can be seen. */
    private fun settleIn(key: String) {
        val middle = top + height / 2f
        val slots = above until above + rows.size
        val over = list.layoutInfo.visibleItemsInfo.filter { it.index in slots }.minByOrNull { abs(it.offset + it.size / 2f - middle) } ?: return
        // By place, not by song: a finger can move several times before the new order is laid out.
        val to = over.index - above
        val at = rows.indexOfFirst { it.key == key }
        if (to == at) return
        // The list holds on to its first row, and would jump along with it.
        val first = list.firstVisibleItemIndex
        if (at + above == first || over.index == first) list.requestScrollToItem(first, list.firstVisibleItemScrollOffset)
        rows = rows.moved(at, to)
    }

    fun drop(key: String) {
        if (!busy || key != held) return
        job?.cancel()
        val to = rows.indexOfFirst { it.key == key }
        songs = rows.map { it.song }
        busy = false
        if (to != from) onMove(from, to)
        job = scope.launch {
            // The last move may not be laid out yet.
            repeat(2) { withFrameNanos { } }
            val goal = place(key)?.offset?.toFloat()
            if (goal != null && smooth) animate(top, goal, animationSpec = spring(0.9f, 900f)) { v, _ -> top = v }
            held = null
        }
    }

    /** One place up or down, without a finger. */
    fun step(key: String, by: Int): Boolean {
        val at = rows.indexOfFirst { it.key == key }
        if (busy || at < 0 || at + by !in rows.indices) return false
        rows = rows.moved(at, at + by)
        songs = rows.map { it.song }
        onMove(at, at + by)
        return true
    }

    /** Lets go and leaves everything as it was. */
    fun cancel(key: String) {
        if (!busy || key != held) return
        rows = entries(songs)
        end()
    }

    private fun end() {
        job?.cancel()
        held = null
        busy = false
    }
}

@Composable
fun rememberSorter(list: LazyListState, songs: List<Song>, smooth: Boolean, onMove: (Int, Int) -> Unit): Sorter {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val sorter = remember(list) { with(density) { Sorter(list, scope, 90.dp.toPx(), 1100.dp.toPx()) }.also { it.show(songs) } }
    sorter.onMove = onMove
    sorter.smooth = smooth
    LaunchedEffect(songs) { sorter.show(songs) }
    return sorter
}

/** What can be done with the songs of a list that can be changed. */
class ListActions(val play: (Int) -> Unit, val remove: (Int) -> Unit, val menu: (Int) -> Unit)

/** Songs that can be moved and taken out: hold one and drag it, or swipe it to the left. [handles] also shows a cross and a handle. */
fun LazyListScope.sortableSongs(sorter: Sorter, actions: ListActions, handles: Boolean = false, numbered: Boolean = false) {
    val rows = sorter.rows
    items(rows.size, key = { rows[it].key }) { i ->
        val key = rows[i].key
        val held = sorter.held == key
        Box(
            Modifier.then(if (held || !sorter.smooth) Modifier else Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null, placementSpec = spring(0.9f, 700f)))
                .zIndex(if (held) 1f else 0f).graphicsLayer { translationY = sorter.shift(key) },
        ) { SortableSong(sorter, rows[i], i, held, actions, handles, numbered) }
    }
}

@Composable
private fun BoxScope.SortableSong(sorter: Sorter, row: Entry, i: Int, held: Boolean, actions: ListActions, handles: Boolean, numbered: Boolean) {
    val song = row.song
    val touch = LocalHapticFeedback.current
    val moves = rememberCoroutineScope()
    val at by rememberUpdatedState(i)
    val act by rememberUpdatedState(actions)
    val away = remember { Animatable(0f) }
    val quick = with(LocalDensity.current) { 700.dp.toPx() }
    // While it is held it stays alive, even if the list scrolls past it for a moment, or the finger would lose it.
    val pin = LocalPinnableContainer.current
    if (held) DisposableEffect(pin) {
        val pinned = pin?.pin()
        onDispose { pinned?.release() }
    }
    val moving by remember { derivedStateOf { away.value < 0f } }
    val grab: PointerInputScope.(Boolean) -> Pair<(Offset) -> Unit, (PointerInputChange, Offset) -> Unit> = { buzz ->
        Pair(
            { if (buzz) touch.performHapticFeedback(HapticFeedbackType.LongPress); sorter.lift(row.key) },
            { change, by -> change.consume(); sorter.pull(row.key, by.y) },
        )
    }
    if (moving) Box(Modifier.matchParentSize().padding(vertical = 3.dp).background(REMOVE).padding(end = 20.dp), Alignment.CenterEnd) {
        Text("Remove", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
    SongRow(
        song,
        // Letting go after holding still isn't a tap.
        onClick = { if (!sorter.busy) act.play(at) },
        Modifier.graphicsLayer { translationX = away.value }
            .background(if (held) Wubz.Raised else if (moving) Wubz.Surface else Color.Transparent)
            .pointerInput(row.key) {
                val (start, drag) = grab(true)
                detectDragGesturesAfterLongPress(start, { sorter.drop(row.key) }, { sorter.cancel(row.key) }, drag)
            }
            .draggable(
                rememberDraggableState { by -> if (!sorter.busy) moves.launch { away.snapTo((away.value + by).coerceAtMost(0f)) } }, Orientation.Horizontal,
                onDragStopped = { speed ->
                    val width = sorter.list.layoutInfo.viewportSize.width.coerceAtLeast(1)
                    moves.launch {
                        if (away.value < -width * 0.35f || speed < -quick && away.value < 0f) {
                            away.animateTo(-width.toFloat(), tween(if (sorter.smooth) 140 else 0))
                            act.remove(at)
                        } else away.animateTo(0f, spring(0.9f, 700f))
                    }
                },
            )
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction("Move up") { sorter.step(row.key, -1) },
                    CustomAccessibilityAction("Move down") { sorter.step(row.key, 1) },
                    CustomAccessibilityAction("Remove") { act.remove(at); true },
                )
            },
        index = if (numbered) i + 1 else null, onMenu = { act.menu(at) },
        extra = if (!handles) null else ({
            IconAction(Icons.Close, "Remove ${song.title}", Wubz.Dim, 18) { act.remove(at) }
            Box(
                Modifier.size(36.dp, 48.dp).semantics(mergeDescendants = true) {
                    contentDescription = "Move ${song.title}"
                    customActions = listOf(
                        CustomAccessibilityAction("Move up") { sorter.step(row.key, -1) },
                        CustomAccessibilityAction("Move down") { sorter.step(row.key, 1) },
                    )
                }.pointerInput(row.key) {
                    val (start, drag) = grab(false)
                    detectDragGestures(start, { sorter.drop(row.key) }, { sorter.cancel(row.key) }, drag)
                },
                Alignment.Center,
            ) { Icon(Icons.Grip, null, Modifier.size(20.dp), Wubz.Dim) }
        }),
    )
}

private val REMOVE = Color(0xFFC8283C)
