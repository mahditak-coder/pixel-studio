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

/** Subtitle look. Several styles share the same word-by-word RTL engine. */
enum class SubtitleStyle(val id: String, val label: String) {
    BAR("bar", "نوار مشکی"),
    BOLD("bold", "درشت با حاشیه"),
    MINIMAL("minimal", "مینیمال"),
    PIXEL("pixel", "پیکسلی (فونت نوقته)");

    companion object {
        fun fromId(id: String?): SubtitleStyle = entries.firstOrNull { it.id == id } ?: BAR
    }
}

/**
 * Generates the subtitle overlay script injected into the page for BOTH preview and burned-in export.
 * - RTL, centered, inside Reels/Shorts safe areas (the caller passes the aspect ratio).
 * - Word-by-word highlight with per-word spans. Words are never split, so Persian letter joining is intact.
 * - NO letter-spacing anywhere (letter-spacing breaks Persian joining).
 * - No line clamp or hidden overflow: lines wrap and grow upward, so no text is clipped.
 * - Hooks window.__seek so it stays in sync with every playback path.
 */
object SubtitleOverlay {
    const val OVERLAY_ID = "ps-sub-overlay"
    const val TEMPLATE_START = "// <overlay-js>"
    const val TEMPLATE_END = "// </overlay-js>"

    fun buildJs(
        timings: List<CueTiming>,
        style: SubtitleStyle = SubtitleStyle.BAR,
        aspect: AspectRatio = AspectRatio.TALL,
        fontCss: String = "",
    ): String {
        val items = timings
            .filter { it.text.isNotBlank() && it.endMs > it.startMs }
            .joinToString(",") { cue ->
                val start = String.format(Locale.US, "%.3f", cue.startMs / 1000.0)
                val end = String.format(Locale.US, "%.3f", cue.endMs / 1000.0)
                val words = cue.words
                    .filter { it.text.isNotBlank() }
                    .joinToString(",") { w ->
                        val ws = String.format(Locale.US, "%.3f", (cue.audioStartMs + w.startMs) / 1000.0)
                        val we = String.format(Locale.US, "%.3f", (cue.audioStartMs + w.endMs) / 1000.0)
                        "{\"s\":$ws,\"e\":$we,\"w\":${jsString(w.text)}}"
                    }
                "{\"start\":$start,\"end\":$end,\"text\":${jsString(cue.text.trim())},\"words\":[$words]}"
            }
        val opts = buildString {
            append("{\"style\":${jsString(style.id)},")
            append("\"bottom\":${jsString(bottomSafeArea(aspect))},")
            append("\"side\":${jsString(sideSafeArea(aspect))},")
            append("\"highlight\":${jsString(highlightColor(style))}}")
        }
        return TEMPLATE
            .replace("__CUES__", "[$items]")
            .replace("__OPTS__", opts)
            .replace("__FONT_CSS__", jsString(fontCss))
    }

    /** Bottom margin in viewport percent: keeps captions clear of Reels/Shorts/TikTok UI. */
    fun bottomSafeArea(aspect: AspectRatio): String = when (aspect) {
        AspectRatio.TALL -> "18%"
        AspectRatio.WIDE -> "7%"
        AspectRatio.SQUARE -> "10%"
        else -> "12%"
    }

    fun sideSafeArea(aspect: AspectRatio): String = when (aspect) {
        AspectRatio.TALL -> "7%"
        else -> "5%"
    }

