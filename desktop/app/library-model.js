'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/** Shared-library model (1.8.9): three logical tabs, tags, search. */
(function (root, factory) {
  const api = factory();
  if (typeof module === 'object' && module.exports) module.exports = api;
  else root.LibraryModel = api;
})(typeof self !== 'undefined' ? self : this, function () {
  const TABS = [
    { key: 'knowledge', label: 'Kiến thức', icon: 'book' },
    { key: 'style', label: 'Phong cách', icon: 'edit' },
    { key: 'file', label: 'File', icon: 'folder' },
  ];
  const FILE_TYPES = new Set(['file', 'image', 'doc', 'sheet', 'pdf']);
  const STYLE_TYPES = new Set(['style', 'prompt']);
  function categoryOf(item) {
    const type = String((item && item.type) || 'note').toLowerCase();
    if (FILE_TYPES.has(type) || (item && item.path)) return 'file';
    if (STYLE_TYPES.has(type)) return 'style';
    return 'knowledge';
  }
  const norm = (s) => String(s || '').toLowerCase()
    .normalize('NFD').replace(/[̀-ͯ]/g, '').replace(/đ/g, 'd');
  function parseTags(tags) {
    return String(tags || '').split(/[,;#]/).map((t) => t.trim())
      .filter(Boolean).slice(0, 12);
  }
  function allTags(items) {
    const seen = new Map();
    for (const it of items || []) {
      for (const t of parseTags(it.tags)) {
        if (!seen.has(norm(t))) seen.set(norm(t), t);
      }
    }
    return [...seen.values()].sort((a, b) => a.localeCompare(b, 'vi'));
  }
  function filterItems(items, opts) {
    const o = opts || {};
    const q = norm(o.query || '').trim();
    const tag = norm(o.tag || '').trim();
    return (items || []).map((item, index) => ({ item, index }))
      .filter(({ item }) => {
        if (o.tab && o.tab !== 'all' && categoryOf(item) !== o.tab) return false;
        if (tag && !parseTags(item.tags).some((t) => norm(t) === tag)) return false;
        if (!q) return true;
        const hay = norm([item.title, item.content, item.url, item.path,
          item.tags, item.type].join(' '));
        return q.split(/\s+/).every((w) => hay.includes(w));
      });
  }
  function counts(items) {
    const c = { all: (items || []).length, knowledge: 0, style: 0, file: 0 };
    for (const it of items || []) c[categoryOf(it)]++;
    return c;
  }
  const keyOf = (it) => norm(it.type) + '|' + norm(it.title);
  /** What a pending snapshot changes vs the approved library. */
  function diffSummary(pendingItems, currentItems) {
    const cur = new Map((currentItems || []).map((it) => [keyOf(it), it]));
    const next = new Map((pendingItems || []).map((it) => [keyOf(it), it]));
    let added = 0, changed = 0, removed = 0;
    for (const [k, it] of next) {
      if (!cur.has(k)) added++;
      else if (JSON.stringify(cur.get(k)) !== JSON.stringify(it)) changed++;
    }
    for (const k of cur.keys()) if (!next.has(k)) removed++;
    return { added, changed, removed,
      total: (pendingItems || []).length };
  }
  return { TABS, categoryOf, parseTags, allTags, filterItems, counts,
    diffSummary, norm };
});
