package ir.pixelstudio.app.core

import java.util.Locale

/** Builds a standard SRT subtitle file next to the MP4. Lines are marked right-to-left. */
object SrtBuilder {
    const val RTL_MARK = "\u200F"

    fun formatTime(ms: Int): String {
        val v = ms.coerceAtLeast(0)
        val h = v / 3_600_000
        val m = (v / 60_000) % 60
        val s = (v / 1000) % 60
        val milli = v % 1000
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", h, m, s, milli)
    }

    fun build(timings: List<CueTiming>): String {
        val sb = StringBuilder()
        var number = 1
        for (t in timings) {
            if (t.text.isBlank() || t.endMs <= t.startMs) continue
            sb.append(number++).append('\n')
            sb.append(formatTime(t.startMs)).append(" --> ").append(formatTime(t.endMs)).append('\n')
            val lines = t.text.trim().replace("\r", "").split('\n')
            for (line in lines) {
                sb.append(RTL_MARK).append(line.trim()).append('\n')
            }
            sb.append('\n')
        }
        return sb.toString()
    }

    fun srtFileName(mp4Name: String): String {
        val base = if (mp4Name.lowercase(Locale.US).endsWith(".mp4")) mp4Name.dropLast(4) else mp4Name
        return "$base.srt"
    }
}

/**
 * Generates the subtitle overlay script injected into the page for BOTH preview and burned-in export.
 * The overlay is a bottom pixel-style bar (RTL, max 2 lines). It hooks window.__seek so it stays in
 * sync with the animation for every playback path, and is deterministic for a given t.
 */
object SubtitleOverlay {
    const val OVERLAY_ID = "ps-sub-overlay"
    const val TEMPLATE_START = "// <overlay-js>"
    const val TEMPLATE_END = "// </overlay-js>"

    fun buildJs(timings: List<CueTiming>): String {
        val items = timings
            .filter { it.text.isNotBlank() && it.endMs > it.startMs }
            .joinToString(",") { cue ->
                val start = String.format(Locale.US, "%.3f", cue.startMs / 1000.0)
                val end = String.format(Locale.US, "%.3f", cue.endMs / 1000.0)
                "{\"start\":$start,\"end\":$end,\"text\":${jsString(cue.text.trim())}}"
            }
        return TEMPLATE.replace("__CUES__", "[$items]")
    }

    /** Safe JS string literal, including script-closing safety. */
    fun jsString(s: String): String {
        val sb = StringBuilder("\"")
        for (c in s) {
            when (c) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\'' -> sb.append("\\'")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '<' -> sb.append("\\u003c")
                '>' -> sb.append("\\u003e")
                '&' -> sb.append("\\u0026")
                '\u2028' -> sb.append("\\u2028")
                '\u2029' -> sb.append("\\u2029")
                else -> if (c.code < 0x20) {
                    sb.append(String.format(Locale.US, "\\u%04x", c.code))
                } else {
                    sb.append(c)
                }
            }
        }
        sb.append("\"")
        return sb.toString()
    }

    // The lines between the markers are the exact script injected into the page.
    // tools/test_subtitle_overlay.mjs extracts this block and runs it with Node.
    internal const val TEMPLATE = """// <overlay-js>
(function () {
  var CUES = __CUES__;
  var OLD = document.getElementById('ps-sub-overlay');
  if (OLD && OLD.parentNode) OLD.parentNode.removeChild(OLD);
  var el = document.createElement('div');
  el.id = 'ps-sub-overlay';
  el.setAttribute('dir', 'rtl');
  el.style.position = 'absolute';
  el.style.left = '3%';
  el.style.right = '3%';
  el.style.bottom = '4%';
  el.style.direction = 'rtl';
  el.style.unicodeBidi = 'plaintext';
  el.style.textAlign = 'center';
  el.style.boxSizing = 'border-box';
  el.style.padding = '2.2vmin 3vmin';
  el.style.background = '#000000';
  el.style.color = '#ffffff';
  el.style.border = '0.7vmin solid #ffffff';
  el.style.boxShadow = '1.4vmin 1.4vmin 0 #000000';
  el.style.fontFamily = '"Courier New", Courier, monospace';
  el.style.fontWeight = '900';
  el.style.fontSize = '5vmin';
  el.style.lineHeight = '1.35';
  el.style.letterSpacing = '0.05em';
  el.style.textShadow = '0.5vmin 0.5vmin 0 #000000';
  el.style.overflow = 'hidden';
  el.style.whiteSpace = 'normal';
  el.style.wordBreak = 'break-word';
  el.style.webkitLineClamp = '2';
  el.style.webkitBoxOrient = 'vertical';
  el.style.zIndex = '2147483647';
  el.style.pointerEvents = 'none';
  el.style.display = 'none';
  el.textContent = '';
  document.body.appendChild(el);
  var current = -2;
  function update(t) {
    var idx = -1;
    for (var i = 0; i < CUES.length; i++) {
      if (t >= CUES[i].start && t < CUES[i].end) { idx = i; break; }
    }
    if (idx === current) return;
    current = idx;
    if (idx < 0) {
      el.style.display = 'none';
      el.textContent = '';
    } else {
      el.textContent = CUES[idx].text;
      el.style.display = '-webkit-box';
    }
  }
  var origSeek = window.__psOrigSeek || window.__seek;
  window.__psOrigSeek = origSeek;
  window.__seek = function (t) {
    var r = (typeof origSeek === 'function') ? origSeek.apply(this, arguments) : undefined;
    try { update(t); } catch (e) {}
    return r;
  };
  window.__pixelStudioSubtitles = { update: update, cues: CUES };
  update(0);
})();
// </overlay-js>"""
}
