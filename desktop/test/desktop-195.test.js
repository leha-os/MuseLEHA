'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
const test = require('node:test');
const assert = require('node:assert');
const fs = require('fs');
const path = require('path');
const read = (f) => fs.readFileSync(path.join(__dirname, '..', f), 'utf8');

test('1.9.5: token % auto-reads throttled, no polling/reload', () => {
  const r = read('app/renderer.js');
  assert.ok(r.includes('function scheduleTokenRefresh'));
  assert.ok(r.includes("addEventListener('did-finish-load', () => scheduleTokenRefresh(slot))"));
  assert.ok((r.match(/scheduleTokenRefresh\(/g) || []).length >= 5); // open/switch/load/boot
  assert.ok(r.includes('TOKEN_FAIL_GAP_MS'));
  assert.ok(!/setInterval\([^)]*scanTokenUsage/.test(r));
  assert.ok(!r.includes('manual refresh only'));
});

test('1.9.5: no Back/Add buttons in main chrome; menu+right-click add', () => {
  const html = read('app/index.html');
  const r = read('app/renderer.js');
  assert.ok(!html.includes('id="tb-back"'));
  assert.ok(!html.includes('id="btn-add"'));
  assert.ok(!r.includes("$('#tb-back')"));
  assert.ok(!r.includes("$('#btn-add')"));
  // Add account in menu (frequent first) and right-click menus.
  assert.ok(r.indexOf("'Thêm tài khoản'") < r.indexOf("'Đội Muse'") ||
    r.includes("menuRow('plus', 'Thêm tài khoản'"));
  assert.ok(r.includes("['Thêm tài khoản', () => createAccountFlow()"));
  assert.ok(r.includes("$('#sidebar').addEventListener('contextmenu'"));
  // Keyboard/mouse back still works.
  assert.ok(r.includes("e.altKey && e.key === 'ArrowLeft'"));
  assert.ok(r.includes('e.button === 3'));
  const main = read('app/main.js');
  assert.ok(main.includes("input.alt && input.key === 'ArrowLeft'"));
});

test('1.9.5: Inter bundled locally with Vietnamese subset, no CDN', () => {
  const css = read('app/styles.css');
  assert.ok(css.includes('@font-face{font-family:"Inter"'));
  assert.ok(css.includes('fonts/inter-vietnamese.woff2'));
  assert.ok(css.includes('U+1EA0-1EF9')); // Vietnamese diacritics range
  assert.ok(!/fonts\.googleapis|fonts\.gstatic|@import\s+url\(http/.test(css));
  for (const f of ['inter-latin.woff2', 'inter-latin-ext.woff2',
      'inter-vietnamese.woff2', 'LICENSE.txt']) {
    const p = path.join(__dirname, '..', 'app', 'fonts', f);
    assert.ok(fs.existsSync(p) && fs.statSync(p).size > 1000, f);
  }
  const magic = fs.readFileSync(
    path.join(__dirname, '..', 'app', 'fonts', 'inter-vietnamese.woff2'))
    .subarray(0, 4).toString('latin1');
  assert.strictEqual(magic, 'wOF2');
});

test('1.9.5: bold account name, one badge un-clipped, menu grouped', () => {
  const css = read('app/styles.css');
  const r = read('app/renderer.js');
  assert.ok(/\.acc-label\{font-weight:700/.test(css));
  assert.ok(css.includes('.avatar{overflow:visible!important'));
  // 1.9.7: two token pills (additional first, weekly second)
  assert.ok(r.includes('token-pill additional'));
  assert.ok(r.includes('token-pill weekly'));
  const menu = r.slice(r.indexOf('function panelMenu'), r.indexOf('function accountOptions'));
  assert.ok(menu.includes('Thường dùng'));
  assert.ok(menu.indexOf('Thêm tài khoản') < menu.indexOf('Sao lưu'));
  assert.ok(menu.indexOf('Đội Muse') < menu.indexOf('Cài đặt chung'));
  assert.ok(!menu.includes('>Kết nối<')); // no empty group
});

test('desktop version bumped consistently (current)', () => {
  assert.strictEqual(JSON.parse(read('package.json')).version, '1.9.16');
  assert.strictEqual(JSON.parse(read('app/package.json')).version, '1.9.16');
});
