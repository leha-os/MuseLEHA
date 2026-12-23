// Node harness for DownloadScript (1.7.3): fake DOM + bridge recorder.
// Usage: java printer > /tmp/dl-script.js && node DownloadScriptHarness.js /tmp/dl-script.js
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
global.MuseLEHA = {
  manualDownload: (u, n) => calls.push(['manual', u, n]),
  blobStart: (id, n, m) => calls.push(['blobStart', n, m]),
  blobChunk: (id, b64) => calls.push(['blobChunk', Buffer.from(b64, 'base64').length]),
  blobEnd: () => calls.push(['blobEnd']),
  blobError: (id, m) => calls.push(['blobError', m]),
};
let clickHandler = null;
global.window = global;
global.location = { hostname: 'muse.ai', href: 'https://muse.ai/chat' };
global.document = { title: '', querySelectorAll: () => [], body: { innerText: '' }, addEventListener: (type, fn) => { if (type === 'click') clickHandler = fn; } };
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

function anchor(href, attrs, text) {
  return {
    href, tagName: 'A', title: '', textContent: text || '', closest: function(){ return this; },
    getAttribute: (k) => (attrs && k in attrs ? attrs[k] : null),
    parentElement: null,
  };
}
function tap(a) {
  let prevented = false;
  clickHandler({
    target: { closest: () => a },
    preventDefault: () => { prevented = true; },
    stopPropagation: () => {},
  });
  return prevented;
}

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
  eq('drive-prevented', true, tap(anchor(
    'https://drive.google.com/file/d/AbC1234567890xyz/view?usp=drivesdk', {}, 'MuseLEHA-1.8.14.apk')));
  eq('drive-manual', 'manual,https://drive.google.com/file/d/AbC1234567890xyz/view?usp=drivesdk,MuseLEHA-1.8.14.apk', calls[0].join(','));

  // 7) Drive preview download button -> native download of current file
  global.location = { hostname: 'drive.google.com', href: 'https://drive.google.com/file/d/AbC1234567890xyz/view' };
  global.document.title = 'MuseLEHA-1.8.14.apk - Google Drive';
  calls.length = 0;
  const btn = { tagName: 'BUTTON', title: '', textContent: 'Tải xuống',
    getAttribute: (k) => (k === 'aria-label' ? 'Tải xuống' : null),
    closest: () => null, parentElement: null };
  eq('drive-btn-prevented', true, tap(btn));
  eq('drive-btn-manual', 'manual,https://drive.google.com/file/d/AbC1234567890xyz/view,MuseLEHA-1.8.14.apk', calls[0].join(','));

  console.log('DownloadScriptHarness: ' + passed + '/' + passed + ' PASS');
})().catch(e => { console.error(e); process.exit(1); });