    fun highlightColor(style: SubtitleStyle): String = when (style) {
        SubtitleStyle.BAR -> "#ffe066"
        SubtitleStyle.BOLD -> "#ffd24a"
        SubtitleStyle.MINIMAL -> "#7ef9ff"
        SubtitleStyle.PIXEL -> "#ffde59"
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

    // Lines between the markers are the exact script injected into the page.
    // tools/test_subtitle_overlay.mjs extracts this block and runs it with Node.
    internal const val TEMPLATE = """// <overlay-js>
(function () {
  var CUES = __CUES__;
  var OPTS = __OPTS__;
  var FONT_CSS = __FONT_CSS__;
  var OLD = document.getElementById('ps-sub-overlay');
  if (OLD && OLD.parentNode) OLD.parentNode.removeChild(OLD);
  var OLD_STYLE = document.getElementById('ps-sub-style');
  if (OLD_STYLE && OLD_STYLE.parentNode) OLD_STYLE.parentNode.removeChild(OLD_STYLE);
  var styleEl = document.createElement('style');
  styleEl.id = 'ps-sub-style';
  styleEl.textContent = FONT_CSS + '\n' + [
    '#ps-sub-overlay{position:absolute;left:' + OPTS.side + ';right:' + OPTS.side + ';bottom:' + OPTS.bottom + ';',
    'direction:rtl;unicode-bidi:plaintext;text-align:center;box-sizing:border-box;z-index:2147483647;',
    'pointer-events:none;display:none;max-width:calc(100% - 2 * ' + OPTS.side + ');margin:0 auto;',
    'white-space:normal;overflow:visible;word-break:normal;overflow-wrap:normal;',
    'font-size:5.2vmin;line-height:1.55;font-weight:900;}',
    '#ps-sub-overlay .ps-box{display:inline-block;max-width:100%;padding:1.8vmin 2.6vmin;box-sizing:border-box;}',
    '#ps-sub-overlay .ps-word{display:inline;white-space:normal;}',
    '#ps-sub-overlay .ps-word.ps-active{color:' + OPTS.highlight + ' !important;}',
    '#ps-sub-overlay.ps-long{font-size:4.1vmin;}',
    '#ps-sub-overlay.ps-bar .ps-box{background:#000000;color:#ffffff;border:0.6vmin solid #ffffff;box-shadow:1.1vmin 1.1vmin 0 #000000;font-family:"Courier New",Courier,monospace;}',
    '#ps-sub-overlay.ps-bold{font-size:5.6vmin;}',
    '#ps-sub-overlay.ps-bold.ps-long{font-size:4.4vmin;}',
    '#ps-sub-overlay.ps-bold .ps-box{color:#ffffff;font-family:"Vazirmatn","Tahoma",sans-serif;text-shadow:-0.5vmin 0 0 #000,0.5vmin 0 0 #000,0 -0.5vmin 0 #000,0 0.5vmin 0 #000,-0.4vmin -0.4vmin 0 #000,0.4vmin 0.4vmin 0 #000,-0.4vmin 0.4vmin 0 #000,0.4vmin -0.4vmin 0 #000;}',
    '#ps-sub-overlay.ps-minimal .ps-box{background:rgba(8,10,20,0.72);color:#f4f4f4;border-radius:1.8vmin;font-family:"Vazirmatn","Tahoma",sans-serif;font-weight:700;}',
    '#ps-sub-overlay.ps-pixel{font-size:5.8vmin;}',
    '#ps-sub-overlay.ps-pixel.ps-long{font-size:4.6vmin;}',
    '#ps-sub-overlay.ps-pixel .ps-box{background:#120a24;color:#ffffff;border:0.8vmin solid #ffe066;box-shadow:1.2vmin 1.2vmin 0 #000000;font-family:"PSNoqte","Vazirmatn","Tahoma",sans-serif;font-weight:400;}'
  ].join('\n');
  if (document.head && document.head.appendChild) document.head.appendChild(styleEl);
  else if (document.body) document.body.appendChild(styleEl);
  var el = document.createElement('div');
  el.id = 'ps-sub-overlay';
  el.className = 'ps-' + OPTS.style;
  el.setAttribute('dir', 'rtl');
  el.setAttribute('lang', 'fa');
  var box = document.createElement('div');
  box.className = 'ps-box';
  el.appendChild(box);
  document.body.appendChild(el);
  var currentCue = -2;
  var currentWord = -2;
  var wordEls = [];
  function buildWords(cue) {
    box.textContent = '';
    wordEls = [];
    var words = (cue.words && cue.words.length) ? cue.words : [{ s: cue.start, e: cue.end, w: cue.text }];
    if (cue.text.length > 78) el.classList.add('ps-long'); else el.classList.remove('ps-long');
    for (var i = 0; i < words.length; i++) {
      if (i > 0) box.appendChild(document.createTextNode(' '));
      var sp = document.createElement('span');
      sp.className = 'ps-word';
      sp.textContent = words[i].w;
      box.appendChild(sp);
      wordEls.push(sp);
    }
  }
  function setActive(index) {
    if (index === currentWord) return;
    if (currentWord >= 0 && wordEls[currentWord]) wordEls[currentWord].className = 'ps-word';
    if (index >= 0 && wordEls[index]) wordEls[index].className = 'ps-word ps-active';
    currentWord = index;
  }
  function update(t) {
    var idx = -1;
    for (var i = 0; i < CUES.length; i++) {
      if (t >= CUES[i].start && t < CUES[i].end) { idx = i; break; }
    }
    if (idx !== currentCue) {
      currentCue = idx;
      currentWord = -2;
      if (idx < 0) {
        el.style.display = 'none';
        box.textContent = '';
        wordEls = [];
      } else {
        buildWords(CUES[idx]);
        el.style.display = 'block';
      }
    }
    if (idx < 0) return;
    var cue = CUES[idx];
    var active = -1;
    var words = cue.words && cue.words.length ? cue.words : [{ s: cue.start, e: cue.end, w: cue.text }];
    for (var j = 0; j < words.length; j++) {
      if (t >= words[j].s && t < words[j].e) { active = j; break; }
    }
    if (active < 0) {
      // Small gaps between words: keep the last started word highlighted.
      for (var k = 0; k < words.length; k++) {
        if (t >= words[k].s) active = k;
      }
    }
    setActive(active);
  }
  var origSeek = window.__psOrigSeek || window.__seek;
  window.__psOrigSeek = origSeek;
  window.__seek = function (t) {
    var r = (typeof origSeek === 'function') ? origSeek.apply(this, arguments) : undefined;
    try { update(t); } catch (e) {}
    return r;
  };
  window.__pixelStudioSubtitles = { update: update, cues: CUES, style: OPTS.style };
  update(0);
})();
// </overlay-js>"""
}
