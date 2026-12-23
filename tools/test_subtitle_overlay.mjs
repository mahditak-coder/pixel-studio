#!/usr/bin/env node
// Runs the exact subtitle overlay script that the app injects into preview and export.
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
const startMarker = '"""// <overlay-js>';
const startRaw = src.indexOf(startMarker);
const end = startRaw < 0 ? -1 : src.indexOf('// </overlay-js>', startRaw);
const start = startRaw + 3;
if (startRaw < 0 || end < 0 || end <= start) {
  console.error('FAIL: overlay markers not found in Subtitles.kt');
  process.exit(1);
}
const template = src.slice(start, end);
for (const marker of ['__CUES__', '__OPTS__', '__FONT_CSS__']) {
  if (!template.includes(marker)) {
    console.error('FAIL: ' + marker + ' placeholder missing in template');
    process.exit(1);
  }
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
  let text = '';
  const el = {
    tagName: String(tag).toUpperCase(),
    id: '',
    className: '',
    style: {},
    get textContent() {
      return text;
    },
    set textContent(v) {
      text = String(v);
      if (text === '') this.children.length = 0;
    },
    children: [],
    attrs: {},
    parentNode: null,
    classList: {
      add(c) {
        const parts = el.className.split(/\s+/).filter(Boolean);
        if (!parts.includes(c)) parts.push(c);
        el.className = parts.join(' ');
      },
      remove(c) {
        el.className = el.className.split(/\s+/).filter((x) => x && x !== c).join(' ');
      },
      contains(c) {
        return el.className.split(/\s+/).includes(c);
      },
    },
    setAttribute(k, v) {
      this.attrs[k] = v;
    },
    appendChild(child) {
      if (child.parentNode) child.parentNode.removeChild(child);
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
  const head = makeElement('head');
  const document = {
    body,
    head,
    createElement: makeElement,
    createTextNode: (text) => ({ nodeType: 3, textContent: text, className: '', style: {}, children: [], parentNode: null, removeChild() {} }),
    getElementById: (id) => findById(body, id) || findById(head, id),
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

function buildJs(cues, opts = { style: 'bar', size: 'md', position: 'bottom', opacity: 0.55, highlight: true, bottom: '16%', top: '10%', side: '6%', highlightColor: '#ffe066', fade: 0.18 }, fontCss = '') {
  return template
    .replace('__CUES__', JSON.stringify(cues))
    .replace('__OPTS__', JSON.stringify(opts))
    .replace('__FONT_CSS__', JSON.stringify(fontCss));
}

function runJs(env, js) {
  const fn = new Function('window', 'document', js);
  fn(env.window, env.document);
}

function countOverlays(env) {
  const bodyCount = env.document.body.children.filter((c) => c.id === 'ps-sub-overlay').length;
  const headCount = env.document.head.children.filter((c) => c.id === 'ps-sub-overlay').length;
  return bodyCount + headCount;
}

function wordSpans(overlay) {
  const box = overlay.children[0];
  return box.children.filter((c) => c.tagName === 'SPAN');
}

function activeWord(overlay) {
  return wordSpans(overlay).find((sp) => sp.className.includes('ps-active'));
}

// --- Run 1: cues with word timings, sync with __seek, word highlight ---
const cues = [
  {
    start: 0.5,
    end: 2.0,
    text: 'سلام دنیا',
    words: [
      { s: 0.5, e: 1.0, w: 'سلام' },
      { s: 1.0, e: 1.8, w: 'دنیا' },
    ],
  },
  { start: 2.0, end: 4.5, text: 'جمله دوم', words: [] },
];
const env = makeEnv();
runJs(env, buildJs(cues, { style: 'bar', size: 'md', position: 'bottom', opacity: 0.55, highlight: true, bottom: '16%', top: '10%', side: '6%', highlightColor: '#ffe066', fade: 0.18 }, "@font-face{font-family:'Vazirmatn'}"));

check('original __seek still works and return value is kept', env.window.__seek(0.75) === 1.5 && env.calls.length === 1);
check('original __seek received t', env.calls[0] === 0.75);

const overlay = env.document.getElementById('ps-sub-overlay');
const styleEl = env.document.getElementById('ps-sub-style');
check('overlay element created and appended once', !!overlay && countOverlays(env) === 1);
check('overlay dir=rtl and lang=fa', overlay.attrs.dir === 'rtl' && overlay.attrs.lang === 'fa');
check('overlay has style, size and position classes', overlay.className === 'ps-style-bar ps-size-md ps-pos-bottom');
check('style element carries font CSS and base CSS', !!styleEl && styleEl.textContent.includes('Vazirmatn') && styleEl.textContent.includes('direction:rtl'));
check('style uses RTL center', styleEl.textContent.includes('direction:rtl') && styleEl.textContent.includes('text-align:center'));
check('style has NO letter-spacing (Persian joining intact)', !styleEl.textContent.includes('letter-spacing') && !styleEl.textContent.includes('letterSpacing'));
check('style has NO line clamp clipping', !styleEl.textContent.includes('webkitLineClamp') && styleEl.textContent.includes('overflow:visible'));
check('safe bottom area applied', styleEl.textContent.includes('bottom:16%'));
check('safe top area applied', styleEl.textContent.includes('top:10%'));
check('safe side margin applied', styleEl.textContent.includes('left:6%') && styleEl.textContent.includes('right:6%'));
check('background opacity applied', styleEl.textContent.includes('rgba(0,0,0,0.55)'));
check('Vazirmatn font family is used', styleEl.textContent.includes('"Vazirmatn"'));
check('style has fade-independent opacity state', overlay.style.opacity !== undefined);
check('overlay ignores pointer events', styleEl.textContent.includes('pointer-events:none'));
check('overlay exposed for debugging', env.window.__pixelStudioSubtitles.cues.length === 2);
check('current cue text kept in JSON', env.window.__pixelStudioSubtitles.cues[0].text === 'سلام دنیا');
check('cue words kept in JSON', env.window.__pixelStudioSubtitles.cues[0].words.length === 2);

env.window.__seek(0.0);
check('before first cue: hidden', overlay.style.display === 'none' && overlay.children[0].textContent === '');
env.window.__seek(0.5);
check('at cue start: visible', overlay.style.display === 'block');
check('fade-in starts at zero opacity', overlay.style.opacity === '0');
env.window.__seek(0.59);
check('opacity rises during fade-in', Math.abs(parseFloat(overlay.style.opacity) - 0.5) < 0.01);
env.window.__seek(0.5);
check('word spans built without splitting words', wordSpans(overlay).length === 2 && wordSpans(overlay)[0].textContent === 'سلام' && wordSpans(overlay)[1].textContent === 'دنیا');
check('space text node between words', overlay.children[0].children.some((c) => c.nodeType === 3 && c.textContent === ' '));
check('first word highlighted at 0.5', activeWord(overlay) && activeWord(overlay).textContent === 'سلام');
env.window.__seek(0.99);
check('first word still highlighted at 0.99', activeWord(overlay) && activeWord(overlay).textContent === 'سلام');
env.window.__seek(1.0);
check('second word highlighted at 1.0', activeWord(overlay) && activeWord(overlay).textContent === 'دنیا');
check('only one active word at a time', wordSpans(overlay).filter((s) => s.className.includes('ps-active')).length === 1);
env.window.__seek(1.85);
check('gap between last word and cue end keeps last word highlighted', activeWord(overlay) && activeWord(overlay).textContent === 'دنیا');
env.window.__seek(2.0);
check('at second cue start: text changes and no word timings shows single span', overlay.children[0].children.filter((c) => c.tagName === 'SPAN').length === 1);
env.window.__seek(4.32);
check('opacity stays near one before fade-out', parseFloat(overlay.style.opacity) > 0.95);
env.window.__seek(4.41);
check('fade-out reaches half opacity', Math.abs(parseFloat(overlay.style.opacity) - 0.5) < 0.01);
env.window.__seek(4.5);
check('at cue end: hidden', overlay.style.display === 'none');
env.window.__seek(9.9);
check('after all cues: hidden', overlay.style.display === 'none');
check('original __seek called once per call', env.calls.length === 13);

// --- Run 2: re-injection replaces overlay and style, hooks __seek once ---
const tricky = '</div> & "quote" \\ \'x\'';
const env2 = makeEnv();
runJs(env2, buildJs(cues));
runJs(env2, buildJs([{ start: 0, end: 1, text: tricky, words: [] }]));
check('re-injection leaves exactly one overlay', countOverlays(env2) === 1);
check('re-injection leaves exactly one style element', env2.document.head.children.filter((c) => c.id === 'ps-sub-style').length === 1);
check('re-injection keeps original __seek once', (() => {
  const before = env2.calls.length;
  env2.window.__seek(0.5);
  return env2.calls.length === before + 1;
})());
const overlay2 = env2.document.getElementById('ps-sub-overlay');
check('special characters rendered verbatim', overlay2.children[0].children[0].textContent === tricky);

// --- Run 3: long cue gets smaller font class, short cue does not ---
const env3 = makeEnv();
const longText = 'این یک جمله خیلی طولانی فارسی است که باید در چند خط جا شود و هیچ خطی نباید بریده شود چون کاربر باید بتواند کل متن را بخواند و چیزی از آن کم نشود.';
runJs(env3, buildJs([{ start: 0, end: 3, text: longText, words: [] }]));
const overlay3 = env3.document.getElementById('ps-sub-overlay');
env3.window.__seek(1);
check('long cue gets ps-long class', overlay3.className.includes('ps-long'));
check('long cue text preserved', overlay3.children[0].children[0].textContent === longText);
runJs(env3, buildJs([{ start: 0, end: 3, text: 'کوتاه', words: [] }]));
env3.window.__seek(1);
check('short cue drops ps-long class', !env3.document.getElementById('ps-sub-overlay').className.includes('ps-long'));

// --- Run 4: empty cue list does not throw and hides overlay ---
const env4 = makeEnv();
runJs(env4, buildJs([]));
const overlay4 = env4.document.getElementById('ps-sub-overlay');
env4.window.__seek(1.0);
check('empty cues: no crash, overlay hidden', !!overlay4 && overlay4.style.display === 'none' && overlay4.children[0].textContent === '');

// --- Run 5: page without __seek does not crash ---
const env5 = makeEnv();
delete env5.window.__seek;
let noCrash = true;
try {
  runJs(env5, buildJs([{ start: 0, end: 1, text: 'متن', words: [] }]));
  env5.window.__seek(0.5);
} catch (e) {
  noCrash = false;
  console.error(e);
}
check('missing original __seek: no crash', noCrash);

// --- Run 6: style, size and position names map to CSS classes ---
for (const style of ['bar', 'bold', 'minimal', 'accent']) {
  const e = makeEnv();
  runJs(e, buildJs([{ start: 0, end: 1, text: 'متن', words: [] }], { style, size: 'lg', position: 'top', opacity: 0.55, highlight: true, bottom: '10%', top: '10%', side: '6%', highlightColor: '#ffffff', fade: 0.18 }));
  check('style ' + style + ' applies classes', e.document.getElementById('ps-sub-overlay').className === 'ps-style-' + style + ' ps-size-lg ps-pos-top');
}

// --- Run 7: highlight flag off disables active word ---
const env7 = makeEnv();
runJs(env7, buildJs(cues, { style: 'bar', size: 'md', position: 'bottom', opacity: 0.55, highlight: false, bottom: '16%', top: '10%', side: '6%', highlightColor: '#ffe066', fade: 0.18 }));
env7.window.__seek(0.6);
check('highlight disabled: no active word', activeWord(env7.document.getElementById('ps-sub-overlay')) === undefined);

// --- Run 8: key phrase highlight only uses a valid word timing ---
const env8 = makeEnv();
runJs(env8, buildJs([
  {
    start: 0,
    end: 3,
    text: 'یک دو سه',
    hl: 'دو',
    words: [
      { s: 0, e: 1, w: 'یک' },
      { s: 1, e: 2, w: 'دو' },
      { s: 2, e: 3, w: 'سه' },
    ],
  },
]));
env8.window.__seek(0.5);
check('key phrase highlight ignores the other word', activeWord(env8.document.getElementById('ps-sub-overlay')) === undefined);
env8.window.__seek(1.5);
check('key phrase highlight activates the matching word', activeWord(env8.document.getElementById('ps-sub-overlay'))?.textContent === 'دو');

if (failures > 0) {
  console.error(failures + ' check(s) failed');
  process.exit(1);
}
console.log('ALL OVERLAY CHECKS PASSED');
