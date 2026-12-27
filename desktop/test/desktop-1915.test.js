'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/** 1.9.15 desktop: serious monochrome menu, logo, encrypted
 * backup incl. partitions, profile PIN, incognito+burn,
 * EasyList adblock, tab groups/pin, WireGuard config,
 * local page editor, media queue/resume/quality/channel.
 * YouTube downloader is NOTED ONLY: no feature/UI. */
const test = require('node:test');
const assert = require('node:assert');
const fs = require('fs');
const os = require('os');
const path = require('path');
const http = require('http');
const crypto = require('crypto');

const appDir = path.join(__dirname, '..', 'app');
const read = (rel) => fs.readFileSync(
  path.join(__dirname, '..', rel), 'utf8');
const adblock = require('../app/adblock');
const pinLock = require('../app/pin-lock');
const wireguard = require('../app/wireguard');
const pageEditor = require('../app/page-editor');
const media = require('../app/media');
const mediaDownload = require('../app/media-download');
const profiles = require('../app/profiles');
const sandbox = require('../app/sandbox');
const backup = require('../app/backup');

test('version 1.9.16 in desktop package.jsons and locks', () => {
  for (const rel of ['package.json', 'app/package.json']) {
    assert.strictEqual(JSON.parse(read(rel)).version, '1.9.16');
  }
  for (const rel of ['package-lock.json', 'app/package-lock.json']) {
    const lock = JSON.parse(read(rel));
    assert.strictEqual(lock.version, '1.9.16');
    assert.strictEqual(lock.packages[''].version, '1.9.16');
  }
  assert.ok(read('app/renderer.js').includes('<b>1.9.16</b>'));
});

test('menu: monochrome, one accent, wrap no ellipsis', () => {
  const css = read('app/styles.css');
  const tail = css.slice(css.indexOf('1.9.15 serious'));
  assert.ok(tail.includes('--accent:#0e7c86'));
  assert.ok(tail.includes('.menu-row .ic'));
  assert.ok(tail.includes('color:var(--muted)'));
  assert.ok(tail.includes('-webkit-line-clamp:2'));
  assert.ok(tail.includes('text-overflow:clip'));
  const renderer = read('app/renderer.js');
  for (const label of ['Tải media', 'Chỉnh sửa trang',
    'Tab ẩn danh mới', 'Đốt dữ liệu', 'Hồ sơ']) {
    assert.ok(renderer.includes(label), label);
  }
});

test('logo: 512px, safe padding, ico multi-size', () => {
  for (const rel of ['app/logo.png', 'app/icon.png',
    'assets/icon.png']) {
    const buf = fs.readFileSync(path.join(__dirname, '..', rel));
    assert.strictEqual(buf.readUInt32BE(16), 512, rel);
    assert.strictEqual(buf.readUInt32BE(20), 512, rel);
  }
  const ico = fs.readFileSync(
    path.join(__dirname, '..', 'assets/icon.ico'));
  assert.ok(ico.length > 1000);
  const css = read('app/styles.css');
  assert.ok(css.includes('.logo-mark{padding:3%!important'));
});

