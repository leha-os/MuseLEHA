'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
const test = require('node:test');
const assert = require('node:assert');
const fs = require('fs');
const path = require('path');
const { classifyDownloadUrl, driveIdOf } = require('../app/download-links');
const policy = require('../app/approve-policy');
const { resolveFilename } = require('../app/filename');
const { buildPageScript } = require('../app/page-script');
const read = (f) => fs.readFileSync(path.join(__dirname, '..', 'app', f), 'utf8');

test('Drive file links become direct background downloads (confirm=t)', () => {
  for (const url of [
    'https://drive.google.com/file/d/1AbC_dEf-1234567890/view?usp=drivesdk',
    'https://drive.google.com/open?id=1AbC_dEf-1234567890',
    'https://drive.google.com/uc?id=1AbC_dEf-1234567890&export=download',
  ]) {
    const hit = classifyDownloadUrl(url);
    assert.strictEqual(hit.kind, 'drive', url);
    assert.strictEqual(hit.driveId, '1AbC_dEf-1234567890');
    assert.strictEqual(hit.downloadUrl,
      'https://drive.usercontent.google.com/download' +
      '?id=1AbC_dEf-1234567890&export=download&confirm=t');
  }
  const uc = classifyDownloadUrl(
    'https://drive.usercontent.google.com/download?id=1AbC_dEf-1234567890&export=download&uuid=x1');
  assert.ok(uc.downloadUrl.includes('uuid=x1'));
  assert.ok(uc.downloadUrl.includes('confirm=t'));
  assert.strictEqual(driveIdOf('https://example.com/a.apk'), '');
});

test('Drive folders and ordinary pages are not downloads (1.9.7: Docs/Sheets/Slides export-download)', () => {
  assert.strictEqual(classifyDownloadUrl(
    'https://docs.google.com/document/d/1AbC_dEf-1234567890/edit').ext, 'docx');
  for (const url of [
    'https://drive.google.com/drive/folders/1AbC_dEf-1234567890',
    'https://drive.google.com/drive/u/0/folders/1AbC_dEf-1234567890',
    'https://drive.google.com/drive/my-drive',
    'https://example.com/article',
    'https://muse.ai/chat/abc',
    'javascript:alert(1)',
    'not a url',
  ]) assert.strictEqual(classifyDownloadUrl(url), null, url);
});

test('direct file and download-endpoint links download in place', () => {
  assert.strictEqual(classifyDownloadUrl(
    'https://cdn.example.com/MuseLEHA-1.9.1.apk?sig=1').kind, 'file');
  assert.strictEqual(classifyDownloadUrl(
    'https://example.com/files/bao-cao.pdf').ext, 'pdf');
  assert.strictEqual(classifyDownloadUrl(
    'https://muse.ai/download/abc123').kind, 'download-path');
});

test('original filename wins over Drive "view" and opaque ids', () => {
  // Page suggested the /view segment; Electron/CD carries the real name.
  assert.strictEqual(resolveFilename({
    suggested: 'view', electronName: 'MuseLEHA-1.9.1.apk',
    url: 'https://drive.usercontent.google.com/download?id=1AbC&export=download&confirm=t',
    mime: 'application/vnd.android.package-archive',
  }).filename, 'MuseLEHA-1.9.1.apk');
  // Link-text / download-attr name with extension wins.
  assert.strictEqual(resolveFilename({
    suggested: 'ZaLEHA-2.24.10.apk', electronName: 'download',
    url: 'https://drive.usercontent.google.com/download?id=1AbC&confirm=t',
    mime: 'application/octet-stream',
  }).filename, 'ZaLEHA-2.24.10.apk');
  // Content-Disposition beats everything.
  assert.strictEqual(resolveFilename({
    contentDisposition: 'attachment; filename="MuseLEHA Setup 1.9.1.exe"',
    suggested: 'view', electronName: 'x.exe',
    url: 'https://drive.usercontent.google.com/download?id=1AbC&confirm=t',
    mime: 'application/x-msdownload',
  }).filename, 'MuseLEHA Setup 1.9.1.exe');
});

test('auto-approve and silent default OFF, explicit opt-in kept', () => {
  assert.strictEqual(policy.normalizeAutoApproveMode(undefined), 'off');
  assert.strictEqual(policy.normalizeAutoApproveMode('bogus'), 'off');
  assert.strictEqual(policy.normalizeAutoApproveMode('except-payment'),
    'except-payment');
  assert.strictEqual(policy.normalizeAutoApproveSilent(undefined), false);
  assert.strictEqual(policy.normalizeAutoApproveSilent(true), true);
  const main = read('main.js');
  assert.ok(main.includes("autoApprove: 'off'"));
  assert.ok(main.includes('autoApproveSilent: false'));
  assert.ok(!main.includes('autoApproveSilent !== false'));
  assert.ok(!read('renderer.js').includes('autoApproveSilent !== false'));
});

test('silent approval hides dialog; non-silent does not', () => {
  const base = { label: 'Approve', context: 'Allow Muse to use this tool?',
    mode: 'except-payment', hasDialog: true };
  assert.deepStrictEqual(
    policy.approveDecision({ ...base, silent: true }),
    { action: 'click', hide: true, payment: false, irreversible: false });
  assert.deepStrictEqual(
    policy.approveDecision({ ...base, silent: false }),
    { action: 'click', hide: false, payment: false, irreversible: false });
  assert.strictEqual(policy.approveDecision(
    { ...base, mode: 'off', silent: true }).action, 'ignore');
});

