'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
const test = require('node:test');
const assert = require('node:assert');
const { resolveFilename, dedupeName, parseContentDisposition } = require('../app/filename');

test('domain name from server is never used, mime ext inferred', () => {
  const r = resolveFilename({ electronName: 'muse.ai', url: 'https://muse.ai/download/abc123',
    mime: 'application/pdf', now: new Date(2026, 11, 21, 22, 0, 0) });
  assert.ok(!/^muse\.ai$/i.test(r.filename));
  assert.ok(r.filename.endsWith('.pdf'), r.filename);
});
test('mangled MUmuse.aimuse.ai rejected', () => {
  const r = resolveFilename({ electronName: 'MUmuse.aimuse.ai', url: 'https://muse.ai/x',
    mime: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
    now: new Date(2026, 11, 21, 22, 0, 0) });
  assert.ok(r.filename.endsWith('.xlsx'), r.filename);
  assert.ok(!/muse\.ai/i.test(r.filename));
});
test('content-disposition filename* utf8 wins and keeps extension', () => {
  const r = resolveFilename({
    contentDisposition: "attachment; filename*=UTF-8''B%C3%A1o%20c%C3%A1o%20th%C3%A1ng%2012.xlsx",
    electronName: 'muse.ai', url: 'https://muse.ai/download/1',
    mime: 'application/octet-stream' });
  assert.strictEqual(r.filename, 'Báo cáo tháng 12.xlsx');
});
test('content-disposition quoted filename', () => {
  assert.strictEqual(parseContentDisposition('attachment; filename="ke-hoach.pdf"'), 'ke-hoach.pdf');
  const r = resolveFilename({ contentDisposition: 'attachment; filename="ke-hoach.pdf"',
    url: 'https://muse.ai/d/9', mime: 'application/pdf' });
  assert.strictEqual(r.filename, 'ke-hoach.pdf');
});
test('suggested download-attr name used over URL segment', () => {
  const r = resolveFilename({ suggested: 'Bang-gia-2026.pdf',
    url: 'https://muse.ai/files/9f8e7d', mime: 'application/pdf' });
  assert.strictEqual(r.filename, 'Bang-gia-2026.pdf');
});
test('extensionless name gains mime extension', () => {
  const r = resolveFilename({ suggested: 'bao-cao', url: 'https://muse.ai/f/1',
    mime: 'application/vnd.openxmlformats-officedocument.wordprocessingml.document' });
  assert.strictEqual(r.filename, 'bao-cao.docx');
});
test('url filename decoded, query stripped', () => {
  const r = resolveFilename({ url: 'https://muse.ai/files/H%C3%ACnh%20%E1%BA%A3nh%201.png?sig=abc',
    mime: 'image/png' });
  assert.strictEqual(r.filename, 'Hình ảnh 1.png');
});
test('signed url filename query param', () => {
  const r = resolveFilename({ url: 'https://cdn.example.com/get?filename=hop-dong.pdf&sig=x',
    mime: 'application/pdf' });
  assert.strictEqual(r.filename, 'hop-dong.pdf');
});
test('generic download name replaced with stamped name + ext', () => {
  const r = resolveFilename({ electronName: 'download', url: 'https://muse.ai/download',
    mime: 'application/zip', now: new Date(2026, 11, 21, 22, 5, 9) });
  assert.strictEqual(r.filename, 'Muse-file-20261221-220509.zip');
});
test('html error page flagged when pdf expected', () => {
  const r = resolveFilename({ suggested: 'bao-cao.pdf', url: 'https://muse.ai/f/1',
    mime: 'text/html; charset=utf-8' });
  assert.strictEqual(r.htmlErrorPage, true);
  assert.strictEqual(r.filename, 'bao-cao.pdf');
});
test('real html file not flagged', () => {
  const r = resolveFilename({ suggested: 'trang.html', url: 'https://muse.ai/f/trang.html',
    mime: 'text/html' });
  assert.strictEqual(r.htmlErrorPage, false);
  assert.strictEqual(r.filename, 'trang.html');
});
test('illegal windows chars sanitized, extension preserved', () => {
  const r = resolveFilename({ suggested: 'a/b:c*d?e"f<g>h|i.pdf',
    url: 'https://muse.ai/f/1', mime: 'application/pdf' });
  assert.ok(r.filename.endsWith('.pdf'));
  assert.ok(!/[<>:"/\\|?*]/.test(r.filename), r.filename);
});
test('dedupe inserts (1) before extension', () => {
  const existing = new Set(['bao-cao.pdf', 'bao-cao (1).pdf']);
  assert.strictEqual(dedupeName('bao-cao.pdf', (n) => existing.has(n)), 'bao-cao (2).pdf');
  assert.strictEqual(dedupeName('moi.xlsx', () => false), 'moi.xlsx');
  assert.strictEqual(dedupeName('archive.tar.gz', (n) => n === 'archive.tar.gz'),
    'archive.tar (1).gz');
});
test('long name capped keeping extension', () => {
  const r = resolveFilename({ suggested: 'x'.repeat(300) + '.pdf',
    url: 'https://muse.ai/f/1', mime: 'application/pdf' });
  assert.ok(r.filename.length <= 160, String(r.filename.length));
  assert.ok(r.filename.endsWith('.pdf'));
});
