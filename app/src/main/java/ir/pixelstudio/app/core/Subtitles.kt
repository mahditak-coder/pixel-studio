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

    fun buildFromScenes(timings: List<SceneTiming>): String = build(SceneTimeline.toCues(timings))

    fun srtFileName(mp4Name: String): String {
        val base = if (mp4Name.lowercase(Locale.US).endsWith(".mp4")) mp4Name.dropLast(4) else mp4Name
        return "$base.srt"
    }
}

/** Subtitle look. All styles use the Vazirmatn font and the same word-by-word RTL engine. */
enum class SubtitleStyle(val id: String, val label: String) {
    BAR("bar", "نوار مشکی"),
    BOLD("bold", "درشت با حاشیه"),
    MINIMAL("minimal", "مینیمال"),
    ACCENT("accent", "زمینه رنگی");

    companion object {
        fun fromId(id: String?): SubtitleStyle {
            val key = when (id) {
                "pixel" -> "bar"
                else -> id
            }
            return entries.firstOrNull { it.id == key } ?: BAR
        }
    }
}

enum class SubtitleSize(val id: String, val label: String) {
    SMALL("sm", "کوچک"),
    MEDIUM("md", "متوسط"),
    LARGE("lg", "بزرگ");

    companion object {
        fun fromId(id: String?): SubtitleSize = entries.firstOrNull { it.id == id } ?: MEDIUM
    }
}

enum class SubtitlePosition(val id: String, val label: String) {
    TOP("top", "بالا"),
    CENTER("center", "وسط"),
    BOTTOM("bottom", "پایین");

    companion object {
        fun fromId(id: String?): SubtitlePosition = entries.firstOrNull { it.id == id } ?: BOTTOM
    }
}

/** All user choices for the burned-in subtitles. */
data class SubtitleSettings(
    val style: SubtitleStyle = SubtitleStyle.BAR,
    val size: SubtitleSize = SubtitleSize.MEDIUM,
    val position: SubtitlePosition = SubtitlePosition.BOTTOM,
    val bgOpacity: Float = 0.55f,
    val highlight: Boolean = true,
) {
    fun normalized(): SubtitleSettings = copy(
        bgOpacity = (if (bgOpacity.isNaN()) 0.55f else bgOpacity).coerceIn(0f, 1f),
    )
}

/**
 * Generates the subtitle overlay script injected into the page for BOTH preview and burned-in export.
 * - RTL, centered, inside short-video safe areas (the caller passes the aspect ratio).
 * - Vazirmatn font (embedded as base64 TTF in the style element).
 * - Word-by-word highlight only with a valid word timing and (when set) the cue highlight word.
 * - NO letter-spacing anywhere (letter-spacing breaks Persian joining).
 * - Soft fade in/out of about 180 ms.
 * - Hooks window.__seek so it stays in sync with every playback path.
 */
object SubtitleOverlay {
    const val OVERLAY_ID = "ps-sub-overlay"
    const val TEMPLATE_START = "// <overlay-js>"
    const val TEMPLATE_END = "// </overlay-js>"
    const val FADE_SECONDS = 0.18

    val DEFAULT_FONT_CSS: String
        get() = "@font-face{font-family:\"Vazirmatn\";src:local(\"Vazirmatn\"),local(\"Vazirmatn Regular\");font-weight:400;font-display:swap;}" +
            "@font-face{font-family:\"Vazirmatn\";src:local(\"Vazirmatn\"),local(\"Vazirmatn Bold\");font-weight:700 900;font-display:swap;}"

