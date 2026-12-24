package app.wubz.player

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlinx.coroutines.flow.collectLatest

/** Non-stop hooks: each song starts at its chorus and blends into the next. */
@Composable
fun RemixScreen(model: AppModel) {
    val party by Extras.party.collectAsStateWithLifecycle()
    val song = model.song
    val p = party
    if (p != null && song != null) OnAir(model, p, song) else Start(model)
}

@Composable
private fun Start(model: AppModel) {
    val likes by model.store.likes.collectAsStateWithLifecycle()
    val saved by model.store.playlists.collectAsStateWithLifecycle()
    val sources = buildList {
        add(model.catalog.hits)
        add(model.catalog.nepalHits)
        add(Collection("Everything", model.catalog.songs))
        if (likes.size > 1) add(Collection("Liked songs", likes))
        addAll((saved + model.catalog.playlists).filter { it.songs.isNotEmpty() })
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalBottomSpace.current)) {
        item {
            Column(Modifier.padding(16.dp, 20.dp, 16.dp, 8.dp)) {
                Text("Remix", color = Wubz.Text, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                Text("Only the best part of every song, mixed non-stop. Pick what to mix.", color = Wubz.Dim, fontSize = 15.sp)
            }
        }
        items(sources) { c ->
            Row(
                Modifier.padding(16.dp, 5.dp).fillMaxWidth().clip(Wubz.Corner).background(Wubz.Surface)
                    .clickable(onClickLabel = "Start") { Extras.startParty(c.songs, c.name) }.padding(12.dp),
                Arrangement.spacedBy(14.dp),
                Alignment.CenterVertically,
            ) {
                Cover(c.songs[0], Modifier.size(52.dp))
                Column(Modifier.weight(1f)) {
                    OneLine(c.name, size = 17, weight = FontWeight.Bold)
                    OneLine("${c.songs.size} songs", Wubz.Dim, 13)
                }
                androidx.compose.material3.Icon(Icons.Play, null, tint = Wubz.Text)
            }
        }
        item {
            val s = model.settings
            Box(Modifier.padding(top = 10.dp)) {
                Chips {
                    for (n in listOf(30, 45, 60, 90)) Pill("$n s each", s.remixSeconds.toInt() == n) { s.remixSeconds = n.toFloat() }
                    Pill("Drop sounds", s.dropSounds) { s.dropSounds = !s.dropSounds }
                }
            }
            Heading("DJ remixes")
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                items(model.remixes, key = { it.id }) { r -> SongCard(r) { model.play(model.remixes, r, "DJ remixes") } }
            }
        }
    }
}

@Composable
private fun OnAir(model: AppModel, party: Party, song: Song) {
    Column(Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = LocalBottomSpace.current)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                OneLine("Remix · ${party.from}", Wubz.Dim, 14)
                OneLine(song.title, size = 24, weight = FontWeight.Black)
                OneLine(song.artist, Wubz.Dim, 15)
            }
            val next = model.queue.getOrNull(model.index + 1)
            if (next != null) Drop(model)
        }
        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { LyricsPane(model, song, 30) }
        Bars()
        Chips { for (e in Effect.entries) Pill(e.label, model.settings.effect == e) { model.settings.apply(e) } }
        Row(Modifier.padding(top = 12.dp, bottom = 8.dp), Arrangement.spacedBy(10.dp)) {
            Pill("Drop next", selected = true, icon = Icons.Next, onClick = model::next)
            Pill("End remix", icon = Icons.Close) { Extras.stopParty() }
        }
    }
}

/** Counts down to the next song. */
@Composable
private fun Drop(model: AppModel) {
    val left = (model.duration() - rememberPosition(model)) / model.settings.speed
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("${ceil(left.coerceAtLeast(0.0)).toInt()}", color = Wubz.Text, fontSize = if (left < 10) 34.sp else 24.sp, fontWeight = FontWeight.Black)
        OneLine("to the drop", Wubz.Dim, 12)
    }
}

/** The logo's bars, moving with the music. */
@Composable
private fun Bars() {
    val levels = rememberLevels()
    val ink = Wubz.Highlight
    Canvas(Modifier.fillMaxWidth().height(56.dp).padding(bottom = 12.dp)) {
        val shown = levels.value
        val gap = 6.dp.toPx()
        val wide = (size.width - gap * (shown.size - 1)) / shown.size
        shown.forEachIndexed { i, level ->
            val h = size.height * level.coerceIn(0.06f, 1f)
            drawRoundRect(ink, Offset(i * (wide + gap), size.height - h), Size(wide, h), CornerRadius(4.dp.toPx()))
        }
    }
}

/** The loudness of each band, gliding with every picture the screen shows. Read it while drawing, so only the drawing repeats. */
@Composable
fun rememberLevels(): State<FloatArray> {
    val shown = remember { mutableStateOf(FloatArray(Levels.BARS)) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        // Stops when the app is out of sight, and then the sound engine stops measuring too.
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var before = 0L
            Extras.levels.collectLatest { goal ->
                do {
                    val far = withFrameNanos { time ->
                        // The first picture after a rest counts as one of 60 a second.
                        val passed = (time - before).let { if (it in 0..50_000_000) it else 16_000_000 }
                        val part = 1 - exp(-passed / 35e6f)
                        before = time
                        val now = shown.value
                        shown.value = FloatArray(goal.size) { now[it] + (goal[it] - now[it]) * part }
                        goal.indices.maxOf { abs(goal[it] - shown.value[it]) }
                    }
                } while (far > 0.004f)
            }
        }
    }
    return shown
}
