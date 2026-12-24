// Node harness for DownloadScript: fake DOM + bridge recorder.
// Usage: java printer > /tmp/dl-script.js && node DownloadScriptHarness.js /tmp/dl-script.js
// Covers: attachment tap, page link untouched, blob streaming, window.open,
// programmatic click, Drive link in chat, Drive preview button, card/button
// wrapping an anchor, data-href button, download button beside a Drive
// link, plain-text Drive URL, pointerup tap + click dedupe, scroll guard,
// form submit, bridge-missing fallthrough, multi-file name isolation.
const fs = require('fs');
const script = fs.readFileSync(process.argv[2], 'utf8');
let passed = 0;
function eq(label, expected, actual) {
  if (String(expected) !== String(actual)) {
    throw new Error(label + ': expected <' + expected + '> got <' + actual + '>');
  }
  passed++; console.log('PASS ' + label + ' -> ' + actual);
}

const calls = [];
const bridge = {
  manualDownload: (u, n) => calls.push(['manual', u, n]),
  blobStart: (id, n, m) => calls.push(['blobStart', n, m]),
  blobChunk: (id, b64) => calls.push(['blobChunk', Buffer.from(b64, 'base64').length]),
  blobEnd: () => calls.push(['blobEnd']),
  blobError: (id, m) => calls.push(['blobError', m]),
};
global.MuseLEHA = bridge;
const handlers = {};
global.window = global;
global.location = { hostname: 'muse.ai', href: 'https://muse.ai/chat' };
global.document = {
  title: '', querySelectorAll: () => [], body: { innerText: '' },
  addEventListener: (type, fn) => { handlers[type] = fn; },
};
class HTMLAnchorElement {}
HTMLAnchorElement.prototype.click = function () { calls.push(['origClick', this.href]); };
global.HTMLAnchorElement = HTMLAnchorElement;
global.window.open = (u) => { calls.push(['origOpen', u]); return {}; };
global.fetch = (url) => Promise.resolve({
  blob: () => Promise.resolve(new Blob(['hello-blob-file'],
    { type: String(url).startsWith('data:text/plain') ? 'text/plain' : 'application/pdf' })),
});
global.FileReader = class {
  readAsDataURL(blob) {
    blob.arrayBuffer().then(buf => {
      this.result = 'data:application/pdf;base64,' + Buffer.from(buf).toString('base64');
      this.onload && this.onload();
    });
  }
};

eval(script);

function el(tag, attrs, text, children) {
  const node = {
    tagName: tag, title: '', textContent: text || '',
    attrs: attrs || {}, parentElement: null, children: children || [],
    href: (attrs && attrs.href) || '',
    getAttribute(k) { return k in this.attrs ? this.attrs[k] : null; },
    closest(sel) {
      let n = this;
      while (n) {
        if (sel.includes('a[href]') && n.tagName === 'A' && n.href) return n;
        if (sel.includes('button') && (n.tagName === 'BUTTON'
            || (n.attrs && n.attrs.role === 'button'))) return n;
        n = n.parentElement;
      }
      return null;
    },
    querySelector(sel) {
      const all = this.querySelectorAll(sel);
      return all.length ? all[0] : null;
    },
    querySelectorAll(sel) {
      const out = [];
      const walk = (n) => {
        for (const c of n.children) {
          if (sel === 'a[href]' && c.tagName === 'A' && c.href) out.push(c);
          walk(c);
        }
      };
      walk(this);
      return out;
    },
  };
  node.children.forEach(c => { c.parentElement = node; });
  if (!node.textContent && node.children.length) {
    node.textContent = node.children.map(c => c.textContent).join(' ');
  }
  return node;
}
function anchor(href, attrs, text, children) {
  return el('A', Object.assign({ href }, attrs || {}), text, children);
}
function pathOf(node) {
  const out = [];
  let n = node;
  while (n) { out.push(n); n = n.parentElement; }
  return out;
}
function tap(node, type) {
  let prevented = false;
  handlers[type || 'click']({
    target: node,
    composedPath: () => pathOf(node),
    preventDefault: () => { prevented = true; },
    stopPropagation: () => {},
    stopImmediatePropagation: () => {},
  });
  return prevented;
}
const DRIVE = 'https://drive.google.com/file/d/AbC1234567890xyz/view?usp=drivesdk';

