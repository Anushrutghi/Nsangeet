package app.wubz.player

import android.app.Application
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Binder
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Opens every screen in both themes and saves what it looks like to build/screens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xhdpi")
class ScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var model: AppModel

    @Before
    fun start() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        // There is no player here: the screens are filled by showForTest.
        shadowOf(app).setComponentNameAndServiceForBindService(ComponentName(app, PlaybackService::class.java), Binder())
        model = AppModel(app)
        model.settings.motion = false
    }

    private fun shot(name: String) {
        val view = (compose.onAllNodes(isRoot()).onLast().fetchSemanticsNode().root as ViewRootForTest).view
        val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(picture)) }
        val file = File("build/screens/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun everyScreen(theme: Theme) {
        val name = theme.name.lowercase()
        model.settings.theme = theme
        val songs = model.catalog.songs.take(12)
        model.showForTest(songs, 2)
        compose.setContent { WubzApp(model, opening = false) }
        shot("$name-home")
        compose.onNodeWithText("Remix").performClick()
        compose.onNodeWithText("DJ remixes").assertExists()
        shot("$name-remix")
        Extras.party.value = Party("Everything", 3)
        shot("$name-remix-on")
        Extras.party.value = null
        compose.onNodeWithText("Library").performClick()
        shot("$name-library")
        compose.onNodeWithText("Home").performClick()
        compose.onNodeWithContentDescription("Settings").performClick()
        shot("$name-settings")
        compose.onNodeWithText("Pause when headphones disconnect").performScrollTo()
        shot("$name-settings-2")
        compose.onNodeWithContentDescription("Back").performScrollTo().performClick()
        compose.onNodeWithContentDescription("More options for ${songs[2].title}", useUnmergedTree = true)
        compose.onNodeWithText(songs[2].title).performClick()
        shot("$name-player")
        compose.onNodeWithText("Sound").performClick()
        shot("$name-player-sound")
        compose.onNodeWithText("Up next").performClick()
        shot("$name-player-queue")
    }

    @Test
    fun midnight() = everyScreen(Theme.Midnight)

    @Test
    fun white() = everyScreen(Theme.White)

    @Test
    fun menuOpensOverGlass() {
        model.store.toggleLike(model.catalog.songs[0])
        compose.setContent { WubzApp(model, opening = false) }
        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithContentDescription("More options for ${model.catalog.songs[0].title}").performClick()
        compose.onNodeWithText("Play next").assertExists()
        shot("menu")
        compose.onNodeWithText("Remove from liked").performClick()
        compose.waitForIdle()
        assertTrue(model.store.likes.value.none { it.id == model.catalog.songs[0].id })
    }

    @Test
    fun spotifyListsAreSavedAndUpdated() {
        val store = model.store
        val songs = model.catalog.songs.take(4)
        val tracks = songs.map { SpotifyTrack(it.title, it.artist, it.duration) }
        val gone = SpotifyTrack("A song nobody has", "Nobody", 200)
        store.saveImport("playlist/abc", "Road trip", tracks.take(3) + gone)
        fun list() = store.playlists.value.single { it.link == "playlist/abc" }
        store.changeImport("playlist/abc") { w -> w.copy(song = songs.find { it.title == w.track.title }, missing = w.track == gone) }
        assertEquals(songs.take(3), list().songs)
        // The same link again: one playlist, in the new order, with only the new songs to find.
        store.saveImport("playlist/abc", "Road trip", listOf(tracks[3], tracks[1], tracks[0], gone))
        assertEquals(listOf(songs[1], songs[0]), list().songs)
        assertEquals(listOf(tracks[3], gone), list().wanted.filter { !it.done }.map { it.track })
        store.restore(store.backup())
        assertEquals(2, list().wanted.count { it.song != null })
        store.changeImport("playlist/abc") { if (it.track == gone) it.copy(missing = true) else it.copy(song = songs.find { s -> s.title == it.track.title }) }

        compose.setContent { WubzApp(model, opening = false) }
        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("Road trip").performClick()
        compose.onNodeWithText("Not found · 1").performScrollTo()
        shot("import")
        store.removePlaylist("Road trip")
    }

    @Test
    fun openingDrawsTheLogoAndLeaves() {
        model.settings.motion = true
        compose.mainClock.autoAdvance = false
        compose.setContent { WubzApp(model, opening = true) }
        compose.mainClock.advanceTimeBy(450)
        shot("opening")
        compose.mainClock.advanceTimeBy(2_000)
        compose.onNode(hasSetTextAction()).assertExists()
    }

    @Test
    fun settingsAndBackupsAreKept() {
        val s = model.settings
        s.apply(Effect.Slowed)
        assertEquals(Effect.Slowed, s.effect)
        assertEquals(0.45f, s.fx.reverb)
        s.apply(Effect.Normal)
        assertTrue(s.fx.isNeutral)

        val store = model.store
        val songs = model.catalog.songs.take(3)
        songs.forEach { if (store.likes.value.none { l -> l.id == it.id }) store.toggleLike(it) }
        store.savePlaylist(Collection("Mine", songs))
        val text = store.backup()
        songs.forEach(store::toggleLike)
        store.removePlaylist("Mine")
        store.restore(text)
        assertTrue(store.likes.value.containsAll(songs))
        assertEquals(songs, store.playlists.value.single { it.name == "Mine" }.songs)
        assertTrue(runCatching { store.restore("{}") }.isFailure)
    }
}
