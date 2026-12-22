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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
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
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.delay

enum class Tab { Home, Discover, Search, Remix, Library }

/** What opens on top of a tab. */
sealed interface Page {
    data class Songs(val collection: Collection) : Page
    data object Settings : Page
    data object Liked : Page
    data object History : Page
    data object Queue : Page
    data object Import : Page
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
    val type = Typography().run { copy(bodyLarge = bodyLarge.copy(fontFamily = DmSans, letterSpacing = 0.sp, lineHeight = TextUnit.Unspecified)) }
    MaterialTheme(colors, typography = type) {
        CompositionLocalProvider(
            LocalContentColor provides p.text,
            LocalDensity provides Density(density.density, density.fontScale * settings.textSize),
            content = content,
        )
    }
}

private data class Place(val tab: Tab, val page: Page?, val depth: Int)

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun WubzApp(model: AppModel, opening: Boolean) = WubzTheme(model.settings) {
    val settings = model.settings
    val likes by model.store.likes.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    var pages by remember { mutableStateOf(emptyList<Page>()) }
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    var showOpening by rememberSaveable { mutableStateOf(opening && settings.motion) }
    var focusSearch by remember { mutableStateOf(false) }
    val screens = rememberSaveableStateHolder()
    val behindBar = rememberHazeState()
    val behindSheet = rememberHazeState()
    val speed = if (settings.motion) 300 else 0
    fun open(p: Page) { if (pages.lastOrNull() != p) pages = pages + p; playerOpen = false }
    fun back() { pages = pages.dropLast(1) }

    LaunchedEffect(Unit) { model.resumeImports(); model.checkForUpdate() }
    LaunchedEffect(model.opened) {
        model.opened?.let { open(Page.Songs(it)); model.openedShown() }
    }

    BackHandler(pages.isNotEmpty() || tab != Tab.Home) { if (pages.isNotEmpty()) back() else tab = Tab.Home }

    val songs = SongActions(
        model::play, menu = { s -> sheet = { SongMenu(model, s) } }, open = ::open, sheet = { sheet = it },
        currentId = model.song?.id, likes = remember(likes) { likes.map { it.id }.toSet() }, compact = settings.compact,
    )
    val space = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + if (model.song != null) 164.dp else 92.dp
    CompositionLocalProvider(LocalSongs provides songs, LocalBottomSpace provides space) {
        Box(Modifier.fillMaxSize().background(Wubz.Background)) {
            SharedTransitionLayout(Modifier.fillMaxSize().hazeSource(behindSheet)) Shared@{
              Box(Modifier.fillMaxSize()) {
                CompositionLocalProvider(LocalGlass provides Glass(behindBar, settings.glass)) {
                    AnimatedContent(
                        Place(tab, pages.lastOrNull(), pages.size),
                        Modifier.fillMaxSize().hazeSource(behindBar).background(Wubz.Background),
                        transitionSpec = {
                            // Pages open from the right; tabs move the way they sit in the bar.
                            val forward = if (targetState.depth != initialState.depth) targetState.depth > initialState.depth else targetState.tab > initialState.tab
                            val way = if (forward) 1 else -1
                            (slideInHorizontally(tween(speed)) { it * way } + fadeIn(tween(speed))) togetherWith
                                (slideOutHorizontally(tween(speed)) { -it / 3 * way } + fadeOut(tween(speed)))
                        },
                        label = "screen",
                    ) { at ->
                        Box(Modifier.fillMaxSize().statusBarsPadding()) {
                            when (val open = at.page) {
                                is Page.Songs -> CollectionScreen(open.collection, model, ::back)
                                Page.Settings -> SettingsScreen(model, ::back)
                                Page.Liked -> LikedScreen(model, ::back)
                                Page.History -> HistoryScreen(model, ::back)
                                Page.Queue -> QueueScreen(model, ::back)
                                Page.Import -> ImportScreen(model, ::back)
                                null -> screens.SaveableStateProvider(at.tab) {
                                    when (at.tab) {
                                        Tab.Home -> HomeScreen(model) { tab = Tab.Search; focusSearch = true }
                                        Tab.Discover -> DiscoverScreen(model)
                                        Tab.Search -> SearchScreen(model, focusSearch) { focusSearch = false }
                                        Tab.Remix -> RemixScreen(model)
                                        Tab.Library -> LibraryScreen(model)
                                    }
                                }
                            }
                        }
                    }
                    Column(
                        Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(10.dp).widthIn(max = 560.dp),
                        Arrangement.spacedBy(8.dp),
                    ) {
                        model.song?.let { song ->
                            AnimatedVisibility(!playerOpen, enter = fadeIn(tween(speed)), exit = fadeOut(tween(speed))) {
                                Box(Modifier.glass()) { MiniPlayer(model, song, Modifier.sharedCover(this@Shared, this@AnimatedVisibility)) { playerOpen = true } }
                            }
                        }
                        Box(Modifier.glass()) { TabBar(tab) { pages = emptyList(); tab = it } }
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
                // Keeps what it shows while it slides away.
                var shown by remember { mutableStateOf<Sheet?>(null) }
                LaunchedEffect(sheet) { sheet?.let { shown = it } }
                GlassSheet(sheet != null, onClose = { sheet = null }) { (sheet ?: shown)?.invoke(this) }
            }
            // Above the bars, so it hides neither them nor the player's buttons.
            AnimatedVisibility(
                model.message != null, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 160.dp), enter = fadeIn(), exit = fadeOut(),
            ) {
                var text by remember { mutableStateOf("") }
                model.message?.let { text = it }
                Text(text, Modifier.clip(RoundedCornerShape(50)).background(Wubz.Text).padding(18.dp, 11.dp), Wubz.Background, fontSize = 14.sp, fontWeight = FontWeight.Medium)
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
                    Tab.Home -> if (on) Icons.HomeOn else Icons.Home
                    Tab.Discover -> Icons.Discover
                    Tab.Search -> Icons.Search
                    Tab.Remix -> Icons.Remix
                    Tab.Library -> if (on) Icons.LibraryOn else Icons.Library
                }
                Icon(icon, null, tint = ink)
                Text(t.name, Modifier.padding(top = 2.dp), if (on) Wubz.Text else Wubz.Dim, fontSize = 12.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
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
