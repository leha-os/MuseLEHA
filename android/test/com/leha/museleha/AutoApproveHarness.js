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
  querySelectorAll(sel) {
    const out = [];
    const walk = el => { for (const c of el.children) { if (matches(c, sel)) out.push(c); walk(c); } };
    walk(this); return out;
  }
}
function matches(el, sel) {
  if (sel.includes('button')) {
    return el.tagName === 'BUTTON' || el.attrs.role === 'button'
      || (el.tagName === 'INPUT' && (el.attrs.type === 'button' || el.attrs.type === 'submit'));
  }
  if (sel === 'a[href]') return el.tagName === 'A' && !!el.href;
  return false;
}

function runScenario(build, advanceMs) {
  const root = new El('HTML');
  const body = root.append(new El('BODY'));
  const logs = { approve: [], payment: [], download: [] };
  global.window = {};
  global.document = {
    documentElement: root, body,
    querySelectorAll: sel => root.querySelectorAll(sel),
    contains: el => { let e = el; while (e) { if (e === root) return !el.removed; e = e.parentElement; } return false; },
  };
  global.MuseLEHA = {
    approveLog: t => logs.approve.push(t),
    paymentPrompt: t => logs.payment.push(t),
    download: (u, n) => logs.download.push(u),
  };
  global.MutationObserver = class { observe() {} };
  const timers = [];
  const realSetTimeout = setTimeout;
  global.setTimeout = (fn, ms) => { timers.push(fn); return timers.length; };
  const intervals = [];
  global.setInterval = fn => { intervals.push(fn); return intervals.length; };
  const api = build(body);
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
  return { logs, api, body };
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
// 5. Click does not dismiss -> retry (max 3), box restored visible.
{
  let ref;
  runScenario(body => {
    ref = dialog(body, 'Muse muốn gửi file?', [['Đồng ý tiếp tục']]);
    ref.btns[0].onClick = () => {}; // stays open
    return ref;
  }, 800);
  eq('retry-clicks', true, ref.btns[0].clicks >= 2 && ref.btns[0].clicks <= 3);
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
console.log('AutoApproveHarness: ' + passed + '/' + passed + ' PASS');
process.exit(0);
