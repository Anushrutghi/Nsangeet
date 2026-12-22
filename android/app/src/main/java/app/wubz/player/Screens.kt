package app.wubz.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import kotlin.random.Random

@Composable
fun Chips(content: @Composable () -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
private fun Note(text: String) = Text(text, Modifier.padding(16.dp, 24.dp), Wubz.Dim, fontSize = 15.sp)

// ---------- Home ----------

@Composable
fun HomeScreen(model: AppModel, onSettings: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            SearchBar(model.query, model::search, Modifier.weight(1f))
            IconAction(Icons.Settings, "Settings", onClick = onSettings)
        }
        BackHandler(model.query.isNotEmpty()) { model.search("") }
        if (model.query.isBlank()) Browse(model) else ResultList(model)
    }
}

@Composable
private fun Browse(model: AppModel) {
    val recents by model.store.recents.collectAsStateWithLifecycle()
    // A new mix each time the app opens, the same one while it stays open.
    val seed = rememberSaveable { Random.nextInt() }
    val discover = remember(seed) { model.catalog.songs.shuffled(Random(seed)).take(24) }
    var all by rememberSaveable { mutableStateOf(false) }
    val hits = model.catalog.hits.songs
    LaunchedEffect(Unit) { model.loadFresh() }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 2.dp, bottom = LocalBottomSpace.current)) {
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text("All-time hits", color = Wubz.Text, fontSize = 40.sp, fontWeight = FontWeight.Black, letterSpacing = (-1).sp)
                Text("The 100 most played songs on WUBZ, ranked by YouTube views.", color = Wubz.Dim, fontSize = 15.sp)
            }
            PlayButtons(model, hits)
        }
        item {
            Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp)) {
                TopHit(hits, 0, Modifier.fillMaxWidth().aspectRatio(1.6f))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TopHit(hits, 1, Modifier.weight(1f).aspectRatio(1f))
                    TopHit(hits, 2, Modifier.weight(1f).aspectRatio(1f))
                }
            }
        }
        item { Box(Modifier.height(10.dp)) }
        items((3 until if (all) hits.size else 10).toList(), key = { "hit-${hits[it].id}" }) { i -> HitRow(hits, i) }
        item { Box(Modifier.padding(16.dp, 10.dp)) { Pill(if (all) "Show less" else "Show all ${hits.size}") { all = !all } } }

        if (recents.isNotEmpty()) shelf("Listen again", recents.take(20))
        for (f in model.fresh) shelf(f.title, f.songs)
        item { Playlists(model) }
        shelf("Biggest in Nepal", model.catalog.nepalHits.songs)
        item {
            val open = LocalSongs.current.open
            Heading("Artists")
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                items(model.catalog.artists.take(18), key = { it.name }) { a ->
                    Column(Modifier.width(104.dp).clickable { open(a) }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Cover(a.songs[0], Modifier.size(104.dp).clip(CircleShape))
                        OneLine(a.name, size = 14, modifier = Modifier.padding(top = 8.dp))
                        OneLine(songCount(a.songs.size), Wubz.Dim, 12)
                    }
                }
            }
        }
        shelf("Discover", discover)
    }
}

/** One of the three biggest songs: its cover fills the card. */
@Composable
private fun TopHit(hits: List<Song>, i: Int, modifier: Modifier) {
    val song = hits[i]
    val actions = LocalSongs.current
    Box(modifier.clip(RoundedCornerShape(20.dp)).background(Wubz.Surface).clickable { actions.play(hits, song) }) {
        AsyncImage(
            song.largeCover, null, Modifier.fillMaxSize().scale(if (song.art == null) 1.35f else 1f), contentScale = ContentScale.Crop,
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.25f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f))))
        Text("${i + 1}", Modifier.padding(start = 14.dp), Color.White, fontSize = 60.sp, fontWeight = FontWeight.Black)
        Column(Modifier.align(Alignment.BottomStart).padding(14.dp, 12.dp)) {
            OneLine(song.title, Color.White, 18, FontWeight.Bold)
            OneLine(song.artist, Color.White.copy(alpha = 0.78f), 13)
            OneLine(plays(song.views), Color.White.copy(alpha = 0.78f), 12)
        }
    }
}

@Composable
private fun HitRow(hits: List<Song>, i: Int) {
    val song = hits[i]
    val actions = LocalSongs.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            "${i + 1}", Modifier.padding(start = 8.dp).width(40.dp), Wubz.Text,
            fontSize = 20.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center,
        )
        SongRow(song, onClick = { actions.play(hits, song) }, Modifier.weight(1f), note = plays(song.views))
    }
}

private fun songCount(n: Int) = if (n == 1) "1 song" else "$n songs"

private fun LazyListScope.songList(songs: List<Song>) {
    items(songs, key = { it.id }) { s ->
        val actions = LocalSongs.current
        SongRow(s, onClick = { actions.play(songs, s) })
    }
}

private fun LazyListScope.shelf(title: String, songs: List<Song>) = item(key = title) {
    val play = LocalSongs.current.play
    Heading(title)
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items(songs, key = { it.id }) { s -> SongCard(s) { play(songs, s) } }
    }
}

