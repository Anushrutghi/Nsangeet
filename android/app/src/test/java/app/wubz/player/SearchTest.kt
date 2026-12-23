package app.wubz.player

import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTest {
    private fun song(title: String, artist: String, id: String = title, seconds: Int = 200, art: String? = null) =
        Song(id, title, artist, "", listOf(id), seconds, art = art)

    private val catalog = Catalog(Song.listToJson(listOf(song("Starboy", "The Weeknd", "cat"))), "[]")

    @Test
    fun oneListWithoutDuplicates() {
        val feed = SearchFeed("starboy", catalog) { _, kind, next ->
            if (kind == Kind.Songs && next == null) {
                Results(listOf(song("Starboy (feat. Daft Punk)", "The Weeknd", "y1", art = "cover"), song("Starboy (Remix)", "The Weeknd", "y2")), 2)
            } else if (kind == Kind.Songs) {
                Results(listOf(song("STARBOY", "The Weeknd", "y3")), null)
            } else {
                Results(listOf(song("Starboy cover", "Someone", "v1"), song("Starboy 1 hour", "X", "v2", 3600)), null)
            }
        }
        assertEquals(listOf("cat"), feed.songs.map { it.id })
        feed.more()
        assertEquals(listOf("cat", "y2"), feed.songs.map { it.id })
        assertEquals("cover", feed.songs[0].art)
        feed.more()
        assertEquals(listOf("cat", "y2", "v1"), feed.songs.map { it.id })
        assertTrue(feed.done)
    }

    @Test
    fun versionsAreDifferentSongs() {
        assertEquals(songKey(song("Pyār", "A")), songKey(song("pyar [Official]", "A ft. B")))
        assertNotEquals(songKey(song("Pyar", "A")), songKey(song("Pyar (Live)", "A")))
        assertNotEquals(songKey(song("माया", "A")), songKey(song("मया", "A")))
    }

    @Test
    fun titlesLoseTheirClutter() {
        assertEquals("Starboy" to "The Weeknd", tidyTitle("The Weeknd - Starboy (Official Video)", "The Weeknd"))
        assertEquals("Samarpan" to "Sabin Rai", tidyTitle("Samarpan", "Sabin Rai - Topic"))
        assertEquals("Maya (Live)" to "X", tidyTitle("Maya (Live)", "X"))
    }

    @Test
    fun readsSpotifyLinksAndMatchesSongs() {
        val server = MockWebServer()
        val json = """{"props":{"pageProps":{"state":{"data":{"entity":{"name":"Mix","trackList":[{"title":"Starboy","subtitle":"The Weeknd,\u00a0Daft Punk","duration":230000}]}}}}}}"""
        server.enqueue(MockResponse().setBody("""<html><script id="__NEXT_DATA__" type="application/json">$json</script></html>"""))
        val spotify = Spotify(
            OkHttpClient(),
            { _, _, _ -> Results(listOf(song("Starboy", "Someone Else", "x", 231), song("Starboy", "The Weeknd", "right", 231)), null) },
            server.url("/").toString().trimEnd('/'),
        )
        val link = "https://open.spotify.com/intl-de/playlist/37i9dQZF1DXcBWIGoYBM5M?si=1"
        assertTrue(Spotify.isLink(link))
        assertFalse(Spotify.isLink("sabin rai"))
        val list = spotify.read(link)
        assertEquals("/embed/playlist/37i9dQZF1DXcBWIGoYBM5M", server.takeRequest().path)
        assertEquals("Mix", list.name)
        assertEquals(SpotifyTrack("Starboy", "The Weeknd, Daft Punk", 230), list.tracks.single())
        assertEquals("right", spotify.match(list.tracks[0])?.id)
        assertNull(spotify.match(SpotifyTrack("Another song", "Nobody", 100)))
        server.shutdown()
    }

    @Test
    fun updatesAreSavedOnlyWhenWhole() {
        val server = MockWebServer()
        val url = server.url("/wubz.apk").toString()
        val file = java.io.File(java.nio.file.Files.createTempDirectory("wubz").toFile(), "update/wubz.apk")
        val body = "x".repeat(300_000)
        server.enqueue(MockResponse().setBody(body).setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY))
        assertTrue(runCatching { download(OkHttpClient(), url, file) {} }.isFailure)
        assertFalse(file.exists())
        server.enqueue(MockResponse().setBody(body))
        val parts = mutableListOf<Float>()
        download(OkHttpClient(), url, file) { parts += it }
        assertEquals(300_000L, file.length())
        assertEquals(1f, parts.last(), 0.01f)
        server.shutdown()
    }

    @Test
    fun onlyTheExactUpdateIsKept() {
        val server = MockWebServer()
        val url = server.url("/wubz.apk").toString()
        val file = java.io.File(java.nio.file.Files.createTempDirectory("wubz").toFile(), "update/wubz.apk")
        val abc = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad" // the SHA-256 of "abc"
        fun get(sha: String) = runCatching { downloadExact(OkHttpClient(), url, sha, file) {} }.isSuccess
        assertFalse(get("")) // no fingerprint: not even asked for
        assertEquals(0, server.requestCount)
        server.enqueue(MockResponse().setBody("abd"))
        assertFalse(get(abc))
        assertFalse(file.exists())
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "/other.apk"))
        assertFalse(get(abc))
        assertEquals(2, server.requestCount) // did not go to the other address
        server.enqueue(MockResponse().setBody("abc"))
        assertTrue(get(abc))
        assertTrue(get(abc)) // still there: no second download
        assertEquals(3, server.requestCount)
        server.shutdown()
    }

    @Test
    fun importsOnlyWhatIsSurelyTheSameSong() {
        fun best(track: SpotifyTrack, vararg songs: Song) = Spotify(OkHttpClient(), { _, _, _ -> Results(songs.toList(), null) }).match(track)?.id
        val maya = SpotifyTrack("Lekaki He Maya", "Kandara", 236)
        assertEquals("alike", best(maya, song("Lekaki Hey Maya", "Kandara", "alike", 236)))
        assertNull(best(maya, song("Lekaki Hey Maya", "Kandara", "long", 424)))
        assertNull(best(SpotifyTrack("Ko Hola Tyo", "Sunil Giri", 280), song("Timi Aauchauki (Ko Hola Tyo) - Ko Hola Tyo 2", "Sunil Giri", "two", 281)))
        assertNull(best(SpotifyTrack("Sapana", "Lov X", 153), song("Sapana (Live)", "Lov X", "live", 153)))
        assertEquals("film", best(SpotifyTrack("Pardesiya - From \"Param Sundari\"", "Sonu Nigam", 232), song("Pardesiya (From \"Param Sundari\")", "Sonu Nigam", "film", 232)))
        assertEquals("here", Spotify(OkHttpClient(), { _, _, _ -> error("no need") }).match(maya, listOf(song("Lekaki He Maya", "Kandara", "here", 236)))?.id)
    }
}
