package app.wubz.player

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage

/** What songs and lists can do, wherever they are shown. */
class SongActions(
    /** Plays the list from this song on; the last part is the list's name. */
    val play: (List<Song>, Song, String) -> Unit,
    val menu: (Song) -> Unit,
    val open: (Page) -> Unit,
    /** Shows a sheet from the bottom of the screen; null closes it. */
    val sheet: (Sheet?) -> Unit,
    val currentId: String?,
    val likes: Set<String>,
    val compact: Boolean,
)

/** Lets a picture grow from one screen into the next. */
@OptIn(ExperimentalSharedTransitionApi::class)
class Morph(val shared: SharedTransitionScope, val visible: AnimatedVisibilityScope)

/** Null when animations are off. */
val LocalMorph = staticCompositionLocalOf<Morph?> { null }

/** Things with the same [key] on two screens turn into each other. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.morph(key: String?): Modifier {
    val m = LocalMorph.current
    if (m == null || key == null) return this
    return with(m.shared) {
        this@morph.sharedElement(rememberSharedContentState(key), m.visible, boundsTransform = { _, _ -> spring(0.86f, 380f) })
    }
}

typealias Sheet = @Composable ColumnScope.() -> Unit

val LocalSongs = staticCompositionLocalOf<SongActions> { error("No SongActions") }

@Composable
fun Cover(song: Song, modifier: Modifier = Modifier, large: Boolean = false) {
    Box(modifier.aspectRatio(1f).clip(Wubz.Corner).background(Wubz.Surface).clipToBounds()) {
        AsyncImage(
            model = if (large) song.largeCover else song.cover,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            // Large video thumbnails have black bars above and below: crop them off.
            modifier = Modifier.fillMaxSize().scale(if (large && song.art == null) 1.35f else 1f),
        )
    }
}

@Composable
fun OneLine(text: String, color: Color = Wubz.Text, size: Int = 15, weight: FontWeight = FontWeight.Normal, modifier: Modifier = Modifier) {
    Text(text, modifier, color, fontSize = size.sp, fontWeight = weight, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
fun Heading(text: String, modifier: Modifier = Modifier, side: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 30.dp, bottom = 12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), Wubz.Text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        side()
    }
}

/** A word that can be tapped, beside a heading. */
@Composable
fun TextButton(text: String, onClick: () -> Unit) =
    Text(text, Modifier.clip(Wubz.Corner).clickable(onClick = onClick).padding(8.dp, 6.dp), Wubz.Text, fontSize = 14.sp)

@Composable
fun IconAction(icon: ImageVector, label: String, tint: Color = Wubz.Text, size: Int = 24, onClick: () -> Unit) {
    IconButton(onClick) { Icon(icon, label, Modifier.size(size.dp), tint) }
}

@Composable
fun SongRow(
    song: Song, onClick: () -> Unit, modifier: Modifier = Modifier,
    playing: Boolean = LocalSongs.current.currentId == song.id,
    index: Int? = null, extra: (@Composable () -> Unit)? = null,
) {
    val songs = LocalSongs.current
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, end = 4.dp, top = if (songs.compact) 3.dp else 7.dp, bottom = if (songs.compact) 3.dp else 7.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        if (index != null) Text("$index", Modifier.width(22.dp), Wubz.Dim, fontSize = 13.sp, textAlign = TextAlign.Center, maxLines = 1)
        Box(Modifier.size(if (songs.compact) 40.dp else 50.dp)) {
            Cover(song)
            if (playing) NowPlaying()
        }
        Column(Modifier.weight(1f)) {
            OneLine(song.title, if (playing) Wubz.AccentText else Wubz.Text, weight = FontWeight.Medium)
            Row(Modifier.padding(top = 2.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
                if (song.id in songs.likes) Icon(Icons.Heart, "Liked", Modifier.size(12.dp), Wubz.Text)
                if (song.id.startsWith("yt-")) {
                    Text("YouTube", Modifier.clip(RoundedCornerShape(4.dp)).background(Wubz.Raised).padding(horizontal = 5.dp, vertical = 1.dp), Wubz.Text, fontSize = 10.sp, maxLines = 1)
                }
                OneLine(song.artist, Wubz.Dim, 13)
            }
        }
        if (extra != null) extra() else IconAction(Icons.More, "More options for ${song.title}", Wubz.Dim) { songs.menu(song) }
    }
}

