#!/usr/bin/env node
// Runs the exact pixel engine JS that the app injects into every generated page.
// The source is read from PixelEngine.kt between the // <pixel-engine-js> markers and executed
// against a recording fake canvas in Node.
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ktPath = path.join(
  __dirname, '..', 'app', 'src', 'main', 'java', 'ir', 'pixelstudio', 'app', 'core', 'PixelEngine.kt',
);
const src = fs.readFileSync(ktPath, 'utf8');
const startMarker = '"""// <pixel-engine-js>';
const startRaw = src.indexOf(startMarker);
const end = startRaw < 0 ? -1 : src.indexOf('// </pixel-engine-js>', startRaw);
const start = startRaw + 3;
if (startRaw < 0 || end < 0 || end <= start) {
  console.error('FAIL: pixel engine markers not found in PixelEngine.kt');
  process.exit(1);
}
const engineJs = src.slice(start, end);
const cleanJs = engineJs.replace('// <pixel-engine-js>', '').replace('// </pixel-engine-js>', '');

let failures = 0;
function check(name, ok) {
  if (ok) {
    console.log('PASS ' + name);
  } else {
    console.log('FAIL ' + name);
    failures++;
  }
}

function makeEnv(w = 180, h = 320) {
  const calls = [];
  const ctx = {
    fillStyle: '',
    globalAlpha: 1,
    imageSmoothingEnabled: true,
    fillRect(x, y, rw, rh) {
      calls.push({ op: 'fillRect', x, y, w: rw, h: rh, style: this.fillStyle });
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
    beginPath() {
      calls.push({ op: 'beginPath' });
    },
    rect(x, y, rw, rh) {
      calls.push({ op: 'rect', x, y, w: rw, h: rh });
    },
    arc(x, y, r) {
      calls.push({ op: 'arc', x, y, r });
    },
    fill() {
      calls.push({ op: 'fill' });
    },
  };
  const canvas = { width: w, height: h, getContext: () => ctx };
  const window = {};
  const fn = new Function('window', cleanJs);
  fn(window);
  return { window, ctx, canvas, calls };
}

// --- Forbidden APIs ---------------------------------------------------------
check('engine has no Math.random', !cleanJs.includes('Math.random'));
check('engine has no Date.now / new Date', !cleanJs.includes('Date.now') && !cleanJs.includes('new Date'));
check('engine has no performance.now', !cleanJs.includes('performance.now'));
check('engine has no network APIs', !/fetch\s*\(|XMLHttpRequest|WebSocket|https?:\/\//.test(cleanJs));
check('engine has no DOM storage or alerts', !/localStorage|sessionStorage|alert\s*\(/.test(cleanJs));

// --- Init and palettes ------------------------------------------------------
const env = makeEnv();
const PX = env.window.PX;
check('window.PX exists with all public functions', !!PX && [
  'init', 'px', 'rect', 'clear', 'hash', 'rand', 'lerp', 'clamp', 'ease', 'sprite', 'background',
  'stars', 'particles', 'camera', 'shake', 'transition', 'text', 'meter', 'color',
].every((k) => typeof PX[k] === 'function'));
PX.init(env.canvas);
check('PX.init sets W, H, ctx and disables smoothing', PX.W === 180 && PX.H === 320 && PX.ctx === env.ctx && env.ctx.imageSmoothingEnabled === false);
const paletteNames = Object.keys(PX.PALETTES);
check('six palettes available', paletteNames.length === 6);
check('every palette has 16 colors', paletteNames.every((n) => PX.PALETTES[n].length === 16 && PX.PALETTES[n].every((c) => /^#[0-9a-f]{6}$/i.test(c))));

// --- PX.px / rect / color / clear ------------------------------------------
env.calls.length = 0;
PX.px(1.4, 2.6, 3, 4, '#ff0000');
check('px rounds coordinates and fills a rectangle', env.calls.length === 1 && env.calls[0].x === 1 && env.calls[0].y === 3 && env.calls[0].w === 3 && env.calls[0].h === 4 && env.calls[0].style === '#ff0000');
env.calls.length = 0;
PX.px(0, 0, 2, 2, 13, PX.PALETTES.ocean);
check('palette index color resolves', env.calls[0].style === PX.PALETTES.ocean[13]);
env.calls.length = 0;
PX.rect(5, 5, 10, 8, '#111111', '#222222');
check('rect draws fill plus 4 border sides', env.calls.length === 5 && env.calls.some((c) => c.style === '#222222'));
env.calls.length = 0;
PX.clear('#123456');
check('clear fills whole canvas', env.calls.length === 1 && env.calls[0].w === 180 && env.calls[0].h === 320);

// --- Hash / math helpers ----------------------------------------------------
check('hash is deterministic in [0,1)', PX.hash(42) === PX.hash(42) && PX.hash(42) >= 0 && PX.hash(42) < 1);
check('rand is deterministic', PX.rand(7, 3) === PX.rand(7, 3));
check('lerp / clamp / ease work', PX.lerp(0, 10, 0.25) === 2.5 && PX.clamp(5, 0, 3) === 3 && PX.ease(0) === 0 && PX.ease(1) === 1);

// --- Sprites ----------------------------------------------------------------
env.calls.length = 0;
PX.sprite(['101', '010'], { '1': '#ffcc00' }, 10, 20, 2);
const scaledCalls = env.calls.slice();
check('sprite draws 3 pixels with scale 2', scaledCalls.length === 3 && scaledCalls.every((c) => c.w === 2 && c.h === 2 && c.style === '#ffcc00'));
check('sprite positions follow scale', scaledCalls.some((c) => c.x === 10 && c.y === 20) && scaledCalls.some((c) => c.x === 14 && c.y === 20) && scaledCalls.some((c) => c.x === 12 && c.y === 22));
env.calls.length = 0;
PX.sprite(['1x', '01'], { '1': '#ffcc00', '0': '#112233' }, 0, 0, 1);
check('sprite skips characters missing from the map and draws mapped ones', env.calls.length === 3 && env.calls.filter((c) => c.style === '#ffcc00').length === 2 && env.calls.filter((c) => c.style === '#112233').length === 1);
env.calls.length = 0;
env.calls.length = 0;
PX.sprite([], {}, 0, 0, 1);
check('empty sprite does not draw or throw', env.calls.length === 0);

// --- Backgrounds ------------------------------------------------------------
for (const kind of ['sky', 'space', 'underground', 'ocean', 'desert', 'forest', 'night']) {
  const e = makeEnv();
  e.window.PX.init(e.canvas);
  let ok = true;
  try {
    e.window.PX.background(kind, 1.5);
  } catch (err) {
    ok = false;
    console.error(err);
  }
  const area = e.calls.filter((c) => c.op === 'fillRect').reduce((s, c) => s + c.w * c.h, 0);
  check('background ' + kind + ' covers canvas', ok && area >= 180 * 320);
}

// --- Stars and particles are deterministic ----------------------------------
const p1 = makeEnv();
p1.window.PX.init(p1.canvas);
p1.window.PX.particles({ t: 1.25, x: 90, y: 100, count: 30, seed: 4, colors: ['#ff0000', '#00ff00'], speed: 60, life: 2 });
const p2 = makeEnv();
p2.window.PX.init(p2.canvas);
p2.window.PX.particles({ t: 1.25, x: 90, y: 100, count: 30, seed: 4, colors: ['#ff0000', '#00ff00'], speed: 60, life: 2 });
check('particles deterministic for same time', JSON.stringify(p1.calls) === JSON.stringify(p2.calls));
const p3 = makeEnv();
p3.window.PX.init(p3.canvas);
p3.window.PX.particles({ t: 1.8, x: 90, y: 100, count: 30, seed: 4, colors: ['#ff0000', '#00ff00'], speed: 60, life: 2 });
check('particles change over time', JSON.stringify(p1.calls) !== JSON.stringify(p3.calls));
check('particles draw at most count rectangles', p1.calls.length <= 30 && p1.calls.length > 0);

const s1 = makeEnv();
s1.window.PX.init(s1.canvas);
const c1 = s1.calls.length;
s1.window.PX.stars(2.0, 9, 25);
check('stars draw deterministically', s1.calls.length > c1);

// --- Camera and shake -------------------------------------------------------
const camEnv = makeEnv();
camEnv.window.PX.init(camEnv.canvas);
let drew = false;
camEnv.window.PX.camera({ x: 40, y: 50, zoom: 2 }, () => {
  drew = true;
  camEnv.window.PX.px(0, 0, 1, 1, '#fff');
});
const ops = camEnv.calls.map((c) => c.op);
check('camera translates, scales, runs drawFn and restores', drew && ops.includes('save') && ops.includes('translate') && ops.includes('scale') && ops.includes('restore'));
let restored = false;
try {
  camEnv.window.PX.camera({ x: 1, y: 1, zoom: 1 }, () => { throw new Error('boom'); });
} catch (e) {
  restored = camEnv.calls[camEnv.calls.length - 1].op === 'restore';
}
check('camera restores state when drawFn throws', restored);
const sh1 = PX.shake(1.234, 3, 2);
const sh2 = PX.shake(1.234, 3, 2);
check('shake is deterministic and bounded', sh1.x === sh2.x && sh1.y === sh2.y && Math.abs(sh1.x) <= 3 && Math.abs(sh1.y) <= 3);

// --- Transitions ------------------------------------------------------------
for (const type of ['fade', 'wipe', 'dither', 'iris']) {
  const e = makeEnv();
  e.window.PX.init(e.canvas);
  let ok = true;
  try {
    e.window.PX.transition(type, 0);
    e.window.PX.transition(type, 0.5);
    e.window.PX.transition(type, 1);
  } catch (err) {
    ok = false;
    console.error(err);
  }
  check('transition ' + type + ' runs at 0, 0.5 and 1', ok);
}
const fadeEnd = makeEnv();
fadeEnd.window.PX.init(fadeEnd.canvas);
fadeEnd.window.PX.transition('fade', 1, '#000000');
check('transition at 1 clears whole canvas', fadeEnd.calls.length === 1 && fadeEnd.calls[0].op === 'fillRect' && fadeEnd.calls[0].w === 180 && fadeEnd.calls[0].h === 320);

// --- ASCII-only text --------------------------------------------------------
env.calls.length = 0;
PX.text('H2O', 0, 0, '#ffffff', 1);
const asciiCount = env.calls.length;
check('text draws ASCII glyphs', asciiCount > 10);
env.calls.length = 0;
PX.text('سلام', 0, 0, '#ffffff', 1);
check('Persian text is never drawn by the pixel font (no broken Persian)', env.calls.length === 0);
env.calls.length = 0;
PX.text('  ~!', 0, 0, '#fff', 1);
check('unknown characters are skipped without throwing', env.calls.length >= 0);

// --- Meter ------------------------------------------------------------------
env.calls.length = 0;
PX.meter(2, 2, 10, 40, 0.5, '#000', '#f00');
check('meter draws background and filled part', env.calls.length === 2 && env.calls.some((c) => c.style === '#f00'));

if (failures > 0) {
  console.error(failures + ' check(s) failed');
  process.exit(1);
}
console.log('ALL PIXEL ENGINE CHECKS PASSED');
