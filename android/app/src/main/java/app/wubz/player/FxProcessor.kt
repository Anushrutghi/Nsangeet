package app.wubz.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Timeline
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessorChain
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Runs the player's sound through [SoundShaper] and reports [Levels] for the moving bars, while they are [watched].
 * Every song comes out in stereo, so all effects work on all of them.
 */
@OptIn(UnstableApi::class)
class FxProcessor(
    private val watched: () -> Boolean = { false },
    private val onMono: (Boolean) -> Unit = {},
    /** What is known about the voice in a song, by the last part of its address. */
    private val voices: (String) -> VoiceMap? = { null },
    private val levels: ((FloatArray) -> Unit)?,
) : BaseAudioProcessor() {
    @Volatile
    var fx = Fx()

    private var shaper: SoundShaper? = null
    private var meter: Levels? = null
    private var rate = 0
    private var ended = false
    /** The song that is on, and which of its sounds comes next. */
    private var song: String? = null
    private var place = 0L
    private var raw = ShortArray(0)
    private var pcm = ShortArray(0)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        return AudioProcessor.AudioFormat(inputAudioFormat.sampleRate, 2, C.ENCODING_PCM_16BIT)
    }

    override fun onQueueEndOfStream() { ended = true }

    /** The player says which song comes, and from where. Remix plays only a part of a song, and counts from its start. */
    private fun find(stream: AudioProcessor.StreamMetadata) {
        song = null
        val uid = stream.periodUid ?: return
        if (stream.positionOffsetUs == C.TIME_UNSET || stream.timeline.getIndexOfPeriod(uid) == C.INDEX_UNSET) return
        val period = stream.timeline.getPeriodByUid(uid, Timeline.Period())
        val at = stream.positionOffsetUs - period.positionInWindowUs
        place = Math.round(at / 1e6 * inputAudioFormat.sampleRate)
        song = stream.timeline.getWindow(period.windowIndex, Timeline.Window()).mediaItem.localConfiguration?.uri?.lastPathSegment
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        find(streamMetadata)
        val now = inputAudioFormat.sampleRate
        // After an end the sound goes on, as when the speed changes: a new start there would be heard as a gap.
        // Without one the user went elsewhere in the song, and old echoes don't belong there.
        if (!ended || shaper == null || now != rate) {
            shaper = if (now > 0) SoundShaper(now, onMono) else null
            meter = if (now > 0 && levels != null) Levels(now, 2, levels) else null
            rate = now
        }
        ended = false
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val channels = inputAudioFormat.channelCount
        val frames = inputBuffer.remaining() / 2 / channels
        if (frames == 0) return
        if (raw.size < frames * channels) raw = ShortArray(frames * channels)
        if (pcm.size < frames * 2) pcm = ShortArray(frames * 2)
        inputBuffer.order(ByteOrder.nativeOrder()).asShortBuffer().get(raw, 0, frames * channels)
        inputBuffer.position(inputBuffer.limit())
        toStereo(raw, channels, frames, pcm)
        shaper?.let {
            it.set(fx)
            it.at(if (fx.voice > 0) song?.let(voices) else null, place)
            it.run(pcm, frames * 2)
        }
        place += frames
        if (watched()) meter?.read(pcm, frames * 2)
        val out = replaceOutputBuffer(frames * 4)
        out.asShortBuffer().put(pcm, 0, frames * 2)
        out.position(0)
        out.limit(frames * 4)
    }

    override fun onReset() {
        shaper = null
        meter = null
        rate = 0
        ended = false
    }
}

/** Mixes one or many channels down to two. Center and back go to both sides, and the bass channel of cinemas is left out. */
internal fun toStereo(from: ShortArray, channels: Int, frames: Int, to: ShortArray) {
    if (channels == 2) return from.copyInto(to, 0, 0, frames * 2).let { }
    if (channels == 1) {
        for (i in 0 until frames) {
            to[i * 2] = from[i]
            to[i * 2 + 1] = from[i]
        }
        return
    }
    for (i in 0 until frames) {
        val at = i * channels
        var l = from[at].toFloat()
        var r = from[at + 1].toFloat()
        val center = channels != 4
        if (center) {
            l += from[at + 2] * 0.7f
            r += from[at + 2] * 0.7f
        }
        var c = if (channels == 4) 2 else if (channels >= 6) 4 else 3
        while (c + 1 < channels) {
            l += from[at + c] * 0.7f
            r += from[at + c + 1] * 0.7f
            c += 2
        }
        to[i * 2] = (l * 0.6f).toInt().coerceIn(-32768, 32767).toShort()
        to[i * 2 + 1] = (r * 0.6f).toInt().coerceIn(-32768, 32767).toShort()
    }
}