@Composable
fun SongCard(song: Song, onClick: () -> Unit) {
    val playing = LocalSongs.current.currentId == song.id
    Column(Modifier.width(150.dp).clip(Wubz.Corner).clickable(onClick = onClick)) {
        Box {
            Cover(song, large = true)
            if (playing) NowPlaying()
        }
        OneLine(song.title, if (playing) Wubz.AccentText else Wubz.Text, 14, FontWeight.Medium, Modifier.padding(top = 10.dp))
        OneLine(song.artist, Wubz.Dim, 13, modifier = Modifier.padding(top = 2.dp))
    }
}

/** A list's first four covers. */
@Composable
fun Mosaic(songs: List<Song>, modifier: Modifier = Modifier) {
    Column(modifier.aspectRatio(1f).clip(Wubz.Corner).background(Wubz.Surface)) {
        for (row in 0..1) Row(Modifier.weight(1f)) {
            for (i in 0..1) Box(Modifier.weight(1f).fillMaxHeight()) {
                songs.getOrNull(row * 2 + i)?.let { AsyncImage(it.cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
        }
    }
}

/** A shortcut: a picture or icon beside a name. */
@Composable
fun Tile(label: String, modifier: Modifier, onClick: () -> Unit, picture: @Composable () -> Unit) {
    Row(modifier.height(60.dp).clip(Wubz.Corner).background(Wubz.Surface).clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(60.dp).background(Wubz.Raised), Alignment.Center) { picture() }
        Text(
            label, Modifier.padding(horizontal = 14.dp), Wubz.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 18.sp,
        )
    }
}

class TileInfo(val label: String, val onClick: () -> Unit, val picture: @Composable () -> Unit)

fun iconTile(label: String, icon: ImageVector, onClick: () -> Unit) = TileInfo(label, onClick) { Icon(icon, null, tint = Wubz.AccentText) }

/** Two tiles to a row. */
@Composable
fun Tiles(tiles: List<TileInfo>) {
    Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(10.dp)) {
        for (pair in tiles.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (t in pair) Tile(t.label, Modifier.weight(1f), t.onClick, t.picture)
            if (pair.size == 1) Box(Modifier.weight(1f))
        }
    }
}

/** A box to type in. */
@Composable
fun Field(
    value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier,
    lines: Int = 1, leading: ImageVector? = null, label: String = hint, shape: Shape = Wubz.Corner, onDone: () -> Unit = {},
) {
    val focus = LocalFocusManager.current
    Row(
        modifier.heightIn(min = 50.dp).clip(shape).background(Wubz.Raised).padding(start = 16.dp, end = if (leading == null) 16.dp else 2.dp),
        Arrangement.spacedBy(12.dp),
        if (lines > 1) Alignment.Top else Alignment.CenterVertically,
    ) {
        if (leading != null) Icon(leading, null, tint = Wubz.Dim)
        Box(Modifier.weight(1f).padding(vertical = if (lines > 1) 14.dp else 0.dp), if (lines > 1) Alignment.TopStart else Alignment.CenterStart) {
            if (value.isEmpty()) Text(hint, color = Wubz.Dim, fontSize = 16.sp, maxLines = lines, overflow = TextOverflow.Ellipsis)
            BasicTextField(
                value, onChange, Modifier.fillMaxWidth().semantics { contentDescription = label },
                textStyle = LocalTextStyle.current.copy(color = Wubz.Text, fontSize = 16.sp),
                cursorBrush = SolidColor(Wubz.Highlight),
                singleLine = lines == 1, minLines = lines, maxLines = maxOf(1, lines * 2),
                keyboardOptions = if (lines == 1) KeyboardOptions(imeAction = if (leading != null) ImeAction.Search else ImeAction.Done) else KeyboardOptions.Default,
                keyboardActions = KeyboardActions(onAny = { focus.clearFocus(); onDone() }),
            )
        }
        if (leading != null && value.isNotEmpty()) IconAction(Icons.Close, "Clear", Wubz.Dim, 20) { onChange("") }
    }
}

/** The website's slider: a thin line and a round handle. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Line(value: Float, onChange: (Float) -> Unit, range: ClosedFloatingPointRange<Float>, label: String, modifier: Modifier = Modifier, onDone: (() -> Unit)? = null) {
    val part = ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
    Slider(
        value, onChange, modifier.semantics { contentDescription = label }, onValueChangeFinished = onDone, valueRange = range,
        thumb = { Box(Modifier.size(16.dp).background(if (Wubz.palette.dark) Color.White else Wubz.Highlight, CircleShape)) },
        track = {
            Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Wubz.Line)) {
                Box(Modifier.fillMaxWidth(part).fillMaxHeight().background(Wubz.Highlight))
            }
        },
    )
}

/** The name of a sheet, above what it holds. */
@Composable
fun SheetTitle(text: String) = Text(text, Modifier.padding(20.dp, 0.dp, 20.dp, 12.dp), Wubz.Text, fontSize = 19.sp, fontWeight = FontWeight.Bold)

@Composable
fun SheetRow(label: String, icon: ImageVector? = null, note: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onClick).padding(horizontal = 20.dp),
        Arrangement.spacedBy(16.dp),
        Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(22.dp), Wubz.Text)
        OneLine(label, size = 16, modifier = Modifier.weight(1f))
        if (note != null) OneLine(note, Wubz.Dim, 13)
    }
}

