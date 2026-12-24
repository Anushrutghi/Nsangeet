package app.wubz.player

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableDoubleState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.delay

enum class Tab { Home, Discover, Search, Remix, Library }

/** What opens on top of a tab. */
sealed interface Page {
    /** [morph]: the picture that was tapped, which grows into the page's cover. */
    data class Songs(val collection: Collection, val morph: String? = null) : Page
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
    val speed = if (settings.motion) 240 else 0
    fun open(p: Page) { if (pages.lastOrNull() != p) pages = pages + p; playerOpen = false }
    fun back() { pages = pages.dropLast(1) }

    LaunchedEffect(Unit) { model.resumeImports() }
    LifecycleStartEffect(Unit) { model.opened(); onStopOrDispose {} }
    LaunchedEffect(model.opened) {
        model.opened?.let { open(Page.Songs(it)); model.openedShown() }
    }

    BackHandler(pages.isNotEmpty() || tab != Tab.Home) { if (pages.isNotEmpty()) back() else tab = Tab.Home }

    // One for good: a new one would build every screen again, in the middle of an animation.
    val liked = remember { derivedStateOf { likes.map { it.id }.toSet() } }
    val songs = remember(model) {
        SongActions(
            model::play, menu = { s -> sheet = { SongMenu(model, s) } }, open = ::open, sheet = { sheet = it },
            current = { model.song?.id }, liked = { liked.value }, tight = { settings.compact },
        )
    }
    val glassBar = remember(settings.glass) { Glass(behindBar, settings.glass) }
    val glassSheet = remember(settings.glass) { Glass(behindSheet, settings.glass) }
    // Once the player fills the screen, nothing behind it needs to be drawn.
    var hidden by remember { mutableStateOf(false) }
    LaunchedEffect(playerOpen) {
        hidden = false
        if (playerOpen) {
            delay(700)
            hidden = true
        }
    }
    val space = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + if (model.song != null) 164.dp else 92.dp
    CompositionLocalProvider(LocalSongs provides songs, LocalBottomSpace provides space) {
        Box(Modifier.fillMaxSize().background(Wubz.Background)) {
            SharedTransitionLayout(Modifier.fillMaxSize().hazeSource(behindSheet)) Shared@{
              Box(Modifier.fillMaxSize()) {
                CompositionLocalProvider(LocalGlass provides glassBar) {
                    AnimatedContent(
                        Place(tab, pages.lastOrNull(), pages.size),
                        Modifier.fillMaxSize().drawWithContent { if (!hidden || !playerOpen || model.song == null) drawContent() }.hazeSource(behindBar).background(Wubz.Background),
                        transitionSpec = {
                            val page = if (targetState.depth > initialState.depth) targetState.page else initialState.page
                            if (settings.motion && targetState.depth != initialState.depth && (page as? Page.Songs)?.morph != null) {
                                // The tapped picture does the moving; the rest only changes around it.
                                return@AnimatedContent (fadeIn(tween(260, 60)) + scaleIn(tween(320), 0.97f)) togetherWith fadeOut(tween(180))
                            }
                            // Pages open from the right; tabs move the way they sit in the bar.
                            val forward = if (targetState.depth != initialState.depth) targetState.depth > initialState.depth else targetState.tab > initialState.tab
                            val way = if (forward) 1 else -1
                            (slideInHorizontally(tween(speed)) { it * way } + fadeIn(tween(speed))) togetherWith
                                (slideOutHorizontally(tween(speed)) { -it / 3 * way } + fadeOut(tween(speed)))
                        },
                        label = "screen",
                    ) { at ->
                        CompositionLocalProvider(LocalMorph provides remember(this@Shared, this, settings.motion) { if (settings.motion) Morph(this@Shared, this) else null }) {
                        Box(Modifier.fillMaxSize().statusBarsPadding()) {
                            when (val open = at.page) {
                                is Page.Songs -> CollectionScreen(open.collection, model, open.morph, ::back)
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
                    }
                    Column(
                        Modifier.align(Alignment.BottomCenter).drawWithContent { if (!hidden || !playerOpen || model.song == null) drawContent() }
                            .navigationBarsPadding().padding(10.dp).widthIn(max = 560.dp),
                        Arrangement.spacedBy(8.dp),
                    ) {
                        model.song?.let { song ->
                            AnimatedVisibility(!playerOpen, enter = fadeIn(tween(speed)), exit = fadeOut(tween(speed))) {
                                Box(Modifier.sharedPlayer(this@Shared, this, settings.motion).glass()) { MiniPlayer(model, song, Modifier.sharedCover(this@Shared, this@AnimatedVisibility, settings.motion)) { playerOpen = true } }
                            }
                        }
                        Box(Modifier.glass()) { TabBar(tab) { pages = emptyList(); tab = it } }
                    }
                }
                AnimatedVisibility(
                    playerOpen && model.song != null,
                    // Solid early on the way in and late on the way out, so the two screens never read through each other.
                    enter = fadeIn(tween(speed / 3)), exit = fadeOut(tween(speed / 2, speed / 3)),
                ) {
                    BackHandler { playerOpen = false }
                    PlayerScreen(
                        model, likes.any { it.id == model.song?.id },
                        Modifier.sharedCover(this@Shared, this, settings.motion), Modifier.sharedPlayer(this@Shared, this, settings.motion),
                        onClose = { playerOpen = false },
                    )
                }
              }
            }
            CompositionLocalProvider(LocalGlass provides glassSheet) {
                // Keeps what it shows while it slides away.
                var shown by remember { mutableStateOf<Sheet?>(null) }
                // The model holds the offer, so it stays when Android makes the window again, as after a turn of the phone.
                val offer = remember(model.update) { model.update?.let<String, Sheet> { v -> { UpdateSheet(model, v) { model.offering = false } } } }
                val now = offer?.takeIf { model.offering && !showOpening } ?: sheet
                LaunchedEffect(now) { now?.let { shown = it } }
                GlassSheet(now != null, onClose = { if (now === offer) model.offering = false else sheet = null }) { (now ?: shown)?.invoke(this) }
            }
            // Above the bars, so it hides neither them nor the player's buttons.
            AnimatedVisibility(
                model.message != null, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 160.dp), enter = fadeIn(), exit = fadeOut(),
            ) {
                var text by remember { mutableStateOf("") }
                model.message?.let { text = it }
                Row(Modifier.padding(horizontal = 16.dp).clip(RoundedCornerShape(50)).background(Wubz.Text), verticalAlignment = Alignment.CenterVertically) {
                    Text(text, Modifier.weight(1f, fill = false).padding(18.dp, 11.dp), Wubz.Background, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    model.undo?.let { undo ->
                        Text("Undo", Modifier.clickable { undo(); model.say("Put back") }.padding(start = 6.dp, end = 18.dp, top = 11.dp, bottom = 11.dp), Wubz.Background, fontSize = 14.sp, fontWeight = FontWeight.Black)
                    }
                }
            }
            if (showOpening || model.playOpening) Opening(settings.logo) { showOpening = false; model.playOpening = false }
        }
    }
}

/** The small player grows into the big one. Its content changes quickly, so the two never read through each other. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun Modifier.sharedPlayer(shared: SharedTransitionScope, visible: AnimatedVisibilityScope, motion: Boolean): Modifier {
    if (!motion) return this
    return with(shared) {
        this@sharedPlayer.sharedBounds(
            rememberSharedContentState("player"), visible, enter = fadeIn(tween(110)), exit = fadeOut(tween(110)),
            boundsTransform = { _, _ -> spring(0.9f, 420f) },
            clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(24.dp)),
        )
    }
}

/** Its cover flies along. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun Modifier.sharedCover(shared: SharedTransitionScope, visible: AnimatedVisibilityScope, motion: Boolean): Modifier {
    if (!motion) return this
    return with(shared) {
        this@sharedCover.sharedElement(rememberSharedContentState("cover"), visible, boundsTransform = { _, _ -> spring(0.9f, 420f) }, zIndexInOverlay = 1f)
    }
}

@Composable
private fun TabBar(tab: Tab, onTab: (Tab) -> Unit) {
    val at by animateFloatAsState(tab.ordinal.toFloat(), spring(0.75f, 420f), label = "tab")
    val glow = Wubz.Text.copy(alpha = 0.1f)
    // One light that slides to the open tab.
    Box(Modifier.drawBehind {
        val step = size.width / Tab.entries.size
        val w = 58.dp.toPx()
        drawRoundRect(glow, Offset(step * (at + 0.5f) - w / 2, 7.dp.toPx()), Size(w, 30.dp.toPx()), CornerRadius(15.dp.toPx()))
    }) {
    Row(Modifier.fillMaxWidth().height(62.dp)) {
        for (t in Tab.entries) {
            val on = t == tab
            val ink by animateColorAsState(if (on) Wubz.AccentText else Wubz.Dim, label = "ink")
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
}

/** Seconds into the song, updated while it plays. */
@Composable
fun rememberPosition(model: AppModel): Double {
    val position = remember { mutableDoubleStateOf(model.position()) }
    FollowPosition(model, position)
    return position.doubleValue
}

@Composable
private fun FollowPosition(model: AppModel, position: MutableDoubleState) = LaunchedEffect(model.song?.id, model.playing) {
    while (true) {
        position.doubleValue = model.position()
        delay(250)
    }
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
                SkipButton(1, plain = true, onClick = model::next)
            }
        }
        Progress(model)
    }
}

