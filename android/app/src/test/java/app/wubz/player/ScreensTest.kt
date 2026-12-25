package app.wubz.player

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Binder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.core.app.ApplicationProvider
import java.io.File
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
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
        model.checked = System.currentTimeMillis() // no question to the website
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

    @Test
    fun lyricsAreMovedByHandForEachSong() {
        val server = MockWebServer().apply { start() }
        repeat(2) { server.enqueue(MockResponse().setBody("""{"syncedLyrics":"[00:00.05]First line\n[00:09.00]Second line","plainLyrics":null,"recordDuration":200}""")) }
        val app = ApplicationProvider.getApplicationContext<Application>()
        model.lyrics = LyricsClient(OkHttpClient(), server.url("/").toString().trimEnd('/'))
        val song = model.catalog.songs.first { it.sync == "exact" }
        model.showForTest(listOf(song, model.catalog.songs.last()), 0)
        compose.setContent { WubzApp(model, opening = false) }
        compose.onNode(hasClickLabel("Open player")).performClick()
        compose.onNodeWithText("Lyrics").performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithText("First line").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("0.0 s").assertExists()
        repeat(3) { press("Lyrics later") }
        press("Lyrics earlier")
        compose.onNodeWithText("+0.2 s").assertExists()
        assertEquals(mapOf(song.id to 0.2), model.settings.nudges)
        shot("lyrics")
        // It survives a restart, and travels in a backup.
        val saved = Settings::class.java.getDeclaredField("prefs").apply { isAccessible = true }.get(model.settings) as SharedPreferences
        assertEquals(mapOf(song.id to 0.2), Settings.nudgesFromJson(JSONObject(saved.getString("nudges", null)!!)))
        val backup = model.backup()
        repeat(2) { press("Lyrics earlier") }
        compose.onNodeWithText("0.0 s").assertExists()
        assertEquals(emptyMap<String, Double>(), model.settings.nudges)
        model.restore(backup)
        assertEquals(mapOf(song.id to 0.2), model.settings.nudges)
        model.settings.nudge(song.id, 0.0)
        server.shutdown()
    }

    private fun hasClickLabel(label: String) = SemanticsMatcher("click label $label") {
        it.config.getOrNull(SemanticsActions.OnClick)?.label == label
    }

    @Test
    fun openingPlaysOnceAndLeaves() {
        var done = 0
        compose.mainClock.autoAdvance = false
        compose.setContent { Opening(LogoLook(0xEBEBEB, 0x101010)) { done++ } }
        var at = 0L
        for (t in listOf(16L, 300L, 540L, 716L, 1036L, 1250L, 1440L)) {
            compose.mainClock.advanceTimeBy(t - at)
            at = t
            shot("opening-$t")
            assertEquals(0, done)
        }
        compose.mainClock.advanceTimeBy(400)
        assertEquals(1, done)
    }

    @Test
    fun songsKeepTheirOwnSound() {
        val s = model.settings
        val before = s.sound
        s.sound = Sound(bass = 2f)
        s.nowPlaying("a")
        s.onlyThisSong = true
        s.apply(Effect.Karaoke)
        s.sound = s.sound.copy(times = 3)
        assertEquals(Effect.Karaoke, s.effect)
        s.nowPlaying("b")
        assertFalse(s.onlyThisSong)
        assertEquals(Sound(bass = 2f), s.sound)
        s.sound = s.sound.copy(times = 2)
        s.nowPlaying("a")
        assertEquals(Effect.Karaoke.sound.copy(times = 3), s.sound)
        // The number of rounds was for that one song.
        s.nowPlaying("b")
        assertEquals(1, s.sound.times)
        // They come along in a backup.
        val text = model.backup()
        s.nowPlaying("a")
        s.onlyThisSong = false
        assertEquals(Sound(bass = 2f), s.sound)
        model.restore(text)
        assertEquals(3, s.sound.times)
        // Effects leave your own equalizer alone.
        val mine = List(10) { 1f }
        s.sound = Sound(equalizer = mine)
        s.apply(Effect.Slowed)
        assertEquals(mine, s.sound.equalizer)
        assertEquals(Effect.Slowed, s.effect)
        s.apply(Effect.Underwater)
        s.apply(Effect.Normal)
        assertEquals(Sound(equalizer = mine), s.sound)
        s.onlyThisSong = false
        s.nowPlaying(null)
        s.sound = before
    }

    @Test
    fun coversFollowTheFingerAndTheButtons() {
        val s = model.settings
        s.motion = true
        val songs = model.catalog.songs.take(4)
        model.showForTest(songs, 1)
        compose.setContent { WubzApp(model, opening = false) }
        compose.onNode(hasClickLabel("Open player")).performClick()
        compose.waitForIdle()
        shot("player-cover")
        val area = compose.onNodeWithContentDescription("Swipe to change songs")
        area.performTouchInput { down(center); repeat(6) { moveBy(androidx.compose.ui.geometry.Offset(-width / 14f, 0f)) } }
        shot("player-swiping")
        area.performTouchInput { up() }
        // Nobody plays here, so nothing followed: the cover comes back by itself.
        compose.waitForIdle()
        assertEquals(songs[1], model.song)
        press("Next")
        assertEquals(1, model.heading)
        press("Previous")
        assertEquals(-1, model.heading)
        // Fast changes in a row, and a jump.
        for (i in listOf(2, 3, 0, 2)) model.showForTest(songs, i)
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithText(songs[2].title).fetchSemanticsNodes().isNotEmpty())
        shot("player-after")
        s.motion = false
    }

    @Test
    fun videosFillTheScreenWhenAsked() {
        val songs = model.catalog.songs.take(3)
        model.showForTest(songs, 1)
        compose.setContent { WubzApp(model, opening = false) }
        compose.onNode(hasClickLabel("Open player")).performClick()
        // Songs start with their cover, as always.
        assertFalse(Extras.video.value)
        compose.onNodeWithContentDescription("Full screen").assertDoesNotExist()
        press("Show video")
        compose.waitForIdle()
        assertTrue(Extras.video.value)
        shot("video")
        press("Full screen")
        compose.onNodeWithContentDescription("Leave full screen").assertExists()
        shot("video-full")
        press("Fill the screen")
        press("Show the whole video")
        press("Leave full screen")
        compose.onNodeWithContentDescription("Leave full screen").assertDoesNotExist()
        press("Show video")
        compose.waitForIdle()
        assertFalse(Extras.video.value)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w852dp-h393dp-land-xhdpi")
    fun videosFillATurnedScreen() {
        model.settings.theme = Theme.White
        model.showForTest(model.catalog.songs.take(3), 1)
        compose.setContent { WubzApp(model, opening = false) }
        compose.onNode(hasClickLabel("Open player")).performClick()
        press("Show video")
        press("Full screen")
        shot("video-full-land")
        val area = compose.onNodeWithContentDescription("Video")
        // The buttons go with a tap and come back with another.
        area.performTouchInput { click(Offset(width * 0.2f, height * 0.5f)) }
        compose.mainClock.advanceTimeBy(1000)
        compose.onNodeWithContentDescription("Leave full screen").assertDoesNotExist()
        area.performTouchInput { click(Offset(width * 0.2f, height * 0.5f)) }
        compose.mainClock.advanceTimeBy(1000)
        press("Leave full screen")
        compose.onNodeWithContentDescription("Video").assertDoesNotExist()
        model.settings.theme = Theme.Midnight
    }

    @Test
    fun effectsHaveAStrengthAndASwitch() {
        val s = model.settings
        val before = s.sound
        s.sound = Sound()
        s.apply(Effect.Nightcore, 0.4f)
        assertEquals(1.1f, s.speed)
        assertEquals(Effect.Nightcore, s.effect)
        assertEquals(s.sound, Sound.fromJson(JSONObject(s.sound.toJson().toString())))
        // Off: the song as it was made, with everything kept.
        s.effectsOn = false
        assertEquals(1f, s.speed)
        assertEquals(1f, s.pitch)
        assertTrue(s.fx.isNeutral)
        assertEquals(1.1f, s.sound.speed)
        s.apply(Effect.Karaoke)
        assertTrue(s.effectsOn)
        // A speed of your own isn't an effect.
        s.sound = Sound(speed = 1.5f, bass = 3f)
        s.effectsOn = false
        assertEquals(1.5f, s.speed)
        assertTrue(s.fx.isNeutral)
        s.effectsOn = true
        // Lo-fi from before 0.6.2 was saved as an equalizer.
        val old = Sound(0.95f, 0.95f, 3f, 0.15f, equalizer = listOf(0f, 2f, 3f, 2f, 1f, 0f, -2f, -5f, -9f, -12f)).toJson().apply { remove("version"); remove("tape"); remove("turn"); remove("strength") }
        assertEquals(Effect.LoFi.sound, Sound.fromJson(old))
        // Effects and presets were made anew after it: what was chosen stays chosen.
        fun before(sound: Sound) = Sound.fromJson(sound.toJson().apply { remove("version") })
        for (e in Effect.entries) for (part in listOf(0.4f, 1f)) {
            if (e != Effect.Normal) assertEquals(e.at(part).copy(times = 3), before(e.at(part, e.before).copy(times = 3)))
        }
        val rock = EQ_PRESETS.first { it.second == "Rock" }.first
        assertEquals(Sound(bass = 4f, equalizer = rock), before(Sound(bass = 4f, equalizer = listOf(5f, 5f, 4f, 2f, 0f, 0f, 2f, 3f, 4f, 4f))))
        val mine = Sound(1.1f, bass = 5f, equalizer = List(10) { it.toFloat() })
        assertEquals(mine, before(mine))
        s.sound = before
    }

    @Test
    fun equalizersAreSavedByName() {
        val s = model.settings
        s.ownEqs.forEach { s.removeEq(it.name) }
        s.sound = Sound(equalizer = List(10) { 3f })
        compose.setContent { androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.verticalScroll(rememberScrollState())) { SoundPanel(s) } }
        compose.onNodeWithText("Save this equalizer").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Equalizer name").performTextInput("Car")
        compose.onNodeWithText("Save").performScrollTo().performClick()
        assertEquals(listOf(OwnEq("Car", List(10) { 3f })), s.ownEqs)
        val backup = model.backup()
        compose.onNodeWithText("Delete “Car”").performScrollTo().performClick()
        assertEquals(emptyList<OwnEq>(), s.ownEqs)
        model.restore(backup)
        assertEquals("Car", s.ownEqs.single().name)
        s.removeEq("Car")
        s.sound = Sound()
    }

    @Test
    fun longListsAreSavedInTheBackground() {
        val store = model.store
        val songs = model.catalog.songs
        val many = List(2000) { i -> songs[i % songs.size].let { it.copy(id = "${it.id}-$i") } }
        store.saveQueue(many)
        val list = store.createPlaylist("Huge", many)
        repeat(50) { store.setSongs(list.id, many.drop(it)) }
        assertEquals(many, store.queue())
        val saved = Store::class.java.getDeclaredField("prefs").apply { isAccessible = true }.get(store) as SharedPreferences
        assertEquals(1951, JSONObject(org.json.JSONArray(saved.getString("playlists", null)!!).getJSONObject(0).toString()).getJSONArray("songs").length())
        store.removePlaylist(list.id)
        store.saveQueue(emptyList())
    }

    @Test
    fun equalizerIsPulledByHand() {
        val songs = model.catalog.songs.take(4)
        model.showForTest(songs, 0)
        model.settings.sound = Sound()
        compose.setContent { WubzApp(model, opening = false) }
        compose.onNode(hasClickLabel("Open player")).performClick()
        compose.onNodeWithText("Sound").performClick()
        compose.onNodeWithContentDescription("62 hertz").performScrollTo().performTouchInput { down(center); moveTo(topCenter); up() }
        compose.onNodeWithContentDescription("8 kilohertz").performScrollTo().performTouchInput { down(center); moveTo(bottomCenter); up() }
        compose.waitForIdle()
        assertEquals(listOf(0f, 12f, 0f, 0f, 0f, 0f, 0f, 0f, -12f, 0f), model.settings.sound.equalizer)
        // Away from the knobs a finger scrolls the page and changes nothing.
        compose.onNodeWithContentDescription("250 hertz").performTouchInput { down(topCenter); moveTo(center); moveTo(bottomCenter); up() }
        compose.waitForIdle()
        assertEquals(listOf(0f, 12f, 0f, 0f, 0f, 0f, 0f, 0f, -12f, 0f), model.settings.sound.equalizer)
        compose.onNodeWithText("Rock").performScrollTo().performClick()
        shot("sound-rock")
        compose.onNodeWithText("3 times").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText("Start here").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText("Loop a part").performScrollTo()
        compose.waitForIdle()
        assertEquals(3, model.settings.sound.times)
        assertEquals(0.0, Extras.loop.value!!.start, 0.0)
        shot("sound-more")
        Extras.loop.value = null
        model.settings.sound = Sound()
    }

    @Test
    fun screensMorphIntoEachOther() {
        model.settings.motion = true
        val songs = model.catalog.songs.take(12)
        val mine = model.store.createPlaylist("Road trip", songs)
        model.showForTest(songs, 2)
        compose.setContent { WubzApp(model, opening = false) }
        fun frames(name: String, vararg times: Long, start: () -> Unit) {
            compose.waitForIdle()
            compose.mainClock.autoAdvance = false
            start()
            var at = 0L
            for (t in times) {
                compose.mainClock.advanceTimeBy(t - at)
                at = t
                shot("morph-$name-$t")
            }
            compose.mainClock.autoAdvance = true
            compose.waitForIdle()
        }
        frames("player", 80, 160, 280) { compose.onNode(hasClickLabel("Open player")).performClick() }
        frames("close", 80, 160) { press("Close player") }
        tab("Library")
        frames("list", 16, 48, 80, 112, 160, 240) { compose.onNodeWithText("Road trip").performClick() }
        compose.onNodeWithText("Edit songs").assertExists()
        frames("back", 16, 48, 80, 112, 160, 240) { press("Back") }
        compose.onNodeWithText("Your library").assertExists()
        model.store.removePlaylist(mine.id)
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

    /** With a song playing in the small player at the bottom. */
    @Test
    fun songsAreHeldAndDraggedAndSwipedAway() {
        val songs = model.catalog.songs.take(60)
        val mine = model.store.createPlaylist("Long one", songs)
        fun now() = model.store.playlists.value.first { it.id == mine.id }.songs
        fun ids(l: List<Song>) = l.map { it.id.takeLast(12) }
        fun row(i: Int) = compose.onNodeWithText(now()[i].title)
        model.settings.motion = false
        model.showForTest(songs, 30)
        compose.setContent { WubzApp(model, opening = false) }
        tab("Library")
        compose.onNodeWithText("Long one").performClick()
        compose.waitForIdle()

        // Two places down.
        val pitch = row(1).fetchSemanticsNode().positionInRoot.y - row(0).fetchSemanticsNode().positionInRoot.y
        val held = row(0)
        held.performTouchInput { down(center); advanceEventTime(700); repeat(8) { moveBy(Offset(0f, pitch / 4)) } }
        compose.waitForIdle()
        assertEquals("nothing is saved while it is held", ids(songs), ids(now()))
        shot("drag")
        held.performTouchInput { up() }
        compose.waitForIdle()
        assertEquals(ids(songs.moved(0, 2)), ids(now()))
        assertEquals("holding is not a tap", 30, model.index)

        // Held at the bottom, above the small player, the list scrolls until its end.
        val first = now()[1]
        val start = row(1).fetchSemanticsNode().positionInRoot.y
        val floor = compose.onNode(hasClickLabel("Open player")).fetchSemanticsNode().positionInRoot.y
        compose.mainClock.autoAdvance = false
        val finger = compose.onNodeWithText(first.title, useUnmergedTree = false)
        compose.onAllNodes(isRoot()).onLast().performTouchInput { down(Offset(300f, start + 20)); advanceEventTime(700) }
        compose.mainClock.advanceTimeBy(700)
        compose.onAllNodes(isRoot()).onLast().performTouchInput { repeat(10) { moveBy(Offset(0f, (floor - 30 - start) / 10)) } }
        compose.mainClock.advanceTimeBy(6000)
        shot("drag-end")
        finger.assertExists()
        compose.onAllNodes(isRoot()).onLast().performTouchInput { up() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(ids(songs).toSet(), ids(now()).toSet())
        assertTrue("went to ${now().indexOf(first)}", now().indexOf(first) > 50)

        // Swiped away, and put back in the same place.
        val before = now()
        val gone = before[56]
        compose.onNodeWithText(gone.title).performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertEquals(ids(before - gone), ids(now()))
        compose.onNodeWithText("Undo").performClick()
        compose.waitForIdle()
        assertEquals(ids(before), ids(now()))
        press("More options for ${gone.title}")
        compose.onNodeWithText("Remove from this list").performClick()
        compose.waitForIdle()
        assertEquals(ids(before - gone), ids(now()))
        model.store.removePlaylist(mine.id)
    }

    @Test
    fun aSongCanBeInTheQueueTwice() {
        val (a, b, c) = model.catalog.songs
        model.settings.motion = false
        model.showForTest(listOf(c, a, b, a), 0)
        compose.setContent { WubzApp(model, opening = false) }
        compose.onNode(hasClickLabel("Open player")).performClick()
        compose.onNodeWithText("Up next").performClick()
        compose.waitForIdle()
        fun places() = compose.onAllNodes(hasContentDescription("Move ${a.title}")).fetchSemanticsNodes().map { it.positionInRoot.y }
        val before = places()
        assertEquals(2, before.size)
        // Only the one under the finger moves.
        compose.onAllNodes(hasContentDescription("Move ${a.title}")).onFirst().performTouchInput { down(center); repeat(8) { moveBy(Offset(0f, (before[1] - before[0]) / 16)) } }
        compose.waitForIdle()
        assertEquals(2, places().size)
        shot("queue-twice")
    }

    @Test
    fun spotifyListsAreSavedAndUpdated() {
        val store = model.store
        val songs = model.catalog.songs.take(4)
        val tracks = songs.map { SpotifyTrack(it.title, it.artist, it.duration) }
        val gone = SpotifyTrack("A song nobody has", "Nobody", 200)
        store.saveImport("playlist/abc", "Road trip", tracks.take(3) + gone)
        fun list(link: String = "playlist/abc") = store.playlists.value.single { it.link == link }
        store.changeImport("playlist/abc") { w -> w.copy(song = songs.find { it.title == w.track.title }, missing = w.track == gone) }
        assertEquals(songs.take(3), list().songs)
        // The same link again: one playlist, in the new order, with only the new songs to find. What YouTube doesn't have waits for "Try again".
        store.saveImport("playlist/abc", "Road trip", listOf(tracks[3], tracks[1], tracks[0], gone))
        assertEquals(listOf(songs[1], songs[0]), list().songs)
        assertEquals(listOf(tracks[3]), list().wanted.filter { !it.done }.map { it.track })
        store.restore(store.backup())
        assertEquals(2, list().wanted.count { it.song != null })
        store.changeImport("playlist/abc") { if (it.track == gone) it.copy(missing = true) else it.copy(song = songs.find { s -> s.title == it.track.title }) }

        // An update keeps songs added by hand, and takes what another list found before.
        val added = model.catalog.songs[12]
        store.saveImport("playlist/upd", "Update", tracks.take(2))
        assertEquals(songs.take(2), list("playlist/upd").songs)
        store.setSongs(list("playlist/upd").id, listOf(songs[1], added))
        store.saveImport("playlist/upd", "Update", listOf(tracks[0], tracks[1], tracks[3]))
        assertEquals(listOf(songs[1], songs[3], added), list("playlist/upd").songs)
        store.removePlaylist(list("playlist/upd").id)
        // Songs that aren't found yet stand at their place, as on Spotify.
        val open = SpotifyTrack("Still to find", "Someone", 100)
        val mixed = Collection("Mixed", songs.take(2), "playlist/x", listOf(Wanted(open), Wanted(tracks[0], songs[0]), Wanted(gone), Wanted(tracks[1], songs[1]), Wanted(tracks[0], songs[0]), Wanted(tracks[3])))
        assertEquals(
            listOf("Still to find", songs[0].title, gone.title, songs[1].title, songs[3].title),
            rowsOf(mixed).map { if (it is Song) it.title else ((it as IndexedValue<*>).value as Wanted).track.title },
        )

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
    fun aNewVersionIsOfferedWhenTheAppOpens() {
        var window by androidx.compose.runtime.mutableIntStateOf(0)
        compose.setContent { androidx.compose.runtime.key(window) { WubzApp(model, opening = false) } }
        compose.runOnUiThread { model.offer("9.9.9") }
        compose.waitForIdle()
        compose.onNodeWithText("Update now").assertExists()
        // It stays when Android makes the window again.
        compose.runOnUiThread { window++ }
        compose.waitForIdle()
        compose.onNodeWithText("Update now").assertExists()
        shot("update")
        // Without the user's OK for installs, nothing is downloaded yet.
        compose.onNodeWithText("Update now").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Allow").assertExists()
        assertEquals(Getting.Allow, model.getting)
        shot("update-allow")
        compose.onNodeWithText("Later").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("New version available").assertExists()
        compose.onNodeWithText("Update").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Allow").assertExists()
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
    fun theLogoTakesTheChosenColors() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        fun icons() = app.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(app.packageName), 0)
            .map { it.activityInfo.name.substringAfterLast('.') }
        val s = model.settings
        assertEquals(LogoColor.Silver, s.icon)
        assertEquals(listOf("MainActivity"), icons())
        // Every ready color has an entry in the manifest, and one icon is there at a time.
        for (c in LogoColor.entries.reversed()) {
            showIcon(app, c)
            assertEquals(listOf(c.entry), icons())
        }
        compose.setContent { WubzApp(model, opening = false) }
        press("Settings")
        compose.onNodeWithText("Gold").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(LogoColor.Gold, s.icon)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF080B14), s.logo.ink)
        compose.onNodeWithText("Your own").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        s.ownFrom = 0xFF0000
        s.ownTo = 0x0000FF
        assertEquals(androidx.compose.ui.graphics.Color.Red, s.logo.from)
        assertEquals(androidx.compose.ui.graphics.Color.White, s.logo.ink)
        assertEquals(LogoColor.Gold, s.icon)
        compose.onNodeWithText("Compact lists").performScrollTo()
        shot("logo-own")
        compose.onNodeWithText("Play opening").performSemanticsAction(SemanticsActions.OnClick)
        assertTrue(model.playOpening)
        model.playOpening = false
        compose.onNodeWithText("Silver").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        assertFalse(s.ownLogo)
        shot("logo-silver")
    }

    @Test
    fun settingsAndBackupsAreKept() {
        val s = model.settings
        s.sound = Sound()
        s.apply(Effect.Slowed)
        assertEquals(Effect.Slowed, s.effect)
        assertEquals(Effect.Slowed.sound.reverb, s.fx.reverb)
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
