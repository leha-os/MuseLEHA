'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/**
 * Hồ sơ (sandbox profile) hierarchy + per-account tabs (1.9.14),
 * pure logic shared by main, renderer and tests.
 *
 * Hierarchy: Hồ sơ -> nhiều tài khoản -> nhiều tab.
 * Effective sandbox = account override (settings.sandboxOverride
 * === true) ?? profile sandbox ?? global default. Accounts in the
 * same profile share the profile sandbox defaults; different
 * profiles are fully separate (each account still keeps its own
 * partition/login — a profile only supplies shared defaults).
 *
 * Migration (zero behaviour change): pre-1.9.14 accounts land in
 * the default profile "Mặc định" whose sandbox is the global
 * default. An account whose stored sandbox differed from the
 * global default keeps it as an account override ("Riêng"); an
 * account that was at defaults inherits ("Theo hồ sơ"), which at
 * migration time resolves to exactly the same effective config.
 */
(function (root, factory) {
  const sandbox = (typeof module === 'object' && module.exports)
    ? require('./sandbox')
    : root.Sandbox;
  const api = factory(sandbox);
  if (typeof module === 'object' && module.exports) module.exports = api;
  else root.Profiles = api;
})(typeof self !== 'undefined' ? self : this, function (Sandbox) {
  const DEFAULT_PROFILE_ID = 'default';
  const DEFAULT_PROFILE_NAME = 'Mặc định';
  const MAX_TABS_PER_ACCOUNT = 8;
  const TAB_CAP_MESSAGE =
    'Đã đủ 8 thẻ cho tài khoản này. Đóng bớt thẻ rồi mở thẻ mới.';

  const str = (v, max) => String(v == null ? '' : v).slice(0, max);
  function cleanProfileName(name) {
    return str(name, 60).replace(/\s+/g, ' ').trim();
  }
  function defaultProfile() {
    return { id: DEFAULT_PROFILE_ID, name: DEFAULT_PROFILE_NAME,
      sandbox: Sandbox.defaultSandbox(), pinRecord: '',
      pinFailures: 0, pinLockedUntilMs: 0,
      wireguardEnc: '', wireguardName: '' };
  }
  function normalizeProfile(raw) {
    const r = (raw && typeof raw === 'object' && !Array.isArray(raw))
      ? raw : {};
    const id = str(r.id, 64).trim() || DEFAULT_PROFILE_ID;
    return {
      id,
      name: cleanProfileName(r.name)
        || (id === DEFAULT_PROFILE_ID ? DEFAULT_PROFILE_NAME : 'Hồ sơ'),
      sandbox: Sandbox.normalizeSandbox(r.sandbox),
      pinRecord: str(r.pinRecord, 300),
      pinFailures: Math.max(0, Math.floor(Number(r.pinFailures) || 0)),
      pinLockedUntilMs: Math.max(0, Number(r.pinLockedUntilMs) || 0),
      wireguardEnc: str(r.wireguardEnc, 100000),
      wireguardName: str(r.wireguardName, 120),
    };
  }
  /** Always >=1 profile, default first, ids deduped. */
  function normalizeProfiles(raw) {
    const out = [];
    const seen = new Set();
    for (const p of Array.isArray(raw) ? raw : []) {
      const n = normalizeProfile(p);
      if (seen.has(n.id)) continue;
      seen.add(n.id);
      out.push(n);
    }
    if (!seen.has(DEFAULT_PROFILE_ID)) out.unshift(defaultProfile());
    out.sort((a, b) => (a.id === DEFAULT_PROFILE_ID ? -1
      : b.id === DEFAULT_PROFILE_ID ? 1 : 0));
    return out;
  }
  function profileById(profiles, id) {
    const list = normalizeProfiles(profiles);
    return list.find((p) => p.id === id) || list[0];
  }
  function sandboxEquals(a, b) {
    return JSON.stringify(Sandbox.normalizeSandbox(a))
      === JSON.stringify(Sandbox.normalizeSandbox(b));
  }
  function isDefaultSandbox(raw) {
    return sandboxEquals(raw, Sandbox.defaultSandbox());
  }
  /**
   * Migrate/normalize one account's profile fields in place on a
   * copy. `hadSandbox` = the stored config carried a sandbox key
   * (pre-1.9.14); `hadOverrideFlag` = sandboxOverride was stored.
   */
  function migrateAccountProfile(account, profiles) {
    const a = { ...(account || {}) };
    const list = normalizeProfiles(profiles);
    if (!list.some((p) => p.id === a.profileId)) {
      a.profileId = DEFAULT_PROFILE_ID;
    }
    const settings = { ...((a.settings && typeof a.settings === 'object')
      ? a.settings : {}) };
    settings.sandbox = Sandbox.normalizeSandbox(settings.sandbox);
    if (typeof settings.sandboxOverride !== 'boolean') {
      // Legacy: custom sandbox becomes a private override so the
      // effective config is byte-identical after migration;
      // default sandbox inherits from the (default) profile.
      settings.sandboxOverride = !isDefaultSandbox(settings.sandbox);
    }
    a.settings = settings;
    return a;
  }
  function migrateAll(accounts, profiles) {
    const list = normalizeProfiles(profiles);
    return { profiles: list,
      accounts: (Array.isArray(accounts) ? accounts : [])
        .map((a) => migrateAccountProfile(a, list)) };
  }
  /** Effective sandbox: override ?? profile ?? global default. */
  function effectiveSandbox(account, profiles) {
    const a = account || {};
    const settings = a.settings || {};
    if (settings.sandboxOverride === true) {
      return Sandbox.normalizeSandbox(settings.sandbox);
    }
    const profile = profileById(profiles, a.profileId);
    if (profile) return Sandbox.normalizeSandbox(profile.sandbox);
    return Sandbox.defaultSandbox();
  }
  function sandboxSource(account) {
    return account && account.settings
      && account.settings.sandboxOverride === true
      ? 'Riêng' : 'Theo hồ sơ';
  }
  function createProfile(profiles, name, makeId) {
    const list = normalizeProfiles(profiles);
    const clean = cleanProfileName(name);
    if (!clean) return { ok: false, error: 'Chưa nhập tên hồ sơ.',
      profiles: list };
    if (list.some((p) => p.name.toLowerCase() === clean.toLowerCase())) {
      return { ok: false, error: 'Đã có hồ sơ tên này.', profiles: list };
    }
    let id = makeId ? String(makeId()) : 'p' + Date.now().toString(36);
    id = str(id, 64).trim() || 'p' + Date.now().toString(36);
    while (list.some((p) => p.id === id)) id += 'x';
    const profile = { id, name: clean,
      sandbox: Sandbox.defaultSandbox() };
    return { ok: true, profile, profiles: [...list, profile] };
  }
  function renameProfile(profiles, id, name) {
    const list = normalizeProfiles(profiles);
    const clean = cleanProfileName(name);
    if (!clean) return { ok: false, error: 'Chưa nhập tên hồ sơ.',
      profiles: list };
    if (!list.some((p) => p.id === id)) {
      return { ok: false, error: 'Không tìm thấy hồ sơ.', profiles: list };
    }
    if (list.some((p) => p.id !== id
        && p.name.toLowerCase() === clean.toLowerCase())) {
      return { ok: false, error: 'Đã có hồ sơ tên này.', profiles: list };
    }
    return { ok: true, profiles: list.map((p) =>
      p.id === id ? { ...p, name: clean } : p) };
  }
  /**
   * Delete a profile: its accounts move to the default profile,
   * accounts are NEVER deleted. Default profile cannot be deleted.
   */
  function deleteProfile(profiles, accounts, id) {
    const list = normalizeProfiles(profiles);
    const accs = (Array.isArray(accounts) ? accounts : [])
      .map((a) => migrateAccountProfile(a, list));
    if (id === DEFAULT_PROFILE_ID) {
      return { ok: false, error: 'Không xoá được hồ sơ Mặc định.',
        profiles: list, accounts: accs, moved: 0 };
    }
    if (!list.some((p) => p.id === id)) {
      return { ok: false, error: 'Không tìm thấy hồ sơ.',
        profiles: list, accounts: accs, moved: 0 };
    }
    let moved = 0;
    const nextAccounts = accs.map((a) => {
      if (a.profileId !== id) return a;
      moved++;
      return { ...a, profileId: DEFAULT_PROFILE_ID };
    });
    return { ok: true, moved,
      profiles: list.filter((p) => p.id !== id),
      accounts: nextAccounts };
  }
  function moveAccount(accounts, profiles, slot, profileId) {
    const list = normalizeProfiles(profiles);
    if (!list.some((p) => p.id === profileId)) {
      return { ok: false, error: 'Không tìm thấy hồ sơ.' };
    }
    let found = false;
    const next = (Array.isArray(accounts) ? accounts : []).map((a) => {
      if (Number(a.slot) !== Number(slot)) return a;
      found = true;
      return { ...migrateAccountProfile(a, list), profileId };
    });
    return found ? { ok: true, accounts: next }
      : { ok: false, error: 'Không tìm thấy tài khoản.' };
  }
  function setProfileSandbox(profiles, id, patch) {
    const list = normalizeProfiles(profiles);
    const profile = list.find((p) => p.id === id);
    if (!profile) return { ok: false, error: 'Không tìm thấy hồ sơ.',
      profiles: list };
    const merged = Sandbox.mergeSandbox(profile.sandbox, patch);
    const v = Sandbox.validateProxy(merged.proxy);
    if (!v.ok) return { ok: false, error: v.errors.join(' '),
      profiles: list };
    return { ok: true, sandbox: merged,
      profiles: list.map((p) => p.id === id
        ? { ...p, sandbox: merged } : p) };
  }
  /**
   * Strip/rail grouping: [{profile, accounts}] in profile order
   * (default first), account order preserved inside each group.
   * Empty groups are omitted unless keepEmpty.
   */
  function groupAccounts(accounts, profiles, opts) {
    const list = normalizeProfiles(profiles);
    const keepEmpty = !!(opts && opts.keepEmpty);
    const groups = list.map((profile) => ({ profile, accounts: [] }));
    const byId = new Map(groups.map((g) => [g.profile.id, g]));
    for (const raw of Array.isArray(accounts) ? accounts : []) {
      const a = migrateAccountProfile(raw, list);
      const g = byId.get(a.profileId) || groups[0];
      g.accounts.push(a);
    }
    return keepEmpty ? groups
      : groups.filter((g) => g.accounts.length);
  }
  function accountCountByProfile(accounts, profiles) {
    const counts = {};
    for (const g of groupAccounts(accounts, profiles,
      { keepEmpty: true })) counts[g.profile.id] = g.accounts.length;
    return counts;
  }

  /* ---- Tabs within one account (cap 8, lazy restore) ---- */
  function cleanTab(raw, fallbackUrl, makeId) {
    const t = (raw && typeof raw === 'object') ? raw : {};
    const url = /^https?:\/\//i.test(String(t.url || ''))
      ? String(t.url).slice(0, 2000)
      : (fallbackUrl || 'https://muse.ai/');
    return {
      id: str(t.id, 80) || (makeId ? String(makeId()) : 't1'),
      url,
      title: str(t.title, 200),
      autoTitle: str(t.autoTitle, 200),
      customTitle: str(t.customTitle, 120),
      favicon: str(t.favicon, 500),
      pinned: t.pinned === true,
      group: str(t.group, 40).replace(/\s+/g, ' ').trim(),
      incognito: t.incognito === true,
      // Lazy restore: only the active tab is loaded immediately;
      // background tabs load on first switch (saves RAM).
      loaded: t.loaded === true,
    };
  }
  /** Sanitize persisted tabs: dedupe, cap 8 (active kept), >=1. */
  function sanitizeAccountTabs(tabs, activeId, fallbackUrl, makeId) {
    const seen = new Set();
    let out = [];
    for (const raw of Array.isArray(tabs) ? tabs : []) {
      const t = cleanTab(raw, fallbackUrl, makeId);
      if (seen.has(t.id)) continue;
      seen.add(t.id);
      out.push(t);
    }
    if (out.length > MAX_TABS_PER_ACCOUNT) {
      const active = out.find((t) => t.id === activeId);
      out = out.slice(0, MAX_TABS_PER_ACCOUNT);
      if (active && !out.some((t) => t.id === active.id)) {
        out[MAX_TABS_PER_ACCOUNT - 1] = active;
      }
    }
    if (!out.length) {
      out = [cleanTab({}, fallbackUrl, makeId)];
    }
    const active = out.some((t) => t.id === activeId)
      ? activeId : out[0].id;
    // Restore is lazy: mark only the active tab loaded.
    out = out.map((t) => ({ ...t, loaded: t.id === active }));
    out.sort((a, b) => Number(b.pinned) - Number(a.pinned));
    return { tabs: out, activeId: active };
  }
  function addTab(state, url, makeId) {
    const ts = sanitizeAccountTabs(state && state.tabs,
      state && state.activeId, 'https://muse.ai/', makeId);
    if (ts.tabs.length >= MAX_TABS_PER_ACCOUNT) {
      return { ok: false, error: TAB_CAP_MESSAGE, ...ts };
    }
    const tab = cleanTab({ url: url || 'https://muse.ai/' },
      'https://muse.ai/', makeId);
    tab.loaded = true;
    const kept = (state.tabs || ts.tabs)
      .filter((t) => ts.tabs.some((x) => x.id === t.id));
    return { ok: true, tab,
      tabs: [...(kept.length ? kept : ts.tabs), tab],
      activeId: tab.id };
  }
  function switchTab(state, tabId) {
    const ts = sanitizeAccountTabs(state && state.tabs,
      state && state.activeId, 'https://muse.ai/');
    if (!ts.tabs.some((t) => t.id === tabId)) {
      return { ok: false, error: 'Không tìm thấy thẻ.', ...ts };
    }
    // First switch to a lazy tab loads it; others keep state.
    const tabs = (state.tabs || ts.tabs).map((t) =>
      t.id === tabId ? { ...t, loaded: true } : t)
      .filter((t) => ts.tabs.some((x) => x.id === t.id));
    return { ok: true, tabs: tabs.length ? tabs : ts.tabs,
      activeId: tabId };
  }
  function addIncognitoTab(state, url, makeId) {
    const r = addTab(state, url, makeId);
    if (r.ok && r.tab) {
      r.tab = { ...r.tab, incognito: true };
      r.tabs = r.tabs.map((t) => t.id === r.tab.id ? r.tab : t);
    }
    return r;
  }
  function setTabPinned(state, tabId, pinned) {
    const raw = (state && state.tabs) || [];
    if (!raw.some((t) => t.id === tabId)) {
      return { ok: false, error: 'Không tìm thấy thẻ.',
        tabs: raw, activeId: state && state.activeId };
    }
    const tabs = raw.map((t) => t.id === tabId
      ? { ...t, pinned: pinned === true } : t);
    tabs.sort((a, b) => Number(!!b.pinned) - Number(!!a.pinned));
    return { ok: true, tabs, activeId: state.activeId };
  }
  function setTabGroup(state, tabId, group) {
    const raw = (state && state.tabs) || [];
    if (!raw.some((t) => t.id === tabId)) {
      return { ok: false, error: 'Không tìm thấy thẻ.',
        tabs: raw, activeId: state && state.activeId };
    }
    const clean = str(group, 40).replace(/\s+/g, ' ').trim();
    return { ok: true, activeId: state.activeId,
      tabs: raw.map((t) => t.id === tabId ? { ...t, group: clean } : t) };
  }
  function closeTab(state, tabId, makeId) {
    const raw = (state && Array.isArray(state.tabs)) ? state.tabs : [];
    const idx = raw.findIndex((t) => t.id === tabId);
    if (idx < 0) {
      const ts = sanitizeAccountTabs(raw, state && state.activeId,
        'https://muse.ai/', makeId);
      return { ok: false, error: 'Không tìm thấy thẻ.', ...ts };
    }
    if (raw[idx].pinned) {
      return { ok: false,
        error: 'Thẻ đang ghim — bỏ ghim trước khi đóng.',
        tabs: raw, activeId: state.activeId };
    }
    let tabs = raw.filter((t) => t.id !== tabId);
    let activeId = state.activeId;
    if (!tabs.length) {
      const fresh = cleanTab({}, 'https://muse.ai/', makeId);
      fresh.loaded = true;
      tabs = [fresh];
      activeId = fresh.id;
    } else if (activeId === tabId) {
      activeId = tabs[Math.min(idx, tabs.length - 1)].id;
      tabs = tabs.map((t) => t.id === activeId
        ? { ...t, loaded: true } : t);
    }
    return { ok: true, tabs, activeId };
  }
  /** Persisted shape: id/url/titles only (loaded is runtime). */
  function persistTabs(state) {
    const ts = sanitizeAccountTabs(state && state.tabs,
      state && state.activeId, 'https://muse.ai/');
    return { activeTabId: ts.activeId,
      tabs: ts.tabs.filter((t) => !t.incognito)
        .map((t) => ({ id: t.id, url: t.url,
          title: t.title, autoTitle: t.autoTitle,
          customTitle: t.customTitle, pinned: !!t.pinned,
          group: t.group || '' })) };
  }
  function restoreTabs(persisted, fallbackUrl, makeId) {
    const p = persisted || {};
    return sanitizeAccountTabs(p.tabs, p.activeTabId || p.activeId,
      fallbackUrl, makeId);
  }
  /** Compact tab-strip model: initial/favicon, title, close, +. */
  function tabStripModel(state, accountName) {
    const ts = sanitizeAccountTabs(state && state.tabs,
      state && state.activeId, 'https://muse.ai/');
    return {
      canAdd: ts.tabs.length < MAX_TABS_PER_ACCOUNT,
      capMessage: ts.tabs.length >= MAX_TABS_PER_ACCOUNT
        ? TAB_CAP_MESSAGE : '',
      tabs: ts.tabs.map((t) => {
        const title = t.customTitle || t.autoTitle || t.title
          || accountName || 'Muse';
        return { id: t.id, title, active: t.id === ts.activeId,
          favicon: t.favicon || '',
          initial: title.trim().slice(0, 1).toUpperCase() || 'M',
          loaded: t.loaded === true, pinned: !!t.pinned,
          group: t.group || '', incognito: !!t.incognito };
      }),
    };
  }

  return { DEFAULT_PROFILE_ID, DEFAULT_PROFILE_NAME,
    MAX_TABS_PER_ACCOUNT, TAB_CAP_MESSAGE,
    cleanProfileName, defaultProfile, normalizeProfile,
    normalizeProfiles, profileById, sandboxEquals,
    isDefaultSandbox, migrateAccountProfile, migrateAll,
    effectiveSandbox, sandboxSource, createProfile, renameProfile,
    deleteProfile, moveAccount, setProfileSandbox, groupAccounts,
    accountCountByProfile, cleanTab, sanitizeAccountTabs, addTab,
    addIncognitoTab, setTabPinned, setTabGroup,
    switchTab, closeTab, persistTabs, restoreTabs, tabStripModel };
});
