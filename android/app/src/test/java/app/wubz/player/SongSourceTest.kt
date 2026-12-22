package app.wubz.player

import java.io.IOException
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

class SongSourceTest {
    private val audio = ByteArray(2500) { (it * 7).toByte() }
    private val blocked = mutableSetOf<String>()
    private val cutOff = mutableSetOf<String>() // serve only the first 1000 bytes
    private val server = MockWebServer()
    private val client = OkHttpClient()

    @Before
    fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path!!.trim('/') in blocked) return MockResponse().setResponseCode(403)
                val (from, to) = Regex("""bytes=(\d+)-(\d+)""").matchEntire(request.getHeader("Range")!!)!!.destructured
                if (request.path!!.trim('/') in cutOff && from.toInt() >= 1000) return MockResponse().setResponseCode(403)
                val end = minOf(to.toInt(), audio.size - 1)
                return MockResponse().setResponseCode(206)
                    .setHeader("Content-Range", "bytes $from-$end/${audio.size}")
                    .setBody(Buffer().write(audio, from.toInt(), end - from.toInt() + 1))
            }
        }
        server.start()
    }

    @After
    fun stop() = server.shutdown()

    private fun url(path: String) = server.url("/$path").toString()

    private fun RangedStream.readAll() = readAll(::read)
    private fun SongStream.readAll() = readAll(::read)

    private fun readAll(read: (ByteArray, Int, Int) -> Int): ByteArray {
        val out = Buffer()
        val buffer = ByteArray(300)
        while (true) {
            val n = read(buffer, 0, buffer.size)
            if (n < 0) return out.readByteArray()
            out.write(buffer, 0, n)
        }
    }

    @Test
    fun joinsChunksIntoTheWholeFile() {
        assertArrayEquals(audio, RangedStream(client, url("a"), 0, 1000).readAll())
        assertEquals(3, server.requestCount)
    }

    @Test
    fun startsFromTheMiddle() {
        assertArrayEquals(audio.copyOfRange(1700, 2500), RangedStream(client, url("a"), 1700, 500).readAll())
    }

    @Test
    fun usesABackupVideoWhenTheFirstIsBlockedOrMissing() {
        blocked += "a"
        val source = SongSource(client) { id, _ -> if (id == "b") throw IOException("removed") else url(id) }
        assertArrayEquals(audio, source.open("a,b,c", 0).readAll())
    }

    @Test
    fun getsANewLinkForTheSameVideoWhenOneStopsWorking() {
        val resolved = mutableListOf<String>()
        val source = SongSource(client) { id, _ -> resolved += id; url("$id${resolved.size}") }
        source.open("a,b", 0).close()
        blocked += "a1"
        source.open("a,b", 1000).close()
        assertEquals(listOf("a", "a"), resolved)
    }

    @Test
    fun carriesOnWithNewLinksWhenOneIsCutOffMidSong() {
        cutOff += setOf("a1", "a2")
        var count = 0
        val source = SongSource(client, chunk = 1000) { id, _ -> count++; url("$id$count") }
        assertArrayEquals(audio, source.open("a,b", 0).readAll())
        assertEquals(3, count)
    }

    @Test
    fun reusesALinkUntilItIsOld() {
        var time = 0L
        var count = 0
        val source = SongSource(client, now = { time }) { id, _ -> count++; url(id) }
        source.open("a", 0).close()
        source.open("a", 10).close()
        assertEquals(1, count)
        time = 5 * 60 * 60 * 1000L
        source.open("a", 0).close()
        assertEquals(2, count)
    }

    @Test
    fun reportsWhenNothingPlays() {
        val source = SongSource(client) { _, _ -> throw IOException("removed") }
        assertThrows(SongUnavailableException::class.java) { source.open("a,b", 0) }
    }

    @Test
    fun beingOfflineIsNotTheSongsFault() {
        var tries = 0
        val source = SongSource(client) { _, _ -> tries++; throw IOException(java.net.UnknownHostException()) }
        val e = assertThrows(IOException::class.java) { source.open("a,b", 0) }
        assertEquals(true, e.isOffline())
        assertEquals(1, tries)
    }

    @Test
    fun savedPartsOnlyContinueFromTheSameFile() {
        val pins = Pins.InMemory()
        blocked += "a"
        SongSource(client, pins) { id, _ -> url(id) }.open("a,b", 0).close()
        // After a restart the first video works again, but the saved part came from the second.
        blocked.clear()
        val asked = mutableListOf<String>()
        SongSource(client, pins) { id, _ -> asked += id; url(id) }.open("a,b", 900).close()
        assertEquals(listOf("b"), asked)
        pins.set(SongSource.key("a,b", Quality.Normal), Pins.Pin("b", 9))
        assertThrows(IOException::class.java) { SongSource(client, pins) { id, _ -> url(id) }.open("a,b", 900) }
    }
}
