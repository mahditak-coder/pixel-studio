package ir.pixelstudio.app.core

/**
 * Exact nearest-neighbor integer upscaling from the logical pixel-art canvas (e.g. 180x320)
 * to the output size (e.g. 1080x1920). Every logical pixel becomes an exact scale x scale block.
 */
object FrameScaler {
    fun upscale(src: IntArray, srcWidth: Int, srcHeight: Int, factor: Int): IntArray {
        require(factor >= 1) { "factor must be >= 1" }
        require(srcWidth > 0 && srcHeight > 0 && src.size >= srcWidth * srcHeight) { "source buffer too small" }
        if (factor == 1) return src.copyOf(srcWidth * srcHeight)
        val dstWidth = srcWidth * factor
        val dst = IntArray(dstWidth * srcHeight * factor)
        for (y in 0 until srcHeight) {
            val firstRow = y * factor
            val rowOffset = firstRow * dstWidth
            for (x in 0 until srcWidth) {
                val p = src[y * srcWidth + x]
                val base = rowOffset + x * factor
                for (k in 0 until factor) dst[base + k] = p
            }
            for (k in 1 until factor) {
                System.arraycopy(dst, rowOffset, dst, rowOffset + k * dstWidth, dstWidth)
            }
        }
        return dst
    }

    fun expectedOutputSize(srcWidth: Int, srcHeight: Int, factor: Int): Pair<Int, Int> =
        srcWidth * factor to srcHeight * factor

    /** True when width and height are exact integer multiples of the logical canvas. */
    fun isExactIntegerScale(logicalWidth: Int, logicalHeight: Int, outputWidth: Int, outputHeight: Int): Boolean =
        logicalWidth > 0 && logicalHeight > 0 &&
            outputWidth % logicalWidth == 0 && outputHeight % logicalHeight == 0 &&
            outputWidth / logicalWidth == outputHeight / logicalHeight
}