test('adblock: EasyList block/exception/cosmetic/first-party',
  () => {
    const rules = adblock.parse([
      '||ads.example.com^',
      '@@||ads.example.com/allowed.js',
      '||tracker.example.net/banner/*',
      '##.ad-banner',
      'news.example.vn##.promo',
      '! comment', 'not a rule with spaces',
    ].join('\n'));
    const m = adblock.createMatcher(rules,
      adblock.parseAllowlist('allowed-site.com'));
    assert.strictEqual(m.shouldBlock(
      'https://ads.example.com/x.js', 'https://news.example.vn/',
      false), true);
    assert.strictEqual(m.shouldBlock(
      'https://ads.example.com/allowed.js',
      'https://news.example.vn/', false), false);
    assert.strictEqual(m.allowedByException, 1);
    // first-party exemption
    assert.strictEqual(m.shouldBlock(
      'https://ads.example.com/x.js', 'https://ads.example.com/',
      false), false);
    // main frame + protected hosts never blocked
    assert.strictEqual(m.shouldBlock(
      'https://ads.example.com/', 'https://news.example.vn/',
      true), false);
    assert.strictEqual(m.shouldBlock(
      'https://muse.ai/x.js', 'https://news.example.vn/',
      false), false);
    // allowlist page
    assert.strictEqual(m.shouldBlock(
      'https://ads.example.com/x.js',
      'https://allowed-site.com/page', false), false);
    // bundled legacy trackers
    assert.strictEqual(m.shouldBlock(
      'https://www.google-analytics.com/a.js',
      'https://news.example.vn/', false), true);
    const css = m.cosmeticCss('news.example.vn');
    assert.ok(css.includes('.ad-banner'));
    assert.ok(css.includes('.promo'));
    assert.ok(css.includes('display:none!important'));
    assert.strictEqual(m.cosmeticCss('allowed-site.com'), '');
    assert.strictEqual(adblock.validUpdateUrl(
      'https://easylist.to/easylist/easylist.txt'), true);
    assert.strictEqual(adblock.validUpdateUrl(
      'http://easylist.to/list.txt'), false);
    // sandbox integration: matcher + allowlist fields persist
    const cfg = sandbox.normalizeSandbox({ adblock: true,
      adblockAllowlist: 'a.com', adblockUpdateUrl: 'https://x.co/l' });
    assert.strictEqual(cfg.adblockAllowlist, 'a.com');
    assert.strictEqual(sandbox.shouldBlockRequest(cfg,
      'https://ads.example.com/x.js', 'script',
      'https://news.example.vn/', m), true);
    assert.strictEqual(sandbox.shouldBlockRequest(cfg,
      'https://ads.example.com/x.js', 'mainFrame',
      'https://news.example.vn/', m), false);
  });

test('profile PIN: PBKDF2 record, attempt lockout, no plaintext',
  () => {
    assert.strictEqual(pinLock.validPin('1234'), true);
    assert.strictEqual(pinLock.validPin('12'), false);
    assert.strictEqual(pinLock.validPin('abcd'), false);
    const record = pinLock.createRecord('2468');
    assert.ok(record.startsWith('v1$120000$'));
    assert.ok(!record.includes('2468'));
    assert.strictEqual(pinLock.verify(record, '2468'), true);
    assert.strictEqual(pinLock.verify(record, '0000'), false);
    const pr = { id: 'p1', pinRecord: record, pinFailures: 4,
      pinLockedUntilMs: 0 };
    assert.strictEqual(pinLock.isLocked(pr, new Set()), true);
    assert.strictEqual(pinLock.isLocked(pr, new Set(['p1'])),
      false);
    const bad = pinLock.attempt(pr, '0000', 100000);
    assert.strictEqual(bad.ok, false);
    assert.strictEqual(bad.failures, 5);
    assert.strictEqual(bad.lockedUntilMs, 100000 + 30000);
    const during = pinLock.attempt(
      { ...pr, pinFailures: 5, pinLockedUntilMs: bad.lockedUntilMs },
      '2468', 110000);
    assert.strictEqual(during.ok, false);
    const good = pinLock.attempt(pr, '2468', 100000);
    assert.deepStrictEqual(
      [good.ok, good.failures, good.lockedUntilMs],
      [true, 0, 0]);
    // profile normalize keeps record, public state strips it
    const norm = profiles.normalizeProfiles(
      [{ id: 'p1', name: 'X', pinRecord: record }]);
    assert.strictEqual(norm.find((x) => x.id === 'p1').pinRecord, record);
    const main = read('app/main.js');
    assert.ok(main.includes('function publicProfile'));
    assert.ok(main.includes('pinSet: pinLock.hasRecord'));
    assert.ok(main.includes("ipcMain.handle('profile-unlock'"));
  });