/** Asks for a name, for a new playlist. */
@Composable
fun NameForm(action: String, onDone: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    fun done() { if (name.isNotBlank()) onDone(name) }
    Row(Modifier.padding(20.dp, 0.dp, 20.dp, 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Field(name, { name = it }, "Playlist name", Modifier.weight(1f), onDone = ::done)
        Pill(action, selected = true, onClick = ::done)
    }
}

@Composable
fun AddToPlaylist(model: AppModel, songs: List<Song>) {
    val lists by model.store.playlists.collectAsStateWithLifecycle()
    val close = LocalSongs.current.sheet
    SheetTitle("Add to playlist")
    NameForm("Create") {
        model.say("Added to ${model.store.createPlaylist(it, songs).name}")
        close(null)
    }
    for (p in lists) SheetRow(p.name, Icons.Plus, "${p.songs.size}") {
        model.say(if (model.store.addTo(p.id, songs)) "Added to ${p.name}" else "Already in ${p.name}")
        close(null)
    }
}

/** Songs that can be dragged into a new order by their handle, or taken out. */
fun LazyListScope.sortableSongs(songs: List<Song>, play: (Int) -> Unit, onMove: (Int, Int) -> Unit, onRemove: (Int) -> Unit) {
    // A queue can hold a song twice.
    val seen = mutableMapOf<String, Int>()
    val keys = songs.map { s -> "sort-${s.id}-${seen.merge(s.id, 1, Int::plus)}" }
    items(songs.size, key = { keys[it] }) { i ->
        val song = songs[i]
        val at by rememberUpdatedState(i)
        val last by rememberUpdatedState(songs.lastIndex)
        val move by rememberUpdatedState(onMove)
        var height by remember { mutableIntStateOf(1) }
        var dy by remember { mutableFloatStateOf(0f) }
        var held by remember { mutableStateOf(false) }
        SongRow(
            song, onClick = { play(i) },
            Modifier.zIndex(if (held) 1f else 0f).graphicsLayer { translationY = dy }
                .background(if (held) Wubz.Raised else Color.Transparent).onSizeChanged { height = it.height },
        ) {
            IconAction(Icons.Close, "Remove ${song.title}", Wubz.Dim, 18) { onRemove(i) }
            Box(
                Modifier.size(36.dp, 48.dp).semantics(mergeDescendants = true) {
                    contentDescription = "Move ${song.title}"
                    customActions = listOf(
                        CustomAccessibilityAction("Move up") { if (at > 0) move(at, at - 1); true },
                        CustomAccessibilityAction("Move down") { if (at < last) move(at, at + 1); true },
                    )
                }.pointerInput(Unit) {
                    detectDragGestures(onDragStart = { held = true }, onDragEnd = { held = false; dy = 0f }, onDragCancel = { held = false; dy = 0f }) { change, by ->
                        change.consume()
                        dy += by.y
                        if (dy > height / 2 && at < last) { move(at, at + 1); dy -= height }
                        else if (dy < -height / 2 && at > 0) { move(at, at - 1); dy += height }
                    }
                },
                Alignment.Center,
            ) { Icon(Icons.Grip, null, Modifier.size(20.dp), Wubz.Dim) }
        }
    }
}

/** Sends a link to another app. */
fun share(context: Context, title: String, url: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url).putExtra(Intent.EXTRA_SUBJECT, title)
    context.startActivity(Intent.createChooser(send, title))
}

