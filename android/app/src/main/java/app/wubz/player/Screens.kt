package app.wubz.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun Chips(content: @Composable () -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
private fun Title(text: String) = Text(text, Modifier.padding(16.dp, 18.dp, 16.dp, 14.dp), Wubz.Text, fontSize = 27.sp, fontWeight = FontWeight.Bold)

@Composable
private fun Note(text: String) = Text(text, Modifier.padding(16.dp, 12.dp), Wubz.Dim, fontSize = 15.sp, lineHeight = 22.sp)

@Composable
private fun Small(text: String) = Text(text, Modifier.padding(16.dp, 4.dp), Wubz.Dim, fontSize = 14.sp, lineHeight = 20.sp)

@Composable
private fun Rows(state: LazyListState = rememberLazyListState(), content: LazyListScope.() -> Unit) =
    LazyColumn(Modifier.fillMaxSize(), state, contentPadding = PaddingValues(bottom = LocalBottomSpace.current), content = content)

fun songCount(n: Int) = if (n == 1) "1 song" else "$n songs"

private fun LazyListScope.songList(songs: List<Song>, from: String, numbered: Boolean = false, key: String = "") {
    itemsIndexed(songs, key = { _, s -> key + s.id }) { i, s ->
        val actions = LocalSongs.current
        SongRow(s, onClick = { actions.play(songs, s, from) }, index = if (numbered) i + 1 else null)
    }
}

private fun LazyListScope.carousel(title: String, songs: List<Song>) {
    if (songs.isEmpty()) return
    item(key = title) {
        val play = LocalSongs.current.play
        Heading(title)
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(songs, key = { it.id }) { s -> SongCard(s) { play(songs, s, title) } }
        }
    }
}

private fun LazyListScope.artistStrip(artists: List<Collection>, title: String = "Artists") {
    if (artists.isEmpty()) return
    item(key = title) {
        val open = LocalSongs.current.open
        Heading(title)
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(artists, key = { it.name }) { a ->
                Column(Modifier.width(112.dp).clickable { open(Page.Songs(a, "$title:${a.name}")) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Cover(a.songs[0], Modifier.morph("$title:${a.name}").size(112.dp).clip(CircleShape))
                    OneLine(a.name, size = 14, weight = FontWeight.Medium, modifier = Modifier.padding(top = 10.dp))
                    OneLine(songCount(a.songs.size), Wubz.Dim, 12, modifier = Modifier.padding(top = 2.dp))
                }
            }
        }
    }
}

@Composable
private fun PlayButtons(model: AppModel, songs: List<Song>, from: String, more: @Composable () -> Unit = {}) {
    Row(Modifier.padding(16.dp, 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        if (songs.isNotEmpty()) {
            Pill("Play", selected = true, icon = Icons.Play) { model.play(songs, songs[0], from) }
            Pill("Shuffle", icon = Icons.Shuffle) { model.shufflePlay(songs, from) }
        }
        more()
    }
}

// ---------- Home ----------

private fun greeting() = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 0..4 -> "Good night"
    in 5..11 -> "Good morning"
    in 12..17 -> "Good afternoon"
    else -> "Good evening"
}

