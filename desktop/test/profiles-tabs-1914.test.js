'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/** 1.9.14 Hồ sơ hierarchy + tabs within an account. */
const test = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const path = require('node:path');
const Profiles = require('../app/profiles');
const Sandbox = require('../app/sandbox');

const root = path.join(__dirname, '..', '..');
const read = (rel) => fs.readFileSync(path.join(root, rel), 'utf8');
let n = 0;
const makeId = () => 'id' + (++n);

test('migration: legacy accounts land in Mặc định, zero change', () => {
  const custom = Sandbox.mergeSandbox(Sandbox.defaultSandbox(),
    { adblock: true, uaPreset: 'firefox-pc' });
  const legacy = [
    { slot: 1, created: true, name: 'A',
      settings: { sandbox: Sandbox.defaultSandbox() } },
    { slot: 2, created: true, name: 'B',
      settings: { sandbox: custom } },
    { slot: 3, created: true, name: 'C', settings: {} },
  ];
  const { profiles, accounts } = Profiles.migrateAll(legacy, null);
  assert.strictEqual(profiles.length, 1);
  assert.strictEqual(profiles[0].name, 'Mặc định');
  for (const a of accounts) assert.strictEqual(a.profileId, 'default');
  // Default-sandbox account inherits; custom keeps Riêng override.
  assert.strictEqual(accounts[0].settings.sandboxOverride, false);
  assert.strictEqual(accounts[1].settings.sandboxOverride, true);
  assert.strictEqual(accounts[2].settings.sandboxOverride, false);
  // Effective config identical to pre-migration for every account.
  assert.deepStrictEqual(
    Profiles.effectiveSandbox(accounts[0], profiles),
    Sandbox.defaultSandbox());
  assert.deepStrictEqual(
    Profiles.effectiveSandbox(accounts[1], profiles), custom);
  assert.strictEqual(Profiles.sandboxSource(accounts[0]),
    'Theo hồ sơ');
  assert.strictEqual(Profiles.sandboxSource(accounts[1]), 'Riêng');
});

test('inheritance: profile vs override vs global default', () => {
  let profiles = Profiles.normalizeProfiles(null);
  const created = Profiles.createProfile(profiles, 'Khách A', makeId);
  assert.ok(created.ok);
  profiles = created.profiles;
  const pid = created.profile.id;
  const set = Profiles.setProfileSandbox(profiles, pid,
    { adblock: true, uaPreset: 'chrome-pc',
      proxy: { enabled: true, type: 'http', host: 'p.example.com',
        port: 8080 } });
  assert.ok(set.ok);
  profiles = set.profiles;
  const inherit = { slot: 1, profileId: pid,
    settings: { sandbox: Sandbox.defaultSandbox(),
      sandboxOverride: false } };
  const own = { slot: 2, profileId: pid,
    settings: { sandbox: Sandbox.mergeSandbox(
        Sandbox.defaultSandbox(), { darkPages: true }),
      sandboxOverride: true } };
  const effInherit = Profiles.effectiveSandbox(inherit, profiles);
  assert.strictEqual(effInherit.adblock, true);
  assert.strictEqual(effInherit.uaPreset, 'chrome-pc');
  assert.strictEqual(effInherit.proxy.host, 'p.example.com');
  const effOwn = Profiles.effectiveSandbox(own, profiles);
  assert.strictEqual(effOwn.darkPages, true);
  assert.strictEqual(effOwn.adblock, false);
  assert.strictEqual(effOwn.proxy.enabled, false);
  // Unknown profile falls back to Mặc định (global default).
  const orphan = { slot: 3, profileId: 'gone',
    settings: { sandboxOverride: false } };
  assert.deepStrictEqual(Profiles.effectiveSandbox(orphan, profiles),
    Sandbox.defaultSandbox());
  // Invalid profile proxy is rejected, nothing mutated.
  const bad = Profiles.setProfileSandbox(profiles, pid,
    { proxy: { enabled: true, host: '', port: 0 } });
  assert.strictEqual(bad.ok, false);
  assert.deepStrictEqual(bad.profiles, profiles);
});

