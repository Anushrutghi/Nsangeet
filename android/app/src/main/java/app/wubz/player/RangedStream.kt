package app.wubz.player

import java.io.IOException
import java.io.InputStream
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

class HttpStatusException(val code: Int) : IOException("HTTP $code")

/**
 * Reads a URL as a series of small ranged requests. YouTube slows down or
 * refuses (403) one long request for a whole song, but serves ranges at full speed.
 */
class RangedStream(
    private val client: OkHttpClient,
    private val url: String,
    start: Long,
    private val chunk: Long = 512 * 1024,
) {
    private var position = start
    private var chunkEnd = start
    private var response: Response? = null
    private var body: InputStream? = null

    /** Size of the whole file. */
    var total = 0L
        private set

    init {
        openChunk()
    }

    private fun openChunk() {
        close()
        val request = Request.Builder().url(url)
            .header("Range", "bytes=$position-${position + chunk - 1}")
            .build()
        val r = client.newCall(request).execute()
        val range = r.header("Content-Range")?.let { RANGE.matchEntire(it) }
        if (r.code != 206 || range == null || range.groupValues[1].toLong() != position) {
            r.close()
            throw HttpStatusException(r.code)
        }
        response = r
        body = r.body!!.byteStream()
        chunkEnd = range.groupValues[2].toLong() + 1
        total = range.groupValues[3].toLong()
    }

    /** Returns -1 at the end of the file. */
    fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (position >= total) return -1
        if (position >= chunkEnd) openChunk()
        val want = minOf(length.toLong(), chunkEnd - position).toInt()
        val n = body!!.read(buffer, offset, want)
        if (n < 0) throw IOException("Connection ended early at $position of $total")
        position += n
        return n
    }

    fun close() {
        response?.close()
        response = null
        body = null
    }

    private companion object {
        val RANGE = Regex("""bytes (\d+)-(\d+)/(\d+)""")
    }
}
