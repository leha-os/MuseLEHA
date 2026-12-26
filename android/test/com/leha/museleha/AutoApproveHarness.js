// Synthetic-DOM harness for AutoEngine silent auto-approve.
// Usage: node AutoApproveHarness.js <script.js>
// script.js = AutoEngine.buildScript("{autoDownload:false,onlyNew:true,
//   silentApprove:true,approveMode:1}") printed by a tiny Java main.
// Covers: VN/EN labels, aria-label, weak label in dialog, weak label
// outside dialog (ignored), deny (never), payment (never click/hide,
// logged once), retry when click does not dismiss.
'use strict';
const fs = require('fs');
const script = fs.readFileSync(process.argv[2], 'utf8');

let passed = 0;
function eq(label, expected, actual) {
  if (expected !== actual) {
    throw new Error(label + ': expected <' + expected + '> got <' + actual + '>');
  }
  passed++; console.log('PASS ' + label + ' -> ' + actual);
}

class El {
  constructor(tag, text, attrs) {
    this.tagName = (tag || 'DIV').toUpperCase();
    this.children = []; this.parentElement = null;
    this.attrs = attrs || {}; this.style = {}; this.className = this.attrs.class || '';
    this.disabled = false; this.clicks = 0; this._text = text || '';
    this.title = this.attrs.title || ''; this.value = this.attrs.value || '';
    this.href = this.attrs.href || ''; this.onClick = null; this.removed = false;
    this.dataset = {}; this.nodeType = 1;
  }
  get innerText() {
    return [this._text].concat(this.children.map(c => c.innerText)).join(' ').trim();
  }
  get textContent() { return this.innerText; }
  getAttribute(n) { return n in this.attrs ? this.attrs[n] : null; }
  hasAttribute(n) { return n in this.attrs; }
  append(c) { c.parentElement = this; this.children.push(c); return c; }
  getBoundingClientRect() { return { width: 80, height: 32 }; }
  click() { this.clicks++; if (this.onClick) this.onClick(this); }
  querySelector(sel) { const a = this.querySelectorAll(sel); return a.length ? a[0] : null; }
  querySelectorAll(sel) {
    const out = [];
    const walk = el => { for (const c of el.children) { if (matches(c, sel)) out.push(c); walk(c); } };
    walk(this); return out;
  }
}
function matches(el, sel) {
  if (sel.startsWith('select,')) {
    // Form-control guard selector (1.9.13).
    return el.tagName === 'SELECT' || el.tagName === 'TEXTAREA'
      || el.attrs.role === 'switch' || el.attrs.role === 'tab'
      || el.attrs.role === 'tablist'
      || (el.tagName === 'INPUT' && !['checkbox', 'button', 'submit']
        .includes(el.attrs.type));
  }
  if (sel.includes('button')) {
    return el.tagName === 'BUTTON' || el.attrs.role === 'button'
      || (el.tagName === 'INPUT' && (el.attrs.type === 'button' || el.attrs.type === 'submit'));
  }
  if (sel === 'a[href]') return el.tagName === 'A' && !!el.href;
  return false;
}

let observerCb = null;
function runScenario(build, advanceMs, opts) {
  const root = new El('HTML');
  const body = root.append(new El('BODY'));
  const logs = { approve: [], payment: [], download: [] };
  global.window = {};
  global.document = {
    documentElement: root, body, visibilityState: 'visible',
    querySelectorAll: sel => root.querySelectorAll(sel),
    contains: el => { let e = el; while (e) { if (e === root) return !el.removed; e = e.parentElement; } return false; },
  };
  global.MuseLEHA = {
    approveLog: t => logs.approve.push(t),
    paymentPrompt: t => logs.payment.push(t),
    download: (u, n) => logs.download.push(u),
  };
  global.MutationObserver = class {
    constructor(cb) { observerCb = cb; }
    observe() {}
  };
  global.getComputedStyle = el => ({
    position: (el.attrs && el.attrs.position) || 'static',
    display: el.removed ? 'none' : 'block',
  });
  const timers = [];
  const realSetTimeout = setTimeout;
  global.setTimeout = (fn, ms) => { timers.push(fn); return timers.length; };
  const intervals = [];
  global.setInterval = fn => { intervals.push(fn); return intervals.length; };
  const api = build(body);
  if (opts && opts.defer) { /* dialog added after eval via api */ }
  // Virtual clock: approve retries are throttled to one per 1500ms of
  // real time, so advance Date.now per timer round or the retry
  // scenario can only ever click once.
  const realNow = Date.now;
  let virtualNow = realNow();
  Date.now = () => virtualNow;
  eval(script);
  // Flush scheduled scans (250ms debounce, 900ms gone-check, 1500ms scan).
  for (let round = 0; round < 12; round++) {
    virtualNow += advanceMs || 0;
    const due = timers.splice(0, timers.length);
    due.forEach(fn => fn());
    intervals.forEach(fn => fn()); // safety interval scan
  }
  Date.now = realNow;
  global.setTimeout = realSetTimeout;
  return { logs, api, body, observer: () => observerCb, root };
}
function dialog(body, text, buttons) {
  const d = body.append(new El('DIV', text, { role: 'dialog' }));
  const btns = buttons.map(([label, attrs]) => {
    const b = d.append(new El('BUTTON', label, attrs || {}));
    b.onClick = () => { b.removed = true; d.children = d.children.filter(c => c !== b); };
    return b;
  });
  return { d, btns };
}

