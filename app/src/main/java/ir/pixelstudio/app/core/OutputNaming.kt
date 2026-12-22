package ir.pixelstudio.app.core

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object OutputNaming {
    const val MIME_MP4 = "video/mp4"
    const val ALBUM_DIR = "PixelStudio"
    const val RELATIVE_PATH = "Movies/$ALBUM_DIR"

    /** Builds a safe MP4 file name, e.g. PixelStudio_20261222_183000_9x16.mp4 */
    fun fileName(aspect: AspectRatio, timestampMs: Long, suffix: Int = 0): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(timestampMs))
        val ar = aspect.id.replace(":", "x")
        val extra = if (suffix > 0) "_$suffix" else ""
        return "PixelStudio_${stamp}_${ar}${extra}.mp4"
    }

    fun titleFromTopic(topic: String, fallback: String = "پروژه بی‌نام"): String {
        val cleaned = topic.trim().replace(Regex("\\s+"), " ")
        if (cleaned.isEmpty()) return fallback
        return if (cleaned.length <= 48) cleaned else cleaned.take(47).trimEnd() + "…"
    }
}
