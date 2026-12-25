'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
const test = require('node:test');
const assert = require('node:assert');
const fs = require('fs');
const path = require('path');
const read = (f) => fs.readFileSync(path.join(__dirname, '..', f), 'utf8');

test('post-1.9.6: light token auto, no deep scan / retry / reload / polling', () => {
  const r = read('app/renderer.js');
  assert.ok(!r.includes('TOKEN_RETRY')); // no retry timers at all
  assert.ok(r.includes('function scheduleTokenRefresh'));
  assert.ok(r.includes("addEventListener('did-finish-load', () => scheduleTokenRefresh(slot))"));
  assert.ok(!/setInterval\([^)]*(scanTokenUsage|scheduleTokenRefresh)/.test(r));
  assert.ok(!r.includes('.reload(') || r.includes('manual reload only') ||
    !/scanTokenUsage[\s\S]{0,2000}\.reload\(/.test(r));
  assert.ok(r.includes('function tokenDiagText'));
  const tu = read('app/token-usage.js');
  assert.ok(tu.includes('__muselehaTokenDiag'));
  assert.ok(tu.includes('DIAG_SCRIPT'));
  for (const banned of ['_buildManifest', 'scanned < 480', 'addEndpoint']) {
    assert.ok(!tu.includes(banned), banned);
  }
});

test('post-1.9.6: two token badges weekly + additional, persisted', () => {
  const r = read('app/renderer.js');
  assert.ok(r.includes('token-badge weekly'));
  assert.ok(r.includes('token-badge additional'));
  assert.ok(r.includes('tokenAdditionalPercent'));
  assert.ok(r.includes('Tuần ')); // menu sub labels both meters
  const main = read('app/main.js');
  assert.ok(main.includes('tokenAdditionalPercent: -1'));
  assert.ok(main.includes('patch.tokenAdditionalPercent'));
  const css = read('app/styles.css');
  assert.ok(css.includes('.token-badge.weekly{right:-12px;bottom:-7px}'));
  assert.ok(css.includes('.token-badge.additional{right:-12px;top:-8px'));
});

test('post-1.9.6: compact left account bar, bold names, rounded logo', () => {
  const css = read('app/styles.css');
  assert.ok(css.includes('grid-template-columns:172px minmax(0,1fr)!important'));
  assert.ok(/\.acc-label\{font-size:13px;font-weight:700!important/.test(css));
  assert.ok(css.includes('border-radius:22%!important;border:1.5px solid var(--line)'));
  assert.ok(css.includes('.avatar{width:34px;height:34px'));
  // Collapsed rail still works at 64px.
  assert.ok(css.includes('grid-template-columns:64px minmax(0,1fr)!important'));
});

test('post-1.9.6: unified UI tokens matching Android, Inter, team kept', () => {
  const css = read('app/styles.css');
  for (const token of ['--radius-card:23px', '--radius-btn:14px',
      '--radius-pill:999px', '--bg:#F5F6FA', '--bg:#0F1117',
      '--accent:#0E7C86', '--accent-soft:#E1F2F3']) {
    assert.ok(css.includes(token), token);
  }
  // Settings / schedule / add / menu / team share the token layer.
  for (const sel of ['.group{', '.menu-row{', '.job{', '.modal{',
      '.btn{', '#team-drawer{', '.team-bubble{', '.segmented{']) {
    assert.ok(css.lastIndexOf(sel) > css.indexOf('Unified UI tokens'), sel);
  }
  assert.ok(css.includes('@font-face{font-family:"Inter"'));
  const r = read('app/renderer.js');
  assert.ok(r.includes("'default'")); // Android palette is the default
  const html = read('app/index.html');
  assert.ok(html.includes('id="team-drawer"')); // Team frame retained
  assert.ok(html.includes('id="btn-team-drawer"'));
  assert.ok(r.includes('panelTeam') || r.includes('renderTeamDrawer'));
});

test('post-1.9.6: compact one-page menu rows', () => {
  const css = read('app/styles.css');
  assert.ok(css.includes('.menu-row.menu-compact'));
  assert.ok(css.includes('.sub-inline'));
  const r = read('app/renderer.js');
  assert.ok(r.includes('menu-row menu-compact'));
});

test('desktop version 1.9.7', () => {
  assert.strictEqual(JSON.parse(read('package.json')).version, '1.9.7');
  assert.strictEqual(JSON.parse(read('app/package.json')).version, '1.9.7');
});
