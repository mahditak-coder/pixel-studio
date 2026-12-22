package ir.pixelstudio.app.render

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File

/**
 * Encodes mono 16-bit PCM as AAC-LC into an M4A (MP4) container with MediaCodec + MediaMuxer.
 * Device only: not tested on a real phone.
 */
class AudioPcmEncoder(
    private val outputFile: File,
    private val sampleRate: Int = SAMPLE_RATE,
    private val channels: Int = 1,
    private val bitrate: Int = 96_000,
) {
    private var codec: MediaCodec? = null
    private var muxer: MediaMuxer? = null
    private var trackIndex = -1
    private var muxerStarted = false
    private var released = false
    private val bufferInfo = MediaCodec.BufferInfo()

    fun encode(samples: ShortArray) {
        try {
            start()
            val c = codec ?: error("Audio encoder not started")
            val chunkSamples = 1024
            var offset = 0
            while (offset < samples.size) {
                val n = minOf(chunkSamples, samples.size - offset)
                val inIndex = c.dequeueInputBuffer(20_000)
                if (inIndex < 0) error("کدک صدا ورودی نگرفت (Timeout).")
                val buf = c.getInputBuffer(inIndex) ?: error("input buffer صدا خالی است.")
                buf.clear()
                for (i in 0 until n) {
                    val s = samples[offset + i].toInt()
                    buf.put((s and 0xFF).toByte())
                    buf.put(((s shr 8) and 0xFF).toByte())
                }
                val ptsUs = offset.toLong() * 1_000_000L / sampleRate
                c.queueInputBuffer(inIndex, 0, n * 2, ptsUs, 0)
                offset += n
                drain(c, false)
            }
            val eosPts = samples.size.toLong() * 1_000_000L / sampleRate
            val inIndex = c.dequeueInputBuffer(20_000)
            if (inIndex >= 0) {
                c.queueInputBuffer(inIndex, 0, 0, eosPts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            }
            var attempts = 0
            while (attempts < 400) {
                if (drain(c, true)) break
                attempts++
            }
            if (!muxerStarted) error("ضبط صدای AAC شروع نشد: کدک صدا خروجی نداد.")
            try { c.stop() } catch (_: Exception) {}
            c.release()
            codec = null
            muxer?.stop()
            muxer?.release()
            muxer = null
            muxerStarted = false
            released = true
        } catch (e: Throwable) {
            abort()
            throw e
        }
    }

    private fun start() {
        outputFile.parentFile?.mkdirs()
        val format = MediaFormat.createAudioFormat(MIME, sampleRate, channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val c = MediaCodec.createEncoderByType(MIME)
        try {
            c.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            c.start()
            codec = c
            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        } catch (e: Throwable) {
            try { c.stop() } catch (_: Exception) {}
            try { c.release() } catch (_: Exception) {}
            codec = null
            outputFile.delete()
            throw e
        }
    }

    /** Returns true when the end-of-stream marker was seen. */
    private fun drain(c: MediaCodec, endOfStream: Boolean): Boolean {
        val m = muxer ?: return true
        while (true) {
            val outIndex = c.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000 else 0)
            if (outIndex == MediaCodec.INFO_TRY_AGAIN_LATER) {
                return false
            } else if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                if (!muxerStarted) {
                    trackIndex = m.addTrack(c.outputFormat)
                    m.start()
                    muxerStarted = true
                }
            } else if (outIndex >= 0) {
                val encoded = c.getOutputBuffer(outIndex) ?: error("output buffer صداست خالی است.")
                val isConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                if (bufferInfo.size != 0 && muxerStarted && !isConfig) {
                    encoded.position(bufferInfo.offset)
                    encoded.limit(bufferInfo.offset + bufferInfo.size)
                    m.writeSampleData(trackIndex, encoded, bufferInfo)
                }
                val eos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                c.releaseOutputBuffer(outIndex, false)
                if (eos) return true
            }
        }
    }

    fun abort() {
        if (released) return
        released = true
        try { codec?.stop() } catch (_: Exception) {}
        try { codec?.release() } catch (_: Exception) {}
        codec = null
        try { muxer?.stop() } catch (_: Exception) {}
        try { muxer?.release() } catch (_: Exception) {}
        muxer = null
        muxerStarted = false
        outputFile.delete()
    }

    companion object {
        const val MIME = MediaFormat.MIMETYPE_AUDIO_AAC
        const val SAMPLE_RATE = 44100
    }
}
