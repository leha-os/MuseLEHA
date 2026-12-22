'use strict';
/**
 * MuseLEHA Desktop 1.8.3 main process.
 * Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0
 *
 * Fifteen isolated Muse accounts, shared connectors with an approval
 * queue, team coordination workflows, backup/restore, auto-download,
 * auto-approve and scheduled tasks running from the tray.
 */
const { app, BrowserWindow, session, ipcMain, dialog, shell, Tray, Menu, Notification, nativeImage, nativeTheme, webContents } = require('electron');
const { pathToFileURL } = require('url');
const fs = require('fs');
const path = require('path');
const backup = require('./backup');
const schedule = require('./schedule');
const { resolveFilename, dedupeName } = require('./filename');
const { buildPageScript } = require('./page-script');
const connectors = require('./connectors');
const workflows = require('./workflows');

const HOME_URL = 'https://muse.ai/';
const SLOT_COUNT = 15;
const COLORS = ['#0e7c86', '#2563eb', '#7c3aed', '#db2777', '#ea580c', '#16a34a', '#ca8a04', '#0891b2', '#4f46e5', '#be185d', '#15803d', '#b45309', '#0f766e', '#9333ea', '#1d4ed8'];
const AUTH_HOST = /(^|\.)(muse\.ai|meta\.com|facebook\.com|google\.com|googleapis\.com|gstatic\.com|apple\.com|microsoft\.com|microsoftonline\.com|live\.com)$/i;
const CACHE_DIRS = new Set(['Cache', 'Code Cache', 'GPUCache', 'DawnCache', 'DawnGraphiteCache', 'DawnWebGPUCache', 'blob_storage', 'CacheStorage', 'ScriptCache', 'GrShaderCache', 'ShaderCache']);

if (!app.requestSingleInstanceLock()) app.quit();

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
let pendingRestore = null; // {zipPath, tmpDir, summary}
let schedulerTimer = null;
const runningJobs = new Set();

const configPath = () => path.join(app.getPath('userData'), 'museleha-config.json');

function defaultAccount(slot) {
  return {
    slot, name: '', color: COLORS[(slot - 1) % COLORS.length], created: false,
    lastUrl: '', lastOpened: 0, tabs: [], activeTabId: '',
    settings: {
      autoDownload: { on: true, types: ['documents', 'images', 'videos', 'audio'], onlyNew: true },
      autoApprove: 'except-payment',
      autoApproveSilent: true,
      keepAlive: false,
      zoom: 100,
    },
  };
}
function defaultConfig() {
  return {
    version: 1,
    accounts: Array.from({ length: SLOT_COUNT }, (_, i) => defaultAccount(i + 1)),
    jobs: [],
    settings: { warmLimit: 3, closeToTray: true, autoStart: false, startMinimized: false, theme: 'system', language: 'vi', sidebarCollapsed: false, updateRepo: '', uiScale: 100 },
    logs: { approve: [], downloads: [], jobs: [], team: [] },
    connectors: [],
    connectorRequests: [],
    connectorGrants: [],
    connectorAudit: [],
    mainApproverSlot: 0,
    workflows: [],
    seenDownloads: {},
    runState: {},
    lastSchedulerCheck: 0,
  };
}
let config = defaultConfig();
function loadConfig() {
  try {
    const raw = JSON.parse(fs.readFileSync(configPath(), 'utf8'));
    const base = defaultConfig();
    config = { ...base, ...raw, settings: { ...base.settings, ...(raw.settings || {}) },
      logs: { ...base.logs, ...(raw.logs || {}) } };
    for (const key of ['connectors', 'connectorRequests', 'connectorGrants',
      'connectorAudit', 'workflows']) {
      config[key] = Array.isArray(raw[key]) ? raw[key] : [];
    }
    config.mainApproverSlot = Number(raw.mainApproverSlot) || 0;
    config.accounts = base.accounts.map((d, i) => {
      const rawAcc = (raw.accounts || [])[i] || {};
      const { note: _legacy, ...a } = rawAcc;
      return { ...d, ...a, slot: i + 1,
        tabs: Array.isArray(a.tabs) ? a.tabs.slice(0, 30) : [],
        activeTabId: a.activeTabId || '',
        settings: { autoDownload: { ...d.settings.autoDownload, ...((a.settings || {}).autoDownload || {}) },
          autoApprove: ((a.settings || {}).autoApprove) || d.settings.autoApprove,
          autoApproveSilent: (a.settings || {}).autoApproveSilent !== false,
          keepAlive: !!((a.settings || {}).keepAlive),
          zoom: Math.min(200, Math.max(50, Number((a.settings || {}).zoom) || 100)) } };
    });
  } catch (_) { config = defaultConfig(); }
}
let saveTimer = null;
function saveConfig(now) {
  const write = () => {
    try {
      const tmp = configPath() + '.tmp';
      fs.writeFileSync(tmp, JSON.stringify(config, null, 1));
      fs.renameSync(tmp, configPath());
    } catch (e) { console.error('saveConfig', e); }
  };
  if (now) { clearTimeout(saveTimer); write(); return; }
  clearTimeout(saveTimer);
  saveTimer = setTimeout(write, 400);
}
const account = (slot) => config.accounts[slot - 1];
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
function publicState() {
  const now = Date.now();
  return {
    accounts: config.accounts.map((a) => ({ ...a, warm: views.has(a.slot), active: a.slot === activeSlot })),
    jobs: config.jobs.map((j) => ({ ...j, nextRun: j.enabled ? (schedule.nextRun(j, new Date()) || null) : null })),
    settings: config.settings,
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
    workflows: config.workflows,
  };
}
function pushState() { sendUi({ type: 'state', state: publicState() }); }

