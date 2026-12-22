#!/usr/bin/env node
// Runs the exact subtitle overlay script that the app injects into the page.
// The script is read from SubtitleOverlay.kt between the // <overlay-js> markers,
// then executed against a tiny fake DOM/window in Node (no jsdom needed).
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ktPath = path.join(
  __dirname, '..', 'app', 'src', 'main', 'java', 'ir', 'pixelstudio', 'app', 'core', 'Subtitles.kt',
);
const src = fs.readFileSync(ktPath, 'utf8');
// The raw string constant starts right after the Kotlin triple quotes.
const startMarker = '"""// <overlay-js>';
const startRaw = src.indexOf(startMarker);
const end = startRaw < 0 ? -1 : src.indexOf('// </overlay-js>', startRaw);
const start = startRaw + 3;
if (startRaw < 0 || end < 0 || end <= start) {
  console.error('FAIL: overlay markers not found in Subtitles.kt');
  process.exit(1);
}
const template = src.slice(start, end);
if (!template.includes('__CUES__')) {
  console.error('FAIL: __CUES__ placeholder missing in template');
  process.exit(1);
}

let failures = 0;
function check(name, ok) {
  if (ok) {
    console.log('PASS ' + name);
  } else {
    console.log('FAIL ' + name);
    failures++;
  }
}

function makeElement(tag) {
  const el = {
    tagName: String(tag).toUpperCase(),
    id: '',
    style: {},
    textContent: '',
    children: [],
    attrs: {},
    parentNode: null,
    setAttribute(k, v) {
      this.attrs[k] = v;
    },
    appendChild(child) {
      child.parentNode = this;
      this.children.push(child);
      return child;
    },
    removeChild(child) {
      const i = this.children.indexOf(child);
      if (i >= 0) this.children.splice(i, 1);
      child.parentNode = null;
      return child;
    },
  };
  return el;
}

function findById(node, id) {
  if (node.id === id) return node;
  for (const c of node.children) {
    const r = findById(c, id);
    if (r) return r;
  }
  return null;
}

function makeEnv() {
  const body = makeElement('body');
  const document = {
    body,
    createElement: makeElement,
    getElementById: (id) => findById(body, id),
  };
  const calls = [];
  const window = {
    __duration: 10,
    __seek: function (t) {
      calls.push(t);
      return t * 2;
    },
  };
  return { window, document, calls };
}

function buildJs(cues) {
  return template.replace('__CUES__', JSON.stringify(cues));
}

function runJs(env, js) {
  const fn = new Function('window', 'document', js);
  fn(env.window, env.document);
}

function countOverlays(body) {
  return body.children.filter((c) => c.id === 'ps-sub-overlay').length;
}

// --- Run 1: basic cues + sync with __seek ---
const cues = [
  { start: 0.5, end: 2.0, text: 'سلام دنیا' },
  { start: 2.0, end: 4.5, text: 'جمله دوم' },
];
const env = makeEnv();
runJs(env, buildJs(cues));

check('original __seek still works and return value is kept', env.window.__seek(1.0) === 2 && env.calls.length === 1);
check('original __seek received t', env.calls[0] === 1.0);

const overlay = env.document.getElementById('ps-sub-overlay');
check('overlay element created', !!overlay);
check('overlay appended once', countOverlays(env.document.body) === 1);
check('overlay dir=rtl attribute', overlay.attrs.dir === 'rtl');
check('overlay style rtl + plaintext', overlay.style.direction === 'rtl' && overlay.style.unicodeBidi === 'plaintext');
check('overlay is centered bottom bar', overlay.style.textAlign === 'center' && overlay.style.bottom === '4%');
check('overlay max two lines', overlay.style.webkitLineClamp === '2' && overlay.style.webkitBoxOrient === 'vertical');
check('overlay blocky/readable style', overlay.style.fontWeight === '900' && overlay.style.background === '#000000' && overlay.style.color === '#ffffff');
check('overlay ignores pointer events', overlay.style.pointerEvents === 'none');
check('overlay exposed for debugging', env.window.__pixelStudioSubtitles.cues.length === 2);

env.window.__seek(0.0);
check('before first cue: hidden', overlay.style.display === 'none' && overlay.textContent === '');
env.window.__seek(0.5);
check('at cue start: visible with first text', overlay.style.display === '-webkit-box' && overlay.textContent === 'سلام دنیا');
env.window.__seek(1.99);
check('inside first cue: first text', overlay.textContent === 'سلام دنیا');
env.window.__seek(2.0);
check('at second cue start: second text', overlay.textContent === 'جمله دوم');
env.window.__seek(4.49);
check('inside second cue: second text', overlay.textContent === 'جمله دوم');
env.window.__seek(4.5);
check('at cue end: hidden', overlay.style.display === 'none' && overlay.textContent === '');
env.window.__seek(9.9);
check('after all cues: hidden', overlay.style.display === 'none');
check('original __seek called once per call', env.calls.length === 8);

// Manual update helper also works.
env.window.__pixelStudioSubtitles.update(1.0);
check('manual update(t) shows cue', overlay.textContent === 'سلام دنیا' && overlay.style.display === '-webkit-box');

// --- Run 2: re-injection replaces overlay and does not double-call the original seek ---
const tricky = '</div> & "quote" \\ \'x\'';
const env2 = makeEnv();
runJs(env2, buildJs(cues));
runJs(env2, buildJs([{ start: 0, end: 1, text: tricky }]));
check('re-injection leaves exactly one overlay', countOverlays(env2.document.body) === 1);
check('re-injection keeps original __seek once', (() => {
  const before = env2.calls.length;
  env2.window.__seek(0.5);
  return env2.calls.length === before + 1;
})());
const overlay2 = env2.document.getElementById('ps-sub-overlay');
check('special characters rendered verbatim', overlay2.textContent === tricky);
check('re-injected overlay is visible inside its cue', overlay2.style.display === '-webkit-box');

// --- Run 3: empty cue list does not throw and hides overlay ---
const env3 = makeEnv();
runJs(env3, buildJs([]));
const overlay3 = env3.document.getElementById('ps-sub-overlay');
env3.window.__seek(1.0);
check('empty cues: no crash, overlay hidden', !!overlay3 && overlay3.style.display === 'none' && overlay3.textContent === '');

// --- Run 4: page without __seek does not crash on injection ---
const env4 = makeEnv();
delete env4.window.__seek;
let noCrash = true;
try {
  runJs(env4, buildJs([{ start: 0, end: 1, text: 'متن' }]));
  env4.window.__seek(0.5);
} catch (e) {
  noCrash = false;
  console.error(e);
}
check('missing original __seek: no crash', noCrash);

if (failures > 0) {
  console.error(failures + ' check(s) failed');
  process.exit(1);
}
console.log('ALL OVERLAY CHECKS PASSED');
