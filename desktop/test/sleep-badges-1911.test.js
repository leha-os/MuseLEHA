'use strict';
/** 1.9.11: badge rule + hibernation (Ngủ đông) two modes.
 *  Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
const test = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const path = require('node:path');
const AS = require('../app/account-state');
const wt = require('../app/workflow-templates');
const read = (p) => fs.readFileSync(path.join(__dirname, '..', p), 'utf8');
const readAndroid = (f) => fs.readFileSync(path.join(__dirname,
  '../../android/java/com/leha/museleha', f), 'utf8');

test('badges: both meters -> two, additional first', () => {
  const b = AS.badges({ tokenWeeklyPercent: 89,
    tokenAdditionalPercent: 76 });
  assert.deepStrictEqual(b.map((x) => x.label), ['76%', '89%']);
  assert.deepStrictEqual(b.map((x) => x.kind),
    ['additional', 'weekly']);
  const inf = AS.badges({ tokenWeeklyPercent: 0,
    tokenAdditionalPercent: -1, tokenAdditionalUnlimited: true });
  assert.deepStrictEqual(inf.map((x) => x.label), ['∞', '0%']);
});

test('badges: no additional -> single weekly, no -- placeholder', () => {
  for (const a of [
    { tokenWeeklyPercent: 100, tokenAdditionalPercent: -1 },
    { tokenPercent: 93 },
    { tokenWeeklyPercent: 93, tokenAdditionalPercent: -1,
      tokenAdditionalUnlimited: false },
  ]) {
    const b = AS.badges(a);
    assert.strictEqual(b.length, 1);
    assert.strictEqual(b[0].kind, 'weekly');
    assert.ok(!b[0].label.includes('--'));
  }
});

test('badges: additional-only single; unknown hidden', () => {
  assert.deepStrictEqual(
    AS.badges({ tokenWeeklyPercent: -1,
      tokenAdditionalPercent: 50 }).map((x) => x.label), ['50%']);
  assert.deepStrictEqual(AS.badges({ tokenWeeklyPercent: -1,
    tokenAdditionalPercent: -1 }), []);
  assert.strictEqual(AS.hasAdditional(
    { tokenAdditionalUnlimited: true }), true);
  assert.strictEqual(AS.hasAdditional(
    { tokenAdditionalPercent: -1 }), false);
});

test('sleep: legacy off migrates to hidden; modes normalize', () => {
  assert.strictEqual(AS.normalizeSleepMode(undefined, true), 2);
  assert.strictEqual(AS.normalizeSleepMode(undefined, false), 0);
  assert.strictEqual(AS.normalizeSleepMode(1, false), 1);
  assert.strictEqual(AS.normalizeSleepMode(2, false), 2);
  assert.strictEqual(AS.normalizeSleepMode(0, true), 0);
  assert.strictEqual(AS.normalizeSleepMode(9, false), 0);
  assert.strictEqual(AS.sleepLabel({ sleepMode: 1 }),
    'Ngủ đông hiện xám');
  assert.strictEqual(AS.sleepLabel({ off: true }), 'Ngủ đông ẩn');
});

test('sleep: gray visible on rail, hidden absent unless active', () => {
  assert.strictEqual(AS.visibleOnRail({ sleepMode: 1 }, false), true);
  assert.strictEqual(AS.visibleOnRail({ sleepMode: 2 }, false), false);
  assert.strictEqual(AS.visibleOnRail({ sleepMode: 2 }, true), true);
  assert.strictEqual(AS.visibleOnRail({ sleepMode: 0 }, false), true);
  assert.strictEqual(AS.isSleeping({ sleepMode: 1 }), true);
  assert.strictEqual(AS.isSleeping({ sleepMode: 2 }), true);
});

test('router excludes both hibernation modes', () => {
  const acc = (patch) => ({ slot: 1, name: 'A', created: true,
    off: false, tokenPercent: 90, tokenAdditionalPercent: -1,
    tokenAdditionalUnlimited: false, ...(patch || {}) });
  const r = wt.propose([
    acc({ slot: 1, name: 'Gray', sleepMode: 1, off: true }),
    acc({ slot: 2, name: 'Hidden', sleepMode: 2, off: true }),
    acc({ slot: 3, name: 'Awake' }),
  ]);
  assert.deepStrictEqual(r.proposals.map((p) => p.slot), [3, 3, 3]);
  assert.deepStrictEqual(r.excluded.map((e) => e.slot), [1, 2]);
  assert.ok(r.excluded.every((e) => e.reason.includes('Ngủ đông')));
  assert.ok(!r.proposals[0].reason.includes('--'),
    'no -- placeholder in router reason');
  assert.ok(!r.proposals[0].reason.includes('bổ sung'),
    'weekly-only reason has no supplementary part');
});

test('wiring: grayscale rail, wake flow, background gates', () => {
  const renderer = read('app/renderer.js');
  const main = read('app/main.js');
  const css = read('app/styles.css');
  assert.ok(css.includes('.acc-item.sleeping-gray{filter:grayscale(1)'));
  assert.ok(renderer.includes('sleeping-gray'));
  assert.ok(renderer.includes('wakeAccountFlow(a)'));
  assert.ok(renderer.includes("'Ngủ đông hiện xám'"));
  assert.ok(renderer.includes("'Ngủ đông ẩn'"));
  assert.ok(main.includes('accountState.sleepModeOf(a) !== 0'),
    'sleeping account never loads page in main');
  assert.ok(main.includes('account(job.slot).off'),
    'jobs paused while sleeping (off derived)');
  assert.ok(main.includes("a.off ? 'off' : a.settings.autoApprove"),
    'auto-approve off while sleeping');
  assert.ok(!renderer.includes("'Token bổ sung --'"),
    'no supplementary -- anywhere in renderer');
});

test('android wiring: sleepMode store, gray strip, wake dialog', () => {
  const store = readAndroid('Store.java');
  const acc = readAndroid('AccountActivity.java');
  const tok = readAndroid('TokenUsage.java');
  assert.ok(store.includes('a.setSleepMode(o.has("sleepMode")'));
  assert.ok(store.includes(': (a.off ? 2 : 0))'),
    'legacy off migrates to hidden');
  assert.ok(store.includes('o.put("sleepMode", a.sleepMode)'));
  assert.ok(acc.includes('a.hiddenSleep() && a.slot != slot()'));
  assert.ok(acc.includes('cm.setSaturation(0f)'),
    'whole strip item grayscale');
  assert.ok(acc.includes('wakeDialog(a)'));
  assert.ok(acc.includes('"Ngủ đông hiện xám"'));
  assert.ok(acc.includes('"Ngủ đông ẩn"'));
  assert.ok(tok.includes('public static boolean hasAdditional'));
  assert.ok(!tok.includes('return unlimited ? "\\u221e" : "--"'),
    'additionalLabel never returns --');
});
