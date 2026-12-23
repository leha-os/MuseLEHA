'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/**
 * One common Team frame (1.8.9): user + every Muse/app in a single
 * realtime thread list, with presence, product cards and approval.
 * Pure logic shared by main, renderer and tests.
 */
(function (root, factory) {
  const api = factory();
  if (typeof module === 'object' && module.exports) module.exports = api;
  else root.TeamModel = api;
})(typeof self !== 'undefined' ? self : this, function () {
  const STATUSES = {
    typing: 'Đang soạn / đang trả lời…',
    working: 'Đang làm việc',
    online: 'Đang mở sẵn',
    idle: 'Chưa mở',
    approval: 'Chờ duyệt',
    done: 'Đã xong',
    failed: 'Có lỗi',
  };
  function presenceOf(member) {
    const m = member || {};
    if (m.failed) return 'failed';
    if (m.waitingApproval) return 'approval';
    if (m.loading || m.typing) return 'typing';
    if (m.working || m.running) return 'working';
    if (m.warm || m.online) return 'online';
    return 'idle';
  }
  const statusLabel = (member) => STATUSES[presenceOf(member)] || STATUSES.idle;

  let seq = 0;
  function normalizeMessage(input, now) {
    const m = input || {};
    const files = (Array.isArray(m.files) ? m.files : []).slice(0, 20)
      .map((f) => ({
        name: String((f && f.name) || 'file').slice(0, 200),
        size: Number(f && f.size) || 0,
        path: String((f && f.path) || '').slice(0, 1000),
        thumb: String((f && f.thumb) || '').slice(0, 200000),
        image: !!(f && (f.image ||
          /\.(png|jpe?g|gif|webp|bmp)$/i.test(String(f.name || '')))),
      }));
    return {
      id: String(m.id || ('tm' + (now || Date.now()).toString(36) +
        (++seq).toString(36))),
      time: Number(m.time) || now || Date.now(),
      threadId: String(m.threadId || 'direct').slice(0, 120),
      threadLabel: String(m.threadLabel || 'Trao đổi chung').slice(0, 120),
      kind: ['message', 'product', 'system'].includes(m.kind)
        ? m.kind : 'message',
      from: {
        kind: ['user', 'muse', 'app', 'system'].includes(m.from && m.from.kind)
          ? m.from.kind : 'user',
        slot: Number(m.from && m.from.slot) || 0,
        appId: String((m.from && m.from.appId) || ''),
        accountId: String((m.from && m.from.accountId) || ''),
        label: String((m.from && m.from.label) || 'Bạn').slice(0, 80),
        color: String((m.from && m.from.color) || '#0e7c86').slice(0, 24),
      },
      to: (Array.isArray(m.to) ? m.to : []).slice(0, 40).map(String),
      text: String(m.text || '').slice(0, 8000),
      files,
      status: ['sending', 'sent', 'awaiting-approval', 'approved',
        'rejected', 'failed', 'collected'].includes(m.status)
        ? m.status : 'sent',
      replyTo: String(m.replyTo || ''),
      detail: String(m.detail || '').slice(0, 500),
      // Relay destinations survive restart for held messages.
      targets: (Array.isArray(m.targets) ? m.targets
        : Array.isArray(m._targets) ? m._targets : [])
        .slice(0, 40).map(Number).filter((n) => n > 0),
      appTargets: (Array.isArray(m.appTargets) ? m.appTargets
        : Array.isArray(m._appTargets) ? m._appTargets : [])
        .slice(0, 40).map(String),
    };
  }

  /** Chronological (oldest first) — a chat frame, not a log dump. */
  function sortMessages(messages) {
    return (Array.isArray(messages) ? messages : []).slice()
      .sort((a, b) => (a.time || 0) - (b.time || 0));
  }
  function threadsOf(messages) {
    const byId = new Map();
    for (const m of sortMessages(messages)) {
      const id = m.threadId || 'direct';
      if (!byId.has(id)) {
        byId.set(id, { id, label: m.threadLabel || 'Trao đổi chung',
          count: 0, lastTime: 0, pending: 0 });
      }
      const t = byId.get(id);
      t.count++;
      t.lastTime = Math.max(t.lastTime, m.time || 0);
      if (m.status === 'awaiting-approval') t.pending++;
      if (m.threadLabel) t.label = m.threadLabel;
    }
    return [...byId.values()].sort((a, b) => b.lastTime - a.lastTime);
  }
  const needsApproval = (m) => !!m && m.status === 'awaiting-approval';
  return { STATUSES, presenceOf, statusLabel, normalizeMessage,
    sortMessages, threadsOf, needsApproval };
});
