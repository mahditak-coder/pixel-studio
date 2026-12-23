package ir.pixelstudio.app.render

import ir.pixelstudio.app.core.MotionGraphicsEngine
import ir.pixelstudio.app.core.PagePreparer
import ir.pixelstudio.app.core.PixelEngine
import ir.pixelstudio.app.core.VideoStyle

/**
 * Per-style rendering strategy. The preview and the exporter both use the same renderer so the
 * rendered frames match.
 *
 * - Pixel Art renders on the small logical canvas and is upscaled with exact integer scaling.
 * - Motion Graphics renders directly at the output resolution for smooth vector edges.
 */
interface SceneRenderer {
    val style: VideoStyle
    val engineGlobal: String

    /** True when frames are rendered at the logical canvas size and then upscaled. */
    val requiresPixelScaling: Boolean

    /** HTML with the style engine and the app-owned clock guard injected. */
    fun prepareHtml(html: String): String = PagePreparer.prepare(html, injectEngine = true, style = style)

    /** Base CSS for the style. */
    fun baseCss(): String = PagePreparer.baseCss(style)

    /** Short summary of the engine API for prompts. */
    fun promptApiSummary(): String
}

class PixelArtRenderer : SceneRenderer {
    override val style: VideoStyle = VideoStyle.PIXEL_ART
    override val engineGlobal: String = PixelEngine.GLOBAL
    override val requiresPixelScaling: Boolean = true
    override fun promptApiSummary(): String = PixelEngine.API_SUMMARY
}

class MotionGraphicsRenderer : SceneRenderer {
    override val style: VideoStyle = VideoStyle.MOTION_GRAPHICS
    override val engineGlobal: String = MotionGraphicsEngine.GLOBAL
    override val requiresPixelScaling: Boolean = false
    override fun promptApiSummary(): String = MotionGraphicsEngine.API_SUMMARY
}

object SceneRenderers {
    fun forStyle(style: VideoStyle): SceneRenderer = when (style) {
        VideoStyle.PIXEL_ART -> PixelArtRenderer()
        VideoStyle.MOTION_GRAPHICS -> MotionGraphicsRenderer()
    }
}
