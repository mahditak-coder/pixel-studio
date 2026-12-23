package ir.pixelstudio.app.core

/**
 * The motion graphics engine injected into every generated Motion Graphics page before its own script.
 * It gives the model ready-made smooth backgrounds, vector shapes, Persian text, charts, camera,
 * transitions and particles. All drawing is resolution independent (the canvas is the full output size).
 * The exact JS between the markers is executed by tools/test_motion_engine.mjs in Node.
 */
object MotionGraphicsEngine {
    const val GLOBAL = "window.PS"
    const val TEMPLATE_START = "// <motion-engine-js>"
    const val TEMPLATE_END = "// </motion-engine-js>"

    /** Short API reference placed in the model prompt. */
    val API_SUMMARY: String = """
PS.init(canvas) sets PS.W, PS.H (output size) and PS.ctx. Call it first.
PS.PALETTES has smooth color sets: "ember", "ocean", "forest", "violet", "sunset", "mono".
PS.lerp(a, b, t), PS.clamp(v, a, b), PS.ease(t), PS.easeOut(t), PS.easeInOut(t), PS.TAU = Math.PI * 2.
PS.local(t, start, end) returns { t: clamped local seconds, p: 0..1 progress, raw: unclamped progress } for a scene.
PS.bg(kind, t, opts): fills the canvas; kind is "gradient", "dark", "orbs", "grid", "dots", "waves", "aurora" or "solid". opts is optional { top, bottom, color, accent, seed }.
PS.rect(x, y, w, h, opts), PS.circle(cx, cy, r, opts), PS.ellipse(cx, cy, rx, ry, opts), PS.line(x1, y1, x2, y2, opts), PS.poly([[x, y], ...], opts), PS.triangle(x1, y1, x2, y2, x3, y3, opts).
opts for shapes: { fill, stroke, width, radius, alpha, dash, shadow, shadowBlur, glow }.
PS.pill(x, y, w, h, opts) draws a rounded pill (good for labels and progress tracks).
PS.ring(cx, cy, r, opts) draws a stroked ring; PS.progressRing(cx, cy, r, p, opts) draws a 0..1 progress ring (opts: track, stroke, width, cap).
PS.arrow(x1, y1, x2, y2, opts) draws an arrow (opts: stroke, width, head, alpha, dash).
PS.text(str, x, y, opts): Persian text; opts { size, color, weight, align ('left'|'center'|'right'), alpha, baseline, font }. Default font is Vazirmatn, RTL.
PS.paragraph(str, x, y, maxWidth, opts): wrapped Persian text; opts adds lineHeight (default size * 1.6) and align.
PS.barChart(data, x, y, w, h, opts), PS.lineChart(data, x, y, w, h, opts), PS.donut(data, cx, cy, r, opts): data is an array of numbers or {label, value} objects.
PS.camera({ x, y, zoom, rotate }, drawFn): drawFn runs in world coordinates centered on the camera.
PS.particles({ t, x, y, count, seed, colors, radius, speed, size, life, gravity, alpha }): deterministic soft particles.
PS.transition(type, p, color): overlay for scene changes; type "fade", "wipe", "slide" or "circle"; p is 0..1; call it last.
PS.layer(alpha, drawFn): runs drawFn with globalAlpha multiplied by alpha.
Never draw text with the canvas default font: always use PS.text or PS.paragraph.
""".trimIndent()