test('tabs: pin/group/incognito persist rules', () => {
  let ts = profiles.sanitizeAccountTabs([
    { id: 'a', url: 'https://muse.ai/', pinned: true,
      group: 'Việc' },
    { id: 'b', url: 'https://muse.ai/' },
  ], 'b', 'https://muse.ai/');
  assert.strictEqual(ts.tabs[0].id, 'a'); // pinned first
  assert.strictEqual(ts.tabs[0].group, 'Việc');
  const inc = profiles.addIncognitoTab(ts, 'https://example.com/',
    () => 'inc1');
  assert.strictEqual(inc.ok, true);
  assert.strictEqual(inc.tab.incognito, true);
  const persisted = profiles.persistTabs(
    { tabs: inc.tabs, activeId: inc.activeId });
  assert.ok(!persisted.tabs.some((t) => t.id === 'inc1'));
  assert.strictEqual(
    persisted.tabs.find((t) => t.id === 'a').pinned, true);
  assert.strictEqual(
    persisted.tabs.find((t) => t.id === 'a').group, 'Việc');
  const unpin = profiles.setTabPinned(ts, 'a', false);
  assert.strictEqual(unpin.tabs.find((t) => t.id === 'a').pinned,
    false);
  const grouped = profiles.setTabGroup(ts, 'b', '  Học  ');
  assert.strictEqual(
    grouped.tabs.find((t) => t.id === 'b').group, 'Học');
  const closePinned = profiles.closeTab(ts, 'a', () => 'x');
  assert.strictEqual(closePinned.ok, false);
  const renderer = read('app/renderer.js');
  assert.ok(renderer.includes("'incognito-' + slot"));
  assert.ok(renderer.includes('burnData'));
  assert.ok(read('app/main.js').includes("ipcMain.handle('burn-data'"));
});

const WG_CONF = [
  '[Interface]',
  'PrivateKey = ' + Buffer.alloc(32, 7).toString('base64'),
  'Address = 10.0.0.2/32',
  'DNS = 1.1.1.1',
  '[Peer]',
  'PublicKey = ' + Buffer.alloc(32, 9).toString('base64'),
  'AllowedIPs = 0.0.0.0/0, ::/0',
  'Endpoint = vpn.example.com:51820',
  'PersistentKeepalive = 25',
].join('\n');

test('wireguard: validate, encrypted storage, honest status',
  () => {
    const parsed = wireguard.parse(WG_CONF);
    assert.strictEqual(parsed.ok, true);
    assert.strictEqual(wireguard.isFullTunnel(parsed.config), true);
    const sum = wireguard.summary(parsed.config);
    assert.ok(sum.includes('vpn.example.com:51820'));
    assert.ok(!sum.includes(parsed.config.privateKey));
    assert.strictEqual(wireguard.parse(
      WG_CONF.replace('10.0.0.2/32', '999.0.0.2/32')).ok, false);
    assert.strictEqual(wireguard.parse(
      WG_CONF.replace(/PrivateKey = .*/, 'PrivateKey = nope')).ok,
      false);
    assert.strictEqual(wireguard.parse('').ok, false);
    assert.ok(wireguard.NOT_CONNECTED_LABEL.includes('Chưa kết nối'));
    assert.ok(!wireguard.redact(WG_CONF)
      .includes(parsed.config.privateKey));
    const key = crypto.randomBytes(32);
    const enc = wireguard.encryptConfig(WG_CONF, key);
    assert.ok(enc.startsWith('wg1:'));
    assert.ok(!enc.includes(parsed.config.privateKey));
    assert.strictEqual(wireguard.decryptConfig(enc, key), WG_CONF);
    assert.throws(() => wireguard.decryptConfig(
      enc, crypto.randomBytes(32)));
    const main = read('app/main.js');
    assert.ok(main.includes('safeStorage'));
    assert.ok(main.includes('NOT_CONNECTED_LABEL'));
    assert.ok(!main.includes("wireguardStatus: 'Đã kết nối'"));
  });

