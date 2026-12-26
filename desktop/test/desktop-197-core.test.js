// MuseLEHA 1.9.7 core tests: two-meter token, light read,
// auto-approve classification, external links, account Off,
// add-account fast path. SPDX-License-Identifier: Apache-2.0
const test = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const path = require('node:path');
const TokenUsage = require('../app/token-usage.js');
const approve = require('../app/approve-policy.js');
const identity = require('../app/identity.js');
const read = (rel) => fs.readFileSync(path.join(__dirname, '..', rel), 'utf8');

test('token: both meters split, additional unlimited', () => {
  const m = TokenUsage.parseMetersText(
    'Free plan 21% used Weekly limit resets Dec 18 ' +
    'Additional tokens 0% used (31B tokens left), Never expires');
  assert.strictEqual(m.weekly, 79);
  assert.strictEqual(m.additional, 100);
  assert.strictEqual(m.additionalUnlimited, true);
  assert.ok(/31B/.test(m.additionalLeft));
});
test('token: weekly only / additional only / unknown', () => {
  assert.deepStrictEqual(
    (({ weekly, additional }) => [weekly, additional])(
      TokenUsage.parseMetersText('Weekly limit 20% used')),
    [80, -1]);
  assert.deepStrictEqual(
    (({ weekly, additional }) => [weekly, additional])(
      TokenUsage.parseMetersText('Additional tokens 40% used')),
    [-1, 60]);
  const u = TokenUsage.parseMetersText('nothing here');
  assert.strictEqual(u.weekly, -1);
  assert.strictEqual(u.additional, -1);
  assert.strictEqual(TokenUsage.metersKnown(u), false);
});
test('token: 0% weekly + infinite additional both known', () => {
  const m = TokenUsage.parseMetersText(
    'Weekly limit 100% used Additional tokens 5% used, never expires');
  assert.strictEqual(m.weekly, 0);
  assert.strictEqual(m.additional, 95);
  assert.strictEqual(m.additionalUnlimited, true);
});
test('token: flight payload classifies both meters', () => {
  const m = TokenUsage.parseMetersFlight(
    '{"weekly":{"percentUsed":30},"additional":{"percentUsed":10}}');
  assert.strictEqual(m.weekly, 70);
  assert.strictEqual(m.additional, 90);
});
test('token: light script has no chunk scan / seed / retry chain', () => {
  const s = TokenUsage.LIGHT_SCRIPT;
  assert.ok(!/chunk/i.test(s), 'no chunk scan in light path');
  assert.ok(s.length < TokenUsage.FETCH_SCRIPT.length);
  new Function(s); // syntax
});
test('approve: price/subscription mention does not block', () => {
  const d = approve.approveDecision({
    label: 'Approve', mode: 'except-payment', silent: true,
    context: 'Allow tool? Subscription price info shown. Reject',
    hasDialog: true });
  assert.strictEqual(d.action, 'click');
  assert.strictEqual(d.hide, true);
});
test('approve: payment and irreversible never hidden/clicked', () => {
  for (const ctx of ['Complete payment $20.00 card number',
                     'Permanently delete? This cannot be undone']) {
    const d = approve.approveDecision({ label: 'Confirm', mode: 'all',
      silent: true, context: ctx, hasDialog: true });
    assert.strictEqual(d.action, 'skip-payment', ctx);
    assert.strictEqual(d.hide, false, ctx);
  }
});
test('external: github popup external, muse/auth internal', () => {
  assert.strictEqual(identity.popupDecision(
    'https://github.com/leha-os/MuseLEHA/releases/latest',
    'https://muse.ai/chat'), 'external');
  assert.notStrictEqual(identity.popupDecision(
    'https://muse.ai/chat/abc', 'https://muse.ai/'), 'external');
  assert.notStrictEqual(identity.popupDecision(
    'https://accounts.google.com/signin', 'https://muse.ai/'),
    'external');
});
test('off + badge order + add-account gates wired', () => {
  const renderer = read('app/renderer.js');
  const main = read('app/main.js');
  assert.ok(renderer.indexOf('token-pill additional')
    < renderer.indexOf('token-pill weekly'), 'additional badge first');
  assert.ok(renderer.includes('a.off && !a.active'),
    'off hidden from rail');
  assert.ok(main.includes('account(job.slot).off'),
    'jobs paused while off');
  assert.ok(main.includes("a.off ? 'off' : a.settings.autoApprove"),
    'auto-approve off while Off');
  assert.ok(renderer.includes('login|signin'),
    'no auto token read on login page (add-account)');
  assert.ok(!renderer.includes('TOKEN_RETRY_MS[fails'),
    'no 20/60/180 auto retry chain');
});