test('create/rename/delete profile; delete reassigns, never deletes', () => {
  let profiles = Profiles.normalizeProfiles(null);
  assert.strictEqual(
    Profiles.createProfile(profiles, '  ', makeId).ok, false);
  const c1 = Profiles.createProfile(profiles, 'Nhóm 1', makeId);
  profiles = c1.profiles;
  assert.strictEqual(
    Profiles.createProfile(profiles, 'nhóm 1', makeId).ok, false);
  const renamed = Profiles.renameProfile(profiles, c1.profile.id,
    'Nhóm Một');
  assert.ok(renamed.ok);
  profiles = renamed.profiles;
  assert.strictEqual(Profiles.profileById(profiles, c1.profile.id).name,
    'Nhóm Một');
  const accounts = [
    { slot: 1, created: true, profileId: c1.profile.id, settings: {} },
    { slot: 2, created: true, profileId: c1.profile.id, settings: {} },
    { slot: 3, created: true, profileId: 'default', settings: {} },
  ];
  const del = Profiles.deleteProfile(profiles, accounts,
    c1.profile.id);
  assert.ok(del.ok);
  assert.strictEqual(del.moved, 2);
  assert.strictEqual(del.accounts.length, 3); // none deleted
  assert.ok(del.accounts.every((a) => a.profileId === 'default'));
  assert.strictEqual(del.profiles.length, 1);
  // Default profile cannot be deleted.
  assert.strictEqual(
    Profiles.deleteProfile(del.profiles, del.accounts, 'default').ok,
    false);
  // Move account between profiles.
  const c2 = Profiles.createProfile(del.profiles, 'Nhóm 2', makeId);
  const mv = Profiles.moveAccount(del.accounts, c2.profiles, 3,
    c2.profile.id);
  assert.ok(mv.ok);
  assert.strictEqual(mv.accounts[2].profileId, c2.profile.id);
  assert.strictEqual(
    Profiles.moveAccount(del.accounts, c2.profiles, 3, 'nope').ok,
    false);
});

test('strip grouping logic: profile order, headers, counts', () => {
  let profiles = Profiles.normalizeProfiles(null);
  const c = Profiles.createProfile(profiles, 'Khách B', makeId);
  profiles = c.profiles;
  const accounts = [
    { slot: 1, created: true, profileId: c.profile.id, settings: {} },
    { slot: 2, created: true, profileId: 'default', settings: {} },
    { slot: 3, created: true, profileId: c.profile.id, settings: {} },
    { slot: 4, created: true, profileId: 'gone', settings: {} },
  ];
  const groups = Profiles.groupAccounts(accounts, profiles);
  assert.strictEqual(groups.length, 2);
  assert.strictEqual(groups[0].profile.name, 'Mặc định');
  assert.deepStrictEqual(groups[0].accounts.map((a) => a.slot),
    [2, 4]); // orphan falls into Mặc định, order preserved
  assert.deepStrictEqual(groups[1].accounts.map((a) => a.slot),
    [1, 3]);
  const counts = Profiles.accountCountByProfile(accounts, profiles);
  assert.strictEqual(counts.default, 2);
  assert.strictEqual(counts[c.profile.id], 2);
});

