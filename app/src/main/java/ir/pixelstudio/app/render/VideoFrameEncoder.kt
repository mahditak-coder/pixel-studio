package ir.pixelstudio.app.render

import android.graphics.Bitmap
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import ir.pixelstudio.app.core.Timebase
import ir.pixelstudio.app.core.YuvMath
import java.io.File
import java.nio.ByteBuffer

/**
 * H.264 encoder that takes ARGB Bitmaps one at a time (no frame buffering in RAM),
 * converts them to YUV420, encodes with MediaCodec and muxes into an MP4 with MediaMuxer.
 * Video only: no audio track is produced.
 */
class VideoFrameEncoder(
    private val width: Int,
    private val height: Int,
    private val fps: Int,
    private val outputFile: File,
    private val bitrate: Int = defaultBitrate(width, height, fps),
) {
    private var codec: MediaCodec? = null
    private var muxer: MediaMuxer? = null
    private var trackIndex = -1
    private var muxerStarted = false
    private var released = false
    private var pixels = IntArray(width * height)
    private val bufferInfo = MediaCodec.BufferInfo()

    fun start() {
        outputFile.parentFile?.mkdirs()
        val format = MediaFormat.createVideoFormat(MIME, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
            // Explicit BT.709 limited-range SDR metadata, matching YuvMath's BT.601 matrix closely enough
            // for pixel art and telling every player the exact color space of the stream.
            setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
            setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
            setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
        }
        val c = MediaCodec.createEncoderByType(MIME)
        try {
            c.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            c.start()
            codec = c
            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        } catch (e: Exception) {
            try { c.stop() } catch (_: Exception) {}
            try { c.release() } catch (_: Exception) {}
            codec = null
            outputFile.delete()
            throw e
        }
    }

    /** Encodes one frame. Call in order with frameIndex = 0,1,2,... */
    fun encodeFrame(bitmap: Bitmap, frameIndex: Int) {
        val c = codec ?: error("Encoder not started")
        require(bitmap.width == width && bitmap.height == height) { "Bitmap size mismatch" }
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val yuv = YuvMath.argbToYuv420Planar(pixels, width, height)
        val ptsUs = Timebase.framePtsUs(frameIndex, fps)

        val inIndex = c.dequeueInputBuffer(30_000)
        if (inIndex < 0) error("کدک ورودی برای فریم ${frameIndex + 1} نگرفت (Timeout).")
        try {
            val image: Image? = c.getInputImage(inIndex)
            if (image != null) {
                fillImage(image, yuv.y, yuv.u, yuv.v)
                c.queueInputBuffer(inIndex, 0, width * height * 3 / 2, ptsUs, 0)
            } else {
                val buf = c.getInputBuffer(inIndex) ?: error("input buffer is null")
                buf.clear()
                buf.put(yuv.y)
                buf.put(yuv.u)
                buf.put(yuv.v)
                c.queueInputBuffer(inIndex, 0, yuv.y.size + yuv.u.size + yuv.v.size, ptsUs, 0)
            }
        } finally {
            // Image is only valid until the buffer is queued/returned; nothing to close here.
        }
        drain(false)
    }

    /** Flushes the encoder and finalizes the MP4. */
    fun finish() {
        val c = codec ?: error("Encoder not started")
        val inIndex = c.dequeueInputBuffer(30_000)
        if (inIndex >= 0) {
            c.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        }
        var attempts = 0
        while (attempts < 400) {
            val done = drain(true)
            if (done) break
            attempts++
        }
        if (!muxerStarted) {
            error("ضبط ویدیو شروع نشد: کدک خروجی نداد.")
        }
        try {
            codec?.stop()
        } catch (_: Exception) {
        }
        codec?.release()
        codec = null
        muxer?.stop()
        muxer?.release()
        muxer = null
        muxerStarted = false
        released = true
    }

    /** Stops and deletes the partial file. */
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

    /** Returns true when the end-of-stream marker was seen. */
    private fun drain(endOfStream: Boolean): Boolean {
        val c = codec ?: return true
        val m = muxer ?: return true
        while (true) {
            val outIndex = c.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000 else 0)
            if (outIndex == MediaCodec.INFO_TRY_AGAIN_LATER) {
                return false
            } else if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                if (!muxerStarted) {
                    val newFormat = c.outputFormat
                    // Ensure the muxer knows this track is video only.
                    trackIndex = m.addTrack(newFormat)
                    m.start()
                    muxerStarted = true
                }
            } else if (outIndex >= 0) {
                val encoded = c.getOutputBuffer(outIndex) ?: error("output buffer is null")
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

    private fun fillImage(image: Image, y: ByteArray, u: ByteArray, v: ByteArray) {
        val w = image.width
        val h = image.height
        // Y plane
        val yPlane = image.planes[0]
        val yBuf = yPlane.buffer
        val yRowStride = yPlane.rowStride
        val yPixStride = yPlane.pixelStride
        for (row in 0 until h) {
            var dst = row * yRowStride
            val src = row * w
            for (col in 0 until w) {
                yBuf.put(dst, y[src + col])
                dst += yPixStride
            }
        }
        // U and V planes (typically pixelStride 2 for semi-planar, 1 for planar)
        val cw = w / 2
        val ch = h / 2
        fillChroma(image.planes[1], u, cw, ch)
        fillChroma(image.planes[2], v, cw, ch)
    }

    private fun fillChroma(plane: Image.Plane, src: ByteArray, cw: Int, ch: Int) {
        val buf: ByteBuffer = plane.buffer
        val rowStride = plane.rowStride
        val pixStride = plane.pixelStride
        for (row in 0 until ch) {
            var dst = row * rowStride
            val srcRow = row * cw
            for (col in 0 until cw) {
                buf.put(dst, src[srcRow + col])
                dst += pixStride
            }
        }
    }

    companion object {
        const val MIME = "video/avc"

        fun defaultBitrate(width: Int, height: Int, fps: Int): Int {
            // Pixel art compresses well: ~0.10 bits per pixel per frame, clamped to 1.5..10 Mbps for 1080p.
            val bpp = 0.10
            val raw = (width.toLong() * height * fps * bpp).toLong()
            return raw.coerceIn(1_500_000L, 10_000_000L).toInt()
        }
    }
}
