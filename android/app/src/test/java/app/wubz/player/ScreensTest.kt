package app.wubz.player

import android.app.Application
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Binder
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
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
import org.junit.Assert.assertFalse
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
        compose.waitForIdle()
        // Real covers, for a person who looks at the pictures.
        if (System.getenv("WUBZ_COVERS") != null) repeat(6) { Thread.sleep(400); compose.waitForIdle() }
        val view = (compose.onAllNodes(isRoot()).onLast().fetchSemanticsNode().root as ViewRootForTest).view
        val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(picture)) }
        val file = File("build/screens/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun tab(name: String) = compose.onNode(hasText(name) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
    private fun press(label: String) = compose.onNodeWithContentDescription(label).performClick()

    private fun everyScreen(theme: Theme) {
        val name = theme.name.lowercase()
        model.settings.theme = theme
        val songs = model.catalog.songs.take(12)
        songs.take(5).forEach { model.store.addRecent(it) }
        songs.drop(4).take(3).forEach { if (it !in model.store.likes.value) model.store.toggleLike(it) }
        val mine = model.store.createPlaylist("Road trip", songs)
        model.showForTest(songs, 2)
        compose.setContent { WubzApp(model, opening = false) }
        shot("$name-home")
        tab("Discover")
        compose.onNodeWithText("Surprise me").assertExists()
        shot("$name-discover")
        tab("Search")
        compose.onNodeWithText("Popular artists").assertExists()
        shot("$name-search")
        tab("Remix")
        compose.onNodeWithText("All-time hits").assertExists()
        shot("$name-remix")
        Extras.party.value = Party("Everything", 3)
        shot("$name-remix-on")
        Extras.party.value = null
        tab("Library")
        shot("$name-library")
        compose.onNodeWithText("Queue").performClick()
        compose.onNodeWithText("Save as playlist").assertExists()
        shot("$name-queue")
        press("Back")
        compose.onNodeWithText("Listening history").performClick()
        shot("$name-history")
        press("Back")
        compose.onNodeWithText("Import playlist").performClick()
        shot("$name-importing")
        press("Back")
        compose.onNodeWithText("Road trip").performClick()
        shot("$name-playlist")
        compose.onNodeWithText("Edit songs").performClick()
        shot("$name-playlist-edit")
        press("Back")
        tab("Home")
        press("Settings")
        shot("$name-settings")
        compose.onNodeWithText("Check for updates").performScrollTo()
        shot("$name-settings-end")
        compose.onNodeWithContentDescription("Back").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Next").assertExists()
        compose.onNode(hasClickLabel("Open player")).performClick()
        shot("$name-player")
        compose.onNodeWithText("Sound").performClick()
        compose.onNodeWithText("Bass").assertExists()
        compose.onNodeWithText("Equalizer").assertExists()
        shot("$name-player-sound")
        compose.onNodeWithText("Up next").performClick()
        shot("$name-player-queue")
        compose.onNodeWithText("Up next").performClick()
        press("Speed and sleep timer")
        compose.onNodeWithText("1.25×").assertExists()
        shot("$name-player-sleep")
        model.store.removePlaylist(mine.id)
    }

    private fun hasClickLabel(label: String) = SemanticsMatcher("click label $label") {
        it.config.getOrNull(SemanticsActions.OnClick)?.label == label
    }

    @Test
    fun midnight() = everyScreen(Theme.Midnight)

    @Test
    fun white() = everyScreen(Theme.White)

    @Test
    fun songsGoIntoPlaylistsFromTheMenu() {
        val song = model.catalog.songs[0]
        model.store.playlists.value.forEach { model.store.removePlaylist(it.id) }
        if (model.store.likes.value.none { it.id == song.id }) model.store.toggleLike(song)
        compose.setContent { WubzApp(model, opening = false) }
        tab("Library")
        compose.onNodeWithText("Liked songs", substring = true).performClick()
        press("More options for ${song.title}")
        compose.onNodeWithText("Start song radio").assertExists()
        shot("menu")
        compose.onNodeWithText("Add to playlist").performClick()
        compose.onNodeWithContentDescription("Playlist name").performTextInput("Mornings")
        shot("menu-playlist")
        compose.onNodeWithText("Create").performClick()
        compose.waitForIdle()
        val mine = model.store.playlists.value.single()
        assertEquals("Mornings", mine.name)
        assertEquals(listOf(song), mine.songs)
        assertFalse(model.store.addTo(mine.id, listOf(song)))
        press("More options for ${song.title}")
        compose.onNodeWithText("Remove from liked").performClick()
        compose.waitForIdle()
        assertTrue(model.store.likes.value.none { it.id == song.id })
        model.store.removePlaylist(mine.id)
    }

    @Test
    fun playlistsAreEditedDuplicatedAndDeleted() {
        val songs = model.catalog.songs.take(8)
        val mine = model.store.createPlaylist("Road trip", songs)
        fun list() = model.store.playlists.value.first { it.id == mine.id }
        compose.setContent { WubzApp(model, opening = false) }
        tab("Library")
        compose.onNodeWithText("Road trip").performClick()
        compose.onNodeWithText("Edit songs").performClick()
        press("Remove ${songs[0].title}")
        compose.waitForIdle()
        assertEquals(songs.drop(1), list().songs)
        compose.onNodeWithContentDescription("Move ${songs[1].title}").performTouchInput {
            down(center)
            repeat(12) { moveBy(Offset(0f, 14f)) }
            up()
        }
        compose.waitForIdle()
        assertTrue("moved down", list().songs.indexOf(songs[1]) > 0)
        assertEquals(songs.drop(1).toSet(), list().songs.toSet())
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithText("Name and description").performClick()
        compose.onNodeWithContentDescription("Description").performTextInput("For the bus")
        compose.onNodeWithText("Save").performClick()
        compose.waitForIdle()
        assertEquals("For the bus", list().about)
        compose.onNodeWithText("Duplicate").performClick()
        compose.waitForIdle()
        val copy = model.store.playlists.value.first { it.name == "Road trip copy" }
        assertEquals(list().songs, copy.songs)
        press("Delete playlist")
        compose.onNodeWithText("Delete").performClick()
        compose.waitForIdle()
        assertTrue(model.store.playlists.value.none { it.id == copy.id })
        model.store.removePlaylist(mine.id)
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
        tab("Library")
        compose.onNodeWithText("Road trip").performClick()
        compose.onNodeWithText("Not found · 1").assertExists()
        shot("import")
        // A song taken out by hand stays out when another one is found.
        store.setSongs(list().id, list().songs.drop(1))
        val kept = list().songs
        store.changeImport("playlist/abc") { if (it.track == gone) it.copy(song = model.catalog.songs[9], missing = false) else it }
        assertEquals(kept + model.catalog.songs[9], list().songs)
        store.removePlaylist(list().id)
    }

    @Test
    fun openingDrawsTheLogoAndLeaves() {
        model.settings.motion = true
        compose.mainClock.autoAdvance = false
        compose.setContent { WubzApp(model, opening = true) }
        compose.mainClock.advanceTimeBy(450)
        shot("opening")
        compose.mainClock.advanceTimeBy(2_000)
        compose.onNodeWithText("Search songs, artists or paste a link").assertExists()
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
        val mine = store.createPlaylist("Mine", songs)
        store.describe(mine.id, "Mine", "About it")
        val text = store.backup()
        // The website's own test reads this file too.
        File("build/backup.json").writeText(text)
        songs.forEach(store::toggleLike)
        store.removePlaylist(mine.id)
        store.restore(text, model.catalog.songs)
        assertEquals(songs.map { it.id }.toSet(), store.likes.value.map { it.id }.toSet().intersect(songs.map { it.id }.toSet()))
        val back = store.playlists.value.single { it.id == mine.id }
        assertEquals(songs, back.songs)
        assertEquals("About it", back.about)
        assertTrue(runCatching { store.restore("{}") }.isFailure)
        // A backup from the website, and one from WUBZ 0.3.
        store.restore(
            """{"wubz":2,"likes":["${songs[0].id}"],"songs":[{"id":"yt-aaaaaaaaaaa","title":"Far","artist":"Away","videoIds":["aaaaaaaaaaa"]}],
            "playlists":[{"id":"w1","name":"Web","about":"","trackIds":["yt-aaaaaaaaaaa","${songs[1].id}"],"from":"spotify",
            "link":"https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M","wanted":[{"title":"Far","artist":"Away","id":"yt-aaaaaaaaaaa"},{"title":"Gone","artist":"X","missing":true}]}],
            "settings":{"theme":"white"}}""", model.catalog.songs,
        )
        val web = store.playlists.value.single { it.id == "w1" }
        assertEquals(listOf("yt-aaaaaaaaaaa", songs[1].id), web.songs.map { it.id })
        assertEquals("playlist/37i9dQZF1DXcBWIGoYBM5M", web.link)
        assertEquals(1, web.wanted.count { it.missing })
        store.restore("""{"wubz":1,"likes":[],"recents":[],"playlists":[{"name":"Older","songs":${Song.listToJson(songs)}}]}""")
        assertEquals(songs, store.playlists.value.single { it.name == "Older" }.songs)
        listOf(mine.id, "w1", "name-Older").forEach(store::removePlaylist)
    }
}
