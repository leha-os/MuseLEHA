'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
const { test } = require('node:test');
const assert = require('node:assert');
const R = require('../app/state-recovery');
const L = require('../app/library-model');
const T = require('../app/team-model');

test('pickActiveSlot never returns 0 while created accounts exist', () => {
  const accounts = [
    { slot: 1, created: true, lastOpened: 10 },
    { slot: 2, created: true, lastOpened: 99 },
    { slot: 3, created: false, lastOpened: 999 },
  ];
  assert.strictEqual(R.pickActiveSlot(accounts, 0), 2);
  assert.strictEqual(R.pickActiveSlot(accounts, 1), 1);
  assert.strictEqual(R.pickActiveSlot(accounts, 3), 2); // stale slot
  assert.strictEqual(R.pickActiveSlot([], 0), 0);
});

test('shouldShowEmpty only for a genuinely empty workspace', () => {
  assert.strictEqual(R.shouldShowEmpty([{ created: true }], []), false);
  assert.strictEqual(R.shouldShowEmpty([], [{ accounts: [{ id: 'a' }] }]), false);
  assert.strictEqual(R.shouldShowEmpty([{ created: false }], []), true);
});

test('sanitizeTabs dedupes ids, fixes blank urls, valid active', () => {
  const out = R.sanitizeTabs([
    { id: 'a', url: 'about:blank' },
    { id: 'a', url: 'https://muse.ai/thread/1' },
    { id: '', url: 'javascript:alert(1)' },
    null,
  ], 'missing', 'https://muse.ai/', () => 'gen');
  assert.strictEqual(out.tabs.length, 3);
  assert.strictEqual(new Set(out.tabs.map((t) => t.id)).size, 3);
  assert.ok(out.tabs.every((t) => t.url.startsWith('https://')));
  assert.strictEqual(out.activeId, out.tabs[0].id);
  assert.strictEqual(R.sanitizeTabs([], '', 'https://x.example/').tabs.length, 1);
});

test('mergeAccountLists never loses created accounts or tabs', () => {
  const merged = R.mergeAccountLists(
    [{ slot: 1, created: false, name: '', tabs: [] }],
    [{ slot: 1, created: true, name: 'Muse 1', lastOpened: 5,
       tabs: [{ id: 't1', url: 'https://muse.ai/' }], activeTabId: 't1' },
     { slot: 2, created: true, name: 'Muse 2', tabs: [] }]);
  assert.strictEqual(merged.length, 2);
  assert.strictEqual(merged[0].created, true);
  assert.strictEqual(merged[0].name, 'Muse 1');
  assert.strictEqual(merged[0].tabs.length, 1);
});

test('library tabs/search/tags/diff', () => {
  const items = [
    { type: 'note', title: 'Kiến thức A', tags: 'thương hiệu, code' },
    { type: 'style', title: 'Giọng B', tags: 'thương hiệu' },
    { type: 'pdf', title: 'File C', path: '/tmp/c.pdf', tags: '' },
  ];
  assert.deepStrictEqual(L.counts(items),
    { all: 3, knowledge: 1, style: 1, file: 1 });
  assert.strictEqual(L.filterItems(items, { tab: 'knowledge' }).length, 1);
  assert.strictEqual(L.filterItems(items, { query: 'kien thuc' }).length, 1);
  assert.strictEqual(L.filterItems(items, { tag: 'thương hiệu' }).length, 2);
  assert.deepStrictEqual(L.allTags(items), ['code', 'thương hiệu']);
  const d = L.diffSummary([...items, { type: 'note', title: 'Mới' }], items);
  assert.strictEqual(d.added, 1);
});

test('team presence/message/threads', () => {
  assert.strictEqual(T.presenceOf({ loading: true }), 'typing');
  assert.strictEqual(T.presenceOf({ working: true }), 'working');
  assert.strictEqual(T.presenceOf({ warm: true }), 'online');
  assert.strictEqual(T.presenceOf({}), 'idle');
  const m = T.normalizeMessage({ text: 'hi', kind: 'product',
    status: 'awaiting-approval', files: [{ name: 'a.png' }] });
  assert.strictEqual(m.files[0].image, true);
  assert.strictEqual(T.needsApproval(m), true);
  const threads = T.threadsOf([
    { threadId: 'direct', time: 1 }, { threadId: 'wf:1', time: 2,
      threadLabel: 'WF', status: 'awaiting-approval' }]);
  assert.strictEqual(threads[0].id, 'wf:1');
  assert.strictEqual(threads[0].pending, 1);
});

test('reload regression: state push with activeSlot=0 keeps account, tabs, no empty state', () => {
  const accounts = [
    { slot: 1, created: true, name: 'Muse 1', lastOpenedAt: 100,
      tabs: [{ id: 't1', url: 'https://muse.ai/chat/abc' },
             { id: 't2', url: 'https://muse.ai/chat/def' }],
      activeTabId: 't2' },
    { slot: 2, created: true, name: 'Muse 2', lastOpenedAt: 50,
      tabs: [{ id: 't3', url: 'https://muse.ai/' }], activeTabId: 't3' },
  ];
  // Simulate the video: reload happened, a state push arrived with
  // activeSlot reset to 0 while left-bar accounts stayed intact.
  const fixed = R.repairActiveState({ accounts, apps: [], activeSlot: 0 });
  assert.equal(fixed.activeSlot, 1);
  assert.equal(fixed.showEmpty, false);
  assert.equal(fixed.tabsVisible, true);
  assert.equal(fixed.repaired, true);
  // Tabs of the restored account are untouched by the repair.
  const ts = R.sanitizeTabs(accounts[0].tabs, accounts[0].activeTabId,
    'https://muse.ai/');
  assert.deepEqual(ts.tabs.map((t) => t.id), ['t1', 't2']);
  assert.equal(ts.activeId, 't2');
  // A valid active account is preserved exactly (Ctrl+R same path).
  const kept = R.repairActiveState({ accounts, apps: [], activeSlot: 2 });
  assert.equal(kept.activeSlot, 2);
  assert.equal(kept.repaired, false);
  assert.equal(kept.showEmpty, false);
  // Truly empty workspace still shows Add-account.
  const empty = R.repairActiveState({ accounts: [], apps: [], activeSlot: 0 });
  assert.equal(empty.activeSlot, 0);
  assert.equal(empty.showEmpty, true);
  assert.equal(empty.tabsVisible, false);
});