test('token: supplementary label variants (extra/bonus/top-up)', () => {
  for (const label of ['Extra tokens', 'Bonus tokens', 'Top-up tokens',
                       'Purchased tokens', 'Token thưởng']) {
    const m = TokenUsage.parseMetersText(
      'Weekly limit 100% used ' + label + ' 25% used, never expires');
    assert.strictEqual(m.weekly, 0, label);
    assert.strictEqual(m.additional, 75, label);
    assert.strictEqual(m.additionalUnlimited, true, label);
  }
});
test('token: flight key variants classify supplementary', () => {
  let m = TokenUsage.parseMetersFlight(
    '{"percentUsed":100,"additionalPercentUsed":10}');
  assert.deepStrictEqual([m.weekly, m.additional], [0, 90]);
  m = TokenUsage.parseMetersFlight(
    '{"weeklyPercentRemaining":94,"additionalPercentRemaining":88}');
  assert.deepStrictEqual([m.weekly, m.additional], [94, 88]);
  m = TokenUsage.parseMetersObject(
    { meters: [{ type: 'additional', percentUsed: 20 },
               { type: 'weekly', percentUsed: 6 }] });
  assert.deepStrictEqual([m.weekly, m.additional], [94, 80]);
});
test('ui audit: Menu-density tokens, no oversized Android rows/titles', () => {
  const ui = fs.readFileSync(path.join(__dirname,
    '../../android/java/com/leha/museleha/Ui.java'), 'utf8');
  for (const t of ['PAGE_MARGIN_DP = 12', 'HEADER_HEIGHT_DP = 48',
    'PAGE_TITLE_SP = 16f', 'SETTING_ROW_MIN_DP = 44',
    'ICON_BOX_DP = 30', 'ROW_TEXT_SP = 13.5f',
    'INPUT_HEIGHT_DP = 44', 'PRIMARY_BUTTON_HEIGHT_DP = 44',
    'RADIUS_CARD = 16']) assert.ok(ui.includes(t), t);
  const dir = path.join(__dirname, '../../android/java/com/leha/museleha');
  for (const f of fs.readdirSync(dir).filter((x) => x.endsWith('.java'))) {
    const src = fs.readFileSync(path.join(dir, f), 'utf8');
    assert.ok(!/label\(this, [^,]+, (1[7-9]|2[0-9])/.test(src),
      f + ': title >16sp outside tokens');
    assert.ok(!/Ui\.dp\(this, (5[0-9]|[6-9][0-9])\)/.test(
      src.replace(/setMaxWidth\(Ui\.dp\(this, 72\)\)/, '')
         .replace(/Ui\.dp\(this, 76\)/, '')),
      f + ': hardcoded height >49dp outside tokens');
  }
  const acc = fs.readFileSync(path.join(dir, 'AccountActivity.java'), 'utf8');
  assert.ok(acc.includes('Supplementary slot ALWAYS visible'));
  assert.ok(acc.includes('"Token bổ sung " + TokenUsage.additionalLabel('));
  assert.ok(acc.includes('"Bổ sung " + TokenUsage.additionalLabel('));
});
