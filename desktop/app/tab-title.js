'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/**
 * Tab naming rules shared by the renderer and unit tests.
 * A tab's automatic name is the chat/thread name shown inside the
 * Muse page; a custom name set by the user always wins. Generic
 * page titles such as "Chat — Muse 3" are never used as a chat name.
 */
(function (root, factory) {
  const api = factory();
  if (typeof module === 'object' && module.exports) module.exports = api;
  else root.TabTitle = api;
})(typeof self !== 'undefined' ? self : this, function () {
  const GENERIC = new Set([
    '', 'muse', 'chat', 'new chat', 'chat mới', 'đoạn chat mới',
    'cuộc trò chuyện mới', 'new conversation', 'search', 'tìm kiếm',
    'home', 'trang chủ', 'muse.ai', 'untitled', 'không có tiêu đề',
  ]);

  function cleanName(value) {
    let s = String(value == null ? '' : value)
      .replace(/\s+/g, ' ')
      .trim()
      .replace(/^["“”']+|["“”']+$/g, '')
      .trim();
    // Page titles look like "Chat — Muse 3" or "<name> — Muse".
    s = s.replace(/^(chat|đoạn chat|cuộc trò chuyện)\s*[—–\-:|]\s*/i, '');
    s = s.replace(/\s*[—–\-:|]\s*(muse(\s+\d+)?|muse\.ai)$/i, '');
    s = s.replace(/\s*[—–\-:|]\s*muse\s*$/i, '');
    return s.trim().slice(0, 120);
  }

  function isGenericName(value, accountName) {
    const s = cleanName(value).toLowerCase();
    if (GENERIC.has(s)) return true;
    if (/^muse\s+\d+$/.test(s)) return true;
    if (accountName && s === cleanName(accountName).toLowerCase()) return true;
    return false;
  }

  /** Meaningful chat name from a candidate, or '' when generic. */
  function chatName(value, accountName) {
    const s = cleanName(value);
    return isGenericName(s, accountName) ? '' : s;
  }

  /** Stable key for a chat/thread URL, used to remember custom names. */
  function threadKey(url) {
    try {
      const u = new URL(String(url || ''));
      const m = /\/(?:thread|chat|conversation|t)\/([^/?#]+)/i.exec(u.pathname);
      if (m) return 'thread:' + decodeURIComponent(m[1]);
      const path = u.pathname.replace(/\/+$/, '') || '/';
      return 'url:' + u.origin + path;
    } catch (_) {
      return '';
    }
  }

  /**
   * Display name for one tab. `duplicateIndex` is the 1-based position
   * among tabs showing the same automatic name (0/1 = no suffix), so
   * two tabs on the same chat stay distinguishable.
   */
  function displayName(tab, accountName, duplicateIndex) {
    const t = tab || {};
    const custom = cleanName(t.customTitle);
    if (custom) return custom;
    const auto = chatName(t.autoTitle, accountName) ||
      chatName(t.title, accountName);
    const base = auto || cleanName(accountName) || 'Muse';
    return duplicateIndex > 1 ? base + ' · ' + duplicateIndex : base;
  }

  return { cleanName, isGenericName, chatName, threadKey, displayName };
});