    fun buildJs(
        cues: List<CueTiming>,
        settings: SubtitleSettings = SubtitleSettings(),
        aspect: AspectRatio = AspectRatio.TALL,
        fontCss: String = DEFAULT_FONT_CSS,
    ): String {
        val s = settings.normalized()
        val items = cues
            .filter { it.text.isNotBlank() && it.endMs > it.startMs }
            .joinToString(",") { cue ->
                val start = secs(cue.startMs)
                val end = secs(cue.endMs)
                val words = cue.words
                    .filter { it.text.isNotBlank() && it.endMs > it.startMs }
                    .joinToString(",") { w ->
                        "{\"s\":${secs(w.startMs)},\"e\":${secs(w.endMs)},\"w\":${jsString(w.text)}}"
                    }
                "{\"start\":$start,\"end\":$end,\"text\":${jsString(cue.text.trim())},\"hl\":${jsString(cue.highlight.trim())},\"words\":[$words]}"
            }
        val opts = buildString {
            append("{\"style\":${jsString(s.style.id)},")
            append("\"size\":${jsString(s.size.id)},")
            append("\"position\":${jsString(s.position.id)},")
            append("\"opacity\":${String.format(Locale.US, "%.3f", s.bgOpacity)},")
            append("\"highlight\":${s.highlight},")
            append("\"bottom\":${jsString(bottomSafeArea(aspect))},")
            append("\"top\":${jsString(topSafeArea(aspect))},")
            append("\"side\":${jsString(sideSafeArea(aspect))},")
            append("\"highlightColor\":${jsString(highlightColor(s.style))},")
            append("\"fade\":${String.format(Locale.US, "%.3f", FADE_SECONDS)}}")
        }
        return TEMPLATE
            .replace("__CUES__", "[$items]")
            .replace("__OPTS__", opts)
            .replace("__FONT_CSS__", jsString(fontCss))
    }

    private fun secs(ms: Int): String = String.format(Locale.US, "%.3f", ms / 1000.0)

    /** Bottom margin in viewport percent: keeps captions clear of Reels/Shorts/TikTok UI. */
    fun bottomSafeArea(aspect: AspectRatio): String = when (aspect.id) {
        AspectRatio.TALL.id -> "16%"
        AspectRatio.WIDE.id -> "7%"
        else -> "10%"
    }

    fun topSafeArea(aspect: AspectRatio): String = when (aspect.id) {
        AspectRatio.TALL.id -> "10%"
        AspectRatio.WIDE.id -> "8%"
        else -> "8%"
    }

    fun sideSafeArea(aspect: AspectRatio): String = "6%"

