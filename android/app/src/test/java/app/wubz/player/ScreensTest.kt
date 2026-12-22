package app.wubz.player

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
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
        model = AppModel(ApplicationProvider.getApplicationContext<Application>())
        model.settings.motion = false
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        val file = File("build/screens/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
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
    fun black() = everyScreen(Theme.Black)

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
    fun openingDrawsTheLogoAndLeaves() {
        model.settings.motion = true
        compose.mainClock.autoAdvance = false
        compose.setContent { WubzApp(model, opening = true) }
        compose.mainClock.advanceTimeBy(450)
        File("build/screens").mkdirs()
        File("build/screens/opening.png").outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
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
