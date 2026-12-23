package ir.pixelstudio.app.core

/** The two output styles of a video. Each style has its own engine and prompt set. */
enum class VideoStyle(val id: String, val label: String) {
    PIXEL_ART("pixel_art", "پیکسل آرت"),
    MOTION_GRAPHICS("motion_graphics", "موشن گرافیک");

    companion object {
        val DEFAULT: VideoStyle = PIXEL_ART

        fun fromId(id: String?): VideoStyle = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}
