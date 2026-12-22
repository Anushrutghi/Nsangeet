package app.wubz.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val LANGS = listOf(null to "All", "ne" to "नेपाली", "hi" to "हिन्दी", "en" to "English")

@Composable
private fun Chips(content: @Composable () -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
private fun Note(text: String) = Text(text, Modifier.padding(16.dp, 24.dp), Wubz.Dim, 15.sp)

// ---------- Home ----------

@Composable
fun HomeScreen(model: AppModel) {
    val recents by model.store.recents.collectAsStateWithLifecycle()
    var lang by rememberSaveable { mutableStateOf<String?>(null) }
    // A new mix each time the app opens, the same one while it stays open.
    val seed = rememberSaveable { Random.nextInt() }
    val all = if (lang == null) model.catalog.songs else model.catalog.byLang[lang].orEmpty()
    val picks = remember(lang, seed) { all.shuffled(Random(seed)).take(12) }
    val artists = remember(lang) { model.catalog.artists.filter { lang == null || it.songs[0].lang == lang }.take(18) }
    val again = remember(recents, lang) { recents.filter { lang == null || it.lang == lang }.take(20) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp)) {
        item { Chips { for ((id, name) in LANGS) Pill(name, id == lang) { lang = id } } }
        if (again.isNotEmpty()) shelf("Listen again", again)
        item { Heading("Quick picks") }
        songList(picks)
        if (lang == null) {
            item { Playlists(model) }
            shelf("नेपाली Top Hits", model.catalog.byLang["ne"].orEmpty().take(24))
            shelf("Bollywood Hits", model.catalog.byLang["hi"].orEmpty().take(24))
            shelf("Global Hits", model.catalog.byLang["en"].orEmpty().take(24))
        }
        item {
            val open = LocalSongs.current.open
            Heading("Artists")
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                items(artists, key = { it.name }) { a ->
                    Column(Modifier.width(104.dp).clickable { open(a) }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Cover(a.songs[0], Modifier.size(104.dp).clip(CircleShape))
                        OneLine(a.name, size = 14, modifier = Modifier.padding(top = 8.dp))
                        OneLine(songCount(a.songs.size), Wubz.Dim, 12)
                    }
                }
            }
        }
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
    Heading("Your playlists")
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items(model.catalog.playlists) { p ->
            Column(Modifier.width(148.dp).clickable { open(p) }) {
                Cover(p.songs[0], large = true)
                OneLine(p.name, weight = FontWeight.Medium, modifier = Modifier.padding(top = 8.dp))
                OneLine(songCount(p.songs.size), Wubz.Dim, 13)
            }
        }
    }
}

// ---------- Search ----------

private sealed interface Found {
    data object Nothing : Found
    data object Loading : Found
    data object Offline : Found
    data class Songs(val list: List<Song>) : Found
}

@Composable
fun SearchScreen(model: AppModel) {
    var query by rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf<Found>(Found.Nothing) }
    val focus = LocalFocusManager.current
    val mine = remember(query) { model.catalog.search(query) }

    LaunchedEffect(query) {
        if (query.isBlank()) {
            found = Found.Nothing
            return@LaunchedEffect
        }
        found = Found.Loading
        delay(450) // wait for a pause in typing
        found = try {
            Found.Songs(withContext(Dispatchers.IO) { YouTube.search(query.trim()) })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Found.Offline
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.padding(16.dp, 12.dp).fillMaxWidth().height(52.dp).clip(Wubz.Corner).background(Wubz.Raised).padding(start = 16.dp),
            Arrangement.spacedBy(12.dp),
            Alignment.CenterVertically,
        ) {
            Icon(Icons.Search, null, tint = Wubz.Dim)
            Box(Modifier.weight(1f), Alignment.CenterStart) {
                if (query.isEmpty()) Text("Search any song", color = Wubz.Dim, fontSize = 16.sp)
                BasicTextField(
                    query, { query = it }, Modifier.fillMaxWidth(),
                    textStyle = TextStyle(Wubz.Text, 16.sp),
                    cursorBrush = SolidColor(Wubz.Accent),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                )
            }
            if (query.isNotEmpty()) IconAction(Icons.Close, "Clear", Wubz.Dim, 20) { query = "" }
        }
        val actions = LocalSongs.current
        LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (query.isBlank()) {
                item { Heading("Browse") }
                for ((id, name) in LANGS) {
                    val list = if (id == null) model.catalog.songs else model.catalog.byLang[id].orEmpty()
                    item {
                        Box(
                            Modifier.padding(16.dp, 5.dp).fillMaxWidth().clip(Wubz.Corner).background(Wubz.Raised)
                                .clickable { model.shufflePlay(list) }.padding(16.dp),
                        ) {
                            Column {
                                Text(name, color = Wubz.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                                Text("Shuffle ${songCount(list.size)}", color = Wubz.Dim, fontSize = 13.sp)
                            }
                        }
                    }
                }
                return@LazyColumn
            }
            if (mine.isNotEmpty()) {
                item { Heading("In WUBZ") }
                songList(mine.take(30))
            }
            item { Heading("On YouTube") }
            when (val f = found) {
                Found.Nothing, Found.Loading -> item { Note("Searching…") }
                Found.Offline -> item { Note("Can’t search YouTube right now. Check your connection.") }
                is Found.Songs -> {
                    if (f.list.isEmpty()) item { Note("Nothing found for “$query”") }
                    items(f.list, key = { it.id }) { s -> SongRow(s, onClick = { focus.clearFocus(); actions.play(f.list, s) }) }
                }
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
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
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
        Pill("Play", accent = true, icon = Icons.Play) { model.play(songs, songs[0]) }
        Pill("Shuffle", icon = Icons.Shuffle) { model.shufflePlay(songs) }
    }
}

// ---------- Artist or playlist ----------

@Composable
fun CollectionScreen(collection: Collection, model: AppModel, onBack: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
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
        songList(collection.songs)
    }
}
