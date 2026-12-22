package app.wubz.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import androidx.annotation.OptIn
import androidx.core.content.edit
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.FileDataSource
import androidx.media3.datasource.cache.CacheDataSink
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

/** Feeds the player from [SongSource]. Songs are addressed as wubz://song/id1,id2. */
@OptIn(UnstableApi::class)
class SongDataSource(private val source: SongSource, private val quality: Quality) : BaseDataSource(true) {
    private var uri: Uri? = null
    private var stream: SongStream? = null
    private var remaining = 0L
    private var started = false

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        val s = source.open(dataSpec.uri.lastPathSegment.orEmpty(), dataSpec.position, quality)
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
}

/** Songs already played, kept on the phone so replays and seeks need no data. */
@OptIn(UnstableApi::class)
class SongCache private constructor(private val context: Context) {
    private val settings = Settings.get(context)
    private val pins = SavedPins(context)
    private val source = SongSource(YouTube.client, pins) { id, quality -> YouTube.audioUrl(id, quality) }
    private val cache = SimpleCache(
        File(context.cacheDir, "songs"),
        LeastRecentlyUsedCacheEvictor(settings.cacheMb.toLong() * 1024 * 1024),
        StandaloneDatabaseProvider(context),
    )
    private val network = context.getSystemService(ConnectivityManager::class.java)

    val sizeMb get() = (cache.cacheSpace / (1024 * 1024)).toInt()

    fun clear() {
        for (key in cache.keys) cache.removeResource(key)
        pins.clear()
    }

    /** The player makes one source per song it loads, so a song never changes quality halfway. */
    val factory = DataSource.Factory {
        val quality = if (network.isActiveNetworkMetered) settings.mobileQuality else settings.wifiQuality
        CacheDataSource.Factory()
            .setCache(cache)
            .setCacheKeyFactory { SongSource.key(it.uri.lastPathSegment.orEmpty(), quality) }
            .setUpstreamDataSourceFactory { SongDataSource(source, quality) }
            .setCacheReadDataSourceFactory(FileDataSource.Factory())
            .setCacheWriteDataSinkFactory(CacheDataSink.Factory().setCache(cache))
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
            .createDataSource()
    }

    private class SavedPins(context: Context) : Pins {
        private val prefs = context.getSharedPreferences("pins", Context.MODE_PRIVATE)
        override fun get(key: String) = prefs.getString(key, null)?.split(" ")?.let { Pins.Pin(it[0], it[1].toLong()) }
        override fun set(key: String, pin: Pins.Pin?) = prefs.edit {
            if (pin == null) remove(key) else putString(key, "${pin.videoId} ${pin.total}")
        }
        fun clear() = prefs.edit { clear() }
    }

    companion object {
        @Volatile
        private var instance: SongCache? = null

        fun get(context: Context): SongCache = instance ?: synchronized(this) {
            instance ?: SongCache(context.applicationContext).also { instance = it }
        }
    }
}
