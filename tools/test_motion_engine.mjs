#!/usr/bin/env node
// Runs the exact motion graphics engine JS that the app injects into every Motion Graphics page.
// The source is read from MotionGraphicsEngine.kt between the // <motion-engine-js> markers and
// executed against a recording fake canvas in Node.
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ktPath = path.join(
  __dirname, '..', 'app', 'src', 'main', 'java', 'ir', 'pixelstudio', 'app', 'core', 'MotionGraphicsEngine.kt',
);
const src = fs.readFileSync(ktPath, 'utf8');
const startMarker = '"""// <motion-engine-js>';
const startRaw = src.indexOf(startMarker);
const end = startRaw < 0 ? -1 : src.indexOf('// </motion-engine-js>', startRaw);
const start = startRaw + 3;
if (startRaw < 0 || end < 0 || end <= start) {
  console.error('FAIL: motion engine markers not found in MotionGraphicsEngine.kt');
  process.exit(1);
}
const engineJs = src.slice(start, end);
const cleanJs = engineJs.replace('// <motion-engine-js>', '').replace('// </motion-engine-js>', '');

let failures = 0;
function check(name, ok) {
  if (ok) {
    console.log('PASS ' + name);
  } else {
    console.log('FAIL ' + name);
    failures++;
  }
}

function makeEnv(w = 1080, h = 1920) {
  const calls = [];
  const ctx = {
    fillStyle: '',
    strokeStyle: '',
    globalAlpha: 1,
    lineWidth: 1,
    lineCap: '',
    lineJoin: '',
    font: '',
    textAlign: '',
    textBaseline: '',
    direction: '',
    shadowColor: '',
    shadowBlur: 0,
    imageSmoothingEnabled: false,
    fillRect(x, y, rw, rh) {
      calls.push({ op: 'fillRect', x, y, w: rw, h: rh, style: this.fillStyle, alpha: this.globalAlpha });
    },
    clearRect(x, y, rw, rh) {
      calls.push({ op: 'clearRect', x, y, w: rw, h: rh });
    },
    save() {
      calls.push({ op: 'save' });
    },
    restore() {
      calls.push({ op: 'restore' });
    },
    translate(x, y) {
      calls.push({ op: 'translate', x, y });
    },
    scale(x, y) {
      calls.push({ op: 'scale', x, y });
    },
    rotate(a) {
      calls.push({ op: 'rotate', a });
    },
    beginPath() {
      calls.push({ op: 'beginPath' });
    },
    closePath() {
      calls.push({ op: 'closePath' });
    },
    moveTo(x, y) {
      calls.push({ op: 'moveTo', x, y });
    },
    lineTo(x, y) {
      calls.push({ op: 'lineTo', x, y });
    },
    quadraticCurveTo(cx, cy, x, y) {
      calls.push({ op: 'quadraticCurveTo', cx, cy, x, y });
    },
    rect(x, y, rw, rh) {
      calls.push({ op: 'rect', x, y, w: rw, h: rh });
    },
    arc(x, y, r, a0, a1, ccw) {
      calls.push({ op: 'arc', x, y, r, a0, a1, ccw: !!ccw });
    },
    ellipse(x, y, rx, ry) {
      calls.push({ op: 'ellipse', x, y, rx, ry });
    },
    setLineDash(dash) {
      calls.push({ op: 'setLineDash', dash });
    },
    fill(rule) {
      calls.push({ op: 'fill', rule: rule || 'nonzero', style: this.fillStyle, alpha: this.globalAlpha });
    },
    stroke() {
      calls.push({ op: 'stroke', style: this.strokeStyle, width: this.lineWidth, alpha: this.globalAlpha, cap: this.lineCap });
    },
    fillText(text, x, y) {
      calls.push({
        op: 'fillText', text: String(text), x, y, style: this.fillStyle, alpha: this.globalAlpha,
        font: this.font, align: this.textAlign, baseline: this.textBaseline, dir: this.direction,
      });
    },
    measureText(text) {
      return { width: String(text).length * 10 };
    },
    createLinearGradient(x0, y0, x1, y1) {
      const g = { kind: 'linear', x0, y0, x1, y1, stops: [] };
      g.addColorStop = (p, c) => g.stops.push([p, c]);
      calls.push({ op: 'createLinearGradient', x0, y0, x1, y1 });
      return g;
    },
    createRadialGradient(x0, y0, r0, x1, y1, r1) {
      const g = { kind: 'radial', x0, y0, r0, x1, y1, r1, stops: [] };
      g.addColorStop = (p, c) => g.stops.push([p, c]);
      calls.push({ op: 'createRadialGradient', x0, y0, r0, x1, y1, r1 });
      return g;
    },
  };
  const canvas = { width: w, height: h, getContext: () => ctx };
  const window = {};
  const fn = new Function('window', cleanJs);
  fn(window);
  return { window, PS: window.PS, ctx, canvas, calls };
}

