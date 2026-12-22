package ir.pixelstudio.app.core

/**
 * ARGB (int, alpha ignored) to YUV 4:2:0 conversion using BT.601 limited range,
 * which is the standard for H.264 video. Pure Kotlin so it can be unit-tested on the JVM.
 */
object YuvMath {
    /** Converts ARGB pixels (width*height, row-major) into planar Y (w*h), U (w/2*h/2), V (w/2*h/2). */
    fun argbToYuv420Planar(argb: IntArray, width: Int, height: Int): Yuv420 {
        require(width > 0 && height > 0 && width % 2 == 0 && height % 2 == 0) {
            "YUV420 needs even dimensions"
        }
        require(argb.size >= width * height) { "Pixel buffer too small" }
        val y = ByteArray(width * height)
        val cw = width / 2
        val ch = height / 2
        val u = ByteArray(cw * ch)
        val v = ByteArray(cw * ch)

        for (row in 0 until height) {
            for (col in 0 until width) {
                val p = argb[row * width + col]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                y[row * width + col] = clampByte(16 + ((66 * r + 129 * g + 25 * b + 128) shr 8))
            }
        }
        for (cy in 0 until ch) {
            for (cx in 0 until cw) {
                var rSum = 0
                var gSum = 0
                var bSum = 0
                val y0 = cy * 2
                val x0 = cx * 2
                for (dy in 0..1) {
                    for (dx in 0..1) {
                        val p = argb[(y0 + dy) * width + (x0 + dx)]
                        rSum += (p shr 16) and 0xFF
                        gSum += (p shr 8) and 0xFF
                        bSum += p and 0xFF
                    }
                }
                val r = rSum / 4
                val g = gSum / 4
                val b = bSum / 4
                val uu = (-38 * r - 74 * g + 112 * b + 128) shr 8
                val vv = (112 * r - 94 * g - 18 * b + 128) shr 8
                u[cy * cw + cx] = clampByte(128 + uu)
                v[cy * cw + cx] = clampByte(128 + vv)
            }
        }
        return Yuv420(y, u, v, width, height)
    }

    private fun clampByte(v: Int): Byte = v.coerceIn(0, 255).toByte()
}

class Yuv420(
    val y: ByteArray,
    val u: ByteArray,
    val v: ByteArray,
    val width: Int,
    val height: Int,
)
