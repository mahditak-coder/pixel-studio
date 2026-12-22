package ir.pixelstudio.app.core

/** Deterministic frame timing helpers shared by preview and export. */
object Timebase {
    fun totalFrames(durationSeconds: Int, fps: Int): Int {
        require(durationSeconds > 0 && fps > 0)
        return durationSeconds * fps
    }

    /** Presentation timestamp in microseconds for frame i at given fps. */
    fun framePtsUs(frameIndex: Int, fps: Int): Long {
        require(frameIndex >= 0 && fps > 0)
        return (frameIndex * 1_000_000L) / fps
    }

    /** Seek time in seconds passed to window.__seek(t). Clamped to [0, duration]. */
    fun seekTime(frameIndex: Int, fps: Int, durationSeconds: Int): Double {
        val t = frameIndex.toDouble() / fps.toDouble()
        return t.coerceIn(0.0, durationSeconds.toDouble())
    }

    /** Progress 0..100 for completed frames count out of total. */
    fun progressPercent(doneFrames: Int, totalFrames: Int): Int {
        if (totalFrames <= 0) return 0
        return ((doneFrames.coerceIn(0, totalFrames) * 100L) / totalFrames).toInt()
    }

    fun frameDurationUs(fps: Int): Long = 1_000_000L / fps
}
