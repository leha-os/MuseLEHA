'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
const test = require('node:test');
const assert = require('node:assert');
const TokenUsage = require('../app/token-usage');

test('remaining percent forms', () => {
  assert.strictEqual(TokenUsage.parseText('82% remaining'), 82);
  assert.strictEqual(TokenUsage.parseText('Còn lại 35%'), 35);
  assert.strictEqual(TokenUsage.parseText('18% used'), 82);
  assert.strictEqual(TokenUsage.parseText('Đã dùng 70%'), 30);
  assert.strictEqual(TokenUsage.parseText('200 / 1000 tokens'), 80);
  assert.strictEqual(TokenUsage.parseText('hello 50%'), -1);
});

test('muse.ai Settings -> General -> Usage meters', () => {
  // Documented dialog shape: weekly plan meter + additional meter.
  assert.strictEqual(TokenUsage.parseText(
    'Usage Free plan - 21% used Weekly limit resets on Dec 18 ' +
    'Additional tokens - 0% used (31B tokens left) Never expires Upgrade'), 79);
  assert.strictEqual(TokenUsage.parseText(
    'Usage Free plan - 100% used Weekly limit resets Dec 17 ' +
    'Additional tokens - 6% used (18B tokens left)'), 0);
  assert.strictEqual(TokenUsage.parseText('Weekly limit 5% used Resets Thu 9:00 AM'), 95);
  // Additional-tokens meter alone is not the weekly allowance.
  assert.strictEqual(TokenUsage.parseText(
    'Additional tokens - 0% used (31B tokens left) Never expires'), -1);
  // Vietnamese dialog wording.
  assert.strictEqual(TokenUsage.parseText(
    'Mức sử dụng Gói Miễn phí - đã dùng 21% Giới hạn hàng tuần đặt lại vào 18/12 ' +
    'Token bổ sung - đã dùng 0% (còn 31B token)'), 79);
});

test('usage JSON payloads the page itself loads', () => {
  assert.strictEqual(TokenUsage.parseObject(
    { subscription: { weekly_usage: { percent_used: 21 } } }), 79);
  assert.strictEqual(TokenUsage.parseObject(
    { data: { usagePercentage: 0.42 } }), 58);
  assert.strictEqual(TokenUsage.parseObject(
    { weekly: { used: 250, limit: 1000 }, additional_tokens: { percent_used: 0 } }), 75);
  assert.strictEqual(TokenUsage.parseObject(
    { additional_tokens: { percent_used: 6 } }), -1);
  assert.strictEqual(TokenUsage.parseObject(
    { context_window: { percent_used: 90 } }), -1);
  assert.strictEqual(TokenUsage.parseObject({ hello: 'world' }), -1);
  assert.strictEqual(TokenUsage.parseObject(null), -1);
});

test('levels and label', () => {
  assert.strictEqual(TokenUsage.level(-1), 'unknown');
  assert.strictEqual(TokenUsage.level(10), 'low');
  assert.strictEqual(TokenUsage.level(50), 'mid');
  assert.strictEqual(TokenUsage.level(51), 'high');
  assert.strictEqual(TokenUsage.label(-1), '--');
  assert.strictEqual(TokenUsage.label(82), '82%');
});

test('page scripts are syntactically valid and scoped', () => {
  for (const src of [TokenUsage.SCRIPT, TokenUsage.FETCH_SCRIPT, TokenUsage.OBSERVER, TokenUsage.OPEN_USAGE_SCRIPT]) {
    assert.doesNotThrow(() => new Function('return ' + src));
  }
  assert.ok(TokenUsage.SCRIPT.includes('progressbar'));
  assert.ok(TokenUsage.SCRIPT.includes('__muselehaUsagePct'));
  // Observer only on muse.ai, only observes, keeps just the percent.
  assert.ok(TokenUsage.OBSERVER.includes('muse\\.ai'));
  assert.ok(!/localStorage\.setItem|document\.cookie/.test(TokenUsage.OBSERVER));
  // Open-usage helper never clicks upgrade/manage/destructive items.
  assert.ok(!/upgrade|manage subscription|delete/i.test(
    TokenUsage.OPEN_USAGE_SCRIPT.replace(/never[^']*/gi, '')));
});

test('background fetch uses the Usage subscription action, no navigation', () => {
  assert.ok(TokenUsage.FETCH_SCRIPT.includes('fetchSubscriptionAction'));
  assert.ok(TokenUsage.FETCH_SCRIPT.includes('percentUsed'));
  assert.ok(TokenUsage.FETCH_SCRIPT.includes('Next-Action'));
  assert.ok(!/location\s*=|location\.href\s*=|\.reload\(/.test(TokenUsage.FETCH_SCRIPT));
});

test('flight response parsing variants (1.9.5)', () => {
  assert.strictEqual(TokenUsage.parseFlight('1:{"percentUsed":21,"tier":"FREE"}'), 79);
  assert.strictEqual(TokenUsage.parseFlight('{"percent_used":40}'), 60);
  assert.strictEqual(TokenUsage.parseFlight('{"usagePercent":10}'), 90);
  assert.strictEqual(TokenUsage.parseFlight('{"percentRemaining":55}'), 55);
  assert.strictEqual(TokenUsage.parseFlight('\\"percentUsed\\":30'), 70);
  // Additional/top-up meter never wins over weekly.
  assert.strictEqual(TokenUsage.parseFlight(
    '{"additional":{"percentUsed":0},"weekly":{"percentUsed":40}}'), 60);
  assert.strictEqual(TokenUsage.parseFlight('{"weekly":{"percentUsed":40},' +
    '"additional":{"percentUsed":0}}'), 60);
  assert.strictEqual(TokenUsage.parseFlight('no usage here'), -1);
  assert.strictEqual(TokenUsage.parseFlight(''), -1);
});

test('action id discovery variants (1.9.5)', () => {
  const id = 'a'.repeat(40);
  assert.strictEqual(TokenUsage.actionIdIn(
    `createServerReference("${id}",callServer,void 0,findSourceMapURL,"fetchSubscriptionAction")`), id);
  assert.strictEqual(TokenUsage.actionIdIn(
    `createServerReference('${id}', x, 'fetchSubscriptionAction')`), id);
  assert.strictEqual(TokenUsage.actionIdIn(
    `"fetchSubscriptionAction":"${id}"`), id);
  assert.strictEqual(TokenUsage.actionIdIn(
    `var x={name:"fetchSubscriptionAction",id:"${id}"}`), id);
  assert.strictEqual(TokenUsage.actionIdIn('createServerReference("' + id +
    '",callServer,"otherAction")'), null);
  assert.strictEqual(TokenUsage.actionIdIn('nothing'), null);
});

test('fetch script: lazy-chunk discovery + rediscovery (1.9.5)', () => {
  const src = TokenUsage.FETCH_SCRIPT;
  // Settings chunk is lazy: follow runtime/manifest chunk refs.
  assert.ok(src.includes('_buildManifest'));
  assert.ok(src.includes('chunks/'));
  // Route-scoped POST: current route first, then "/".
  assert.ok(src.includes('location.pathname'));
  // Any cached-id failure rediscovers (not only 400/404/409).
  assert.ok(!src.includes('[400,404,409]'));
  assert.ok(src.includes("removeItem('museleha.subscriptionActionId')"));
  assert.ok(!/location\s*=|\.reload\(/.test(src));
});