@Composable
fun Pill(text: String, selected: Boolean = false, icon: ImageVector? = null, small: Boolean = icon == null, onClick: () -> Unit) {
    val back = if (selected) Wubz.Highlight else Wubz.Raised
    val ink = if (selected) Wubz.OnAccent else Wubz.Text
    Row(
        Modifier.height(if (small) 38.dp else 46.dp).clip(RoundedCornerShape(50)).background(back)
            .clickable(onClick = onClick).padding(horizontal = if (small) 16.dp else 20.dp),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(if (small) 16.dp else 20.dp), ink)
        Text(text, color = ink, fontSize = if (small) 14.sp else 15.sp, fontWeight = if (small) FontWeight.Medium else FontWeight.Bold, maxLines = 1)
    }
}

/** Marks the cover of the song that is on. */
@Composable
private fun NowPlaying() {
    Row(
        Modifier.fillMaxSize().clip(Wubz.Corner).background(Color.Black.copy(alpha = 0.5f)),
        Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
        Alignment.CenterVertically,
    ) {
        for (h in listOf(12, 20, 15)) Box(Modifier.size(4.dp, h.dp).background(Color.White, RoundedCornerShape(2.dp)))
    }
}

/** A glass sheet that slides up over the screen. Tap outside or press back to close it. */
@Composable
fun GlassSheet(open: Boolean, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    AnimatedVisibility(open, enter = fadeIn(), exit = fadeOut()) {
        BackHandler(onBack = onClose)
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))
                .clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Close", onClick = onClose),
            Alignment.BottomCenter,
        ) {
            Column(
                Modifier.animateEnterExit(enter = slideInVertically { it }, exit = slideOutVertically { it })
                    .imePadding().padding(10.dp).navigationBarsPadding().widthIn(max = 560.dp).fillMaxWidth().glass()
                    .clickable(remember { MutableInteractionSource() }, null) {}
                    .verticalScroll(rememberScrollState()).padding(vertical = 18.dp),
                content = content,
            )
        }
    }
}

@Composable
fun SongMenu(model: AppModel, song: Song) {
    val songs = LocalSongs.current
    val context = LocalContext.current
    val liked = song.id in songs.likes
    fun done(run: () -> Unit): () -> Unit = { songs.sheet(null); run() }
    Row(Modifier.padding(20.dp, 0.dp, 20.dp, 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Cover(song, Modifier.size(50.dp))
        Column(Modifier.weight(1f)) {
            OneLine(song.title, weight = FontWeight.Bold)
            OneLine(song.artist, Wubz.Dim, 13)
        }
    }
    SheetRow("Play next", Icons.PlayNext, onClick = done { model.playNext(song); model.say("Plays next") })
    SheetRow("Add to queue", Icons.Plus, onClick = done { model.addToQueue(song); model.say("Added to queue") })
    SheetRow("Add to playlist", Icons.Queue) { songs.sheet { AddToPlaylist(model, listOf(song)) } }
    SheetRow("Start song radio", Icons.Radio, onClick = done { model.radio(song) })
    SheetRow(if (liked) "Remove from liked" else "Like", if (liked) Icons.Heart else Icons.HeartLine, onClick = done { model.store.toggleLike(song) })
    model.artist(song)?.let { a -> SheetRow("Go to artist", Icons.Library, onClick = done { songs.open(Page.Songs(a)) }) }
    SheetRow("Share", Icons.Share, onClick = done { share(context, song.title, "https://youtu.be/${song.videoIds[0]}") })
}
