package app.wubz.player

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.delay

enum class Tab { Home, Remix, Library }

/** What opens on top of a tab. */
sealed interface Page {
    data class Songs(val collection: Collection) : Page
    data object Settings : Page
}

/** Room that lists leave at the bottom, so the floating bar never hides the last row. */
val LocalBottomSpace = compositionLocalOf<Dp> { 24.dp }

@Composable
fun WubzTheme(settings: Settings, content: @Composable () -> Unit) {
    val dark = when (settings.theme) {
        Theme.Midnight, Theme.Black -> true
        Theme.White -> false
        Theme.Phone -> isSystemInDarkTheme()
    }
    Wubz.palette = when {
        !dark -> WhitePalette
        settings.theme == Theme.Black -> BlackPalette
        else -> MidnightPalette
    }
    Wubz.accent = settings.accent
    val view = LocalView.current
    SideEffect {
        // Dark clock and battery icons on white, light ones on black.
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).run {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    val p = Wubz.palette
    val colors = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = p.text, onPrimary = p.background, background = p.background, surface = p.background,
        onBackground = p.text, onSurface = p.text,
    )
    val density = LocalDensity.current
    MaterialTheme(colors) {
        CompositionLocalProvider(
            LocalContentColor provides p.text,
            LocalDensity provides Density(density.density, density.fontScale * settings.textSize),
            content = content,
        )
    }
}

private data class Place(val tab: Tab, val page: Page?)

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun WubzApp(model: AppModel, opening: Boolean) = WubzTheme(model.settings) {
    val settings = model.settings
    val likes by model.store.likes.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    var page by remember { mutableStateOf<Page?>(null) }
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf<Song?>(null) }
    var showOpening by rememberSaveable { mutableStateOf(opening && settings.motion) }
    val screens = rememberSaveableStateHolder()
    val behindBar = rememberHazeState()
    val behindSheet = rememberHazeState()
    val speed = if (settings.motion) 300 else 0

    LaunchedEffect(Unit) { model.resumeImports() }
    LaunchedEffect(model.opened) {
        model.opened?.let { page = Page.Songs(it); playerOpen = false; model.openedShown() }
    }

    BackHandler(page != null || tab != Tab.Home) { if (page != null) page = null else tab = Tab.Home }

    val songs = SongActions(model::play, { menu = it }, { page = Page.Songs(it); playerOpen = false }, model.song?.id)
    val space = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + if (model.song != null) 156.dp else 92.dp
    CompositionLocalProvider(LocalSongs provides songs, LocalBottomSpace provides space) {
        Box(Modifier.fillMaxSize().background(Wubz.Background)) {
            SharedTransitionLayout(Modifier.fillMaxSize().hazeSource(behindSheet)) Shared@{
              Box(Modifier.fillMaxSize()) {
                CompositionLocalProvider(LocalGlass provides Glass(behindBar, settings.glass)) {
                    AnimatedContent(
                        Place(tab, page),
                        Modifier.fillMaxSize().hazeSource(behindBar).background(Wubz.Background),
                        transitionSpec = {
                            // Pages open from the right; tabs move the way they sit in the bar.
                            val forward = if (targetState.page != initialState.page) targetState.page != null else targetState.tab > initialState.tab
                            val way = if (forward) 1 else -1
                            (slideInHorizontally(tween(speed)) { it * way } + fadeIn(tween(speed))) togetherWith
                                (slideOutHorizontally(tween(speed)) { -it / 3 * way } + fadeOut(tween(speed)))
                        },
                        label = "screen",
                    ) { at ->
                        Box(Modifier.fillMaxSize().statusBarsPadding()) {
                            when (val open = at.page) {
                                is Page.Songs -> CollectionScreen(open.collection, model, onBack = { page = null })
                                Page.Settings -> SettingsScreen(model, onBack = { page = null })
                                null -> screens.SaveableStateProvider(at.tab) {
                                    when (at.tab) {
                                        Tab.Home -> HomeScreen(model) { page = Page.Settings }
                                        Tab.Remix -> RemixScreen(model)
                                        Tab.Library -> LibraryScreen(model)
                                    }
                                }
                            }
                        }
                    }
                    Column(
                        Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(10.dp).widthIn(max = 560.dp).glass(),
                    ) {
                        model.song?.let { song ->
                            AnimatedVisibility(!playerOpen, enter = fadeIn(tween(speed)), exit = fadeOut(tween(speed))) {
                                MiniPlayer(model, song, Modifier.sharedCover(this@Shared, this)) { playerOpen = true }
                            }
                        }
                        TabBar(tab) { page = null; tab = it }
                    }
                }
                AnimatedVisibility(
                    playerOpen && model.song != null,
                    enter = slideInVertically(tween(speed)) { it }, exit = slideOutVertically(tween(speed)) { it },
                ) {
                    BackHandler { playerOpen = false }
                    PlayerScreen(
                        model, likes.any { it.id == model.song?.id },
                        Modifier.sharedCover(this@Shared, this),
                        onClose = { playerOpen = false },
                    )
                }
              }
            }
            CompositionLocalProvider(LocalGlass provides Glass(behindSheet, settings.glass)) {
                var shown by remember { mutableStateOf<Song?>(null) }
                menu?.let { shown = it }
                GlassSheet(menu != null, onClose = { menu = null }) {
                    val song = shown ?: return@GlassSheet
                    val liked = likes.any { it.id == song.id }
                    SongMenu(
                        song, liked, onClose = { menu = null },
                        actions = buildList {
                            add("Play next" to { model.playNext(song) })
                            add("Add to queue" to { model.addToQueue(song) })
                            add((if (liked) "Remove from liked" else "Like") to { model.store.toggleLike(song) })
                            model.artist(song)?.let { a -> add("Go to artist" to { songs.open(a) }) }
                        },
                    )
                }
            }
            if (showOpening) Opening { showOpening = false }
        }
    }
}