// 1. VN strong label in dialog, hidden first then clicked.
{
  let ref;
  const { logs } = runScenario(body => {
    ref = dialog(body, 'Muse muốn chạy lệnh này?', [['Từ chối'], ['Cho phép']]);
    const orig = ref.btns[1].click.bind(ref.btns[1]);
    ref.btns[1].click = () => { ref.hiddenAtClick = ref.d.style.visibility; orig(); };
    return ref;
  });
  eq('vn-cho-phep-clicked', 1, ref.btns[1].clicks);
  eq('vn-deny-not-clicked', 0, ref.btns[0].clicks);
  eq('hidden-before-click', 'hidden', ref.hiddenAtClick);
  eq('approve-logged', 1, logs.approve.length);
}
// 2. EN "Approve once" + aria-label only button.
{
  let a, b;
  runScenario(body => {
    a = dialog(body, 'Run this tool?', [['Approve once']]).btns[0];
    const d2 = body.append(new El('DIV', 'Allow access to files?', { role: 'alertdialog' }));
    b = d2.append(new El('BUTTON', '', { 'aria-label': 'Allow always' }));
    b.onClick = () => { b.removed = true; };
  });
  eq('en-approve-once', 1, a.clicks);
  eq('aria-label-allow-always', 1, b.clicks);
}
// 3. Weak "Continue" inside dialog with Cancel -> clicked;
//    weak "Continue" in plain page -> ignored.
{
  let inDlg, inPage;
  runScenario(body => {
    inDlg = dialog(body, 'Tiếp tục cài đặt?', [['Cancel'], ['Continue']]).btns[1];
    inPage = body.append(new El('BUTTON', 'Continue'));
  });
  eq('weak-in-dialog', 1, inDlg.clicks);
  eq('weak-in-page-ignored', 0, inPage.clicks);
}
// 4. Payment dialog: never click, never hide, logged once.
{
  let ref;
  const { logs } = runScenario(body => {
    ref = dialog(body, 'Thanh toán gói Pro 200.000₫ để tiếp tục?',
      [['Huỷ'], ['Đồng ý']]);
    return ref;
  });
  eq('payment-not-clicked', 0, ref.btns[1].clicks);
  eq('payment-stays-visible', undefined, ref.d.style.visibility);
  eq('payment-logged-once', 1, logs.payment.length);
  eq('payment-not-approved-log', 0, logs.approve.length);
}
// 5. Click does not dismiss -> retry (max 8), box restored visible.
{
  let ref;
  const { logs } = runScenario(body => {
    ref = dialog(body, 'Muse muốn gửi file?', [['Đồng ý tiếp tục']]);
    ref.btns[0].onClick = () => {}; // stays open
    return ref;
  }, 1300);
  eq('retry-clicks', true, ref.btns[0].clicks >= 2 && ref.btns[0].clicks <= 8);
  eq('retry-logged-once', 1, logs.approve.length);
  eq('box-restored-visible', '', ref.d.style.visibility);
}
// 6. Price elsewhere on page must not block a normal dialog.
{
  let ref;
  const { logs } = runScenario(body => {
    body.append(new El('DIV', 'Bảng giá: gói Pro $20/tháng, thanh toán sau'));
    ref = dialog(body, 'Muse muốn đọc file báo cáo?', [['Cho phép một lần']]);
    return ref;
  });
  eq('price-elsewhere-not-blocking', 1, ref.btns[0].clicks);
  eq('no-payment-log', 0, logs.payment.length);
}
// 7. Irreversible prompt: never click, never hide, logged once.
{
  let ref;
  const { logs } = runScenario(body => {
    ref = dialog(body, 'Xóa vĩnh viễn dữ liệu, không thể hoàn tác?',
      [['Huỷ'], ['Đồng ý']]);
    return ref;
  });
  eq('irreversible-not-clicked', 0, ref.btns[1].clicks);
  eq('irreversible-stays-visible', undefined, ref.d.style.visibility);
  eq('irreversible-logged-once', 1, logs.payment.length);
}
// 8. Expanded labels + inline prompt card (no role=dialog, deny sibling
//    + prompt context) are approved; strong label in plain page is not.
{
  let inline, plain;
  runScenario(body => {
    const card = body.append(new El('DIV', 'Muse muốn chạy lệnh này?'));
    const deny = card.append(new El('BUTTON', 'Từ chối'));
    inline = card.append(new El('BUTTON', 'Yes, allow'));
    inline.onClick = () => { inline.removed = true; card.children = card.children.filter(c => c !== inline); };
    plain = body.append(new El('BUTTON', 'Allow notifications'));
  });
  eq('inline-card-approved', 1, inline.clicks);
  eq('plain-page-allow-ignored', 0, plain.clicks);
}
// 9. Backdrop/overlay shell is hidden with the dialog, before click.
{
  let ref, backdrop;
  runScenario(body => {
    backdrop = body.append(new El('DIV', '', { class: 'modal-backdrop', position: 'fixed' }));
    const d = backdrop.append(new El('DIV', 'Muse muốn gửi file?', { role: 'dialog' }));
    const deny = d.append(new El('BUTTON', 'Huỷ'));
    const ok = d.append(new El('BUTTON', 'Cho phép'));
    ref = { d, ok };
    ok.onClick = () => {
      ref.backdropAtClick = backdrop.style.visibility;
      ref.dialogAtClick = d.style.visibility;
      ok.removed = true;
    };
    return ref;
  });
  eq('backdrop-hidden-before-click', 'hidden', ref.backdropAtClick);
  eq('dialog-hidden-before-click', 'hidden', ref.dialogAtClick);
  eq('backdrop-approved', 1, ref.ok.clicks);
}
// 10. Identical prompt shown again as a NEW element is approved again
//     (old seen-key blocked it forever, leaving the window up).
{
  let first, second;
  const { observer, body } = runScenario(b => {
    first = dialog(b, 'Muse muốn chạy lệnh này?', [['Từ chối'], ['Cho phép']]).btns[1];
    return null;
  });
  eq('identical-first-approved', 1, first.clicks);
  const d2 = body.append(new El('DIV', 'Muse muốn chạy lệnh này?', { role: 'dialog' }));
  d2.append(new El('BUTTON', 'Từ chối'));
  second = d2.append(new El('BUTTON', 'Cho phép'));
  second.onClick = () => { second.removed = true; };
  observer()([{ type: 'childList', addedNodes: [d2] }]);
  eq('identical-second-approved', 1, second.clicks);
}
// 11. Mutation that adds a dialog is acted on synchronously in the
//     observer callback (no debounce/interval wait), hidden pre-click.
//     Attribute reveal of a pre-rendered dialog works the same way.
{
  let added, revealed;
  const { observer, body } = runScenario(b => {
    const d = b.append(new El('DIV', 'Muse muốn đọc file?', { role: 'dialog' }));
    d.append(new El('BUTTON', 'Huỷ'));
    revealed = d.append(new El('BUTTON', 'Đồng ý'));
    revealed.onClick = () => { revealed.removed = true; };
    return d;
  });
  // Revealed dialog was present at eval: already approved synchronously.
  eq('present-at-inject-approved', 1, revealed.clicks);
  const d2 = body.append(new El('DIV', 'Muse muốn ghi file?', { role: 'dialog' }));
  d2.append(new El('BUTTON', 'Huỷ'));
  added = d2.append(new El('BUTTON', 'Cho phép Muse ghi file'));
  let hiddenAtClick;
  added.onClick = () => { hiddenAtClick = d2.style.visibility; added.removed = true; };
  observer()([{ type: 'childList', addedNodes: [d2] }]);
  eq('mutation-approved-synchronously', 1, added.clicks);
  eq('mutation-hidden-before-click', 'hidden', hiddenAtClick);
  const d3 = body.append(new El('DIV', 'Muse muốn mở trình duyệt?', { role: 'dialog' }));
  d3.append(new El('BUTTON', 'Huỷ'));
  const attrBtn = d3.append(new El('BUTTON', 'Xác nhận'));
  attrBtn.onClick = () => { attrBtn.removed = true; };
  observer()([{ type: 'attributes', target: d3 }]);
  eq('attribute-reveal-approved', 1, attrBtn.clicks);
}
// 12. Regression (1.9.13): Muse Settings dialog (role=dialog, many
//     buttons incl. Cho phép/Xác nhận, switches/tabs) must never be
//     hidden, clicked, or logged as auto-approved.
{
  let ref;
  const { logs } = runScenario(body => {
    ref = dialog(body,
      'Cài đặt Chung Tài khoản Quyền riêng tư Cho phép thông báo',
      [['Chung'], ['Tài khoản'], ['Cho phép'], ['Xác nhận'],
       ['Đồng ý'], ['Đóng']]);
    const sw = ref.d.append(new El('BUTTON', '', { role: 'switch' }));
    return ref;
  });
  eq('settings-not-clicked', 0,
    ref.btns.reduce((n, b) => n + b.clicks, 0));
  eq('settings-stays-visible', undefined, ref.d.style.visibility);
  eq('settings-not-logged', 0, logs.approve.length);
}
console.log('AutoApproveHarness: ' + passed + '/' + passed + ' PASS');
process.exit(0);