@Composable
fun HomeScreen(model: AppModel, onSearch: () -> Unit) {
    val open = LocalSongs.current.open
    val recents by model.store.recents.collectAsStateWithLifecycle()
    val likes by model.store.likes.collectAsStateWithLifecycle()
    val saved by model.store.playlists.collectAsStateWithLifecycle()
    val mine = remember(likes, recents) { model.catalog.madeForYou((likes + recents).distinctBy { it.id }) }
    val hits = model.catalog.hits.songs
    var all by rememberSaveable { mutableStateOf(false) }
    val name = model.settings.name
    Rows {
        item {
            Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(greeting() + if (name.isBlank()) "" else ", $name", Modifier.weight(1f), Wubz.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconAction(Icons.Settings, "Settings", Wubz.Dim) { open(Page.Settings) }
            }
            Row(
                Modifier.padding(16.dp, 6.dp).fillMaxWidth().height(50.dp).clip(RoundedCornerShape(50)).background(Wubz.Raised)
                    .clickable(onClick = onSearch).padding(horizontal = 16.dp),
                Arrangement.spacedBy(12.dp),
                Alignment.CenterVertically,
            ) {
                Icon(Icons.Search, null, tint = Wubz.Dim)
                OneLine("Search songs, artists or paste a link", Wubz.Dim, 15)
            }
            model.update?.let { UpdateBar(it) { model.offering = true } }
        }
        item { Hero(model, hits) }
        item {
            Tiles(
                listOf(
                    iconTile("Liked songs", Icons.Heart) { open(Page.Liked) },
                    iconTile("History", Icons.Clock) { open(Page.History) },
                    iconTile("Import playlist", Icons.Import) { open(Page.Import) },
                ) + (saved + model.catalog.playlists).take(3).map { p -> TileInfo(p.name, { open(Page.Songs(p, "tile:${p.id}${p.name}")) }) { Mosaic(p.songs, Modifier.morph("tile:${p.id}${p.name}")) } },
            )
        }
        carousel("Continue listening", recents.take(20))
        carousel("Made for you", mine)
        item { Heading("All-time hits") { OneLine("Ranked by YouTube views", Wubz.Dim, 12) } }
        items((0 until if (all) hits.size else 12).toList(), key = { "hit-${hits[it].id}" }) { i -> HitRow(hits, i) }
        item { Box(Modifier.padding(16.dp, 12.dp)) { Pill(if (all) "Show less" else "Show all ${hits.size}") { all = !all } } }
        carousel("Biggest in Nepal", model.catalog.nepalHits.songs)
        artistStrip(model.catalog.artists.take(18))
    }
}

/** Tells that the website has a newer app. Android asks before it installs. */
@Composable
private fun UpdateBar(version: String, onClick: () -> Unit) {
    Row(
        Modifier.padding(16.dp, 6.dp).fillMaxWidth().clip(Wubz.Corner).background(Wubz.Surface).padding(16.dp, 12.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            OneLine("New version available", weight = FontWeight.Bold)
            Text("WUBZ $version. Your likes and playlists stay.", color = Wubz.Dim, fontSize = 13.sp)
        }
        Pill("Update", selected = true) { onClick() }
    }
}

@Composable
private fun Hero(model: AppModel, hits: List<Song>) {
    val top = hits[0]
    Box(Modifier.padding(16.dp, 10.dp, 16.dp, 16.dp).fillMaxWidth().height(290.dp).clip(RoundedCornerShape(20.dp)).background(Wubz.Surface)) {
        AsyncImage("https://i.ytimg.com/vi/${top.videoIds[0]}/maxresdefault.jpg", null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.15f), 1f to Color(0xFF080B14).copy(alpha = 0.95f))))
        Column(Modifier.align(Alignment.BottomStart).padding(8.dp, 14.dp)) {
            Text("All-time hits", Modifier.padding(horizontal = 16.dp), Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)
            Text(
                "The 100 most played songs on WUBZ. Number one is ${top.title}, with ${plays(top.views)}.",
                Modifier.padding(16.dp, 6.dp), Color.White.copy(alpha = 0.8f), fontSize = 15.sp, lineHeight = 21.sp,
            )
            PlayButtons(model, hits, "All-time hits")
        }
    }
}

