package ir.pixelstudio.app.core

import java.util.Base64

/**
 * The tested pixel engine injected into every generated page before its own script.
 * It gives the model ready-made sprites, palettes, backgrounds, particles, transitions and a camera,
 * so generated code composes scenes instead of re-implementing drawing helpers (and never draws Persian text).
 * The exact JS between the markers is executed by tools/test_pixel_engine.mjs in Node.
 */
object PixelEngine {
    const val GLOBAL = "window.PX"
    const val TEMPLATE_START = "// <pixel-engine-js>"
    const val TEMPLATE_END = "// </pixel-engine-js>"

    /** Short API reference placed in the model prompt. */
    val API_SUMMARY: String = """
PX.init(canvas) sets PX.W, PX.H (logical size) and PX.ctx. Call it first.
PX.px(x, y, w, h, color) draws one pixel-aligned filled rectangle. Colors are palette indices or hex strings.
PX.PALETTES has 16-color sets: "retro", "volcano", "ocean", "forest", "space", "night". Or define your own 16-color array.
PX.sprite(rows, map, x, y, scale): rows = array of strings (e.g. ["00110","01110"]), map = { "1": "#ffcc00" }; draws blocky sprite; scale defaults to 1.
PX.background(kind, t, opts): fills the whole logical canvas; kind is "sky", "space", "underground", "ocean", "desert", "forest" or "night". opts is optional {top, bottom}.
PX.stars(t, seed, count): deterministic twinkling stars.
PX.particles({ t, x, y, count, seed, colors, speed, spread, angle, gravity, size, life, radius }): deterministic particle burst/plume/flow.
PX.camera({ x, y, zoom }, drawFn): drawFn runs in world coordinates with (x,y) at screen center. zoom 1 = normal.
PX.shake(t, strength, seed) returns { x, y } offsets for a short deterministic screen shake.
PX.transition(type, p, color): overlay for a scene change; type "fade", "wipe", "dither" or "iris"; p is 0..1; call it last.
PX.text(ascii, x, y, color, scale): tiny 3x5 ASCII-only pixel font for short labels like "H2O" or "STEP 1". NEVER use Persian/Arabic letters here; the app draws all Persian text as subtitles.
PX.meter(x, y, w, h, value, bg, fg): simple bar for pressure/temperature/energy.
PX.lerp(a, b, t), PX.clamp(v, a, b), PX.ease(t), PX.rand(seed, i).
""".trimIndent()