test('page editor: local only, lazy, within script budget', () => {
  assert.ok(pageEditor.LABEL.includes('chỉ trên máy bạn'));
  assert.ok(pageEditor.scriptBytes()
    <= pageEditor.SCRIPT_BUDGET_BYTES);
  assert.ok(!/fetch\(|XMLHttpRequest|WebSocket|sendBeacon/
    .test(pageEditor.SCRIPT));
  for (const word of ['Sửa chữ', 'Màu chữ', 'Màu nền', 'Ẩn',
    'Di chuyển', 'Thêm chữ', 'Hoàn tác', 'Đặt lại',
    'Chụp / chia sẻ']) {
    assert.ok(pageEditor.SCRIPT.includes(word), word);
  }
  // lazy: not loaded by the shell page, injected only via tool
  assert.ok(!read('app/index.html').includes('page-editor'));
  const main = read('app/main.js');
  assert.ok(main.includes('pageEditor.SCRIPT'));
  assert.ok(main.includes('capturePage'));
});

test('media: classify/quality/HLS/DASH/DRM refusal', () => {
  assert.strictEqual(media.classify('https://x.co/v.mp4'), 'video');
  assert.strictEqual(media.classify('https://x.co/a.m3u8'), 'hls');
  assert.strictEqual(media.classify('https://x.co/a.mpd'), 'dash');
  assert.strictEqual(media.classify('https://x.co/i.png'), 'image');
  const variants = [
    { url: 'lo', width: 640, height: 360, bandwidth: 800000 },
    { url: 'hi', width: 1920, height: 1080, bandwidth: 5000000 },
    { url: 'au', audioOnly: true, bandwidth: 128000 },
  ];
  assert.strictEqual(media.pickHighest(variants).url, 'hi');
  assert.strictEqual(media.pickAudioOnly(variants).url, 'au');
  const hls = media.parseHls([
    '#EXTM3U',
    '#EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1920x1080',
    'hi.m3u8',
    '#EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360',
    'lo.m3u8',
  ].join('\n'), 'https://cdn.example.com/master.m3u8');
  assert.strictEqual(hls.master, true);
  assert.strictEqual(media.pickHighest(hls.variants).height, 1080);
  const enc = media.parseHls(
    '#EXTM3U\n#EXT-X-KEY:METHOD=AES-128,URI="k"\nseg.ts\n#EXT-X-ENDLIST',
    'https://cdn.example.com/v.m3u8');
  assert.strictEqual(enc.encrypted, true);
  const dash = media.parseDash(
    '<MPD><Period><AdaptationSet mimeType="video/mp4">'
    + '<Representation id="v1" width="1280" height="720" '
    + 'bandwidth="2000000"><BaseURL>v.mp4</BaseURL>'
    + '</Representation></AdaptationSet></Period></MPD>',
    'https://cdn.example.com/m.mpd');
  assert.strictEqual(dash.drm, false);
  assert.strictEqual(dash.representations[0].height, 720);
  assert.strictEqual(media.parseDash(
    '<MPD><ContentProtection/></MPD>', 'https://x.co/m.mpd').drm,
    true);
});

test('media: YouTube noted only, TikTok channel batch stays', () => {
  for (const url of ['https://www.youtube.com/watch?v=abc',
    'https://youtu.be/abc', 'https://m.youtube.com/@chan']) {
    assert.strictEqual(media.isYouTubeUrl(url), true);
    assert.ok(media.downloadGate(url).includes('ghi nhận'));
  }
  assert.strictEqual(media.downloadGate(
    'https://www.tiktok.com/@chan/video/123'), '');
  const html = 'x https://www.tiktok.com/@chan/video/111 y '
    + 'https://www.tiktok.com/@chan/video/222 '
    + 'https://www.tiktok.com/@chan/video/111 '
    + 'watch?v=ABCDEFGHIJK';
  const items = media.collectChannelItems(
    html, 'https://www.tiktok.com/@chan');
  assert.strictEqual(items.length, 2);
  assert.ok(items.every((it) => it.id.startsWith('tt:')));
  assert.deepStrictEqual(
    media.collectChannelItems(html,
      'https://www.youtube.com/@chan'), []);
  assert.strictEqual(media.select(items, 2, 0, 0).length, 1);
  assert.strictEqual(media.select(items, 1, 0, 1).length, 1);
  assert.strictEqual(media.skipDownloaded(
    items, new Set(['tt:111'])).length, 1);
  assert.ok(media.stopReason(429).includes('429'));
  assert.ok(media.stopReason(403).includes('công khai'));
  assert.strictEqual(media.channelFolder('',
    'https://www.tiktok.com/@my.chan'), 'my.chan');
  // no YouTube download UI anywhere in renderer/main media paths
  const renderer = read('app/renderer.js');
  assert.ok(!/Tải (video )?YouTube|YouTube.*Tải xuống/.test(renderer));
  assert.ok(renderer.includes('Tải cả kênh (TikTok'));
  const extracted = media.extractFromHtml(
    '{"playAddr":"https:\\/\\/cdn.example.com\\/v.mp4"}',
    'https://www.tiktok.com/@c/video/1');
  assert.strictEqual(extracted.length, 1);
  assert.strictEqual(extracted[0].kind, 'video');
});

test('media queue: transitions, parallel, pause/cancel/retry',
  async () => {
    assert.strictEqual(media.queueTransition('queued', 'start'),
      'running');
    assert.strictEqual(media.queueTransition('done', 'retry'), '');
    assert.strictEqual(media.nextRunnable(
      [{ state: 'running' }, { state: 'queued' },
       { state: 'queued' }], 2).length, 1);
    const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'mdq-'));
    let release;
    const gate = new Promise((r) => { release = r; });
    const q = mediaDownload.createQueue({
      parallel: 1,
      downloadOne: async (it, signal) => {
        if (it.title === 'hang') {
          await Promise.race([gate, new Promise((_, rej) => {
            signal.addEventListener('abort', () => rej(
              Object.assign(new Error('paused'),
                { paused: true })));
          })]);
        }
        if (it.title === 'boom' && !it.retried) {
          it.retried = true;
          throw new Error('HTTP 500');
        }
        return { bytes: 10 };
      },
    });
    const a = q.add({ url: 'https://x.co/a.mp4', title: 'hang',
      dest: path.join(dir, 'a.mp4') });
    const b = q.add({ url: 'https://x.co/b.mp4', title: 'boom',
      dest: path.join(dir, 'b.mp4') });
    const yt = q.add({ url: 'https://youtu.be/abc',
      title: 'yt', dest: path.join(dir, 'y.mp4') });
    assert.strictEqual(yt.ok, false);
    await new Promise((r) => setTimeout(r, 30));
    assert.strictEqual(q.snapshot()
      .find((it) => it.id === a.id).state, 'running');
    q.act(a.id, 'pause');
    await new Promise((r) => setTimeout(r, 30));
    assert.strictEqual(q.snapshot()
      .find((it) => it.id === a.id).state, 'paused');
    // b ran after a paused, failed once
    await new Promise((r) => setTimeout(r, 30));
    assert.strictEqual(q.snapshot()
      .find((it) => it.id === b.id).state, 'failed');
    q.act(b.id, 'retry');
    await new Promise((r) => setTimeout(r, 30));
    assert.strictEqual(q.snapshot()
      .find((it) => it.id === b.id).state, 'done');
    q.act(a.id, 'cancel');
    assert.strictEqual(q.snapshot()
      .find((it) => it.id === a.id).state, 'cancelled');
    release();
    try { fs.rmSync(dir, { recursive: true, force: true, maxRetries: 10, retryDelay: 200 }); } catch {}
  });

