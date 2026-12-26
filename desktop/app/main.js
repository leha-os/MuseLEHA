'use strict';
/**
 * MuseLEHA Desktop 1.8.9 main process.
 * Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0
 *
 * Fifteen isolated Muse accounts, shared connectors with an approval
 * queue, team coordination workflows, backup/restore, auto-download,
 * auto-approve and scheduled tasks running from the tray.
 */
const { app, BrowserWindow, session, ipcMain, dialog, shell, Tray, Menu, Notification, nativeImage, nativeTheme, webContents, safeStorage, clipboard } = require('electron');
const { pathToFileURL } = require('url');
const fs = require('fs');
const path = require('path');
const backup = require('./backup');
const schedule = require('./schedule');
const { resolveFilename, dedupeName } = require('./filename');
const { buildPageScript } = require('./page-script');
const { classifyDownloadUrl, driveIdOf } = require('./download-links');
const approvePolicy = require('./approve-policy');
const TabTitle = require('./tab-title');
const connectors = require('./connectors');
const workflows = require('./workflows');
const teamBus = require('./team-bus');
const appsCatalog = require('./apps');
const identity = require('./identity');
const stateRecovery = require('./state-recovery');
const teamModel = require('./team-model');
const navLog = require('./nav-log');
const accountState = require('./account-state');
const sandbox = require('./sandbox');
const profiles = require('./profiles'); // 1.9.14 Hồ sơ hierarchy
const adblock = require('./adblock'); // 1.9.15 EasyList-style
const pinLock = require('./pin-lock'); // 1.9.15 profile PIN
const wireguard = require('./wireguard'); // 1.9.15 WG config
const pageEditor = require('./page-editor'); // 1.9.15 local editor
const media = require('./media'); // 1.9.15 media logic
const mediaDownload = require('./media-download'); // queue/resume
const crypto = require('crypto');

const HOME_URL = 'https://muse.ai/';
const COLORS = ['#0e7c86', '#2563eb', '#7c3aed', '#db2777', '#ea580c', '#16a34a', '#ca8a04', '#0891b2', '#4f46e5', '#be185d', '#15803d', '#b45309', '#0f766e', '#9333ea', '#1d4ed8'];
const AUTH_HOST = { test: (host) => identity.isAuthHost(host) };
const CACHE_DIRS = new Set(['Cache', 'Code Cache', 'GPUCache', 'DawnCache', 'DawnGraphiteCache', 'DawnWebGPUCache', 'blob_storage', 'CacheStorage', 'ScriptCache', 'GrShaderCache', 'ShaderCache']);

if (!app.requestSingleInstanceLock()) app.quit();
// Capture-app compatibility (Voxtex/screenshot/pin tools): some GPU
// compositing paths capture as black. Settings can turn hardware
// acceleration off; that must happen before the app is ready.
try {
  const early = JSON.parse(fs.readFileSync(
    path.join(app.getPath('userData'), 'museleha-config.json'), 'utf8'));
  if (early.settings && early.settings.hardwareAcceleration === false) {
    app.disableHardwareAcceleration();
    app.commandLine.appendSwitch('disable-gpu-compositing');
  }
} catch (_) {}

let win = null;
let tray = null;
let quitting = false;
let activeSlot = 0;
// 1.8.2 architecture: account pages are <webview> elements inside the
// DOM flex layout (renderer-owned). There is no native view layer and
// no bounds math, so resize / Windows Snap / DPI scaling are handled
// by Chromium layout exactly like any web page. The main process only
// tracks each webview's webContents (registered by the renderer) for
// automation, navigation, downloads and scheduled jobs.
const views = new Map(); // slot -> {wc, lastUsed}
let connectorOpenId = '';
const tabWc = new Map(); // slot:tabId -> webContents
const appWc = new Map(); // appId:accountId -> webContents (cross-app team)
// 1.9.12 sandbox runtime state, keyed per account slot/session
// only: blocked-request counts, last applied proxy rules, and
// which slot a session belongs to (apps/vault/default: no slot,
// so they always keep the plain default identity).
const blockedBySlot = new Map();
const lastProxyRulesBySlot = new Map();
const sessionSlot = new WeakMap(); // session -> slot
let pendingRestore = null; // {zipPath, tmpDir, summary}
let schedulerTimer = null;
const runningJobs = new Set();

const configPath = () => path.join(app.getPath('userData'), 'museleha-config.json');

function defaultAccount(slot) {
  return {
    slot, name: '', color: COLORS[(slot - 1) % COLORS.length], created: false,
    // 1.9.11 Ngủ đông: 0 awake, 1 gray-visible, 2 hidden;
    // off derived (mode != 0), login/session always kept.
    off: false, sleepMode: 0,
    tokenPercent: -1, tokenWeeklyPercent: -1,
    tokenAdditionalPercent: -1, tokenAdditionalUnlimited: false,
    tokenAdditionalLeft: '', tokenAt: 0, tokenUpdatedAt: 0,
    profileId: profiles.DEFAULT_PROFILE_ID, // 1.9.14 Hồ sơ
    lastUrl: '', lastOpened: 0, tabs: [], activeTabId: '', tabNames: {}, drafts: {},
    settings: {
      autoDownload: { on: true, types: ['documents', 'images', 'videos', 'audio'], onlyNew: true },
      autoApprove: 'off',
      autoApproveSilent: false,
      keepAlive: false,
      zoom: 100,
      // 1.9.12 per-profile sandbox: identity/proxy/privacy/
      // blocker/page tools, all off by default (back-compatible).
      sandbox: sandbox.defaultSandbox(),
      sandboxOverride: false, // false = Theo hồ sơ, true = Riêng
    },
  };
}
function defaultConfig() {
  return {
    version: 1,
    accounts: [defaultAccount(1)],
    profiles: [profiles.defaultProfile()], // 1.9.14 Hồ sơ
    jobs: [],
    settings: { warmLimit: 10, closeToTray: true, autoStart: false, startMinimized: false, theme: 'system', themeName: 'mono', panelPinned: false, language: 'vi', sidebarCollapsed: false, collapsedLayout: 'single', updateRepo: '', uiScale: 100, enterToSend: true,
      autoBackup: { enabled: false, frequency: 'daily', time: '02:00', day: 1, destination: '', retention: 7 } },
    apps: [],
    library: { version: 0, approvalGate: true, style: { tone: '', format: '', taste: '', dos: '', donts: '' },
      items: [], pending: [], history: [], synced: {} },
    lastBackup: null,
    logs: { approve: [], downloads: [], jobs: [], team: [] },
    connectors: [],
    connectorRequests: [],
    connectorGrants: [],
    connectorAudit: [],
    mainApproverSlot: 0,
    workflows: [],
    teamTransfers: [],
    teamChat: [],
    activeSlot: 0,
    activeApp: null,
    seenDownloads: {},
    runState: {},
    lastSchedulerCheck: 0,
    mediaDownloadedIds: [], // 1.9.15 channel-batch dedupe
  };
}
let config = defaultConfig();
function readConfigFile(file) {
  try {
    const raw = JSON.parse(fs.readFileSync(file, 'utf8'));
    return raw && typeof raw === 'object' ? raw : null;
  } catch (_) { return null; }
}
function loadConfig() {
  try {
    // 1.8.9 recovery: main file, else the atomic-save backup, else
    // a leftover .tmp from a crash mid-write. If the main file was
    // truncated/restored older than the backup, union the accounts
    // so created accounts and their tabs are never lost.
    let raw = readConfigFile(configPath());
    const bak = readConfigFile(configPath() + '.bak');
    if (!raw) raw = bak || readConfigFile(configPath() + '.tmp');
    if (!raw) throw new Error('no readable config');
    if (bak && bak !== raw) {
      raw = { ...raw,
        accounts: stateRecovery.mergeAccountLists(raw.accounts, bak.accounts),
        apps: (Array.isArray(raw.apps) && raw.apps.length)
          ? raw.apps : (bak.apps || []),
        teamChat: (Array.isArray(raw.teamChat) && raw.teamChat.length)
          ? raw.teamChat : (bak.teamChat || []) };
    }
    const base = defaultConfig();
    config = { ...base, ...raw,
      settings: { ...base.settings, ...(raw.settings || {}),
        autoBackup: { ...base.settings.autoBackup, ...((raw.settings || {}).autoBackup || {}) } },
      logs: { ...base.logs, ...(raw.logs || {}) } };
    config.apps = (Array.isArray(raw.apps) ? raw.apps : [])
      .map((a) => appsCatalog.normalizeApp(a, a.createdAt, a.id))
      .filter((r) => r.ok).map((r) => r.app);
    config.lastBackup = raw.lastBackup || null;
    if (raw.library && typeof raw.library === 'object') {
      config.library = { ...config.library, ...raw.library,
        style: { ...config.library.style, ...(raw.library.style || {}) },
        items: Array.isArray(raw.library.items) ? raw.library.items : [],
        pending: Array.isArray(raw.library.pending) ? raw.library.pending : [],
        history: Array.isArray(raw.library.history) ? raw.library.history : [],
        synced: raw.library.synced || {} };
    }
    for (const key of ['connectors', 'connectorRequests', 'connectorGrants',
      'connectorAudit', 'workflows', 'teamTransfers']) {
      config[key] = Array.isArray(raw[key]) ? raw[key] : [];
    }
    config.mainApproverSlot = Number(raw.mainApproverSlot) || 0;
    config.mediaDownloadedIds = Array.isArray(raw.mediaDownloadedIds)
      ? raw.mediaDownloadedIds.map(String).slice(-5000) : [];
    config.teamChat = (Array.isArray(raw.teamChat) ? raw.teamChat : [])
      .slice(-300).map((m) => teamModel.normalizeMessage(m, m && m.time));
    config.activeApp = (raw.activeApp && raw.activeApp.appId)
      ? { appId: String(raw.activeApp.appId),
          accountId: String(raw.activeApp.accountId || '') } : null;
    config.profiles = profiles.normalizeProfiles(raw.profiles);
    const rawAccounts = Array.isArray(raw.accounts) && raw.accounts.length
      ? raw.accounts : base.accounts;
    config.accounts = rawAccounts.map((rawAcc, i) => {
      const slot = Number(rawAcc.slot) || (i + 1);
      const d = defaultAccount(slot);
      const { note: _legacy, ...a } = rawAcc;
      return { ...d, ...a, slot,
        profileId: config.profiles.some((pr) => pr.id === a.profileId)
          ? a.profileId : profiles.DEFAULT_PROFILE_ID,
        sleepMode: accountState.normalizeSleepMode(a.sleepMode, a.off),
        off: accountState.normalizeSleepMode(a.sleepMode, a.off) !== 0,
        tokenPercent: (Number(a.tokenPercent) >= 0 && Number(a.tokenPercent) <= 100) ? Math.round(Number(a.tokenPercent)) : -1,
        tokenWeeklyPercent: (Number(a.tokenWeeklyPercent ?? a.tokenPercent) >= 0 && Number(a.tokenWeeklyPercent ?? a.tokenPercent) <= 100) ? Math.round(Number(a.tokenWeeklyPercent ?? a.tokenPercent)) : -1,
        tokenAdditionalPercent: (Number(a.tokenAdditionalPercent) >= 0 && Number(a.tokenAdditionalPercent) <= 100) ? Math.round(Number(a.tokenAdditionalPercent)) : -1,
        tokenAdditionalUnlimited: a.tokenAdditionalUnlimited === true,
        tokenAdditionalLeft: String(a.tokenAdditionalLeft || ''),
        tokenAt: Number(a.tokenAt) || 0,
        tokenUpdatedAt: Number(a.tokenUpdatedAt || a.tokenAt) || 0,
        tabs: profiles.sanitizeAccountTabs(a.tabs, a.activeTabId,
          'https://muse.ai/').tabs.map(({ loaded, ...t }) => t),
        activeTabId: a.activeTabId || '',
        drafts: (a.drafts && typeof a.drafts === 'object' && !Array.isArray(a.drafts))
          ? Object.fromEntries(Object.entries(a.drafts).slice(0, 100)
              .filter(([, v]) => v && v.text)
              .map(([k, v]) => [String(k).slice(0, 400), {
                path: String(v.path || ''), text: String(v.text).slice(0, 20000),
                time: Number(v.time) || 0 }]))
          : {},
        tabNames: (a.tabNames && typeof a.tabNames === 'object' && !Array.isArray(a.tabNames))
          ? Object.fromEntries(Object.entries(a.tabNames).slice(0, 300)
              .map(([k, v]) => [String(k).slice(0, 300), String(v).slice(0, 120)]))
          : {},
        settings: { autoDownload: { ...d.settings.autoDownload, ...((a.settings || {}).autoDownload || {}) },
          // Opt-in only: an explicitly stored mode/silent=true is
          // kept; unset or unknown values default OFF (never the
          // old implicit except-payment + silent-on).
          autoApprove: approvePolicy.normalizeAutoApproveMode(
            (a.settings || {}).autoApprove),
          autoApproveSilent: approvePolicy.normalizeAutoApproveSilent(
            (a.settings || {}).autoApproveSilent),
          keepAlive: !!((a.settings || {}).keepAlive),
          sandbox: sandbox.normalizeSandbox((a.settings || {}).sandbox),
          // 1.9.14 migration: legacy custom sandbox -> Riêng
          // override (effective unchanged); default -> Theo hồ sơ.
          sandboxOverride: typeof (a.settings || {}).sandboxOverride === 'boolean'
            ? a.settings.sandboxOverride
            : !profiles.isDefaultSandbox((a.settings || {}).sandbox),
          zoom: Math.min(200, Math.max(50, Number((a.settings || {}).zoom) || 100)) } };
    });
    // Unlimited accounts: drop never-created legacy slots, keep one
    // fresh slot when nothing was created yet.
    const created = config.accounts.filter((a) => a.created);
    config.accounts = created.length ? created : [defaultAccount(1)];
    // Blank-main-page root cause (1.8.8): activeSlot always started
    // at 0, so with accounts present the renderer showed the empty
    // "add account" state until/unless a late openAccount landed.
    // Restore the persisted/last-used account immediately.
    activeSlot = stateRecovery.pickActiveSlot(config.accounts,
      Number(raw.activeSlot) || 0);
    config.activeSlot = activeSlot;
    if (config.activeApp &&
        !config.apps.some((a) => a.id === config.activeApp.appId)) {
      config.activeApp = null;
    }
  } catch (_) { config = defaultConfig(); activeSlot = 0; }
}
let saveTimer = null;
function saveConfig(now) {
  const write = () => {
    try {
      config.activeSlot = activeSlot;
      const file = configPath();
      const tmp = file + '.tmp';
      const data = JSON.stringify(config, null, 1);
      // Atomic: write+fsync tmp, snapshot the previous good file to
      // .bak, then rename over. A crash at any point leaves either
      // the old config, the .bak, or a complete .tmp to recover.
      const fd = fs.openSync(tmp, 'w');
      try { fs.writeSync(fd, data); fs.fsyncSync(fd); }
      finally { fs.closeSync(fd); }
      try {
        if (readConfigFile(file)) fs.copyFileSync(file, file + '.bak');
      } catch (_) {}
      fs.renameSync(tmp, file);
      try {
        const dirFd = fs.openSync(path.dirname(file), 'r');
        try { fs.fsyncSync(dirFd); } finally { fs.closeSync(dirFd); }
      } catch (_) {}
    } catch (e) { console.error('saveConfig', e); }
  };
  if (now) { clearTimeout(saveTimer); write(); return; }
  clearTimeout(saveTimer);
  saveTimer = setTimeout(write, 400);
}
const account = (slot) => config.accounts.find((a) => a.slot === Number(slot));
function addLog(kind, entry) {
  config.logs[kind].unshift({ time: Date.now(), ...entry });
  config.logs[kind] = config.logs[kind].slice(0, 200);
  saveConfig();
  sendUi({ type: 'logs', kind });
}
function notify(title, body, slot) {
  try {
    if (!Notification.isSupported()) return;
    const n = new Notification({ title, body });
    n.on('click', () => { showWindow(); if (slot) openAccount(slot); });
    n.show();
  } catch (_) {}
}
function sendUi(ev) {
  if (win && !win.isDestroyed()) win.webContents.send('ui-event', ev);
}
/* 1.9.4 navigation diagnostics: append-only log in userData so a
 * reload report names its trigger (manual / page / crash / job /
 * team / blocked-external). Rotates at ~1MB. Never throws. */
function logNav(event, fields) {
  try {
    const file = path.join(app.getPath('userData'), 'nav-diagnostics.log');
    try {
      if (fs.statSync(file).size > 1024 * 1024) {
        fs.renameSync(file, file + '.old');
      }
    } catch (_) {}
    fs.appendFileSync(file, navLog.formatNavLine(
      new Date().toISOString(), event, fields));
  } catch (_) {}
}

/* ---- 1.9.15: profile PIN, WireGuard, adblock, media, burn ----
 * PIN is a UI lock (PBKDF2 record, never plaintext; desktop has
 * no biometric prompt). WireGuard conf is stored encrypted
 * (safeStorage/DPAPI, else AES-256-GCM with a local key file)
 * and the tunnel is NOT run by this app -- status is stated
 * honestly, never faked as connected. */
const unlockedProfiles = new Set(); // session only, never saved
function profileById(id) {
  return profiles.normalizeProfiles(config.profiles)
    .find((pr) => pr.id === id) || null;
}
function storedProfile(id) {
  config.profiles = profiles.normalizeProfiles(config.profiles);
  return config.profiles.find((pr) => pr.id === id) || null;
}
function wgKeyFile() {
  return path.join(app.getPath('userData'), 'wireguard.key');
}
function wgKey() {
  try {
    const raw = fs.readFileSync(wgKeyFile());
    if (raw.length === 32) return raw;
  } catch (_) {}
  const key = crypto.randomBytes(32);
  fs.writeFileSync(wgKeyFile(), key, { mode: 0o600 });
  return key;
}
function encryptSecret(text) {
  try {
    if (safeStorage.isEncryptionAvailable()) {
      return 'ss1:' + safeStorage.encryptString(text)
        .toString('base64');
    }
  } catch (_) {}
  return wireguard.encryptConfig(text, wgKey());
}
function decryptSecret(stored) {
  const v = String(stored || '');
  if (v.startsWith('ss1:')) {
    return safeStorage.decryptString(
      Buffer.from(v.slice(4), 'base64'));
  }
  return wireguard.decryptConfig(v, wgKey());
}
function wireguardSummary(pr) {
  if (!pr || !pr.wireguardEnc) return '';
  try {
    const parsed = wireguard.parse(decryptSecret(pr.wireguardEnc));
    return parsed.ok ? wireguard.summary(parsed.config) : '';
  } catch (_) { return ''; }
}
/** Renderer-safe profile: no PIN record, no encrypted conf. */
function publicProfile(pr) {
  const { pinRecord, wireguardEnc, ...rest } = pr;
  return { ...rest,
    pinSet: pinLock.hasRecord(pinRecord),
    pinLocked: pinLock.isLocked(pr, unlockedProfiles),
    wireguardSet: !!wireguardEnc,
    wireguardSummary: wireguardSummary(pr),
    wireguardStatus: wireguard.NOT_CONNECTED_LABEL };
}
function accountProfileLocked(slot) {
  const a = account(slot);
  if (!a) return null;
  const pr = profileById(a.profileId);
  return pr && pinLock.isLocked(pr, unlockedProfiles) ? pr : null;
}
/* Adblock matcher cache per slot: bundled rules + optional
 * https update list (cached on disk, 5 MB cap, fetched lazily
 * only when adblock is on and a URL is set). */
const matcherBySlot = new Map(); // slot -> {key, matcher}
const adblockFetchAt = new Map();
function adblockCacheFile(url) {
  const h = crypto.createHash('sha256').update(url)
    .digest('hex').slice(0, 16);
  return path.join(app.getPath('userData'),
    'adblock-' + h + '.txt');
}
function matcherFor(slot) {
  const cfg = sandboxOf(slot);
  const allow = adblock.parseAllowlist(cfg.adblockAllowlist);
  const url = adblock.validUpdateUrl(cfg.adblockUpdateUrl)
    ? cfg.adblockUpdateUrl.trim() : '';
  const key = [...allow].sort().join(',') + '|' + url;
  const hit = matcherBySlot.get(slot);
  if (hit && hit.key === key) return hit.matcher;
  let rulesText = adblock.BUNDLED_RULES;
  if (url) {
    try {
      const cached = fs.readFileSync(adblockCacheFile(url), 'utf8');
      if (cached) rulesText += '\n' + cached;
    } catch (_) {}
    const last = adblockFetchAt.get(url) || 0;
    if (Date.now() - last > 6 * 3600 * 1000) {
      adblockFetchAt.set(url, Date.now());
      fetch(url).then(async (res) => {
        if (!res.ok) return;
        if (Number(res.headers.get('content-length'))
            > 5 * 1024 * 1024) return;
        const text = (await res.text()).slice(0, 5 * 1024 * 1024);
        fs.writeFileSync(adblockCacheFile(url), text);
        matcherBySlot.delete(slot); // rebuilt on next request
      }).catch(() => {});
    }
  }
  const matcher = adblock.createMatcher(
    adblock.parse(rulesText), allow);
  matcherBySlot.set(slot, { key, matcher });
  return matcher;
}
/* Passive media sniff (per account, memory only, capped).
 * YouTube hosts are never recorded: no YouTube downloader. */