/** Plays songs faster, slower, higher or lower with [Tempo]. Off at the usual speed and pitch, and then songs pass untouched. */
@OptIn(UnstableApi::class)
class TempoProcessor : BaseAudioProcessor() {
    var speed = 1f
    var pitch = 1f

    private var tempo: Tempo? = null
    private var rate = 0
    private var ended = false
    private var was = false
    private var pcm = ShortArray(0)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount != 2) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        return inputAudioFormat
    }

    override fun isActive() = super.isActive() && (speed != 1f || pitch != 1f)

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        val now = inputAudioFormat.sampleRate
        if (now > 0 && isActive) {
            if (tempo == null || now != rate) tempo = Tempo(now) else if (!ended || !was) tempo?.clear()
            rate = now
            tempo?.set(speed.toDouble(), pitch.toDouble())
        }
        was = isActive
        ended = false
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining() / 2
        if (size == 0) return
        if (pcm.size < size) pcm = ShortArray(size)
        inputBuffer.order(ByteOrder.nativeOrder()).asShortBuffer().get(pcm, 0, size)
        inputBuffer.position(inputBuffer.limit())
        val t = tempo ?: return
        t.put(pcm, size)
        give(t)
    }

    override fun onQueueEndOfStream() {
        ended = true
        val t = tempo ?: return
        t.end()
        give(t)
    }

    private fun give(t: Tempo) {
        t.take { sound, size ->
            // The end can come while the last sounds still wait to be read.
            val old = if (hasPendingOutput()) super.getOutput() else null
            val before = old?.let { b -> ByteArray(b.remaining()).also(b::get) }
            val out = replaceOutputBuffer(size * 2 + (before?.size ?: 0))
            if (before != null) out.put(before)
            out.asShortBuffer().put(sound, 0, size)
            out.position(0)
            out.limit(size * 2 + (before?.size ?: 0))
        }
    }

    override fun onReset() {
        tempo = null
        rate = 0
        ended = false
        was = false
    }
}

/** Everything a song goes through on its way to the speaker. */
@OptIn(UnstableApi::class)
private class SoundChain(fx: FxProcessor) : AudioProcessorChain {
    private val silence = SilenceSkippingAudioProcessor()
    private val tempo = TempoProcessor()
    private val all = arrayOf(fx, silence, tempo)

    override fun getAudioProcessors(): Array<AudioProcessor> = arrayOf(*all)

    override fun applyPlaybackParameters(playbackParameters: PlaybackParameters): PlaybackParameters {
        tempo.speed = playbackParameters.speed
        tempo.pitch = playbackParameters.pitch
        return playbackParameters
    }

    override fun applySkipSilenceEnabled(skipSilenceEnabled: Boolean): Boolean {
        silence.setEnabled(skipSilenceEnabled)
        return skipSilenceEnabled
    }

    override fun getMediaDuration(playoutDuration: Long) = if (tempo.isActive) (playoutDuration * tempo.speed.toDouble()).toLong() else playoutDuration

    override fun getSkippedOutputFrameCount() = silence.skippedFrames
}

@OptIn(UnstableApi::class)
class FxRenderers(context: Context, private val fx: FxProcessor) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink =
        DefaultAudioSink.Builder(context)
            .setAudioProcessorChain(SoundChain(fx))
            // Sound that waits here has its effects already, so less of it means that a change is heard
            // sooner. But a phone that is busy or saves power stutters when there is too little.
            .setAudioTrackBufferSizeProvider(
                DefaultAudioTrackBufferSizeProvider.Builder().setMinPcmBufferDurationUs(300_000).setMaxPcmBufferDurationUs(750_000).build(),
            )
            .build()
}