/** Only draws again, a few times a second: a song moves this line by less than a dot each time. */
@Composable
private fun Progress(model: AppModel) {
    val position = remember { mutableDoubleStateOf(0.0) }
    FollowPosition(model, position)
    val line = Wubz.Text.copy(alpha = 0.14f)
    val done = Wubz.Highlight
    Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(2.dp).drawBehind {
        val part = (position.doubleValue / model.duration().coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)
        drawRect(line)
        drawRect(done, size = Size(size.width * part, size.height))
    })
}

/** The triangle and the two bars are the same two shapes, so one turns into the other. */
@Composable
fun PlayPause(model: AppModel, size: Int, tint: Color = Wubz.Text) {
    val k by animateFloatAsState(if (model.playing) 1f else 0f, spring(0.8f, 600f), label = "play")
    val ink = if (model.loading) tint.copy(alpha = 0.5f) else tint
    val label = if (model.playing) "Pause" else "Play"
    IconButton(model::toggle) {
        Canvas(Modifier.size(size.dp).semantics { contentDescription = label }) {
            val u = this.size.width / 24f
            for (shape in PLAY_PAUSE) {
                val path = Path()
                shape.forEachIndexed { i, p ->
                    val x = (p[0] + (p[2] - p[0]) * k) * u
                    val y = (p[1] + (p[3] - p[1]) * k) * u
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                drawPath(path, ink)
            }
        }
    }
}

/** Corners as x, y in the triangle, then x, y in the bars. */
private val PLAY_PAUSE = listOf(
    listOf(floatArrayOf(8f, 5f, 6f, 5f), floatArrayOf(13.6f, 8.5f, 10f, 5f), floatArrayOf(13.6f, 15.5f, 10f, 19f), floatArrayOf(8f, 19f, 6f, 19f)),
    listOf(floatArrayOf(13.4f, 8.4f, 14f, 5f), floatArrayOf(19f, 12f, 18f, 5f), floatArrayOf(19f, 12f, 18f, 19f), floatArrayOf(13.4f, 15.6f, 14f, 19f)),
)
