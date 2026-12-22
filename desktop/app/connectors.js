'use strict';
/**
 * Shared connector logic for MuseLEHA Desktop.
 * Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0
 *
 * A connector is a shared service login (GitHub, Facebook, a hosting
 * panel, ...), never an account tab. The session lives in its own
 * persistent partition; this module only handles metadata, approval
 * requests, time-limited grants and the audit trail. It never sees
 * passwords or cookies.
 */

const PRESETS = [
  { id: 'github', name: 'GitHub', url: 'https://github.com/login', sensitive: false,
    note: 'Đăng nhập web có thể bị chặn OAuth; dự phòng trình duyệt hệ thống/token.' },
  { id: 'facebook', name: 'Facebook', url: 'https://www.facebook.com/', sensitive: false,
    note: 'Một phiên dùng chung; tránh thao tác tự động hàng loạt.' },
  { id: 'google', name: 'Google', url: 'https://mail.google.com/', sensitive: false,
    note: 'Google có thể chặn đăng nhập trong app; dự phòng trình duyệt hệ thống.' },
  { id: 'cloudflare', name: 'Cloudflare', url: 'https://dash.cloudflare.com/login', sensitive: true,
    note: 'Bảng điều khiển nhạy cảm: duyệt chặt, mặc định 15 phút.' },
  { id: 'aapanel', name: 'aaPanel', url: 'https://127.0.0.1:8888/', sensitive: true,
    note: 'Sửa URL thành địa chỉ aaPanel của bạn. Nhạy cảm: duyệt chặt 15 phút.' },
  { id: 'phpmyadmin', name: 'phpMyAdmin', url: 'https://localhost/phpmyadmin/', sensitive: true,
    note: 'Sửa URL thành địa chỉ phpMyAdmin của bạn. Nhạy cảm: duyệt chặt 15 phút.' },
  { id: 'hosting', name: 'Hosting / cPanel', url: 'https://localhost:2083/', sensitive: true,
    note: 'Sửa URL thành cPanel/hosting của bạn. Nhạy cảm: duyệt chặt 15 phút.' },
  { id: 'wordpress', name: 'WordPress', url: 'https://example.com/wp-admin/', sensitive: true,
    note: 'Sửa URL thành wp-admin của bạn. Nhạy cảm: duyệt chặt 15 phút.' },
];

const SENSITIVE_MINUTES = 15;
const DEFAULT_MINUTES = 60;
const MAX_MINUTES = 8 * 60;

function validUrl(url) {
  try {
    const u = new URL(String(url || '').trim());
    return u.protocol === 'https:' || u.protocol === 'http:' ? u.toString() : '';
  } catch (_) {
    return '';
  }
}

function slug(name) {
  const s = String(name || 'connector').toLowerCase()
    .normalize('NFD').replace(/[̀-ͯ]/g, '')
    .replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '');
  return s || 'connector';
}

/** Build a connector record from a preset id or custom fields. */
function makeConnector(input, now, rand) {
  const preset = PRESETS.find((p) => p.id === (input && input.presetId));
  const name = String((input && input.name) || (preset && preset.name) || '').trim();
  const url = validUrl((input && input.url) || (preset && preset.url));
  if (!name) return { ok: false, error: 'Hãy nhập tên kết nối.' };
  if (!url) return { ok: false, error: 'URL kết nối không hợp lệ (cần http/https).' };
  const sensitive = input && input.sensitive !== undefined
    ? !!input.sensitive : !!(preset && preset.sensitive);
  return {
    ok: true,
    connector: {
      id: slug(name) + '-' + String(rand || Math.random().toString(36).slice(2, 8)),
      presetId: preset ? preset.id : '',
      name,
      url,
      sensitive,
      note: String((input && input.note) || (preset && preset.note) || ''),
      connected: false,
      hasSession: false,
      lastOpened: 0,
      createdAt: now || Date.now(),
    },
  };
}

function clampMinutes(minutes, sensitive) {
  const fallback = sensitive ? SENSITIVE_MINUTES : DEFAULT_MINUTES;
  const n = Math.round(Number(minutes) || fallback);
  return Math.max(1, Math.min(MAX_MINUTES, n));
}

function makeRequest(input, connector, now, rand) {
  const slot = Number(input && input.slot) || 0;
  if (!connector) return { ok: false, error: 'Không tìm thấy kết nối.' };
  if (!slot) return { ok: false, error: 'Hãy chọn tài khoản xin quyền.' };
  return {
    ok: true,
    request: {
      id: 'req' + String(rand || Math.random().toString(36).slice(2, 10)),
      connectorId: connector.id,
      slot,
      task: String((input && input.task) || '').trim().slice(0, 500),
      minutes: clampMinutes(input && input.minutes, connector.sensitive),
      status: 'pending',
      createdAt: now || Date.now(),
      decidedAt: 0,
      decidedBy: '',
    },
  };
}

/** Approve a request into a time-limited grant. */
function grantFromRequest(request, connector, now, rand) {
  const minutes = clampMinutes(request.minutes, connector && connector.sensitive);
  return {
    id: 'grant' + String(rand || Math.random().toString(36).slice(2, 10)),
    connectorId: request.connectorId,
    slot: request.slot,
    task: request.task || '',
    minutes,
    grantedAt: now || Date.now(),
    expiresAt: (now || Date.now()) + minutes * 60000,
    revoked: false,
  };
}

function grantActive(grant, now) {
  return !!grant && !grant.revoked && grant.expiresAt > (now || Date.now());
}

function activeGrant(grants, connectorId, slot, now) {
  return (grants || []).find((g) =>
    g.connectorId === connectorId && g.slot === slot && grantActive(g, now)) || null;
}

function pushAudit(audit, text, now, cap) {
  const list = Array.isArray(audit) ? audit : [];
  list.unshift({ time: now || Date.now(), text: String(text || '') });
  return list.slice(0, cap || 300);
}

module.exports = {
  PRESETS, SENSITIVE_MINUTES, DEFAULT_MINUTES, MAX_MINUTES,
  validUrl, slug, makeConnector, clampMinutes, makeRequest,
  grantFromRequest, grantActive, activeGrant, pushAudit,
};