test('media download: Range resume against local server',
  async () => {
    const body = Buffer.alloc(10000, 65);
    const seenRanges = [];
    const server = http.createServer((req, res) => {
      seenRanges.push(req.headers.range || '');
      const m = /bytes=(\d+)-/.exec(req.headers.range || '');
      if (m) {
        const from = Number(m[1]);
        res.writeHead(206, {
          'content-range': 'bytes ' + from + '-9999/10000',
          'content-type': 'video/mp4' });
        res.end(body.subarray(from));
      } else {
        res.writeHead(200, { 'content-length': body.length,
          'content-type': 'video/mp4' });
        res.end(body);
      }
    });
    await new Promise((r) => server.listen(0, '127.0.0.1', r));
    const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'mdr-'));
    try {
      const dest = path.join(dir, 'v.mp4');
      fs.writeFileSync(dest + '.part', body.subarray(0, 4000));
      const url = 'http://127.0.0.1:' + server.address().port
        + '/v.mp4';
      const r = await mediaDownload.downloadFile({ url, dest });
      assert.strictEqual(r.bytes, 10000);
      assert.deepStrictEqual(seenRanges, ['bytes=4000-']);
      assert.ok(fs.readFileSync(dest).equals(body));
      assert.ok(!fs.existsSync(dest + '.part'));
      await assert.rejects(() => mediaDownload.downloadFile({
        url: 'https://www.youtube.com/watch?v=x',
        dest: path.join(dir, 'y.mp4') }), /ghi nhận/);
    } finally {
      server.close();
      try { fs.rmSync(dir, { recursive: true, force: true, maxRetries: 10, retryDelay: 200 }); } catch {}
    }
  });