(async () => {
  // 1) xlsx attachment tap -> manual download with card filename
  calls.length = 0;
  eq('xlsx-prevented', true, tap(anchor(
    'https://muse.ai/files/1/2/abc/Bao-cao.xlsx', {}, 'Bao-cao.xlsx')));
  eq('xlsx-manual', 'manual,https://muse.ai/files/1/2/abc/Bao-cao.xlsx,Bao-cao.xlsx', calls[0].join(','));

  // 2) chat page link -> untouched
  calls.length = 0;
  eq('page-not-prevented', false, tap(anchor('https://muse.ai/chat/abc', {}, 'Chat')));
  eq('page-no-call', 0, calls.length);

  // 3) blob attachment -> streamed to bridge in chunks
  calls.length = 0;
  eq('blob-prevented', true, tap(anchor(
    'blob:https://muse.ai/uuid-1', { download: 'tai-lieu.pdf' }, 'tai-lieu.pdf')));
  await new Promise(r => setTimeout(r, 50));
  eq('blob-start', 'blobStart,tai-lieu.pdf,application/pdf', calls[0].join(','));
  eq('blob-bytes', 'blobChunk,15', calls[1].join(','));
  eq('blob-end', 'blobEnd', calls[2].join(','));

  // 4) window.open(file) -> download, no popup; window.open(page) -> popup
  calls.length = 0;
  eq('open-file-null', 'null', String(window.open('https://muse.ai/files/1/app.apk')));
  eq('open-file-manual', 'manual', calls[0][0]);
  window.open('https://muse.ai/chat/xyz');
  eq('open-page-orig', 'origOpen', calls[1][0]);
  calls.length = 0;
  eq('open-drive-null', 'null', String(window.open(DRIVE)));
  eq('open-drive-manual', 'manual,' + DRIVE + ',', calls[0].join(','));

  // 5) programmatic a.click() on data: URL -> streamed
  calls.length = 0;
  const a = new HTMLAnchorElement();
  a.href = 'data:text/plain;base64,aGVsbG8=';
  a.title = ''; a.textContent = 'note.txt';
  a.getAttribute = (k) => (k === 'download' ? 'note.txt' : null);
  a.parentElement = null;
  a.click();
  await new Promise(r => setTimeout(r, 50));
  eq('data-start', 'blobStart,note.txt,text/plain', calls[0].join(','));
  eq('data-end', 'blobEnd', calls[calls.length - 1][0]);

  // 6) Drive file link in chat -> background download, no preview
  calls.length = 0;
  eq('drive-prevented', true, tap(anchor(DRIVE, {}, 'MuseLEHA-1.9.1.apk')));
  eq('drive-manual', 'manual,' + DRIVE + ',MuseLEHA-1.9.1.apk', calls[0].join(','));

  // 7) Card: [role=button] wrapping the Drive anchor (Muse file card);
  //    tap lands on an inner span. Old handler missed this shape.
  calls.length = 0;
  const inner = el('SPAN', {}, 'MuseLEHA-card.apk');
  const cardAnchor = anchor(DRIVE, {}, '', [inner]);
  const card = el('DIV', { role: 'button' }, '', [cardAnchor]);
  eq('card-prevented', true, tap(inner));
  eq('card-manual', 'manual,' + DRIVE + ',MuseLEHA-card.apk', calls[0].join(','));

  // 8) Button wrapping an anchor; tap on the button itself.
  calls.length = 0;
  const btnAnchor = anchor(DRIVE, {}, 'MuseLEHA-wrap.apk');
  const wrapBtn = el('BUTTON', {}, '', [btnAnchor]);
  eq('wrap-btn-prevented', true, tap(wrapBtn));
  eq('wrap-btn-manual', 'manual', calls[0][0]);

  // 9) data-href button (no anchor at all).
  calls.length = 0;
  const dataBtn = el('BUTTON', { 'data-href': DRIVE }, 'MuseLEHA-data.apk');
  eq('data-href-prevented', true, tap(dataBtn));
  eq('data-href-manual', 'manual,' + DRIVE + ',MuseLEHA-data.apk', calls[0].join(','));

  // 10) Download button beside a Drive link in the same card.
  calls.length = 0;
  const dlBtn = el('BUTTON', { 'aria-label': 'Tải xuống' }, '');
  const sideCard = el('DIV', {}, 'MuseLEHA-side.apk',
    [anchor(DRIVE, {}, DRIVE), dlBtn]);
  eq('side-btn-prevented', true, tap(dlBtn));
  eq('side-btn-manual', 'manual,' + DRIVE + ',MuseLEHA-side.apk', calls[0].join(','));

  // 11) Plain-text Drive URL in a message (not linkified).
  calls.length = 0;
  const para = el('P', {}, 'Bản mới: MuseLEHA-plain.apk ' + DRIVE);
  eq('plain-text-prevented', true, tap(para));
  eq('plain-text-manual', 'manual,' + DRIVE + ',MuseLEHA-plain.apk', calls[0].join(','));

  // 12) Pointer tap acts once; following click is deduped. Scroll does not.
  calls.length = 0;
  const pAnchor = anchor('https://muse.ai/files/1/pointer.apk', {}, 'pointer.apk');
  handlers.pointerdown({ clientX: 10, clientY: 10 });
  eq('pointerup-prevented', true, (() => {
    let prevented = false;
    handlers.pointerup({
      target: pAnchor, composedPath: () => pathOf(pAnchor),
      clientX: 12, clientY: 11,
      preventDefault: () => { prevented = true; },
      stopPropagation: () => {}, stopImmediatePropagation: () => {},
    });
    return prevented;
  })());
  tap(pAnchor); // the click that follows the same tap
  eq('pointer-single-download', 1, calls.length);
  calls.length = 0;
  handlers.pointerdown({ clientX: 10, clientY: 10 });
  handlers.pointerup({
    target: pAnchor, composedPath: () => pathOf(pAnchor),
    clientX: 10, clientY: 120, // scroll movement
    preventDefault: () => {}, stopPropagation: () => {},
    stopImmediatePropagation: () => {},
  });
  eq('scroll-no-download', 0, calls.length);

  // 13) Multi-file message: tapped file keeps its own name.
  calls.length = 0;
  const second = anchor(
    'https://drive.google.com/file/d/XyZ9876543210abc/view', {}, 'second.apk');
  const msg = el('DIV', {}, 'first.apk second.apk',
    [anchor(DRIVE, {}, 'first.apk'), second]);
  tap(second);
  eq('multi-file-name', 'second.apk', calls[0][2]);

  // 14) Bridge missing: tap falls through (not prevented) so native
  //     navigation / DownloadListener can still handle it.
  calls.length = 0;
  global.MuseLEHA = undefined;
  eq('no-bridge-fallthrough', false, tap(anchor(
    'https://muse.ai/files/1/other.apk', {}, 'other.apk')));
  eq('no-bridge-no-call', 0, calls.length);
  global.MuseLEHA = bridge;

  // 15) Drive preview download button -> native download of current file.
  global.location = { hostname: 'drive.google.com', href: 'https://drive.google.com/file/d/AbC1234567890xyz/view' };
  global.document.title = 'MuseLEHA-1.9.1.apk - Google Drive';
  calls.length = 0;
  const btn = el('BUTTON', { 'aria-label': 'Tải xuống' }, 'Tải xuống');
  eq('drive-btn-prevented', true, tap(btn));
  eq('drive-btn-manual', 'manual,https://drive.google.com/file/d/AbC1234567890xyz/view,MuseLEHA-1.9.1.apk', calls[0].join(','));

  // 16) Drive folder browsing: file row link is NOT hijacked.
  global.location = { hostname: 'drive.google.com', href: 'https://drive.google.com/drive/folders/Folder1234567890' };
  calls.length = 0;
  eq('drive-folder-not-prevented', false,
    tap(anchor(DRIVE, {}, 'MuseLEHA-1.9.1.apk')));
  eq('drive-folder-no-call', 0, calls.length);

  // 17) Download form submit (Drive confirm form) -> native download.
  global.location = { hostname: 'drive.google.com', href: 'https://drive.google.com/uc?id=AbC1234567890xyz' };
  calls.length = 0;
  let formPrevented = false;
  handlers.submit({
    target: { action: 'https://drive.usercontent.google.com/download?id=AbC1234567890xyz&export=download&confirm=t&uuid=u1',
      getAttribute: () => null },
    preventDefault: () => { formPrevented = true; },
    stopPropagation: () => {},
  });
  eq('form-prevented', true, formPrevented);
  eq('form-manual', 'manual', calls[0][0]);

  console.log('DownloadScriptHarness: ' + passed + '/' + passed + ' PASS');
})().catch(e => { console.error(e); process.exit(1); });
