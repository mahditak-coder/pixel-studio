package ir.pixelstudio.app.core

/**
 * Shared page preparation for preview and export. Both paths inject the exact same head script
 * (style engine + app-owned clock guard) so the preview matches the exported frames.
 */
object PagePreparer {
    const val HARNESS_ID = "ps-harness"
    const val TEMPLATE_START = "// <clock-guard-js>"
    const val TEMPLATE_END = "// </clock-guard-js>"

    /** Disables the page's own animation loop. The app is the only clock. */
    val CLOCK_GUARD_JS: String = """// <clock-guard-js>
(function () {
  window.__psAppClock = true;
  var noop = function () { return 0; };
  try { window.requestAnimationFrame = noop; } catch (e) {}
  try { window.webkitRequestAnimationFrame = noop; } catch (e) {}
  try { window.mozRequestAnimationFrame = noop; } catch (e) {}
  try { window.cancelAnimationFrame = function () {}; } catch (e) {}
})();
// </clock-guard-js>"""

    private const val COMMON_CSS =
        "html,body{margin:0!important;padding:0!important;overflow:hidden!important;background:#000!important;width:100vw;height:100vh}" +
            "canvas#stage{display:block!important;width:100vw!important;height:100vh!important}"

    private const val PIXEL_CSS = "canvas#stage{image-rendering:pixelated!important;image-rendering:crisp-edges!important}"

    private const val MOTION_CSS = "canvas#stage{-webkit-font-smoothing:antialiased;text-rendering:geometricPrecision}"

    /** Base CSS for the style: crisp pixels for Pixel Art, smooth edges for Motion Graphics. */
    fun baseCss(style: VideoStyle = VideoStyle.PIXEL_ART): String = when (style) {
        VideoStyle.PIXEL_ART -> COMMON_CSS + PIXEL_CSS
        VideoStyle.MOTION_GRAPHICS -> COMMON_CSS + MOTION_CSS
    }

    /**
     * Inserts the engine of the chosen style and the clock guard before the page's first script,
     * and adds a base style tag so the canvas fills the viewport.
     */
    fun prepare(html: String, injectEngine: Boolean = true, style: VideoStyle = VideoStyle.PIXEL_ART): String {
        if (html.contains("id=\"$HARNESS_ID\"") || html.contains("id='$HARNESS_ID'")) return html
        val engine = when (style) {
            VideoStyle.PIXEL_ART -> PixelEngine.source()
            VideoStyle.MOTION_GRAPHICS -> MotionGraphicsEngine.source()
        }
        val engineGlobal = when (style) {
            VideoStyle.PIXEL_ART -> "window.PX"
            VideoStyle.MOTION_GRAPHICS -> "window.PS"
        }
        val headScript = buildString {
            append("<script id=\"$HARNESS_ID\">\n")
            append(CLOCK_GUARD_JS)
            append("\n")
            if (injectEngine && !html.contains(engineGlobal)) {
                append(engine)
                append("\n")
            }
            append("</script>\n")
            append("<style id=\"ps-base-style\">")
            append(baseCss(style))
            append("</style>\n")
        }
        val headClose = html.indexOf("</head>", ignoreCase = true)
        val firstScript = Regex("<script\\b", RegexOption.IGNORE_CASE).find(html)?.range?.first
        return when {
            firstScript != null && firstScript >= 0 -> html.substring(0, firstScript) + headScript + html.substring(firstScript)
            headClose >= 0 -> html.substring(0, headClose) + headScript + html.substring(headClose)
            else -> html
        }
    }

    /** JS that checks the time contract inside the page and returns a status string. */
    fun probeJs(): String =
        "(function(){try{" +
            "if(typeof window.__seek!=='function')return 'MISSING_SEEK';" +
            "if(typeof window.__duration==='undefined')return 'MISSING_DURATION';" +
            "var d=Number(window.__duration);if(!isFinite(d)||d<=0)return 'BAD_DURATION';" +
            "return 'OK:'+String(d);}catch(e){return 'ERR:'+(e&&e.message?e.message:e);}})()"

    /** Safe seek call that reports JS errors instead of swallowing them. */
    fun seekJs(t: Double): String {
        val ts = String.format(java.util.Locale.US, "%.5f", t)
        return "(function(){try{var r=window.__seek($ts);return 'OK';}catch(e){return 'ERR:'+(e&&e.message?e.message:String(e));}})()"
    }
}