@Composable
private fun Playlists(model: AppModel) {
    val open = LocalSongs.current.open
    val saved by model.store.playlists.collectAsStateWithLifecycle()
    Heading("Your playlists")
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items(saved + model.catalog.playlists) { p ->
            Column(Modifier.width(148.dp).clickable { open(p) }) {
                Cover(p.songs[0], large = true)
                OneLine(p.name, weight = FontWeight.Medium, modifier = Modifier.padding(top = 8.dp))
                OneLine(songCount(p.songs.size), Wubz.Dim, 13)
            }
        }
    }
}

// ---------- Search ----------

@Composable
private fun SearchBar(query: String, onQuery: (String) -> Unit, modifier: Modifier = Modifier) {
    val focus = LocalFocusManager.current
    Row(
        modifier.height(50.dp).clip(RoundedCornerShape(50)).background(Wubz.Raised).padding(start = 16.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        Icon(Icons.Search, null, tint = Wubz.Dim)
        Box(Modifier.weight(1f), Alignment.CenterStart) {
            if (query.isEmpty()) OneLine("Search or paste a Spotify link", Wubz.Dim, 16)
            BasicTextField(
                query, onQuery, Modifier.fillMaxWidth().semantics { contentDescription = "Search" },
                textStyle = TextStyle(Wubz.Text, 16.sp),
                cursorBrush = SolidColor(Wubz.Text),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            )
        }
        if (query.isNotEmpty()) IconAction(Icons.Close, "Clear", Wubz.Dim, 20) { onQuery("") }
    }
}

@Composable
private fun ResultList(model: AppModel) {
    val songs = model.found
    val actions = LocalSongs.current
    val focus = LocalFocusManager.current
    val spotify = model.spotifyName
    LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = PaddingValues(bottom = LocalBottomSpace.current)) {
        if (spotify != null && songs.isNotEmpty()) {
            item {
                Heading(spotify)
                Row(Modifier.padding(16.dp, 4.dp), Arrangement.spacedBy(10.dp)) {
                    Pill("Play", selected = true, icon = Icons.Play) { model.play(songs, songs[0]) }
                    if (!model.searching) {
                        val saved = model.store.playlists.collectAsStateWithLifecycle().value.any { it.name == spotify }
                        Pill(if (saved) "Saved" else "Save playlist") { model.store.savePlaylist(Collection(spotify, songs)) }
                    }
                }
            }
        }
        items(songs, key = { it.id }) { s -> SongRow(s, onClick = { focus.clearFocus(); actions.play(songs, s) }) }
        item {
            LaunchedEffect(songs.size) { model.moreResults() }
            when {
                model.searchFailed -> Column {
                    Note(if (Spotify.isLink(model.query)) "Can’t open this Spotify link. Is it public?" else "Can’t search right now. Check your connection.")
                    Box(Modifier.padding(horizontal = 16.dp)) { Pill("Try again", onClick = model::retrySearch) }
                }
                model.searching -> Note(if (spotify != null) "Finding these songs…" else "Searching…")
                songs.isEmpty() -> Note("Nothing found for “${model.query}”")
            }
        }
    }
}

// ---------- Library ----------

@Composable
fun LibraryScreen(model: AppModel) {
    val likes by model.store.likes.collectAsStateWithLifecycle()
    val recents by model.store.recents.collectAsStateWithLifecycle()
    var showLiked by rememberSaveable { mutableStateOf(true) }
    val list = if (showLiked) likes else recents
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalBottomSpace.current)) {
        item { Playlists(model) }
        item {
            Box(Modifier.padding(top = 24.dp, bottom = 8.dp)) {
                Chips {
                    Pill("Liked · ${likes.size}", showLiked) { showLiked = true }
                    Pill("Recently played", !showLiked) { showLiked = false }
                }
            }
        }
        if (list.isEmpty()) {
            item { Note(if (showLiked) "Songs you like show up here." else "Songs you play show up here.") }
        } else {
            item { PlayButtons(model, list) }
            songList(list)
        }
    }
}

@Composable
private fun PlayButtons(model: AppModel, songs: List<Song>) {
    Row(Modifier.padding(16.dp, 10.dp), Arrangement.spacedBy(10.dp)) {
        Pill("Play", selected = true, icon = Icons.Play) { model.play(songs, songs[0]) }
        Pill("Shuffle", icon = Icons.Shuffle) { model.shufflePlay(songs) }
    }
}

// ---------- Artist or playlist ----------

@Composable
fun CollectionScreen(collection: Collection, model: AppModel, onBack: () -> Unit) {
    val saved by model.store.playlists.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalBottomSpace.current)) {
        item { Box(Modifier.padding(4.dp)) { IconAction(Icons.Back, "Back", onClick = onBack) } }
        item {
            Row(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
                Cover(collection.songs[0], Modifier.size(112.dp), large = true)
                Column {
                    Text(collection.name, color = Wubz.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Text(songCount(collection.songs.size), color = Wubz.Dim, fontSize = 14.sp)
                }
            }
        }
        item { PlayButtons(model, collection.songs) }
        if (saved.any { it === collection }) {
            item { Box(Modifier.padding(horizontal = 16.dp)) { Pill("Remove playlist") { model.store.removePlaylist(collection.name); onBack() } } }
        }
        songList(collection.songs)
    }
}
