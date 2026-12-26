'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
const test = require('node:test');
const assert = require('node:assert');
const fs = require('fs');
const path = require('path');
const read = (f) => fs.readFileSync(path.join(__dirname, '..', f), 'utf8');

test('1.9.6: token fetch diagnostics + bounded retry, no reload loop', () => {
  const r = read('app/renderer.js');
  assert.ok(r.includes('const TOKEN_RETRY_MS = [20000, 60000, 180000]'));
  assert.ok(r.includes('function tokenDiagText'));
  assert.ok(r.includes('tokenDiags.set'));
  assert.ok(!/setInterval\([^)]*scanTokenUsage/.test(r));
  const tu = read('app/token-usage.js');
  assert.ok(tu.includes('__muselehaTokenDiag'));
  assert.ok(tu.includes('DIAG_SCRIPT'));
});

test('1.9.6: compact one-page menu rows', () => {
  const css = read('app/styles.css');
  assert.ok(css.includes('.menu-row.menu-compact'));
  assert.ok(css.includes('.sub-inline'));
  const r = read('app/renderer.js');
  assert.ok(r.includes('menu-row menu-compact'));
});

test('1.9.6: desktop version bumped consistently', () => {
  assert.strictEqual(JSON.parse(read('package.json')).version, '1.9.10');
  assert.strictEqual(JSON.parse(read('app/package.json')).version, '1.9.10');
});
