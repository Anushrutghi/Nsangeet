package app.wubz.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class Pane { Cover, UpNext, Lyrics }

@Composable
fun PlayerScreen(model: AppModel, liked: Boolean, onClose: () -> Unit) {
    val song = model.song ?: return
    val open = LocalSongs.current.open
    var pane by rememberSaveable { mutableStateOf(Pane.Cover) }
    Column(
        // Takes every touch, so nothing behind it is pressed.
        Modifier.fillMaxSize().background(Wubz.Background).clickable(null, null) {}.systemBarsPadding(),
    ) {
        Row(Modifier.fillMaxWidth().padding(8.dp), Arrangement.SpaceBetween) {
            IconAction(Icons.Down, "Close player", size = 30, onClick = onClose)
            IconAction(Icons.Heart, if (liked) "Unlike" else "Like", if (liked) Wubz.Accent else Wubz.Dim) { model.store.toggleLike(song) }
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp), Alignment.Center) {
            when (pane) {
                Pane.Cover -> BoxWithConstraints(Modifier.fillMaxSize(), Alignment.Center) {
                    Cover(song, Modifier.size(minOf(maxWidth, maxHeight, 460.dp)), large = true)
                }
                Pane.UpNext -> UpNext(model)
                Pane.Lyrics -> LyricsPane(model, song)
            }
        }
        Column(Modifier.padding(24.dp, 16.dp, 24.dp, 0.dp)) {
            Text(
                song.title, color = Wubz.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            val artist = model.catalog.artists.find { it.name == song.mainArtist }
            OneLine(song.artist, Wubz.Dim, 16, modifier = Modifier.clickable(artist != null) { artist?.let(open) }.padding(vertical = 4.dp))
            model.problem?.let { Text(it, color = Wubz.Accent, fontSize = 14.sp) }
            SeekBar(model)
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                IconAction(Icons.Shuffle, "Shuffle what’s next", Wubz.Dim, onClick = model::shuffleUpcoming)
                IconAction(Icons.Previous, "Previous", size = 36, onClick = model::previous)
                Box(Modifier.size(68.dp).clip(CircleShape).background(Wubz.Accent).clickable(onClick = model::toggle), Alignment.Center) {
                    PlayPause(model, 36, Wubz.OnAccent)
                }
                IconAction(Icons.Next, "Next", size = 36, onClick = model::next)
                val (icon, label) = when (model.repeat) {
                    Player.REPEAT_MODE_ONE -> Icons.RepeatOne to "Repeating this song"
                    Player.REPEAT_MODE_ALL -> Icons.Repeat to "Repeating the queue"
                    else -> Icons.Repeat to "Repeat is off"
                }
                IconAction(icon, label, if (model.repeat == Player.REPEAT_MODE_OFF) Wubz.Dim else Wubz.Accent, onClick = model::cycleRepeat)
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.Center) {
                for ((p, name) in listOf(Pane.UpNext to "Up next", Pane.Lyrics to "Lyrics")) {
                    Box(
                        Modifier.height(52.dp).clip(Wubz.Corner).clickable { pane = if (pane == p) Pane.Cover else p }.padding(horizontal = 24.dp),
                        Alignment.Center,
                    ) {
                        Text(name, color = if (pane == p) Wubz.Accent else Wubz.Dim, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
private fun SeekBar(model: AppModel) {
    val position = rememberPosition(model)
    val duration = model.duration().coerceAtLeast(1.0)
    var drag by remember { mutableStateOf<Float?>(null) }
    val shown = drag ?: position.toFloat().coerceIn(0f, duration.toFloat())
    Slider(
        shown,
        onValueChange = { drag = it },
        onValueChangeFinished = {
            drag?.let { model.seek(it.toDouble()) }
            drag = null
        },
        modifier = Modifier.semantics { contentDescription = "Seek" },
        valueRange = 0f..duration.toFloat(),
        colors = SliderDefaults.colors(thumbColor = Wubz.Text, activeTrackColor = Wubz.Accent, inactiveTrackColor = Wubz.Line),
    )
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), Arrangement.SpaceBetween) {
        OneLine(clock(shown.toDouble()), Wubz.Dim, 12)
        OneLine(clock(duration), Wubz.Dim, 12)
    }
}

private fun clock(seconds: Double) = String.format(Locale.ROOT, "%d:%02d", seconds.toInt() / 60, seconds.toInt() % 60)

@Composable
private fun UpNext(model: AppModel) {
    val state = rememberLazyListState(model.index)
    LazyColumn(Modifier.fillMaxSize(), state) {
        itemsIndexed(model.queue) { i, s ->
            SongRow(s, onClick = { model.jumpTo(i) }, playing = i == model.index)
        }
    }
}

private sealed interface Words {
    data object Loading : Words
    data object None : Words
    data object Offline : Words
    data class Ready(val lyrics: Lyrics) : Words
}

@Composable
private fun LyricsPane(model: AppModel, song: Song) {
    val words by produceState<Words>(Words.Loading, song.id) {
        value = Words.Loading
        value = try {
            withContext(Dispatchers.IO) { model.lyrics.get(song) }?.let { Words.Ready(it) } ?: Words.None
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Words.Offline
        }
    }
    when (val w = words) {
        Words.Loading -> Text("Finding lyrics…", color = Wubz.Dim)
        Words.None -> Text("No lyrics for this song", color = Wubz.Dim)
        Words.Offline -> Text("Can’t load lyrics right now", color = Wubz.Dim)
        is Words.Ready -> if (w.lyrics.lines.isEmpty()) PlainLyrics(w.lyrics.plain) else TimedLyrics(model, song, w.lyrics)
    }
}

@Composable
private fun PlainLyrics(text: String) {
    val lines = remember(text) { text.lines() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 24.dp)) {
        itemsIndexed(lines) { _, l -> Text(l, Modifier.padding(vertical = 3.dp), Wubz.Text, 17.sp) }
    }
}

@Composable
private fun TimedLyrics(model: AppModel, song: Song, lyrics: Lyrics) {
    val shift = lyrics.shift(song, model.duration())
    val active = lyrics.lineAt(rememberPosition(model) - shift)
    val state = rememberLazyListState()
    val dragging by state.interactionSource.collectIsDraggedAsState()
    var touchedAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(dragging) { touchedAt = if (dragging) Long.MAX_VALUE else if (touchedAt > 0) System.currentTimeMillis() else 0 }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val third = constraints.maxHeight / 3
        // Follow the song, but leave the list alone just after it was scrolled by hand.
        LaunchedEffect(active) {
            if (active >= 0 && System.currentTimeMillis() - touchedAt > 4000) state.animateScrollToItem(active, -third)
        }
        LazyColumn(Modifier.fillMaxSize(), state, PaddingValues(top = 24.dp, bottom = maxHeight / 2)) {
            itemsIndexed(lyrics.lines) { i, l ->
                Text(
                    l.text,
                    Modifier.fillMaxWidth().clickable { model.seek(l.time + shift) }.padding(vertical = 8.dp),
                    if (i == active) Wubz.Text else Wubz.Dim.copy(alpha = 0.6f),
                    22.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 30.sp,
                )
            }
        }
    }
}
