package ir.pixelstudio.app.render

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

/**
 * Copies the video track of [videoFile] and the audio track of [audioFile] into one MP4 file.
 * Timestamps from both sources are kept as they are. Device only (MediaExtractor/MediaMuxer).
 */
object Mp4Muxer {
    private const val BUFFER_SIZE = 1024 * 1024

    fun merge(videoFile: File, audioFile: File, outputFile: File) {
        val vEx = MediaExtractor()
        val aEx = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            vEx.setDataSource(videoFile.absolutePath)
            aEx.setDataSource(audioFile.absolutePath)
            val vTrack = findTrack(vEx, "video/") ?: error("ترک تصویری در فایل موقت پیدا نشد.")
            val aTrack = findTrack(aEx, "audio/") ?: error("ترک صوتی در فایل موقت پیدا نشد.")
            vEx.selectTrack(vTrack)
            aEx.selectTrack(aTrack)
            val vFormat = vEx.getTrackFormat(vTrack)
            val aFormat = aEx.getTrackFormat(aTrack)

            outputFile.delete()
            val m = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = m
            val outV = m.addTrack(vFormat)
            val outA = m.addTrack(aFormat)
            m.start()
            copyTrack(vEx, outV, m)
            copyTrack(aEx, outA, m)
            m.stop()
            muxer = null
            m.release()
        } catch (e: Throwable) {
            try { muxer?.stop() } catch (_: Exception) {}
            try { muxer?.release() } catch (_: Exception) {}
            try { outputFile.delete() } catch (_: Exception) {}
            throw e
        } finally {
            try { vEx.release() } catch (_: Exception) {}
            try { aEx.release() } catch (_: Exception) {}
        }
    }

    private fun findTrack(extractor: MediaExtractor, mimePrefix: String): Int? {
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith(mimePrefix)) return i
        }
        return null
    }

    private fun copyTrack(extractor: MediaExtractor, outTrack: Int, muxer: MediaMuxer) {
        val buffer = ByteBuffer.allocate(BUFFER_SIZE)
        val info = MediaCodec.BufferInfo()
        while (true) {
            val size = extractor.readSampleData(buffer, 0)
            if (size < 0) break
            info.offset = 0
            info.size = size
            info.presentationTimeUs = extractor.sampleTime
            info.flags = if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
            muxer.writeSampleData(outTrack, buffer, info)
            extractor.advance()
        }
    }
}
