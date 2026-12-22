'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
const test = require('node:test');
const assert = require('node:assert');
const TabTitle = require('../app/tab-title');

test('generic page titles are not chat names', () => {
  assert.strictEqual(TabTitle.chatName('Chat — Muse 3', 'Muse 3'), '');
  assert.strictEqual(TabTitle.chatName('Muse', 'Muse 3'), '');
  assert.strictEqual(TabTitle.chatName('New chat', 'Muse 3'), '');
  assert.strictEqual(TabTitle.chatName('Muse 3', 'Muse 3'), '');
});

test('real chat names are cleaned', () => {
  assert.strictEqual(TabTitle.chatName('ZaLEHA — Muse', 'Muse 3'), 'ZaLEHA');
  assert.strictEqual(TabTitle.chatName('  MuseLEHA  ', 'Muse 3'), 'MuseLEHA');
  assert.strictEqual(TabTitle.chatName('Chat — TGROUP final', 'Muse 3'), 'TGROUP final');
});

test('thread key is stable per thread', () => {
  assert.strictEqual(
    TabTitle.threadKey('https://muse.ai/thread/4732245c-41c2-4b47-8a34-9682f5c96efb?x=1'),
    'thread:4732245c-41c2-4b47-8a34-9682f5c96efb');
  assert.strictEqual(TabTitle.threadKey('https://muse.ai/'), 'url:https://muse.ai/');
  assert.strictEqual(TabTitle.threadKey('not a url'), '');
});

test('custom name wins, automatic name is the default', () => {
  const tab = { autoTitle: 'ZaLEHA', customTitle: '' };
  assert.strictEqual(TabTitle.displayName(tab, 'Muse 3'), 'ZaLEHA');
  tab.customTitle = 'Việc gấp';
  assert.strictEqual(TabTitle.displayName(tab, 'Muse 3'), 'Việc gấp');
});

test('fallback is the account name, duplicates are numbered', () => {
  assert.strictEqual(TabTitle.displayName({}, 'Muse 3'), 'Muse 3');
  const tab = { autoTitle: 'ZaLEHA', customTitle: '' };
  assert.strictEqual(TabTitle.displayName(tab, 'Muse 3', 1), 'ZaLEHA');
  assert.strictEqual(TabTitle.displayName(tab, 'Muse 3', 2), 'ZaLEHA · 2');
  assert.strictEqual(TabTitle.displayName(tab, 'Muse 3', 3), 'ZaLEHA · 3');
});