/** One place in the all-time chart. */
@Composable
private fun HitRow(hits: List<Song>, i: Int) {
    val song = hits[i]
    val actions = LocalSongs.current
    val on = actions.currentId == song.id
    Row(
        Modifier.fillMaxWidth().clickable { actions.play(hits, song, "All-time hits") }.padding(start = 10.dp, end = 16.dp, top = 7.dp, bottom = 7.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        Text("${i + 1}", Modifier.width(36.dp), if (on) Wubz.AccentText else Wubz.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1)
        Cover(song, Modifier.size(50.dp))
        Column(Modifier.weight(1f)) {
            OneLine(song.title, if (on) Wubz.AccentText else Wubz.Text, weight = FontWeight.Medium)
            OneLine(song.artist, Wubz.Dim, 13, modifier = Modifier.padding(top = 2.dp))
        }
        OneLine(plays(song.views), Wubz.Dim, 12)
    }
}

// ---------- Discover ----------

@Composable
fun DiscoverScreen(model: AppModel) {
    val c = model.catalog
    val recents by model.store.recents.collectAsStateWithLifecycle()
    val fresh = remember { c.songs.shuffled(Random(99)).take(24) }
    LaunchedEffect(Unit) { model.loadFresh() }
    Rows {
        item {
            Title("Discover")
            val last = recents.firstOrNull()
            Tiles(
                listOf(iconTile("Surprise me", Icons.Radio) { model.radio(c.songs.random()) }) +
                    listOfNotNull(last).map { s -> TileInfo("Radio: ${s.title}", { model.radio(s) }) { Cover(s) } } +
                    c.artists.take(6).map { a -> TileInfo("${a.name} radio", { model.radio(a.songs[0]) }) { Cover(a.songs[0]) } },
            )
        }
        carousel("Fresh finds", fresh)
        carousel("Nepali discoveries", c.nepalHits.songs)
        carousel("Hindi hits", c.hindiHits)
        carousel("Global hits", c.globalHits)
        carousel("Hidden gems", c.gems)
        carousel("DJ remixes", model.remixes)
        for (f in model.fresh) carousel(f.title, f.songs)
        artistStrip(c.artists.take(40))
    }
}

// ---------- Search ----------

private enum class Show(val label: String) { All("All"), Songs("Songs"), Artists("Artists"), Playlists("Playlists"), YouTube("YouTube") }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(model: AppModel, focusNow: Boolean, onFocused: () -> Unit) {
    var show by rememberSaveable { mutableStateOf(Show.All) }
    val box = remember { FocusRequester() }
    LaunchedEffect(focusNow) {
        if (focusNow) {
            runCatching { box.requestFocus() }
            onFocused()
        }
    }
    BackHandler(model.query.isNotEmpty()) { model.search("") }
    Column(Modifier.fillMaxSize()) {
        Field(
            model.query, model::search, "Songs, artists, playlists or a link", Modifier.padding(16.dp, 10.dp).focusRequester(box),
            leading = Icons.Search, label = "Search", shape = RoundedCornerShape(50), onDone = { if (!isLink(model.query)) model.store.addSearch(model.query) },
        )
        Chips { for (s in Show.entries) Pill(s.label, s == show) { show = s } }
        if (model.query.isBlank()) SearchIdeas(model) else Results(model, show)
    }
}

private fun isLink(text: String) = "://" in text || Spotify.isLink(text)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchIdeas(model: AppModel) {
    val searches by model.store.searches.collectAsStateWithLifecycle()
    Rows {
        if (searches.isNotEmpty()) item {
            Heading("Recent searches") { TextButton("Clear", model.store::clearSearches) }
            FlowRow(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
                for (s in searches) Pill(s, icon = Icons.Clock, small = true) { model.search(s) }
            }
        }
        item {
            Heading("Popular artists")
            FlowRow(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
                for (a in model.catalog.artists.take(16)) Pill(a.name) { model.search(a.name) }
            }
        }
        item { Heading("Most played") }
        items(model.catalog.hits.songs.take(8), key = { it.id }) { s ->
            val play = LocalSongs.current.play
            SongRow(s, onClick = { play(model.catalog.hits.songs, s, "All-time hits") })
        }
    }
}

@Composable
private fun Results(model: AppModel, show: Show) {
    val q = model.query.trim()
    val actions = LocalSongs.current
    val focus = LocalFocusManager.current
    val saved by model.store.playlists.collectAsStateWithLifecycle()
    val link = isLink(q)
    fun want(s: Show) = !link && (show == Show.All || show == s)
    val words = q.lowercase().split(' ').filter { it.isNotBlank() }
    fun fits(name: String) = words.all { it in name.lowercase() }
    val here = remember(q) { model.catalog.search(q) }
    val songs = if (want(Show.Songs)) here.take(if (show == Show.All) 20 else 100) else emptyList()
    val artists = if (want(Show.Artists)) model.catalog.artists.filter { fits(it.name) }.take(12) else emptyList()
    val lists = if (want(Show.Playlists)) (saved + model.catalog.playlists).filter { fits(it.name) } else emptyList()
    val web = link || show == Show.All || show == Show.YouTube
    val known = remember(q) { here.map { it.id }.toSet() }
    val found = if (link) model.found else model.found.filter { it.id !in known }
    fun used(run: () -> Unit) {
        focus.clearFocus()
        if (!link) model.store.addSearch(q)
        run()
    }
    Rows {
        if (artists.isNotEmpty()) item {
            Box(Modifier.padding(top = 16.dp)) {
                Chips {
                    for (a in artists) Row(
                        Modifier.clip(RoundedCornerShape(50)).background(Wubz.Raised).clickable { used { actions.open(Page.Songs(a)) } }.padding(5.dp, 5.dp, 16.dp, 5.dp),
                        Arrangement.spacedBy(10.dp),
                        Alignment.CenterVertically,
                    ) {
                        Cover(a.songs[0], Modifier.size(34.dp).clip(CircleShape))
                        OneLine(a.name, size = 14, weight = FontWeight.Medium)
                    }
                }
            }
        }
        if (lists.isNotEmpty()) item {
            Heading("Playlists")
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                items(lists) { p -> "found:${p.id}${p.name}".let { key -> ListCard(p, Modifier.width(150.dp), key) { used { actions.open(Page.Songs(p, key)) } } } }
            }
        }
        if (songs.isNotEmpty()) {
            item { Heading("On WUBZ") }
            items(songs, key = { "here-${it.id}" }) { s -> SongRow(s, onClick = { used { actions.play(here, s, "Search: $q") } }) }
        }
        if (!web) {
            if (songs.isEmpty() && artists.isEmpty() && lists.isEmpty()) item { Note("Nothing on WUBZ matches “$q”.") }
            return@Rows
        }
        if (!Spotify.isLink(q)) item { Heading("From YouTube") }
        items(found, key = { "web-${it.id}" }) { s -> SongRow(s, onClick = { used { actions.play(found, s, "YouTube") } }) }
        item {
            LaunchedEffect(found.size) { model.moreResults() }
            when {
                model.searchFailed -> {
                    Note(
                        when {
                            Spotify.isLink(q) -> "Can’t open this Spotify link. If the playlist is private, make it public in Spotify and paste the link again."
                            link -> "This video is private, removed, or can’t be played here."
                            else -> "Can’t reach YouTube right now."
                        },
                    )
                    Box(Modifier.padding(horizontal = 16.dp)) { Pill("Try again", onClick = model::retrySearch) }
                }
                model.searching -> Note(if (Spotify.isLink(q)) "Reading the songs from Spotify…" else "Searching…")
                found.isEmpty() -> Note("YouTube has no match either.")
            }
        }
    }
}

