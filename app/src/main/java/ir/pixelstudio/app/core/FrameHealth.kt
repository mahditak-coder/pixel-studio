package ir.pixelstudio.app.core

/** Result of checking one rendered frame. */
data class FrameCheck(
    val blank: Boolean,
    val distinctColors: Int,
    val nonBlackRatio: Double,
    val hash: Long,
)

/**
 * Detects blank frames and stale (identical) stretches in the rendered video.
 * Pure Kotlin so it runs in JVM tests; ExportManager calls it on every captured frame.
 */
class FrameHealth(
    private val staleWarnFrames: Int = 120,
) {
    private var previousHash: Long? = null
    private var staleRun = 0
    private var maxStaleRun = 0
    private var firstHash: Long? = null
    private var uniqueHashes = HashSet<Long>()
    var frames = 0
        private set
    var blankFrames = 0
        private set

    fun check(argb: IntArray, width: Int, height: Int): FrameCheck {
        require(width > 0 && height > 0 && argb.size >= width * height)
        val stepX = maxOf(1, width / 64)
        val stepY = maxOf(1, height / 64)
        val colors = HashSet<Int>()
        var sampled = 0
        var nonBlack = 0
        var hash = 1469598103934665603L
        var y = 0
        while (y < height) {
            var x = 0
            while (x < width) {
                val p = argb[y * width + x]
                if (colors.size < 16) colors.add(p and 0x00FFFFFF)
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                if (r + g + b > 30) nonBlack++
                sampled++
                hash = (hash xor (p and 0x00FFFFFF).toLong()) * 1099511628211L
                x += stepX
            }
            y += stepY
        }
        val distinct = colors.size
        val ratio = if (sampled > 0) nonBlack.toDouble() / sampled else 0.0
        val blank = distinct <= 1
        frames++
        if (blank) blankFrames++
        if (firstHash == null) firstHash = hash
        if (uniqueHashes.size < 32) uniqueHashes.add(hash)
        if (hash == previousHash) {
            staleRun++
            if (staleRun > maxStaleRun) maxStaleRun = staleRun
        } else {
            staleRun = 0
        }
        previousHash = hash
        return FrameCheck(blank, distinct, ratio, hash)
    }

    /** Human-readable warnings after all frames were rendered. Empty when the video looks alive. */
    fun warnings(fps: Int): List<String> {
        val out = ArrayList<String>()
        if (frames == 0) return out
        if (uniqueHashes.size <= 1) {
            out += "انیمیشن در کل ویدیو هیچ تغییری ندارد؛ همه فریم‌ها یکسان هستند."
        } else if (maxStaleRun >= staleWarnFrames) {
            val seconds = String.format(java.util.Locale.US, "%.1f", maxStaleRun.toDouble() / fps)
            out += "تصویر حدود $seconds ثانیه پشت سر هم ثابت مانده است؛ ممکن است بخشی از انیمیشن حرکت نکند."
        }
        return out
    }
}
