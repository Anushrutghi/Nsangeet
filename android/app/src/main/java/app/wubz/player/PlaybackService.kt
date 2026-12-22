package app.wubz.player

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import org.json.JSONObject

private const val SONG = "song"

fun Song.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(videoIds.joinToString(","))
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setArtworkUri(Uri.parse(cover))
            .setExtras(Bundle().apply { putString(SONG, toJson().toString()) })
            .build(),
    )
    .build()

fun MediaItem.toSong(): Song? = mediaMetadata.extras?.getString(SONG)?.let { Song.fromJson(JSONObject(it)) }

/** Owns the player, so music carries on when the app is minimized or the phone is locked. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private lateinit var player: ExoPlayer
    private lateinit var store: Store
    private val handler = Handler(Looper.getMainLooper())
    private var failures = 0

    override fun onCreate() {
        super.onCreate()
        store = Store.get(this)
        val source = SongSource(YouTube.client) { YouTube.audioUrl(it) }
        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(SongDataSource.Factory(source))
                    // Keep trying through a switch from Wi-Fi to mobile data.
                    .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(6)),
            )
            .setLoadControl(
                DefaultLoadControl.Builder()
                    // Load most of a song ahead, so a weak signal doesn't interrupt it.
                    .setBufferDurationsMs(60_000, 300_000, 1_000, 2_500)
                    .build(),
            )
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true, // pause for calls and other apps
            )
            .setHandleAudioBecomingNoisy(true) // pause when headphones are unplugged
            .setWakeMode(C.WAKE_MODE_NETWORK) // keep CPU and Wi-Fi awake while locked
            .build()
        player.repeatMode = Player.REPEAT_MODE_ALL
        val saved = store.queue()
        if (saved.isNotEmpty()) {
            player.setMediaItems(saved.map { playable(it.toMediaItem()) }, store.index().coerceIn(saved.indices), store.position())
        }
        player.addListener(Events())
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        session = MediaSession.Builder(this, player)
            .setSessionActivity(openApp)
            .setCallback(AddSongs)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        savePlace()
        session?.release()
        session = null
        player.release()
        super.onDestroy()
    }

    private fun savePlace() = store.savePlace(player.currentMediaItemIndex, player.currentPosition)

    private val savePlaceOften = object : Runnable {
        override fun run() {
            savePlace()
            if (player.isPlaying) handler.postDelayed(this, 10_000)
        }
    }

    private inner class Events : Player.Listener {
        override fun onEvents(p: Player, events: Player.Events) {
            if (events.contains(Player.EVENT_TIMELINE_CHANGED)) {
                store.saveQueue(List(p.mediaItemCount) { p.getMediaItemAt(it).toSong() }.filterNotNull())
            }
            if (events.containsAny(Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)) {
                handler.removeCallbacks(savePlaceOften)
                savePlaceOften.run()
                if (p.isPlaying) {
                    failures = 0
                    p.currentMediaItem?.toSong()?.let(store::addRecent)
                }
            }
        }

        /** A song that can't be played is skipped; being offline is not the song's fault. */
        override fun onPlayerError(error: PlaybackException) {
            val offline = generateSequence<Throwable>(error) { it.cause }.any {
                it is UnknownHostException || it is ConnectException || it is SocketTimeoutException || it is SocketException
            }
            if (offline || !player.playWhenReady || !player.hasNextMediaItem() || ++failures > 3) return
            player.seekToNextMediaItem()
            player.prepare()
        }
    }

    /** Screens send songs; the playable address is added here. */
    private object AddSongs : MediaSession.Callback {
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> =
            Futures.immediateFuture(mediaItems.map(::playable).toMutableList())
    }

    private companion object {
        fun playable(item: MediaItem): MediaItem =
            item.buildUpon().setUri("wubz://song/${item.mediaId}").build()
    }
}