/** The mini-player's cover grows into the big one. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun Modifier.sharedCover(shared: SharedTransitionScope, visible: AnimatedVisibilityScope) = with(shared) {
    this@sharedCover.sharedBounds(rememberSharedContentState("cover"), visible)
}

@Composable
private fun TabBar(tab: Tab, onTab: (Tab) -> Unit) {
    Row(Modifier.fillMaxWidth().height(62.dp)) {
        for (t in Tab.entries) {
            val on = t == tab
            val ink = if (on) Wubz.AccentText else Wubz.Dim
            Column(
                Modifier.weight(1f).height(62.dp).clickable { onTab(t) }.semantics { role = Role.Tab; selected = on },
                Arrangement.Center,
                Alignment.CenterHorizontally,
            ) {
                val icon = when (t) {
                    Tab.Home -> Icons.Home
                    Tab.Remix -> Icons.Remix
                    Tab.Library -> Icons.Library
                }
                Icon(icon, null, tint = ink)
                Text(t.name, color = ink, fontSize = 12.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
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
private fun MiniPlayer(model: AppModel, song: Song, cover: Modifier, onOpen: () -> Unit) {
    Column(Modifier.clickable(onClickLabel = "Open player", onClick = onOpen)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 10.dp, bottom = 8.dp),
            Arrangement.spacedBy(12.dp),
            Alignment.CenterVertically,
        ) {
            Cover(song, Modifier.size(44.dp).then(cover))
            Column(Modifier.weight(1f)) {
                OneLine(song.title, weight = FontWeight.Medium)
                OneLine(model.problem ?: song.artist, Wubz.Dim, 13)
            }
            Row {
                PlayPause(model, 28)
                IconAction(Icons.Next, "Next", onClick = model::next)
            }
        }
        val part = (rememberPosition(model) / model.duration().coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)
        Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(2.dp).background(Wubz.Text.copy(alpha = 0.14f))) {
            Box(Modifier.fillMaxWidth(part).height(2.dp).background(Wubz.Highlight))
        }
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
