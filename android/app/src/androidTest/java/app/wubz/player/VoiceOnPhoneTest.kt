package app.wubz.player

import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSource
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** What only a real Android can show: its decoders, and how fast it finds voices. */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class VoiceOnPhoneTest {
    private val assets = InstrumentationRegistry.getInstrumentation().context.assets
    private fun bytes(name: String) = assets.open(name).use { it.readBytes() }
    private val source = DataSource.Factory { ByteArrayDataSource { bytes(it.lastPathSegment!!) } }

    /** Both kinds of file that YouTube has. Each second of them starts with a beep of half a second. */
    @Test
    fun readsCompressedSongsFromAnyPlace() {
        for (name in listOf("beeps.webm", "beeps.m4a")) {
            val r = SongReader(source, Uri.parse("wubz://song/$name"))
            for (second in listOf(0, 1, 12, 20, 5, 28)) {
                val got = r.read((second + 0.75).times(VoiceMap.RATE).toLong(), VoiceMap.RATE)!![0]
                val start = got.indexOfFirst { abs(it) > 0.1f } / VoiceMap.RATE.toDouble()
                val end = got.indexOfLast { abs(it) > 0.1f } / VoiceMap.RATE.toDouble()
                Log.i("WUBZ", "$name $second: beep from $start to $end")
                // AAC files may start with up to 50 ms of silence.
                assertEquals("$name start in second $second", 0.25, start, 0.055)
                assertEquals("$name end in second $second", 0.75, end, 0.055)
            }
            assertNull(r.read(40L * VoiceMap.RATE, 1000))
            r.release()
        }
    }

    @Test
    fun findsVoicesFasterThanTheSongPlays() {
        val f = VoiceFinding(source, { bytes(VoiceFinding.FILE) })
        val from = System.nanoTime()
        f.want(listOf(Spot("beeps.webm", 0.0)))
        while (f.map("beeps.webm")?.has(4) != true) {
            assertTrue("too slow", System.nanoTime() - from < 60_000_000_000)
            Thread.sleep(50)
        }
        Log.i("WUBZ", "26 seconds of a song took ${(System.nanoTime() - from) / 1_000_000} ms")
        f.release()
    }
}
