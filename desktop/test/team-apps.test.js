'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
const test = require('node:test');
const assert = require('node:assert');
const teamBus = require('../app/team-bus');
const apps = require('../app/apps');

test('pipeline steps Làm/Kiểm per round then Chốt', () => {
  assert.deepStrictEqual(teamBus.pipelineSteps(2), [
    { step: 'lam', round: 1 }, { step: 'kiem', round: 1 },
    { step: 'lam', round: 2 }, { step: 'kiem', round: 2 },
    { step: 'chot', round: 2 },
  ]);
});

test('files attached per step', () => {
  const files = { input: ['i'], output: ['o'], review: ['r'], final: ['f'] };
  assert.deepStrictEqual(teamBus.filesForStep('lam', 1, files), ['i']);
  assert.deepStrictEqual(teamBus.filesForStep('kiem', 1, files), ['i', 'o']);
  assert.deepStrictEqual(teamBus.filesForStep('lam', 2, files), ['i', 'o', 'r']);
  assert.deepStrictEqual(teamBus.filesForStep('chot', 2, files), ['i', 'o', 'r']);
});

test('ownership + merge checklist', () => {
  const wf = { ownership: { lam: 'src/a.js\nsrc/b.js', kiem: 'test/a.test.js', chot: '' } };
  assert.match(teamBus.ownershipText(wf), /src\/a\.js/);
  assert.match(teamBus.mergeChecklist(wf), /test\/a\.test\.js/);
});

test('workspace folder name is safe', () => {
  assert.strictEqual(teamBus.safeFolderName('Đội Muse: Việc #1', 'wfabcdef12'),
    'Doi-Muse-Viec-1-abcdef12');
});

test('dedupe files by hash', () => {
  const files = [{ name: 'a', hash: 'h', size: 1 }, { name: 'a', hash: 'h', size: 1 },
    { name: 'b', hash: 'x', size: 2 }];
  assert.strictEqual(teamBus.dedupeFiles(files).length, 2);
});

test('app presets cover the catalog', () => {
  const keys = apps.PRESETS.map((p) => p.key);
  for (const k of ['facebook', 'zalo', 'gmail', 'meta-ai', 'chatgpt', 'gemini',
    'youtube', 'tiktok', 'github', 'drive', 'whatsapp', 'telegram']) {
    assert.ok(keys.includes(k), k);
  }
});

test('preset and custom app normalization', () => {
  const preset = apps.normalizeApp({ preset: 'zalo' }, 1, 'x1');
  assert.strictEqual(preset.ok, true);
  assert.strictEqual(preset.app.url, 'https://chat.zalo.me/');
  assert.strictEqual(preset.app.accounts.length, 1);
  const custom = apps.normalizeApp({ name: 'Nội bộ', url: 'example.com/app' }, 1, 'x2');
  assert.strictEqual(custom.app.url, 'https://example.com/app');
  assert.match(custom.app.icon, /favicons/);
  assert.strictEqual(apps.normalizeApp({ name: '', url: '' }).ok, false);
  assert.strictEqual(apps.partitionOf('app1', 'a1'), 'persist:app-app1-a1');
});
