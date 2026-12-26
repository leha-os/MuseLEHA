'use strict';
/** 1.9.12 Desktop per-profile sandbox: identity, proxy,
 *  privacy, ad/tracker blocker, page tools. Pure logic +
 *  wiring checks; Electron behaviour itself is not run here.
 *  Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
const test = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const path = require('node:path');
const SB = require('../app/sandbox');
const read = (p) => fs.readFileSync(
  path.join(__dirname, '..', p), 'utf8');

test('normalize: legacy/missing config = all off, back-compatible', () => {
  for (const raw of [undefined, null, {}, 'x', [],
    { uaPreset: 'nope', proxy: 'x', timezone: 'Mars/Olympus' }]) {
    const c = SB.normalizeSandbox(raw);
    assert.strictEqual(c.uaPreset, 'default');
    assert.strictEqual(c.desktopSite, true);
    assert.strictEqual(c.proxy.enabled, false);
    assert.strictEqual(c.adblock, false);
    assert.strictEqual(c.blockThirdPartyCookies, false);
    assert.strictEqual(c.timezone, '');
    assert.strictEqual(SB.buildProxyRules(c.proxy), '');
    assert.strictEqual(
      SB.effectiveUA(c, 'DEFAULT-UA'), 'DEFAULT-UA');
  }
  const c = SB.normalizeSandbox({ timezone: 'Asia/Ho_Chi_Minh',
    proxy: { enabled: true, type: 'socks5', host: ' h ',
      port: '1080' } });
  assert.strictEqual(c.timezone, 'Asia/Ho_Chi_Minh');
  assert.strictEqual(c.proxy.host, 'h');
  assert.strictEqual(c.proxy.port, 1080);
});

test('isolation A/B: patching A never mutates or leaks into B', () => {
  const a = SB.defaultSandbox();
  const b = SB.defaultSandbox();
  const a2 = SB.mergeSandbox(a, {
    uaPreset: 'firefox-pc', adblock: true,
    proxy: { enabled: true, type: 'http', host: 'a.proxy',
      port: 8080, username: 'ua', password: 'pa' } });
  // Inputs untouched, B untouched.
  assert.strictEqual(a.uaPreset, 'default');
  assert.strictEqual(a.proxy.host, '');
  assert.deepStrictEqual(b, SB.defaultSandbox());
  assert.strictEqual(a2.proxy.host, 'a.proxy');
  assert.strictEqual(SB.buildProxyRules(b.proxy), '');
  assert.strictEqual(SB.effectiveUA(b, 'DEFAULT-UA'), 'DEFAULT-UA');
  // Partial proxy patch keeps A's other proxy fields only.
  const a3 = SB.mergeSandbox(a2, { proxy: { port: 9090 } });
  assert.strictEqual(a3.proxy.host, 'a.proxy');
  assert.strictEqual(a3.proxy.port, 9090);
  assert.strictEqual(a2.proxy.port, 8080);
});

test('UA presets + desktop-site toggle', () => {
  assert.match(SB.presetUA('firefox-pc'), /Firefox\/\d/);
  assert.match(SB.presetUA('chrome-pc', '140.0.0.0'),
    /Chrome\/140\.0\.0\.0/);
  assert.match(SB.presetUA('safari-mac'), /Safari\/605/);
  assert.strictEqual(SB.presetUA('default'), '');
  assert.strictEqual(SB.effectiveUA(
    { uaPreset: 'firefox-pc' }, 'D'), SB.presetUA('firefox-pc'));
  assert.match(SB.effectiveUA(
    { uaPreset: 'firefox-pc', desktopSite: false }, 'D'),
    /Mobile Safari/);
  assert.deepStrictEqual(SB.UA_PRESETS.map((u) => u.label),
    ['Mặc định', 'Firefox PC', 'Chrome PC', 'Safari macOS']);
});

test('headers: preset UA, client hints, DNT/GPC, 3p cookie strip', () => {
  const base = { 'User-Agent': 'ChromeUA', 'sec-ch-ua': '"Chromium"',
    'sec-ch-ua-mobile': '?0', Cookie: 'a=1', Accept: '*/*' };
  const ff = SB.applySandboxHeaders(base,
    { uaPreset: 'firefox-pc', dnt: true, gpc: true },
    { url: 'https://example.com/', referrer: '' });
  assert.match(ff['User-Agent'], /Firefox/);
  assert.strictEqual(ff['sec-ch-ua'], undefined);
  assert.strictEqual(ff.DNT, '1');
  assert.strictEqual(ff['Sec-GPC'], '1');
  assert.strictEqual(ff.Cookie, 'a=1'); // no block3p toggle
  assert.strictEqual(base['User-Agent'], 'ChromeUA'); // no mutation

  const cfg = { blockThirdPartyCookies: true };
  const third = SB.applySandboxHeaders(base, cfg,
    { url: 'https://tracker.example.net/x',
      referrer: 'https://news.example.com/' });
  assert.strictEqual(third.Cookie, undefined);
  const first = SB.applySandboxHeaders(base, cfg,
    { url: 'https://api.example.com/x',
      referrer: 'https://news.example.com/' });
  assert.strictEqual(first.Cookie, 'a=1');
  const noRef = SB.applySandboxHeaders(base, cfg,
    { url: 'https://example.com/', referrer: '' });
  assert.strictEqual(noRef.Cookie, 'a=1'); // unattributable: kept

  assert.strictEqual(SB.isThirdParty(
    'https://cdn.other.com/a', 'https://site.com/'), true);
  assert.strictEqual(SB.isThirdParty(
    'https://sub.site.com/a', 'https://site.com/'), false);
  const stripped = SB.stripSetCookie(
    { 'Set-Cookie': ['a=1'], 'Content-Type': 'text/html' });
  assert.deepStrictEqual(stripped,
    { 'Content-Type': 'text/html' });
});