test('payment prompts stay visible and are not clicked (except-payment)', () => {
  const pay = { label: 'Đồng ý', context: 'Thanh toán 499.000 ₫ bằng thẻ',
    silent: true, hasDialog: true };
  assert.deepStrictEqual(
    policy.approveDecision({ ...pay, mode: 'except-payment' }),
    { action: 'skip-payment', hide: false, payment: true, irreversible: false });
  // 1.9.7: even explicit "all" never clicks/hides payment.
  assert.deepStrictEqual(
    policy.approveDecision({ ...pay, mode: 'all' }),
    { action: 'skip-payment', hide: false, payment: true, irreversible: false });
});

test('weak/negative/chat-content buttons are never auto-clicked', () => {
  assert.strictEqual(policy.approveDecision({ label: 'OK', context: 'done',
    mode: 'all', silent: true, hasDialog: false }).action, 'ignore');
  assert.strictEqual(policy.approveDecision({ label: "Don't allow",
    context: 'permission', mode: 'all', silent: true,
    hasDialog: true }).action, 'ignore');
  assert.strictEqual(policy.approveDecision({ label: 'Approve',
    context: 'the report looks good', mode: 'all', silent: true,
    hasDialog: false }).action, 'ignore');
  assert.strictEqual(policy.approveDecision({ label: 'Approve once',
    context: 'permission request', mode: 'except-payment', silent: true,
    hasDialog: true }).action, 'click');
});

test('settings/general dialogs are never auto-approved (1.9.13)', () => {
  const base = { label: 'Cho phép', mode: 'except-payment',
    silent: true, hasDialog: true };
  // Muse Settings dialog: many buttons + settings wording.
  assert.strictEqual(policy.approveDecision({ ...base,
    context: 'Cài đặt Chung Tài khoản Cho phép thông báo',
    buttonCount: 12 }).action, 'ignore');
  // Form controls (switches/tabs/inputs) => not an approval prompt.
  assert.strictEqual(policy.approveDecision({ ...base,
    context: 'Allow notifications?', buttonCount: 3,
    hasFormControls: true }).action, 'ignore');
  // Small real permission prompt still approved.
  assert.strictEqual(policy.approveDecision({ ...base,
    context: 'Muse muốn chạy lệnh này?', buttonCount: 2 }).action,
    'click');
});

test('generated page script parses and wires click + silent approve', () => {
  const s = buildPageScript({ autoApprove: 'except-payment',
    autoApproveSilent: true, autoDownload: { on: true, types: ['documents'] } });
  // Regression: a stray '\n' inside the template literal once made
  // the whole injected script a SyntaxError (no automation at all).
  assert.doesNotThrow(() => new Function(s));
  assert.ok(s.includes("bridge('manual-download'"));
  assert.ok(s.includes('classifyDownloadUrl(a.href)'));
  assert.ok(s.includes('ev.preventDefault()'));
  assert.ok(s.includes("cfg().autoApproveSilent === true"));
  // Hide synchronously before clicking; no 600ms visible wait.
  const hideAt = s.indexOf('prev = hideDialog(container)');
  const clickAt = s.indexOf('btn.click()', hideAt);
  assert.ok(hideAt > 0 && clickAt > hideAt);
  assert.ok(!/setTimeout\(function \(\) \{\s*try \{ btn\.click/.test(s));
  // Fixed-position dialogs must not be skipped via offsetParent.
  assert.ok(!s.includes('btn.offsetParent === null'));
  // Approval scan runs in the MutationObserver microtask (pre-paint).
  assert.ok(s.includes('mutationLooksLikeDialog'));assert.ok(s.includes('lastApproveScan'));
  // A dialog the click failed to close is restored, not left invisible.
  assert.ok(s.includes('restoreDialog(container, prev)'));
});

test('main routes popups/navigation to background download, chip events', () => {
  const main = read('main.js');
  const popupAt = main.indexOf('wc.setWindowOpenHandler');
  assert.ok(main.indexOf('classifyDownloadUrl(url)', popupAt) <
    main.indexOf('identity.popupDecision(url', popupAt));
  assert.ok(main.includes("wc.on('will-navigate'"));
  assert.ok(main.includes('startBackgroundDownload(wc, url'));
  assert.ok(main.includes("session.defaultSession.on('will-download'"));
  assert.ok(main.includes("ev.type === 'manual-download'"));
  assert.ok(main.includes("action: 'clicked', label: ev.data.label"));
  // Downloaded installers are saved only, never auto-opened/run.
  const dl = main.slice(main.indexOf('function handleDownload'),
    main.indexOf('/* Drafts are keyed'));
  assert.ok(!dl.includes('openPath'));
  const renderer = read('renderer.js');
  assert.ok(renderer.includes("toast('Đã tự duyệt'"));
  // 1.9.7 silent download: no in-app download toast/chip.
  assert.ok(!renderer.includes("toast('Đang tải: ' + ev.filename"));
});