test('tabs: add/switch/close/cap/persist/restore lazy', () => {
  let state = Profiles.restoreTabs(null, 'https://muse.ai/', makeId);
  assert.strictEqual(state.tabs.length, 1);
  assert.strictEqual(state.tabs[0].loaded, true);
  for (let i = 0; i < 7; i++) {
    const r = Profiles.addTab(state, 'https://muse.ai/' + i, makeId);
    assert.ok(r.ok);
    state = { tabs: r.tabs, activeId: r.activeId };
  }
  assert.strictEqual(state.tabs.length, 8);
  const capped = Profiles.addTab(state, 'https://muse.ai/x', makeId);
  assert.strictEqual(capped.ok, false);
  assert.match(capped.error, /8 thẻ/);
  assert.strictEqual(capped.tabs.length, 8);
  // Persist + restore: only active tab loaded (lazy).
  const persisted = Profiles.persistTabs(state);
  assert.strictEqual(persisted.tabs.length, 8);
  assert.ok(!('loaded' in persisted.tabs[0]));
  const restored = Profiles.restoreTabs(persisted,
    'https://muse.ai/', makeId);
  assert.strictEqual(restored.activeId, state.activeId);
  assert.strictEqual(restored.tabs.filter((t) => t.loaded).length, 1);
  assert.strictEqual(
    restored.tabs.find((t) => t.loaded).id, restored.activeId);
  // Switch loads the lazy tab, keeps others unloaded.
  const bg = restored.tabs.find((t) => !t.loaded);
  const sw = Profiles.switchTab(restored, bg.id);
  assert.ok(sw.ok);
  assert.strictEqual(sw.activeId, bg.id);
  assert.strictEqual(sw.tabs.find((t) => t.id === bg.id).loaded, true);
  assert.strictEqual(sw.tabs.filter((t) => t.loaded).length, 2);
  // Close active -> neighbour becomes active and loaded.
  const cl = Profiles.closeTab(
    { tabs: sw.tabs, activeId: sw.activeId }, bg.id, makeId);
  assert.ok(cl.ok);
  assert.strictEqual(cl.tabs.length, 7);
  assert.ok(cl.tabs.some((t) => t.id === cl.activeId));
  assert.strictEqual(
    cl.tabs.find((t) => t.id === cl.activeId).loaded, true);
  // Closing the last tab yields one fresh home tab.
  let single = Profiles.restoreTabs(
    { tabs: [{ id: 'only', url: 'https://muse.ai/' }],
      activeTabId: 'only' }, 'https://muse.ai/', makeId);
  const last = Profiles.closeTab(single, 'only', makeId);
  assert.strictEqual(last.tabs.length, 1);
  assert.strictEqual(last.tabs[0].url, 'https://muse.ai/');
  // Over-cap persisted list is trimmed to 8, active kept.
  const many = { tabs: Array.from({ length: 12 }, (_, i) => ({
      id: 't' + i, url: 'https://muse.ai/' + i })),
    activeTabId: 't11' };
  const trimmed = Profiles.restoreTabs(many, 'https://muse.ai/',
    makeId);
  assert.strictEqual(trimmed.tabs.length, 8);
  assert.ok(trimmed.tabs.some((t) => t.id === 't11'));
  assert.strictEqual(trimmed.activeId, 't11');
  // Strip model: initial/title/active/canAdd.
  const model = Profiles.tabStripModel(state, 'Muse 1');
  assert.strictEqual(model.canAdd, false);
  assert.match(model.capMessage, /8 thẻ/);
  assert.strictEqual(model.tabs.filter((t) => t.active).length, 1);
  assert.ok(model.tabs.every((t) => t.initial && t.title));
});

test('wiring: main/renderer/preload carry profiles + tab cap', () => {
  const main = read('desktop/app/main.js');
  for (const needle of ["require('./profiles')",
      'profiles.effectiveSandbox', "'profile-create'",
      "'profile-delete'", "'profile-move-account'",
      "'profile-set-sandbox'", 'profiles.sanitizeAccountTabs']) {
    assert.ok(main.includes(needle), needle);
  }
  const renderer = read('desktop/app/renderer.js');
  for (const needle of ['Profiles.groupAccounts', 'profilesModal',
      'profileSandboxModal', 'Theo hồ sơ', 'Riêng',
      'MAX_TABS_PER_ACCOUNT', 'TAB_CAP_MESSAGE',
      'profile-group-head', "ev.type === 'tab-new-url'"]) {
    assert.ok(renderer.includes(needle), needle);
  }
  assert.ok(read('desktop/app/index.html')
    .includes('src="profiles.js"'));
  assert.ok(read('desktop/app/preload-ui.js')
    .includes('profileCreate'));
  assert.ok(main.includes('Mở trong thẻ mới'));
});

test('desktop version 1.9.15 + About date', () => {
  assert.strictEqual(
    JSON.parse(read('desktop/package.json')).version, '1.9.15');
  assert.ok(read('desktop/app/renderer.js').includes('<b>1.9.15</b>'));
  assert.ok(read('desktop/app/renderer.js')
    .includes('<b>27/12/2026</b>'));
});
