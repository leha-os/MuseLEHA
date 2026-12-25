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
  for (const src of [TokenUsage.SCRIPT, TokenUsage.FETCH_SCRIPT, TokenUsage.OPEN_USAGE_SCRIPT]) {
    assert.doesNotThrow(() => new Function('return ' + src));
  }
  assert.ok(TokenUsage.SCRIPT.includes('progressbar'));
  assert.ok(TokenUsage.SCRIPT.includes('__muselehaUsagePct'));
  // No fetch/XHR observer: it interfered with streaming chat.
  assert.strictEqual(TokenUsage.OBSERVER, undefined);
  // Light DOM read: no full-page text walk, no storage scan.
  assert.ok(!TokenUsage.SCRIPT.includes('createTreeWalker'));
  assert.ok(!TokenUsage.SCRIPT.includes('localStorage'));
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

test('fetch script: LIGHT only, no deep scan / probing / retry', () => {
  const src = TokenUsage.FETCH_SCRIPT;
  // Removed deep-scan machinery must stay removed.
  for (const banned of ['_buildManifest', '_ssgManifest', 'addRefs',
      'static/chunks/', '/api/subscription', 'addEndpoint',
      'scanned < 480', '45000', 'RSC\', \'1\'']) {
    assert.ok(!src.includes(banned), banned);
  }
  // Light paths only: embedded payload, cached action id, and
  // already-loaded settings/subscription/usage chunks (max 6).
  assert.ok(src.includes('__next_f'));
  assert.ok(src.includes("getItem('museleha.subscriptionActionId')"));
  assert.ok(src.includes('(settings|subscription|usage|billing)'));
  assert.ok(src.includes('urls.length >= 6'));
  assert.ok(src.includes("removeItem('museleha.subscriptionActionId')"));
  assert.ok(!/location\s*=|\.reload\(/.test(src));
});

test('two meters: weekly + additional pairs', () => {
  assert.deepStrictEqual(TokenUsage.parseTextPair(
    'Usage Free plan - 21% used Weekly limit resets on Dec 18 ' +
    'Additional tokens - 0% used (31B tokens left) Never expires'),
    { weekly: 79, additional: 100 });
  assert.deepStrictEqual(TokenUsage.parseTextPair(
    'Additional tokens - 6% used'), { weekly: -1, additional: 94 });
  assert.deepStrictEqual(TokenUsage.parseTextPair(
    'Mức sử dụng Gói Miễn phí - đã dùng 21% Giới hạn hàng tuần đặt lại ' +
    'Token bổ sung - đã dùng 0% (còn 31B token)'),
    { weekly: 79, additional: 100 });
  assert.deepStrictEqual(TokenUsage.parseObjectPair(
    { weekly: { used: 250, limit: 1000 },
      additional_tokens: { percent_used: 0 } }),
    { weekly: 75, additional: 100 });
  assert.deepStrictEqual(TokenUsage.parseFlightPair(
    '{"additional":{"percentUsed":0},"weekly":{"percentUsed":40}}'),
    { weekly: 60, additional: 100 });
  assert.deepStrictEqual(TokenUsage.parseFlightPair(
    '{"percentUsed":21,"additionalPercentUsed":6}'),
    { weekly: 79, additional: 94 });
  assert.deepStrictEqual(
    TokenUsage.normalizePair('{"weekly":79,"additional":100}'),
    { weekly: 79, additional: 100 });
  assert.deepStrictEqual(TokenUsage.normalizePair(55),
    { weekly: 55, additional: -1 });
  assert.deepStrictEqual(TokenUsage.normalizePair('junk'),
    { weekly: -1, additional: -1 });
  const into = { weekly: -1, additional: 100 };
  TokenUsage.mergePair(into, { weekly: 79, additional: -1 });
  assert.deepStrictEqual(into, { weekly: 79, additional: 100 });
});

// ---- FETCH_SCRIPT functional scenarios (stub page, no network) ----
function runFetch(scenario) {
  const store = Object.assign({}, scenario.store || {});
  global.window = {};
  global.self = scenario.nextF ? { __next_f: scenario.nextF } : {};
  global.location = { hostname: 'muse.ai', pathname: '/chat/abc',
    search: '', href: 'https://muse.ai/chat/abc' };
  global.localStorage = {
    getItem: (k) => (k in store ? store[k] : null),
    setItem: (k, v) => { store[k] = String(v); },
    removeItem: (k) => { delete store[k]; },
    length: 0, key: () => null,
  };
  global.document = {
    body: { innerText: '' },
    querySelectorAll: (sel) => {
      if (sel.includes('script[src]')) {
        return (scenario.scripts || []).map((src) => ({ src }));
      }
      if (sel.includes('link')) {
        return (scenario.links || []).map((href) => ({ href }));
      }
      if (sel.includes('script')) {
        return (scenario.inline || []).map((textContent) => ({ textContent }));
      }
      return [];
    },
    getElementById: () => scenario.nextData
      ? { textContent: JSON.stringify(scenario.nextData) } : null,
  };
  global.performance = { getEntriesByType: () => scenario.resources || [] };
  const calls = [];
  global.fetch = async (url, opts = {}) => {
    calls.push({ url: String(url), opts });
    const r = scenario.respond(String(url), opts);
    return { ok: r.status >= 200 && r.status < 300, status: r.status,
      text: async () => r.body || '' };
  };
  return Promise.resolve(eval(TokenUsage.FETCH_SCRIPT))
    .then((raw) => ({ raw, pair: TokenUsage.normalizePair(raw),
      pct: TokenUsage.normalizePair(raw).weekly, calls, store,
      diag: global.window.__muselehaTokenDiag }));
}
const ID1 = 'a'.repeat(48), ID2 = 'b'.repeat(48);

test('fetch: RSC flight embedded pair, no action needed', async () => {
  const r = await runFetch({
    nextF: [[1, 'x{"subscription":{"percentUsed":21},' +
      '"additional":{"percentUsed":6}}']],
    respond: () => ({ status: 404, body: '' }),
  });
  assert.deepStrictEqual(r.pair, { weekly: 79, additional: 94 });
  assert.strictEqual(r.diag.source, 'rsc/next-data');
  assert.strictEqual(r.calls.length, 0);
});

test('fetch: cached action id, one POST, both meters', async () => {
  const r = await runFetch({
    store: { 'museleha.subscriptionActionId': ID1 },
    respond: (url, opts) => opts.method === 'POST'
      ? { status: 200, body: '1:{"percentUsed":37,' +
          '"additional":{"percentUsed":10}}' }
      : { status: 404, body: '' },
  });
  assert.deepStrictEqual(r.pair, { weekly: 63, additional: 90 });
  assert.strictEqual(r.diag.source, 'action-cache');
  assert.strictEqual(r.calls.length, 1);
  assert.strictEqual(r.calls[0].opts.method, 'POST');
});

test('fetch: already-loaded settings chunk only (light discovery)', async () => {
  const r = await runFetch({
    scripts: [
      'https://muse.ai/_next/static/chunks/main-abc.js',
      'https://muse.ai/_next/static/chunks/settings-1.js',
      'https://muse.ai/_next/static/chunks/webpack-runtime.js',
    ],
    respond: (url, opts) => {
      if (opts.method === 'POST') {
        return { status: 200, body: '1:{"percentUsed":10}' };
      }
      if (url.includes('settings-1')) return { status: 200, body:
        'createServerReference("' + ID1 + '",s,void 0,f,' +
        '"fetchSubscriptionAction")' };
      return { status: 404, body: '' };
    },
  });
  assert.strictEqual(r.pct, 90);
  assert.strictEqual(r.store['museleha.subscriptionActionId'], ID1);
  // main/webpack chunks are never fetched by the light read.
  assert.ok(!r.calls.some((c) => c.url.includes('main-abc')));
  assert.ok(!r.calls.some((c) => c.url.includes('webpack-runtime')));
  assert.strictEqual(r.diag.scanned, 1);
});

test('fetch: no cached id and no loaded settings chunk -> stops, no scan', async () => {
  const r = await runFetch({
    scripts: ['https://muse.ai/_next/static/chunks/main-1.js'],
    respond: () => ({ status: 200, body: 'fetch("/api/account/usage")' }),
  });
  assert.deepStrictEqual(r.pair, { weekly: -1, additional: -1 });
  assert.strictEqual(r.calls.length, 0); // zero network: truly light
  assert.ok(r.diag.reason.includes('mở Usage một lần'));
});

test('fetch: diagnostics reason on 401 with cached id', async () => {
  const r = await runFetch({
    store: { 'museleha.subscriptionActionId': ID1 },
    respond: (url, opts) => opts.method === 'POST'
      ? { status: 401, body: '' } : { status: 404, body: '' },
  });
  assert.deepStrictEqual(r.pair, { weekly: -1, additional: -1 });
  assert.ok(r.diag.reason.includes('401'));
  assert.strictEqual(r.calls.length, 1); // no retry POSTs
});

test('actionIdsIn collects multiple candidates', () => {
  const ids = TokenUsage.actionIdsIn(
    'createServerReference("' + ID1 + '",s,"fetchSubscriptionAction");' +
    'createServerReference("' + ID2 + '",s,"fetchSubscriptionAction")');
  assert.deepStrictEqual(ids, [ID1, ID2]);
  assert.strictEqual(TokenUsage.parseFlight('{"percentUsed":0.21}'), 79);
});