    val TEMPLATE: String = """// <pixel-engine-js>
(function () {
  'use strict';
  var PALETTES = {
    retro: ['#0b0a14', '#1b1230', '#2d1b4e', '#4a2c6e', '#2b1a12', '#4a2c1c', '#6b3f26', '#8f5a34', '#3a3a4a', '#5a5a70', '#8a8aa0', '#c0c0d0', '#a01020', '#ff4a1c', '#ff9f1c', '#ffe066'],
    volcano: ['#0b0a14', '#1b1230', '#2d1b4e', '#4a2c6e', '#2b1a12', '#4a2c1c', '#6b3f26', '#8f5a34', '#3a3a4a', '#5a5a70', '#8a8aa0', '#c0c0d0', '#a01020', '#ff4a1c', '#ff9f1c', '#ffe066'],
    ocean: ['#02131f', '#04263d', '#063d5c', '#0a5b80', '#0e7ea3', '#22a7c4', '#55c9d9', '#9be7ef', '#0b3b2e', '#17614a', '#2f8f6a', '#7ccf9e', '#f4e285', '#ffcf4d', '#ff8f3f', '#ffffff'],
    forest: ['#07140f', '#0e2a1e', '#16402c', '#235b3a', '#2f7a4a', '#4fa35e', '#83c96b', '#c4e88a', '#3b2a1a', '#5c4224', '#8a6433', '#b98a4a', '#1c3550', '#31577a', '#9ed8f0', '#fff3b0'],
    space: ['#05040f', '#0c0a24', '#17133d', '#26205c', '#3b2f80', '#5a47a8', '#8a6fd1', '#c3a6ff', '#123a5c', '#1d5e8a', '#34a0c9', '#8be0f0', '#ffd166', '#ff8a3d', '#ff4d6d', '#ffffff'],
    night: ['#070812', '#0e1024', '#171a3a', '#23285a', '#343d7a', '#4d5c9e', '#6f80bd', '#a3b1dc', '#2a1f1a', '#473226', '#6b4a35', '#95694a', '#f0c36b', '#f59b4b', '#e86a5a', '#fdf6e3']
  };
  var FONT = {
    ' ': ['000', '000', '000', '000', '000'], '0': ['111', '101', '101', '101', '111'], '1': ['010', '110', '010', '010', '111'],
    '2': ['111', '001', '111', '100', '111'], '3': ['111', '001', '111', '001', '111'], '4': ['101', '101', '111', '001', '001'],
    '5': ['111', '100', '111', '001', '111'], '6': ['111', '100', '111', '101', '111'], '7': ['111', '001', '010', '010', '010'],
    '8': ['111', '101', '111', '101', '111'], '9': ['111', '101', '111', '001', '111'],
    'A': ['010', '101', '111', '101', '101'], 'B': ['110', '101', '110', '101', '110'], 'C': ['011', '100', '100', '100', '011'],
    'D': ['110', '101', '101', '101', '110'], 'E': ['111', '100', '110', '100', '111'], 'F': ['111', '100', '110', '100', '100'],
    'G': ['011', '100', '101', '101', '011'], 'H': ['101', '101', '111', '101', '101'], 'I': ['111', '010', '010', '010', '111'],
    'J': ['001', '001', '001', '101', '010'], 'K': ['101', '101', '110', '101', '101'], 'L': ['100', '100', '100', '100', '111'],
    'M': ['101', '111', '111', '101', '101'], 'N': ['101', '111', '111', '111', '101'], 'O': ['010', '101', '101', '101', '010'],
    'P': ['110', '101', '110', '100', '100'], 'Q': ['010', '101', '101', '111', '011'], 'R': ['110', '101', '110', '101', '101'],
    'S': ['011', '100', '010', '001', '110'], 'T': ['111', '010', '010', '010', '010'], 'U': ['101', '101', '101', '101', '111'],
    'V': ['101', '101', '101', '101', '010'], 'W': ['101', '101', '111', '111', '101'], 'X': ['101', '101', '010', '101', '101'],
    'Y': ['101', '101', '010', '010', '010'], 'Z': ['111', '001', '010', '100', '111'], '+': ['000', '010', '111', '010', '000'],
    '-': ['000', '000', '111', '000', '000'], '.': ['000', '000', '000', '000', '010'], ':': ['000', '010', '000', '010', '000'],
    '%': ['101', '001', '010', '100', '101'], '/': ['001', '001', '010', '100', '100'], '=': ['000', '111', '000', '111', '000'],
    '>': ['100', '010', '001', '010', '100'], '<': ['001', '010', '100', '010', '001'], '!': ['010', '010', '010', '000', '010']
  };
  function hash(n) {
    var v = Math.sin(n * 127.1 + 311.7) * 43758.5453123;
    return v - Math.floor(v);
  }
  var PX = {
    W: 0, H: 0, ctx: null, canvas: null, PALETTES: PALETTES
  };
  PX.init = function (canvas) {
    PX.canvas = canvas;
    PX.W = canvas.width;
    PX.H = canvas.height;
    PX.ctx = canvas.getContext('2d');
    if (PX.ctx) PX.ctx.imageSmoothingEnabled = false;
    return PX;
  };
  PX.color = function (c, palette) {
    if (typeof c === 'number') {
      var p = palette || PALETTES.retro;
      return p[((c % p.length) + p.length) % p.length];
    }
    return c;
  };
  PX.px = function (x, y, w, h, color, palette) {
    var c = PX.ctx;
    if (!c) return;
    c.fillStyle = PX.color(color, palette);
    c.fillRect(Math.round(x), Math.round(y), Math.max(1, Math.round(w)), Math.max(1, Math.round(h)));
  };
  PX.rect = function (x, y, w, h, fill, stroke) {
    PX.px(x, y, w, h, fill);
    if (stroke) {
      PX.px(x, y, w, 1, stroke); PX.px(x, y + h - 1, w, 1, stroke);
      PX.px(x, y, 1, h, stroke); PX.px(x + w - 1, y, 1, h, stroke);
    }
  };
  PX.clear = function (color) {
    if (!PX.ctx) return;
    PX.ctx.fillStyle = PX.color(color || '#0b0a14');
    PX.ctx.fillRect(0, 0, PX.W, PX.H);
  };
  PX.hash = hash;
  PX.rand = function (seed, i) { return hash(seed * 17.13 + i * 3.71 + 0.5); };
  PX.lerp = function (a, b, t) { return a + (b - a) * t; };
  PX.clamp = function (v, a, b) { return v < a ? a : (v > b ? b : v); };
  PX.ease = function (t) { t = PX.clamp(t, 0, 1); return t * t * (3 - 2 * t); };
  PX.sprite = function (rows, map, x, y, scale) {
    if (!rows || !rows.length) return;
    var s = Math.max(1, Math.round(scale || 1));
    for (var r = 0; r < rows.length; r++) {
      var row = rows[r];
      for (var col = 0; col < row.length; col++) {
        var ch = row.charAt(col);
        var color = map && map[ch];
        if (color !== undefined && color !== null && color !== '.') {
          PX.px(x + col * s, y + r * s, s, s, color);
        }
      }
    }
  };
  PX.background = function (kind, t, opts) {
    var o = opts || {};
    var W = PX.W, H = PX.H;
    var pal = PALETTES[o.palette || (kind === 'underground' ? 'volcano' : (kind === 'desert' ? 'volcano' : kind))] || PALETTES.retro;
    var top = o.top !== undefined ? o.top : pal[0];
    var bottom = o.bottom !== undefined ? o.bottom : pal[2];
    var bands = o.bands || 8;
    for (var i = 0; i < bands; i++) {
      var c = i === 0 ? top : (i === bands - 1 ? bottom : pal[Math.min(pal.length - 1, i)]);
      var y0 = Math.floor(H * i / bands);
      var y1 = Math.floor(H * (i + 1) / bands);
      PX.px(0, y0, W, y1 - y0, c);
    }
    if (kind === 'sky' || kind === 'ocean' || kind === 'night') {
      PX.stars(t, o.seed || 7, o.stars || 24, pal);
    }
    if (kind === 'space') {
      PX.stars(t, o.seed || 11, o.stars || 60, pal);
    }
    if (kind === 'ocean') {
      for (var w = 0; w < 6; w++) {
        var wy = Math.floor(H * (0.35 + w * 0.1) + Math.sin(t * 1.3 + w) * 2);
        PX.px(0, wy, W, 1, pal[6]);
      }
    }
    if (kind === 'underground') {
      var groundY = Math.floor(H * (o.ground !== undefined ? o.ground : 0.62));
      PX.px(0, groundY, W, H - groundY, pal[5]);
      PX.px(0, groundY, W, 2, pal[7]);
      for (var k = 0; k < 18; k++) {
        var rx = Math.floor(PX.rand(o.seed || 5, k) * W);
        var ry = groundY + 4 + Math.floor(PX.rand(o.seed || 5, k + 50) * (H - groundY - 6));
        PX.px(rx, ry, 2, 2, pal[8 + (k % 3)]);
      }
    }
    if (kind === 'desert') {
      var dy = Math.floor(H * (o.ground !== undefined ? o.ground : 0.7));
      PX.px(0, dy, W, H - dy, pal[14]);
      PX.px(0, dy, W, 2, pal[15]);
    }
    if (kind === 'forest') {
      var fy = Math.floor(H * (o.ground !== undefined ? o.ground : 0.72));
      PX.px(0, fy, W, H - fy, pal[9]);
      PX.px(0, fy, W, 2, pal[6]);
    }
    var tint = o.tint;
    if (tint) {
      PX.ctx.save();
      PX.ctx.globalAlpha = o.tintAlpha !== undefined ? o.tintAlpha : 0.25;
      PX.ctx.fillStyle = tint;
      PX.ctx.fillRect(0, 0, W, H);
      PX.ctx.restore();
    }
  };
  PX.stars = function (t, seed, count, palette) {
    var pal = palette || PALETTES.space;
    var n = count || 30;
    for (var i = 0; i < n; i++) {
      var sx = Math.floor(PX.rand(seed || 3, i) * PX.W);
      var sy = Math.floor(PX.rand(seed || 3, i + 100) * PX.H * 0.55);
      var tw = 0.5 + 0.5 * Math.sin(t * 2.1 + i * 1.7);
      PX.px(sx, sy, 1, 1, tw > 0.55 ? pal[15] || '#ffffff' : pal[10] || '#8a8aa0');
    }
  };
  PX.particles = function (o) {
    var n = o.count || 24;
    var pal = o.colors || PALETTES.retro;
    var speed = o.speed !== undefined ? o.speed : 50;
    var spread = o.spread !== undefined ? o.spread : Math.PI * 2;
    var angle = o.angle !== undefined ? o.angle : -Math.PI / 2;
    var gravity = o.gravity !== undefined ? o.gravity : 60;
    var size = o.size || 2;
    var life = o.life || 2.0;
    var t = o.t || 0;
    var radius = o.radius || 0;
    for (var i = 0; i < n; i++) {
      var phase = (t / life + PX.rand(o.seed || 9, i)) % 1;
      if (phase < 0) phase += 1;
      var ang = angle + (PX.rand(o.seed || 9, i + 20) - 0.5) * spread;
      var sp = speed * (0.5 + PX.rand(o.seed || 9, i + 40));
      var x = (o.x || PX.W / 2) + Math.cos(ang) * (radius + sp * phase);
      var y = (o.y || PX.H / 2) + Math.sin(ang) * (radius + sp * phase) + gravity * phase * phase;
      if (x < 0 || x >= PX.W || y < 0 || y >= PX.H) continue;
      var color = pal[Math.floor(PX.rand(o.seed || 9, i + 60) * pal.length) % pal.length];
      PX.px(x, y, size, size, color);
    }
  };
  PX.camera = function (cam, drawFn) {
    var c = PX.ctx;
    if (!c || typeof drawFn !== 'function') return;
    var ca = cam || {};
    var zoom = ca.zoom || 1;
    c.save();
    c.translate(Math.round(PX.W / 2), Math.round(PX.H / 2));
    c.scale(zoom, zoom);
    c.translate(-(ca.x !== undefined ? ca.x : PX.W / 2), -(ca.y !== undefined ? ca.y : PX.H / 2));
    try { drawFn(); } finally { c.restore(); }
  };
  PX.shake = function (t, strength, seed) {
    var amp = strength || 2;
    var s = seed || 1;
    return {
      x: Math.round((PX.hash(t * 37.0 + s) - 0.5) * 2 * amp),
      y: Math.round((PX.hash(t * 53.0 + s + 7) - 0.5) * 2 * amp)
    };
  };
  PX.transition = function (type, p, color) {
    var c = PX.ctx;
    if (!c) return;
    var v = PX.clamp(p, 0, 1);
    var col = color || '#000000';
    if (v <= 0) return;
    if (v >= 1) { PX.clear(col); return; }
    if (type === 'wipe') {
      PX.px(0, 0, Math.round(PX.W * v), PX.H, col);
    } else if (type === 'dither') {
      var step = 4;
      for (var y = 0; y < PX.H; y += step) {
        for (var x = 0; x < PX.W; x += step) {
          var threshold = ((x / step) + (y / step)) % 2 === 0 ? 0.4 : 0.8;
          if (v > threshold) PX.px(x, y, step, step, col);
        }
      }
    } else if (type === 'iris') {
      c.fillStyle = col;
      c.beginPath();
      c.rect(0, 0, PX.W, PX.H);
      var r = Math.max(1, (1 - v) * Math.sqrt(PX.W * PX.W + PX.H * PX.H) / 2);
      c.arc(PX.W / 2, PX.H / 2, r, 0, Math.PI * 2, true);
      c.fill('evenodd');
    } else {
      c.save();
      c.globalAlpha = v;
      c.fillStyle = col;
      c.fillRect(0, 0, PX.W, PX.H);
      c.restore();
    }
  };
  PX.text = function (str, x, y, color, scale) {
    var s = String(str).toUpperCase();
    var sc = Math.max(1, Math.round(scale || 1));
    for (var i = 0; i < s.length; i++) {
      var g = FONT[s.charAt(i)];
      if (!g) continue;
      for (var r = 0; r < 5; r++) {
        for (var col = 0; col < 3; col++) {
          if (g[r].charAt(col) === '1') PX.px(x + (i * 4 + col) * sc, y + r * sc, sc, sc, color);
        }
      }
    }
  };
  PX.meter = function (x, y, w, h, value, bg, fg) {
    PX.px(x, y, w, h, bg || '#0b0a14');
    var v = PX.clamp(value, 0, 1);
    PX.px(x + 1, y + h - 1 - Math.round((h - 2) * v), w - 2, Math.round((h - 2) * v), fg || '#ff9f1c');
  };
  window.PX = PX;
})();
// </pixel-engine-js>"""

    /** Returns the engine JS with no markers. */
    fun source(): String = TEMPLATE

    private fun base64Woff2(assetLoader: (String) -> ByteArray?): String? {
        val bytes = assetLoader("noqte.woff2") ?: return null
        return Base64.getEncoder().encodeToString(bytes)
    }

    /** CSS @font-face and subtitle style variants. No letter-spacing: Persian letters stay joined. */
    fun fontFaceCss(noqteWoff2Base64: String?, family: String = "PSNoqte"): String {
        if (noqteWoff2Base64.isNullOrBlank()) return ""
        return "@font-face{font-family:'$family';src:url(data:font/woff2;base64,$noqteWoff2Base64) format('woff2');font-display:block;}"
    }
}