const sniffedBySlot = new Map(); // slot -> Map(url -> item)
function noteSniffed(slot, url, resourceType) {
  if (!slot || media.isYouTubeUrl(url)) return;
  const kind = media.classify(url);
  if (kind === 'other') return;
  if (resourceType && !['media', 'image', 'xhr', 'fetch', 'other']
      .includes(resourceType)) return;
  let map = sniffedBySlot.get(slot);
  if (!map) { map = new Map(); sniffedBySlot.set(slot, map); }
  if (!map.has(url)) {
    map.set(url, { url, kind, label: '', watermarked:
      /watermark/i.test(url), at: Date.now() });
    while (map.size > 80) map.delete(map.keys().next().value);
  }
}
/* Media queue (parallel, Range resume, pause/cancel/retry). */
let mediaQueue = null;
function mediaDestDir(sub) {
  const dir = path.join(app.getPath('downloads'), 'MuseLEHA',
    'Media', ...(sub ? [sub] : []));
  fs.mkdirSync(dir, { recursive: true });
  return dir;
}
async function cookieHeader(slot, url) {
  if (!slot) return '';
  try {
    const ses = session.fromPartition(partitionOf(slot));
    const cookies = await ses.cookies.get({ url });
    return cookies.map((c) => c.name + '=' + c.value).join('; ');
  } catch (_) { return ''; }
}
async function mediaHeaders(slot, url, referer) {
  const headers = { 'User-Agent': uaForSlot(slot) };
  const cookie = await cookieHeader(slot, url);
  if (cookie) headers.Cookie = cookie;
  if (referer) headers.Referer = referer;
  return headers;
}
function getMediaQueue() {
  if (mediaQueue) return mediaQueue;
  mediaQueue = mediaDownload.createQueue({
    parallel: 3,
    onUpdate: (items) => sendUi({ type: 'media-queue', items }),
    onDone: (it) => {
      addLog('downloads', { slot: it.slot || 0,
        account: it.accountName || 'Media',
        filename: path.basename(it.dest), path: it.dest,
        state: 'completed' });
      if (it.channelId) {
        config.mediaDownloadedIds = [...new Set(
          [...(config.mediaDownloadedIds || []), it.channelId])]
          .slice(-5000);
        saveConfig();
      }
      notify('MuseLEHA — đã tải media', path.basename(it.dest),
        it.slot || 0);
      pushState();
    },
    onFailed: (it) => {
      addLog('downloads', { slot: it.slot || 0,
        account: it.accountName || 'Media',
        filename: path.basename(it.dest), path: '',
        state: 'failed', detail: it.error });
      pushState();
    },
    downloadOne: async (it, signal, report) => {
      const headers = await mediaHeaders(it.slot, it.url,
        it.referer);
      return mediaDownload.downloadFile({
        url: it.url, dest: it.dest, headers, signal,
        segments: it.segments, doneSegments: it.doneSegments,
        onProgress: report,
        onSegment: (n) => { it.doneSegments = n; } });
    },
  });
  return mediaQueue;
}
function mediaFilename(item, fallbackExt) {
  const raw = String(item.title || item.label || '')
    .replace(/[\\/:*?"<>|]/g, ' ').replace(/\s+/g, ' ').trim()
    .slice(0, 80);
  let ext = '';
  try {
    const m = /\.([a-z0-9]{2,5})$/i.exec(
      new URL(item.url).pathname);
    if (m) ext = '.' + m[1].toLowerCase();
  } catch (_) {}
  if (!ext || ext === '.m3u8' || ext === '.mpd') {
    ext = fallbackExt || (item.audioOnly ? '.m4a'
      : item.kind === 'image' ? '.jpg'
      : item.kind === 'audio' ? '.mp3' : '.mp4');
  }
  return (raw || 'media-' + Date.now().toString(36)) + ext;
}
async function fetchText(slot, url) {
  const gate = media.downloadGate(url);
  if (gate) return { ok: false, error: gate };
  const res = await fetch(url, {
    headers: await mediaHeaders(slot, url), redirect: 'follow' });
  const stop = media.stopReason(res.status);
  if (stop) return { ok: false, error: stop, status: res.status };
  if (!res.ok) {
    return { ok: false, status: res.status,
      error: 'Máy chủ trả HTTP ' + res.status + '.' };
  }
  return { ok: true, status: res.status,
    text: (await res.text()).slice(0, 8 * 1024 * 1024) };
}
function publicState() {
  // Invariant: accounts exist => activeSlot is a created account.
  // A reload-triggered state push must never blank the main page
  // or hide the top tabs (video regression, 1.8.9).
  activeSlot = stateRecovery.repairActiveState(
    { accounts: config.accounts, apps: config.apps, activeSlot }).activeSlot;
  const now = Date.now();
  return {
    accounts: config.accounts.map((a) => {
      const rec = views.get(a.slot);
      const loading = !!(rec && rec.wc && !rec.wc.isDestroyed() &&
        rec.wc.isLoading());
      const working = runningJobs.has(a.slot) ||
        (config.workflows || []).some((wf) => wf.pipeline &&
          ['sending', 'waiting-output'].includes(wf.pipeline.status) &&
          Object.values(wf.roles || {}).includes(a.slot));
      const waitingApproval = (config.workflows || []).some((wf) =>
        wf.pipeline && wf.pipeline.status === 'waiting-approval' &&
        Object.values(wf.roles || {}).includes(a.slot));
      const member = { warm: views.has(a.slot), loading, working,
        waitingApproval };
      return { ...a, warm: member.warm, loading, working,
        sandboxBlocked: blockedBySlot.get(a.slot) || 0,
        adblockExceptions: (matcherBySlot.get(a.slot)
          && matcherBySlot.get(a.slot).matcher
            .allowedByException) || 0,
        presence: teamModel.presenceOf(member),
        presenceLabel: teamModel.statusLabel(member),
        active: a.slot === activeSlot };
    }),
    profiles: profiles.normalizeProfiles(config.profiles)
      .map(publicProfile),
    jobs: config.jobs.map((j) => ({ ...j, nextRun: j.enabled ? (schedule.nextRun(j, new Date()) || null) : null })),
    settings: { ...config.settings,
      autoBackup: { ...(config.settings.autoBackup || {}),
        passEnc: undefined,
        hasPassword: !!(config.settings.autoBackup
          && config.settings.autoBackup.passEnc) } },
    logs: config.logs,
    activeSlot,
    version: require('./package.json').version,
    connectorPresets: connectors.PRESETS,
    connectors: config.connectors.map((c) => ({ ...c, open: c.id === connectorOpenId })),
    preloadPageUrl: pathToFileURL(path.join(__dirname, 'preload-page.js')).href,
    userAgent: cleanUA(),
    connectorRequests: config.connectorRequests,
    connectorGrants: config.connectorGrants.map((g) => ({
      ...g, active: connectors.grantActive(g, now),
    })),
    connectorAudit: config.connectorAudit,
    mainApproverSlot: config.mainApproverSlot,
    workflows: config.workflows.map((wf) => ({ ...wf, stageFiles: teamStageFiles(wf) })),
    teamTransfers: (config.teamTransfers || []).slice(0, 50),
    teamChat: teamModel.sortMessages(config.teamChat || []).slice(-300),
    activeApp: config.activeApp || null,
    apps: config.apps || [],
    library: config.library || { version: 0, approvalGate: true, style: {}, items: [], pending: [], history: [], synced: {} },
    appPresets: appsCatalog.PRESETS,
    lastBackup: config.lastBackup || null,
    mediaQueue: mediaQueue ? mediaQueue.snapshot() : [],
  };
}
let lastStateJson = '';
function pushState() {
  // Skip identical state pushes: every push re-renders the shell
  // chrome and re-syncs webviews, which read as flicker/reloading.
  const state = publicState();
  let json = '';
  try { json = JSON.stringify(state); } catch (_) {}
  if (json && json === lastStateJson) return;
  lastStateJson = json;
  sendUi({ type: 'state', state });
}

// 1.8.5, hardened in 1.8.8: present as plain desktop Chrome.
// Google sign-in rejects embedded shells whose UA or client hints
// still carry Electron/app tokens ("browser or app may not be
// secure"), so the UA is built from the bundled Chromium version
// only and every session rewrites the sec-ch-ua hints (including
// the full-version list and any case-variant duplicate Chromium
// set) to match it. See identity.js. Honest limit: a provider may
// still refuse sign-in inside any embedded shell; the UI keeps an
// explicit system-browser fallback and never claims a bypass.
function cleanUA() {
  return identity.cleanUA(process.versions.chrome, process.platform);
}
const headerConfigured = new WeakSet();
function sandboxOf(slot) {
  const a = slot ? account(slot) : null;
  // 1.9.14: override (Riêng) ?? profile (Theo hồ sơ) ?? default.
  return profiles.effectiveSandbox(a, config.profiles);
}
function uaForSlot(slot) {
  return slot ? sandbox.effectiveUA(sandboxOf(slot), cleanUA(),
    process.versions.chrome) : cleanUA();
}
function uaForWc(wc) {
  try {
    const slot = slotByWcId(wc.id)
      || (wc.session && sessionSlot.get(wc.session)) || 0;
    return uaForSlot(slot);
  } catch (_) { return cleanUA(); }
}
function configureSessionIdentity(ses, slot) {
  const owner = slot || sessionSlot.get(ses) || 0;
  if (owner) sessionSlot.set(ses, owner);
  ses.setUserAgent(uaForSlot(owner), 'vi-VN,vi,en-US,en');
  try { ses.setSpellCheckerEnabled(false); } catch (_) {} // no red underlines, permanently
  if (headerConfigured.has(ses)) return;
  headerConfigured.add(ses);
  ses.webRequest.onBeforeSendHeaders((details, cb) => {
    // Base clean-Chrome identity first, then THIS session's
    // account sandbox (UA preset, DNT/Sec-GPC, third-party
    // cookie stripping) read live, so a settings change applies
    // to the next request of that partition only.
    const base = identity.normalizeRequestHeaders(
      details.requestHeaders, process.versions.chrome,
      process.platform);
    const ownerSlot = sessionSlot.get(ses) || 0;
    cb({ requestHeaders: ownerSlot
      ? sandbox.applySandboxHeaders(base, sandboxOf(ownerSlot), {
          url: details.url, referrer: details.referrer,
          defaultUA: cleanUA(),
          chromeVersion: process.versions.chrome })
      : base });
  });
  // 1.8.9: one permission policy for account/app/connector/popup
  // sessions. Previously account sessions only allowed muse.ai,
  // so Google/Gemini media + passkey (WebAuthn) requests were
  // denied before the page could even prompt. Trusted auth hosts
  // get media/notifications/fullscreen/clipboard/WebAuthn; other
  // https pages get only the safe set. See identity.js.
  try {
    ses.setPermissionRequestHandler((wc, permission, cb, details) => {
      const url = (details && details.requestingUrl) ||
        (wc && !wc.isDestroyed() ? wc.getURL() : '');
      cb(identity.permissionAllowed(permission, url));
    });
    ses.setPermissionCheckHandler((wc, permission, origin) =>
      identity.permissionAllowed(permission, origin || ''));
  } catch (_) {}
  // Passkey account/authenticator choice: without a listener,
  // discoverable-credential sign-in is cancelled with
  // NotAllowedError even when exactly one credential matches.
  try {
    ses.on('select-webauthn-account', (_e, details, cb) => {
      const first = details && details.accounts && details.accounts[0];
      cb(first ? first.credentialId : null);
    });
    ses.on('select-webauthn-authenticator', (e, cb) => {
      const names = (e && e.authenticators) || [];
      cb(names.includes('platformPasskeys') ? 'platformPasskeys'
        : (names[0] || null));
    });
  } catch (_) {}
  // Security-key (HID/USB) selection for WebAuthn on auth hosts.
  try {
    ses.setDevicePermissionHandler((details) =>
      identity.permissionAllowed(
        details && details.deviceType === 'hid' ? 'hid' : 'usb',
        (details && details.origin) || ''));
  } catch (_) {}
}

/* ---- 1.9.12 per-profile sandbox: session application ----
 * Every hook below is installed on ONE account partition and
 * reads that slot's config live. Apps, the connector vault and
 * the default session never get these hooks. */
const sandboxHooked = new Set();
let blockedPushTimer = null;
function noteBlocked(slot) {
  blockedBySlot.set(slot, (blockedBySlot.get(slot) || 0) + 1);
  // Throttled: the settings UI shows the count, but pushing
  // state per blocked request would flicker the shell.
  if (blockedPushTimer) return;
  blockedPushTimer = setTimeout(() => {
    blockedPushTimer = null;
    pushState();
  }, 1500);
}
function installSandboxHooks(ses, slot) {
  if (sandboxHooked.has(slot)) return;
  sandboxHooked.add(slot);
  // Ad/tracker blocker + no-images. Main frame and protected
  // hosts (muse.ai/anthropic/auth) are never cancelled --
  // see sandbox.shouldBlockRequest/shouldBlockImage.
  ses.webRequest.onBeforeRequest((details, cb) => {
    const cfg = sandboxOf(slot);
    noteSniffed(slot, details.url, details.resourceType);
    let pageUrl = details.referrer || '';
    if (!pageUrl && details.webContentsId) {
      const owner = webContents.fromId(details.webContentsId);
      if (owner && !owner.isDestroyed()) pageUrl = owner.getURL();
    }
    if (sandbox.shouldBlockRequest(cfg, details.url,
        details.resourceType, pageUrl,
        cfg.adblock ? matcherFor(slot) : null)) {
      noteBlocked(slot);
      cb({ cancel: true });
      return;
    }
    if (sandbox.shouldBlockImage(cfg, details.url,
        details.resourceType)) {
      cb({ cancel: true });
      return;
    }
    cb({});
  });
  // Block third-party cookies, response side: drop Set-Cookie
  // when the response host is unrelated to the page host.
  // Honest limit: with no referrer we cannot attribute the
  // response, so it is treated as first-party and kept.
  ses.webRequest.onHeadersReceived((details, cb) => {
    const cfg = sandboxOf(slot);
    if (cfg.blockThirdPartyCookies
        && sandbox.isThirdParty(details.url, details.referrer)) {
      cb({ responseHeaders:
        sandbox.stripSetCookie(details.responseHeaders) });
      return;
    }
    cb({});
  });
}
async function applySandboxCss(wc, cfg, slot) {
  let cosmetic = '';
  if (cfg.adblock && slot) {
    try {
      cosmetic = matcherFor(slot).cosmeticCss(
        new URL(wc.getURL()).hostname);
    } catch (_) {}
  }
  const jobs = [
    ['__sbDarkKey', cfg.darkPages ? sandbox.DARK_CSS : ''],
    ['__sbNoImgKey', cfg.noImages ? sandbox.NO_IMAGES_CSS : ''],
    ['__sbCosmeticKey', cosmetic],
  ];
  for (const [prop, css] of jobs) {
    if (wc[prop]) {
      try { await wc.removeInsertedCSS(wc[prop]); } catch (_) {}
      wc[prop] = '';
    }
    if (css && !wc.isDestroyed()) {
      try { wc[prop] = await wc.insertCSS(css); } catch (_) {}
    }
  }
}
async function applySandboxTimezone(wc, cfg) {
  // CDP Emulation.setTimezoneOverride, fully guarded. Limit:
  // the override lives with the debugger session, so another
  // CDP user detaching (e.g. file attach) can reset it; it is
  // re-applied on dom-ready and on every settings change.
  if (!cfg.timezone && !wc.__sbTimezone) return;
  let attachedHere = false;
  try {
    if (!wc.debugger.isAttached()) {
      wc.debugger.attach('1.3');
      attachedHere = true;
    }
    await wc.debugger.sendCommand('Emulation.setTimezoneOverride',
      { timezoneId: cfg.timezone || '' });
    wc.__sbTimezone = cfg.timezone;
  } catch (_) { /* timezone override is best-effort */ }
  if (attachedHere) {
    try { wc.debugger.detach(); } catch (_) {}
  }
}
function applySandboxToWc(slot, wc) {
  if (!wc || wc.isDestroyed()) return;
  const cfg = sandboxOf(slot);
  try { wc.setUserAgent(uaForSlot(slot)); } catch (_) {}
  try {
    wc.setWebRTCIPHandlingPolicy(cfg.hideWebrtcIp
      ? 'disable_non_proxied_udp' : 'default');
  } catch (_) {}
  applySandboxCss(wc, cfg, slot).catch(() => {});
  applySandboxTimezone(wc, cfg).catch(() => {});
}
function wcsOfSlot(slot) {
  const out = new Set();
  const rec = views.get(slot);
  if (rec && rec.wc) out.add(rec.wc);
  for (const [k, wc] of tabWc) {
    if (k.startsWith(slot + ':') && wc) out.add(wc);
  }
  return [...out].filter((wc) => !wc.isDestroyed());
}
/** Apply one account's sandbox to its partition + open tabs,
 *  live. Other accounts' sessions are untouched. */
function applySandboxSession(slot) {
  slot = Number(slot);
  if (!account(slot)) return { ok: false };
  const ses = session.fromPartition(partitionOf(slot));
  sessionSlot.set(ses, slot);
  configureSessionIdentity(ses, slot);
  installSandboxHooks(ses, slot);
  const cfg = sandboxOf(slot);
  matcherBySlot.delete(slot); // allowlist/URL may have changed
  const rules = sandbox.buildProxyRules(cfg.proxy);
  if (lastProxyRulesBySlot.get(slot) !== rules) {
    lastProxyRulesBySlot.set(slot, rules);
    // Empty rules = proxy off/invalid: force direct so a stale
    // proxy from earlier settings never lingers.
    ses.setProxy(rules ? { proxyRules: rules } : { mode: 'direct' })
      .catch(() => {});
  }
  for (const wc of wcsOfSlot(slot)) applySandboxToWc(slot, wc);
  return { ok: true };
}
// Proxy authentication: Chromium asks via the app 'login'
// event. Answer only for the account that owns the requesting
// webContents/session and only with that account's credentials.
// (SOCKS5 username/password may not be offered by Chromium;
// http/https proxy auth is the supported path.)
app.on('login', (event, wc, _details, authInfo, callback) => {
  if (!authInfo || !authInfo.isProxy || !wc) return;
  const slot = slotByWcId(wc.id)
    || (wc.session && sessionSlot.get(wc.session)) || 0;
  const cfg = slot ? sandboxOf(slot) : null;
  if (cfg && cfg.proxy.enabled && cfg.proxy.username) {
    event.preventDefault();
    callback(cfg.proxy.username, cfg.proxy.password || '');
  }
});
try { app.userAgentFallback = cleanUA(); } catch (_) {}
// No automation surface: pages must not see navigator.webdriver.
// (preload-page.js also scrubs userAgentData brands in the page.)
try { app.commandLine.appendSwitch('disable-blink-features', 'AutomationControlled'); } catch (_) {}
// 1.8.8: no default application menu anywhere. A popup that slips
// past a handler must never show Electron's File/Edit/View/Window
// menu bar (the reported screenshot).
try { Menu.setApplicationMenu(null); } catch (_) {}

/* ---- 1.8.8: popup routing for EVERY webContents ----
 * Installed on web-contents-created, before any page can call
 * window.open, so no guest (account/app/connector webview, sign-in
 * popup, or the shell itself) can spawn a default Electron window.
 * Sign-in popups (Google/Gmail/Gemini, Muse, Meta, Apple,
 * Microsoft, OpenAI, same-site auth, ...) open as a real in-app
 * window on the OPENER'S session/partition with window.opener
 * preserved, no menu bar, clean UA. Unrelated links go to the
 * system browser instead of replacing the current page. */
function installPopupHandler(wc) {
  if (!wc || wc.__muselehaPopupHandler) return;
  wc.__muselehaPopupHandler = true;
  if (wc.getType && wc.getType() !== 'window') {
    try { wc.setUserAgent(uaForWc(wc)); } catch (_) {}
  }
  wc.setWindowOpenHandler(({ url, features }) => {
    // File/Drive link (target=_blank / window.open): background
    // download on this session, original filename, no preview
    // popup/modal and no hand-off to the system browser.
    if (classifyDownloadUrl(url)) {
      startBackgroundDownload(wc, url, '');
      return { action: 'deny' };
    }
    const decision = identity.popupDecision(url, wc.getURL());
    if (decision === 'popup') {
      const parent = BrowserWindow.fromWebContents(wc) || win;
      // Honour the size the sign-in flow asked for (clamped), like
      // a real Chrome popup, instead of forcing one fixed size.
      const feat = {};
      for (const part of String(features || '').split(',')) {
        const [k, v] = part.split('=').map((x) => (x || '').trim());
        if (k) feat[k.toLowerCase()] = Number(v) || v;
      }
      const width = Math.min(900, Math.max(380, Number(feat.width) || 520));
      const height = Math.min(900, Math.max(520, Number(feat.height) || 680));
      return {
        action: 'allow',
        overrideBrowserWindowOptions: {
          width, height, minWidth: 360, minHeight: 480,
          useContentSize: true, center: true, show: true,
          alwaysOnTop: false, skipTaskbar: false,
          parent: parent && !parent.isDestroyed() ? parent : undefined,
          title: 'Đăng nhập',
          icon: path.join(__dirname, 'icon.png'),
          autoHideMenuBar: true,
          backgroundColor: nativeTheme.shouldUseDarkColors ? '#0F1117' : '#FFFFFF',
          webPreferences: {
            // Same session object = same partition/cookies as the
            // opener, so the login lands in the right account.
            session: wc.session,
            preload: path.join(__dirname, 'preload-page.js'),
            contextIsolation: true,
            nodeIntegration: false,
            sandbox: true,
            webviewTag: false,
          },
        },
      };
    }
    if (decision === 'external') shell.openExternal(url).catch(() => {});
    return { action: 'deny' };
  });
  wc.on('did-create-window', (child) => {
    try { child.removeMenu(); } catch (_) {}
    try { child.setMenuBarVisibility(false); } catch (_) {}
    try { child.webContents.setUserAgent(uaForWc(wc)); } catch (_) {}
    // Same session object as the opener (set in the popup options):
    // cookies land in the opener's partition. Re-assert identity on
    // that session and tell the shell when the popup closes so a
    // page still sitting on the sign-in screen can refresh once.
    try { configureSessionIdentity(child.webContents.session); } catch (_) {}
    child.once('closed', () => {
      sendUi({ type: 'auth-popup-closed' });
      pushState();
    });
  });
  // One shared guest context menu (no native-menu popup windows,
  // no duplicate menus from per-attach handlers).
  wc.on('context-menu', (_e, params) => {
    if (wc.__muselehaMain) return; // shell UI keeps its own menus
    const items = [];
    if (params.linkURL && classifyDownloadUrl(params.linkURL)) items.push(
      { label: 'Tải file về máy', click: () => startBackgroundDownload(wc, params.linkURL, '') });
    if (params.linkURL) items.push(
      // 1.9.14: open link in a new tab of the SAME account
      // (same partition/login/sandbox); cap enforced in renderer.
      { label: 'Mở trong thẻ mới', click: () => {
          const slot = slotByWcId(wc.id)
            || (wc.session && sessionSlot.get(wc.session)) || 0;
          if (slot) sendUi({ type: 'tab-new-url', slot,
            url: params.linkURL });
          else shell.openExternal(params.linkURL);
        } },
      { label: 'Open link in browser', click: () => shell.openExternal(params.linkURL) },
      { label: 'Copy link', click: () => require('electron').clipboard.writeText(params.linkURL) },
      { type: 'separator' });
    if (params.isEditable) items.push({ role: 'cut' }, { role: 'copy' }, { role: 'paste' }, { type: 'separator' });
    else if (params.selectionText) items.push({ role: 'copy' }, { type: 'separator' });
    items.push({ role: 'selectAll' }, { label: 'Reload', click: () => wc.reload() });
    const owner = BrowserWindow.fromWebContents(wc) || win;
    Menu.buildFromTemplate(items).popup({ window: owner });
  });
}
app.on('web-contents-created', (_e, wc) => installPopupHandler(wc));

const partitionOf = (slot) => 'persist:acc' + String(slot).padStart(2, '0');
const VAULT_PARTITION = 'persist:vault';
// One-time profile migration from the pre-1.8.2 partition names so
// existing logins survive the rename (accNN / vault).
function migratePartitions() {
  try {
    const dir = path.join(app.getPath('userData'), 'Partitions');
    if (!fs.existsSync(dir)) return;
    for (const slot of config.accounts.map((a) => a.slot)) {
      const nn = String(slot).padStart(2, '0');
      const from = path.join(dir, 'museleha-acc' + nn);
      const to = path.join(dir, 'acc' + nn);
      if (fs.existsSync(from) && !fs.existsSync(to)) fs.renameSync(from, to);
    }
    const vault = path.join(dir, 'vault');
    if (!fs.existsSync(vault)) {
      const olds = fs.readdirSync(dir).filter((n) => n.startsWith('connector-'))
        .map((n) => ({ n, t: fs.statSync(path.join(dir, n)).mtimeMs }))
        .sort((a, b) => b.t - a.t);
      if (olds.length) fs.cpSync(path.join(dir, olds[0].n), vault, { recursive: true });
    }
  } catch (e) { console.error('migratePartitions', e); }
}
function setupVaultSession() {
  const ses = session.fromPartition(VAULT_PARTITION);
  if (configuredSessions.has('vault')) return ses;
  configuredSessions.add('vault');
  configureSessionIdentity(ses);
  ses.on('will-download', (_e, item, wc) => handleDownload(0, item, '', wc));
  return ses;
}
const configuredSessions = new Set();
function setupSession(slot) {
  const ses = session.fromPartition(partitionOf(slot));
  sessionSlot.set(ses, slot);
  if (!configuredSessions.has(slot)) {
    configuredSessions.add(slot);
    configureSessionIdentity(ses, slot); // incl. Google/WebAuthn permissions
    ses.on('will-download', (_e, item, wc) => handleDownload(slot, item, '', wc));
  }
  // 1.9.12: this partition's sandbox (proxy/hooks/UA), live.
  applySandboxSession(slot);
  return ses;
}
function uniquePath(dir, filename) {
  const name = dedupeName(filename, (n) => fs.existsSync(path.join(dir, n)));
  return path.join(dir, name);
}
const pendingDownloadNames = new Map(); // url|drive:<id> -> suggested filename
const driveConfirmRetried = new Set(); // drive ids already retried once
/**
 * Start a background download on the given webContents' session
 * (account partition/cookies preserved). Drive links are rewritten
 * to the direct-download endpoint; the filename hint is keyed by
 * URL and Drive id so redirects cannot lose the original name.
 * No modal, no navigation, no system-browser hand-off, and the
 * finished file is only saved — APK/EXE installers are never
 * auto-opened or run.
 */
function startBackgroundDownload(wc, rawUrl, filenameHint) {
  if (!wc || wc.isDestroyed()) return false;
  const hit = classifyDownloadUrl(rawUrl);
  const url = hit ? hit.downloadUrl : String(rawUrl || '');
  if (!/^https?:/i.test(url)) return false;
  if (filenameHint) {
    pendingDownloadNames.set(url, filenameHint);
    if (hit && hit.driveId) {
      pendingDownloadNames.set('drive:' + hit.driveId, filenameHint);
    }
  }
  try { wc.downloadURL(url); return true; } catch (_) { return false; }
}
function handleDownload(slot, item, label, wc) {
  const acc = slot ? account(slot) : { name: label || 'Ket noi' };
  const dir = path.join(app.getPath('downloads'), 'MuseLEHA', (acc.name || 'Tai khoan ' + slot).replace(/[\\/:*?"<>|]/g, '_'));
  fs.mkdirSync(dir, { recursive: true });
  const url = item.getURL();
  // Redirects (Drive view -> usercontent) change the item URL, so
  // look the hint up across the whole URL chain and by Drive id.
  let chain = [url];
  try { chain = item.getURLChain() || chain; } catch (_) {}
  let suggested = '';
  for (const u of chain) {
    if (!suggested) suggested = pendingDownloadNames.get(u) || '';
    pendingDownloadNames.delete(u);
    const did = driveIdOf(u);
    if (did) {
      if (!suggested) suggested = pendingDownloadNames.get('drive:' + did) || '';
      pendingDownloadNames.delete('drive:' + did);
    }
  }
  let contentDisposition = '';
  try { contentDisposition = item.getContentDisposition() || ''; } catch (_) {}
  const resolved = resolveFilename({
    contentDisposition, suggested,
    electronName: item.getFilename(), url, mime: item.getMimeType(),
  });
  if (resolved.htmlErrorPage) {
    // Drive large-file interstitial: retry once with confirm=t
    // before giving up. Any other HTML (login/permission page) is
    // never saved under the file's name.
    const driveId = driveIdOf(url) ||
      chain.map((u) => driveIdOf(u)).find(Boolean) || '';
    if (driveId && wc && !wc.isDestroyed() &&
        !/[?&]confirm=/.test(url) && !driveConfirmRetried.has(driveId)) {
      driveConfirmRetried.add(driveId);
      try { item.cancel(); } catch (_) {}
      startBackgroundDownload(wc,
        'https://drive.google.com/file/d/' + driveId + '/view', suggested);
      return;
    }
    try { item.cancel(); } catch (_) {}
    sendUi({ type: 'download', slot, filename: resolved.filename, state: 'interrupted', received: 0, total: 0 });
    addLog('downloads', { slot, account: acc.name, filename: resolved.filename, path: '',
      state: 'interrupted', detail: 'Máy chủ trả trang HTML thay vì file (có thể hết phiên đăng nhập), không lưu file lỗi.' });
    notify('MuseLEHA — tải file thất bại',
      `${acc.name || 'Tài khoản ' + slot}: ${resolved.filename} (máy chủ trả trang lỗi, thử mở lại tài khoản rồi tải lại)`, slot);
    return;
  }
  const savePath = uniquePath(dir, resolved.filename);
  item.setSavePath(savePath);
  const total = item.getTotalBytes();
  sendUi({ type: 'download', slot, filename: path.basename(savePath), state: 'started', received: 0, total });
  item.on('updated', (_e, state) => {
    if (state === 'progressing') {
      sendUi({ type: 'download', slot, filename: path.basename(savePath), state: 'progressing',
        received: item.getReceivedBytes(), total: item.getTotalBytes() });
    }
  });
  item.once('done', (_e, state) => {
    sendUi({ type: 'download', slot, filename: path.basename(savePath), state, received: item.getReceivedBytes(), total });
    addLog('downloads', { slot, account: acc.name, filename: path.basename(savePath), path: savePath, state });
    if (state === 'completed') {
      notify('MuseLEHA — đã tải file', `${acc.name || 'Tài khoản ' + slot}: ${path.basename(savePath)}`, slot);
      if (slot) collectTeamDownload(slot, savePath);
    }
  });
}
/* Drafts are keyed per account + tab + thread. A draft is cleared
 * the moment its message is sent (see draftScript send detection),
 * so sent text can never be restored into the composer. */
function draftKey(tabId, urlOrPath) {
  const url = /^https?:/i.test(urlOrPath || '')
    ? urlOrPath : 'https://muse.ai' + (urlOrPath || '/');
  return (tabId || 'tab') + '|' + TabTitle.threadKey(url);
}
function draftFor(slot, wc) {
  const a = account(slot);
  if (!a.drafts) a.drafts = {};
  let pathname = '/';
  try { pathname = new URL(wc.getURL()).pathname; } catch (_) {}
  const key = draftKey(tabIdByWcId(wc.id), pathname);
  if (a.drafts[key]) return a.drafts[key];
  // Legacy single draft (pre-1.8.4): only for its own path, once.
  if (a.draft && a.draft.path === pathname) return a.draft;
  return null;
}
function clearDraft(slot, tabId, urlOrPath, text) {
  const a = account(slot);
  if (!a) return;
  if (!a.drafts) a.drafts = {};
  const key = draftKey(tabId, urlOrPath);
  let changed = false;
  if (a.drafts[key] && (!text || a.drafts[key].text === text)) {
    delete a.drafts[key]; changed = true;
  }
  // Any other tab's copy of the same sent text on the same thread.
  const thread = TabTitle.threadKey(/^https?:/i.test(urlOrPath || '')
    ? urlOrPath : 'https://muse.ai' + (urlOrPath || '/'));
  for (const [k, v] of Object.entries(a.drafts)) {
    if (k.endsWith('|' + thread) && text && v.text === text) {
      delete a.drafts[k]; changed = true;
    }
  }
  if (a.draft && (!text || a.draft.text === text)) { a.draft = null; changed = true; }
  if (changed) saveConfig(true);
}
const injectState = new Map();
function injectAutomation(slot, targetWc, force) {
  const rec = views.get(slot);
  const wc = targetWc || (rec && rec.wc);
  if (!wc || wc.isDestroyed()) return;
  const now = Date.now();
  const prev = injectState.get(wc.id) || { at: 0, url: '' };
  let url = ''; try { url = wc.getURL(); } catch (_) {}
  if (!force && url && url === prev.url) return; // once per document URL
  injectState.set(wc.id, { at: now, url });
  logNav('inject', { slot, wc: wc.id, force: !!force, url: navLog.sanitizeUrl(url) });
  const a = account(slot);
  const draft = draftFor(slot, wc);
  const script = buildPageScript({
    slot,
    // Off: background automation paused, session untouched.
    autoDownload: a.off ? { ...a.settings.autoDownload, on: false }
      : a.settings.autoDownload,
    autoApprove: a.off ? 'off' : a.settings.autoApprove,
    autoApproveSilent: a.settings.autoApproveSilent === true,
    enterToSend: config.settings.enterToSend !== false,
    draft,
    seenUrls: (config.seenDownloads[slot] || []).slice(-500),
  });
  wc.executeJavaScript(script, true).catch(() => {});
  wc.executeJavaScript(draftScript(draft), true).catch(() => {});
}
/**
 * Composer draft capture + restore (separate from page-script automation).
 * Capture: debounced input on the composer -> bridge 'draft' (saved in
 * config by the page-event handler). Restore: after a fresh page load /
 * view recreation, put the saved draft back into the empty composer of
 * the same chat path, once per draft, never overwriting typed text.
 */
function draftScript(draft) {
  return `
(function () {
  window.__muselehaDraft = ${JSON.stringify(draft)};
  function findComposer() {
    var els = document.querySelectorAll('textarea, [contenteditable="true"], [role="textbox"]');
    var best = null;
    els.forEach(function (el) {
      if (el.offsetParent === null) return;
      var r = el.getBoundingClientRect();
      if (r.width < 120 || r.height < 20) return;
      if (!best || r.bottom > best.getBoundingClientRect().bottom) best = el;
    });
    return best;
  }
  function composerText(el) {
    return el.value !== undefined ? el.value : (el.innerText || '');
  }
  function setText(el, text) {
    el.focus();
    if (el.tagName === 'TEXTAREA' || el.tagName === 'INPUT') {
      var proto = el.tagName === 'TEXTAREA' ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;
      Object.getOwnPropertyDescriptor(proto, 'value').set.call(el, text);
      el.dispatchEvent(new Event('input', { bubbles: true }));
      el.dispatchEvent(new Event('change', { bubbles: true }));
    } else {
      document.execCommand('selectAll', false, null);
      if (!document.execCommand('insertText', false, text)) {
        el.textContent = text;
        el.dispatchEvent(new InputEvent('input', { bubbles: true, data: text }));
      }
    }
  }
  function bridge(type, data) {
    try { window.__muselehaBridge && window.__muselehaBridge.send(type, data); } catch (e) {}
  }
  function tryRestore() {
    var d = window.__muselehaDraft;
    if (!d || !d.text) return;
    if ((d.path || '') !== location.pathname) return;
    if (window.__muselehaDraftRestoredFor === d.time) return;
    if (window.__muselehaSentDraft && window.__muselehaSentDraft.text === d.text &&
        window.__muselehaSentDraft.path === d.path) return;
    var el = findComposer();
    if (!el) return;
    if (composerText(el).trim()) { window.__muselehaDraftRestoredFor = d.time; return; }
    window.__muselehaDraftRestoredFor = d.time;
    setText(el, d.text);
  }
  if (!window.__muselehaDraftInstalled) {
    window.__muselehaDraftInstalled = true;
    var timer = null;
    var pendingSend = null; // {path, text, time} awaiting composer clear
    function clearSavedDraft(path, text) {
      window.__muselehaSentDraft = { path: path, text: text };
      if (window.__muselehaDraft && window.__muselehaDraft.text === text) {
        window.__muselehaDraft = null;
      }
      clearTimeout(timer);
      bridge('draft-clear', { path: path, text: text });
    }
    function checkPendingSend() {
      if (!pendingSend) return;
      var el = findComposer();
      var now = el ? composerText(el).trim() : '';
      if (!now) {
        // Composer cleared after send: message went out, the saved
        // draft must die now so it is never restored / resent.
        clearSavedDraft(pendingSend.path, pendingSend.text);
        pendingSend = null;
        return;
      }
      if (Date.now() - pendingSend.time > 15000) pendingSend = null;
    }
    function markSendAttempt() {
      var el = findComposer();
      if (!el) return;
      var text = composerText(el);
      if (!text.trim()) return;
      pendingSend = { path: location.pathname, text: text, time: Date.now() };
      var tries = 0;
      (function poll() {
        checkPendingSend();
        if (pendingSend && tries++ < 40) setTimeout(poll, 250);
      })();
    }
    function isSendButton(btn) {
      if (!btn || btn.disabled) return false;
      var label = ((btn.getAttribute && (btn.getAttribute('aria-label') || '')) + ' ' +
        (btn.innerText || '')).trim().toLowerCase();
      if (/(^|\\s)(send|gửi)(\\s|$)/.test(label)) return true;
      // Icon-only send button hugging the composer's bottom-right.
      var composer = findComposer();
      if (!composer) return false;
      var r = btn.getBoundingClientRect(), cr = composer.getBoundingClientRect();
      return r.width <= 64 && r.height <= 64 &&
        Math.abs(r.bottom - cr.bottom) < 24 && r.right >= cr.right - 80;
    }
    document.addEventListener('click', function (e) {
      var btn = e.target && e.target.closest
        ? e.target.closest('button, [role="button"]') : null;
      if (btn && isSendButton(btn)) markSendAttempt();
    }, true);
    document.addEventListener('keydown', function (e) {
      if (e.key !== 'Enter' || e.shiftKey || e.isComposing) return;
      var el = findComposer();
      if (el && (e.target === el || el.contains(e.target))) markSendAttempt();
    }, true);
    document.addEventListener('input', function (e) {
      var el = findComposer();
      if (!el || (e.target !== el && !el.contains(e.target))) return;
      checkPendingSend();
      clearTimeout(timer);
      timer = setTimeout(function () {
        var c = findComposer();
        if (!c) return;
        var text = composerText(c);
        if (!text.trim()) {
          // Composer emptied (sent or cleared by hand): no draft.
          bridge('draft-clear', { path: location.pathname, text: '' });
          if (window.__muselehaDraft &&
              window.__muselehaDraft.path === location.pathname) {
            window.__muselehaDraft = null;
          }
          return;
        }
        if (window.__muselehaSentDraft &&
            window.__muselehaSentDraft.text === text &&
            window.__muselehaSentDraft.path === location.pathname &&
            pendingSend === null && !document.hasFocus()) return;
        bridge('draft', { path: location.pathname, text: text });
      }, 400);
    }, true);
    // SPA navigation / late composer mount: keep checking for a draft
    // belonging to the current path (restore is once-per-draft guarded).
    // No polling: restore once on inject; send-clear via click/input.
  }
  tryRestore();
  return 'draft-ready';
})()`;
}
function markSeen(slot, url) {
  const arr = config.seenDownloads[slot] || (config.seenDownloads[slot] = []);
  if (!arr.includes(url)) { arr.push(url); config.seenDownloads[slot] = arr.slice(-1000); saveConfig(); }
}

function slotByWcId(id) {
  for (const [slot, rec] of views) if (rec.wc && rec.wc.id === id) return slot;
  for (const [key, wc] of tabWc) if (wc && wc.id === id) return Number(key.split(':')[0]) || 0;
  return 0;
}
function tabIdByWcId(id) {
  for (const [key, wc] of tabWc) {
    if (wc && wc.id === id) return key.slice(key.indexOf(':') + 1);
  }
  return '';
}
const configuredAppSessions = new Set();
function setupAppSession(appId, accountId, label) {
  const partition = appsCatalog.partitionOf(appId, accountId);
  const ses = session.fromPartition(partition);
  if (!configuredAppSessions.has(partition)) {
    configuredAppSessions.add(partition);
    configureSessionIdentity(ses); // incl. Google/WebAuthn permissions
    ses.on('will-download', (_e, item, wc) => handleDownload(0, item, label || 'Ung dung', wc));
  }
  return ses;
}
function attachAppWebContents(msg, wc) {
  setupAppSession(msg.appId, msg.accountId, msg.label);
  appWc.set(msg.appId + ':' + msg.accountId, wc);
  wc.setUserAgent(cleanUA());
  if (wc.__muselehaAppAttached) return;
  wc.__muselehaAppAttached = true;
  installPopupHandler(wc); // sign-in popups in-app, same partition
  wc.on('will-navigate', (e, url) => {
    if (classifyDownloadUrl(url)) {
      e.preventDefault();
      startBackgroundDownload(wc, url, '');
      return;
    }
    // External link from an app page -> system browser; same-service
    // and auth navigation stays in the app.
    let host = '';
    try { host = new URL(url).hostname; } catch (_) {}
    let cur = '';
    try { cur = new URL(wc.getURL()).hostname; } catch (_) {}
    if (identity.isExternalLink(url, wc.getURL())) {
      e.preventDefault();
      shell.openExternal(url).catch(() => {});
    }
  });
  wc.on('before-input-event', (e, input) => {
    if (input.type !== 'keyDown') return;
    const mod = input.control || input.meta;
    const key = (input.key || '').toLowerCase();
    if (mod && key === 't') { e.preventDefault(); sendUi({ type: 'tab-new' }); }
    else if (mod && key === 'w') { e.preventDefault(); sendUi({ type: 'tab-close' }); }
    else if (input.control && key === 'tab') { e.preventDefault(); sendUi({ type: 'tab-cycle', shift: !!input.shift }); }
    else if (mod && key === 'k') { e.preventDefault(); sendUi({ type: 'palette-open' }); }
    else if (mod && (key === '=' || key === '+')) { e.preventDefault(); sendUi({ type: 'zoom-step', dir: 1 }); }
    else if (mod && key === '-') { e.preventDefault(); sendUi({ type: 'zoom-step', dir: -1 }); }
    else if (mod && key === '0') { e.preventDefault(); sendUi({ type: 'zoom-reset' }); }
  });
}
// Attach main-process behaviour to a renderer-owned <webview> once it
// registers its webContents id. Navigation, popups, automation
// injection and crash recovery all live here; layout does not.
function attachWebContents(slot, wc) {
  setupSession(slot);
  wc.setUserAgent(uaForSlot(slot));
  applySandboxToWc(slot, wc); // WebRTC policy, dark/no-images, tz
  try { wc.setBackgroundThrottling(false); } catch (_) {}
  if (wc.__muselehaAttached) return;
  wc.__muselehaAttached = true;
  installPopupHandler(wc); // sign-in popups in-app, same partition
  wc.on('will-navigate', (e, url) => {
    if (classifyDownloadUrl(url)) {
      e.preventDefault();
      logNav('will-navigate-download', { slot, url: navLog.sanitizeUrl(url) });
      startBackgroundDownload(wc, url, '');
      return;
    }
    let host = '';
    try { host = new URL(url).hostname; } catch (_) {}
    if (identity.isExternalLink(url, wc.getURL())) {
      e.preventDefault();
      logNav('will-navigate-external', { slot, url: navLog.sanitizeUrl(url) });
      shell.openExternal(url);
    }
  });
  wc.on('did-start-navigation', (e) => {
    if (e.isMainFrame) logNav('nav-start', { slot, wc: wc.id,
      sameDoc: !!e.isSameDocument, redirect: !!e.isRedirect,
      url: navLog.sanitizeUrl(e.url) });
  });
  wc.on('did-fail-load', (e, code, desc, url, isMainFrame) => {
    if (isMainFrame) logNav('nav-fail', { slot, code,
      url: navLog.sanitizeUrl(url) });
  });
  wc.on('dom-ready', () => {
    injectAutomation(slot, wc);
    applySandboxToWc(slot, wc); // CSS/tz are per-document
  });
  wc.on('did-finish-load', () => applySandboxToWc(slot, wc));
  wc.on('render-process-gone', (_e, details) => {
    logNav('render-gone', { slot, reason: details && details.reason });
    /* manual reload only; never auto-load */
  });
  wc.on('did-navigate', (_e, url) => {
    const a = account(slot);
    if (/muse\.ai/i.test(url)) { a.lastUrl = url; saveConfig(); }
    sendUi({ type: 'nav-state', slot, url, canBack: wc.navigationHistory.canGoBack(), canForward: wc.navigationHistory.canGoForward() });
  });
  wc.on('did-start-loading', () => sendUi({ type: 'loading', slot, loading: true }));
  wc.on('did-stop-loading', () => {
    sendUi({ type: 'loading', slot, loading: false });
  });
  wc.on('page-title-updated', (_e, title) => sendUi({ type: 'title', slot, title }));
  wc.on('destroyed', () => {
    if (views.get(slot) && views.get(slot).wc === wc) views.delete(slot);
    for (const [k, v] of tabWc) if (v === wc) tabWc.delete(k);
  });
  wc.on('before-input-event', (e, input) => {
    if (input.type !== 'keyDown') return;
    const mod = input.control || input.meta;
    const key = (input.key || '').toLowerCase();
    if (mod && key === 't') { e.preventDefault(); sendUi({ type: 'tab-new' }); }
    else if (mod && key === 'w') { e.preventDefault(); sendUi({ type: 'tab-close' }); }
    else if (input.control && key === 'tab') {
      e.preventDefault(); sendUi({ type: 'tab-cycle', shift: !!input.shift });
    } else if (mod && key === 'k') { e.preventDefault(); sendUi({ type: 'palette-open' }); }
    else if (mod && key === 'f') { e.preventDefault(); sendUi({ type: 'find-open' }); }
    else if (mod && (key === '=' || key === '+')) { e.preventDefault(); sendUi({ type: 'zoom-step', dir: 1 }); }
    else if (mod && key === '-') { e.preventDefault(); sendUi({ type: 'zoom-step', dir: -1 }); }
    else if (mod && key === '0') { e.preventDefault(); sendUi({ type: 'zoom-reset' }); }
  });
}
function destroyView(slot) {
  logNav('destroy-view', { slot });
  views.delete(slot);
  for (const k of [...tabWc.keys()]) if (k.startsWith(slot + ':')) tabWc.delete(k);
  sendUi({ type: 'destroy-webview', slot });
}
function enforceWarmLimit() {
  const limit = Math.max(config.settings.warmLimit || 15, 15);
  while (views.size > limit) {
    let oldest = null;
    for (const [slot, rec] of views) {
      if (slot === activeSlot || runningJobs.has(slot) || account(slot).settings.keepAlive) continue;
      if (!oldest || rec.lastUsed < views.get(oldest).lastUsed) oldest = slot;
    }
    if (!oldest) break;
    destroyView(oldest);
  }
}
function lastUsedSlot() {
  const created = config.accounts.filter((a) => a.created);
  if (!created.length) return 0;
  return created.slice().sort((x, y) => (y.lastOpened || 0) - (x.lastOpened || 0))[0].slot;
}
function openAccount(slot, opts) {
  const a = account(slot);
  if (!a || !a.created) return { ok: false, error: 'Tài khoản chưa được tạo.' };
  const lockedPr = (opts && opts.internal)
    ? null : accountProfileLocked(slot);
  if (lockedPr) {
    sendUi({ type: 'pin-required', profileId: lockedPr.id,
      profileName: lockedPr.name, slot });
    return { ok: false, pinRequired: true,
      profileId: lockedPr.id,
      error: 'Hồ sơ ' + lockedPr.name + ' đang khoá PIN.' };
  }
  // Sleeping accounts never load a page; wake first (1.9.11).
  if (accountState.sleepModeOf(a) !== 0) {
    return { ok: false, error: 'Tài khoản đang ngủ đông — đánh thức trước.' };
  }
  setupSession(slot);
  activeSlot = slot;
  config.activeSlot = slot;
  a.lastOpened = Date.now();
  const rec = views.get(slot);
  if (rec) rec.lastUsed = Date.now();
  saveConfig();
  // Renderer creates/shows the <webview> for the active slot from
  // state; an existing element is only unhidden, never reloaded.
  logNav('open-account', { slot, warm: !!rec });
  pushState();
  sendUi({ type: 'ensure-webview', slot });
  enforceWarmLimit();
  if (rec && rec.wc && !rec.wc.isDestroyed()) {
    sendUi({ type: 'nav-state', slot, url: rec.wc.getURL(),
      canBack: rec.wc.navigationHistory.canGoBack(),
      canForward: rec.wc.navigationHistory.canGoForward() });
  }
  return { ok: true };
}
async function ensureViewForJob(slot) {
  const lockedPr = accountProfileLocked(slot);
  if (lockedPr) {
    throw new Error('Hồ sơ ' + lockedPr.name
      + ' đang khoá PIN — mở khoá trước khi chạy việc nền.');
  }
  setupSession(slot);
  sendUi({ type: 'ensure-webview', slot });
  const start = Date.now();
  while (Date.now() - start < 15000) {
    const rec = views.get(slot);
    if (rec && rec.wc && !rec.wc.isDestroyed()) { rec.lastUsed = Date.now(); return rec; }
    await sleep(250);
  }
  throw new Error('webview not ready for slot ' + slot);
}
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
async function waitLoaded(wc, timeoutMs) {
  const start = Date.now();
  while (wc.isLoading() && Date.now() - start < timeoutMs) await sleep(300);
  await sleep(1200);
}
async function runJob(job, occurrence, isCatchUp) {
  logNav('job-run', { slot: job.slot, catchUp: !!isCatchUp });
  const slot = job.slot;
  const occId = schedule.occurrenceId(job, occurrence);
  if (config.runState[occId]) return;
  config.runState[occId] = 'running';
  saveConfig(true);
  runningJobs.add(slot);
  const a = account(slot);
  let result = 'ok';
  let attachWarning = '';
  try {
    const rec = await ensureViewForJob(slot);
    const wc = rec.wc;
    if (job.target === 'url' && job.url) await wc.loadURL(job.url).catch(() => {});
    else if (job.target === 'new') {
      if (!/muse\.ai/i.test(wc.getURL())) await wc.loadURL(HOME_URL).catch(() => {});
      await waitLoaded(wc, 30000);
      injectAutomation(slot);
      await wc.executeJavaScript('window.__muselehaNewChat && window.__muselehaNewChat()', true).catch(() => {});
      await sleep(1500);
    }
    await waitLoaded(wc, 30000);
    injectAutomation(slot);
    await sleep(600);
    const att = attachmentPaths(job);
    if (att.missing.length) attachWarning = 'thiếu file: ' + att.missing.join(', ');
    if (att.ok.length) {
      const ar = await attachFilesToComposer(wc, att.ok);
      if (!ar.ok) {
        attachWarning = (attachWarning ? attachWarning + '; ' : '') +
          'không đính kèm được ' + att.ok.map((f) => path.basename(f)).join(', ') + ' (' + ar.error + ')';
      }
    }
    const sendScript = `window.__muselehaSend ? window.__muselehaSend(${JSON.stringify(job.prompt)}) : 'error: chưa tiêm được script'`;
    result = await Promise.race([
      wc.executeJavaScript(sendScript, true),
      sleep(60000).then(() => 'error: quá thời gian chờ gửi'),
    ]);
  } catch (e) {
    result = 'error: ' + e.message;
  } finally {
    runningJobs.delete(slot);
    enforceWarmLimit();
    }
  const ok = result === 'ok';
  a.draft = null; // job prompt must not be captured/restored as a user draft
  if (a.drafts) {
    for (const [k, v] of Object.entries(a.drafts)) {
      if (v.text === job.prompt) delete a.drafts[k];
    }
  }
  config.runState[occId] = ok ? 'done' : 'failed';
  if (job.repeat === 'once') job.enabled = false;
  saveConfig(true);
  const detail = [ok ? '' : result, attachWarning].filter(Boolean).join('; ');
  addLog('jobs', { slot, account: a.name, jobId: job.id, prompt: job.prompt.slice(0, 120),
    scheduled: occurrence.getTime(), catchUp: !!isCatchUp,
    state: ok ? (attachWarning ? 'done-missing-attachments' : 'done') : 'failed', detail });
  notify(!ok ? 'MuseLEHA — gửi việc theo lịch thất bại'
      : attachWarning ? 'MuseLEHA — đã gửi việc nhưng thiếu file đính kèm'
      : 'MuseLEHA — đã gửi việc theo lịch',
    `${a.name || 'Tài khoản ' + slot}: ${job.prompt.slice(0, 80)}${detail ? ' (' + detail + ')' : ''}`, slot);
  pushState();
}
function schedulerTick() {
  const now = new Date();
  for (const job of config.jobs) {
    if (!job.enabled || !account(job.slot).created) continue;
    if (account(job.slot).off) continue; // paused while Off, job kept
    const occ = schedule.lastOccurrence(job, now);
    if (!occ) continue;
    if (job.createdAt && occ.getTime() < job.createdAt - 60000) continue;
    const occId = schedule.occurrenceId(job, occ);
    if (config.runState[occId]) continue;
    const lateMs = now - occ;
    if (lateMs <= 2 * 3600 * 1000) {
      runJob(job, occ, lateMs > 5 * 60 * 1000);
    } else {
      config.runState[occId] = 'missed';
      if (job.repeat === 'once') job.enabled = false;
      saveConfig(true);
      addLog('jobs', { slot: job.slot, account: account(job.slot).name, jobId: job.id,
        prompt: job.prompt.slice(0, 120), scheduled: occ.getTime(), state: 'missed',
        detail: 'Lỡ quá 2 giờ (máy/app tắt), không chạy bù.' });
      notify('MuseLEHA — lỡ lịch gửi việc',
        `${account(job.slot).name || 'Tài khoản ' + job.slot}: ${job.prompt.slice(0, 80)}`, job.slot);
      pushState();
    }
  }
  if (autoBackupDue(new Date())) runAutoBackup('schedule');
  config.lastSchedulerCheck = now.getTime();
  saveConfig();
}


const jobsDir = () => path.join(app.getPath('userData'), 'jobs');
const jobDir = (id) => path.join(jobsDir(), String(id).replace(/[^a-zA-Z0-9_-]/g, ''));
function thumbFor(filePath) {
  if (!/\.(png|jpe?g|gif|webp|bmp)$/i.test(filePath)) return '';
  try {
    const img = nativeImage.createFromPath(filePath);
    if (img.isEmpty()) return '';
    return img.resize({ width: 72 }).toDataURL();
  } catch (_) { return ''; }
}
function fileInfo(filePath) {
  try {
    const st = fs.statSync(filePath);
    if (!st.isFile()) return null;
    return { name: path.basename(filePath), size: st.size, sourcePath: filePath, thumb: thumbFor(filePath) };
  } catch (_) { return null; }
}
/** Copy picked files into userData/jobs/<jobId>/, prune removed, return stored list. */
function storeAttachments(job) {
  const dir = jobDir(job.id);
  fs.mkdirSync(dir, { recursive: true });
  const out = [];
  const keep = new Set();
  for (const att of job.attachments || []) {
    let stored = att.stored || '';
    if (att.sourcePath && fs.existsSync(att.sourcePath)) {
      stored = uniquePath(dir, att.name || path.basename(att.sourcePath));
      fs.copyFileSync(att.sourcePath, stored);
      stored = path.basename(stored);
    }
    if (!stored || !fs.existsSync(path.join(dir, stored))) continue;
    keep.add(stored);
    out.push({ name: att.name || stored, size: fs.statSync(path.join(dir, stored)).size, stored });
  }
  for (const f of fs.readdirSync(dir)) {
    if (!keep.has(f)) { try { fs.unlinkSync(path.join(dir, f)); } catch (_) {} }
  }
  return out;
}
function attachmentPaths(job) {
  const dir = jobDir(job.id);
  const ok = [];
  const missing = [];
  for (const att of job.attachments || []) {
    const p = att.stored ? path.join(dir, att.stored) : '';
    if (p && fs.existsSync(p)) ok.push(p);
    else missing.push(att.name || att.stored || 'file');
  }
  return { ok, missing };
}
async function attachFilesToComposer(wc, files, slot) {
  if (!files.length) return { ok: true };
  injectAutomation(slot || slotByWcId(wc.id) || activeSlot || 0, wc);
  let attached = false;
  try {
    if (!wc.debugger.isAttached()) wc.debugger.attach('1.3');
    const { root } = await wc.debugger.sendCommand('DOM.getDocument', { depth: 1 });
    const findInput = async () => {
      const r = await wc.debugger.sendCommand('DOM.querySelector',
        { nodeId: root.nodeId, selector: 'input[type="file"]' });
      return r.nodeId || 0;
    };
    let nodeId = await findInput();
    if (!nodeId) {
      await wc.executeJavaScript('window.__muselehaClickAttach && window.__muselehaClickAttach()', true).catch(() => {});
      await sleep(900);
      nodeId = await findInput();
    }
    if (!nodeId) throw new Error('không tìm thấy nút đính kèm');
    await wc.debugger.sendCommand('DOM.setFileInputFiles', { files, nodeId });
    attached = true;
  } catch (e) {
    return { ok: false, error: e.message };
  } finally {
    try { if (wc.debugger.isAttached()) wc.debugger.detach(); } catch (_) {}
  }
  if (attached) {
    // Wait for upload preview (file name or image preview near composer).
    const names = files.map((f) => path.basename(f));
    for (let i = 0; i < 16; i++) {
      const seen = await wc.executeJavaScript(
        `window.__muselehaPreviewHas ? window.__muselehaPreviewHas(${JSON.stringify(names)}) : false`, true).catch(() => false);
      if (seen) break;
      await sleep(500);
    }
    await sleep(800);
  }
  return { ok: true };
}
/* ---- Team fast bus ----
 * Files move account-to-account in-app: output downloaded by one
 * account is collected and attached to the next account's composer
 * immediately (waking that account), with no manual folder handling.
 * Documents/MuseLEHA/Team/<workflow>/{input,output,review,final} is
 * silent storage/audit only. If muse.ai blocks attachment injection,
 * the step pauses as needs-manual-attach with paths on the clipboard
 * and a one-click attach retry in the Team panel. */
const teamTimers = new Map(); // workflowId -> timeout
let pendingManualSend = null; // {slot, path, transferId}
function teamWorkspace(wf) {
  return path.join(app.getPath('documents'), 'MuseLEHA', 'Team',
    teamBus.safeFolderName(wf.name, wf.id));
}
function fileHash(filePath) {
  try {
    return crypto.createHash('sha256').update(fs.readFileSync(filePath)).digest('hex');
  } catch (_) { return ''; }
}
function stageFileInfo(filePath) {
  try {
    const st = fs.statSync(filePath);
    return { name: path.basename(filePath), path: filePath, size: st.size,
      time: st.mtimeMs, hash: fileHash(filePath) };
  } catch (_) { return null; }
}
function teamStageFiles(wf) {
  const out = { input: [], output: [], review: [], final: [] };
  try {
    const root = wf.workspace || teamWorkspace(wf);
    for (const stage of teamBus.STAGES) {
      const dir = path.join(root, stage);
      if (!fs.existsSync(dir)) continue;
      out[stage] = fs.readdirSync(dir)
        .map((n) => stageFileInfo(path.join(dir, n))).filter(Boolean)
        .sort((a, b) => a.time - b.time);
    }
  } catch (_) {}
  return out;
}
function ensureTeamWorkspace(wf) {
  const root = teamWorkspace(wf);
  for (const stage of teamBus.STAGES) {
    fs.mkdirSync(path.join(root, stage), { recursive: true });
  }
  wf.workspace = root;
  // Copy declared input files into input/ (dedupe by content hash).
  const existing = new Set(teamStageFiles(wf).input.map((f) => f.hash));
  for (const f of wf.inputFiles || []) {
    if (!f.path || !fs.existsSync(f.path)) continue;
    const hash = fileHash(f.path);
    if (existing.has(hash)) continue;
    const dest = uniquePath(path.join(root, 'input'), f.name || path.basename(f.path));
    fs.copyFileSync(f.path, dest);
    existing.add(hash);
  }
  return root;
}
/* ---- 1.8.9: one common Team frame ----
 * User + every Muse/app share config.teamChat: messages, product
 * cards and system events in chronological threads. Sending from
 * the frame relays into each target's real composer (attach +
 * __muselehaSend), it is not just a log line any more. */
function addTeamMessage(input) {
  const msg = teamModel.normalizeMessage(input);
  if (!Array.isArray(config.teamChat)) config.teamChat = [];
  config.teamChat.push(msg);
  config.teamChat = config.teamChat.slice(-300);
  saveConfig(true);
  sendUi({ type: 'team-message', message: msg });
  pushState();
  return msg;
}
function updateTeamMessage(id, patch) {
  const msg = (config.teamChat || []).find((m) => m.id === id);
  if (!msg) return null;
  Object.assign(msg, patch);
  saveConfig(true);
  sendUi({ type: 'team-message', message: msg });
  pushState();
  return msg;
}
async function relayToAccount(slot, message, paths) {
  openAccount(slot);
  const rec = await ensureViewForJob(slot);
  await waitLoaded(rec.wc, 20000);
  injectAutomation(slot, rec.wc);
  await sleep(400);
  if (paths && paths.length) {
    const ar = await attachFilesToComposer(rec.wc, paths, slot);
    if (!ar.ok) return { ok: false, error: ar.error };
    await sleep(600);
  }
  const text = String(message || '').trim() ||
    (paths && paths.length
      ? 'Đã gửi kèm file: ' + paths.map((f) => path.basename(f)).join(', ')
      : '');
  if (!text) return { ok: true };
  const result = await Promise.race([
    rec.wc.executeJavaScript(
      'window.__muselehaSend ? window.__muselehaSend(' +
        JSON.stringify(text) + ') : "error: chưa tiêm được script"', true),
    sleep(60000).then(() => 'error: quá thời gian chờ gửi'),
  ]);
  return result === 'ok' ? { ok: true }
    : { ok: false, error: String(result) };
}
async function relayToApp(key, message, paths) {
  const wc = appWc.get(String(key));
  if (!wc || wc.isDestroyed()) {
    return { ok: false, error: 'Ứng dụng chưa mở — hãy mở app đó trước.' };
  }
  if (paths && paths.length) {
    const ar = await attachFilesToComposer(wc, paths).catch(
      (e) => ({ ok: false, error: e.message }));
    if (!ar.ok) return ar;
    await sleep(600);
  }
  const text = String(message || '').trim();
  if (!text) return { ok: true };
  // Generic composer injection for cross-app targets (Gemini /
  // ChatGPT / Meta AI / custom): set text, then Enter/send button.
  const script = `(function(){var els=document.querySelectorAll(
    'textarea,[contenteditable="true"],[role="textbox"]');var best=null;
    els.forEach(function(el){if(el.offsetParent===null)return;
      var r=el.getBoundingClientRect();if(r.width<120||r.height<20)return;
      if(!best||r.bottom>best.getBoundingClientRect().bottom)best=el;});
    if(!best)return 'not-found';best.focus();
    if(best.tagName==='TEXTAREA'||best.tagName==='INPUT'){
      var proto=best.tagName==='TEXTAREA'?HTMLTextAreaElement.prototype
        :HTMLInputElement.prototype;
      Object.getOwnPropertyDescriptor(proto,'value').set
        .call(best,${JSON.stringify(text)});
      best.dispatchEvent(new Event('input',{bubbles:true}));
    }else{document.execCommand('selectAll',false,null);
      document.execCommand('insertText',false,${JSON.stringify(text)});}
    return 'ok';})()`;
  const set = await wc.executeJavaScript(script, true).catch(() => 'error');
  if (set !== 'ok') return { ok: false, error: 'Không tìm thấy ô soạn tin của ứng dụng.' };
  await sleep(500);
  wc.sendInputEvent({ type: 'keyDown', keyCode: 'Return' });
  wc.sendInputEvent({ type: 'keyUp', keyCode: 'Return' });
  return { ok: true };
}
function addTransfer(entry) {
  if (!config.teamTransfers) config.teamTransfers = [];
  const rec = { id: 'tr' + Date.now().toString(36) +
      Math.random().toString(36).slice(2, 6),
    time: Date.now(), progress: 0, status: 'queued', ...entry };
  config.teamTransfers.unshift(rec);
  config.teamTransfers = config.teamTransfers.slice(0, 100);
  saveConfig();
  sendUi({ type: 'team-transfer', transfer: rec });
  pushState();
  return rec;
}
function updateTransfer(rec, patch) {
  Object.assign(rec, patch);
  saveConfig();
  sendUi({ type: 'team-transfer', transfer: rec });
  pushState();
}
function teamLog(wf, detail) {
  addLog('team', { workflowId: wf.id, workflow: wf.name, detail });
}
async function sendTeamStep(wf) {
  const pipe = wf.pipeline;
  const steps = teamBus.pipelineSteps(wf.rounds);
  const info = steps[pipe.index];
  if (!info) { pipe.status = 'done'; pipe.updatedAt = Date.now(); saveConfig(true); pushState(); return; }
  const slot = wf.roles[info.step];
  const stageFiles = teamStageFiles(wf);
  const files = teamBus.dedupeFiles(
    teamBus.filesForStep(info.step, info.round, stageFiles))
    .filter((f) => fs.existsSync(f.path));
  pipe.step = info.step;
  pipe.round = info.round;
  pipe.status = 'sending';
  pipe.updatedAt = Date.now();
  const transfers = files.map((f) => addTransfer({
    workflowId: wf.id, workflow: wf.name, step: info.step, round: info.round,
    fromSlot: pipe.lastSlot || 0, toSlot: slot,
    name: f.name, size: f.size, status: 'attaching', progress: 30 }));
  saveConfig(true); pushState();
  try {
    openAccount(slot); // wake the next Muse immediately
    const rec = await ensureViewForJob(slot);
    const wc = rec.wc;
    await waitLoaded(wc, 20000);
    injectAutomation(slot, wc);
    await sleep(500);
    if (files.length) {
      const ar = await attachFilesToComposer(wc, files.map((f) => f.path), slot);
      if (!ar.ok) {
        // muse.ai DOM blocked injection: pause for one-click manual
        // attach, paths on clipboard, prompt staged in composer.
        require('electron').clipboard.writeText(files.map((f) => f.path).join('\n'));
        transfers.forEach((t) => updateTransfer(t,
          { status: 'needs-manual-attach', progress: 50 }));
        pipe.status = 'needs-manual-attach';
        pipe.pendingFiles = files.map((f) => f.path);
        teamLog(wf, 'Không đính kèm tự động được (' + ar.error +
          '); đường dẫn file đã copy, bấm "Đính kèm ngay" trong panel Đội Muse.');
        saveConfig(true); pushState();
        return;
      }
      transfers.forEach((t) => updateTransfer(t, { status: 'attached', progress: 80 }));
    }
    const own = teamBus.ownershipText(wf);
    const merge = info.step === 'chot' ? teamBus.mergeChecklist(wf) : '';
    const prompt = workflows.stepPrompt(wf, info.step, info.round) +
      (own ? '\n\n' + own : '') + (merge ? '\n\n' + merge : '') +
      (files.length ? '\n\nFile chuyển kèm: ' + files.map((f) => f.name).join(', ') : '');
    const result = await Promise.race([
      wc.executeJavaScript(
        `window.__muselehaSend ? window.__muselehaSend(${JSON.stringify(prompt)}) : 'error: chưa tiêm được script'`, true),
      sleep(60000).then(() => 'error: quá thời gian chờ gửi'),
    ]);
    if (result !== 'ok') throw new Error(String(result));
    transfers.forEach((t) => updateTransfer(t, { status: 'sent', progress: 100 }));
    pipe.status = 'waiting-output';
    pipe.sentAt = Date.now();
    pipe.lastSlot = slot;
    pipe.updatedAt = Date.now();
    teamLog(wf, 'Đã gửi bước ' + teamBus.ROLE_LABELS[info.step] +
      ' vòng ' + info.round + ' cho ' + (account(slot).name || 'Tài khoản ' + slot) +
      (files.length ? ' kèm ' + files.length + ' file.' : '.'));
    saveConfig(true); pushState();
    // No output file within the interval: advance anyway so the
    // pipeline never stalls (checker still gets input/output so far).
    clearTimeout(teamTimers.get(wf.id));
    teamTimers.set(wf.id, setTimeout(() => {
      const cur = config.workflows.find((x) => x.id === wf.id);
      if (cur && cur.pipeline && cur.pipeline.status === 'waiting-output' &&
          cur.pipeline.index === pipe.index) {
        teamLog(cur, 'Hết thời gian chờ file, tự chuyển bước tiếp.');
        advanceTeam(cur, 'timeout');
      }
    }, Math.max(1, wf.intervalMinutes) * 60000));
  } catch (e) {
    transfers.forEach((t) => updateTransfer(t, { status: 'failed', progress: 0 }));
    pipe.status = 'failed';
    pipe.error = e.message;
    pipe.updatedAt = Date.now();
    teamLog(wf, 'Bước ' + teamBus.ROLE_LABELS[info.step] + ' thất bại: ' + e.message);
    saveConfig(true); pushState();
  }
}
function advanceTeam(wf, reason) {
  const pipe = wf.pipeline;
  if (!pipe) return;
  clearTimeout(teamTimers.get(wf.id));
  pipe.index += 1;
  pipe.updatedAt = Date.now();
  const steps = teamBus.pipelineSteps(wf.rounds);
  const next = steps[pipe.index];
  if (!next) {
    pipe.status = 'done';
    teamLog(wf, 'Hoàn thành pipeline Làm → Kiểm chéo → Chốt final.');
    notify('MuseLEHA — Đội Muse xong', wf.name + ': bản final ở thư mục final.', wf.roles.chot);
    saveConfig(true); pushState();
    return;
  }
  if (next.step === 'chot' && wf.haGate && !pipe.gateApproved) {
    pipe.status = 'waiting-approval';
    pipe.step = 'chot';
    teamLog(wf, 'Chờ duyệt một chạm trước bước Chốt final.');
    notify('MuseLEHA — chờ duyệt Chốt', wf.name, wf.roles.chot);
    saveConfig(true); pushState();
    return;
  }
  saveConfig(true); pushState();
  sendTeamStep(wf);
}
function collectTeamDownload(slot, savePath) {
  for (const wf of config.workflows) {
    const pipe = wf.pipeline;
    if (!pipe || pipe.status !== 'waiting-output') continue;
    const info = teamBus.pipelineSteps(wf.rounds)[pipe.index];
    if (!info || wf.roles[info.step] !== slot) continue;
    ensureTeamWorkspace(wf);
    const stage = teamBus.STEP_STAGE[info.step];
    const hash = fileHash(savePath);
    const existing = teamStageFiles(wf)[stage];
    let dest = savePath;
    if (!existing.some((f) => f.hash === hash)) {
      dest = uniquePath(path.join(wf.workspace, stage), path.basename(savePath));
      fs.copyFileSync(savePath, dest);
    }
    const infoFile = stageFileInfo(dest);
    addTransfer({ workflowId: wf.id, workflow: wf.name, step: info.step,
      round: info.round, fromSlot: slot, toSlot: 0,
      name: path.basename(dest), size: infoFile ? infoFile.size : 0,
      status: 'collected', progress: 100 });
    addTeamMessage({ kind: 'product', threadId: 'wf:' + wf.id,
      threadLabel: wf.name,
      from: { kind: 'muse', slot,
        label: account(slot).name || 'Tài khoản ' + slot,
        color: account(slot).color },
      text: 'Sản phẩm bước ' + teamBus.ROLE_LABELS[info.step] +
        ' vòng ' + info.round + ': ' + path.basename(dest),
      files: [{ name: path.basename(dest),
        size: infoFile ? infoFile.size : 0, path: dest,
        thumb: thumbFor(dest) }],
      status: 'awaiting-approval' });
    teamLog(wf, 'Đã thu file ' + path.basename(dest) + ' vào ' + stage +
      '/, chuyển ngay bước tiếp.');
    saveConfig(true); pushState();
    // Debounce: several output files in a row are collected together,
    // then the next account is woken with all of them attached.
    clearTimeout(teamTimers.get(wf.id));
    teamTimers.set(wf.id, setTimeout(() => {
      const cur = config.workflows.find((x) => x.id === wf.id);
      if (cur && cur.pipeline && cur.pipeline.status === 'waiting-output' &&
          cur.pipeline.index === pipe.index) advanceTeam(cur, 'output-collected');
    }, 2000));
    return;
  }
}
async function attachToAccount(slot, files) {
  openAccount(slot);
  const rec = await ensureViewForJob(slot);
  await waitLoaded(rec.wc, 20000);
  injectAutomation(slot, rec.wc);
  await sleep(400);
  return attachFilesToComposer(rec.wc, files, slot);
}
function collectEntries() {
  const userData = app.getPath('userData');
  const entries = [];
  const meta = { app: 'MuseLEHA Desktop',
    version: require('./package.json').version, platform: 'win32',
    createdAt: new Date().toISOString(), encrypted: true,
    includesPartitions: true,
    warning: 'File chứa cookie/session đăng nhập của mọi '
      + 'tài khoản — giữ như mật khẩu, khôi phục không cần '
      + 'đăng nhập lại.' };
  entries.push({ name: 'meta.json', data: Buffer.from(JSON.stringify(meta, null, 1)) });
  entries.push({ name: 'museleha-config.json', data: Buffer.from(JSON.stringify(config, null, 1)) });
  const localState = path.join(userData, 'Local State');
  if (fs.existsSync(localState)) entries.push({ name: 'Local State', filePath: localState });
  const partitionsDir = path.join(userData, 'Partitions');
  const walk = (dir, rel) => {
    let items = [];
    try { items = fs.readdirSync(dir, { withFileTypes: true }); } catch (_) { return; }
    for (const it of items) {
      if (CACHE_DIRS.has(it.name)) continue;
      const full = path.join(dir, it.name);
      const r = rel + '/' + it.name;
      if (it.isDirectory()) walk(full, r);
      else if (it.isFile() && !/-(journal|wal|shm)$/.test(it.name)) entries.push({ name: r, filePath: full });
    }
  };
  if (fs.existsSync(partitionsDir)) walk(partitionsDir, 'Partitions');
  if (fs.existsSync(jobsDir())) walk(jobsDir(), 'jobs');
  return entries;
}
async function flushAllSessions() {
  for (const slot of config.accounts.map((a) => a.slot)) {
    try {
      const ses = session.fromPartition(partitionOf(slot));
      ses.flushStorageData();
      await ses.cookies.flushStore();
    } catch (_) {}
  }
  try {
    const ses = session.fromPartition(VAULT_PARTITION);
    ses.flushStorageData();
    await ses.cookies.flushStore();
  } catch (_) {}
  for (const appEntry of config.apps || []) {
    for (const acc of appEntry.accounts || []) {
      try {
        const ses = session.fromPartition(appsCatalog.partitionOf(appEntry.id, acc.id));
        ses.flushStorageData();
        await ses.cookies.flushStore();
      } catch (_) {}
    }
  }
}
async function writeBackupTo(filePath, password) {
  // 1.9.15: backup always encrypted (AES-256-GCM + PBKDF2
  // passphrase, MLEHA1). It contains every partition's
  // cookie/session so restore needs no re-login -- a plain
  // copy would hand over every login, so there is none.
  if (!password || String(password).length < 4) {
    throw new Error('Sao lưu bắt buộc đặt mật khẩu mã hoá '
      + '(ít nhất 4 ký tự) vì file chứa phiên đăng nhập.');
  }
  // Close views + flush so every partition (Muse, apps, vault) is
  // consistent. Full backup: all partitions + config (tabs, team
  // workflows, apps) + jobs.
  for (const slot of [...views.keys()]) destroyView(slot);
  sendUi({ type: 'destroy-connector-webview' }); connectorOpenId = '';
  sendUi({ type: 'destroy-app-webviews' });
  await sleep(300);
  const slotBeforeBackup = activeSlot;
  await flushAllSessions();
  await sleep(500);
  saveConfig(true);
  const tmpZip = path.join(app.getPath('temp'), 'museleha-backup-' + Date.now() + '.zip');
  try {
    const entries = collectEntries();
    const res = await backup.writeZip(entries, tmpZip);
    fs.mkdirSync(path.dirname(filePath), { recursive: true });
    await backup.encryptFile(tmpZip, filePath, password);
    config.lastBackup = { time: Date.now(), path: filePath, ok: true,
      bytes: fs.statSync(filePath).size };
    saveConfig(true);
    const back = stateRecovery.pickActiveSlot(config.accounts,
      slotBeforeBackup);
    if (back) openAccount(back, { internal: true }); else pushState();
    return { ok: true, filePath, files: res.files,
      bytes: fs.statSync(filePath).size, encrypted: true };
  } finally {
    try { fs.unlinkSync(tmpZip); } catch (_) {}
  }
}
async function doBackup(password) {
  const stamp = new Date().toISOString().slice(0, 16).replace(/[-:T]/g, '').replace(/(\d{8})(\d{4})/, '$1-$2');
  const { canceled, filePath } = await dialog.showSaveDialog(win, {
    title: 'Sao lưu MuseLEHA',
    defaultPath: path.join(app.getPath('documents'), `MuseLEHA-backup-${stamp}.mleha`),
    filters: [{ name: 'MuseLEHA backup', extensions: ['mleha', 'zip'] }],
  });
  if (canceled || !filePath) return { ok: false, canceled: true };
  return writeBackupTo(filePath, password);
}
let autoBackupRunning = false;
async function runAutoBackup(reason) {
  const ab = config.settings.autoBackup || {};
  const dest = ab.destination || path.join(app.getPath('documents'), 'MuseLEHA', 'Backup');
  if (autoBackupRunning) return { ok: false, error: 'Đang sao lưu.' };
  autoBackupRunning = true;
  try {
    const stamp = new Date().toISOString().slice(0, 19).replace(/[-:T]/g, '')
      .replace(/(\d{8})(\d{6})/, '$1-$2');
    let autoPass = '';
    try {
      if (ab.passEnc) autoPass = decryptSecret(ab.passEnc);
    } catch (_) {}
    if (!autoPass) {
      throw new Error('Sao lưu tự động chưa có mật khẩu mã hoá '
        + '— đặt mật khẩu trong Cài đặt → Sao lưu tự động. '
        + 'Không tạo bản sao lưu không mã hoá chứa session.');
    }
    const filePath = path.join(dest, `MuseLEHA-backup-${stamp}.mleha`);
    const res = await writeBackupTo(filePath, autoPass);
    // Retention: keep the newest N auto backups in the destination.
    const keep = Math.max(1, Math.min(100, Number(ab.retention) || 7));
    const files = fs.readdirSync(dest)
      .filter((n) => /^MuseLEHA-backup-.*\.(zip|mleha)$/.test(n))
      .map((n) => ({ n, t: fs.statSync(path.join(dest, n)).mtimeMs }))
      .sort((a, b) => b.t - a.t);
    for (const f of files.slice(keep)) {
      try { fs.unlinkSync(path.join(dest, f.n)); } catch (_) {}
    }
    notify('MuseLEHA — sao lưu tự động xong', filePath);
    pushState();
    return res;
  } catch (e) {
    config.lastBackup = { time: Date.now(), path: dest, ok: false, error: e.message };
    saveConfig(true);
    notify('MuseLEHA — sao lưu tự động thất bại', e.message);
    pushState();
    return { ok: false, error: e.message };
  } finally { autoBackupRunning = false; }
}
function autoBackupDue(now) {
  const ab = config.settings.autoBackup || {};
  if (!ab.enabled) return false;
  const [hh, mm] = String(ab.time || '02:00').split(':').map(Number);
  const due = new Date(now); due.setHours(hh || 0, mm || 0, 0, 0);
  if (now < due) return false;
  if (ab.frequency === 'weekly' && now.getDay() !== (Number(ab.day) || 0)) return false;
  const last = config.lastBackup && config.lastBackup.ok ? new Date(config.lastBackup.time) : null;
  if (last && last >= due) return false;
  return true;
}
async function restorePick() {
  const { canceled, filePaths } = await dialog.showOpenDialog(win, {
    title: 'Khôi phục MuseLEHA',
    properties: ['openFile'],
    filters: [{ name: 'MuseLEHA backup', extensions: ['mleha', 'zip'] }],
  });
  if (canceled || !filePaths[0]) return { ok: false, canceled: true };
  pendingRestore = { filePath: filePaths[0], encrypted: backup.isEncrypted(filePaths[0]) };
  return { ok: true, encrypted: pendingRestore.encrypted, fileName: path.basename(filePaths[0]) };
}
async function restorePrepare(password) {
  if (!pendingRestore) return { ok: false, error: 'Chưa chọn file sao lưu.' };
  const tmpDir = fs.mkdtempSync(path.join(app.getPath('temp'), 'museleha-restore-'));
  let zipPath = pendingRestore.filePath;
  try {
    if (pendingRestore.encrypted) {
      if (!password) return { ok: false, error: 'File có mật khẩu, hãy nhập mật khẩu.' };
      zipPath = path.join(tmpDir, 'backup.zip');
      await backup.decryptFile(pendingRestore.filePath, zipPath, password);
    }
    const allowed = (name) =>
      name === 'meta.json' || name === 'museleha-config.json' || name === 'Local State' ||
      name.startsWith('Partitions/') || name.startsWith('jobs/');
    const entries = backup.readCentralDirectory(zipPath);
    for (const e of entries) {
      if (!backup.isSafeEntryName(e.name) || !allowed(e.name)) {
        throw new Error('File chứa mục không thuộc MuseLEHA Desktop: ' + e.name);
      }
    }
    const extractDir = path.join(tmpDir, 'data');
    fs.mkdirSync(extractDir, { recursive: true });
    await backup.extractZip(zipPath, extractDir, allowed);
    let summary = { files: entries.length, accounts: 0,
      createdAt: '', encrypted: !!pendingRestore.encrypted,
      partitions: entries.filter(
        (e) => e.name.startsWith('Partitions/')).length,
      warning: 'Bản sao lưu chứa cookie/session — khôi phục '
        + 'xong dùng tiếp, không đăng nhập lại.' };
    try {
      const cfg = JSON.parse(fs.readFileSync(path.join(extractDir, 'museleha-config.json'), 'utf8'));
      summary.accounts = (cfg.accounts || []).filter((a) => a.created).length;
      summary.apps = (cfg.apps || []).length;
      summary.names = (cfg.accounts || []).filter((a) => a.created).map((a) => a.name || ('Tài khoản ' + a.slot));
    } catch (_) { throw new Error('File sao lưu thiếu cấu hình MuseLEHA (có thể là file của bản Android — không khôi phục chéo được).'); }
    try {
      const meta = JSON.parse(fs.readFileSync(path.join(extractDir, 'meta.json'), 'utf8'));
      summary.createdAt = meta.createdAt || '';
      if (meta.platform && meta.platform !== 'win32') {
        throw new Error('File sao lưu của nền tảng khác (' + meta.platform + ') — Android và Windows không khôi phục chéo được.');
      }
    } catch (e) { if (/không khôi phục chéo/.test(e.message)) throw e; }
    pendingRestore = { ...pendingRestore, tmpDir, extractDir, summary };
    return { ok: true, summary };
  } catch (e) {
    fs.rmSync(tmpDir, { recursive: true, force: true });
    return { ok: false, error: e.message };
  }
}
async function restoreApply() {
  if (!pendingRestore || !pendingRestore.extractDir) return { ok: false, error: 'Chưa chuẩn bị khôi phục.' };
  const userData = app.getPath('userData');
  for (const slot of [...views.keys()]) destroyView(slot);
  sendUi({ type: 'destroy-connector-webview' }); connectorOpenId = '';
  sendUi({ type: 'destroy-app-webviews' });
  activeSlot = 0;
  await flushAllSessions();
  await sleep(500);
  const src = pendingRestore.extractDir;
  const partitionsDest = path.join(userData, 'Partitions');
  fs.rmSync(partitionsDest, { recursive: true, force: true });
  if (fs.existsSync(path.join(src, 'Partitions'))) {
    fs.cpSync(path.join(src, 'Partitions'), partitionsDest, { recursive: true });
  }
  const jobsDest = jobsDir();
  fs.rmSync(jobsDest, { recursive: true, force: true });
  if (fs.existsSync(path.join(src, 'jobs'))) {
    fs.cpSync(path.join(src, 'jobs'), jobsDest, { recursive: true });
  }
  fs.copyFileSync(path.join(src, 'museleha-config.json'), configPath());
  if (fs.existsSync(path.join(src, 'Local State'))) {
    fs.copyFileSync(path.join(src, 'Local State'), path.join(userData, 'Local State'));
  }
  fs.rmSync(pendingRestore.tmpDir, { recursive: true, force: true });
  pendingRestore = null;
  app.relaunch();
  quitting = true;
  app.exit(0);
  return { ok: true };
}

/* ---- Shared connectors (one shared vault profile) ---- */
const connectorPartition = () => VAULT_PARTITION;
const findConnector = (id) => config.connectors.find((c) => c.id === id);
function auditConnector(text) {
  config.connectorAudit = connectors.pushAudit(config.connectorAudit, text);
  saveConfig(true);
  pushState();
}
async function refreshConnectorSession(connector) {
  try {
    const ses = session.fromPartition(VAULT_PARTITION);
    const cookies = await ses.cookies.get({ url: connector.url });
    connector.hasSession = cookies.length > 0;
    if (connector.hasSession) connector.connected = true;
  } catch (_) {}
  saveConfig();
  pushState();
}
// Connectors open as a DOM overlay <webview> (persist:vault) inside
// the main window; the renderer shows it above the account page.
function openConnectorWindow(connector, actorLabel) {
  setupVaultSession();
  connectorOpenId = connector.id;
  connector.lastOpened = Date.now();
  saveConfig();
  auditConnector((actorLabel || 'Ha') + ' mở kết nối ' + connector.name);
  return { ok: true, openInApp: true,
    connector: { id: connector.id, name: connector.name, url: connector.url } };
}

function registerIpc() {
  ipcMain.handle('get-state', () => publicState());
  // Shell buttons that used <a target=_blank> spawned a default
  // Electron window with the File/Edit/View/Window menu. External
  // links always go through here to the system browser.
  ipcMain.handle('open-external', (_e, url) => {
    if (/^(https?|mailto|tel):/i.test(String(url || ''))) {
      shell.openExternal(String(url)).catch(() => {});
      return { ok: true };
    }
    return { ok: false };
  });
  ipcMain.handle('window-control', (_e, action) => {
    if (!win) return { maximized: false };
    if (action === 'minimize') win.minimize();
    else if (action === 'maximize-toggle') {
      if (win.isMaximized()) win.unmaximize(); else win.maximize();
    } else if (action === 'close') win.close();
    return { maximized: win.isMaximized() };
  });
  ipcMain.handle('open-account', (_e, slot) => openAccount(slot));
  ipcMain.handle('create-account', (_e, slot, name, profileId) => {
    const addT0 = Date.now();
    let a = account(slot);
    if (!a || a.created) {
      const nextSlot = Math.max(0, ...config.accounts.map((x) => x.slot)) + 1;
      a = defaultAccount(nextSlot);
      config.accounts.push(a);
      slot = nextSlot;
    }
    a.created = true;
    a.off = false;
    a.sleepMode = 0;
    a.name = (name || '').trim() || 'Muse ' + slot;
    if (profileId && profiles.normalizeProfiles(config.profiles)
        .some((pr) => pr.id === profileId)) a.profileId = profileId;
    // Debounced save (openAccount saves too): no double
    // whole-config fsync on the add-account tap path.
    saveConfig();
    const r = openAccount(slot);
    logNav('add-account', { slot, ms: Date.now() - addT0 });
    buildTrayMenu();
    return r;
  });
  ipcMain.handle('update-account', (_e, slot, patch) => {
    const a = account(slot);
    // 1.9.12 sandbox: merge + validate BEFORE mutating anything,
    // so an invalid proxy rejects the whole save honestly.
    let sandboxPatch = null;
    if (patch.settings && patch.settings.sandbox) {
      sandboxPatch = sandbox.mergeSandbox(
        a.settings && a.settings.sandbox, patch.settings.sandbox);
      const v = sandbox.validateProxy(sandboxPatch.proxy);
      if (!v.ok) return { ok: false, error: v.errors.join(' ') };
      if (sandboxPatch.adblockUpdateUrl
          && !adblock.validUpdateUrl(
            sandboxPatch.adblockUpdateUrl)) {
        return { ok: false, error: 'URL cập nhật danh sách '
          + 'chặn quảng cáo phải là https hợp lệ.' };
      }
    }
    if (patch.profileId !== undefined) {
      const mv = profiles.moveAccount(config.accounts,
        config.profiles, slot, patch.profileId);
      if (!mv.ok) return { ok: false, error: mv.error };
      a.profileId = patch.profileId;
    }
    if (patch.name !== undefined) a.name = String(patch.name).trim() || a.name;
    if (patch.color) a.color = patch.color;
    if (patch.sleepMode !== undefined) {
      a.sleepMode = accountState.normalizeSleepMode(patch.sleepMode, false);
      a.off = a.sleepMode !== 0;
    } else if (patch.off !== undefined) {
      a.off = patch.off === true;
      a.sleepMode = a.off ? 2 : 0; // legacy Off -> hidden
    }
    // Token meters: unknown (-1) never erases a known stored value.
    const pctOk = (v) => Number(v) >= 0 && Number(v) <= 100;
    if (patch.tokenPercent !== undefined && pctOk(patch.tokenPercent)) {
      a.tokenPercent = Math.round(Number(patch.tokenPercent));
      a.tokenWeeklyPercent = a.tokenPercent;
      a.tokenAt = Number(patch.tokenAt) || Date.now();
      a.tokenUpdatedAt = a.tokenAt;
    }
    if (patch.tokenWeeklyPercent !== undefined
        && pctOk(patch.tokenWeeklyPercent)) {
      a.tokenWeeklyPercent = Math.round(Number(patch.tokenWeeklyPercent));
      a.tokenPercent = a.tokenWeeklyPercent;
      a.tokenAt = Number(patch.tokenAt) || Date.now();
      a.tokenUpdatedAt = a.tokenAt;
    }
    if (patch.tokenAdditionalPercent !== undefined
        && pctOk(patch.tokenAdditionalPercent)) {
      a.tokenAdditionalPercent =
        Math.round(Number(patch.tokenAdditionalPercent));
      a.tokenUpdatedAt = Number(patch.tokenAt) || Date.now();
    }
    if (patch.tokenAdditionalUnlimited === true) {
      a.tokenAdditionalUnlimited = true;
      a.tokenUpdatedAt = Number(patch.tokenAt) || Date.now();
    }
    if (patch.tokenAdditionalLeft) {
      a.tokenAdditionalLeft = String(patch.tokenAdditionalLeft);
    }
    if (patch.settings) {
      if (patch.settings.autoDownload) a.settings.autoDownload = { ...a.settings.autoDownload, ...patch.settings.autoDownload };
      if (patch.settings.autoApprove) {
        a.settings.autoApprove =
          approvePolicy.normalizeAutoApproveMode(patch.settings.autoApprove);
      }
      if (patch.settings.autoApproveSilent !== undefined) a.settings.autoApproveSilent = !!patch.settings.autoApproveSilent;
      if (patch.settings.keepAlive !== undefined) a.settings.keepAlive = !!patch.settings.keepAlive;
      if (patch.settings.zoom !== undefined) {
        a.settings.zoom = Math.min(200, Math.max(50, Math.round(Number(patch.settings.zoom) || 100)));
      }
      if (patch.settings.sandboxOverride !== undefined) {
        a.settings.sandboxOverride =
          patch.settings.sandboxOverride === true;
      }
      if (sandboxPatch) a.settings.sandbox = sandboxPatch;
    }
    const tokenKeys = ['tokenPercent', 'tokenWeeklyPercent',
      'tokenAdditionalPercent', 'tokenAdditionalUnlimited',
      'tokenAdditionalLeft', 'tokenAt', 'tokenUpdatedAt'];
    const tokenOnly = Object.keys(patch).length > 0 &&
      Object.keys(patch).every((k) => tokenKeys.includes(k));
    if (tokenOnly) { saveConfig(); return { ok: true }; }
    if (a.off) {
      // Sleeping: unload page/process, session kept on disk.
      destroyView(slot);
      if (activeSlot === slot) {
        const awake = config.accounts.find((x) => x.created
          && accountState.sleepModeOf(x) === 0);
        if (awake) { saveConfig(true); return openAccount(awake.slot); }
        activeSlot = 0; config.activeSlot = 0;
      }
    }
    if (a.created && !a.off && a.settings.keepAlive && !views.has(slot)) ensureViewForJob(slot).catch(() => {});
    enforceWarmLimit();
    saveConfig(true);
    if (patch.settings || patch.off !== undefined || patch.sleepMode !== undefined) injectAutomation(slot, null, true);
    // Live-apply to this account's partition/tabs only.
    if (sandboxPatch || patch.profileId !== undefined
        || (patch.settings
          && patch.settings.sandboxOverride !== undefined)) {
      applySandboxSession(slot);
    }
    pushState();
    buildTrayMenu();
    return { ok: true };
  });
  const deleteAccount = async (_e, slot) => {
    destroyView(slot);
    await sleep(350); // renderer removes the <webview> element first
    const wasActive = activeSlot === Number(slot);
    const ses = session.fromPartition(partitionOf(slot));
    await ses.clearStorageData();
    await ses.clearCache();
    const a = account(slot);
    const keepName = a ? a.name : '';
    config.accounts = config.accounts.filter((x) => x.slot !== Number(slot));
    if (!config.accounts.some((x) => x.created)) {
      const fresh = defaultAccount(1);
      fresh.name = keepName;
      config.accounts = [fresh];
    }
    fs.rmSync(path.join(app.getPath('userData'), 'Partitions',
      'acc' + String(slot).padStart(2, '0')), { recursive: true, force: true });
    for (const j of config.jobs.filter((x) => x.slot === slot)) {
      fs.rmSync(jobDir(j.id), { recursive: true, force: true });
    }
    config.jobs = config.jobs.filter((j) => j.slot !== slot);
    config.connectorRequests = config.connectorRequests.filter((r) => r.slot !== slot);
    config.connectorGrants = config.connectorGrants.filter((g) => g.slot !== slot);
    if (config.mainApproverSlot === slot) config.mainApproverSlot = 0;
    delete config.seenDownloads[slot];
    blockedBySlot.delete(Number(slot));
    lastProxyRulesBySlot.delete(Number(slot));
    sandboxHooked.delete(Number(slot));
    saveConfig(true);
    const next = wasActive
      ? stateRecovery.pickActiveSlot(config.accounts, 0) : activeSlot;
    if (next && next !== activeSlot) openAccount(next);
    else { activeSlot = next || 0; pushState(); }
    buildTrayMenu();
    return { ok: true };
  };
  ipcMain.handle('delete-account', deleteAccount);
  ipcMain.handle('delete-account-data', deleteAccount);
  // 1.9.14 Hồ sơ: create/rename/delete/move + profile sandbox.
  // Deleting a profile moves accounts to Mặc định, never deletes
  // accounts/logins. Profile sandbox edits live-apply to every
  // inheriting (Theo hồ sơ) account in that profile.
  const applyProfileAccounts = (profileId) => {
    for (const a of config.accounts) {
      if (a.created && a.profileId === profileId
          && !(a.settings && a.settings.sandboxOverride)) {
        applySandboxSession(a.slot);
      }
    }
  };
  ipcMain.handle('profile-create', (_e, name) => {
    const r = profiles.createProfile(config.profiles, name,
      () => 'p' + Date.now().toString(36)
        + Math.random().toString(36).slice(2, 6));
    if (!r.ok) return { ok: false, error: r.error };
    config.profiles = r.profiles;
    saveConfig(true); pushState();
    return { ok: true, profile: r.profile };
  });
  ipcMain.handle('profile-rename', (_e, id, name) => {
    const r = profiles.renameProfile(config.profiles, id, name);
    if (!r.ok) return { ok: false, error: r.error };
    config.profiles = r.profiles;
    saveConfig(true); pushState();
    return { ok: true };
  });
  ipcMain.handle('profile-delete', (_e, id) => {
    const r = profiles.deleteProfile(config.profiles,
      config.accounts, id);
    if (!r.ok) return { ok: false, error: r.error };
    config.profiles = r.profiles;
    config.accounts = r.accounts;
    saveConfig(true);
    applyProfileAccounts(profiles.DEFAULT_PROFILE_ID);
    pushState();
    return { ok: true, moved: r.moved };
  });
  ipcMain.handle('profile-move-account', (_e, slot, profileId) => {
    const r = profiles.moveAccount(config.accounts,
      config.profiles, slot, profileId);
    if (!r.ok) return { ok: false, error: r.error };
    config.accounts = r.accounts;
    saveConfig(true);
    applySandboxSession(Number(slot));
    pushState();
    return { ok: true };
  });
  ipcMain.handle('profile-set-sandbox', (_e, id, patch) => {
    if (patch && patch.adblockUpdateUrl
        && !adblock.validUpdateUrl(patch.adblockUpdateUrl)) {
      return { ok: false, error: 'URL cập nhật danh sách '
        + 'chặn quảng cáo phải là https hợp lệ.' };
    }
    const r = profiles.setProfileSandbox(config.profiles, id, patch);
    if (!r.ok) return { ok: false, error: r.error };
    config.profiles = r.profiles;
    saveConfig(true);
    applyProfileAccounts(id);
    pushState();
    return { ok: true, sandbox: r.sandbox };
  });

  /* ---- 1.9.15 profile PIN (PBKDF2, UI lock, no biometric
   * prompt on desktop) ---- */
  ipcMain.handle('profile-pin-set', (_e, id, pin, currentPin) => {
    const pr = storedProfile(id);
    if (!pr) return { ok: false, error: 'Không tìm thấy hồ sơ.' };
    if (pinLock.hasRecord(pr.pinRecord)
        && !unlockedProfiles.has(id)
        && !pinLock.verify(pr.pinRecord, currentPin || '')) {
      return { ok: false,
        error: 'Nhập PIN hiện tại để đổi/xoá PIN.' };
    }
    if (!pin) {
      pr.pinRecord = ''; pr.pinFailures = 0;
      pr.pinLockedUntilMs = 0;
      unlockedProfiles.delete(id);
    } else {
      if (!pinLock.validPin(pin)) {
        return { ok: false,
          error: 'PIN gồm 4–12 chữ số.' };
      }
      pr.pinRecord = pinLock.createRecord(pin);
      pr.pinFailures = 0; pr.pinLockedUntilMs = 0;
      unlockedProfiles.add(id);
    }
    saveConfig(true); pushState();
    return { ok: true, pinSet: !!pr.pinRecord };
  });
  ipcMain.handle('profile-unlock', (_e, id, pin) => {
    const pr = storedProfile(id);
    if (!pr) return { ok: false, error: 'Không tìm thấy hồ sơ.' };
    const r = pinLock.attempt(pr, pin, Date.now());
    pr.pinFailures = r.failures;
    pr.pinLockedUntilMs = r.lockedUntilMs;
    if (r.ok) unlockedProfiles.add(id);
    saveConfig(true); pushState();
    return { ok: r.ok, error: r.error };
  });
  ipcMain.handle('profile-lock', (_e, id) => {
    unlockedProfiles.delete(id);
    for (const a of config.accounts) {
      if (a.profileId === id) destroyView(a.slot);
    }
    pushState();
    return { ok: true };
  });
  /* ---- 1.9.15 WireGuard config per profile: import/validate/
   * encrypted storage, honest not-connected status. The tunnel
   * itself runs in the official WireGuard app, not here. ---- */
  ipcMain.handle('profile-wireguard-set',
      (_e, id, name, text) => {
        const pr = storedProfile(id);
        if (!pr) return { ok: false, error: 'Không tìm thấy hồ sơ.' };
        if (!text) {
          pr.wireguardEnc = ''; pr.wireguardName = '';
          saveConfig(true); pushState();
          return { ok: true, cleared: true,
            status: wireguard.NOT_CONNECTED_LABEL };
        }
        const parsed = wireguard.parse(text);
        if (!parsed.ok) return { ok: false, error: parsed.error };
        pr.wireguardEnc = encryptSecret(String(text));
        pr.wireguardName = String(name || '').slice(0, 120);
        saveConfig(true); pushState();
        return { ok: true,
          summary: wireguard.summary(parsed.config),
          fullTunnel: wireguard.isFullTunnel(parsed.config),
          status: wireguard.NOT_CONNECTED_LABEL };
      });
  ipcMain.handle('profile-wireguard-export', async (_e, id) => {
    const pr = storedProfile(id);
    if (!pr || !pr.wireguardEnc) {
      return { ok: false, error: 'Hồ sơ chưa có cấu hình WireGuard.' };
    }
    let text = '';
    try { text = decryptSecret(pr.wireguardEnc); }
    catch (_) {
      return { ok: false,
        error: 'Không giải mã được cấu hình đã lưu trên máy này.' };
    }
    const picked = await dialog.showSaveDialog(win, {
      title: 'Xuất cấu hình WireGuard (.conf)',
      defaultPath: path.join(app.getPath('documents'),
        (pr.wireguardName || 'museleha-wireguard') + '.conf'),
      filters: [{ name: 'WireGuard', extensions: ['conf'] }],
    });
    if (picked.canceled || !picked.filePath) {
      return { ok: false, canceled: true };
    }
    fs.writeFileSync(picked.filePath, text, { mode: 0o600 });
    return { ok: true, path: picked.filePath,
      status: wireguard.NOT_CONNECTED_LABEL };
  });
  /* ---- 1.9.15 Burn: really clear cookie/cache/history/storage
   * for one account partition, or one incognito partition. ---- */
  ipcMain.handle('burn-data', async (_e, input) => {
    const opts = input || {};
    const storages = [];
    if (opts.cookies) storages.push('cookies');
    if (opts.cache) storages.push('cachestorage', 'shadercache');
    if (opts.history) {
      storages.push('localstorage', 'indexdb', 'websql',
        'serviceworkers', 'filesystem');
    }
    if (!storages.length && !opts.cache) {
      return { ok: false, error: 'Chọn ít nhất một loại dữ liệu.' };
    }
    let ses = null;
    if (opts.incognitoTab) {
      ses = session.fromPartition('incognito-'
        + Number(opts.slot) + '-'
        + String(opts.incognitoTab).replace(/[^a-z0-9-]/gi, ''));
    } else if (opts.slot) {
      ses = session.fromPartition(partitionOf(Number(opts.slot)));
    } else {
      return { ok: false, error: 'Chưa chọn tài khoản.' };
    }
    try {
      if (storages.length) {
        await ses.clearStorageData({ storages });
      }
      if (opts.cache) await ses.clearCache();
      if (opts.cookies) await ses.cookies.flushStore();
    } catch (e) {
      return { ok: false, error: 'Đốt dữ liệu thất bại: '
        + e.message };
    }
    return { ok: true, cleared: storages };
  });
  /* ---- 1.9.15 media downloader ---- */
  ipcMain.handle('media-list', async (_e, slot) => {
    const sniffed = [...(sniffedBySlot.get(Number(slot))
      || new Map()).values()];
    let extracted = [];
    const rec = views.get(Number(slot));
    const wc = rec && rec.wc;
    if (wc && !wc.isDestroyed()
        && !media.isYouTubeUrl(wc.getURL())) {
      try {
        const json = await wc.executeJavaScript(
          media.extractionScript(), true);
        extracted = JSON.parse(json || '[]');
      } catch (_) {}
    }
    const merged = media.dedupe(
      [...extracted, ...sniffed].filter(
        (it) => !media.downloadGate(it.url)), 80)
      .map((it) => ({ ...it,
        kind: it.kind || media.classify(it.url),
        watermarkLabel: media.watermarkLabel(it) }));
    return { ok: true, items: merged,
      pageUrl: wc && !wc.isDestroyed() ? wc.getURL() : '',
      youtubeNoted: !!(wc && !wc.isDestroyed()
        && media.isYouTubeUrl(wc.getURL()))
        ? media.YOUTUBE_NOTED_ONLY : '' };
  });
  ipcMain.handle('media-probe', async (_e, slot, url) => {
    const gate = media.downloadGate(url);
    if (gate) return { ok: false, error: gate };
    const kind = media.classify(url);
    if (kind !== 'hls' && kind !== 'dash') {
      return { ok: true, variants: [{ url, kind,
        label: 'Mặc định', audioOnly: kind === 'audio' }] };
    }
    const got = await fetchText(Number(slot), url);
    if (!got.ok) return got;
    if (kind === 'hls') {
      const parsed = media.parseHls(got.text, url);
      if (parsed.encrypted) {
        return { ok: false, error: 'Luồng HLS có mã hoá/DRM '
          + '— không tải, không phá DRM.' };
      }
      if (parsed.live) {
        return { ok: false,
          error: 'Luồng trực tiếp (live) chưa hỗ trợ tải.' };
      }
      const variants = parsed.master
        ? media.sortByQuality(parsed.variants)
        : [{ url, kind, label: 'Mặc định', audioOnly: false }];
      return { ok: true, variants };
    }
    const parsed = media.parseDash(got.text, url);
    if (parsed.drm) {
      return { ok: false, error: 'Luồng DASH có DRM '
        + '(ContentProtection) — không tải, không phá DRM.' };
    }
    return { ok: true,
      variants: media.sortByQuality(parsed.representations) };
  });
  ipcMain.handle('media-enqueue', async (_e, input) => {
    const it = input || {};
    const gate = media.downloadGate(it.url);
    if (gate) return { ok: false, error: gate };
    const slot = Number(it.slot) || 0;
    const acc = slot ? account(slot) : null;
    let segments = null;
    let url = it.url;
    const kind = it.kind || media.classify(url);
    if (kind === 'hls' || kind === 'dash') {
      const got = await fetchText(slot, url);
      if (!got.ok) return got;
      if (kind === 'hls') {
        const parsed = media.parseHls(got.text, url);
        if (parsed.encrypted) {
          return { ok: false,
            error: 'Luồng HLS có mã hoá/DRM — không tải.' };
        }
        if (parsed.master) {
          const pick = it.audioOnly
            ? media.pickAudioOnly(parsed.variants)
            : media.pickHighest(parsed.variants);
          if (!pick) return { ok: false, error: 'Không có luồng.' };
          return enqueueResolved(pick.url, 'hls', it, slot, acc);
        }
        segments = [...(parsed.initSegment
          ? [parsed.initSegment] : []), ...parsed.segments];
      } else {
        const parsed = media.parseDash(got.text, url);
        if (parsed.drm) {
          return { ok: false,
            error: 'Luồng DASH có DRM — không tải.' };
        }
        const pick = it.audioOnly
          ? media.pickAudioOnly(parsed.representations)
          : media.pickHighest(parsed.representations);
        if (!pick) return { ok: false, error: 'Không có luồng.' };
        const segKey = Object.keys(parsed.segments).find(
          (k) => k.startsWith(pick.url + '|'));
        segments = (segKey && parsed.segments[segKey].length)
          ? parsed.segments[segKey] : null;
        url = pick.url;
      }
    }
    const dir = mediaDestDir(it.channelFolder
      ? media.channelFolder(it.channelFolder) : '');
    const dest = uniquePath(dir, mediaFilename(
      { ...it, url, kind }, it.audioOnly ? '.m4a' : ''));
    return getMediaQueue().add({ url, kind, dest, slot,
      title: it.title || '', label: it.label || '',
      audioOnly: !!it.audioOnly, segments,
      referer: it.referer || '',
      channelId: it.channelId || '',
      watermarked: !!it.watermarked,
      accountName: acc ? acc.name : 'Media' });
    async function enqueueResolved(variantUrl, vKind, orig,
        vSlot, vAcc) {
      return ipcEnqueueVariant(variantUrl, vKind, orig, vSlot, vAcc);
    }
  });
  async function ipcEnqueueVariant(url, kind, orig, slot, acc) {
    const got = await fetchText(slot, url);
    if (!got.ok) return got;
    const parsed = media.parseHls(got.text, url);
    if (parsed.encrypted) {
      return { ok: false, error: 'Luồng HLS có mã hoá/DRM.' };
    }
    const dir = mediaDestDir(orig.channelFolder
      ? media.channelFolder(orig.channelFolder) : '');
    const dest = uniquePath(dir, mediaFilename(
      { ...orig, url, kind }, orig.audioOnly ? '.m4a' : ''));
    return getMediaQueue().add({ url, kind, dest, slot,
      title: orig.title || '', label: orig.label || '',
      audioOnly: !!orig.audioOnly,
      segments: [...(parsed.initSegment
        ? [parsed.initSegment] : []), ...parsed.segments],
      referer: orig.referer || '',
      channelId: orig.channelId || '',
      watermarked: !!orig.watermarked,
      accountName: acc ? acc.name : 'Media' });
  }
  ipcMain.handle('media-queue-act', (_e, id, action) => {
    if (action === 'clear-finished') {
      return getMediaQueue().clearFinished();
    }
    return getMediaQueue().act(id, action);
  });
  ipcMain.handle('media-channel-collect',
      async (_e, slot, pageUrl) => {
        const gate = media.downloadGate(pageUrl);
        if (gate) return { ok: false, error: gate };
        const got = await fetchText(Number(slot), pageUrl);
        if (!got.ok) return got;
        const stop = media.stopReason(200, got.text.slice(0, 4000));
        if (stop && !media.collectChannelItems(
            got.text, pageUrl).length) {
          return { ok: false, error: stop };
        }
        const items = media.collectChannelItems(got.text, pageUrl);
        return { ok: true, items,
          folder: media.channelFolder('', pageUrl) };
      });
  ipcMain.handle('media-channel-start', async (_e, input) => {
    const it = input || {};
    const gate = media.downloadGate(it.pageUrl);
    if (gate) return { ok: false, error: gate };
    const slot = Number(it.slot) || 0;
    const selected = media.skipDownloaded(
      media.select(it.items || [], it.from, it.to, it.count),
      new Set(config.mediaDownloadedIds || []));
    if (!selected.length) {
      return { ok: false, error: 'Không còn mục nào để tải '
        + '(đã tải hết hoặc khoảng chọn trống).' };
    }
    const folder = media.channelFolder(it.folder, it.pageUrl);
    let queued = 0;
    const errors = [];
    // Sequential resolve with throttle; downloads themselves
    // run in the parallel queue. Stop on 429/login wall.
    for (let i = 0; i < selected.length; i++) {
      const ci = selected[i];
      if (i > 0) await sleep(media.throttleMs(i));
      const got = await fetchText(slot, ci.url);
      if (!got.ok) {
        errors.push(ci.url + ': ' + got.error);
        if (got.status === 429 || got.status === 401
            || got.status === 403) break;
        continue;
      }
      const found = media.extractFromHtml(got.text, ci.url)
        .filter((x) => x.kind === 'video' || x.kind === 'hls'
          || x.kind === 'dash');
      const pick = media.pickHighest(found);
      if (!pick) {
        errors.push(ci.url + ': không thấy media công khai');
        continue;
      }
      const dir = mediaDestDir(folder);
      const dest = uniquePath(dir, mediaFilename(
        { url: pick.url, kind: pick.kind,
          title: ci.title || ci.id.replace(/[:/]/g, '-') }));
      const r = getMediaQueue().add({ url: pick.url,
        kind: pick.kind, dest, slot, title: ci.title || ci.id,
        label: pick.label || '', referer: ci.url,
        channelId: ci.id, watermarked: !!pick.watermarked,
        accountName: 'Kênh ' + folder });
      if (r.ok) queued++;
      else errors.push(ci.url + ': ' + r.error);
    }
    return { ok: queued > 0, queued,
      skipped: (it.items || []).length - selected.length,
      errors: errors.slice(0, 10),
      error: queued ? '' : (errors[0] || 'Không tải được mục nào.') };
  });
  ipcMain.handle('close-account', (_e, slot) => {
    destroyView(slot);
    if (activeSlot === Number(slot)) {
      // Closing the visible account moves to another created one;
      // the empty state is only for a workspace with no accounts.
      const next = stateRecovery.pickActiveSlot(
        config.accounts.filter((a) => a.slot !== Number(slot)), 0);
      if (next) { openAccount(next); return { ok: true }; }
      activeSlot = 0;
    }
    pushState();
    return { ok: true };
  });
  // 1.9.12 page tools for one account's active tab.
  ipcMain.handle('sandbox-page-tool', async (_e, slot, tool) => {
    const rec = views.get(Number(slot));
    const wc = rec && rec.wc;
    if (!wc || wc.isDestroyed()) {
      return { ok: false,
        error: 'Tài khoản chưa mở trang nào để dùng công cụ.' };
    }
    try {
      if (tool === 'editor' || tool === 'editor-undo'
          || tool === 'editor-reset') {
        // Lazy: the editor script is injected only when the
        // user opens it; it makes no network calls and edits
        // live only in this page copy (labelled in-page).
        if (tool === 'editor') {
          await wc.executeJavaScript(pageEditor.SCRIPT, true);
        } else {
          await wc.executeJavaScript(pageEditor.command(
            tool === 'editor-undo' ? 'undo' : 'reset'), true);
        }
        return { ok: true, label: pageEditor.LABEL };
      }
      if (tool === 'editor-shot') {
        await wc.executeJavaScript(
          pageEditor.command('hide-bar'), true).catch(() => {});
        await sleep(150);
        const img = await wc.capturePage();
        await wc.executeJavaScript(
          pageEditor.command('show-bar'), true).catch(() => {});
        const dir = path.join(app.getPath('downloads'),
          'MuseLEHA', 'Chinh-sua-trang');
        fs.mkdirSync(dir, { recursive: true });
        const file = path.join(dir, 'trang-'
          + new Date().toISOString().slice(0, 19)
            .replace(/[-:T]/g, '') + '.png');
        fs.writeFileSync(file, img.toPNG());
        try { clipboard.writeImage(img); } catch (_) {}
        return { ok: true, path: file, label: pageEditor.LABEL };
      }
      if (tool === 'reader') {
        const r = await wc.executeJavaScript(
          sandbox.READER_SCRIPT, true);
        return { ok: true, state: r };
      }
      if (tool === 'unlock-copy') {
        await wc.executeJavaScript(sandbox.UNLOCK_COPY_SCRIPT, true);
        return { ok: true };
      }
      if (tool === 'translate') {
        const url = sandbox.translateUrl(wc.getURL(), 'vi');
        if (!url) return { ok: false,
          error: 'Trang này không dịch theo cách này được ' +
            '(trang Muse/đăng nhập hoặc không phải http/https).' };
        await wc.loadURL(url);
        return { ok: true };
      }
      if (tool === 'print') {
        wc.print({ silent: false, printBackground: true });
        return { ok: true };
      }
      if (tool === 'pdf') {
        const title = (wc.getTitle() || 'trang')
          .replace(/[\\/:*?"<>|]/g, '_').slice(0, 80);
        const picked = await dialog.showSaveDialog(win, {
          title: 'Lưu trang thành PDF',
          defaultPath: path.join(app.getPath('downloads'),
            title + '.pdf'),
          filters: [{ name: 'PDF', extensions: ['pdf'] }],
        });
        if (picked.canceled || !picked.filePath) {
          return { ok: false, canceled: true };
        }
        const data = await wc.printToPDF(
          { printBackground: true });
        fs.writeFileSync(picked.filePath, data);
        return { ok: true, path: picked.filePath };
      }
      return { ok: false, error: 'Công cụ không hợp lệ.' };
    } catch (e) {
      return { ok: false,
        error: 'Không chạy được công cụ: ' + (e && e.message || e) };
    }
  });
  ipcMain.handle('nav', (_e, action) => {
    activeSlot = stateRecovery.repairActiveState(
      { accounts: config.accounts, apps: config.apps, activeSlot }).activeSlot;
    const rec = views.get(activeSlot);
    if (!rec || !rec.wc || rec.wc.isDestroyed()) {
      // Reload with no registered view: reopen the account so the
      // page/tabs come back instead of a blank Add-account screen.
      if (action === 'reload' && activeSlot) {
        openAccount(activeSlot);
        return { ok: true, reopened: activeSlot };
      }
      return { ok: false };
    }
    const wc = rec.wc;
    if (action === 'reload-log') { logNav('manual-reload', { slot: activeSlot, via: 'renderer' }); return { ok: true }; }
    if (action === 'back' && wc.navigationHistory.canGoBack()) wc.navigationHistory.goBack();
    else if (action === 'forward' && wc.navigationHistory.canGoForward()) wc.navigationHistory.goForward();
    else if (action === 'reload') { logNav('manual-reload', { slot: activeSlot, via: 'ipc-nav' }); wc.reload(); }
    else if (action === 'home') { logNav('manual-home', { slot: activeSlot }); wc.loadURL(HOME_URL).catch(() => {}); }
    else if (action === 'copy-link') require('electron').clipboard.writeText(wc.getURL());
    else if (action === 'open-browser') shell.openExternal(wc.getURL());
    else if (action === 'zoom-in') wc.setZoomLevel(Math.min(3, wc.getZoomLevel() + 0.5));
    else if (action === 'zoom-out') wc.setZoomLevel(Math.max(-3, wc.getZoomLevel() - 0.5));
    else if (action === 'zoom-reset') wc.setZoomLevel(0);
    else if (action.startsWith('find:')) {
      const text = action.slice(5);
      if (text) wc.findInPage(text);
      else wc.stopFindInPage('clearSelection');
    }
    return { ok: true, url: wc.getURL() };
  });
  ipcMain.on('webview-register', (_e, msg) => {
    if (!msg) return;
    const wc = webContents.fromId(Number(msg.id));
    if (!wc || wc.isDestroyed()) return;
    if (msg.kind === 'app') { attachAppWebContents(msg, wc); return; }
    if (msg.kind === 'connector') {
      setupVaultSession();
      wc.setUserAgent(cleanUA());
      wc.__muselehaAttached = true;
      installPopupHandler(wc); // sign-in popups in-app, vault partition
      return;
    }
    const slot = Number(msg.slot);
    if (!account(slot)) return;
    if (msg.tabId) tabWc.set(slot + ':' + msg.tabId, wc);
    if (msg.active !== false || !views.has(slot)) views.set(slot, { wc, lastUsed: Date.now() });
    attachWebContents(slot, wc);
    enforceWarmLimit();
    pushState();
  });
  ipcMain.on('set-active-tab', (_e, msg) => {
    if (!msg) return;
    const slot = Number(msg.slot);
    const wc = tabWc.get(slot + ':' + msg.tabId);
    if (wc && !wc.isDestroyed()) {
      views.set(slot, { wc, lastUsed: Date.now() });
      sendUi({ type: 'nav-state', slot, url: wc.getURL(),
        canBack: wc.navigationHistory.canGoBack(),
        canForward: wc.navigationHistory.canGoForward() });
    }
  });
  ipcMain.handle('save-tabs', (_e, slot, tabs, activeTabId, tabNames) => {
    const a = account(Number(slot));
    if (!a) return { ok: false };
    const clean = profiles.sanitizeAccountTabs(
      (Array.isArray(tabs) ? tabs : [])
        .filter((t) => !(t && t.incognito))
        .map((t) => ({
          id: String((t && t.id) || ''),
          url: String((t && t.url) || '').slice(0, 2000),
          title: String((t && t.title) || '').slice(0, 200),
          autoTitle: String((t && t.autoTitle) || '').slice(0, 120),
          customTitle: String((t && t.customTitle) || '').slice(0, 120),
          pinned: !!(t && t.pinned),
          group: String((t && t.group) || '').slice(0, 40),
        })), String(activeTabId || ''), 'https://muse.ai/');
    a.tabs = clean.tabs.map(({ loaded, ...t }) => t);
    a.activeTabId = clean.activeId;
    if (tabNames && typeof tabNames === 'object' && !Array.isArray(tabNames)) {
      a.tabNames = Object.fromEntries(Object.entries(tabNames).slice(0, 300)
        .filter(([k, v]) => k && String(v).trim())
        .map(([k, v]) => [String(k).slice(0, 300), String(v).slice(0, 120)]));
    }
    saveConfig();
    return { ok: true };
  });
  ipcMain.on('connector-view-closed', (_e, id) => {
    if (connectorOpenId === id) connectorOpenId = '';
    const c = findConnector(id);
    if (c) refreshConnectorSession(c);
    pushState();
  });
  ipcMain.handle('save-settings', (_e, patch) => {
    config.settings = { ...config.settings, ...patch };
    config.settings.warmLimit = Math.max(1, Math.min(50,
      Number(config.settings.warmLimit) || 3));
    if (patch.autoBackup) {
      const { password: abPassword, passEnc: _drop, ...abRest } =
        patch.autoBackup;
      config.settings.autoBackup = {
        ...(config.settings.autoBackup || {}), ...abRest };
      if (abPassword) {
        config.settings.autoBackup.passEnc =
          encryptSecret(String(abPassword));
      }
    }
    config.settings.theme = identity.normalizeThemeMode(config.settings.theme);
    config.settings.themeName = identity.normalizeThemeName(config.settings.themeName);
    config.settings.panelPinned = !!config.settings.panelPinned;
    nativeTheme.themeSource = config.settings.theme;
    config.settings.uiScale = [80, 90, 100, 110, 125, 150]
      .includes(Number(config.settings.uiScale)) ? Number(config.settings.uiScale) : 100;
    // UI scale is applied to the app chrome only (renderer CSS zoom
    // on sidebar/tabstrip/toolbar/panel). Zooming the host page would
    // shrink the layout viewport and leave the guest page not filling
    // the window frame, so the host zoom factor stays at 1.
    if (win && !win.isDestroyed()) win.webContents.setZoomFactor(1);
    config.settings.enterToSend = config.settings.enterToSend !== false;
    saveConfig(true);
    // Apply Enter behaviour to every open account/app immediately.
    if (patch.enterToSend !== undefined) for (const slot of views.keys()) injectAutomation(slot, null, true);
    applyLoginItem();
    enforceWarmLimit();
    pushState();
    return { ok: true };
  });
  ipcMain.handle('save-job', (_e, job) => {
    if (!job.id) {
      job.id = 'job' + Date.now().toString(36) + Math.random().toString(36).slice(2, 6);
      job.createdAt = Date.now();
    }
    job.attachments = storeAttachments(job);
    const i = config.jobs.findIndex((j) => j.id === job.id);
    if (i >= 0) config.jobs[i] = { ...config.jobs[i], ...job };
    else config.jobs.push(job);
    saveConfig(true);
    pushState();
    return { ok: true, job };
  });
  ipcMain.handle('duplicate-job', (_e, id) => {
    const src = config.jobs.find((j) => j.id === id);
    if (!src) return { ok: false, error: 'Không tìm thấy lịch.' };
    const copy = JSON.parse(JSON.stringify(src));
    copy.id = 'job' + Date.now().toString(36) + Math.random().toString(36).slice(2, 6);
    copy.createdAt = Date.now();
    const srcDir = jobDir(src.id);
    const dstDir = jobDir(copy.id);
    fs.mkdirSync(dstDir, { recursive: true });
    for (const att of copy.attachments || []) {
      if (att.stored && fs.existsSync(path.join(srcDir, att.stored))) {
        fs.copyFileSync(path.join(srcDir, att.stored), path.join(dstDir, att.stored));
      }
    }
    config.jobs.push(copy);
    saveConfig(true);
    pushState();
    return { ok: true, job: copy };
  });
  ipcMain.handle('pick-attachments', async () => {
    const { canceled, filePaths } = await dialog.showOpenDialog(win, {
      title: 'Chọn file / ảnh đính kèm',
      properties: ['openFile', 'multiSelections'],
    });
    if (canceled) return { ok: false, canceled: true, files: [] };
    return { ok: true, files: filePaths.map(fileInfo).filter(Boolean) };
  });
  ipcMain.handle('stat-files', (_e, paths) => ({
    ok: true, files: (paths || []).map(fileInfo).filter(Boolean),
  }));
  ipcMain.handle('attachment-thumbs', (_e, jobId) => {
    const job = config.jobs.find((j) => j.id === jobId);
    const thumbs = {};
    if (job) {
      for (const att of job.attachments || []) {
        if (att.stored) thumbs[att.stored] = thumbFor(path.join(jobDir(jobId), att.stored));
      }
    }
    return { ok: true, thumbs };
  });
  ipcMain.handle('delete-job', (_e, id) => {
    config.jobs = config.jobs.filter((j) => j.id !== id);
    fs.rmSync(jobDir(id), { recursive: true, force: true });
    saveConfig(true);
    pushState();
    return { ok: true };
  });
  ipcMain.handle('run-job-now', (_e, id) => {
    const job = config.jobs.find((j) => j.id === id);
    if (!job) return { ok: false, error: 'Không tìm thấy lịch.' };
    runJob({ ...job, repeat: 'daily' }, new Date(), false);
    return { ok: true };
  });
  ipcMain.handle('backup', async (_e, password) => {
    try { return await doBackup(password || ''); }
    catch (e) { return { ok: false, error: e.message }; }
  });
  ipcMain.handle('restore-pick', () => restorePick());
  ipcMain.handle('restore-prepare', (_e, password) => restorePrepare(password || ''));
  ipcMain.handle('restore-apply', async () => {
    try { return await restoreApply(); }
    catch (e) { return { ok: false, error: e.message }; }
  });
  ipcMain.handle('restore-cancel', () => {
    if (pendingRestore && pendingRestore.tmpDir) fs.rmSync(pendingRestore.tmpDir, { recursive: true, force: true });
    pendingRestore = null;
    return { ok: true };
  });
  ipcMain.handle('app-save', (_e, input) => {
    const made = appsCatalog.normalizeApp(input || {});
    if (!made.ok) return made;
    if (!config.apps) config.apps = [];
    const i = config.apps.findIndex((x) => x.id === made.app.id);
    if (i >= 0) config.apps[i] = made.app; else config.apps.push(made.app);
    saveConfig(true); pushState();
    return { ok: true, app: made.app };
  });
  ipcMain.handle('app-delete', (_e, id) => {
    const entry = (config.apps || []).find((x) => x.id === id);
    config.apps = (config.apps || []).filter((x) => x.id !== id);
    sendUi({ type: 'destroy-app-webviews', appId: id });
    if (entry) {
      for (const acc of entry.accounts || []) {
        const dir = path.join(app.getPath('userData'), 'Partitions',
          appsCatalog.partitionOf(entry.id, acc.id).replace('persist:', ''));
        fs.rmSync(dir, { recursive: true, force: true });
      }
    }
    saveConfig(true); pushState();
    return { ok: true };
  });
  ipcMain.handle('app-reorder', (_e, ids) => {
    const order = new Map((ids || []).map((id, i) => [id, i]));
    config.apps = (config.apps || []).slice()
      .sort((a, b) => (order.get(a.id) ?? 99) - (order.get(b.id) ?? 99));
    saveConfig(true); pushState();
    return { ok: true };
  });
  ipcMain.handle('save-app-tabs', (_e, appId, accountId, tabs, activeTabId, zoom) => {
    const entry = (config.apps || []).find((x) => x.id === appId);
    const acc = entry && entry.accounts.find((x) => x.id === accountId);
    if (!acc) return { ok: false };
    acc.tabs = (Array.isArray(tabs) ? tabs : []).slice(0, 30).map((t) => ({
      id: String(t.id || ''), url: String(t.url || '').slice(0, 2000),
      title: String(t.title || '').slice(0, 200),
      autoTitle: String(t.autoTitle || '').slice(0, 120),
      customTitle: String(t.customTitle || '').slice(0, 120),
    })).filter((t) => t.id);
    acc.activeTabId = String(activeTabId || '');
    if (zoom) acc.zoom = Math.max(50, Math.min(200, Number(zoom) || 100));
    entry.activeAccountId = accountId;
    saveConfig();
    return { ok: true };
  });
  ipcMain.handle('pick-icon', async () => {
    const { canceled, filePaths } = await dialog.showOpenDialog(win, {
      title: 'Chọn biểu tượng ứng dụng', properties: ['openFile'],
      filters: [{ name: 'Ảnh', extensions: ['png', 'jpg', 'jpeg', 'webp', 'svg', 'ico'] }] });
    if (canceled || !filePaths[0]) return { ok: false, canceled: true };
    const data = fs.readFileSync(filePaths[0]);
    if (data.length > 300000) return { ok: false, error: 'Ảnh biểu tượng quá lớn (tối đa 300 KB).' };
    const ext = path.extname(filePaths[0]).slice(1).toLowerCase();
    const mime = ext === 'svg' ? 'image/svg+xml' : ext === 'ico' ? 'image/x-icon'
      : 'image/' + (ext === 'jpg' ? 'jpeg' : ext);
    return { ok: true, icon: 'data:' + mime + ';base64,' + data.toString('base64') };
  });
  ipcMain.handle('pick-folder', async () => {
    const { canceled, filePaths } = await dialog.showOpenDialog(win, {
      title: 'Chọn thư mục sao lưu', properties: ['openDirectory', 'createDirectory'] });
    if (canceled || !filePaths[0]) return { ok: false, canceled: true };
    return { ok: true, folder: filePaths[0] };
  });
  ipcMain.handle('backup-to', async (_e, input) => {
    try { return await writeBackupTo(String(input.path), input.password || ''); }
    catch (e) { return { ok: false, error: e.message }; }
  });
  ipcMain.handle('restore-from', async (_e, input) => {
    pendingRestore = { filePath: String(input.path),
      encrypted: backup.isEncrypted(String(input.path)) };
    const prep = await restorePrepare(input.password || '');
    if (!prep.ok) return prep;
    return restoreApply();
  });
  ipcMain.handle('auto-backup-run', async () => runAutoBackup('manual'));
  ipcMain.handle('open-downloads', () => {
    const dir = path.join(app.getPath('downloads'), 'MuseLEHA');
    fs.mkdirSync(dir, { recursive: true });
    shell.openPath(dir);
    return { ok: true };
  });
  ipcMain.handle('clear-logs', (_e, kind) => {
    if (config.logs[kind]) config.logs[kind] = [];
    saveConfig(true);
    pushState();
    return { ok: true };
  });
  /* ---- Connector IPC ---- */
  ipcMain.handle('connector-add', (_e, input) => {
    const made = connectors.makeConnector(input || {});
    if (!made.ok) return made;
    config.connectors.push(made.connector);
    auditConnector('Thêm kết nối ' + made.connector.name);
    return { ok: true, connector: made.connector };
  });
  ipcMain.handle('connector-update', (_e, id, patch) => {
    const c = findConnector(id);
    if (!c) return { ok: false, error: 'Không tìm thấy kết nối.' };
    if (patch.name !== undefined && String(patch.name).trim()) c.name = String(patch.name).trim();
    if (patch.url !== undefined) {
      const url = connectors.validUrl(patch.url);
      if (!url) return { ok: false, error: 'URL kết nối không hợp lệ (cần http/https).' };
      c.url = url;
    }
    if (patch.sensitive !== undefined) c.sensitive = !!patch.sensitive;
    if (patch.note !== undefined) c.note = String(patch.note);
    if (patch.connected !== undefined) c.connected = !!patch.connected;
    saveConfig(true);
    pushState();
    return { ok: true };
  });
  ipcMain.handle('connector-delete', async (_e, id) => {
    const c = findConnector(id);
    if (!c) return { ok: false, error: 'Không tìm thấy kết nối.' };
    if (connectorOpenId === id) {
      connectorOpenId = '';
      sendUi({ type: 'destroy-connector-webview' });
    }
    // The vault profile is shared by all connectors, so deleting one
    // connector does not wipe the shared session.
    config.connectors = config.connectors.filter((x) => x.id !== id);
    config.connectorRequests = config.connectorRequests.filter((r) => r.connectorId !== id);
    config.connectorGrants = config.connectorGrants.filter((g) => g.connectorId !== id);
    auditConnector('Xoá kết nối ' + c.name);
    return { ok: true };
  });
  ipcMain.handle('connector-open', (_e, id, forSlot) => {
    const c = findConnector(id);
    if (!c) return { ok: false, error: 'Không tìm thấy kết nối.' };
    const slot = Number(forSlot) || 0;
    if (slot && slot !== config.mainApproverSlot) {
      const grant = connectors.activeGrant(config.connectorGrants, id, slot);
      if (!grant) {
        return { ok: false, needsApproval: true,
          error: 'Tài khoản này chưa có quyền còn hạn cho ' + c.name + '. Hãy gửi yêu cầu duyệt.' };
      }
      return openConnectorWindow(c, account(slot).name || 'Tài khoản ' + slot);
    }
    return openConnectorWindow(c, slot ? (account(slot).name || 'Tài khoản ' + slot) : 'Ha');
  });
  ipcMain.handle('connector-set-approver', (_e, slot) => {
    config.mainApproverSlot = Number(slot) || 0;
    const label = config.mainApproverSlot
      ? (account(config.mainApproverSlot).name || 'Tài khoản ' + config.mainApproverSlot)
      : 'Tự duyệt';
    auditConnector('Đặt Muse chính duyệt kết nối: ' + label);
    return { ok: true };
  });
  ipcMain.handle('connector-request', (_e, input) => {
    const c = findConnector(input && input.connectorId);
    const made = connectors.makeRequest(input || {}, c);
    if (!made.ok) return made;
    if (!account(made.request.slot).created) {
      return { ok: false, error: 'Tài khoản xin quyền chưa được tạo.' };
    }
    config.connectorRequests.unshift(made.request);
    config.connectorRequests = config.connectorRequests.slice(0, 100);
    auditConnector((account(made.request.slot).name || 'Tài khoản ' + made.request.slot) +
      ' xin vào ' + c.name + ' (' + made.request.minutes + ' phút)' +
      (made.request.task ? ': ' + made.request.task : ''));
    return { ok: true, request: made.request };
  });
  ipcMain.handle('connector-decide', (_e, requestId, approve) => {
    const req = config.connectorRequests.find((r) => r.id === requestId);
    if (!req || req.status !== 'pending') {
      return { ok: false, error: 'Yêu cầu không còn chờ duyệt.' };
    }
    const c = findConnector(req.connectorId);
    req.status = approve ? 'approved' : 'denied';
    req.decidedAt = Date.now();
    req.decidedBy = config.mainApproverSlot
      ? (account(config.mainApproverSlot).name || 'Tài khoản ' + config.mainApproverSlot)
      : 'Ha';
    let grant = null;
    if (approve && c) {
      grant = connectors.grantFromRequest(req, c);
      config.connectorGrants.unshift(grant);
      config.connectorGrants = config.connectorGrants.slice(0, 100);
    }
    auditConnector(req.decidedBy + (approve ? ' duyệt ' : ' từ chối ') +
      (account(req.slot).name || 'Tài khoản ' + req.slot) + ' vào ' +
      (c ? c.name : req.connectorId) +
      (grant ? ' trong ' + grant.minutes + ' phút' : ''));
    return { ok: true, grant };
  });
  ipcMain.handle('connector-revoke', (_e, grantId) => {
    const grant = config.connectorGrants.find((g) => g.id === grantId);
    if (!grant) return { ok: false, error: 'Không tìm thấy quyền.' };
    grant.revoked = true;
    const c = findConnector(grant.connectorId);
    auditConnector('Thu hồi quyền ' +
      (account(grant.slot).name || 'Tài khoản ' + grant.slot) + ' vào ' +
      (c ? c.name : grant.connectorId));
    return { ok: true };
  });

  /* ---- Team workflow IPC ---- */
  ipcMain.handle('workflow-save', (_e, input) => {
    const made = workflows.normalizeWorkflow(input || {});
    if (!made.ok) return made;
    for (const role of ['lam', 'kiem', 'chot']) {
      if (!account(made.workflow.roles[role]).created) {
        return { ok: false, error: 'Vai ' + workflows.ROLE_LABELS[role] +
          ' chưa chọn tài khoản đã tạo.' };
      }
    }
    const i = config.workflows.findIndex((x) => x.id === made.workflow.id);
    if (i >= 0) {
      made.workflow.pipeline = config.workflows[i].pipeline || null;
      made.workflow.lastRunAt = config.workflows[i].lastRunAt || 0;
      config.workflows[i] = made.workflow;
    } else config.workflows.push(made.workflow);
    ensureTeamWorkspace(made.workflow);
    saveConfig(true);
    pushState();
    return { ok: true, workflow: made.workflow };
  });
  ipcMain.handle('workflow-delete', (_e, id) => {
    config.workflows = config.workflows.filter((x) => x.id !== id);
    saveConfig(true);
    pushState();
    return { ok: true };
  });
  ipcMain.handle('workflow-run', (_e, id) => {
    const wf = config.workflows.find((x) => x.id === id);
    if (!wf) return { ok: false, error: 'Không tìm thấy quy trình phối hợp.' };
    ensureTeamWorkspace(wf);
    wf.pipeline = { index: 0, step: 'lam', round: 1, status: 'starting',
      gateApproved: false, lastSlot: 0, startedAt: Date.now(), updatedAt: Date.now() };
    wf.lastRunAt = Date.now();
    saveConfig(true);
    teamLog(wf, 'Bắt đầu pipeline nhanh Làm → Kiểm chéo → Chốt final; ' +
      'file chuyển trực tiếp giữa các Muse, thư mục chỉ lưu/audit: ' + wf.workspace);
    pushState();
    sendTeamStep(wf);
    return { ok: true, jobs: teamBus.pipelineSteps(wf.rounds).length, gate: wf.haGate,
      workspace: wf.workspace };
  });
  ipcMain.handle('workflow-advance', (_e, id) => {
    const wf = config.workflows.find((x) => x.id === id);
    if (!wf || !wf.pipeline) return { ok: false, error: 'Quy trình chưa chạy.' };
    if (wf.pipeline.status === 'waiting-approval') {
      wf.pipeline.gateApproved = true;
      wf.pipeline.index -= 1; // advanceTeam re-enters the Chot step
      advanceTeam(wf, 'ha-approved');
    } else if (wf.pipeline.status === 'needs-manual-attach') {
      // One-click attach retry for the paused step.
      const slot = wf.roles[wf.pipeline.step];
      const files = (wf.pipeline.pendingFiles || []).filter((f) => fs.existsSync(f));
      attachToAccount(slot, files).then((ar) => {
        if (ar.ok) {
          wf.pipeline.status = 'waiting-output';
          wf.pipeline.pendingFiles = [];
          teamLog(wf, 'Đã đính kèm file, chờ kết quả bước ' +
            teamBus.ROLE_LABELS[wf.pipeline.step] + '.');
        } else {
          require('electron').clipboard.writeText(files.join('\n'));
          teamLog(wf, 'Vẫn không đính kèm tự động được; đường dẫn đã copy để dán/kéo thả thủ công.');
        }
        saveConfig(true); pushState();
      });
    } else {
      advanceTeam(wf, 'manual');
    }
    return { ok: true };
  });
  ipcMain.handle('workflow-open-folder', (_e, id) => {
    const wf = config.workflows.find((x) => x.id === id);
    if (!wf) return { ok: false };
    ensureTeamWorkspace(wf);
    shell.openPath(wf.workspace);
    return { ok: true, workspace: wf.workspace };
  });
  ipcMain.handle('team-send-file', async (_e, input) => {
    const fromSlot = Number(input && input.fromSlot) || activeSlot;
    const toSlot = Number(input && input.toSlot) || 0;
    if (!toSlot || !account(toSlot) || !account(toSlot).created) {
      return { ok: false, error: 'Hãy chọn tài khoản nhận.' };
    }
    let filePath = String((input && input.path) || '');
    if (!filePath) {
      const { canceled, filePaths } = await dialog.showOpenDialog(win, {
        title: 'Chọn file gửi cho Muse khác', properties: ['openFile'] });
      if (canceled || !filePaths[0]) return { ok: false, canceled: true };
      filePath = filePaths[0];
    }
    if (!fs.existsSync(filePath)) return { ok: false, error: 'File không tồn tại.' };
    const rec = addTransfer({ workflowId: '', workflow: 'Gửi file trực tiếp',
      step: 'manual', fromSlot, toSlot, name: path.basename(filePath),
      size: fs.statSync(filePath).size, status: 'attaching', progress: 30 });
    const ar = await attachToAccount(toSlot, [filePath]);
    if (!ar.ok) {
      require('electron').clipboard.writeText(filePath);
      updateTransfer(rec, { status: 'needs-manual-attach', progress: 50 });
      return { ok: false, error: 'Không đính kèm tự động được (' + ar.error +
        '); đường dẫn file đã copy để dán/kéo thả vào ô soạn tin.' };
    }
    // Attached but NOT sent: the user confirms in the composer
    // (approval gate), or taps "Gửi ngay" in the Team panel.
    pendingManualSend = { slot: toSlot, path: filePath, transferId: rec.id };
    updateTransfer(rec, { status: 'awaiting-confirm', progress: 90 });
    return { ok: true, transferId: rec.id };
  });
  // ---- Shared library (knowledge + style) with approval gate ----
  const libSnapshot = () => JSON.parse(JSON.stringify({
    version: config.library.version, style: config.library.style, items: config.library.items }));
  const libApply = (snap, note) => {
    config.library.history.unshift({ ...libSnapshot(), time: Date.now(), note: note || '' });
    config.library.history = config.library.history.slice(0, 30);
    config.library.style = snap.style || config.library.style;
    config.library.items = Array.isArray(snap.items) ? snap.items : config.library.items;
    config.library.version = (config.library.version || 0) + 1;
    saveConfig(true); pushState();
    return config.library.version;
  };
  ipcMain.handle('library-propose', (_e, input) => {
    const snap = { style: (input && input.style) || config.library.style,
      items: Array.isArray(input && input.items) ? input.items : config.library.items };
    if (config.library.approvalGate === false) {
      return { ok: true, version: libApply(snap, 'applied') };
    }
    const id = 'lib-' + Date.now();
    config.library.pending.unshift({ id, time: Date.now(), from: String((input && input.from) || 'Bạn'),
      note: String((input && input.note) || 'Cập nhật thư viện'), snapshot: snap });
    saveConfig(true); pushState();
    return { ok: true, pending: id };
  });
  ipcMain.handle('library-decide', (_e, id, approve) => {
    const i = config.library.pending.findIndex((x) => x.id === id);
    if (i < 0) return { ok: false, error: 'Không tìm thấy đề xuất.' };
    const [entry] = config.library.pending.splice(i, 1);
    const version = approve ? libApply(entry.snapshot, entry.note) : config.library.version;
    saveConfig(true); pushState();
    return { ok: true, version };
  });
  ipcMain.handle('library-rollback', (_e, version) => {
    const h = config.library.history.find((x) => x.version === Number(version));
    if (!h) return { ok: false, error: 'Không tìm thấy phiên bản.' };
    return { ok: true, version: libApply({ style: h.style, items: h.items }, 'rollback v' + version) };
  });
  ipcMain.handle('library-gate', (_e, on) => {
    config.library.approvalGate = !!on; saveConfig(true); pushState();
    return { ok: true, approvalGate: config.library.approvalGate };
  });
  ipcMain.handle('library-sync', async (_e, slots) => {
    const lib = config.library;
    const dir = path.join(app.getPath('userData'), 'library');
    fs.mkdirSync(dir, { recursive: true });
    const pack = path.join(dir, 'thu-vien-chung-v' + lib.version + '.md');
    const lines = ['# Thư viện chung — phiên bản ' + lib.version, '',
      '## Phong cách', '- Giọng điệu: ' + (lib.style.tone || ''),
      '- Định dạng: ' + (lib.style.format || ''), '- Gu thiết kế: ' + (lib.style.taste || ''),
      '- Nên: ' + (lib.style.dos || ''), '- Không nên: ' + (lib.style.donts || ''), '', '## Nội dung'];
    for (const it of lib.items) lines.push('### [' + it.type + '] ' + it.title +
      (it.tags ? ' (' + it.tags + ')' : ''), it.content || it.url || it.path || '', '');
    fs.writeFileSync(pack, lines.join('\n'));
    const files = [pack, ...lib.items.map((i) => i.path).filter((x) => x && fs.existsSync(x))];
    const targets = (Array.isArray(slots) ? slots : []).map(Number)
      .filter((s) => account(s) && account(s).created);
    const results = [];
    for (const slot of targets) {
      const ar = await attachToAccount(slot, files).catch((e) => ({ ok: false, error: e.message }));
      if (ar.ok) lib.synced[slot] = lib.version;
      results.push({ slot, ok: ar.ok, error: ar.error || '' });
    }
    saveConfig(true); pushState();
    return { ok: results.every((r) => r.ok), version: lib.version, results, pack };
  });
  // 1.8.9 common Team frame: post once, relay into every target's
  // real composer (auto-relay on), or hold for approval (off).
  ipcMain.handle('team-send-paths', async (_e, input) => {
    const paths = (Array.isArray(input && input.paths) ? input.paths : [])
      .map(String).filter((x) => x && fs.existsSync(x));
    const message = String((input && input.message) || '').slice(0, 8000);
    let targets = (Array.isArray(input && input.targets) ? input.targets : [])
      .map(Number).filter((s) => account(s) && account(s).created);
    if (input && input.all) {
      targets = config.accounts.filter((a) => a.created).map((a) => a.slot);
    }
    const appTargets = (Array.isArray(input && input.appTargets)
      ? input.appTargets : []).map(String);
    if (!targets.length && !appTargets.length) {
      return { ok: false, error: 'Hãy chọn Muse nhận.' };
    }
    if (!message.trim() && !paths.length) {
      return { ok: false, error: 'Nhập nội dung hoặc đính kèm file.' };
    }
    const autoRelay = !input || input.autoRelay !== false;
    const toLabels = [
      ...targets.map((s) => account(s).name || 'Tài khoản ' + s),
      ...appTargets,
    ];
    const msg = addTeamMessage({
      kind: paths.length && !message.trim() ? 'product' : 'message',
      threadId: String((input && input.threadId) || 'direct'),
      threadLabel: String((input && input.threadLabel) || 'Trao đổi chung'),
      from: { kind: 'user',
        label: (config.settings && config.settings.userDisplayName) || 'Bạn' },
      to: toLabels,
      text: message,
      files: paths.map((fp) => ({ name: path.basename(fp),
        size: fs.statSync(fp).size, path: fp, thumb: thumbFor(fp) })),
      status: autoRelay ? 'sending' : 'awaiting-approval',
      replyTo: String((input && input.replyTo) || ''),
      detail: autoRelay ? '' : 'Chờ duyệt trước khi chuyển tiếp',
    });
    if (!autoRelay) {
      // Held in the common frame; Duyệt & gửi relays it later.
      msg.targets = targets; msg.appTargets = appTargets;
      saveConfig(true); pushState();
      return { ok: true, held: true, messageId: msg.id, results: [] };
    }
    const results = [];
    for (const toSlot of targets) {
      const r = await relayToAccount(toSlot, message, paths)
        .catch((e) => ({ ok: false, error: e.message }));
      for (const fp of paths) addTransfer({ workflowId: '',
        workflow: 'Đội Muse trực tiếp', step: 'manual',
        fromSlot: activeSlot, toSlot, name: path.basename(fp),
        size: fs.statSync(fp).size,
        status: r.ok ? 'sent' : 'needs-manual-attach',
        progress: r.ok ? 100 : 50 });
      results.push({ slot: toSlot, ok: r.ok, error: r.error || '' });
    }
    for (const key of appTargets) {
      const r = await relayToApp(key, message, paths)
        .catch((e) => ({ ok: false, error: e.message }));
      for (const fp of paths) addTransfer({ workflowId: '',
        workflow: 'Đội xuyên ứng dụng', step: 'manual',
        fromSlot: activeSlot, toSlot: 0, name: path.basename(fp),
        size: fs.statSync(fp).size,
        status: r.ok ? 'sent' : 'needs-manual-attach',
        progress: r.ok ? 100 : 50 });
      results.push({ slot: 0, app: key, ok: r.ok, error: r.error || '' });
    }
    const allOk = results.every((r) => r.ok);
    updateTeamMessage(msg.id, {
      status: allOk ? 'sent' : 'failed',
      detail: allOk ? 'Đã chuyển tiếp tới ' + toLabels.join(', ')
        : results.filter((r) => !r.ok).map((r) => r.error).join('; '),
    });
    addLog('team', { workflow: 'Đội Muse trực tiếp',
      detail: 'Giao việc cho ' + toLabels.join(', ') + ': ' +
        message.slice(0, 200) });
    pushState();
    return { ok: allOk, messageId: msg.id, results,
      error: results.filter((r) => !r.ok).map((r) => r.error).join('; ') };
  });
  // Approve/reject a held message or a product card in the frame.
  ipcMain.handle('team-chat-decide', async (_e, id, approve) => {
    const msg = (config.teamChat || []).find((m) => m.id === id);
    if (!msg) return { ok: false, error: 'Không tìm thấy mục này.' };
    if (!approve) {
      updateTeamMessage(id, { status: 'rejected',
        detail: 'Đã từ chối' });
      return { ok: true };
    }
    const targets = (msg.targets || msg._targets || []).map(Number)
      .filter((s) => account(s) && account(s).created);
    const appTargets = (msg.appTargets || msg._appTargets || []).map(String);
    const paths = (msg.files || []).map((f) => f.path)
      .filter((x) => x && fs.existsSync(x));
    if (!targets.length && !appTargets.length) {
      // Product card approval: mark approved, nothing to relay.
      updateTeamMessage(id, { status: 'approved',
        detail: 'Đã duyệt sản phẩm' });
      return { ok: true };
    }
    updateTeamMessage(id, { status: 'sending', detail: 'Đang chuyển tiếp…' });
    const results = [];
    for (const toSlot of targets) {
      results.push(await relayToAccount(toSlot, msg.text, paths)
        .catch((e) => ({ ok: false, error: e.message })));
    }
    for (const key of appTargets) {
      results.push(await relayToApp(key, msg.text, paths)
        .catch((e) => ({ ok: false, error: e.message })));
    }
    const allOk = results.every((r) => r.ok);
    updateTeamMessage(id, { status: allOk ? 'approved' : 'failed',
      detail: allOk ? 'Đã duyệt và chuyển tiếp'
        : results.filter((r) => !r.ok).map((r) => r.error).join('; ') });
    return { ok: allOk,
      error: results.filter((r) => !r.ok).map((r) => r.error).join('; ') };
  });
  ipcMain.handle('set-active-app', (_e, activeApp) => {
    config.activeApp = (activeApp && activeApp.appId)
      ? { appId: String(activeApp.appId),
          accountId: String(activeApp.accountId || '') } : null;
    saveConfig();
    return { ok: true };
  });
  ipcMain.handle('team-confirm-send', async () => {
    if (!pendingManualSend) return { ok: false, error: 'Không có file đang chờ gửi.' };
    const { slot, transferId } = pendingManualSend;
    const rec = await ensureViewForJob(slot);
    injectAutomation(slot, rec.wc);
    const result = await rec.wc.executeJavaScript(
      'window.__muselehaClickSend ? window.__muselehaClickSend() : "not-found"', true)
      .catch(() => 'error');
    const tr = (config.teamTransfers || []).find((t) => t.id === transferId);
    if (tr) updateTransfer(tr, { status: result === 'not-found' ? 'failed' : 'sent', progress: 100 });
    pendingManualSend = null;
    return { ok: result !== 'not-found' && result !== 'error' };
  });
  ipcMain.handle('workflow-approve-gate', (_e, jobId) => {
    const job = config.jobs.find((j) => j.id === jobId && j.gate === 'ha');
    if (!job) return { ok: false, error: 'Không tìm thấy bước Chốt đang chờ duyệt.' };
    const when = new Date(Date.now() + 60000);
    const pad = (n) => String(n).padStart(2, '0');
    job.date = when.getFullYear() + '-' + pad(when.getMonth() + 1) + '-' + pad(when.getDate());
    job.time = pad(when.getHours()) + ':' + pad(when.getMinutes());
    job.createdAt = Date.now();
    job.enabled = true;
    job.gate = '';
    saveConfig(true);
    addLog('team', { workflowId: job.workflowId, workflow: job.workflowName,
      detail: 'Đã duyệt bước Chốt final, lệnh sẽ gửi sau khoảng 1 phút.' });
    pushState();
    return { ok: true };
  });

  ipcMain.on('page-event', (e, ev) => {
    if (!ev) return;
    ev.slot = slotByWcId(e.sender.id); // sender-derived only, never page-supplied
    if (!ev.slot || !account(ev.slot)) return;
    const a = account(ev.slot);
    if (ev.type === 'page-click') { sendUi({ type: 'page-click' }); return; }
    if (ev.type === 'tab-title') {
      sendUi({ type: 'tab-title', slot: ev.slot,
        tabId: tabIdByWcId(e.sender.id),
        name: String((ev.data && ev.data.name) || '').slice(0, 120),
        url: String((ev.data && ev.data.url) || '').slice(0, 2000) });
      return;
    }
    if (ev.type === 'seen-url') markSeen(ev.slot, ev.data.url);
    else if (ev.type === 'draft') {
      const tabId = tabIdByWcId(e.sender.id);
      const text = String((ev.data && ev.data.text) || '');
      if (!a.drafts) a.drafts = {};
      if (text.trim()) {
        a.drafts[draftKey(tabId, ev.data.path || '/')] = {
          path: ev.data.path || '/', text: text.slice(0, 20000), time: Date.now() };
      } else {
        delete a.drafts[draftKey(tabId, ev.data.path || '/')];
      }
      a.draft = null;
      saveConfig();
    }
    else if (ev.type === 'draft-clear') {
      clearDraft(ev.slot, tabIdByWcId(e.sender.id),
        (ev.data && ev.data.path) || '/', (ev.data && ev.data.text) || '');
    }
    else if (ev.type === 'manual-download') {
      // User clicked a Drive/file link: background download on
      // this account's session, original filename, no modal.
      startBackgroundDownload(e.sender,
        ev.data.originalUrl || ev.data.url, ev.data.filename || '');
    }
    else if (ev.type === 'auto-download') {
      markSeen(ev.slot, ev.data.url);
      startBackgroundDownload(e.sender, ev.data.url, ev.data.filename || '');
    } else if (ev.type === 'auto-approve') {
      addLog('approve', { slot: ev.slot, account: a.name, label: ev.data.label,
        snippet: ev.data.snippet, action: ev.data.action });
      if (ev.data.action === 'skipped-payment') {
        // Payment prompt was left fully visible for the user.
        sendUi({ type: 'auto-approve', slot: ev.slot,
          action: 'skipped-payment', label: ev.data.label });
        notify('MuseLEHA — cần bạn duyệt (liên quan thanh toán)',
          `${a.name || 'Tài khoản ' + ev.slot}: ${(ev.data.snippet || '').slice(0, 100)}`, ev.slot);
      } else if (ev.data.action === 'clicked' && ev.data.silent) {
        // Brief status chip only — the dialog itself was hidden.
        sendUi({ type: 'auto-approve', slot: ev.slot,
          action: 'clicked', label: ev.data.label });
      }
    }
  });
}

function applyLoginItem() {
  try {
    app.setLoginItemSettings({
      openAtLogin: !!config.settings.autoStart,
      args: config.settings.startMinimized ? ['--hidden'] : [],
    });
  } catch (_) {}
}
function showWindow() {
  if (!win) return;
  if (win.isMinimized()) win.restore();
  win.show();
  win.focus();
}
function buildTrayMenu() {
  if (!tray) return;
  const items = [{ label: 'Mở MuseLEHA', click: showWindow }, { type: 'separator' }];
  for (const a of config.accounts) {
    if (!a.created) continue;
    items.push({ label: a.name || 'Tài khoản ' + a.slot,
      click: () => { showWindow(); openAccount(a.slot); } });
  }
  items.push({ type: 'separator' },
    { label: 'Thoát hẳn', click: () => { quitting = true; app.quit(); } });
  tray.setContextMenu(Menu.buildFromTemplate(items));
}
function createWindow(startHidden) {
  win = new BrowserWindow({
    // 1.8.6: native title bar hidden (frameless) with a compact
    // in-app drag bar + custom window controls. thickFrame keeps
    // the Windows resize border, Snap/split-screen behaviour and
    // shadow; never always-on-top, no content protection, no
    // transparency/overlay, so screenshot tools (Voxtex) capture a
    // normal top-level window.
    width: 1280, height: 820, useContentSize: true, minWidth: 480, minHeight: 400,
    frame: false, thickFrame: true, transparent: false, alwaysOnTop: false, skipTaskbar: false,
    resizable: true, maximizable: true, minimizable: true, fullscreenable: true, movable: true,
    title: 'MuseLEHA',
    icon: path.join(__dirname, 'icon.png'),
    show: !startHidden,
    autoHideMenuBar: true,
    backgroundColor: nativeTheme.shouldUseDarkColors ? '#0F1117' : '#F5F6FA',
    webPreferences: {
      preload: path.join(__dirname, 'preload-ui.js'),
      webviewTag: true,
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true,
    },
  });
  win.webContents.__muselehaMain = true;
  installPopupHandler(win.webContents);
  try { win.removeMenu(); } catch (_) {}
  try { win.setContentProtection(false); } catch (_) {}
  try { win.setAlwaysOnTop(false); } catch (_) {}
  win.loadFile(path.join(__dirname, 'index.html'));
  win.webContents.once('did-finish-load', () => {
    win.webContents.setZoomFactor(1); // chrome-only UI scale, see above
  });
  // Standard resizable frame + DOM layout: Windows Snap (drag to
  // edge, Win+Arrow, half/quarter), multi-monitor and DPI scaling
  // need no native-view relayout code.
  const sendWindowState = () => sendUi({ type: 'window-state', maximized: win.isMaximized() });
  win.on('maximize', sendWindowState);
  win.on('unmaximize', sendWindowState);
  win.on('enter-full-screen', sendWindowState);
  win.on('leave-full-screen', sendWindowState);
  win.on('close', (e) => {
    if (!quitting && config.settings.closeToTray) {
      e.preventDefault();
      win.hide();
    }
  });
  win.webContents.on('before-input-event', (e, input) => {
    if (input.type !== 'keyDown') return;
    const mod = input.control || input.meta;
    if (mod && input.key.toLowerCase() === 'f') { e.preventDefault(); sendUi({ type: 'find-open' }); }
    if (mod && input.key.toLowerCase() === 'r') { e.preventDefault(); sendUi({ type: 'reload-request' }); }
    if (input.alt && input.key === 'ArrowLeft') { const r = views.get(activeSlot); if (r && r.wc && !r.wc.isDestroyed() && r.wc.navigationHistory.canGoBack()) r.wc.navigationHistory.goBack(); }
    if (input.alt && input.key === 'ArrowRight') { const r = views.get(activeSlot); if (r && r.wc && !r.wc.isDestroyed() && r.wc.navigationHistory.canGoForward()) r.wc.navigationHistory.goForward(); }
  });
}
app.whenReady().then(() => {
  configureSessionIdentity(session.defaultSession);
  session.defaultSession.on('will-download',
    (_e, item, wc) => handleDownload(0, item, 'MuseLEHA', wc));
  loadConfig(); // restores activeSlot before the first state push
  logNav('app-start', { version: require('./package.json').version });
  migratePartitions();
  registerIpc();
  const startHidden = process.argv.includes('--hidden') || config.settings.startMinimized && process.argv.includes('--hidden');
  createWindow(startHidden);
  try {
    const icon = nativeImage.createFromPath(path.join(__dirname, 'icon.png'));
    tray = new Tray(icon.resize({ width: 16, height: 16 }));
    tray.setToolTip('MuseLEHA');
    tray.on('click', showWindow);
    buildTrayMenu();
  } catch (e) { console.error('tray', e); }
  applyLoginItem();
  win.webContents.once('did-finish-load', () => {
    const last = stateRecovery.pickActiveSlot(config.accounts, activeSlot);
    if (last) openAccount(last);
    for (const a of config.accounts) {
      if (a.created && a.settings.keepAlive && !views.has(a.slot)) ensureViewForJob(a.slot).catch(() => {});
    }
    pushState();
  });
  schedulerTimer = setInterval(schedulerTick, 20000);
  setTimeout(schedulerTick, 8000);
  app.on('second-instance', showWindow);
});
app.on('before-quit', () => { quitting = true; saveConfig(true); });
app.on('window-all-closed', () => {
  if (!config.settings.closeToTray) app.quit();
});
