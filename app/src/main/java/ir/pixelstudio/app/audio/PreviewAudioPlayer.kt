package ir.pixelstudio.app.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import ir.pixelstudio.app.core.AudioMixdown
import ir.pixelstudio.app.core.CueTiming
import ir.pixelstudio.app.core.MusicSfx
import ir.pixelstudio.app.core.PcmClip
import ir.pixelstudio.app.core.WavAudio
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.max

/**
 * Plays the preview audio (narration + ducked music + SFX, same mixdown as export) from the
 * current preview time. Uses AudioTrack on-device; device playback is UNVERIFIED on a real phone.
 */
class PreviewAudioPlayer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    @Volatile
    private var track: AudioTrack? = null

    val isPlaying: Boolean get() = job?.isActive == true

    fun play(
        fromSeconds: Double,
        durationSeconds: Int,
        clips: List<PcmClip>,
        timings: List<CueTiming>,
        musicEnabled: Boolean,
        sfxEnabled: Boolean,
        musicVolume: Float,
    ) {
        stop()
        if (clips.isEmpty() || timings.isEmpty()) return
        job = scope.launch {
            try {
                val sampleRate = MusicSfx.SAMPLE_RATE
                val pcm = AudioMixdown.build(
                    clips = clips,
                    timings = timings,
                    totalMs = durationSeconds * 1000,
                    musicEnabled = musicEnabled,
                    sfxEnabled = sfxEnabled,
                    musicVolume = musicVolume,
                    sampleRate = sampleRate,
                    normalize = true,
                )
                val startSample = (fromSeconds * sampleRate).toInt().coerceIn(0, pcm.size)
                stream(pcm, sampleRate, startSample)
            } catch (e: CancellationException) {
                releaseTrack()
            } catch (e: Throwable) {
                releaseTrack()
            }
        }
    }

    /** Plays a decoded mono 16-bit WAV clip (used for voice samples). */
    fun playWav(wav: WavAudio) {
        stop()
        if (wav.samples.isEmpty() || wav.sampleRate <= 0) return
        job = scope.launch {
            try {
                stream(wav.samples, wav.sampleRate, 0)
            } catch (e: CancellationException) {
                releaseTrack()
            } catch (e: Throwable) {
                releaseTrack()
            }
        }
    }

    private suspend fun stream(pcm: ShortArray, sampleRate: Int, startSample: Int) {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        val at = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setBufferSizeInBytes(max(minBuf, 8192))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        track = at
        at.play()
        var offset = startSample
        val chunk = 2048
        while (offset < pcm.size && currentCoroutineContext().isActive) {
            val n = minOf(chunk, pcm.size - offset)
            val written = at.write(pcm, offset, n, AudioTrack.WRITE_BLOCKING)
            if (written < 0) break
            offset += n
        }
        try { at.stop() } catch (_: Exception) {}
        releaseTrack()
    }

    fun stop() {
        job?.cancel()
        job = null
        releaseTrack()
    }

    fun release() = stop()

    private fun releaseTrack() {
        val t = track
        track = null
        try { t?.pause() } catch (_: Exception) {}
        try { t?.flush() } catch (_: Exception) {}
        try { t?.release() } catch (_: Exception) {}
    }
}
