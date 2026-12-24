package app.wubz.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Runs the player's sound through [SoundShaper] and reports [Levels] for the moving bars, while they are [watched]. */
@OptIn(UnstableApi::class)
class FxProcessor(private val watched: () -> Boolean = { false }, private val levels: ((FloatArray) -> Unit)?) : BaseAudioProcessor() {
    @Volatile
    var fx = Fx()

    private var shaper: SoundShaper? = null
    private var meter: Levels? = null
    private var pcm = ShortArray(0)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        return inputAudioFormat
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        val f = inputAudioFormat
        val simple = f.channelCount in 1..2
        shaper = if (simple) SoundShaper(f.sampleRate, f.channelCount) else null
        meter = if (simple && levels != null) Levels(f.sampleRate, f.channelCount, levels) else null
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining() / 2
        if (size == 0) return
        if (pcm.size < size) pcm = ShortArray(size)
        val out = replaceOutputBuffer(size * 2)
        val meter = meter.takeIf { watched() }
        shaper?.set(fx)
        inputBuffer.order(ByteOrder.nativeOrder()).asShortBuffer().get(pcm, 0, size)
        inputBuffer.position(inputBuffer.limit())
        shaper?.run(pcm, size)
        meter?.read(pcm, size)
        out.asShortBuffer().put(pcm, 0, size)
        out.position(0)
        out.limit(size * 2)
    }

    override fun onReset() {
        shaper = null
        meter = null
    }
}

@OptIn(UnstableApi::class)
class FxRenderers(context: Context, private val fx: FxProcessor) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink =
        DefaultAudioSink.Builder(context)
            .setAudioProcessors(arrayOf(fx))
            // Sound that waits here has its effects already, so less of it means that a change is heard
            // sooner. The usual is 250 to 750 ms; much less than this could stutter on a slow phone.
            .setAudioTrackBufferSizeProvider(
                DefaultAudioTrackBufferSizeProvider.Builder().setMinPcmBufferDurationUs(200_000).setMaxPcmBufferDurationUs(400_000).build(),
            )
            .build()
}
