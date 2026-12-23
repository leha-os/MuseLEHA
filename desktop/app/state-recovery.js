'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/**
 * State restore rules (1.8.9): accounts/tabs must never vanish and
 * the main page must never show the empty "add account" state while
 * created accounts exist. Pure logic shared by main, renderer, tests.
 */
(function (root, factory) {
  const api = factory();
  if (typeof module === 'object' && module.exports) module.exports = api;
  else root.StateRecovery = api;
})(typeof self !== 'undefined' ? self : this, function () {
  const createdAccounts = (accounts) =>
    (Array.isArray(accounts) ? accounts : []).filter((a) => a && a.created);

  /** Preferred slot if still created, else most recently opened. */
  function pickActiveSlot(accounts, preferred) {
    const created = createdAccounts(accounts);
    if (!created.length) return 0;
    const want = Number(preferred) || 0;
    if (created.some((a) => Number(a.slot) === want)) return want;
    return created.slice()
      .sort((x, y) => (y.lastOpened || 0) - (x.lastOpened || 0) ||
        Number(x.slot) - Number(y.slot))[0].slot;
  }

  function validTabUrl(url, fallback) {
    const u = String(url || '').trim();
    if (/^https?:\/\//i.test(u) && u !== 'about:blank') return u.slice(0, 2000);
    return fallback || 'https://muse.ai/';
  }

  /** Dedupe tab ids, drop junk urls, guarantee >=1 tab + valid active. */
  function sanitizeTabs(tabs, activeId, fallbackUrl, makeId) {
    const seen = new Set();
    const out = [];
    let n = 0;
    for (const t of Array.isArray(tabs) ? tabs : []) {
      if (!t || typeof t !== 'object') continue;
      let id = String(t.id || '').slice(0, 80);
      if (!id || seen.has(id)) {
        id = makeId ? makeId() : 't-recovered-' + (++n);
        while (seen.has(id)) id += 'x';
      }
      seen.add(id);
      out.push({ ...t, id, url: validTabUrl(t.url, fallbackUrl) });
      if (out.length >= 30) break;
    }
    if (!out.length) {
      out.push({ id: makeId ? makeId() : 't-recovered-1',
        url: validTabUrl('', fallbackUrl), autoTitle: '', customTitle: '' });
    }
    const active = out.some((t) => t.id === activeId) ? activeId : out[0].id;
    return { tabs: out, activeId: active };
  }

  /**
   * Union two account lists by slot; a created account in either
   * copy survives. Primary fields win, tabs are unioned by id so a
   * truncated/older restore can never drop accounts or tabs.
   */
  function mergeAccountLists(primary, backup) {
    const bySlot = new Map();
    for (const a of Array.isArray(backup) ? backup : []) {
      if (a && a.slot) bySlot.set(Number(a.slot), { ...a });
    }
    for (const a of Array.isArray(primary) ? primary : []) {
      if (!a || !a.slot) continue;
      const slot = Number(a.slot);
      const old = bySlot.get(slot);
      if (!old) { bySlot.set(slot, { ...a }); continue; }
      const merged = { ...old, ...a };
      if (!merged.created && old.created) {
        // Primary lost the created flag/name: keep the real account.
        merged.created = true;
        merged.name = old.name || merged.name;
        merged.lastUrl = merged.lastUrl || old.lastUrl;
      }
      const tabById = new Map();
      for (const t of [...(old.tabs || []), ...(a.tabs || [])]) {
        if (t && t.id) tabById.set(String(t.id), t);
      }
      merged.tabs = [...tabById.values()].slice(0, 30);
      if (!merged.tabs.some((t) => t.id === merged.activeTabId)) {
        merged.activeTabId = old.activeTabId || (merged.tabs[0] || {}).id || '';
      }
      merged.lastOpened = Math.max(a.lastOpened || 0, old.lastOpened || 0);
      bySlot.set(slot, merged);
    }
    return [...bySlot.values()].sort((x, y) => Number(x.slot) - Number(y.slot));
  }

  /** Empty state is only for a genuinely empty workspace. */
  function shouldShowEmpty(accounts, apps) {
    if (createdAccounts(accounts).length) return false;
    const appAccounts = (Array.isArray(apps) ? apps : [])
      .some((app) => app && Array.isArray(app.accounts) && app.accounts.length);
    return !appAccounts;
  }

  /** Reload/state-push invariant (video regression): while created
   *  accounts exist, activeSlot is never 0, tabs stay visible and
   *  the Add-account empty state never shows. A reload only
   *  reloads the page; it must not reset account/tab state. */
  function repairActiveState(state) {
    const accounts = (state && state.accounts) || [];
    const apps = (state && state.apps) || [];
    const preferred = state ? state.activeSlot : 0;
    const activeSlot = pickActiveSlot(accounts, preferred);
    return {
      activeSlot,
      showEmpty: shouldShowEmpty(accounts, apps),
      tabsVisible: !!activeSlot || apps.some((app) =>
        (app.accounts || []).length > 0),
      repaired: activeSlot !== (preferred || 0),
    };
  }

  return { createdAccounts, pickActiveSlot, validTabUrl, sanitizeTabs,
    mergeAccountLists, shouldShowEmpty, repairActiveState };
});