test('backup: encrypted round-trip incl partitions, wrong pass',
  async () => {
    const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'bk15-'));
    try {
      const zip = path.join(dir, 'b.zip');
      await backup.writeZip([
        { name: 'meta.json',
          data: Buffer.from('{"platform":"win32",'
            + '"includesPartitions":true}') },
        { name: 'museleha-config.json',
          data: Buffer.from('{"accounts":[]}') },
        { name: 'Partitions/acc01/Network/Cookies',
          data: Buffer.alloc(3000, 3) },
        { name: 'Partitions/app-x/Cookies',
          data: Buffer.alloc(1000, 4) },
      ], zip);
      const enc = path.join(dir, 'b.mleha');
      await backup.encryptFile(zip, enc, 'mat-khau-1915');
      assert.strictEqual(backup.isEncrypted(enc), true);
      const dec = path.join(dir, 'dec.zip');
      await backup.decryptFile(enc, dec, 'mat-khau-1915');
      const out = path.join(dir, 'out');
      fs.mkdirSync(out);
      const entries = await backup.extractZip(dec, out,
        (n) => n === 'meta.json'
          || n === 'museleha-config.json'
          || n.startsWith('Partitions/'));
      assert.strictEqual(entries.length, 4);
      assert.strictEqual(fs.statSync(path.join(
        out, 'Partitions/acc01/Network/Cookies')).size, 3000);
      await assert.rejects(() => backup.decryptFile(
        enc, path.join(dir, 'bad.zip'), 'sai'), /Sai mật khẩu/);
      assert.ok(!fs.existsSync(path.join(dir, 'bad.zip')));
      // main: passphrase mandatory, warning, partitions flushed
      const main = read('app/main.js');
      assert.ok(main.includes('Sao lưu bắt buộc đặt mật khẩu'));
      assert.ok(main.includes('không đăng nhập lại'));
      assert.ok(main.includes('flushAllSessions'));
      assert.ok(main.includes("walk(partitionsDir, 'Partitions')"));
      assert.ok(!main.includes('fs.copyFileSync(tmpZip, filePath)'));
    } finally {
      try { fs.rmSync(dir, { recursive: true, force: true, maxRetries: 10, retryDelay: 200 }); } catch {}
    }
  });

test('perf guards: lazy editor, tab lazy restore, script sizes',
  () => {
    const renderer = read('app/renderer.js');
    assert.ok(!read('app/index.html').includes('page-editor'));
    assert.ok(!read('app/index.html').includes('wireguard'));
    assert.ok(!read('app/index.html').includes('pin-lock'));
    for (const f of fs.readdirSync(appDir)) {
      if (f.endsWith('.js')) {
        const size = fs.statSync(path.join(appDir, f)).size;
        assert.ok(size < 400 * 1024, f + ' ' + size);
      }
    }
    assert.ok(pageEditor.scriptBytes() < 24 * 1024);
  });