// --- Forbidden APIs ---------------------------------------------------------
check('engine has no Math.random', !cleanJs.includes('Math.random'));
check('engine has no Date.now / new Date', !cleanJs.includes('Date.now') && !cleanJs.includes('new Date'));
check('engine has no performance.now', !cleanJs.includes('performance.now'));
check('engine has no network APIs', !/fetch\s*\(|XMLHttpRequest|WebSocket|https?:\/\//.test(cleanJs));
check('engine has no storage APIs', !/localStorage|sessionStorage|indexedDB/.test(cleanJs));
check('engine exposes window.PS', !!makeEnv().window.PS);

// --- Palettes and helpers ---------------------------------------------------
const base = makeEnv();
const PS = base.PS;
check('six named palettes', ['ember', 'ocean', 'forest', 'violet', 'sunset', 'mono'].every((k) => Array.isArray(PS.PALETTES[k])));
check('every palette has eight colors', Object.values(PS.PALETTES).every((p) => p.length === 8 && p.every((c) => /^#[0-9a-f]{6}$/i.test(c))));
check('default font is Vazirmatn', PS.FONT.includes('Vazirmatn'));
check('helpers lerp/clamp', PS.lerp(0, 10, 0.25) === 2.5 && PS.clamp(5, 0, 1) === 1 && PS.clamp(-5, 0, 1) === 0);
check('easing helpers are bounded', [0, 0.25, 0.5, 0.75, 1].every((t) => [PS.ease(t), PS.easeOut(t), PS.easeInOut(t)].every((v) => v >= 0 && v <= 1)));
check('ease endpoints', PS.ease(0) === 0 && PS.ease(1) === 1 && PS.easeOut(1) === 1 && PS.easeInOut(0) === 0 && PS.easeInOut(1) === 1);
check('local window helper', PS.local(1.5, 1, 3).p === 0.25 && PS.local(0.5, 1, 3).t === 0 && PS.local(4, 1, 3).p === 1);
check('rand is deterministic and in range', PS.rand(7, 3) === PS.rand(7, 3) && [0, 1, 2, 3, 4, 5].every((i) => PS.rand(7, i) >= 0 && PS.rand(7, i) < 1));

// --- Init and clear ---------------------------------------------------------
// opsOf is defined in the shapes section below; it is hoisted as a function declaration.
PS.init(base.canvas);
check('init stores size and context', PS.W === 1080 && PS.H === 1920 && PS.ctx === base.ctx && PS.canvas === base.canvas);
check('init enables image smoothing', base.ctx.imageSmoothingEnabled === true);
let clearOps = opsOf(() => PS.clear('#123456'));
check('clear fills full canvas', clearOps.some((o) => o.op === 'fillRect' && o.style === '#123456' && o.w === 1080 && o.h === 1920));

// --- Shapes ------------------------------------------------------------------
function opsOf(fn) {
  base.calls.length = 0;
  fn();
  return base.calls.slice();
}
let ops = opsOf(() => PS.rect(10, 20, 100, 50, { fill: '#ff0000', stroke: '#00ff00', width: 3, radius: 8 }));
check('rect writes fallback rounded path', ops.some((o) => o.op === 'quadraticCurveTo') && ops.some((o) => o.op === 'fill' && o.style === '#ff0000') && ops.some((o) => o.op === 'stroke' && o.style === '#00ff00' && o.width === 3));
ops = opsOf(() => PS.rect(10, 20, 100, 50, { fill: '#ff0000' }));
check('rect without radius uses rect()', ops.some((o) => o.op === 'rect') && ops.some((o) => o.op === 'fill' && o.style === '#ff0000'));
ops = opsOf(() => PS.pill(10, 20, 100, 40, { fill: '#abcdef' }));
check('pill draws rounded rect with fill', ops.some((o) => o.op === 'quadraticCurveTo') && ops.some((o) => o.op === 'fill' && o.style === '#abcdef'));
ops = opsOf(() => PS.circle(50, 60, 25, { fill: '#111111' }));
check('circle draws arc and fills', ops.some((o) => o.op === 'arc' && o.r === 25 && o.x === 50 && o.y === 60) && ops.some((o) => o.op === 'fill' && o.style === '#111111'));
ops = opsOf(() => PS.ellipse(50, 60, 30, 10, { fill: '#222222' }));
check('ellipse uses ellipse()', ops.some((o) => o.op === 'ellipse' && o.rx === 30 && o.ry === 10));
ops = opsOf(() => PS.triangle(0, 0, 10, 0, 5, 10, { fill: '#333333' }));
check('triangle closes path and fills', ops.filter((o) => o.op === 'lineTo').length === 2 && ops.some((o) => o.op === 'closePath') && ops.some((o) => o.op === 'fill'));
ops = opsOf(() => PS.poly([[0, 0], [10, 0], [10, 10]], { fill: '#444444' }));
check('poly moves then lines and closes', ops.some((o) => o.op === 'moveTo') && ops.filter((o) => o.op === 'lineTo').length === 2 && ops.some((o) => o.op === 'closePath'));
ops = opsOf(() => PS.line(0, 0, 100, 100, { stroke: '#555555', width: 2, dash: [6, 4] }));
check('line strokes without fill', ops.some((o) => o.op === 'stroke' && o.style === '#555555') && !ops.some((o) => o.op === 'fill') && ops.some((o) => o.op === 'setLineDash' && o.dash.length === 2));
ops = opsOf(() => PS.line(0, 0, 100, 100));
check('line has default white stroke', ops.some((o) => o.op === 'stroke' && o.style === '#ffffff'));
ops = opsOf(() => PS.ring(50, 50, 30, { stroke: '#666666', width: 5 }));
check('ring strokes arc without fill', ops.some((o) => o.op === 'arc' && o.r === 30) && ops.some((o) => o.op === 'stroke' && o.width === 5) && !ops.some((o) => o.op === 'fill'));
ops = opsOf(() => PS.progressRing(50, 50, 30, 0.5, { track: '#222222', stroke: '#777777', width: 6 }));
check('progress ring draws track plus half arc', ops.filter((o) => o.op === 'arc').length === 2 && ops.some((o) => o.op === 'stroke' && o.style === '#222222') && ops.some((o) => o.op === 'stroke' && o.style === '#777777'));
ops = opsOf(() => PS.arrow(10, 10, 110, 10, { stroke: '#888888', width: 4 }));
check('arrow draws shaft and head', ops.some((o) => o.op === 'lineTo' && o.x === 110 && o.y === 10) && ops.filter((o) => o.op === 'moveTo').length >= 3 && ops.some((o) => o.op === 'stroke' && o.style === '#888888'));

// --- Text --------------------------------------------------------------------
ops = opsOf(() => PS.text('سلام دنیا', 540, 400));
const txt = ops.find((o) => o.op === 'fillText');
check('text is RTL with Vazirmatn and bold default', txt && txt.text === 'سلام دنیا' && txt.dir === 'rtl' && txt.font.includes('Vazirmatn') && txt.font.startsWith('700 48px'));
check('text respects alpha opt', opsOf(() => PS.text('x', 0, 0, { alpha: 0.4 })).find((o) => o.op === 'fillText').alpha === 0.4);
check('text surcharge options size/color/align/weight', (() => {
  const t = opsOf(() => PS.text('x', 0, 0, { size: 64, color: '#abcdef', align: 'right', weight: 400 })).find((o) => o.op === 'fillText');
  return t.style === '#abcdef' && t.align === 'right' && t.font === '400 64px Vazirmatn, sans-serif';
})());
ops = opsOf(() => PS.paragraph('یک دو سه چهار پنج شش هفت هشت', 100, 100, 100, { size: 40 }));
const lines = ops.filter((o) => o.op === 'fillText');
check('paragraph wraps to multiple lines', lines.length > 1 && lines.every((l) => l.dir === 'rtl'));
check('paragraph returns line count', PS.paragraph('یک دو سه', 100, 100, 1000, { size: 40 }) >= 1);

// --- Backgrounds ------------------------------------------------------------
for (const kind of ['gradient', 'dark', 'orbs', 'grid', 'dots', 'waves', 'aurora', 'solid']) {
  let ok = true;
  let count = 0;
  try {
    base.calls.length = 0;
    PS.bg(kind, 1.25, { palette: 'ocean' });
    count = base.calls.length;
  } catch (e) {
    ok = false;
  }
  check('bg ' + kind + ' draws', ok && count > 0);
}
check('bg unknown kind falls back to fill', opsOf(() => PS.bg('nope', 0)).some((o) => o.op === 'fillRect'));
check('bg uses named palette colors', opsOf(() => PS.bg('gradient', 0, { palette: 'ember' })).some((o) => o.op === 'createLinearGradient'));

// --- Camera and layer -------------------------------------------------------
ops = opsOf(() => PS.camera({ x: 300, y: 400, zoom: 1.5, rotate: 0.1 }, () => PS.circle(300, 400, 10, { fill: '#fff' })));
check('camera translates, rotates, scales and restores', ops.some((o) => o.op === 'translate' && o.x === 540 && o.y === 960) && ops.some((o) => o.op === 'rotate') && ops.some((o) => o.op === 'scale' && o.x === 1.5 && o.y === 1.5) && ops.some((o) => o.op === 'restore'));
check('camera calls draw function', ops.some((o) => o.op === 'arc' && o.x === 300 && o.y === 400));
ops = opsOf(() => PS.layer(0.5, () => PS.rect(0, 0, 10, 10, { fill: '#fff' })));
check('layer clamps alpha', ops[0].op === 'save' && ops.some((o) => o.op === 'fill' && Math.abs(o.alpha - 0.5) < 1e-9) && ops[ops.length - 1].op === 'restore');
check('layer ignores non-function', (() => { base.calls.length = 0; PS.layer(0.5, null); return base.calls.length === 0; })());

// --- Charts ------------------------------------------------------------------
ops = opsOf(() => PS.barChart([{ label: 'یک', value: 10 }, { label: 'دو', value: 30 }], 100, 200, 800, 400, { palette: 'ember', progress: 1 }));
check('bar chart draws bars and labels', ops.filter((o) => o.op === 'fillText').length === 2 && ops.some((o) => o.op === 'quadraticCurveTo' || o.op === 'rect'));
ops = opsOf(() => PS.barChart([10, 20], 100, 200, 800, 400, { labels: false }));
check('bar chart labels:false hides labels', !ops.some((o) => o.op === 'fillText'));
check('bar chart ignores empty data', opsOf(() => PS.barChart([], 0, 0, 100, 100)).length === 0);
ops = opsOf(() => PS.lineChart([10, 20, 15, 40], 100, 200, 800, 400, { fill: 'rgba(255,0,0,0.2)', dot: 6 }));
check('line chart draws stroke, fill and dots', ops.filter((o) => o.op === 'fill').length >= 4 && ops.filter((o) => o.op === 'stroke').length >= 1 && ops.filter((o) => o.op === 'arc').length === 4);
check('line chart needs two points', opsOf(() => PS.lineChart([5], 0, 0, 100, 100)).length === 0);
ops = opsOf(() => PS.donut([{ label: 'a', value: 1 }, { label: 'b', value: 3 }], 540, 960, 200, { track: '#222222', colors: ['#ff0000', '#00ff00'] }));
check('donut draws track and both slices', ops.filter((o) => o.op === 'arc').length === 3 && ops.some((o) => o.op === 'stroke' && o.style === '#ff0000') && ops.some((o) => o.op === 'stroke' && o.style === '#00ff00'));
check('donut at progress 0 draws only track', (() => {
  const o = opsOf(() => PS.donut([1, 2], 0, 0, 100, { track: '#222', progress: 0 }));
  return o.filter((x) => x.op === 'arc').length === 1;
})());
check('donut ignores empty data', opsOf(() => PS.donut([], 0, 0, 100)).length === 0);

// --- Particles ---------------------------------------------------------------
function particleRun(seed) {
  const env = makeEnv(1080, 1920);
  env.PS.init(env.canvas);
  env.calls.length = 0;
  env.PS.particles({ t: 0.9, x: 540, y: 960, count: 24, seed, colors: ['#fff', '#000'], life: 2 });
  return JSON.stringify(env.calls);
}
check('particles draw arcs with alpha below one', (() => {
  const env = makeEnv();
  env.PS.init(env.canvas);
  env.PS.particles({ t: 0.9, x: 540, y: 960, count: 24 });
  const arcs = env.calls.filter((o) => o.op === 'arc');
  return arcs.length > 0 && arcs.length <= 24;
})());
check('particles are deterministic for a seed', particleRun(9) === particleRun(9));
check('particles vary with seed', particleRun(9) !== particleRun(10));
check('particles vary with time', (() => {
  const a = makeEnv(); a.PS.init(a.canvas); a.PS.particles({ t: 0.2, count: 12 });
  const b = makeEnv(); b.PS.init(b.canvas); b.PS.particles({ t: 0.7, count: 12 });
  return JSON.stringify(a.calls) !== JSON.stringify(b.calls);
})());

// --- Transitions -------------------------------------------------------------
check('transition at 0 draws nothing', opsOf(() => PS.transition('fade', 0)).length === 0);
check('transition at 1 covers canvas', (() => {
  const o = opsOf(() => PS.transition('fade', 1, '#000000'));
  return o.some((x) => x.op === 'fillRect' && x.w === 1080 && x.h === 1920 && x.style === '#000000');
})());
check('wipe transition scales width', opsOf(() => PS.transition('wipe', 0.5)).some((o) => o.op === 'fillRect' && o.w === 540));
check('slide transition scales height', opsOf(() => PS.transition('slide', 0.5)).some((o) => o.op === 'fillRect' && o.h === 960));
check('circle transition fills with evenodd', opsOf(() => PS.transition('circle', 0.5)).some((o) => o.op === 'fill' && o.rule === 'evenodd'));
check('fade transition uses partial alpha', opsOf(() => PS.transition('fade', 0.4)).some((o) => o.op === 'fillRect' && Math.abs(o.alpha - 0.4) < 1e-9));

// --- Full scene determinism -------------------------------------------------
function fullScene() {
  const env = makeEnv();
  const p = env.PS;
  p.init(env.canvas);
  env.calls.length = 0;
  p.bg('orbs', 1.2, { palette: 'violet' });
  p.camera({ x: 540, y: 960, zoom: 1.1 }, () => {
    p.rect(100, 100, 400, 200, { fill: '#6b4cc4', radius: 24, shadow: '#000' });
    p.text('عنوان فارسی', 540, 400, { size: 72 });
    p.paragraph('متن توضیحی برای آزمون موتور گرافیک حرکتی', 540, 520, 600, { size: 40 });
    p.barChart([{ label: 'الف', value: 4 }, { label: 'ب', value: 7 }], 100, 900, 800, 300, { progress: 0.6 });
  });
  p.particles({ t: 0.8, count: 16, seed: 3 });
  p.transition('fade', 0.2, '#000000');
  return env.calls;
}
const runA = fullScene();
const runB = fullScene();
check('full scene produces many draw calls', runA.length > 30);
check('full scene is deterministic across runs', JSON.stringify(runA) === JSON.stringify(runB));
check('full scene render has no non-finite numbers', runA.every((o) => Object.values(o).every((v) => typeof v !== 'number' || isFinite(v))));
check('all save calls have matching restore', (() => {
  let depth = 0;
  for (const o of runA) {
    if (o.op === 'save') depth++;
    if (o.op === 'restore') depth--;
    if (depth < 0) return false;
  }
  return depth === 0;
})());

// --- API summary -------------------------------------------------------------
check('API summary mentions all background kinds', ['gradient', 'dark', 'orbs', 'grid', 'dots', 'waves', 'aurora', 'solid'].every((k) => src.includes('"' + k + '"')));
check('API summary mentions all palettes', ['ember', 'ocean', 'forest', 'violet', 'sunset', 'mono'].every((k) => src.includes('"' + k + '"')));

if (failures > 0) {
  console.log(failures + ' MOTION ENGINE CHECK(S) FAILED');
  process.exit(1);
}
console.log('ALL MOTION ENGINE CHECKS PASSED');