// ---------- Library ----------

@Composable
private fun ListCard(list: Collection, modifier: Modifier, morph: String, onClick: () -> Unit) {
    Column(modifier.clip(Wubz.Corner).clickable(onClick = onClick)) {
        Mosaic(list.songs, Modifier.morph(morph).fillMaxWidth())
        OneLine(list.name, size = 14, weight = FontWeight.Medium, modifier = Modifier.padding(top = 10.dp))
        OneLine("${list.kind} · ${songCount(list.songs.size)}", Wubz.Dim, 13, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
fun LibraryScreen(model: AppModel) {
    val actions = LocalSongs.current
    val likes by model.store.likes.collectAsStateWithLifecycle()
    val recents by model.store.recents.collectAsStateWithLifecycle()
    val saved by model.store.playlists.collectAsStateWithLifecycle()
    var byName by rememberSaveable { mutableStateOf(false) }
    val lists = (saved + model.catalog.playlists).let { l -> if (byName) l.sortedBy { it.name.lowercase() } else l }
    val artists = remember(likes, recents) {
        val ids = (likes + recents).map { it.id }.toSet()
        model.catalog.artists.filter { a -> a.songs.any { it.id in ids } }.take(24)
    }
    Rows {
        item {
            Title("Your library")
            Tiles(
                listOf(
                    iconTile("Liked songs · ${likes.size}", Icons.Heart) { actions.open(Page.Liked) },
                    iconTile("Listening history", Icons.Clock) { actions.open(Page.History) },
                    iconTile("Queue", Icons.Play) { actions.open(Page.Queue) },
                    iconTile("Import playlist", Icons.Import) { actions.open(Page.Import) },
                ),
            )
            Heading("Playlists") { Pill(if (byName) "A to Z" else "Newest first") { byName = !byName } }
        }
        items((listOf<Collection?>(null) + lists).chunked(2)) { pair ->
            Row(Modifier.padding(16.dp, 0.dp, 16.dp, 18.dp), Arrangement.spacedBy(14.dp)) {
                for (p in pair) {
                    if (p != null) "card:${p.id}${p.name}".let { key -> ListCard(p, Modifier.weight(1f), key) { actions.open(Page.Songs(p, key)) } }
                    else Column(Modifier.weight(1f).clip(Wubz.Corner).clickable {
                        actions.sheet {
                            SheetTitle("New playlist")
                            NameForm("Create") { name -> actions.sheet(null); actions.open(Page.Songs(model.store.createPlaylist(name))) }
                        }
                    }) {
                        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(Wubz.Corner).background(Wubz.Surface), Alignment.Center) {
                            Icon(Icons.Plus, null, Modifier.size(36.dp), Wubz.AccentText)
                        }
                        OneLine("New playlist", size = 14, weight = FontWeight.Medium, modifier = Modifier.padding(top = 10.dp))
                    }
                }
                if (pair.size == 1) Box(Modifier.weight(1f))
            }
        }
        artistStrip(artists, "Artists you play")
    }
}

@Composable
private fun Top(title: String, onBack: () -> Unit) {
    Box(Modifier.padding(4.dp, 4.dp, 4.dp, 0.dp)) { IconAction(Icons.Back, "Back", onClick = onBack) }
    Text(title, Modifier.padding(16.dp, 4.dp, 16.dp, 10.dp), Wubz.Text, fontSize = 27.sp, fontWeight = FontWeight.Bold)
}

@Composable
fun LikedScreen(model: AppModel, onBack: () -> Unit) {
    val likes by model.store.likes.collectAsStateWithLifecycle()
    Rows {
        item {
            Top("Liked songs", onBack)
            if (likes.isEmpty()) Note("Songs you like are kept here. Use the heart on any song.") else PlayButtons(model, likes, "Liked songs")
        }
        songList(likes, "Liked songs")
    }
}

@Composable
fun HistoryScreen(model: AppModel, onBack: () -> Unit) {
    val history by model.store.history.collectAsStateWithLifecycle()
    val days = remember(history) {
        val name = SimpleDateFormat("EEEE, MMMM d", Locale.getDefault())
        history.groupBy { name.format(Date(it.at)) }.mapValues { (_, plays) -> plays.map { it.song }.distinctBy { it.id } }
    }
    Rows {
        item {
            Top("Listening history", onBack)
            if (days.isEmpty()) Note(if (model.settings.history) "Songs you play are listed here." else "History is off. You can turn it on in Settings.")
        }
        for ((day, songs) in days) {
            item(key = day) { Heading(day) }
            songList(songs, "History", key = day)
        }
    }
}

/** What plays next, in an order that can be changed. */
@Composable
fun rememberQueueSorter(model: AppModel, list: LazyListState): Sorter {
    val start = model.index + 1
    val next = remember(model.queue, start) { model.queue.drop(start) }
    return rememberSorter(list, next, model.settings.motion) { a, b -> model.moveInQueue(start + a, start + b) }
}

fun LazyListScope.queue(model: AppModel, sorter: Sorter) {
    val start = model.index + 1
    val next = model.queue.drop(start)
    item {
        val sheet = LocalSongs.current.sheet
        Heading("Next from ${model.from}") {
            if (model.queue.isNotEmpty()) TextButton("Save as playlist") {
                val songs = model.queue.drop(model.index).distinctBy { it.id }
                sheet { AddToPlaylist(model, songs) }
            }
        }
        if (next.isEmpty()) Small(if (model.settings.keepGoing) "The list ends here. Similar songs play after it." else "The list ends here.")
    }
    sortableSongs(sorter, ListActions({ model.jumpTo(start + it) }, { model.removeFromQueue(start + it) }, {}), handles = true)
}

@Composable
fun QueueScreen(model: AppModel, onBack: () -> Unit) {
    val now = model.song
    val state = rememberLazyListState()
    val sorter = rememberQueueSorter(model, state)
    Rows(state) {
        item {
            Top("Queue", onBack)
            if (now != null) {
                Heading("Playing now", Modifier.offset(y = (-14).dp))
                SongRow(now, onClick = {})
            }
        }
        queue(model, sorter)
    }
}

// ---------- Import ----------

@Composable
fun ImportScreen(model: AppModel, onBack: () -> Unit) {
    var link by rememberSaveable { mutableStateOf("") }
    var text by rememberSaveable { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun add(songs: String, name: String = "Imported playlist") {
        problem = if (model.importList(songs, name)) null else "No songs found in that. Write one song per line, like: Adele - Hello"
    }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val read = runCatching {
                withContext(Dispatchers.IO) {
                    val bytes = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                    require(bytes.size < 2_000_000)
                    val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
                    bytes.decodeToString() to (name?.substringBeforeLast('.')?.replace(Regex("[_-]+"), " ") ?: "Imported playlist")
                }
            }.getOrNull()
            if (read == null) problem = "Can’t read that file" else add(read.first, read.second)
        }
    }
    LaunchedEffect(link) { if (Spotify.isLink(link)) model.search(link) }
    Rows {
        item {
            Top("Import a playlist", onBack)
            Heading("From Spotify")
            Small("Paste a link to a public playlist, album or song. It is added to your library by itself.")
            Field(link, { link = it }, "https://open.spotify.com/playlist/…", Modifier.padding(16.dp, 10.dp), label = "Spotify link")
            when {
                link.isBlank() -> {}
                !Spotify.isLink(link) -> Small("That isn’t a Spotify playlist, album or song link.")
                model.searchFailed -> {
                    Small("Can’t open this Spotify link. If the playlist is private, make it public in Spotify and try again.")
                    Box(Modifier.padding(16.dp, 8.dp)) { Pill("Try again") { model.search(link) } }
                }
                model.searching -> Small("Reading the songs from Spotify…")
            }
            Heading("From a list")
            Small("Paste one song per line, like “Adele - Hello”, or open a CSV file of your playlist.")
            Field(text, { text = it }, "Adele - Hello\nSabin Rai - Komal Tyo Timro", Modifier.padding(16.dp, 10.dp), lines = 6, label = "Songs")
            problem?.let { Small(it) }
            Row(Modifier.padding(16.dp, 6.dp), Arrangement.spacedBy(10.dp)) {
                Pill("Add to my library", selected = true, icon = Icons.Plus) { add(text) }
                Pill("Open a file", icon = Icons.Import) { file.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel", "application/octet-stream")) }
            }
        }
    }
}

// ---------- one artist or playlist ----------

private enum class Order(val label: String) { Own("Playlist order"), Title("Title"), Artist("Artist"), Plays("Most played") }

@Composable
fun CollectionScreen(opened: Collection, model: AppModel, morph: String?, onBack: () -> Unit) {
    val saved by model.store.playlists.collectAsStateWithLifecycle()
    val actions = LocalSongs.current
    val context = LocalContext.current
    // The user's own lists change while they are open.
    val mine = if (opened.id.isEmpty()) null else saved.find { it.id == opened.id }
    val list = mine ?: opened
    var editing by rememberSaveable { mutableStateOf(false) }
    var order by rememberSaveable { mutableStateOf(Order.Own) }
    var find by rememberSaveable { mutableStateOf("") }
    val waiting = list.wanted.count { !it.done }
    val minutes = if (waiting > 0) 0 else list.songs.sumOf { it.duration } / 60
    val word = find.trim().lowercase()
    val shown = list.songs.filter { word in "${it.title} ${it.artist}".lowercase() }.let { l ->
        when (order) {
            Order.Own -> l
            Order.Title -> l.sortedBy { it.title.lowercase() }
            Order.Artist -> l.sortedBy { it.artist.lowercase() }
            Order.Plays -> l.sortedByDescending { it.views }
        }
    }
    fun copy(name: String) {
        val new = model.store.createPlaylist(name, list.songs)
        model.say("Saved as ${new.name}")
        actions.open(Page.Songs(new))
    }
    val state = rememberLazyListState()
    val sorter = rememberSorter(state, list.songs, model.settings.motion) { a, b -> if (mine != null) model.moveInPlaylist(mine.id, a, b) }
    Rows(state) {
        item {
            Box(Modifier.padding(4.dp, 4.dp, 4.dp, 0.dp)) { IconAction(Icons.Back, "Back", onClick = onBack) }
            Row(Modifier.padding(16.dp, 6.dp), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
                if (list.note == "Artist") Cover(list.songs[0], Modifier.morph(morph).size(112.dp).clip(CircleShape)) else Mosaic(list.songs, Modifier.morph(morph).size(112.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(list.name, color = Wubz.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold, lineHeight = 31.sp)
                    Text("${list.kind} · ${songCount(list.songs.size + waiting)}" + if (minutes > 0) " · $minutes min" else "", color = Wubz.Dim, fontSize = 14.sp)
                    if (list.about.isNotEmpty()) Text(list.about, color = Wubz.Dim, fontSize = 14.sp)
                }
            }
            PlayButtons(model, shown, list.name) {
                if (list.songs.isNotEmpty() && list.note != "Artist") IconAction(Icons.Share, "Share playlist", Wubz.Dim, 21) { share(context, list.name, model.shareLink(list)) }
                if (mine != null) IconAction(Icons.Trash, "Delete playlist", Wubz.Dim, 21) {
                    actions.sheet {
                        SheetTitle("Delete “${list.name}”?")
                        Small("The songs stay on WUBZ. Only this list goes.")
                        Row(Modifier.padding(20.dp, 10.dp), Arrangement.spacedBy(10.dp)) {
                            Pill("Delete", selected = true) { actions.sheet(null); model.store.removePlaylist(mine.id); onBack() }
                            Pill("Keep it") { actions.sheet(null) }
                        }
                    }
                }
            }
            Chips {
                if (mine != null) {
                    if (mine.fromSpotify) Pill(if (model.updating) "Updating…" else "Update from Spotify") { model.updateFromSpotify(mine) }
                    Pill(if (editing) "Done" else "Edit songs", editing) { editing = !editing; order = Order.Own; find = "" }
                    Pill("Name and description") { actions.sheet { Describe(model, mine) } }
                    Pill("Duplicate") { copy("${list.name} copy") }
                } else if (list.note != "Artist") Pill("Save a copy", icon = Icons.Plus, small = true) { copy(list.name) }
                else Pill("Artist radio", icon = Icons.Radio, small = true) { model.radio(list.songs[0]) }
                if (!editing && list.songs.size > 5) Pill(order.label) { order = Order.entries[(order.ordinal + 1) % Order.entries.size] }
            }
            if (!editing && list.songs.size > 5) Field(find, { find = it }, "Find in playlist", Modifier.padding(16.dp, 10.dp, 16.dp, 4.dp))
        }
        if (list.wanted.any { !it.done }) item { ImportProgress(model, list) }
        else if (list.fromSpotify && list.wanted.size == 100) item { Small("Spotify shows only the first 100 songs of a playlist. Add the rest from a list or CSV file.") }
        if (list.songs.isEmpty() && list.wanted.isEmpty()) item { Note("Nothing here yet. Open the menu on any song and choose “Add to playlist”.") }
        // The order can be changed while it is the playlist's own, and complete.
        if (mine != null && (editing || waiting == 0 && order == Order.Own && word.isEmpty())) {
            sortableSongs(
                sorter,
                ListActions(
                    play = { i -> mine.songs.getOrNull(i)?.let { actions.play(mine.songs, it, mine.name) } },
                    remove = { i -> model.removeFromPlaylist(mine.id, i) },
                    menu = { i -> mine.songs.getOrNull(i)?.let { s -> actions.sheet { SongMenu(model, s) { model.removeFromPlaylist(mine.id, i) } } } },
                ),
                handles = editing, numbered = !editing,
            )
        } else if (mine != null && waiting > 0 && order == Order.Own && word.isEmpty()) {
            // The whole list as it is on Spotify, also the songs that aren't found yet.
            itemsIndexed(rowsOf(mine), key = { _, r -> if (r is Song) r.id else "wanted-${(r as IndexedValue<*>).index}" }) { i, r ->
                if (r is Song) SongRow(r, { actions.play(mine.songs, r, mine.name) }, index = i + 1)
                else ((r as IndexedValue<*>).value as Wanted).track.let { WantedRow(it, i + 1, model.finding == it) { model.playWanted(mine, it) } }
            }
        } else songList(shown, list.name, numbered = true)
        val missing = list.wanted.filter { it.missing }.distinctBy { it.track }
        if (mine?.link != null && missing.isNotEmpty()) {
            item {
                Heading("Not found · ${missing.size}") { Pill("Try again") { model.retryMissing(mine.link) } }
                Small("WUBZ skips a song when it can’t be sure it is the same one.")
            }
            items(missing, key = { "missing-${it.track}" }) { w ->
                Row(Modifier.fillMaxWidth().padding(16.dp, 7.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        OneLine(w.track.title)
                        OneLine(w.track.artist, Wubz.Dim, 13)
                    }
                    Pill("Choose another") { actions.sheet { ChooseSong(model, w.track) { model.chooseSong(mine.link, w.track, it); actions.sheet(null) } } }
                }
            }
        }
    }
}

@Composable
private fun Describe(model: AppModel, list: Collection) {
    val close = LocalSongs.current.sheet
    var name by remember { mutableStateOf(list.name) }
    var about by remember { mutableStateOf(list.about) }
    SheetTitle("Name and description")
    Column(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(10.dp)) {
        Field(name, { name = it }, "Playlist name")
        Field(about, { about = it }, "Description", lines = 3)
        Pill("Save", selected = true) { model.store.describe(list.id, name, about); close(null) }
    }
}

/** The list's songs, with those still being looked for (an [IndexedValue] of [Wanted]) at their place between them. */
internal fun rowsOf(list: Collection): List<Any> {
    val here = list.songs.map { it.id }.toSet()
    val after = mutableMapOf<String?, MutableList<Any>>()
    var last: String? = null
    val passed = mutableSetOf<String>() // a song that is in the list twice stands where it came first
    for (w in list.wanted.withIndex()) {
        val id = w.value.song?.id
        if (id != null && id in here) {
            if (passed.add(id)) last = id
        } else if (!w.value.done) after.getOrPut(last) { mutableListOf() } += w
    }
    return after[null].orEmpty() + list.songs.flatMap { listOf<Any>(it) + after[it.id].orEmpty() }
}

/** A song of the pasted list that isn't found yet. A tap finds it first and plays it. */
@Composable
private fun WantedRow(track: SpotifyTrack, index: Int, busy: Boolean, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(enabled = !busy, onClick = onClick).padding(16.dp, 7.dp),
    Arrangement.spacedBy(12.dp),
    Alignment.CenterVertically,
) {
    Text("$index", Modifier.width(22.dp), Wubz.Dim, fontSize = 13.sp, textAlign = TextAlign.Center, maxLines = 1)
    Box(Modifier.size(50.dp).clip(Wubz.Corner).background(Wubz.Raised))
    Column(Modifier.weight(1f)) {
        OneLine(track.title, Wubz.Dim, weight = FontWeight.Medium)
        OneLine(if (busy) "Finding it…" else track.artist, Wubz.Dim, 13)
    }
}

/** How far an import is. */
@Composable
private fun ImportProgress(model: AppModel, list: Collection) {
    val done = list.wanted.count { it.done }
    val until = model.paused[list.link]
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(16.dp, 12.dp), Arrangement.spacedBy(8.dp)) {
        Text(
            if (until != null) "YouTube asked WUBZ to wait. It goes on by itself at ${android.text.format.DateFormat.getTimeFormat(context).format(until)}. $done of ${list.wanted.size} done."
            else "Getting the songs ready: $done of ${list.wanted.size} done.",
            color = Wubz.Dim, fontSize = 15.sp,
        )
        Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Wubz.Raised)) {
            Box(Modifier.fillMaxWidth(done.toFloat() / list.wanted.size).height(6.dp).background(Wubz.Highlight))
        }
        if (until != null) Pill("Try again") { model.findSongs(list.link!!) }
    }
}

/** Pick the song yourself when it wasn't found. */
@Composable
private fun ChooseSong(model: AppModel, track: SpotifyTrack, onPick: (Song) -> Unit) {
    var text by remember { mutableStateOf("${track.artist} ${track.title}".trim()) }
    var songs by remember { mutableStateOf<List<Song>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(text) {
        songs = null
        failed = false
        if (text.isBlank()) return@LaunchedEffect
        delay(500)
        songs = model.songsFor(text)
        failed = songs == null
    }
    SheetTitle("Find ${track.title}")
    Field(text, { text = it }, "Search", Modifier.padding(horizontal = 16.dp))
    for (s in songs.orEmpty()) Row(Modifier.fillMaxWidth().clickable { onPick(s) }.padding(20.dp, 7.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Cover(s, Modifier.size(46.dp))
        Column(Modifier.weight(1f)) {
            OneLine(s.title)
            OneLine(s.artist, Wubz.Dim, 13)
        }
    }
    val state = when {
        failed -> "Can’t reach YouTube right now. Try again."
        songs == null -> "Searching…"
        songs!!.isEmpty() -> "Nothing found. Try fewer words."
        else -> null
    }
    if (state != null) Small(state)
}
