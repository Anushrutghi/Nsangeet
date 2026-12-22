package app.wubz.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec

/** Feeds the player from [SongSource]. Songs are addressed as wubz://song/id1,id2. */
@OptIn(UnstableApi::class)
class SongDataSource(private val source: SongSource) : BaseDataSource(true) {
    private var uri: Uri? = null
    private var stream: SongStream? = null
    private var remaining = 0L
    private var started = false

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        val s = source.open(dataSpec.uri.lastPathSegment.orEmpty(), dataSpec.position)
        stream = s
        uri = dataSpec.uri
        val left = s.total - dataSpec.position
        remaining = if (dataSpec.length == C.LENGTH_UNSET.toLong()) left else minOf(dataSpec.length, left)
        started = true
        transferStarted(dataSpec)
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining <= 0) return C.RESULT_END_OF_INPUT
        val n = stream!!.read(buffer, offset, minOf(length.toLong(), remaining).toInt())
        if (n < 0) return C.RESULT_END_OF_INPUT
        remaining -= n
        bytesTransferred(n)
        return n
    }

    override fun getUri() = uri

    override fun close() {
        stream?.close()
        stream = null
        uri = null
        if (started) {
            started = false
            transferEnded()
        }
    }

    class Factory(private val source: SongSource) : DataSource.Factory {
        override fun createDataSource() = SongDataSource(source)
    }
}
