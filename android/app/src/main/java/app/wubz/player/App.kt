package app.wubz.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

enum class Tab { Home, Search, Library }

@Composable
fun WubzApp(model: AppModel) {
    val likes by model.store.likes.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    var page by remember { mutableStateOf<Collection?>(null) }
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf<Song?>(null) }
    val screens = rememberSaveableStateHolder()

    fun artist(song: Song) = model.catalog.artists.find { it.name == song.mainArtist }

    BackHandler(page != null || tab != Tab.Home) { if (page != null) page = null else tab = Tab.Home }

    val colors = darkColorScheme(
        primary = Wubz.Accent, onPrimary = Wubz.OnAccent, background = Wubz.Background, surface = Wubz.Background,
        onBackground = Wubz.Text, onSurface = Wubz.Text,
    )
    val songs = SongActions(model::play, { menu = it }, { page = it; playerOpen = false }, model.song?.id)
    MaterialTheme(colors) {
        CompositionLocalProvider(LocalSongs provides songs, LocalContentColor provides Wubz.Text) {
            Box(Modifier.fillMaxSize().background(Wubz.Background)) {
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).statusBarsPadding()) {
                        val open = page
                        if (open != null) {
                            CollectionScreen(open, model, onBack = { page = null })
                        } else {
                            screens.SaveableStateProvider(tab) {
                                when (tab) {
                                    Tab.Home -> HomeScreen(model)
                                    Tab.Search -> SearchScreen(model)
                                    Tab.Library -> LibraryScreen(model)
                                }
                            }
                        }
                    }
                    model.song?.let { MiniPlayer(model, it) { playerOpen = true } }
                    HorizontalDivider(color = Wubz.Line)
                    Row(Modifier.fillMaxWidth().navigationBarsPadding().height(60.dp)) {
                        for (t in Tab.entries) {
                            val on = t == tab
                            val ink = if (on) Wubz.Text else Wubz.Dim
                            Column(
                                Modifier.weight(1f).height(60.dp).clickable { page = null; tab = t }
                                    .semantics { role = Role.Tab; selected = on },
                                Arrangement.Center,
                                Alignment.CenterHorizontally,
                            ) {
                                val icon = when (t) {
                                    Tab.Home -> Icons.Home
                                    Tab.Search -> Icons.Search
                                    Tab.Library -> Icons.Library
                                }
                                Icon(icon, null, tint = ink)
                                Text(t.name, color = ink, fontSize = 12.sp)
                            }
                        }
                    }
                }
                AnimatedVisibility(playerOpen && model.song != null, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
                    BackHandler { playerOpen = false }
                    PlayerScreen(model, liked = likes.any { it.id == model.song?.id }, onClose = { playerOpen = false })
                }
            }
            menu?.let { song ->
                val liked = likes.any { it.id == song.id }
                SongMenu(
                    song, liked, onClose = { menu = null },
                    actions = buildList {
                        add("Play next" to { model.playNext(song) })
                        add("Add to queue" to { model.addToQueue(song) })
                        add((if (liked) "Remove from liked" else "Like") to { model.store.toggleLike(song) })
                        artist(song)?.let { a -> add("Go to artist" to { songs.open(a) }) }
                    },
                )
            }
        }
    }
}

/** Seconds into the song, updated while it plays. */
@Composable
fun rememberPosition(model: AppModel): Double {
    var position by remember { mutableDoubleStateOf(model.position()) }
    LaunchedEffect(model.song?.id, model.playing) {
        do {
            position = model.position()
            delay(250)
        } while (true)
    }
    return position
}

@Composable
private fun MiniPlayer(model: AppModel, song: Song, onOpen: () -> Unit) {
    Column(Modifier.background(Wubz.Surface).clickable(onClickLabel = "Open player", onClick = onOpen)) {
        ProgressLine(model)
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            Arrangement.spacedBy(12.dp),
            Alignment.CenterVertically,
        ) {
            Cover(song, Modifier.size(46.dp))
            Column(Modifier.weight(1f)) {
                OneLine(song.title, weight = FontWeight.Medium)
                OneLine(model.problem ?: song.artist, if (model.problem != null) Wubz.Accent else Wubz.Dim, 13)
            }
            Row {
                PlayPause(model, 28)
                IconAction(Icons.Next, "Next", onClick = model::next)
            }
        }
    }
}

@Composable
private fun ProgressLine(model: AppModel) {
    val part = (rememberPosition(model) / model.duration().coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)
    Box(Modifier.fillMaxWidth().height(2.dp).background(Wubz.Line)) {
        Box(Modifier.fillMaxWidth(part).height(2.dp).background(Wubz.Accent))
    }
}

@Composable
fun PlayPause(model: AppModel, size: Int, tint: Color = Wubz.Text) {
    IconAction(
        if (model.playing) Icons.Pause else Icons.Play,
        if (model.playing) "Pause" else "Play",
        if (model.loading) tint.copy(alpha = 0.5f) else tint,
        size,
        model::toggle,
    )
}