    fun highlightColor(style: SubtitleStyle): String = when (style) {
        SubtitleStyle.BAR -> "#ffe066"
        SubtitleStyle.BOLD -> "#ffd24a"
        SubtitleStyle.MINIMAL -> "#7ef9ff"
        SubtitleStyle.ACCENT -> "#ffffff"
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
    '#ps-sub-overlay{position:absolute;left:' + OPTS.side + ';right:' + OPTS.side + ';direction:rtl;unicode-bidi:plaintext;text-align:center;box-sizing:border-box;z-index:2147483647;pointer-events:none;display:none;max-width:calc(100% - 2 * ' + OPTS.side + ');margin:0 auto;white-space:normal;overflow:visible;word-break:normal;overflow-wrap:normal;font-family:"Vazirmatn","Tahoma",sans-serif;font-size:5.2vmin;line-height:1.6;font-weight:700;}',
    '#ps-sub-overlay .ps-box{display:inline-block;max-width:100%;padding:1.6vmin 2.6vmin;box-sizing:border-box;}',
    '#ps-sub-overlay .ps-word{display:inline;white-space:normal;}',
    '#ps-sub-overlay .ps-word.ps-active{color:' + OPTS.highlightColor + ' !important;}',
    '#ps-sub-overlay.ps-size-sm{font-size:4.2vmin;}',
    '#ps-sub-overlay.ps-size-md{font-size:5.2vmin;}',
    '#ps-sub-overlay.ps-size-lg{font-size:6.4vmin;}',
    '#ps-sub-overlay.ps-long{font-size:4.1vmin;}',
    '#ps-sub-overlay.ps-long.ps-size-sm{font-size:3.5vmin;}',
    '#ps-sub-overlay.ps-long.ps-size-lg{font-size:5.0vmin;}',
    '#ps-sub-overlay.ps-pos-bottom{bottom:' + OPTS.bottom + ';}',
    '#ps-sub-overlay.ps-pos-top{top:' + OPTS.top + ';}',
    '#ps-sub-overlay.ps-pos-center{top:50%;transform:translateY(-50%);}',
    '#ps-sub-overlay.ps-style-bar .ps-box{background:rgba(0,0,0,' + OPTS.opacity + ');color:#ffffff;border-radius:1.2vmin;}',
    '#ps-sub-overlay.ps-style-bold{font-weight:900;}',
    '#ps-sub-overlay.ps-style-bold .ps-box{color:#ffffff;background:rgba(0,0,0,' + OPTS.opacity + ');border-radius:1.2vmin;text-shadow:-0.35vmin 0 0 #000,0.35vmin 0 0 #000,0 -0.35vmin 0 #000,0 0.35vmin 0 #000,-0.3vmin -0.3vmin 0 #000,0.3vmin 0.3vmin 0 #000,-0.3vmin 0.3vmin 0 #000,0.3vmin -0.3vmin 0 #000;}',
    '#ps-sub-overlay.ps-style-minimal .ps-box{background:rgba(8,10,20,' + OPTS.opacity + ');color:#f4f4f4;border-radius:2.2vmin;font-weight:400;}',
    '#ps-sub-overlay.ps-style-accent .ps-box{background:rgba(124,58,237,' + OPTS.opacity + ');color:#ffffff;border-radius:1.6vmin;font-weight:700;}'
  ].join('\n');
  if (document.head && document.head.appendChild) document.head.appendChild(styleEl);
  else if (document.body) document.body.appendChild(styleEl);
  var el = document.createElement('div');
  el.id = 'ps-sub-overlay';
  el.className = 'ps-style-' + OPTS.style + ' ps-size-' + OPTS.size + ' ps-pos-' + OPTS.position;
  el.setAttribute('dir', 'rtl');
  el.setAttribute('lang', 'fa');
  var box = document.createElement('div');
  box.className = 'ps-box';
  el.appendChild(box);
  document.body.appendChild(el);
  var currentCue = -2;
  var currentWord = -2;
  var wordEls = [];
  function norm(s) {
    return String(s || '').replace(/[\u200c\u200f\u200e]/g, '').trim();
  }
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
  function findCue(t) {
    for (var i = 0; i < CUES.length; i++) {
      if (t >= CUES[i].start && t < CUES[i].end) return i;
    }
    return -1;
  }
  function activeWord(cue, t) {
    if (!OPTS.highlight) return -1;
    var words = (cue.words && cue.words.length) ? cue.words : [];
    if (!words.length) return -1;
    var hl = norm(cue.hl);
    var fallback = -1;
    for (var j = 0; j < words.length; j++) {
      var w = words[j];
      if (typeof w.s !== 'number' || typeof w.e !== 'number' || w.e <= w.s) continue;
      if (t >= w.s && t < w.e) {
        if (hl) {
          if (norm(w.w) === hl) return j;
          if (fallback < 0) fallback = j;
        } else {
          return j;
        }
      }
    }
    return fallback;
  }
  function update(t) {
    var idx = findCue(t);
    if (idx !== currentCue) {
      currentCue = idx;
      currentWord = -2;
      if (idx < 0) {
        el.style.display = 'none';
        el.style.opacity = '0';
        box.textContent = '';
        wordEls = [];
      } else {
        buildWords(CUES[idx]);
        el.style.display = 'block';
      }
    }
    if (idx < 0) return;
    var cue = CUES[idx];
    var fade = OPTS.fade > 0 ? OPTS.fade : 0.001;
    var fin = Math.max(0, Math.min(1, (t - cue.start) / fade));
    var fout = Math.max(0, Math.min(1, (cue.end - t) / fade));
    el.style.opacity = String(Math.min(fin, fout));
    setActive(activeWord(cue, t));
  }
  var origSeek = window.__psOrigSeek || window.__seek;
  window.__psOrigSeek = origSeek;
  window.__seek = function (t) {
    var r = (typeof origSeek === 'function') ? origSeek.apply(this, arguments) : undefined;
    try { update(t); } catch (e) {}
    return r;
  };
  window.__pixelStudioSubtitles = {
    update: update,
    cues: CUES,
    style: OPTS.style,
    size: OPTS.size,
    position: OPTS.position,
    highlight: OPTS.highlight,
    opacity: OPTS.opacity
  };
  update(0);
})();
// </overlay-js>"""
}
