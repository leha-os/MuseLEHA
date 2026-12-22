'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/**
 * Expandable app catalog: presets plus custom apps. Each added app
 * lives in the sidebar with isolated per-account partitions and its
 * own top tabs, like the Muse accounts.
 */
const PRESETS = [
  { key: 'facebook', name: 'Facebook', url: 'https://www.facebook.com/', color: '#1877F2' },
  { key: 'zalo', name: 'Zalo Web', url: 'https://chat.zalo.me/', color: '#0068FF' },
  { key: 'gmail', name: 'Gmail', url: 'https://mail.google.com/', color: '#EA4335' },
  { key: 'meta-ai', name: 'Meta AI', url: 'https://www.meta.ai/', color: '#0082FB' },
  { key: 'chatgpt', name: 'ChatGPT', url: 'https://chatgpt.com/', color: '#10A37F' },
  { key: 'gemini', name: 'Gemini', url: 'https://gemini.google.com/', color: '#4796E3' },
  { key: 'youtube', name: 'YouTube', url: 'https://www.youtube.com/', color: '#FF0000' },
  { key: 'tiktok', name: 'TikTok', url: 'https://www.tiktok.com/', color: '#161823' },
  { key: 'github', name: 'GitHub', url: 'https://github.com/', color: '#24292F' },
  { key: 'drive', name: 'Google Drive', url: 'https://drive.google.com/', color: '#1FA463' },
  { key: 'whatsapp', name: 'WhatsApp Web', url: 'https://web.whatsapp.com/', color: '#25D366' },
  { key: 'telegram', name: 'Telegram Web', url: 'https://web.telegram.org/', color: '#229ED9' },
];

function faviconFor(url) {
  try {
    const host = new URL(url).hostname;
    return 'https://www.google.com/s2/favicons?domain=' + host + '&sz=64';
  } catch (_) { return ''; }
}

function normalizeUrl(value) {
  let url = String(value || '').trim();
  if (!url) return '';
  if (!/^https?:\/\//i.test(url)) url = 'https://' + url;
  try {
    const u = new URL(url);
    if (!/^https?:$/.test(u.protocol) || !u.hostname) return '';
    return u.href;
  } catch (_) { return ''; }
}

/** Validate/normalize an app coming from the UI. */
function normalizeApp(input, now, rand) {
  const a = input || {};
  const preset = PRESETS.find((p) => p.key === a.preset);
  const name = String(a.name || (preset && preset.name) || '').trim().slice(0, 60);
  const url = normalizeUrl(a.url || (preset && preset.url));
  if (!name) return { ok: false, error: 'Hãy nhập tên ứng dụng.' };
  if (!url) return { ok: false, error: 'Địa chỉ ứng dụng không hợp lệ.' };
  const id = a.id || 'app' + String(rand || Math.random().toString(36).slice(2, 10));
  const accounts = (Array.isArray(a.accounts) && a.accounts.length ? a.accounts : [{}])
    .map((acc, i) => ({
      id: acc.id || 'a' + (i + 1) + Math.random().toString(36).slice(2, 6),
      name: String(acc.name || (i ? name + ' ' + (i + 1) : name)).slice(0, 60),
      tabs: Array.isArray(acc.tabs) ? acc.tabs.slice(0, 30) : [],
      activeTabId: acc.activeTabId || '',
      zoom: Math.min(200, Math.max(50, Number(acc.zoom) || 100)),
    }));
  return {
    ok: true,
    app: {
      id, name, url,
      preset: preset ? preset.key : '',
      color: /^#[0-9a-f]{6}$/i.test(a.color || '') ? a.color
        : (preset ? preset.color : '#0E7C86'),
      icon: String(a.icon || '').slice(0, 400000) || faviconFor(url),
      accounts,
      activeAccountId: accounts.some((x) => x.id === a.activeAccountId)
        ? a.activeAccountId : accounts[0].id,
      createdAt: a.createdAt || now || Date.now(),
    },
  };
}

const partitionOf = (appId, accountId) =>
  'persist:app-' + String(appId).replace(/[^a-zA-Z0-9_-]/g, '') +
  '-' + String(accountId).replace(/[^a-zA-Z0-9_-]/g, '');

module.exports = { PRESETS, faviconFor, normalizeUrl, normalizeApp, partitionOf };