test('proxy rules + validation', () => {
  assert.strictEqual(SB.buildProxyRules(
    { enabled: true, type: 'http', host: 'p.example.com',
      port: 8080 }),
    'http=p.example.com:8080;https=p.example.com:8080');
  assert.strictEqual(SB.buildProxyRules(
    { enabled: true, type: 'https', host: 'p.example.com',
      port: 8443 }), 'https=p.example.com:8443');
  assert.strictEqual(SB.buildProxyRules(
    { enabled: true, type: 'socks5', host: '127.0.0.1',
      port: 1080 }), 'socks5://127.0.0.1:1080');
  assert.strictEqual(SB.buildProxyRules(
    { enabled: false, type: 'http', host: 'p', port: 1 }), '');
  for (const bad of [
    { enabled: true, type: 'http', host: '', port: 8080 },
    { enabled: true, type: 'http', host: 'http://p.com',
      port: 8080 },
    { enabled: true, type: 'http', host: 'p.com/x', port: 8080 },
    { enabled: true, type: 'http', host: 'p.com', port: 0 },
    { enabled: true, type: 'http', host: 'p.com', port: 70000 },
  ]) {
    assert.strictEqual(SB.validateProxy(bad).ok, false,
      JSON.stringify(bad));
    assert.strictEqual(SB.buildProxyRules(bad), '');
  }
  assert.strictEqual(SB.validateProxy(
    { enabled: false }).ok, true);
});

test('adblock: tracker match, protected hosts, main frame', () => {
  const on = { adblock: true };
  assert.strictEqual(SB.shouldBlockRequest(on,
    'https://www.google-analytics.com/collect', 'script'), true);
  assert.strictEqual(SB.shouldBlockRequest(on,
    'https://pagead2.googlesyndication.com/x', 'image'), true);
  assert.strictEqual(SB.shouldBlockRequest({ adblock: false },
    'https://www.google-analytics.com/collect', 'script'), false);
  // Never block muse.ai / anthropic / auth, never main frame.
  for (const u of ['https://muse.ai/api/x',
    'https://api.anthropic.com/v1/x', 'https://claude.ai/x',
    'https://accounts.google.com/signin',
    'https://auth.example.com/oauth']) {
    assert.strictEqual(SB.shouldBlockRequest(on, u, 'script'),
      false, u);
  }
  assert.strictEqual(SB.shouldBlockRequest(on,
    'https://doubleclick.net/', 'mainFrame'), false);
  assert.strictEqual(SB.matchTracker(
    'https://example.com/doubleclick.net'), false);
});

test('no-images: blocks images except protected hosts', () => {
  const on = { noImages: true };
  assert.strictEqual(SB.shouldBlockImage(on,
    'https://cdn.example.com/a.png', 'image'), true);
  assert.strictEqual(SB.shouldBlockImage(on,
    'https://muse.ai/a.png', 'image'), false);
  assert.strictEqual(SB.shouldBlockImage(on,
    'https://cdn.example.com/a.js', 'script'), false);
  assert.strictEqual(SB.shouldBlockImage({},
    'https://cdn.example.com/a.png', 'image'), false);
});

test('page tools: translate URL + scripts present', () => {
  assert.strictEqual(SB.translateUrl(
    'https://example.com/news?id=1', 'vi'),
    'https://example-com.translate.goog/news?id=1' +
    '&_x_tr_sl=auto&_x_tr_tl=vi&_x_tr_hl=vi');
  assert.strictEqual(SB.translateUrl('https://muse.ai/chat'), '');
  assert.strictEqual(SB.translateUrl('about:blank'), '');
  assert.match(SB.READER_SCRIPT, /__muselehaReader/);
  assert.match(SB.UNLOCK_COPY_SCRIPT, /contextmenu/);
  assert.match(SB.DARK_CSS, /invert\(1\)/);
});

test('wiring: main applies per partition, UI section exists', () => {
  const main = read('app/main.js');
  for (const needle of ['applySandboxSession',
    'session.fromPartition(partitionOf(slot))',
    'onBeforeRequest', 'onHeadersReceived',
    "setProxy(rules ? { proxyRules: rules } : { mode: 'direct' })",
    'setWebRTCIPHandlingPolicy', 'disable_non_proxied_udp',
    'Emulation.setTimezoneOverride', 'printToPDF',
    'sandbox-page-tool', "app.on('login'"]) {
    assert.ok(main.includes(needle), 'main missing: ' + needle);
  }
  const renderer = read('app/renderer.js');
  assert.ok(renderer.includes('Danh tính &amp; sandbox'));
  assert.ok(renderer.includes('sandboxPageTool'));
  assert.ok(renderer.includes('sb-blocked'));
  assert.ok(read('app/index.html').includes('sandbox.js'));
  assert.ok(read('app/preload-ui.js')
    .includes('sandbox-page-tool'));
});