function cleanUA() {
  return app.userAgentFallback
    .replace(/\sElectron\/[\d.]+/i, '')
    .replace(/\smuseleha-desktop\/[\d.]+/i, '')
    .replace(/\sMuseLEHA\/[\d.]+/i, '');
}
const partitionOf = (slot) => 'persist:acc' + String(slot).padStart(2, '0');
const VAULT_PARTITION = 'persist:vault';
// One-time profile migration from the pre-1.8.2 partition names so
// existing logins survive the rename (accNN / vault).
function migratePartitions() {
  try {
    const dir = path.join(app.getPath('userData'), 'Partitions');
    if (!fs.existsSync(dir)) return;
    for (let slot = 1; slot <= SLOT_COUNT; slot++) {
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
  ses.setUserAgent(cleanUA());
  ses.on('will-download', (_e, item) => handleDownload(0, item));
  return ses;
}
const configuredSessions = new Set();
function setupSession(slot) {
  const ses = session.fromPartition(partitionOf(slot));
  if (configuredSessions.has(slot)) return ses;
  configuredSessions.add(slot);
  ses.setUserAgent(cleanUA());
  ses.setPermissionRequestHandler((wc, permission, cb, details) => {
    const url = (details && details.requestingUrl) || wc.getURL();
    const okOrigin = /muse\.ai/i.test(url);
    cb(okOrigin && ['media', 'geolocation', 'notifications', 'fullscreen', 'pointerLock'].includes(permission));
  });
  ses.setPermissionCheckHandler((wc, permission, origin) =>
    /muse\.ai/i.test(origin || '') && ['media', 'geolocation', 'notifications'].includes(permission));
  ses.on('will-download', (_e, item) => handleDownload(slot, item));
  return ses;
}
function uniquePath(dir, filename) {
  const name = dedupeName(filename, (n) => fs.existsSync(path.join(dir, n)));
  return path.join(dir, name);
}
const pendingDownloadNames = new Map(); // url -> suggested filename from page
function handleDownload(slot, item) {
  const acc = slot ? account(slot) : { name: 'Ket noi' };
  const dir = path.join(app.getPath('downloads'), 'MuseLEHA', (acc.name || 'Tai khoan ' + slot).replace(/[\\/:*?"<>|]/g, '_'));
  fs.mkdirSync(dir, { recursive: true });
  const url = item.getURL();
  const suggested = pendingDownloadNames.get(url) || '';
  pendingDownloadNames.delete(url);
  let contentDisposition = '';
  try { contentDisposition = item.getContentDisposition() || ''; } catch (_) {}
  const resolved = resolveFilename({
    contentDisposition, suggested,
    electronName: item.getFilename(), url, mime: item.getMimeType(),
  });
  if (resolved.htmlErrorPage) {
    // Server returned an HTML login/error page instead of the file:
    // never save it under the file's name.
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
    if (state === 'completed') notify('MuseLEHA — đã tải file', `${acc.name || 'Tài khoản ' + slot}: ${path.basename(savePath)}`, slot);
  });
}
function injectAutomation(slot) {
  const rec = views.get(slot);
  if (!rec || !rec.wc || rec.wc.isDestroyed()) return;
  const a = account(slot);
  const script = buildPageScript({
    slot,
    autoDownload: a.settings.autoDownload,
    autoApprove: a.settings.autoApprove,
    autoApproveSilent: a.settings.autoApproveSilent !== false,
    draft: a.draft || null,
    seenUrls: (config.seenDownloads[slot] || []).slice(-500),
  });
  rec.wc.executeJavaScript(script, true).catch(() => {});
  rec.wc.executeJavaScript(draftScript(a.draft || null), true).catch(() => {});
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
  function tryRestore() {
    var d = window.__muselehaDraft;
    if (!d || !d.text) return;
    if ((d.path || '') !== location.pathname) return;
    if (window.__muselehaDraftRestoredFor === d.time) return;
    var el = findComposer();
    if (!el) return;
    if (composerText(el).trim()) { window.__muselehaDraftRestoredFor = d.time; return; }
    window.__muselehaDraftRestoredFor = d.time;
    setText(el, d.text);
  }
  if (!window.__muselehaDraftInstalled) {
    window.__muselehaDraftInstalled = true;
    var timer = null;
    document.addEventListener('input', function (e) {
      var el = findComposer();
      if (!el || (e.target !== el && !el.contains(e.target))) return;
      clearTimeout(timer);
      timer = setTimeout(function () {
        var c = findComposer();
        if (!c) return;
        try {
          window.__muselehaBridge && window.__muselehaBridge.send('draft',
            { path: location.pathname, text: composerText(c) });
        } catch (err) {}
      }, 400);
    }, true);
    // SPA navigation / late composer mount: keep checking for a draft
    // belonging to the current path (restore is once-per-draft guarded).
    setInterval(tryRestore, 1000);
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
  return 0;
}
// Attach main-process behaviour to a renderer-owned <webview> once it
// registers its webContents id. Navigation, popups, automation
// injection and crash recovery all live here; layout does not.
function attachWebContents(slot, wc) {
  setupSession(slot);
  wc.setUserAgent(cleanUA());
  if (wc.__muselehaAttached) return;
  wc.__muselehaAttached = true;
  wc.setWindowOpenHandler(({ url }) => {
    let host = '';
    try { host = new URL(url).hostname; } catch (_) {}
    if (AUTH_HOST.test(host)) wc.loadURL(url).catch(() => {});
    else if (/^(https?|mailto|tel):/i.test(url)) shell.openExternal(url);
    return { action: 'deny' };
  });
  wc.on('will-navigate', (e, url) => {
    let host = '';
    try { host = new URL(url).hostname; } catch (_) {}
    if (/^https:/i.test(url) && !AUTH_HOST.test(host)) {
      e.preventDefault();
      shell.openExternal(url);
    }
  });
  wc.on('dom-ready', () => injectAutomation(slot));
  wc.on('did-finish-load', () => injectAutomation(slot));
  wc.on('render-process-gone', (_e, details) => {
    if (details.reason !== 'clean-exit' && !wc.isDestroyed()) {
      const a2 = account(slot);
      wc.loadURL(a2.lastUrl && /muse\.ai/i.test(a2.lastUrl) ? a2.lastUrl : HOME_URL).catch(() => {});
    }
  });
  wc.on('did-navigate', (_e, url) => {
    const a = account(slot);
    if (/muse\.ai/i.test(url)) { a.lastUrl = url; saveConfig(); }
    sendUi({ type: 'nav-state', slot, url, canBack: wc.navigationHistory.canGoBack(), canForward: wc.navigationHistory.canGoForward() });
  });
  wc.on('did-start-loading', () => sendUi({ type: 'loading', slot, loading: true }));
  wc.on('did-stop-loading', () => {
    sendUi({ type: 'loading', slot, loading: false });
    injectAutomation(slot);
  });
  wc.on('page-title-updated', (_e, title) => sendUi({ type: 'title', slot, title }));
  wc.on('context-menu', (_e, params) => {
    const items = [];
    if (params.linkURL) items.push(
      { label: 'Open link in browser', click: () => shell.openExternal(params.linkURL) },
      { label: 'Copy link', click: () => require('electron').clipboard.writeText(params.linkURL) },
      { type: 'separator' });
    if (params.isEditable) items.push({ role: 'cut' }, { role: 'copy' }, { role: 'paste' }, { type: 'separator' });
    else if (params.selectionText) items.push({ role: 'copy' }, { type: 'separator' });
    items.push({ role: 'selectAll' },
      { label: 'Reload', click: () => wc.reload() });
    Menu.buildFromTemplate(items).popup({ window: win });
  });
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
  views.delete(slot);
  for (const k of [...tabWc.keys()]) if (k.startsWith(slot + ':')) tabWc.delete(k);
  sendUi({ type: 'destroy-webview', slot });
}
function enforceWarmLimit() {
  const limit = config.settings.warmLimit || 3;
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
function openAccount(slot) {
  const a = account(slot);
  if (!a || !a.created) return { ok: false, error: 'Tài khoản chưa được tạo.' };
  setupSession(slot);
  activeSlot = slot;
  a.lastOpened = Date.now();
  const rec = views.get(slot);
  if (rec) rec.lastUsed = Date.now();
  saveConfig();
  // Renderer creates/shows the <webview> for the active slot from
  // state; an existing element is only unhidden, never reloaded.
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
async function attachFilesToComposer(wc, files) {
  if (!files.length) return { ok: true };
  injectAutomation(activeSlot || 0);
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
function collectEntries() {
  const userData = app.getPath('userData');
  const entries = [];
  const meta = { app: 'MuseLEHA Desktop', version: require('./package.json').version, platform: 'win32', createdAt: new Date().toISOString() };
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
  for (let slot = 1; slot <= SLOT_COUNT; slot++) {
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
}
async function doBackup(password) {
  const stamp = new Date().toISOString().slice(0, 16).replace(/[-:T]/g, '').replace(/(\d{8})(\d{4})/, '$1-$2');
  const { canceled, filePath } = await dialog.showSaveDialog(win, {
    title: 'Sao lưu MuseLEHA',
    defaultPath: path.join(app.getPath('documents'), `MuseLEHA-backup-${stamp}.${password ? 'mleha' : 'zip'}`),
    filters: [{ name: 'MuseLEHA backup', extensions: ['mleha', 'zip'] }],
  });
  if (canceled || !filePath) return { ok: false, canceled: true };
  // Close account views + flush so profile files are consistent.
  for (const slot of [...views.keys()]) destroyView(slot);
  sendUi({ type: 'destroy-connector-webview' }); connectorOpenId = '';
  await sleep(300);
  activeSlot = 0;
  await flushAllSessions();
  await sleep(500);
  saveConfig(true);
  const tmpZip = path.join(app.getPath('temp'), 'museleha-backup-' + Date.now() + '.zip');
  try {
    const entries = collectEntries();
    const res = await backup.writeZip(entries, tmpZip);
    if (password) await backup.encryptFile(tmpZip, filePath, password);
    else fs.copyFileSync(tmpZip, filePath);
    const back = lastUsedSlot();
    if (back) openAccount(back); else pushState();
    return { ok: true, filePath, files: res.files, bytes: fs.statSync(filePath).size, encrypted: !!password };
  } finally {
    try { fs.unlinkSync(tmpZip); } catch (_) {}
  }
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
    let summary = { files: entries.length, accounts: 0, createdAt: '' };
    try {
      const cfg = JSON.parse(fs.readFileSync(path.join(extractDir, 'museleha-config.json'), 'utf8'));
      summary.accounts = (cfg.accounts || []).filter((a) => a.created).length;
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
  ipcMain.handle('open-account', (_e, slot) => openAccount(slot));
  ipcMain.handle('create-account', (_e, slot, name) => {
    const a = account(slot);
    a.created = true;
    a.name = (name || '').trim() || 'Muse ' + slot;
    saveConfig(true);
    const r = openAccount(slot);
    buildTrayMenu();
    return r;
  });
  ipcMain.handle('update-account', (_e, slot, patch) => {
    const a = account(slot);
    if (patch.name !== undefined) a.name = String(patch.name).trim() || a.name;
    if (patch.color) a.color = patch.color;
    if (patch.settings) {
      if (patch.settings.autoDownload) a.settings.autoDownload = { ...a.settings.autoDownload, ...patch.settings.autoDownload };
      if (patch.settings.autoApprove) a.settings.autoApprove = patch.settings.autoApprove;
      if (patch.settings.autoApproveSilent !== undefined) a.settings.autoApproveSilent = !!patch.settings.autoApproveSilent;
      if (patch.settings.keepAlive !== undefined) a.settings.keepAlive = !!patch.settings.keepAlive;
      if (patch.settings.zoom !== undefined) {
        a.settings.zoom = Math.min(200, Math.max(50, Math.round(Number(patch.settings.zoom) || 100)));
      }
    }
    if (a.created && a.settings.keepAlive && !views.has(slot)) ensureViewForJob(slot).catch(() => {});
    enforceWarmLimit();
    saveConfig(true);
    injectAutomation(slot);
    pushState();
    buildTrayMenu();
    return { ok: true };
  });
  const deleteAccount = async (_e, slot) => {
    destroyView(slot);
    await sleep(350); // renderer removes the <webview> element first
    if (activeSlot === slot) activeSlot = 0;
    const ses = session.fromPartition(partitionOf(slot));
    await ses.clearStorageData();
    await ses.clearCache();
    const a = account(slot);
    const keepName = a.name;
    Object.assign(a, defaultAccount(slot));
    a.name = keepName;
    for (const j of config.jobs.filter((x) => x.slot === slot)) {
      fs.rmSync(jobDir(j.id), { recursive: true, force: true });
    }
    config.jobs = config.jobs.filter((j) => j.slot !== slot);
    config.connectorRequests = config.connectorRequests.filter((r) => r.slot !== slot);
    config.connectorGrants = config.connectorGrants.filter((g) => g.slot !== slot);
    if (config.mainApproverSlot === slot) config.mainApproverSlot = 0;
    delete config.seenDownloads[slot];
    saveConfig(true);
    const next = activeSlot ? 0 : lastUsedSlot();
    if (next) openAccount(next);
    pushState();
    buildTrayMenu();
    return { ok: true };
  };
  ipcMain.handle('delete-account', deleteAccount);
  ipcMain.handle('delete-account-data', deleteAccount);
  ipcMain.handle('close-account', (_e, slot) => {
    destroyView(slot);
    if (activeSlot === slot) activeSlot = 0;
    pushState();
    return { ok: true };
  });
  ipcMain.handle('nav', (_e, action) => {
    const rec = views.get(activeSlot);
    if (!rec || !rec.wc || rec.wc.isDestroyed()) return { ok: false };
    const wc = rec.wc;
    if (action === 'back' && wc.navigationHistory.canGoBack()) wc.navigationHistory.goBack();
    else if (action === 'forward' && wc.navigationHistory.canGoForward()) wc.navigationHistory.goForward();
    else if (action === 'reload') wc.reload();
    else if (action === 'home') wc.loadURL(HOME_URL).catch(() => {});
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
    if (msg.kind === 'connector') {
      setupVaultSession();
      wc.setUserAgent(cleanUA());
      if (!wc.__muselehaAttached) {
        wc.__muselehaAttached = true;
        wc.setWindowOpenHandler(({ url }) => {
          if (/^https?:/i.test(url)) wc.loadURL(url).catch(() => {});
          else if (/^(mailto|tel):/i.test(url)) shell.openExternal(url);
          return { action: 'deny' };
        });
        wc.on('context-menu', (_ev, params) => {
          const items = [];
          if (params.linkURL) items.push(
            { label: 'Open link in browser', click: () => shell.openExternal(params.linkURL) },
            { label: 'Copy link', click: () => require('electron').clipboard.writeText(params.linkURL) },
            { type: 'separator' });
          if (params.isEditable) items.push({ role: 'cut' }, { role: 'copy' }, { role: 'paste' });
          else if (params.selectionText) items.push({ role: 'copy' });
          items.push({ role: 'selectAll' }, { label: 'Reload', click: () => wc.reload() });
          Menu.buildFromTemplate(items).popup({ window: win });
        });
      }
      return;
    }
    const slot = Number(msg.slot);
    if (!account(slot)) return;
    if (msg.tabId) tabWc.set(slot + ':' + msg.tabId, wc);
    if (msg.active !== false) views.set(slot, { wc, lastUsed: Date.now() });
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
      injectAutomation(slot);
      sendUi({ type: 'nav-state', slot, url: wc.getURL(),
        canBack: wc.navigationHistory.canGoBack(),
        canForward: wc.navigationHistory.canGoForward() });
    }
  });
  ipcMain.handle('save-tabs', (_e, slot, tabs, activeTabId) => {
    const a = account(Number(slot));
    if (!a) return { ok: false };
    a.tabs = (Array.isArray(tabs) ? tabs : []).slice(0, 30).map((t) => ({
      id: String(t.id || ''), url: String(t.url || '').slice(0, 2000),
      title: String(t.title || '').slice(0, 200),
    })).filter((t) => t.id);
    a.activeTabId = String(activeTabId || '');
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
    nativeTheme.themeSource = ['light', 'dark'].includes(config.settings.theme)
      ? config.settings.theme : 'system';
    config.settings.uiScale = [80, 90, 100, 110, 125, 150]
      .includes(Number(config.settings.uiScale)) ? Number(config.settings.uiScale) : 100;
    // UI scale is applied to the app chrome only (renderer CSS zoom
    // on sidebar/tabstrip/toolbar/panel). Zooming the host page would
    // shrink the layout viewport and leave the guest page not filling
    // the window frame, so the host zoom factor stays at 1.
    if (win && !win.isDestroyed()) win.webContents.setZoomFactor(1);
    saveConfig(true);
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
      : 'Ha tự duyệt';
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
    if (i >= 0) config.workflows[i] = made.workflow;
    else config.workflows.push(made.workflow);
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
    const jobs = workflows.buildOrderJobs(wf, new Date());
    config.jobs.push(...jobs);
    wf.lastRunAt = Date.now();
    saveConfig(true);
    addLog('team', { workflowId: wf.id, workflow: wf.name, jobs: jobs.length,
      gate: wf.haGate, detail: 'Đã tạo ' + jobs.length + ' lệnh theo thứ tự Làm/Kiểm chéo/Chốt' +
        (wf.haGate ? '; bước Chốt chờ Ha duyệt mới bật.' : '.') });
    notify('MuseLEHA — Đội Muse đã nhận việc',
      wf.name + ': ' + jobs.length + ' lệnh đã xếp lịch theo thứ tự.', wf.roles.lam);
    pushState();
    return { ok: true, jobs: jobs.length, gate: wf.haGate };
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
      detail: 'Ha đã duyệt bước Chốt final, lệnh sẽ gửi sau khoảng 1 phút.' });
    pushState();
    return { ok: true };
  });

  ipcMain.on('page-event', (e, ev) => {
    if (!ev) return;
    ev.slot = slotByWcId(e.sender.id) || ev.slot;
    if (!ev.slot || !account(ev.slot)) return;
    const a = account(ev.slot);
    if (ev.type === 'seen-url') markSeen(ev.slot, ev.data.url);
    else if (ev.type === 'draft') {
      a.draft = ev.data.text ? { path: ev.data.path || '', text: String(ev.data.text).slice(0, 20000), time: Date.now() } : null;
      saveConfig();
    }
    else if (ev.type === 'auto-download') {
      markSeen(ev.slot, ev.data.url);
      const rec = views.get(ev.slot);
      if (rec) {
        if (ev.data.filename) pendingDownloadNames.set(ev.data.url, ev.data.filename);
        rec.wc.downloadURL(ev.data.url);
      }
    } else if (ev.type === 'auto-approve') {
      addLog('approve', { slot: ev.slot, account: a.name, label: ev.data.label,
        snippet: ev.data.snippet, action: ev.data.action });
      if (ev.data.action === 'skipped-payment') {
        notify('MuseLEHA — cần bạn duyệt (liên quan thanh toán)',
          `${a.name || 'Tài khoản ' + ev.slot}: ${ev.data.snippet.slice(0, 100)}`, ev.slot);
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
    width: 1280, height: 820, useContentSize: true, minWidth: 480, minHeight: 400, resizable: true, maximizable: true, minimizable: true, fullscreenable: true,
    title: 'MuseLEHA — by Le Ha',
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
  win.loadFile(path.join(__dirname, 'index.html'));
  win.webContents.once('did-finish-load', () => {
    win.webContents.setZoomFactor(1); // chrome-only UI scale, see above
  });
  // Standard resizable frame + DOM layout: Windows Snap (drag to
  // edge, Win+Arrow, half/quarter), multi-monitor and DPI scaling
  // need no native-view relayout code.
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
    if (mod && input.key.toLowerCase() === 'r') { e.preventDefault(); const r = views.get(activeSlot); if (r && r.wc && !r.wc.isDestroyed()) r.wc.reload(); }
    if (input.alt && input.key === 'ArrowLeft') { const r = views.get(activeSlot); if (r && r.wc && !r.wc.isDestroyed() && r.wc.navigationHistory.canGoBack()) r.wc.navigationHistory.goBack(); }
    if (input.alt && input.key === 'ArrowRight') { const r = views.get(activeSlot); if (r && r.wc && !r.wc.isDestroyed() && r.wc.navigationHistory.canGoForward()) r.wc.navigationHistory.goForward(); }
  });
}
app.whenReady().then(() => {
  migratePartitions();
  loadConfig();
  registerIpc();
  const startHidden = process.argv.includes('--hidden') || config.settings.startMinimized && process.argv.includes('--hidden');
  createWindow(startHidden);
  try {
    const icon = nativeImage.createFromPath(path.join(__dirname, 'icon.png'));
    tray = new Tray(icon.resize({ width: 16, height: 16 }));
    tray.setToolTip('MuseLEHA — by Le Ha');
    tray.on('click', showWindow);
    buildTrayMenu();
  } catch (e) { console.error('tray', e); }
  applyLoginItem();
  win.webContents.once('did-finish-load', () => {
    const last = lastUsedSlot();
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
