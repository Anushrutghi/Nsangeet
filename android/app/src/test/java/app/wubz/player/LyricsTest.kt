package app.wubz.player

import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LyricsTest {
    private val song = Song("a", "Title", "Artist ft. Someone", "en", listOf("v"), duration = 200, sync = "approx")

    @Test
    fun romanizesLikeTheWebsite() {
        val rows = javaClass.getResource("/romanize.tsv")!!.readText().trim().lines().map { it.split("\t") }
        assertEquals(
            rows.joinToString("\n") { (lang, text, roman) -> "$lang $text $roman" },
            rows.joinToString("\n") { (lang, text) -> "$lang $text ${Romanize.line(text, lang)}" },
        )
    }

    @Test
    fun parsesTimedLines() {
        val lines = Lyrics.parse("[ar:x]\n[00:05.50]One\n[00:01.2][01:00]Two\n[00:02]\n[00:03]")
        assertEquals(listOf(1.2 to "Two", 2.0 to "♪", 5.5 to "One", 60.0 to "Two"), lines.map { it.time to it.text })
    }

    @Test
    fun findsTheLineBeingSung() {
        val l = Lyrics(listOf(LyricLine(1.0, "a"), LyricLine(4.0, "b")), "", null)
        assertEquals(listOf(-1, 0, 0, 1, 1), listOf(0.5, 1.0, 3.8, 3.95, 9.0).map(l::lineAt))
        assertEquals(-1, Lyrics(emptyList(), "", null).lineAt(5.0))
        // Looks again exactly when the next line is due.
        assertEquals(200.0, l.untilNext(0, 3.7, 1f).toDouble(), 1.0)
        assertEquals(100.0, l.untilNext(0, 3.7, 2f).toDouble(), 1.0)
        assertEquals(500L, l.untilNext(1, 9.0, 1f))
    }

    @Test
    fun delaysLyricsByAVideoIntro() {
        val l = Lyrics(listOf(LyricLine(170.0, "a")), "", 180.0)
        assertEquals(20.0, l.shift(song, 200.0), 0.01)
        assertEquals(0.0, l.shift(song, 181.0), 0.01)
        assertEquals(1.5, l.shift(song.copy(sync = "exact", lyricOffset = 1.5), 200.0), 0.01)
        // A backup upload with a longer intro: the checked timing is not for this one.
        assertEquals(40.0, l.shift(song.copy(sync = "exact", lyricOffset = 1.5), 220.0), 0.01)
    }

    @Test
    fun asksTheWebsiteAndRemembersTheAnswer() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""{"syncedLyrics":"[00:01]Hi","plainLyrics":null,"recordDuration":190}"""))
        server.enqueue(MockResponse().setResponseCode(404))
        val client = LyricsClient(OkHttpClient(), server.url("/").toString().trimEnd('/'))
        assertEquals("Hi", client.get(song)!!.lines[0].text)
        assertEquals("Hi", client.get(song)!!.lines[0].text)
        assertEquals("/api/lyrics?artist=Artist&track=Title&duration=200", server.takeRequest().path)
        assertNull(client.get(song.copy(id = "b")))
        assertNull(client.get(song.copy(id = "c", sync = "none")))
        assertEquals(2, server.requestCount)
        server.shutdown()
    }
}
