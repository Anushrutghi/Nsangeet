package app.wubz.player

import android.app.Application
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VideoTest {
    /**
     * Plays a song and its video for a minute: the video starts [late], needs [load] ms for every jump, and runs [drift] too fast.
     * Gives how far off it is every 100 ms.
     */
    private fun watch(late: Long, load: Int, drift: Double = 0.0, seekAt: Int = -1, speed: Double = 1.0, steps: Int = 1): List<Long> {
        val f = Follower()
        var sound = 60_000.0
        var picture = sound - late
        var ready = 0
        val off = mutableListOf<Long>()
        for (i in 0 until 600) {
            val now = i * 100L
            if (i == seekAt) sound += 45_000
            if (now >= ready) {
                // The two clocks are read at slightly different moments.
                val noise = (i * 37 % 13) - 6
                // Some phones only tell the place of the sound every few hundred milliseconds.
                val told = sound - 100 * speed * ((i % steps) - (steps - 1) / 2.0)
                when (val s = f.step((picture - told).toLong() + noise, now)) {
                    is Follower.Step.Jump -> { picture = sound + (s.ahead + 100) * speed; ready = (now + load).toInt() }
                    is Follower.Step.Go -> picture += 100 * speed * s.by * (1 + drift)
                    Follower.Step.Wait -> Unit
                }
            }
            sound += 100 * speed
            off += (picture - sound).toLong()
        }
        return off
    }

    @Test
    fun picturesStayWithTheSound() {
        for ((late, load) in listOf(0L to 200, 700L to 400, -900L to 600, 5_000L to 1_500, -20_000L to 900)) for (speed in listOf(0.85, 1.0, 1.25)) {
            val off = watch(late, load, drift = 0.002, speed = speed)
            val worst = off.drop(150).maxOf { abs(it) }
            assertTrue("$worst ms off, from $late with $load at $speed", worst <= 45)
        }
        for (late in listOf(0L, 600L, -500L)) assertTrue(watch(late, 400, steps = 3).drop(150).maxOf { abs(it) } <= 60)
        // After moving to another place in the song it is back within a few seconds.
        val moved = watch(0, 500, seekAt = 200)
        assertTrue(moved.drop(270).maxOf { abs(it) } <= 45)
    }

    @Test
    fun pausesNothingOnASlowConnection() {
        // Each jump takes five seconds; it must not jump again before the last one was seen.
        val off = watch(10_000, 5_000)
        assertTrue(off.takeLast(100).all { abs(it) <= 45 })
    }

    private val song = Song("a", "Starboy (feat. Daft Punk)", "The Weeknd", "en", listOf("cover000000"), 230)

    private fun best(song: Song, vararg uploads: Upload) = Clips.choose(song, uploads.toList()).map { it.id }

    @Test
    fun picksTheMusicVideo() {
        assertEquals(
            listOf("official", "lyrics"),
            best(
                song,
                Upload("lyrics", "The Weeknd - Starboy ft. Daft Punk (Lyrics)", "7clouds", 228, 90_000_000, true),
                Upload("official", "The Weeknd - Starboy ft. Daft Punk (Official Video)", "TheWeekndVEVO", 273, 2_000_000_000, true),
                Upload("live", "The Weeknd - Starboy (Live)", "TheWeekndVEVO", 240, 9_000_000, true),
                Upload("remix", "The Weeknd - Starboy (Remix)", "TheWeekndVEVO", 240, 9_000_000, true),
                Upload("reaction", "Starboy The Weeknd REACTION", "Someone", 232, 9_000_000, false),
                Upload("other", "The Weeknd - Blinding Lights (Official Video)", "TheWeekndVEVO", 230, 900_000_000, true),
                Upload("cover000000", "Starboy (feat. Daft Punk)", "The Weeknd - Topic", 230),
            ),
        )
        // Film songs are shown by the film's channel, and cut shorter.
        assertEquals(
            listOf("film"),
            best(
                Song("b", "Gerua", "Arijit Singh & Antara Mitra", "hi", listOf("x"), 347),
                Upload("film", "Gerua - Shah Rukh Khan | Kajol | Dilwale | Pritam | Arijit Singh", "Sony Music India", 288, 706_000_000, true),
                Upload("someone", "Gerua Arijit Singh", "Someone", 288, 900_000),
            ),
        )
        // "The" is left out by many.
        assertEquals(listOf("band"), best(Song("c", "Chinta", "The Tribal Rain", "ne", listOf("x"), 260), Upload("band", "CHINTA TRIBAL RAIN", "Tribal Rain Official", 260, 8_000_000, true)))
    }

    @Test
    fun looksForAVideoOnlyWhenTheSongHasNone() {
        var searches = 0
        val clips = Clips({ searches++; listOf(Upload("still", "Starboy The Weeknd", "The Weeknd", 230), Upload("moves", "The Weeknd - Starboy", "x", 231)) }, { it != "moves" })
        assertEquals("moves", clips.find(song)?.id)
        assertEquals("moves", clips.find(song)?.id)
        assertEquals(1, searches)
        assertNull(clips.find(song.copy(id = "own", videoIds = listOf("moves"))))
        assertEquals(1, searches)
    }

    @Test
    fun theSongGoesOnFromTheSamePlace() {
        val player = ExoPlayer.Builder(ApplicationProvider.getApplicationContext<Application>()).build()
        fun item(id: String, uri: String = id) = MediaItem.Builder().setMediaId(id).setUri("wubz://song/$uri").build()
        player.setMediaItems(listOf(item("a"), item("b"), item("c")), 1, 90_000)
        player.swapPlaying(item("b", "clip,b"), 273)
        assertEquals(3, player.mediaItemCount)
        assertEquals(1, player.currentMediaItemIndex)
        assertEquals(90_000, player.currentPosition)
        assertEquals("clip,b", player.currentMediaItem?.localConfiguration?.uri?.lastPathSegment)
        // A shorter video doesn't end the song at once.
        player.swapPlaying(item("b", "short,b"), 80)
        assertEquals(60_000, player.currentPosition)
        player.release()
    }
}