    val TEMPLATE: String = """// <motion-engine-js>
(function () {
  'use strict';
  var TAU = Math.PI * 2;
  var LAYER = 1;
  function layerAlpha() { return LAYER; }
  var PALETTES = {
    ember: ['#0b0a14', '#1a1024', '#3a1436', '#7a1f3d', '#c33b3b', '#f2622c', '#ff9f1c', '#ffe066'],
    ocean: ['#02131f', '#04263d', '#063d5c', '#0a5b80', '#0e7ea3', '#22a7c4', '#55c9d9', '#9be7ef'],
    forest: ['#07140f', '#0e2a1e', '#16402c', '#235b3a', '#2f7a4a', '#4fa35e', '#83c96b', '#c4e88a'],
    violet: ['#0b0718', '#140d2e', '#22164d', '#352270', '#4d3399', '#6b4cc4', '#9474e6', '#c9b6ff'],
    sunset: ['#1a0b2e', '#3d1245', '#6e1a4e', '#a32a4a', '#d94a3d', '#f57c33', '#ffb347', '#ffe08a'],
    mono: ['#07070a', '#111118', '#1c1c26', '#2c2c3a', '#454557', '#6a6a80', '#a0a0b4', '#e6e6f0']
  };
  var PS = { W: 0, H: 0, ctx: null, canvas: null, PALETTES: PALETTES, TAU: TAU, FONT: 'Vazirmatn, sans-serif' };
  function hash(n) {
    var v = Math.sin(n * 127.1 + 311.7) * 43758.5453123;
    return v - Math.floor(v);
  }
  function isNum(v) { return typeof v === 'number' && isFinite(v); }
  PS.init = function (canvas) {
    PS.canvas = canvas;
    PS.W = canvas.width;
    PS.H = canvas.height;
    PS.ctx = canvas.getContext('2d');
    if (PS.ctx) PS.ctx.imageSmoothingEnabled = true;
    return PS;
  };
  PS.lerp = function (a, b, t) { return a + (b - a) * t; };
  PS.clamp = function (v, a, b) { return v < a ? a : (v > b ? b : v); };
  PS.ease = function (t) { t = PS.clamp(t, 0, 1); return t * t * (3 - 2 * t); };
  PS.easeOut = function (t) { t = PS.clamp(t, 0, 1); return 1 - (1 - t) * (1 - t); };
  PS.easeInOut = function (t) {
    t = PS.clamp(t, 0, 1);
    return t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2;
  };
  PS.rand = function (seed, i) { return hash(seed * 17.13 + i * 3.71 + 0.5); };
  PS.local = function (t, start, end) {
    var span = Math.max(0.0001, end - start);
    var lt = PS.clamp(t, start, end) - start;
    var raw = (t - start) / span;
    return { t: lt, p: PS.clamp(raw, 0, 1), raw: raw };
  };
  PS.clear = function (color) {
    var c = PS.ctx;
    if (!c) return;
    c.save();
    c.globalAlpha = layerAlpha();
    c.fillStyle = color || '#0b0a14';
    c.fillRect(0, 0, PS.W, PS.H);
    c.restore();
  };
  PS._fill = function (o, fallback) {
    o = o || {};
    return o.fill !== undefined ? o.fill : (o.color !== undefined ? o.color : fallback);
  };
  PS._alpha = function (o) { return (o && isNum(o.alpha) ? PS.clamp(o.alpha, 0, 1) : 1) * LAYER; };
  PS._shape = function (o, pathFn, fillFallback, strokeFallback) {
    var c = PS.ctx;
    if (!c) return;
    o = o || {};
    c.save();
    c.globalAlpha = PS._alpha(o);
    if (o.shadow || o.glow) {
      c.shadowColor = o.shadow || o.glow;
      c.shadowBlur = isNum(o.shadowBlur) ? o.shadowBlur : 24;
    }
    c.beginPath();
    pathFn(c);
    var fill = PS._fill(o, fillFallback);
    if (fill) { c.fillStyle = fill; c.fill(); }
    var stroke = o.stroke !== undefined ? o.stroke : strokeFallback;
    if (stroke) {
      c.strokeStyle = stroke;
      c.lineWidth = isNum(o.width) ? o.width : 2;
      c.lineCap = o.cap || 'round';
      c.lineJoin = 'round';
      if (o.dash && o.dash.length) c.setLineDash(o.dash);
      c.stroke();
    }
    c.restore();
  };
  PS.rect = function (x, y, w, h, o) {
    o = o || {};
    var r = Math.max(0, isNum(o.radius) ? Math.min(o.radius, Math.abs(w) / 2, Math.abs(h) / 2) : 0);
    PS._shape(o, function (c) {
      if (r > 0 && c.roundRect) { c.roundRect(x, y, w, h, r); return; }
      if (r > 0) {
        c.moveTo(x + r, y);
        c.lineTo(x + w - r, y);
        c.quadraticCurveTo(x + w, y, x + w, y + r);
        c.lineTo(x + w, y + h - r);
        c.quadraticCurveTo(x + w, y + h, x + w - r, y + h);
        c.lineTo(x + r, y + h);
        c.quadraticCurveTo(x, y + h, x, y + h - r);
        c.lineTo(x, y + r);
        c.quadraticCurveTo(x, y, x + r, y);
        c.closePath();
        return;
      }
      c.rect(x, y, w, h);
    }, null);
  };
  PS.pill = function (x, y, w, h, o) {
    var opts = {};
    if (o) for (var k in o) if (Object.prototype.hasOwnProperty.call(o, k)) opts[k] = o[k];
    opts.radius = Math.min(w, h) / 2;
    PS.rect(x, y, w, h, opts);
  };
  PS.circle = function (cx, cy, r, o) {
    PS._shape(o, function (c) { c.arc(cx, cy, Math.max(0, r), 0, TAU); }, null);
  };
  PS.ellipse = function (cx, cy, rx, ry, o) {
    PS._shape(o, function (c) { c.ellipse(cx, cy, Math.max(0, rx), Math.max(0, ry), 0, 0, TAU); }, null);
  };
  PS.triangle = function (x1, y1, x2, y2, x3, y3, o) {
    PS._shape(o, function (c) { c.moveTo(x1, y1); c.lineTo(x2, y2); c.lineTo(x3, y3); c.closePath(); }, null);
  };
  PS.poly = function (points, o) {
    var pts = points || [];
    PS._shape(o, function (c) {
      for (var i = 0; i < pts.length; i++) {
        if (i === 0) c.moveTo(pts[i][0], pts[i][1]);
        else c.lineTo(pts[i][0], pts[i][1]);
      }
      if (pts.length > 2) c.closePath();
    }, null, null);
  };
  PS.line = function (x1, y1, x2, y2, o) {
    o = o || {};
    var opts = {};
    if (o) for (var k in o) if (Object.prototype.hasOwnProperty.call(o, k)) opts[k] = o[k];
    opts.stroke = o.stroke || '#ffffff';
    opts.fill = null;
    PS._shape(opts, function (c) { c.moveTo(x1, y1); c.lineTo(x2, y2); }, null, '#ffffff');
  };
  PS.arrow = function (x1, y1, x2, y2, o) {
    o = o || {};
    var opts = {};
    for (var k in o) if (Object.prototype.hasOwnProperty.call(o, k)) opts[k] = o[k];
    opts.stroke = o.stroke || '#ffffff';
    opts.fill = null;
    var w = isNum(o.width) ? o.width : 4;
    var head = isNum(o.head) ? o.head : Math.max(12, w * 3.5);
    var ang = Math.atan2(y2 - y1, x2 - x1);
    PS.line(x1, y1, x2, y2, opts);
    PS._shape({ stroke: opts.stroke, width: w, alpha: opts.alpha, cap: 'round' }, function (c) {
      c.moveTo(x2, y2);
      c.lineTo(x2 - Math.cos(ang - 0.45) * head, y2 - Math.sin(ang - 0.45) * head);
      c.moveTo(x2, y2);
      c.lineTo(x2 - Math.cos(ang + 0.45) * head, y2 - Math.sin(ang + 0.45) * head);
    }, null, opts.stroke);
  };
  PS.ring = function (cx, cy, r, o) {
    o = o || {};
    var opts = {};
    for (var k in o) if (Object.prototype.hasOwnProperty.call(o, k)) opts[k] = o[k];
    opts.fill = null;
    opts.stroke = o.stroke || '#ffffff';
    PS._shape(opts, function (c) { c.arc(cx, cy, Math.max(0, r), 0, TAU); }, null, '#ffffff');
  };
  PS.progressRing = function (cx, cy, r, p, o) {
    o = o || {};
    var w = isNum(o.width) ? o.width : Math.max(8, r * 0.16);
    var start = isNum(o.start) ? o.start : -Math.PI / 2;
    var end = start + TAU * PS.clamp(p, 0, 1);
    if (o.track) {
      PS._shape({ fill: null, stroke: o.track, width: w, alpha: o.alpha === undefined ? 0.25 : o.alpha, cap: o.cap || 'round' }, function (c) {
        c.arc(cx, cy, r, 0, TAU);
      }, null, o.track);
    }
    PS._shape({ fill: null, stroke: o.stroke || '#ff9f1c', width: w, alpha: o.alpha, cap: o.cap || 'round', shadow: o.shadow, shadowBlur: o.shadowBlur }, function (c) {
      c.arc(cx, cy, r, start, end);
    }, null, o.stroke || '#ff9f1c');
  };
  PS._font = function (o) {
    o = o || {};
    var weight = o.weight !== undefined ? o.weight : 700;
    var size = isNum(o.size) ? o.size : 48;
    var font = o.font || PS.FONT;
    return weight + ' ' + size + 'px ' + font;
  };
  PS.text = function (str, x, y, o) {
    var c = PS.ctx;
    if (!c) return;
    o = o || {};
    c.save();
    c.globalAlpha = PS._alpha(o);
    c.font = PS._font(o);
    c.fillStyle = o.color || '#ffffff';
    c.textAlign = o.align || 'center';
    c.textBaseline = o.baseline || 'middle';
    c.direction = o.dir || 'rtl';
    if (o.shadow) { c.shadowColor = o.shadow; c.shadowBlur = isNum(o.shadowBlur) ? o.shadowBlur : 16; }
    c.fillText(String(str === undefined || str === null ? '' : str), x, y);
    c.restore();
  };
  PS._wrap = function (text, maxWidth, font) {
    var c = PS.ctx;
    if (!c) return [String(text || '')];
    c.save();
    c.font = font;
    var words = String(text === undefined || text === null ? '' : text).split(/\s+/);
    var lines = [];
    var cur = '';
    for (var i = 0; i < words.length; i++) {
      var w = words[i];
      if (!w) continue;
      var test = cur ? (cur + ' ' + w) : w;
      if (cur && c.measureText(test).width > maxWidth) {
        lines.push(cur);
        cur = w;
      } else {
        cur = test;
      }
    }
    if (cur) lines.push(cur);
    c.restore();
    return lines.length ? lines : [''];
  };
  PS.paragraph = function (str, x, y, maxWidth, o) {
    o = o || {};
    var size = isNum(o.size) ? o.size : 40;
    var lh = isNum(o.lineHeight) ? o.lineHeight : size * 1.6;
    var lines = PS._wrap(str, maxWidth, PS._font(o));
    for (var i = 0; i < lines.length; i++) {
      PS.text(lines[i], x, y + i * lh, o);
    }
    return lines.length;
  };
  PS.bg = function (kind, t, o) {
    var c = PS.ctx;
    if (!c) return;
    o = o || {};
    var W = PS.W, H = PS.H;
    var pal = PALETTES[o.palette || 'violet'] || PALETTES.violet;
    var top = o.top || pal[1];
    var bottom = o.bottom || pal[0];
    var accent = o.accent || pal[5];
    t = t || 0;
    c.save();
    c.globalAlpha = layerAlpha();
    if (kind === 'solid') {
      c.fillStyle = o.color || top;
      c.fillRect(0, 0, W, H);
    } else if (kind === 'dark') {
      var dg = c.createLinearGradient(0, 0, 0, H);
      dg.addColorStop(0, top);
      dg.addColorStop(1, bottom);
      c.fillStyle = dg;
      c.fillRect(0, 0, W, H);
      var glow = c.createRadialGradient(W * 0.5, H * 0.35, 0, W * 0.5, H * 0.35, Math.max(W, H) * 0.7);
      glow.addColorStop(0, accent);
      glow.addColorStop(1, 'rgba(0,0,0,0)');
      c.globalAlpha = (0.12 + 0.04 * Math.sin(t * 0.8)) * layerAlpha();
      c.fillStyle = glow;
      c.fillRect(0, 0, W, H);
    } else if (kind === 'gradient') {
      var g = c.createLinearGradient(0, 0, W, H);
      g.addColorStop(0, top);
      g.addColorStop(1, bottom);
      c.fillStyle = g;
      c.fillRect(0, 0, W, H);
      c.globalAlpha = 0.25 * layerAlpha();
      var rg = c.createRadialGradient(W * 0.75, H * 0.2, 0, W * 0.75, H * 0.2, Math.max(W, H) * 0.6);
      rg.addColorStop(0, accent);
      rg.addColorStop(1, 'rgba(0,0,0,0)');
      c.fillStyle = rg;
      c.fillRect(0, 0, W, H);
    } else if (kind === 'orbs') {
      c.fillStyle = bottom;
      c.fillRect(0, 0, W, H);
      var seed = o.seed || 5;
      var count = o.count || 5;
      for (var i = 0; i < count; i++) {
        var bx = W * (0.15 + 0.7 * PS.rand(seed, i));
        var by = H * (0.15 + 0.7 * PS.rand(seed, i + 20));
        var r = Math.min(W, H) * (0.18 + 0.18 * PS.rand(seed, i + 40));
        var dx = Math.cos(t * 0.4 + i * 1.3) * W * 0.06;
        var dy = Math.sin(t * 0.5 + i * 0.9) * H * 0.04;
        var og = c.createRadialGradient(bx + dx, by + dy, 0, bx + dx, by + dy, r);
        var col = pal[(i % 4) + 3] || accent;
        og.addColorStop(0, col);
        og.addColorStop(1, 'rgba(0,0,0,0)');
        c.globalAlpha = 0.45 * layerAlpha();
        c.fillStyle = og;
        c.fillRect(0, 0, W, H);
      }
    } else if (kind === 'grid') {
      c.fillStyle = bottom;
      c.fillRect(0, 0, W, H);
      var step = o.step || Math.max(40, Math.round(Math.min(W, H) / 14));
      var drift = (t * (o.speed || 12)) % step;
      c.strokeStyle = o.gridColor || accent;
      c.globalAlpha = 0.16 * layerAlpha();
      c.lineWidth = 1;
      for (var x = -step + drift; x < W + step; x += step) {
        c.beginPath(); c.moveTo(x, 0); c.lineTo(x, H); c.stroke();
      }
      for (var y = -step + drift; y < H + step; y += step) {
        c.beginPath(); c.moveTo(0, y); c.lineTo(W, y); c.stroke();
      }
      c.globalAlpha = 0.35 * layerAlpha();
      var vg = c.createLinearGradient(0, 0, 0, H);
      vg.addColorStop(0, top);
      vg.addColorStop(1, 'rgba(0,0,0,0)');
      c.fillStyle = vg;
      c.fillRect(0, 0, W, H);
    } else if (kind === 'dots') {
      c.fillStyle = bottom;
      c.fillRect(0, 0, W, H);
      var ds = o.step || Math.max(36, Math.round(Math.min(W, H) / 18));
      var dr = (t * 8) % ds;
      c.fillStyle = accent;
      for (var gy = -ds + dr; gy < H + ds; gy += ds) {
        for (var gx = -ds + dr; gx < W + ds; gx += ds) {
          c.globalAlpha = (0.12 + 0.1 * PS.rand(gx + gy * 0.13, Math.floor(t * 2))) * layerAlpha();
          c.beginPath(); c.arc(gx, gy, 2, 0, TAU); c.fill();
        }
      }
    } else if (kind === 'waves') {
      var wg = c.createLinearGradient(0, 0, 0, H);
      wg.addColorStop(0, top);
      wg.addColorStop(1, bottom);
      c.fillStyle = wg;
      c.fillRect(0, 0, W, H);
      for (var wv = 0; wv < 4; wv++) {
        c.beginPath();
        var baseY = H * (0.62 + wv * 0.09);
        var amp = H * (0.025 + wv * 0.008);
        for (var px = 0; px <= W; px += Math.max(8, W / 120)) {
          var py = baseY + Math.sin(px / W * TAU * (1.5 + wv * 0.5) + t * (0.8 + wv * 0.3)) * amp;
          if (px === 0) c.moveTo(px, py); else c.lineTo(px, py);
        }
        c.lineTo(W, H);
        c.lineTo(0, H);
        c.closePath();
        c.globalAlpha = (0.18 + wv * 0.08) * layerAlpha();
        c.fillStyle = pal[(wv % 3) + 4] || accent;
        c.fill();
      }
    } else if (kind === 'aurora') {
      c.fillStyle = bottom;
      c.fillRect(0, 0, W, H);
      for (var a = 0; a < 3; a++) {
        var ax = W * (0.25 + a * 0.25) + Math.sin(t * 0.5 + a) * W * 0.1;
        var ay = H * 0.35 + Math.cos(t * 0.4 + a * 1.7) * H * 0.12;
        var ar = Math.max(W, H) * 0.45;
        var ag = c.createRadialGradient(ax, ay, 0, ax, ay, ar);
        ag.addColorStop(0, pal[(a % 3) + 5] || accent);
        ag.addColorStop(1, 'rgba(0,0,0,0)');
        c.globalAlpha = 0.28 * layerAlpha();
        c.fillStyle = ag;
        c.fillRect(0, 0, W, H);
      }
    } else {
      c.fillStyle = bottom;
      c.fillRect(0, 0, W, H);
    }
    c.restore();
  };
  PS.camera = function (cam, drawFn) {
    var c = PS.ctx;
    if (!c || typeof drawFn !== 'function') return;
    var ca = cam || {};
    var zoom = isNum(ca.zoom) ? ca.zoom : 1;
    var cx = isNum(ca.x) ? ca.x : PS.W / 2;
    var cy = isNum(ca.y) ? ca.y : PS.H / 2;
    var rot = isNum(ca.rotate) ? ca.rotate : 0;
    c.save();
    c.translate(PS.W / 2, PS.H / 2);
    c.rotate(rot);
    c.scale(zoom, zoom);
    c.translate(-cx, -cy);
    try { drawFn(); } finally { c.restore(); }
  };
  PS.layer = function (alpha, drawFn) {
    var c = PS.ctx;
    if (!c || typeof drawFn !== 'function') return;
    var a = PS.clamp(isNum(alpha) ? alpha : 1, 0, 1);
    var prev = LAYER;
    LAYER = prev * a;
    c.save();
    try { drawFn(); } finally { c.restore(); LAYER = prev; }
  };
  PS.particles = function (o) {
    var c = PS.ctx;
    if (!c) return;
    o = o || {};
    var n = o.count || 24;
    var cols = o.colors || PALETTES.violet;
    var t = o.t || 0;
    var speed = isNum(o.speed) ? o.speed : 80;
    var size = isNum(o.size) ? o.size : 6;
    var life = isNum(o.life) ? o.life : 2.5;
    var gravity = isNum(o.gravity) ? o.gravity : 20;
    var radius = isNum(o.radius) ? o.radius : 0;
    var seed = o.seed || 9;
    var ox = isNum(o.x) ? o.x : PS.W / 2;
    var oy = isNum(o.y) ? o.y : PS.H / 2;
    var spread = isNum(o.spread) ? o.spread : TAU;
    var angle = isNum(o.angle) ? o.angle : -Math.PI / 2;
    var alpha = isNum(o.alpha) ? o.alpha : 0.8;
    c.save();
    for (var i = 0; i < n; i++) {
      var phase = (t / life + PS.rand(seed, i)) % 1;
      if (phase < 0) phase += 1;
      var ang = angle + (PS.rand(seed, i + 20) - 0.5) * spread;
      var sp = speed * (0.5 + PS.rand(seed, i + 40));
      var x = ox + Math.cos(ang) * (radius + sp * phase);
      var y = oy + Math.sin(ang) * (radius + sp * phase) + gravity * phase * phase;
      var r = size * (1 - phase * 0.6);
      if (r <= 0 || x < -50 || x > PS.W + 50 || y < -50 || y > PS.H + 50) continue;
      c.globalAlpha = alpha * (1 - phase) * layerAlpha();
      c.fillStyle = cols[Math.floor(PS.rand(seed, i + 60) * cols.length) % cols.length];
      c.beginPath();
      c.arc(x, y, r, 0, TAU);
      c.fill();
    }
    c.restore();
  };
  PS._values = function (data) {
    var out = [];
    for (var i = 0; i < (data || []).length; i++) {
      var d = data[i];
      if (isNum(d)) out.push({ label: '', value: d });
      else if (d && isNum(d.value)) out.push({ label: d.label || '', value: d.value });
    }
    return out;
  };
  PS.barChart = function (data, x, y, w, h, o) {
    var c = PS.ctx;
    if (!c) return;
    o = o || {};
    var items = PS._values(data);
    if (!items.length) return;
    var maxV = 0;
    for (var i = 0; i < items.length; i++) if (items[i].value > maxV) maxV = items[i].value;
    if (maxV <= 0) maxV = 1;
    var gap = isNum(o.gap) ? o.gap : w * 0.03;
    var bw = (w - gap * (items.length - 1)) / items.length;
    var pal = PALETTES[o.palette || 'violet'] || PALETTES.violet;
    var labels = o.labels !== false;
    var alpha = PS._alpha(o);
    for (var j = 0; j < items.length; j++) {
      var v = Math.max(0, items[j].value) / maxV;
      var grow = isNum(o.progress) ? PS.clamp(o.progress, 0, 1) : 1;
      var bh = h * v * PS.easeOut(grow);
      var bx = x + j * (bw + gap);
      PS.rect(bx, y + h - bh, bw, bh, {
        fill: o.color || pal[4 + (j % 4)] || '#6b4cc4',
        radius: isNum(o.radius) ? o.radius : Math.min(12, bw / 3),
        alpha: alpha
      });
      if (labels && items[j].label) {
        PS.text(items[j].label, bx + bw / 2, y + h + (isNum(o.labelSize) ? o.labelSize : 26), {
          size: isNum(o.labelSize) ? o.labelSize : 24,
          color: o.labelColor || '#e6e6f0',
          alpha: alpha
        });
      }
    }
  };
  PS.lineChart = function (data, x, y, w, h, o) {
    var c = PS.ctx;
    if (!c) return;
    o = o || {};
    var items = PS._values(data);
    if (items.length < 2) return;
    var maxV = 0, minV = items[0].value;
    for (var i = 0; i < items.length; i++) {
      if (items[i].value > maxV) maxV = items[i].value;
      if (items[i].value < minV) minV = items[i].value;
    }
    var span = maxV - minV;
    if (span <= 0) span = 1;
    var progress = isNum(o.progress) ? PS.clamp(o.progress, 0, 1) : 1;
    var count = Math.max(2, Math.ceil(items.length * progress));
    var pts = [];
    for (var j = 0; j < count; j++) {
      var px = x + w * (j / (items.length - 1));
      var py = y + h - h * ((items[j].value - minV) / span);
      pts.push([px, py]);
    }
    var stroke = o.stroke || (PALETTES[o.palette || 'violet'] || PALETTES.violet)[5] || '#9474e6';
    PS.poly(pts, { stroke: stroke, width: isNum(o.width) ? o.width : 6, alpha: PS._alpha(o) });
    if (o.fill) {
      var closed = pts.slice();
      closed.push([pts[pts.length - 1][0], y + h]);
      closed.push([pts[0][0], y + h]);
      PS.poly(closed, { fill: o.fill, alpha: 0.25 * PS._alpha(o) });
    }
    for (var k = 0; k < pts.length; k++) {
      PS.circle(pts[k][0], pts[k][1], isNum(o.dot) ? o.dot : 8, { fill: o.dotColor || '#ffffff', alpha: PS._alpha(o) });
    }
  };
  PS.donut = function (data, cx, cy, r, o) {
    o = o || {};
    var items = PS._values(data);
    if (!items.length) return;
    var total = 0;
    for (var i = 0; i < items.length; i++) total += Math.max(0, items[i].value);
    if (total <= 0) total = 1;
    var pal = PALETTES[o.palette || 'violet'] || PALETTES.violet;
    var progress = isNum(o.progress) ? PS.clamp(o.progress, 0, 1) : 1;
    var start = -Math.PI / 2;
    var width = isNum(o.width) ? o.width : Math.max(12, r * 0.28);
    var alpha = PS._alpha(o);
    if (o.track) PS.ring(cx, cy, r, { stroke: o.track, width: width, alpha: 0.25 * alpha });
    for (var j = 0; j < items.length; j++) {
      var frac = Math.max(0, items[j].value) / total * progress;
      var end = start + TAU * frac;
      if (frac > 0) {
        PS._shape({ fill: null, stroke: o.colors && o.colors[j] ? o.colors[j] : (pal[4 + (j % 4)] || '#6b4cc4'), width: width, alpha: alpha, cap: 'butt' }, function (c) {
          c.arc(cx, cy, r, start, end);
        }, null, '#ffffff');
      }
      start = end;
    }
  };
  PS.transition = function (type, p, color) {
    var c = PS.ctx;
    if (!c) return;
    var v = PS.clamp(p, 0, 1);
    var col = color || '#000000';
    if (v <= 0) return;
    c.save();
    c.globalAlpha = layerAlpha();
    c.fillStyle = col;
    if (v >= 1) {
      c.fillRect(0, 0, PS.W, PS.H);
    } else if (type === 'wipe') {
      c.fillRect(0, 0, PS.W * v, PS.H);
    } else if (type === 'slide') {
      c.fillRect(0, PS.H * (1 - v), PS.W, PS.H * v);
    } else if (type === 'circle') {
      c.beginPath();
      c.rect(0, 0, PS.W, PS.H);
      var r = (1 - v) * Math.sqrt(PS.W * PS.W + PS.H * PS.H) / 2;
      c.arc(PS.W / 2, PS.H / 2, Math.max(0.5, r), 0, TAU, true);
      c.fill('evenodd');
    } else {
      c.globalAlpha = v * layerAlpha();
      c.fillRect(0, 0, PS.W, PS.H);
    }
    c.restore();
  };
  window.PS = PS;
})();
// </motion-engine-js>"""

    /** Returns the engine JS (markers included, same as the Node test reads). */
    fun source(): String = TEMPLATE
}
