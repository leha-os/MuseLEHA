'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
const test = require('node:test');
const assert = require('node:assert');
const fs = require('fs');
const os = require('os');
const path = require('path');
const backup = require('../app/backup');

test('zip + MLEHA1 encrypt/decrypt roundtrip, wrong password fails', async () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'mleha-test-'));
  const srcFile = path.join(dir, 'Cookies');
  fs.writeFileSync(srcFile, Buffer.alloc(5000, 7));
  const zipPath = path.join(dir, 'b.zip');
  const res = await backup.writeZip([
    { name: 'meta.json', data: Buffer.from('{"platform":"win32"}') },
    { name: 'Partitions/museleha-acc01/Cookies', filePath: srcFile },
  ], zipPath);
  assert.strictEqual(res.files, 2);

  const encPath = path.join(dir, 'b.mleha');
  await backup.encryptFile(zipPath, encPath, 'mat-khau-test');
  assert.strictEqual(backup.isEncrypted(encPath), true);
  assert.strictEqual(backup.isEncrypted(zipPath), false);

  const decPath = path.join(dir, 'b-dec.zip');
  await backup.decryptFile(encPath, decPath, 'mat-khau-test');
  assert.ok(fs.readFileSync(decPath).equals(fs.readFileSync(zipPath)));

  await assert.rejects(
    () => backup.decryptFile(encPath, path.join(dir, 'bad.zip'), 'sai-mat-khau'),
    /Sai mật khẩu/);
  assert.strictEqual(fs.existsSync(path.join(dir, 'bad.zip')), false);

  const outDir = path.join(dir, 'out');
  fs.mkdirSync(outDir);
  const entries = await backup.extractZip(decPath, outDir,
    (n) => n === 'meta.json' || n.startsWith('Partitions/'));
  assert.strictEqual(entries.length, 2);
  assert.strictEqual(fs.statSync(path.join(outDir, 'Partitions/museleha-acc01/Cookies')).size, 5000);
  try { fs.rmSync(dir, { recursive: true, force: true, maxRetries: 10, retryDelay: 200 }); } catch {}
});

test('path traversal guard', async () => {
  assert.strictEqual(backup.isSafeEntryName('../evil.txt'), false);
  assert.strictEqual(backup.isSafeEntryName('/abs.txt'), false);
  assert.strictEqual(backup.isSafeEntryName('C:\\evil.txt'), false);
  assert.strictEqual(backup.isSafeEntryName('Partitions/museleha-acc01/Cookies'), true);
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'mleha-test-'));
  const zipPath = path.join(dir, 'evil.zip');
  await backup.writeZip([{ name: '../evil.txt', data: Buffer.from('x') }], zipPath);
  await assert.rejects(() => backup.extractZip(zipPath, dir), /không an toàn/);
  try { fs.rmSync(dir, { recursive: true, force: true, maxRetries: 10, retryDelay: 200 }); } catch {}
});
