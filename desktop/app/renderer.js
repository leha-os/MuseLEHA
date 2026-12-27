'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
let state = null;
const $ = (s) => document.querySelector(s);
const esc = (s) => String(s == null ? '' : s).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const fmtTime = (t) => t ? new Date(t).toLocaleString('vi-VN') : '';
const activeAcc = () => state && state.accounts.find((a) => a.slot === state.activeSlot);
const accBySlot = (slot) => state && state.accounts.find((a) => a.slot === Number(slot));
const COLORS = ['#0e7c86','#2563eb','#7c3aed','#db2777','#ea580c','#16a34a','#ca8a04','#0891b2','#4f46e5','#be185d','#15803d','#b45309','#0f766e','#9333ea','#1d4ed8'];

/* Lucide-style stroke icons, drawn inline so buttons are icon + label. */
const ICONS = {
  home: '<path d="M4 11l8-7 8 7M6 9.5V20h12V9.5"/>',
  book: '<path d="M5 4h13a1 1 0 0 1 1 1v15H6a2 2 0 0 1-2-2V4z"/><path d="M4 18a2 2 0 0 1 2-2h13"/>',
  clock: '<circle cx="12" cy="12" r="8.5"/><path d="M12 7.5V12l3 2"/>',
  download: '<path d="M12 4v11M7 11l5 5 5-5M5 20h14"/>',
  list: '<path d="M8 6h13M8 12h13M8 18h13M3.5 6h.01M3.5 12h.01M3.5 18h.01"/>',
  settings: '<circle cx="12" cy="12" r="3.2"/><path d="M12 3v3M12 18v3M3 12h3M18 12h3M5.6 5.6l2.1 2.1M16.3 16.3l2.1 2.1M18.4 5.6l-2.1 2.1M7.7 16.3l-2.1 2.1"/>',
  grid: '<rect x="3" y="3" width="8" height="8" rx="2"/><rect x="13" y="3" width="8" height="8" rx="2"/><rect x="3" y="13" width="8" height="8" rx="2"/><rect x="13" y="13" width="8" height="8" rx="2"/>',
  plug: '<path d="M9 2v6M15 2v6M6 8h12v3a6 6 0 0 1-12 0zM12 17v5"/>',
  users: '<circle cx="9" cy="8" r="3.5"/><path d="M2.5 20c.8-3.2 3.4-5 6.5-5s5.7 1.8 6.5 5M16 5.2a3.5 3.5 0 0 1 0 5.9M17.8 15.3c2 .6 3.3 2.2 3.8 4.7"/>',
  shield: '<path d="M12 3l7 3v5c0 4.8-3 8.4-7 10-4-1.6-7-5.2-7-10V6z"/><path d="M9 12l2 2 4-4.5"/>',
  trash: '<path d="M4 7h16M9 7V4h6v3M6.5 7l1 13h9l1-13M10 11v6M14 11v6"/>',
  edit: '<path d="M16.5 4.5l3 3L8 19l-4 1 1-4z"/>',
  x: '<path d="M6 6l12 12M18 6L6 18"/>',
  check: '<path d="M4.5 12.5l5 5L19.5 7"/>',
  play: '<path d="M7 4.5l13 7.5-13 7.5z"/>',
  plus: '<path d="M12 5v14M5 12h14"/>',
  refresh: '<path d="M20 12a8 8 0 1 1-2.3-5.6M20 3v5h-5"/>',
  search: '<circle cx="11" cy="11" r="7"/><path d="M20.5 20.5L16 16"/>',
  external: '<path d="M14 4h6v6M20 4L11 13M9 5H6a2 2 0 0 0-2 2v11a2 2 0 0 0 2 2h11a2 2 0 0 0 2-2v-3"/>',
  archive: '<rect x="3" y="4" width="18" height="5" rx="1"/><path d="M5 9v10a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1V9M10 13h4"/>',
  restore: '<path d="M4 12a8 8 0 1 1 2.3 5.6M4 21v-5h5"/>',
  info: '<circle cx="12" cy="12" r="9"/><path d="M12 11v6M12 7.5h.01"/>',
  key: '<circle cx="8" cy="15" r="4.5"/><path d="M11.2 11.8L20 3M16.5 6.5l3 3M14 9l2.5 2.5"/>',
  send: '<path d="M21 3L10.5 13.5M21 3l-6.8 18-3.7-7.5L3 9.8z"/>',
  copy: '<rect x="9" y="9" width="11" height="11" rx="2"/><path d="M5 15V6a2 2 0 0 1 2-2h9"/>',
  folder: '<path d="M3 7a2 2 0 0 1 2-2h4l2 2.5h8A2 2 0 0 1 21 9.5v8A2 2 0 0 1 19 19.5H5A2 2 0 0 1 3 17.5z"/>',
  power: '<path d="M12 3v8M6.3 6.5a8 8 0 1 0 11.4 0"/>',
  lock: '<rect x="5" y="11" width="14" height="9" rx="2"/><path d="M8 11V8a4 4 0 0 1 8 0v3"/>',
  pin: '<path d="M9 4h6l-1 6 3 3H7l3-3-1-6zM12 13v7"/>',
  eyeoff: '<path d="M3 3l18 18M10.6 5.2A9.8 9.8 0 0 1 12 5c5 0 8.5 4.5 9.5 7a13.6 13.6 0 0 1-3 3.7M6.6 6.9A13.4 13.4 0 0 0 2.5 12c1 2.5 4.5 7 9.5 7 1.5 0 2.9-.4 4.1-1"/><path d="M9.9 9.9a3 3 0 0 0 4.2 4.2"/>',
  flame: '<path d="M12 3c1 3-2 4.5-2 7a2 2 0 0 0 4 0c0-1-.5-1.8-.5-3 2 1.2 3.5 3.4 3.5 6a5 5 0 0 1-10 0c0-4 4-6 5-10z"/>',
  video: '<rect x="3" y="6" width="13" height="12" rx="2"/><path d="M16 10l5-3v10l-5-3"/>',
  image: '<rect x="3" y="5" width="18" height="14" rx="2"/><circle cx="9" cy="10" r="1.6"/><path d="M3 16l5-4 4 3 3-2 6 4"/>',
  layers: '<path d="M12 3l9 5-9 5-9-5 9-5z"/><path d="M3 13l9 5 9-5"/>',
};
const icon = (name) =>
  `<svg class="ic" viewBox="0 0 24 24" aria-hidden="true">${ICONS[name] || ''}</svg>`;
/* Unified MuseLEHA logo mark: one eight-point spark, teal-to-blue,
   identical in the header, empty state, avatars, About and app icon. */
const LOGO_MARK = '<img class="logo-mark" src="logo.png" alt="">';
const ASTERISK = LOGO_MARK;
/* 1.9.7 two-token presentation. Interface contract from core:
   tokenWeeklyPercent (-1 unknown), tokenAdditionalPercent
   (-1 unknown/absent), tokenAdditionalUnlimited (bool),
   tokenUpdatedAt (ms); legacy tokenPercent remains the weekly
   value and tokenAt its timestamp. A percent is only ever shown
   when a real value >= 0 was read -- never a faked 0%. */
function tokenPctValue(v) {
  if (v == null || v === '') return -1;
  const n = Number(v);
  if (!Number.isFinite(n) || n < 0) return -1;
  return Math.min(100, Math.round(n));
}
function weeklyTokenPercent(a) {
  return tokenPctValue(a.tokenWeeklyPercent != null
    ? a.tokenWeeklyPercent : a.tokenPercent);
}
function additionalTokenPercent(a) {
  return tokenPctValue(a.tokenAdditionalPercent);
}
function tokenNeverRead(a) {
  return !(a.tokenUpdatedAt || a.tokenAt);
}
function weeklyTokenTitle(a) {
  const pct = weeklyTokenPercent(a);
  return pct >= 0 ? 'Hạn mức tuần còn ' + pct + '%'
    : 'Hạn mức tuần: chưa đọc được';
}
function hasAdditionalToken(a) {
  return additionalTokenPercent(a) >= 0
    || a.tokenAdditionalUnlimited === true;
}
function additionalTokenTitle(a) {
  const pct = additionalTokenPercent(a);
  if (pct >= 0) {
    return 'Token bổ sung còn ' + pct + '%' +
      (a.tokenAdditionalUnlimited ? ' · không hết hạn' : '');
  }
  return a.tokenAdditionalUnlimited
    ? 'Token bổ sung ∞ · không hết hạn' : '';
}
function tokenTitle(a) {
  // Badge rule 1.9.11: supplementary only when it exists, FIRST;
  // otherwise weekly alone. Never a "--" placeholder.
  const parts = [];
  if (hasAdditionalToken(a)) parts.push(additionalTokenTitle(a));
  if (weeklyTokenPercent(a) >= 0 || !parts.length) {
    parts.push(weeklyTokenTitle(a));
  }
  const at = a.tokenUpdatedAt || a.tokenAt;
  if (at) parts.push('cập nhật ' + fmtTime(at));
  else if (weeklyTokenPercent(a) < 0) {
    const diag = tokenDiagText(a.slot);
    if (diag) parts.push(diag);
  }
  return parts.join(' · ');
}
function sleepModeOf(a) {
  return window.AccountState ? AccountState.sleepModeOf(a)
    : (a.off ? 2 : 0);
}
function sleepLabelOf(a) {
  return ['Đang thức', 'Ngủ đông hiện xám', 'Ngủ đông ẩn'][sleepModeOf(a)];
}
/* Rail badges: two only when BOTH meters known (additional
   FIRST); no additional -> single weekly; additional-only ->
   single additional. Gray while hibernate-visible. */
function tokenBadgesHtml(a) {
  const gray = sleepModeOf(a) === 1 ? ' gray' : '';
  const badges = window.AccountState
    ? AccountState.badges(a) : [];
  if (!badges.length) return '<span class="acc-badges"></span>';
  const html = badges.map((b) => b.kind === 'additional'
    ? `<span class="token-pill additional${gray}"` +
      ` title="${esc(additionalTokenTitle(a))}"` +
      ` aria-label="${esc(additionalTokenTitle(a))}">${b.label}</span>`
    : `<span class="token-pill weekly ${TokenUsage.level(b.percent)}${gray}"` +
      ` title="${esc(weeklyTokenTitle(a))}"` +
      ` aria-label="${esc(weeklyTokenTitle(a))}">${b.label}</span>`
  ).join('');
  const dual = badges.length > 1 ? ' dual' : '';
  return `<span class="acc-badges${dual}">${html}</span>`;
}
function avatarHtml(a, id) {
  return `<span class="avatar" ${id ? `id="${id}"` : ''} ` +
    `style="--ring-color:${esc(a.color)}" ` +
    `title="${esc(tokenTitle(a))}">${LOGO_MARK}` +
    `${a.warm ? '<span class="dot"></span>' : ''}` +
    `${a.unreadChats > 0 ? `<span class="unread-badge" ` +
      `aria-label="${a.unreadChats} cuộc trò chuyện chưa đọc">` +
      `${TokenUsage.unreadLabel(a.unreadChats)}</span>` : ''}</span>`;
}
/* External http/https links from the renderer UI always open
   outside the app view: the existing main-process external-open
   mechanism when present, otherwise window.open (which the main
   process routes externally). Never navigate the app view. */
function openExternalUrl(url) {
  if (!/^https?:\/\//i.test(String(url || ''))) return;
  if (window.api && window.api.openExternal) {
    window.api.openExternal(url);
  } else {
    window.open(url, '_blank', 'noopener');
  }
}
/* Remaining-token badges beside the name. muse.ai shows usage only in
   Settings -> General -> Usage ("Free plan - X% used"), so the
   percent is read in the background by TokenUsage.FETCH_SCRIPT
   (the Usage dialog's own subscription action, run inside the
   signed-in page: no navigation, no reload, no Settings open),
   with the DOM scan as fallback. 1.9.5 restores AUTOMATIC reads
   (1.9.4 made it manual-only and the badge stayed "--"): a
   throttled, debounced scan runs when an account opens, is
   switched to, or its page finishes loading. There is no polling
   interval and no page reload; failures back off per account.
   Last known value is cached per account (persisted via
   updateAccount) and shown with its update time; unknown "--".
   Manual fallback stays: right-click account -> Làm mới % token
   / Mở Usage. */
const TOKEN_FRESH_MS = 4 * 60 * 1000;   // cached % younger than this: skip
const TOKEN_FAIL_GAP_MS = 45 * 1000;    // min gap after a failed auto read
const tokenAttempts = new Map();        // slot -> {at, ok, fails}
const tokenTimers = new Map();          // slot -> debounce timer
const tokenDiags = new Map();           // slot -> last fetch diagnostics
const TOKEN_RETRY_MS = [20000, 60000, 180000]; // bounded, then stop
function tokenDiagText(slot) {
  const d = tokenDiags.get(Number(slot));
  if (!d) return '';
  if (d.ok) return 'nguồn: ' + (d.source || 'nền') +
    (d.scanned ? ' · quét ' + d.scanned + ' chunk' : '');
  let t = d.reason || 'chưa đọc được';
  if (d.scanned) t += ' · quét ' + d.scanned + ' chunk';
  if (d.statuses && d.statuses.length) {
    t += ' · HTTP ' + d.statuses.slice(-4).join(',');
  }
  return t;
}
let tokenScanChain = Promise.resolve(); // scans run one at a time, queued
function scanTokenUsage(onlySlot, force) {
  const run = () => scanTokenUsageNow(onlySlot, force);
  const result = tokenScanChain.then(run, run);
  tokenScanChain = result.then(() => {}, () => {});
  return result;
}
async function scanTokenUsageNow(onlySlot, force) {
  const found = {};
  if (!state) return found;
  for (const a of state.accounts || []) {
    if (!a.created || a.off || (onlySlot && a.slot !== onlySlot)) continue; // Off: no token read
    if (!force && a.tokenPercent >= 0 && a.tokenAt &&
        Date.now() - a.tokenAt < TOKEN_FRESH_MS) continue;
    const ts = tabsOf(a.slot);
    // Active tab first, then the rest (a background tab may be the
    // one with Settings open); up to 3 tabs, stop at first hit.
    const ordered = [...ts.tabs].sort((x, y) =>
      (y.id === ts.activeId) - (x.id === ts.activeId));
    let attempted = false;
    for (const tab of ordered.slice(0, 3)) {
      const wv = webviews.get(a.slot + ':' + tab.id);
      if (!wv || !wv.executeJavaScript) continue;
      try { if (wv.isLoading && wv.isLoading()) continue; } catch (_) {}
      try {
        const url = wv.getURL ? wv.getURL() : '';
        if (url && !/^https:\/\/(?:[^/]+\.)?muse\.ai(?:\/|$)/i.test(url)) continue;
        // New account on login page: no auto token read
        // competing with first load (manual still allowed).
        if (!force && /\/(login|signin|sign-in|auth)(\/|\?|$)/i.test(url)) continue;
      } catch (_) {}
      attempted = true;
      try {
        // Auto = LIGHT only (payload + one cached-action POST).
        // Deep chunk scan is manual "Làm mới % token" (force) only.
        let meters = null;
        if (force) {
          const pct = await wv.executeJavaScript(TokenUsage.FETCH_SCRIPT);
          try {
            meters = await wv.executeJavaScript(TokenUsage.METERS_SCRIPT);
          } catch (_) {}
          meters = TokenUsage.normalizeMeters(
            meters && TokenUsage.metersKnown(meters) ? meters : pct);
          if (!TokenUsage.metersKnown(meters)) {
            const pct2 = await wv.executeJavaScript(TokenUsage.SCRIPT);
            meters = TokenUsage.normalizeMeters(pct2);
            if (TokenUsage.metersKnown(meters)) {
              tokenDiags.set(a.slot,
                { ok: true, source: 'Usage trên trang' });
            }
          }
        } else {
          meters = TokenUsage.normalizeMeters(
            await wv.executeJavaScript(TokenUsage.LIGHT_SCRIPT));
        }
        try {
          const unreadJson = await wv.executeJavaScript(TokenUsage.UNREAD_SCRIPT);
          const unread = unreadJson ? JSON.parse(unreadJson).count : -1;
          if (unread >= 0 && unread !== a.unreadChats) {
            a.unreadChats = unread;
            window.api.updateAccount(a.slot, { unreadChats: unread });
            renderStrip();
          }
        } catch (_) {}
        try {
          const diagJson = await wv.executeJavaScript(TokenUsage.DIAG_SCRIPT);
          if (diagJson) tokenDiags.set(a.slot, JSON.parse(diagJson));
        } catch (_) {}
        if (TokenUsage.metersKnown(meters)) {
          const now = Date.now();
          // Unknown meter never erases a known stored value.
          if (meters.weekly >= 0) {
            a.tokenPercent = meters.weekly;
            a.tokenWeeklyPercent = meters.weekly;
            found[a.slot] = meters.weekly;
          }
          if (meters.additional >= 0) {
            a.tokenAdditionalPercent = meters.additional;
            if (found[a.slot] == null) found[a.slot] = meters.additional;
          }
          if (meters.additionalUnlimited) {
            a.tokenAdditionalUnlimited = true;
          }
          if (meters.additionalLeft) {
            a.tokenAdditionalLeft = meters.additionalLeft;
          }
          a.tokenAt = now;
          a.tokenUpdatedAt = now;
          window.api.updateAccount(a.slot, {
            tokenPercent: a.tokenPercent,
            tokenWeeklyPercent: a.tokenWeeklyPercent,
            tokenAdditionalPercent: a.tokenAdditionalPercent,
            tokenAdditionalUnlimited: a.tokenAdditionalUnlimited,
            tokenAdditionalLeft: a.tokenAdditionalLeft,
            tokenAt: now, tokenUpdatedAt: now });
          renderStrip();
          break;
        }
      } catch (_) {}
    }
    if (attempted) {
      const prev = tokenAttempts.get(a.slot);
      const ok = found[a.slot] != null;
      const fails = ok ? 0 : ((prev && prev.fails) || 0) + 1;
      tokenAttempts.set(a.slot, { at: Date.now(), ok, fails });
      // 1.9.7 auto failure: cooldown only, no 20/60/180s retry
      // chain and no deep scan. Next open/switch tries light again.
      void fails;
    }
  }
  return found;
}
/* Automatic background read for one account, debounced and
   throttled. Called on account open/switch and page load-finish
   only -- never on a timer loop, never reloading the page. */
function scheduleTokenRefresh(slot, delayMs) {
  slot = Number(slot);
  if (!slot || !state) return;
  const a = accBySlot(slot);
  if (!a || !a.created || a.off) return;
  if (a.tokenPercent >= 0 && a.tokenAt &&
      Date.now() - a.tokenAt < TOKEN_FRESH_MS) return;
  const last = tokenAttempts.get(slot);
  if (last && !last.ok && Date.now() - last.at < TOKEN_FAIL_GAP_MS) return;
  if (last && !last.ok && last.fails > TOKEN_RETRY_MS.length) {
    tokenAttempts.set(slot, { at: 0, ok: false, fails: 0 });
  }
  clearTimeout(tokenTimers.get(slot));
  tokenTimers.set(slot, setTimeout(() => {
    tokenTimers.delete(slot);
    scanTokenUsage(slot, false);
  }, delayMs == null ? 0 : delayMs));
}
/* Manual refresh / open-Usage fallback for one account. */
async function refreshTokenUsage(slot, openUsage) {
  const a = accBySlot(slot);
  if (!a) return;
  tokenAttempts.delete(Number(slot));
  if (!a.active) {
    window.api.openAccount(slot);
    await new Promise((r) => setTimeout(r, 1600));
  }
  let found = await scanTokenUsage(slot, true);
  if (found[slot] == null && openUsage) {
    const ts = tabsOf(slot);
    const wv = webviews.get(slot + ':' + ts.activeId);
    if (wv && wv.executeJavaScript) {
      try { await wv.executeJavaScript(TokenUsage.OPEN_USAGE_SCRIPT); } catch (_) {}
      await new Promise((r) => setTimeout(r, 600));
      found = await scanTokenUsage(slot, true);
    }
  }
  if (found[slot] != null) {
    toast('Token còn lại của ' + a.name + ': ' + found[slot] + '%');
  } else if (openUsage) {
    toast('Chưa đọc được % token' +
      (tokenDiagText(slot) ? ' (' + tokenDiagText(slot) + ')' : '') +
      '. Đã mở Cài đặt — vào Chung → Usage, ' +
      'rồi chuột phải tài khoản → Làm mới % token.', true);
  } else {
    toast('Chưa đọc được % token của ' + a.name +
      (tokenDiagText(slot) ? ': ' + tokenDiagText(slot) : '') +
      '. Thử chuột phải → Mở Usage (Cài đặt → Chung → Usage).', true);
  }
}


/* ---- 1.8.8: instant tooltip ----
 * Native title tooltips wait ~1s, which makes the collapsed
 * account column and icon rail feel broken. Elements with
 * data-tip get a custom tooltip on hover/focus with zero delay.
 * It is position:fixed + pointer-events:none, so it can never
 * shift layout. Shown for the icon rail always and for the
 * account column / sidebar foot only while collapsed. */
(function instantTooltip() {
  const tip = document.createElement('div');
  tip.id = 'instant-tip';
  tip.className = 'hidden';
  tip.setAttribute('role', 'tooltip');
  document.body.appendChild(tip);
  let current = null;
  const hide = () => { tip.classList.add('hidden'); current = null; };
  const collapsed = () => document.body.classList.contains('collapsed') ||
    document.body.classList.contains('auto-collapsed');
  function show(el) {
    const text = el.dataset.tip;
    if (!text) return hide();
    if (!el.closest('#app-rail') && !collapsed() &&
        !el.classList.contains('tip-always')) return hide();
    current = el;
    tip.textContent = text;
    tip.classList.remove('hidden');
    const r = el.getBoundingClientRect();
    const w = tip.offsetWidth, h = tip.offsetHeight;
    tip.style.left = Math.min(r.right + 10, innerWidth - w - 8) + 'px';
    tip.style.top = Math.max(8, Math.min(
      r.top + r.height / 2 - h / 2, innerHeight - h - 8)) + 'px';
  }
  document.addEventListener('mouseover', (e) => {
    const el = e.target.closest && e.target.closest('[data-tip]');
    if (el && el !== current) show(el);
    else if (!el && current && !current.contains(e.target)) hide();
  }, true);
  document.addEventListener('mouseout', (e) => {
    if (current && !current.contains(e.relatedTarget)) hide();
  }, true);
  document.addEventListener('focusin', (e) => {
    const el = e.target.closest && e.target.closest('[data-tip]');
    if (el) show(el);
  });
  document.addEventListener('focusout', hide);
  document.addEventListener('mousedown', hide, true);
  addEventListener('resize', hide);
  window.__hideTip = hide;
})();

const lastToast={msg:'',at:0};
function toast(msg, isError, opts) {
  if(/chưa tiêm được script|Ứng dụng chưa mở/.test(String(msg))) return;
  const o = opts || {};
  const now=Date.now();
  if(!o.force && msg===lastToast.msg && now-lastToast.at<30000) return;
  lastToast.msg=msg; lastToast.at=now;
  const el = document.createElement('div');
  el.className = 'toast' + (isError ? ' error' : '') + (o.chip ? ' chip' : '');
  el.textContent = msg;
  $('#toasts').appendChild(el);
  setTimeout(() => el.remove(), o.ms || (isError ? 8000 : 4500));
}
/* ---- 1.8.9: webview load/restore recovery ----
 * Blank main page with accounts in the left bars came from
 * activeSlot=0 / a stale active tab / a failed first load leaving
 * #empty visible and no webview with .active. Rules now: empty
 * state only when no created account/app exists; a created
 * account is always selected; failed loads retry with backoff;
 * crashes recreate the view; a visible error card offers reload. */
const loadRetries = new Map(); // webview key -> attempts
function webviewErrorCard() {
  let el = $('#webview-error');
  if (!el) {
    el = document.createElement('div');
    el.id = 'webview-error';
    el.className = 'hidden';
    el.innerHTML = '<b>Trang chưa tải được</b>' +
      '<span id="webview-error-detail"></span>' +
      '<div class="webview-error-btns">' +
      '<button class="btn primary" id="webview-error-reload">Tải lại trang</button>' +
      '<button class="btn" id="webview-error-home">Về trang chủ</button></div>';
    $('#content').appendChild(el);
    el.querySelector('#webview-error-reload').onclick = () => {
      hideWebviewError(); reloadActivePage(true);
    };
    el.querySelector('#webview-error-home').onclick = () => {
      hideWebviewError();
      const wv = currentWebview();
      if (wv) { try { wv.src = activeApp && currentApp()
        ? currentApp().app.url : 'https://muse.ai/'; } catch (_) {} }
    };
  }
  return el;
}
function showWebviewError(detail) {
  const el = webviewErrorCard();
  el.querySelector('#webview-error-detail').textContent =
    detail || 'Kiểm tra mạng rồi tải lại. Tài khoản và tab vẫn được giữ nguyên.';
  el.classList.remove('hidden');
}
function hideWebviewError() {
  const el = $('#webview-error');
  if (el) el.classList.add('hidden');
}
function currentWebview() {
  if (activeApp) return activeAppWebview();
  if (!state || !state.activeSlot) return null;
  const ts = tabsOf(state.activeSlot);
  return webviews.get(state.activeSlot + ':' + ts.activeId) || null;
}
function reloadActivePage(force) {
  try { window.api.nav('reload-log'); } catch (_) {}
  hideWebviewError();
  // Snapshot account/tab: reload must preserve all three. If any
  // state push during reload lost the active account, restore it
  // instead of showing tabs-gone + Add-account (video regression).
  const snapSlot = state && state.activeSlot;
  const snapApp = activeApp ? { ...activeApp } : null;
  const restoreChrome = () => {
    if (state && snapSlot && !state.activeSlot && !snapApp) {
      state.activeSlot = snapSlot;
      window.api.openAccount(snapSlot);
    }
    if (snapApp && !activeApp) activeApp = snapApp;
    syncWebviews();
    renderTabs();
  };
  let wv = currentWebview();
  if (!wv && state && state.activeSlot && !activeApp) {
    wv = ensureWebview(state.activeSlot);
    syncWebviews();
  }
  if (wv) {
    loadRetries.delete(wv.dataset.key || '');
    try {
      const url = wv.getURL && wv.getURL();
      if (force && (!url || url === 'about:blank')) {
        wv.src = activeApp && currentApp()
          ? currentApp().app.url : 'https://muse.ai/';
      } else wv.reload();
      restoreChrome();
      setTimeout(restoreChrome, 350);
      return true;
    } catch (_) { /* fall through to main-process nav */ }
  }
  window.api.nav('reload');
  restoreChrome();
  setTimeout(restoreChrome, 350);
  return false;
}
function watchWebviewLoad(wv, key, fallbackUrl, isActive) {
  wv.dataset.key = key;
  // 1.8.17: NEVER auto-reload. Failures/crashes only surface a
  // manual reload card on the active view; main-process crash
  // recovery is single-shot with a circuit breaker. The old
  // retry x3 + crash reload + watchdog stacked with main-process
  // recovery into a visible reload loop.
  wv.addEventListener('did-fail-load', (e) => {
    if (!e.isMainFrame || e.errorCode === -3) return;
    if (isActive()) showWebviewError('Lỗi tải trang (' +
      (e.errorDescription || e.errorCode) + '). Bấm Tải lại trang khi sẵn sàng.');
  });
  const crashed = () => {
    if (wv.isConnected && isActive()) {
      showWebviewError('Trang bị treo/đã khởi động lại. Bấm Tải lại trang để khôi phục.');
    }
  };
  wv.addEventListener('crashed', crashed);
  wv.addEventListener('render-process-gone', crashed);
  wv.addEventListener('did-finish-load', () => {
    loadRetries.delete(key);
    if (isActive()) hideWebviewError();
  });
}

/* ---- Account <webview> manager (1.8.2 DOM layout) ----
 * Pages live inside the flex layout: width/height 100% of #content.
 * Resize, Windows Snap and DPI scaling are pure CSS; panels and
 * dialogs are DOM overlays with z-index above the webview. Switching
 * accounts only toggles display, so pages never reload. */
function reportBounds() { /* DOM layout: nothing to measure. */ }
const webviews = new Map(); // slot:tabId -> <webview>
let connectorView = null;
let connectorViewId = '';
/* Per-account Chrome-like tabs: each tab is its own <webview> on the
 * account partition; tab list + active tab persist per account and
 * are restored on restart / account switch. Switching tabs only
 * toggles display, so pages never reload. */
const tabState = new Map(); // slot -> {tabs:[{id,url,autoTitle,customTitle,favicon}], activeId}
// Custom tab names remembered per account + thread, so renaming a
// chat survives tab close/reopen and app restart.
const tabNames = new Map(); // slot -> {threadKey: customTitle}
function namesOf(slot) {
  let names = tabNames.get(slot);
  if (names) return names;
  const a = accBySlot(slot);
  names = { ...((a && a.tabNames) || {}) };
  tabNames.set(slot, names);
  return names;
}
function applyCustomName(slot, tab) {
  const saved = namesOf(slot)[TabTitle.threadKey(tab.url)];
  if (saved) tab.customTitle = saved;
  return tab;
}
function inheritAutoTitles(slot) {
  const ts = tabState.get(slot);
  if (!ts) return;
  const byThread = {};
  for (const t of ts.tabs) {
    const key = TabTitle.threadKey(t.url);
    if (t.autoTitle) byThread[key] = t.autoTitle;
  }
  for (const t of ts.tabs) {
    if (!t.autoTitle && byThread[TabTitle.threadKey(t.url)]) {
      t.autoTitle = byThread[TabTitle.threadKey(t.url)];
    }
  }
}
function tabDisplayName(slot, tab, duplicateIndex) {
  const a = accBySlot(slot);
  return TabTitle.displayName(tab, a && a.name, duplicateIndex);
}
const newTabId = () => 't' + Date.now().toString(36) + Math.random().toString(36).slice(2, 6);
function tabsOf(slot) {
  let ts = tabState.get(slot);
  if (ts) return ts;
  const a = accBySlot(slot);
  const saved = (a && Array.isArray(a.tabs) && a.tabs.length) ? a.tabs : null;
  const rawTabs = saved
    ? saved.map((t) => applyCustomName(slot, {
        id: t.id || newTabId(), url: t.url || 'https://muse.ai/',
        autoTitle: t.autoTitle || TabTitle.chatName(t.title, a && a.name),
        customTitle: t.customTitle || '',
        pinned: !!t.pinned, group: t.group || '',
        incognito: false, // incognito tabs never persist
      }))
    : [{ id: newTabId(), url: accountStartUrl(a), autoTitle: '', customTitle: '' }];
  ts = window.Profiles
    ? Profiles.sanitizeAccountTabs(rawTabs, a && a.activeTabId,
        accountStartUrl(a), newTabId)
    : StateRecovery.sanitizeTabs(rawTabs, a && a.activeTabId,
        accountStartUrl(a), newTabId);
  tabState.set(slot, ts);
  return ts;
}
let saveTabsTimer = 0;
function persistTabs(slot) {
  clearTimeout(saveTabsTimer);
  saveTabsTimer = setTimeout(() => {
    const ts = tabState.get(slot);
    if (ts) window.api.saveTabs(slot, ts.tabs
      .filter((t) => !t.incognito).map((t) => ({
        id: t.id, url: t.url, title: tabDisplayName(slot, t),
        autoTitle: t.autoTitle || '',
        customTitle: t.customTitle || '',
        pinned: !!t.pinned, group: t.group || '',
      })), ts.activeId, namesOf(slot));
  }, 300);
}
function accountStartUrl(a) {
  return a && a.lastUrl && /muse\.ai/i.test(a.lastUrl) ? a.lastUrl : 'https://muse.ai/';
}

// 1.8.5: Google may still refuse sign-in inside any embedded shell.
// Never claim a bypass: offer the system browser honestly instead.
let googleFallbackUrl = '';
function maybeGoogleFallback(url) {
  const bar = $('#google-fallback');
  if (!bar) return;
  if (/accounts\.google\.com/i.test(url || '')) {
    googleFallbackUrl = url;
    bar.classList.remove('hidden');
  } else bar.classList.add('hidden');
}
function ensureTabWebview(slot, tab) {
  const key = slot + ':' + tab.id;
  let wv = webviews.get(key);
  if (wv) return wv;
  wv = document.createElement('webview');
  wv.className = 'account-view';
  wv.dataset.slot = slot;
  wv.dataset.tab = tab.id;
  wv.setAttribute('partition', tab.incognito
    ? 'incognito-' + slot + '-' + tab.id
    : 'persist:acc' + String(slot).padStart(2, '0'));
  if (state && state.preloadPageUrl) wv.setAttribute('preload', state.preloadPageUrl);
  if (state && state.userAgent) {
    // 1.9.12: this account's sandbox identity, not the global UA.
    const acc = accBySlot(slot);
    const ua = (window.Sandbox && acc)
      ? Sandbox.effectiveUA(window.Profiles
            ? Profiles.effectiveSandbox(acc, state.profiles)
            : acc.settings && acc.settings.sandbox,
          state.userAgent)
      : state.userAgent;
    wv.setAttribute('useragent', ua);
  }
  wv.setAttribute('allowpopups', '');
  wv.src = tab.url || 'https://muse.ai/';
  const isActive = () => state && slot === state.activeSlot && tabsOf(slot).activeId === tab.id;
  wv.addEventListener('dom-ready', () => {
    try { window.api.registerWebview({ kind: 'account', slot, tabId: tab.id,
      active: isActive(), id: wv.getWebContentsId() }); } catch (_) {}
  });
  const onNavigate = (url) => {
    if (!url) return;
    const before = TabTitle.threadKey(tab.url);
    tab.url = url;
    if (TabTitle.threadKey(url) !== before) {
      // New thread in this tab: drop the old chat's automatic name
      // until the page reports the new one; a saved custom name for
      // the new thread (if any) applies immediately.
      tab.autoTitle = '';
      tab.customTitle = namesOf(slot)[TabTitle.threadKey(url)] || '';
    }
    if (slot === (state && state.activeSlot)) renderTabs();
    persistTabs(slot);
  };
  wv.addEventListener('did-navigate', (e) => {
    onNavigate(e.url);
    if (isActive()) maybeGoogleFallback(e.url);
    if (isActive()) $('#url-text').textContent = e.url || 'muse.ai';
  });
  wv.addEventListener('did-navigate-in-page', (e) => {
    if (e.isMainFrame) onNavigate(e.url);
  });
  wv.addEventListener('page-title-updated', (e) => {
    // Generic titles ("Chat — Muse 3") never become the tab name;
    // the page script reports the real chat name via 'tab-title'.
    const a = accBySlot(slot);
    const name = TabTitle.chatName(e.title, a && a.name);
    if (name && name !== tab.autoTitle) {
      tab.autoTitle = name;
      if (slot === (state && state.activeSlot)) renderTabs();
      persistTabs(slot);
    }
  });
  wv.addEventListener('page-favicon-updated', (e) => {
    if (e.favicons && e.favicons[0]) {
      tab.favicon = e.favicons[0];
      if (slot === (state && state.activeSlot)) renderTabs();
    }
  });
  wv.addEventListener('did-start-navigation', (e) => {
    if (e.isMainFrame && !e.isSameDocument && isActive()) {
      $('#progress-bar').style.width = '70%';
    }
  });
  wv.addEventListener('did-stop-loading', () => {
    if (isActive()) $('#progress-bar').style.width = '0';
  });
  // Token %: background read once the page has loaded (throttled
  // in scheduleTokenRefresh; no reload, no polling).
  wv.addEventListener('did-finish-load', () => scheduleTokenRefresh(slot));
  watchWebviewLoad(wv, key, tab.url || 'https://muse.ai/', isActive);
  wv.addEventListener('zoom-changed', (e) => {
    // Pinch / trackpad zoom gesture inside the guest page.
    if (isActive()) zoomStep(e.zoomDirection === 'in' ? 1 : -1);
  });
  wv.addEventListener('dom-ready', () => applyZoom(slot));
  $('#webviews').appendChild(wv);
  webviews.set(key, wv);
  return wv;
}
/* Renderer-side chat-name extraction: runs in the guest page on
 * load/navigation/activation, independent of automation injection
 * timing. The page script also reports changes live via bridge. */
const EXTRACT_NAME_JS = String.raw`(function(){
  function clean(v){return String(v||'').replace(/\s+/g,' ').trim()
    .replace(/^(chat|đoạn chat|cuộc trò chuyện)\s*[—–\-:|]\s*/i,'')
    .replace(/\s*[—–\-:|]\s*(muse(\s+\d+)?|muse\.ai)$/i,'').trim();}
  function usable(v){var s=clean(v);if(!s||s.length<2||s.length>90)return '';
    var l=s.toLowerCase();
    if(['muse','chat','new chat','chat mới','đoạn chat mới','cuộc trò chuyện mới',
      'search','tìm kiếm','home','trang chủ'].indexOf(l)>=0)return '';
    if(/^muse\s+\d+$/.test(l))return '';return s;}
  function text(el){if(!el)return '';
    return (el.innerText||el.textContent||'').split('\n')[0];}
  var els=document.querySelectorAll('[data-thread-title],[data-chat-title],'+
    '[data-testid*="thread-title"],[data-testid*="chat-title"],[data-testid*="conversation-title"]');
  for(var i=0;i<els.length;i++){var n=usable(els[i].getAttribute('data-thread-title')||
    els[i].getAttribute('data-chat-title')||text(els[i]));if(n)return n;}
  var m=/\/(?:thread|chat|conversation|t)\/([^/?#]+)/i.exec(location.pathname);
  if(m){var tid=decodeURIComponent(m[1]);
    els=document.querySelectorAll('a[href*="'+tid+'"]');
    for(i=0;i<els.length;i++){var a=els[i];
      var marked=a.getAttribute('aria-current')||/active|selected|current/i.test(a.className||'');
      n=usable(text(a));if(n&&marked)return n;}
    for(i=0;i<els.length;i++){n=usable(text(els[i]));if(n)return n;}}
  els=document.querySelectorAll('header h1,header h2,header [role="heading"],main h1,main h2,h1,[role="heading"]');
  for(i=0;i<els.length;i++){if(els[i].getBoundingClientRect().top>220)continue;
    n=usable(text(els[i]));if(n)return n;}
  return usable(document.title);
})()`;
function extractTabName(slot, tab, wv) {
  if (!wv || !wv.executeJavaScript) return;
  wv.executeJavaScript(EXTRACT_NAME_JS).then((name) => { const a = accBySlot(slot);
    const clean = TabTitle.chatName(name, a && a.name);
    if (clean && clean !== tab.autoTitle) {
      tab.autoTitle = clean;
      if (slot === (state && state.activeSlot)) renderTabs();
      persistTabs(slot);
    }
  }).catch(() => {});
}
function ensureWebview(slot) {
  const ts = tabsOf(slot);
  const tab = ts.tabs.find((t) => t.id === ts.activeId) || ts.tabs[0];
  return ensureTabWebview(slot, tab);
}
let renamingTab = false;
let lastActiveTabKey = '';
let tabsSignature = '';
function renderTabs() {
  if (renamingTab && document.querySelector('.tab-rename')) return;
  if (activeApp) return renderAppTabs();
  const bar = $('#tabs');
  if (!bar || !state) return;
  // Skip rebuild when nothing visible changed: state pushes are
  // frequent and tab-strip rebuilds read as flicker/reloading.
  if (!activeApp && state.activeSlot) {
    const ts0 = tabsOf(state.activeSlot);
    const sig = state.activeSlot + '|' + ts0.activeId + '|' +
      ts0.tabs.map((t) => t.id + ':' + tabDisplayName(state.activeSlot, t) +
        ':' + (t.favicon || '') + ':' + (t.pinned ? 'p' : '')
        + (t.group || '') + (t.incognito ? 'i' : '')).join('|');
    if (sig === tabsSignature && bar.childElementCount) return;
    tabsSignature = sig;
  }
  if (state.activeSlot) inheritAutoTitles(state.activeSlot);
  const keepScroll = bar.scrollLeft; // rebuild must not jump left/right
  bar.innerHTML = '';
  let slot = state.activeSlot;
  if (!slot) {
    const fixed = StateRecovery.repairActiveState(state);
    slot = fixed.activeSlot;
    if (slot) state.activeSlot = slot;
  }
  $('#tabstrip').style.display = slot ? 'flex' : 'none';
  if (!slot) return;
  const ts = tabsOf(slot);
  // Duplicate automatic names get a "· 2" suffix so tabs on the
  // same chat stay distinguishable; custom names are left alone.
  const seen = new Map();
  const dupIndex = new Map();
  for (const tab of ts.tabs) {
    const base = tabDisplayName(slot, tab);
    const n = (seen.get(base) || 0) + 1;
    seen.set(base, n);
    dupIndex.set(tab.id, tab.customTitle ? 1 : n);
  }
  for (const tab of ts.tabs) {
    const name = tabDisplayName(slot, tab, dupIndex.get(tab.id));
    const el = document.createElement('div');
    el.className = 'tab' + (tab.id === ts.activeId ? ' active' : '')
      + (tab.pinned ? ' pinned' : '')
      + (tab.incognito ? ' incognito' : '');
    el.draggable = true;
    el.dataset.tabId = tab.id;
    el.title = name + (tab.url ? '\n' + tab.url : '');
    el.innerHTML = (tab.favicon
      ? `<img class="tab-fav" src="${esc(tab.favicon)}" alt="">`
      : `<span class="tab-fav tab-logo">${LOGO_MARK}</span>`) +
      (tab.group ? `<span class="tab-group">${esc(tab.group)}</span>` : '') +
      (tab.incognito ? '<span class="tab-incognito" title="Tab ẩn danh">Ẩn danh</span>' : '') +
      `<span class="tab-title">${esc(name)}</span>` +
      (tab.pinned ? `<span class="tab-pin" title="Tab đang ghim">${icon('pin')}</span>` : '') +
      `<button class="tab-close" title="Đóng tab" aria-label="Đóng tab">` +
      `<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M6 6l12 12M18 6L6 18"/></svg></button>`;
    el.onclick = () => activateTab(slot, tab.id);
    el.ondblclick = (e) => { e.preventDefault(); renameTabInline(slot, tab, el); };
    el.oncontextmenu = (e) => {
      e.preventDefault();
      showMenu(e.clientX, e.clientY, [
        ['Đổi tên tab', () => renameTabInline(slot, tab, el), '', 'edit'],
        ['Đặt lại tên chat', () => resetTabName(slot, tab), '', 'restore'],
        [tab.pinned ? 'Bỏ ghim tab' : 'Ghim tab',
          () => togglePinTab(slot, tab), '', 'pin'],
        [tab.group ? 'Nhóm: ' + tab.group + ' — sửa' : 'Cho vào nhóm…',
          () => tabGroupFlow(slot, tab), '', 'layers'],
        ['Tab ẩn danh mới', () => newIncognitoTab(slot), '', 'eyeoff'],
        '-',
        ['Đóng tab', () => closeTab(slot, tab.id), 'danger', 'x'],
      ]);
    };
    el.querySelector('.tab-close').onclick = (e) => { e.stopPropagation(); closeTab(slot, tab.id); };
    el.ondragstart = (e) => e.dataTransfer.setData('text/plain', tab.id);
    el.ondragover = (e) => e.preventDefault();
    el.ondrop = (e) => {
      e.preventDefault();
      const fromId = e.dataTransfer.getData('text/plain');
      const from = ts.tabs.findIndex((t) => t.id === fromId);
      const to = ts.tabs.findIndex((t) => t.id === tab.id);
      if (from < 0 || to < 0 || from === to) return;
      const [moved] = ts.tabs.splice(from, 1);
      ts.tabs.splice(to, 0, moved);
      renderTabs(); persistTabs(slot);
    };
    bar.appendChild(el);
  }
  bar.scrollLeft = keepScroll;
  // Only a real tab switch scrolls the active tab into view;
  // title/favicon/state re-renders never move the strip.
  const key = slot + ':' + ts.activeId;
  if (key !== lastActiveTabKey) {
    lastActiveTabKey = key;
    const active = bar.querySelector('.tab.active');
    if (active) active.scrollIntoView({ block: 'nearest', inline: 'nearest' });
  }
}
/* Rename a tab inline: double-click or right-click > Rename.
 * Enter/blur saves, Esc cancels, empty text resets to the chat name.
 * The custom name is remembered per account + thread. */
function renameTabInline(slot, tab, el) {
  const titleEl = el.querySelector('.tab-title');
  if (!titleEl || el.querySelector('.tab-rename')) return;
  const input = document.createElement('input');
  input.className = 'tab-rename';
  input.type = 'text';
  input.value = tabDisplayName(slot, tab);
  input.maxLength = 120;
  titleEl.replaceWith(input);
  el.draggable = false;
  renamingTab = true;
  input.focus();
  input.select();
  let done = false;
  const finish = (save) => {
    if (done) return;
    done = true;
    renamingTab = false;
    if (save) setTabCustomName(slot, tab, input.value);
    renderTabs();
    persistTabs(slot);
  };
  input.onclick = (e) => e.stopPropagation();
  input.ondblclick = (e) => e.stopPropagation();
  input.onkeydown = (e) => {
    e.stopPropagation();
    if (e.key === 'Enter') finish(true);
    else if (e.key === 'Escape') finish(false);
  };
  input.onblur = () => finish(true);
}
function setTabCustomName(slot, tab, value) {
  const name = TabTitle.cleanName(value);
  const key = TabTitle.threadKey(tab.url) || ('tab:' + tab.id);
  if (!name || name === tabDisplayName(slot, { ...tab, customTitle: '' })) {
    tab.customTitle = '';
    delete namesOf(slot)[key];
  } else {
    tab.customTitle = name;
    namesOf(slot)[key] = name;
  }
}
function resetTabName(slot, tab) {
  tab.customTitle = '';
  delete namesOf(slot)[TabTitle.threadKey(tab.url) || ('tab:' + tab.id)];
  renderTabs();
  persistTabs(slot);
}
function activateTab(slot, tabId) {
  const ts = tabsOf(slot);
  if (!ts.tabs.some((t) => t.id === tabId)) return;
  ts.activeId = tabId;
  const wv = ensureWebview(slot);
  const tab = ts.tabs.find((t) => t.id === tabId);
  syncWebviews();
  renderTabs();
  window.api.setActiveTab({ slot, tabId });
  persistTabs(slot);
  scheduleTokenRefresh(slot, 0);
}
function newTab(slot, url) {
  if (activeApp && !slot) return newAppTab();
  slot = slot || (state && state.activeSlot);
  if (!slot) return;
  const ts = tabsOf(slot);
  if (window.Profiles
      && ts.tabs.length >= Profiles.MAX_TABS_PER_ACCOUNT) {
    toast(Profiles.TAB_CAP_MESSAGE, true);
    return;
  }
  const tab = { id: newTabId(), url: url || 'https://muse.ai/',
    autoTitle: '', customTitle: '', loaded: true };
  ts.tabs.push(tab);
  activateTab(slot, tab.id);
}
function newIncognitoTab(slot, url) {
  slot = slot || (state && state.activeSlot);
  if (!slot) return;
  const ts = tabsOf(slot);
  if (window.Profiles
      && ts.tabs.length >= Profiles.MAX_TABS_PER_ACCOUNT) {
    toast(Profiles.TAB_CAP_MESSAGE, true);
    return;
  }
  const tab = { id: newTabId(), url: url || 'https://muse.ai/',
    autoTitle: '', customTitle: '', loaded: true,
    incognito: true, pinned: false, group: '' };
  ts.tabs.push(tab);
  activateTab(slot, tab.id);
  toast('Tab ẩn danh: cookie/cache riêng trong bộ nhớ, '
    + 'đóng tab là đốt sạch, không lưu vào sao lưu.');
}
function togglePinTab(slot, tab) {
  const ts = tabsOf(slot);
  const r = window.Profiles
    ? Profiles.setTabPinned(ts, tab.id, !tab.pinned) : null;
  if (r && r.ok) { ts.tabs = r.tabs; }
  else tab.pinned = !tab.pinned;
  tabsSignature = '';
  renderTabs(); persistTabs(slot);
}
function tabGroupFlow(slot, tab) {
  const m = modal(`<h2>Nhóm tab</h2>
    <p class="muted-text">Đặt tên nhóm cho tab này (để trống = bỏ nhóm).
    Tab cùng nhóm hiện nhãn nhóm trên thanh tab.</p>
    <div class="field"><label>Tên nhóm</label>
    <input type="text" id="tg-name" maxlength="40"
      value="${esc(tab.group || '')}" placeholder="Ví dụ: Việc, Học, Khách A"></div>
    <div class="modal-actions"><button class="btn" id="tg-no">Huỷ</button>
    <button class="btn primary" id="tg-yes">Lưu nhóm</button></div>`);
  m.querySelector('#tg-no').onclick = closeModal;
  m.querySelector('#tg-yes').onclick = () => {
    const ts = tabsOf(slot);
    const name = m.querySelector('#tg-name').value;
    const r = window.Profiles
      ? Profiles.setTabGroup(ts, tab.id, name) : null;
    if (r && r.ok) ts.tabs = r.tabs;
    else tab.group = name.trim().slice(0, 40);
    closeModal();
    tabsSignature = '';
    renderTabs(); persistTabs(slot);
  };
}
function closeTab(slot, tabId) {
  const ts = tabsOf(slot);
  const idx = ts.tabs.findIndex((t) => t.id === tabId);
  if (idx < 0) return;
  if (ts.tabs[idx].pinned) {
    toast('Tab đang ghim — bỏ ghim trước khi đóng.', true);
    return;
  }
  const wasIncognito = !!ts.tabs[idx].incognito;
  const key = slot + ':' + tabId;
  const wv = webviews.get(key);
  if (wv) { wv.remove(); webviews.delete(key); }
  ts.tabs.splice(idx, 1);
  if (!ts.tabs.length) ts.tabs.push({ id: newTabId(), url: 'https://muse.ai/', autoTitle: '', customTitle: '' });
  if (ts.activeId === tabId) {
    ts.activeId = ts.tabs[Math.min(idx, ts.tabs.length - 1)].id;
    ensureWebview(slot);
    window.api.setActiveTab({ slot, tabId: ts.activeId });
  }
  syncWebviews(); renderTabs(); persistTabs(slot);
  if (wasIncognito && window.api.burnData) {
    window.api.burnData({ slot, incognitoTab: tabId,
      cookies: true, cache: true, history: true });
  }
}
function cycleTab(shift) {
  if (activeApp) return cycleAppTab(shift);
  const slot = state && state.activeSlot;
  if (!slot) return;
  const ts = tabsOf(slot);
  if (ts.tabs.length < 2) return;
  const idx = ts.tabs.findIndex((t) => t.id === ts.activeId);
  const next = ts.tabs[(idx + (shift ? -1 : 1) + ts.tabs.length) % ts.tabs.length];
  activateTab(slot, next.id);
}
/* Page zoom: 50-200% per account, persisted; toolbar % resets. */
const ZOOM_STEPS = [50, 67, 75, 80, 90, 100, 110, 125, 150, 175, 200];
function accountZoom(slot) {
  const a = accBySlot(slot);
  return Math.min(200, Math.max(50, Number(a && a.settings && a.settings.zoom) || 100));
}
function applyZoom(slot) {
  const pct = accountZoom(slot);
  for (const wv of webviews.values()) {
    if (Number(wv.dataset.slot) === slot) {
      try { wv.setZoomFactor(pct / 100); } catch (_) {}
    }
  }
  if (state && slot === state.activeSlot) {
    const label = $('#tb-zoom-label');
    if (label) label.textContent = pct + '%';
  }
}
async function setZoom(slot, pct) {
  pct = Math.min(200, Math.max(50, Math.round(pct)));
  const a = accBySlot(slot);
  if (a) { a.settings = a.settings || {}; a.settings.zoom = pct; }
  applyZoom(slot);
  await window.api.updateAccount(slot, { settings: { zoom: pct } });
}
function zoomStep(dir) {
  if (activeApp) {
    const cur = currentApp();
    if (!cur) return;
    const curZoom = cur.acc.zoom || 100;
    const next = dir > 0
      ? ZOOM_STEPS.find((z) => z > curZoom) || 200
      : [...ZOOM_STEPS].reverse().find((z) => z < curZoom) || 50;
    cur.acc.zoom = next;
    const wv = activeAppWebview();
    if (wv) { try { wv.setZoomFactor(next / 100); } catch (_) {} }
    const label = $('#tb-zoom-label');
    if (label) label.textContent = next + '%';
    persistAppTabs(cur.app, cur.acc);
    return;
  }
  const slot = state && state.activeSlot;
  if (!slot) return;
  const cur = accountZoom(slot);
  const next = dir > 0
    ? ZOOM_STEPS.find((z) => z > cur) || 200
    : [...ZOOM_STEPS].reverse().find((z) => z < cur) || 50;
  setZoom(slot, next);
}
function syncWebviews() {
  if (!state) return;
  if (activeApp) {
    const cur = currentApp();
    if (!cur) { activeApp = null; }
    else {
      if (activeApp.accountId !== cur.acc.id) {
        activeApp.accountId = cur.acc.id;
      }
      const ts = appTabsOf(cur.app, cur.acc);
      const wv = ensureAppWebview(cur.app, cur.acc,
        ts.tabs.find((t) => t.id === ts.activeId) || ts.tabs[0]);
      for (const v of webviews.values()) v.classList.remove('active');
      for (const [key, v] of appWebviews) {
        v.classList.toggle('active',
          key === cur.app.id + ':' + cur.acc.id + ':' + ts.activeId);
      }
      if (wv && !wv.classList.contains('active')) wv.classList.add('active');
      $('#empty').style.display = 'none';
      renderTabs();
      return;
    }
  }
  for (const wv of appWebviews.values()) wv.classList.remove('active');
  // 1.9.15 PIN: a locked profile's page is never created/shown
  // (startup/restore included) until the PIN is entered.
  const lockedAcc = activeAcc();
  const lockedPr = lockedAcc && typeof profileOfAcc === 'function'
    ? profileOfAcc(lockedAcc) : null;
  if (lockedPr && lockedPr.pinSet && lockedPr.pinLocked) {
    for (const v of webviews.values()) v.classList.remove('active');
    $('#empty').style.display = 'flex';
    if (!syncWebviews._pinPrompted) {
      syncWebviews._pinPrompted = lockedPr.id;
      pinUnlockFlow(lockedPr).then((ok) => {
        syncWebviews._pinPrompted = '';
        if (ok) window.api.openAccount(lockedAcc.slot);
      });
    }
    renderTabs();
    return;
  }
  // Never blank-with-accounts: if the active slot is missing/stale
  // but created accounts exist, select the last-used one now.
  if (!activeAcc() || !activeAcc().created) {
    const pick = StateRecovery.pickActiveSlot(state.accounts,
      state.activeSlot);
    if (pick) {
      state.activeSlot = pick;
      for (const a of state.accounts) a.active = a.slot === pick;
      window.api.openAccount(pick);
    }
  }
  let activeWv = null;
  if (state.activeSlot) activeWv = ensureWebview(state.activeSlot);
  for (const [key, wv] of webviews) {
    const slot = Number(wv.dataset.slot);
    const acc = accBySlot(slot);
    if (!acc || !acc.created) { wv.remove(); webviews.delete(key); continue; }
    const show = slot === state.activeSlot &&
      tabsOf(slot).activeId === wv.dataset.tab;
    wv.classList.toggle('active', show);
    if (show) activeWv = wv;
  }
  if (state.activeSlot && (!activeWv || !activeWv.isConnected)) {
    activeWv = ensureWebview(state.activeSlot);
    if (activeWv) activeWv.classList.add('active');
  }
  const showEmpty = StateRecovery.shouldShowEmpty(state.accounts, state.apps);
  $('#empty').style.display = showEmpty ? 'flex' : 'none';
  const recovery = $('#empty-recovery');
  if (recovery) recovery.classList.toggle('hidden', showEmpty);
  if (state.activeSlot) applyZoom(state.activeSlot);
  renderTabs();
}
function destroyWebview(slot) {
  // 1.9.14 hibernation/close sleeps ALL tabs of the account:
  // every tab webview is destroyed, the tab list + active tab
  // persist, and wake recreates only the active tab (lazy).
  persistTabs(slot);
  for (const [key, wv] of [...webviews]) {
    if (Number(wv.dataset.slot) === slot) { wv.remove(); webviews.delete(key); }
  }
  const ts = tabState.get(slot);
  if (ts) for (const t of ts.tabs) t.loaded = t.id === ts.activeId;
}
function openConnectorOverlay(connector) {
  connectorViewId = connector.id;
  $('#connector-title').textContent = connector.name;
  const body = $('#connector-body');
  if (!connectorView) {
    connectorView = document.createElement('webview');
    connectorView.className = 'connector-view';
    connectorView.setAttribute('partition', 'persist:vault');
    if (state && state.preloadPageUrl) connectorView.setAttribute('preload', state.preloadPageUrl);
    if (state && state.userAgent) connectorView.setAttribute('useragent', state.userAgent);
    connectorView.setAttribute('allowpopups', '');
    connectorView.addEventListener('dom-ready', () => {
      try { window.api.registerWebview({ kind: 'connector', id: connectorView.getWebContentsId() }); } catch (_) {}
    });
    body.appendChild(connectorView);
  }
  connectorView.src = connector.url;
  $('#connector-overlay').classList.remove('hidden');
}
function closeConnectorOverlay() {
  $('#connector-overlay').classList.add('hidden');
  if (connectorView) { connectorView.remove(); connectorView = null; }
  if (connectorViewId) window.api.connectorViewClosed(connectorViewId);
  connectorViewId = '';
}

/* ---- Expandable apps (catalog + custom) ----
 * Each app is a sidebar entry with isolated per-account partitions
 * and its own top tabs. Unlimited apps and accounts per app. */
let activeApp = null; // {appId, accountId}
const appWebviews = new Map(); // appId:accountId:tabId -> <webview>
const appTabState = new Map(); // appId:accountId -> {tabs, activeId}
let sidebarFilter = '';
const normSearch = (s) => String(s || '').toLowerCase()
  .normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/đ/g, 'd');
const appById = (id) => state && (state.apps || []).find((a) => a.id === id);
function currentApp() {
  if (!activeApp) return null;
  const app = appById(activeApp.appId);
  if (!app) return null;
  const acc = app.accounts.find((x) => x.id === activeApp.accountId) || app.accounts[0];
  return { app, acc };
}
function appTabsOf(app, acc) {
  const key = app.id + ':' + acc.id;
  let ts = appTabState.get(key);
  if (ts) return ts;
  const rawTabs = (acc.tabs && acc.tabs.length)
    ? acc.tabs.map((t) => ({ id: t.id || newTabId(), url: t.url || app.url,
        autoTitle: t.autoTitle || TabTitle.chatName(t.title, app.name),
        customTitle: t.customTitle || '' }))
    : [{ id: newTabId(), url: app.url, autoTitle: '', customTitle: '' }];
  ts = StateRecovery.sanitizeTabs(rawTabs, acc.activeTabId, app.url, newTabId);
  appTabState.set(key, ts);
  return ts;
}
let saveAppTabsTimer = 0;
function persistAppTabs(app, acc) {
  clearTimeout(saveAppTabsTimer);
  saveAppTabsTimer = setTimeout(() => {
    const ts = appTabState.get(app.id + ':' + acc.id);
    if (ts) window.api.saveAppTabs(app.id, acc.id, ts.tabs.map((t) => ({
      id: t.id, url: t.url, title: TabTitle.displayName(t, app.name),
      autoTitle: t.autoTitle || '', customTitle: t.customTitle || '',
    })), ts.activeId, acc.zoom || 100);
  }, 300);
}
function ensureAppWebview(app, acc, tab) {
  const key = app.id + ':' + acc.id + ':' + tab.id;
  let wv = appWebviews.get(key);
  if (wv) return wv;
  wv = document.createElement('webview');
  wv.className = 'account-view app-view';
  wv.dataset.app = app.id;
  wv.dataset.account = acc.id;
  wv.dataset.tab = tab.id;
  wv.setAttribute('partition', 'persist:app-' + app.id + '-' + acc.id);
  if (state && state.preloadPageUrl) wv.setAttribute('preload', state.preloadPageUrl);
  if (state && state.userAgent) wv.setAttribute('useragent', state.userAgent);
  wv.setAttribute('allowpopups', '');
  wv.addEventListener('focus', () => closeDrawers());
  wv.src = tab.url || app.url;
  const isActive = () => activeApp && activeApp.appId === app.id &&
    activeApp.accountId === acc.id && appTabsOf(app, acc).activeId === tab.id;
  wv.addEventListener('dom-ready', () => {
    try { window.api.registerWebview({ kind: 'app', appId: app.id,
      accountId: acc.id, tabId: tab.id, label: app.name,
      id: wv.getWebContentsId() }); } catch (_) {}
    try { wv.setZoomFactor((acc.zoom || 100) / 100); } catch (_) {}
  });
  const onNav = (url) => {
    if (!url) return;
    tab.url = url;
    if (isActive()) $('#url-text').textContent = url;
    persistAppTabs(app, acc);
  };
  wv.addEventListener('did-navigate', (e) => { onNav(e.url); if (isActive()) maybeGoogleFallback(e.url); });
  wv.addEventListener('did-navigate-in-page', (e) => { if (e.isMainFrame) onNav(e.url); });
  wv.addEventListener('page-title-updated', (e) => {
    const name = TabTitle.chatName(e.title, app.name) ||
      TabTitle.cleanName(e.title);
    if (name && name !== tab.autoTitle) {
      tab.autoTitle = name;
      if (isActive()) renderTabs();
      persistAppTabs(app, acc);
    }
  });
  wv.addEventListener('page-favicon-updated', (e) => {
    if (e.favicons && e.favicons[0]) { tab.favicon = e.favicons[0]; if (isActive()) renderTabs(); }
  });
  wv.addEventListener('did-start-loading', () => {
    if (isActive()) $('#progress-bar').style.width = '70%';
  });
  wv.addEventListener('did-stop-loading', () => {
    if (isActive()) $('#progress-bar').style.width = '0';
  });
  watchWebviewLoad(wv, key, tab.url || app.url, isActive);
  $('#webviews').appendChild(wv);
  appWebviews.set(key, wv);
  return wv;
}
function openApp(appId, accountId) {
  const app = appById(appId);
  if (!app) return;
  const acc = app.accounts.find((x) => x.id === accountId) ||
    app.accounts.find((x) => x.id === app.activeAccountId) || app.accounts[0];
  activeApp = { appId: app.id, accountId: acc.id };
  if (window.api.setActiveApp) window.api.setActiveApp(activeApp);
  const ts = appTabsOf(app, acc);
  const tab = ts.tabs.find((t) => t.id === ts.activeId) || ts.tabs[0];
  ensureAppWebview(app, acc, tab);
  $('#url-text').textContent = tab.url || app.url;
  const label = $('#tb-zoom-label');
  if (label) label.textContent = (acc.zoom || 100) + '%';
  renderStrip();
  syncWebviews();
}
function renderAppTabs() {
  const cur = currentApp();
  const bar = $('#tabs');
  const keepScroll = bar.scrollLeft;
  bar.innerHTML = '';
  $('#tabstrip').style.display = cur ? 'flex' : 'none';
  if (!cur) return;
  const { app, acc } = cur;
  const ts = appTabsOf(app, acc);
  const seen = new Map();
  for (const tab of ts.tabs) {
    const base = TabTitle.displayName(tab, app.name);
    const n = (seen.get(base) || 0) + 1;
    seen.set(base, n);
    const name = TabTitle.displayName(tab, app.name, tab.customTitle ? 1 : n);
    const el = document.createElement('div');
    el.className = 'tab' + (tab.id === ts.activeId ? ' active' : '');
    el.draggable = true;
    el.title = name + (tab.url ? '\n' + tab.url : '');
    el.innerHTML = (tab.favicon
      ? `<img class="tab-fav" src="${esc(tab.favicon)}" alt="">`
      : `<img class="tab-fav" src="${esc(app.icon)}" alt="">`) +
      `<span class="tab-title">${esc(name)}</span>` +
      `<button class="tab-close" title="Đóng tab" aria-label="Đóng tab">` +
      `<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M6 6l12 12M18 6L6 18"/></svg></button>`;
    el.onclick = () => { ts.activeId = tab.id; ensureAppWebview(app, acc, tab); syncWebviews(); persistAppTabs(app, acc); };
    el.ondblclick = (e) => { e.preventDefault(); renameAppTabInline(app, acc, tab, el); };
    el.oncontextmenu = (e) => {
      e.preventDefault();
      showMenu(e.clientX, e.clientY, [
        ['Đổi tên tab', () => renameAppTabInline(app, acc, tab, el), '', 'edit'],
        ['Đặt lại tên chat', () => { tab.customTitle = ''; renderTabs(); persistAppTabs(app, acc); }, '', 'restore'],
        '-',
        ['Đóng tab', () => closeAppTab(tab.id), 'danger', 'x'],
      ]);
    };
    el.querySelector('.tab-close').onclick = (e) => { e.stopPropagation(); closeAppTab(tab.id); };
    el.ondragstart = (e) => e.dataTransfer.setData('text/plain', tab.id);
    el.ondragover = (e) => e.preventDefault();
    el.ondrop = (e) => {
      e.preventDefault();
      const from = ts.tabs.findIndex((t) => t.id === e.dataTransfer.getData('text/plain'));
      const to = ts.tabs.findIndex((t) => t.id === tab.id);
      if (from < 0 || to < 0 || from === to) return;
      const [moved] = ts.tabs.splice(from, 1);
      ts.tabs.splice(to, 0, moved);
      renderTabs(); persistAppTabs(app, acc);
    };
    bar.appendChild(el);
  }
  bar.scrollLeft = keepScroll;
}
function renameAppTabInline(app, acc, tab, el) {
  const titleEl = el.querySelector('.tab-title');
  if (!titleEl || el.querySelector('.tab-rename')) return;
  const input = document.createElement('input');
  input.className = 'tab-rename';
  input.value = TabTitle.displayName(tab, app.name);
  input.maxLength = 120;
  titleEl.replaceWith(input);
  el.draggable = false;
  renamingTab = true;
  input.focus(); input.select();
  let done = false;
  const finish = (save) => {
    if (done) return; done = true;
    renamingTab = false;
    if (save) {
      const name = TabTitle.cleanName(input.value);
      tab.customTitle = (!name ||
        name === TabTitle.displayName({ ...tab, customTitle: '' }, app.name)) ? '' : name;
    }
    renderTabs(); persistAppTabs(app, acc);
  };
  input.onclick = (e) => e.stopPropagation();
  input.onkeydown = (e) => {
    e.stopPropagation();
    if (e.key === 'Enter') finish(true);
    else if (e.key === 'Escape') finish(false);
  };
  input.onblur = () => finish(true);
}
function newAppTab() {
  const cur = currentApp();
  if (!cur) return;
  const ts = appTabsOf(cur.app, cur.acc);
  const tab = { id: newTabId(), url: cur.app.url, autoTitle: '', customTitle: '' };
  ts.tabs.push(tab);
  ts.activeId = tab.id;
  ensureAppWebview(cur.app, cur.acc, tab);
  syncWebviews(); persistAppTabs(cur.app, cur.acc);
}
function closeAppTab(tabId) {
  const cur = currentApp();
  if (!cur) return;
  const ts = appTabsOf(cur.app, cur.acc);
  const idx = ts.tabs.findIndex((t) => t.id === tabId);
  if (idx < 0) return;
  const key = cur.app.id + ':' + cur.acc.id + ':' + tabId;
  const wv = appWebviews.get(key);
  if (wv) { wv.remove(); appWebviews.delete(key); }
  ts.tabs.splice(idx, 1);
  if (!ts.tabs.length) {
    ts.tabs.push({ id: newTabId(), url: cur.app.url, autoTitle: '', customTitle: '' });
  }
  if (ts.activeId === tabId) {
    ts.activeId = ts.tabs[Math.min(idx, ts.tabs.length - 1)].id;
    ensureAppWebview(cur.app, cur.acc,
      ts.tabs.find((t) => t.id === ts.activeId));
  }
  syncWebviews(); persistAppTabs(cur.app, cur.acc);
}
function cycleAppTab(shift) {
  const cur = currentApp();
  if (!cur) return;
  const ts = appTabsOf(cur.app, cur.acc);
  if (ts.tabs.length < 2) return;
  const idx = ts.tabs.findIndex((t) => t.id === ts.activeId);
  const next = ts.tabs[(idx + (shift ? -1 : 1) + ts.tabs.length) % ts.tabs.length];
  ts.activeId = next.id;
  ensureAppWebview(cur.app, cur.acc, next);
  syncWebviews(); persistAppTabs(cur.app, cur.acc);
}
function activeAppWebview() {
  const cur = currentApp();
  if (!cur) return null;
  const ts = appTabsOf(cur.app, cur.acc);
  return appWebviews.get(cur.app.id + ':' + cur.acc.id + ':' + ts.activeId) || null;
}
function appIconHtml(app) {
  return `<span class="avatar app-avatar" style="--ring-color:${esc(app.color)}">` +
    (app.icon ? `<img src="${esc(app.icon)}" alt="" data-letter="${esc((app.name || '?').slice(0, 1).toUpperCase())}" onerror="this.replaceWith(Object.assign(document.createElement('span'),{className:'app-letter',textContent:this.dataset.letter}))">`
      : `<span class="app-letter">${esc((app.name || '?').slice(0, 1).toUpperCase())}</span>`) +
    `</span>`;
}
function renderAppStrip() {
  const strip = $('#app-strip');
  if (!strip || !state) return;
  strip.innerHTML = '';
  const filter = normSearch(sidebarFilter);
  for (const app of state.apps || []) {
    if (filter && !normSearch(app.name).includes(filter) &&
        !app.accounts.some((a) => normSearch(a.name).includes(filter))) continue;
    const isActive = activeApp && activeApp.appId === app.id;
    const el = document.createElement('button');
    el.className = 'acc-item app-item' + (isActive ? ' active' : '');
    el.dataset.tip = app.name;
    el.setAttribute('aria-label', app.name);
    el.draggable = true;
    el.innerHTML = appIconHtml(app); // 1.8.6 icon-only rail, name is the tooltip
    el.onclick = () => openApp(app.id);
    el.oncontextmenu = (e) => { e.preventDefault(); appMenu(e.clientX, e.clientY, app); };
    el.ondragstart = (e) => e.dataTransfer.setData('text/plain', 'app:' + app.id);
    el.ondragover = (e) => e.preventDefault();
    el.ondrop = async (e) => {
      e.preventDefault();
      const fromId = e.dataTransfer.getData('text/plain').replace(/^app:/, '');
      const ids = (state.apps || []).map((a) => a.id);
      const from = ids.indexOf(fromId);
      const to = ids.indexOf(app.id);
      if (from < 0 || to < 0 || from === to) return;
      const [moved] = ids.splice(from, 1);
      ids.splice(to, 0, moved);
      await window.api.appReorder(ids);
      state = await window.api.getState(); renderStrip();
    };
    strip.appendChild(el);
  }
}
function appMenu(x, y, app) {
  showMenu(x, y, [
    ['Mở ứng dụng', () => openApp(app.id), '', 'external'],
    ['Thêm tài khoản', () => addAppAccountFlow(app), '', 'plus'],
    ['Đổi tên ứng dụng', () => renameAppFlow(app), '', 'edit'],
    '-',
    ['Xoá ứng dụng', () => deleteAppFlow(app), 'danger', 'trash'],
  ]);
}
async function saveAppAndRefresh(app, openAfter) {
  const r = await window.api.appSave(app);
  if (!r.ok) { toast(r.error, true); return null; }
  state = await window.api.getState();
  renderStrip();
  if (openAfter) openApp(r.app.id);
  return r.app;
}
function addAppAccountFlow(app) {
  const m = modal(`<h2>Thêm tài khoản — ${esc(app.name)}</h2>
    <div class="field"><label>Tên tài khoản</label>
    <input type="text" id="aa-name" value="${esc(app.name)} ${app.accounts.length + 1}"></div>
    <div class="modal-actions"><button class="btn" id="aa-no">Huỷ</button>
    <button class="btn primary" id="aa-yes">Thêm</button></div>`);
  const input = m.querySelector('#aa-name');
  input.focus(); input.select();
  m.querySelector('#aa-no').onclick = closeModal;
  m.querySelector('#aa-yes').onclick = async () => {
    const acc = { id: 'a' + Date.now().toString(36), name: input.value.trim() || app.name, tabs: [] };
    closeModal();
    const saved = await saveAppAndRefresh(
      { ...app, accounts: [...app.accounts, acc], activeAccountId: acc.id }, false);
    if (saved) openApp(saved.id, acc.id);
  };
}
function renameAppFlow(app) {
  const m = modal(`<h2>Đổi tên ứng dụng</h2>
    <div class="field"><label>Tên ứng dụng</label>
    <input type="text" id="ra-name" value="${esc(app.name)}"></div>
    <div class="field"><label>Địa chỉ</label>
    <input type="text" id="ra-url" value="${esc(app.url)}"></div>
    <div class="modal-actions"><button class="btn" id="ra-no">Huỷ</button>
    <button class="btn primary" id="ra-yes">Lưu</button></div>`);
  m.querySelector('#ra-no').onclick = closeModal;
  m.querySelector('#ra-yes').onclick = async () => {
    closeModal();
    await saveAppAndRefresh({ ...app,
      name: m.querySelector('#ra-name').value,
      url: m.querySelector('#ra-url').value }, false);
  };
}
function renameAppAccountFlow(app, acc) {
  const m = modal(`<h2>Đổi tên tài khoản</h2>
    <div class="field"><label>Tên tài khoản</label>
    <input type="text" id="rac-name" value="${esc(acc.name)}"></div>
    <div class="modal-actions"><button class="btn" id="rac-no">Huỷ</button>
    <button class="btn primary" id="rac-yes">Lưu</button></div>`);
  m.querySelector('#rac-no').onclick = closeModal;
  m.querySelector('#rac-yes').onclick = async () => {
    closeModal();
    await saveAppAndRefresh({ ...app, accounts: app.accounts.map((x) =>
      x.id === acc.id ? { ...x, name: m.querySelector('#rac-name').value } : x) }, false);
  };
}
async function deleteAppFlow(app) {
  const ok = await confirmModal('Xoá ứng dụng?',
    `Xoá <b>${esc(app.name)}</b> cùng mọi tài khoản và phiên đăng nhập của ứng dụng này?`,
    'Xoá', true);
  if (!ok) return;
  if (activeApp && activeApp.appId === app.id) activeApp = null;
  await window.api.appDelete(app.id);
  state = await window.api.getState();
  renderStrip(); syncWebviews();
}
async function deleteAppAccountFlow(app, acc) {
  if (app.accounts.length < 2) return toast('Ứng dụng cần ít nhất một tài khoản.', true);
  const ok = await confirmModal('Xoá tài khoản?',
    `Xoá tài khoản <b>${esc(acc.name)}</b> của ${esc(app.name)}?`, 'Xoá', true);
  if (!ok) return;
  const accounts = app.accounts.filter((x) => x.id !== acc.id);
  if (activeApp && activeApp.accountId === acc.id) {
    activeApp = { appId: app.id, accountId: accounts[0].id };
  }
  await saveAppAndRefresh({ ...app, accounts, activeAccountId: accounts[0].id }, false);
  syncWebviews();
}
function appCatalogFlow() {
  const presets = state.appPresets || [];
  const m = modal(`<h2>Thêm ứng dụng</h2>
    <div class="app-catalog">
      ${presets.map((p) => `<button class="app-preset" data-preset="${esc(p.key)}">
        <img src="https://www.google.com/s2/favicons?domain=${esc(new URL(p.url).hostname)}&sz=64" alt="">
        <span>${esc(p.name)}</span></button>`).join('')}
    </div>
    <div class="group-title" style="margin-top:14px">Ứng dụng tuỳ chỉnh</div>
    <div class="field"><label>Tên ứng dụng</label><input type="text" id="ca-name" placeholder="Ví dụ: Gmail"></div>
    <div class="field"><label>Địa chỉ</label><input type="text" id="ca-url" placeholder="Ví dụ: https://mail.google.com"></div>
    <div class="row">
      <div><label class="form-label">Màu</label><input type="color" id="ca-color" value="#0E7C86"></div>
      <div><label class="form-label">Biểu tượng</label>
      <button class="btn" id="ca-icon">${icon('folder')}<span>Tải biểu tượng</span></button></div>
    </div>
    <div class="modal-actions"><button class="btn" id="ca-no">Huỷ</button>
    <button class="btn primary" id="ca-yes">Thêm ứng dụng</button></div>`);
  let customIcon = '';
  m.querySelectorAll('.app-preset').forEach((b) => b.onclick = async () => {
    closeModal();
    await saveAppAndRefresh({ preset: b.dataset.preset }, true);
  });
  m.querySelector('#ca-icon').onclick = async () => {
    const r = await window.api.pickIcon();
    if (r.ok) { customIcon = r.icon; toast('Đã chọn biểu tượng.'); }
    else if (!r.canceled) toast(r.error, true);
  };
  m.querySelector('#ca-no').onclick = closeModal;
  m.querySelector('#ca-yes').onclick = async () => {
    const app = { name: m.querySelector('#ca-name').value,
      url: m.querySelector('#ca-url').value,
      color: m.querySelector('#ca-color').value, icon: customIcon };
    closeModal();
    await saveAppAndRefresh(app, true);
  };
}

/* ---- Left account sidebar ---- */
let lastActiveStripKey = '';
let stripSignature = '';
function renderStrip() {
  // 1.8.13 perf: skip DOM rebuild when nothing visible changed;
  // state pushes are frequent and rebuilding caused switch jank.
  const sig = JSON.stringify([state && state.activeSlot,
    activeApp, sidebarFilter,
    (state && state.profiles || []).map((pr) => [pr.id, pr.name]),
    (state && state.accounts || []).map((a) =>
      [a.slot,a.name,a.color,a.created,a.active,a.warm,a.profileId,a.tokenPercent,a.tokenAt,
       a.tokenWeeklyPercent,a.tokenAdditionalPercent,
       a.tokenAdditionalUnlimited,a.tokenUpdatedAt]),
    (state && state.apps || []).map((a) =>
      [a.id,a.name,(a.accounts||[]).map((x)=>[x.id,x.name])])]);
  if (sig === stripSignature && $('#strip').childElementCount) {
    syncWebviews(); return;
  }
  stripSignature = sig;
  const strip = $('#strip');
  const scroller = $('#side-scroll');
  const keepScroll = scroller ? scroller.scrollTop : 0;
  strip.innerHTML = '';
  const museRail = $('#rail-muse');
  if (museRail) museRail.classList.toggle('active', !activeApp);
  const accTitle = $('#acc-col-title');
  if (activeApp) {
    const cur = currentApp();
    if (cur) {
      if (accTitle) { const n=accTitle.querySelector('#acc-col-name'); if(n)n.textContent=cur.app.name; }
      for (const acc of cur.app.accounts) {
        const el = document.createElement('button');
        el.className = 'acc-item' + (activeApp.accountId === acc.id ? ' active' : '');
        el.dataset.tip = acc.name;
        el.setAttribute('aria-label', acc.name);
        el.innerHTML = `${appIconHtml(cur.app)}<span class="acc-label">${esc(acc.name)}</span>`;
        el.onclick = () => openApp(cur.app.id, acc.id);
        el.oncontextmenu = (e) => { e.preventDefault(); showMenu(e.clientX, e.clientY, [
          ['Mở tài khoản', () => openApp(cur.app.id, acc.id), '', 'external'],
          ['Đổi tên tài khoản', () => renameAppAccountFlow(cur.app, acc), '', 'edit'],
          ['Xoá tài khoản', () => deleteAppAccountFlow(cur.app, acc), 'danger', 'trash']]); };
        strip.appendChild(el);
      }
      if (scroller) scroller.scrollTop = keepScroll;
      renderAppStrip(); syncWebviews(); return;
    }
  }
  if (accTitle) { const n=accTitle.querySelector('#acc-col-name'); if(n)n.textContent='Muse'; }
  const filter = normSearch(sidebarFilter);
  // 1.9.14: account strip grouped by Hồ sơ (header per profile,
  // only when more than one profile has visible accounts).
  const visibleAccounts = state.accounts.filter((a) => a.created
    && !(sleepModeOf(a) === 2 && !a.active)
    && (!filter || normSearch(a.name).includes(filter)
      || normSearch(profileNameOf(a)).includes(filter)));
  const groups = window.Profiles
    ? Profiles.groupAccounts(visibleAccounts, state.profiles)
    : [{ profile: { id: 'default', name: 'Mặc định' },
        accounts: visibleAccounts }];
  const showGroupHeaders = groups.length > 1;
  for (const group of groups) {
    if (showGroupHeaders) {
      const head = document.createElement('div');
      head.className = 'profile-group-head';
      head.textContent = group.profile.name;
      head.title = 'Hồ sơ ' + group.profile.name;
      strip.appendChild(head);
    }
  for (const a of group.accounts) {
    if (!a.created) continue;
    // Hibernate-hidden leaves the rail; gray stays visible
    // fully grayscale. Dashboard/settings wake both.
    if (sleepModeOf(a) === 2 && !a.active) continue;
    if (filter && !normSearch(a.name).includes(filter)) continue;
    const el = document.createElement('button');
    el.className = 'acc-item' + (a.active && !activeApp ? ' active' : '')
      + (sleepModeOf(a) === 1 ? ' sleeping-gray' : '');
    el.dataset.tip = a.name;
    el.setAttribute('aria-label', a.name);
    el.innerHTML = `${avatarHtml(a)}
      <span class="acc-label">${esc(a.name)}</span>${tokenBadgesHtml(a)}`
      + (sleepModeOf(a) === 1
        ? '<span class="sleep-label">Ngủ đông</span>' : '');
    el.onclick = () => {
      if (sleepModeOf(a) !== 0 && !a.active) {
        wakeAccountFlow(a); // never load page while asleep
        return;
      }
      activeApp = null;
      const prClick = profileOfAcc(a);
      if (!a.active || (prClick && prClick.pinLocked)) {
        openAccountFlow(a.slot);
      } else { renderStrip(); syncWebviews(); }
      scheduleTokenRefresh(a.slot, 0);
    };
    el.oncontextmenu = (e) => { e.preventDefault(); accountMenu(e.clientX, e.clientY, a); };
    strip.appendChild(el);
  }
  }
  if (scroller) scroller.scrollTop = keepScroll;
  const stripKey = String(state.activeSlot || '');
  if (stripKey !== lastActiveStripKey) {
    lastActiveStripKey = stripKey;
    const active = strip.querySelector('.acc-item.active');
    if (active) active.scrollIntoView({ block: 'nearest', inline: 'nearest' });
  }
  renderAppStrip();
  if (!activeAcc() && !activeApp) $('#url-text').textContent = 'muse.ai';
  syncWebviews();
}
function showMenu(x, y, items, alignRight) {
  const menu = $('#ctx-menu');
  menu.innerHTML = '';
  for (const it of items) {
    if (it === '-') {
      const s = document.createElement('div');
      s.className = 'sep';
      menu.appendChild(s);
      continue;
    }
    const [label, fn, cls, iconName] = it;
    const d = document.createElement('div');
    d.innerHTML = (iconName ? icon(iconName) : '') + `<span>${esc(label)}</span>`;
    if (cls) d.className = cls;
    d.onclick = () => { menu.classList.add('hidden'); setOverlay(false); fn(); };
    menu.appendChild(d);
  }
  menu.style.visibility = 'hidden'; // measure first, no flash/jump
  menu.classList.remove('hidden');
  setOverlay(true);
  const w = menu.offsetWidth;
  const h = menu.offsetHeight;
  menu.style.left = Math.max(8, Math.min(alignRight ? x - w : x, innerWidth - w - 8)) + 'px';
  menu.style.top = Math.max(8, Math.min(y, innerHeight - h - 8)) + 'px';
  menu.style.visibility = '';
}
async function wakeAccountFlow(a) {
  const ok = await confirmModal(a.name + ' đang ngủ đông',
    sleepLabelOf(a) + ' · vẫn đăng nhập, chạy nền đang tắt.',
    'Đánh thức', false);
  if (!ok) return;
  await window.api.updateAccount(a.slot, { sleepMode: 0 });
  openAccountFlow(a.slot);
}
/* ---- 1.9.14 Hồ sơ (sandbox profile) ---- */
function profilesList() {
  return window.Profiles
    ? Profiles.normalizeProfiles(state && state.profiles)
    : [{ id: 'default', name: 'Mặc định' }];
}
function profileNameOf(a) {
  const pr = profilesList().find((x) => x.id === (a && a.profileId));
  return pr ? pr.name : 'Mặc định';
}
async function refreshState() {
  state = await window.api.getState();
  stripSignature = '';
  renderStrip();
}
function profileSandboxSummary(sb) {
  const c = window.Sandbox ? Sandbox.normalizeSandbox(sb) : sb || {};
  const bits = [];
  if (c.proxy && c.proxy.enabled) bits.push('Proxy ' + c.proxy.host + ':' + c.proxy.port);
  if (c.uaPreset && c.uaPreset !== 'default') bits.push(c.uaPreset);
  if (c.adblock) bits.push('Chặn quảng cáo');
  if (c.blockThirdPartyCookies) bits.push('Chặn cookie bên thứ ba');
  if (c.timezone) bits.push(c.timezone);
  return bits.length ? bits.join(' · ') : 'Mặc định';
}

/* ---- 1.9.15 profile PIN gate (UI lock; desktop has no
 * biometric prompt, PIN only -- stated in the modal) ---- */
function profileOfAcc(a) {
  return profilesList().find((pr) => pr.id === (a && a.profileId));
}
async function openAccountFlow(slot) {
  const a = accBySlot(slot);
  const pr = a && profileOfAcc(a);
  if (pr && pr.pinSet && pr.pinLocked) {
    const ok = await pinUnlockFlow(pr);
    if (!ok) return;
  }
  activeApp = null;
  const r = await window.api.openAccount(slot);
  if (r && r.pinRequired) {
    const pr2 = profilesList().find((x) => x.id === r.profileId);
    if (pr2 && await pinUnlockFlow(pr2)) {
      await window.api.openAccount(slot);
    }
  }
}
function pinUnlockFlow(pr) {
  return new Promise((resolve) => {
    const m = modal(`<h2>Hồ sơ đang khoá — ${esc(pr.name)}</h2>
      <p class="muted-text">Nhập PIN hồ sơ để mở. Máy tính không có
      vân tay/khuôn mặt trong app này nên chỉ dùng PIN.</p>
      <div class="field"><label>PIN (4–12 chữ số)</label>
      <input type="password" inputmode="numeric" id="pin-in"
        autocomplete="off"></div>
      <div class="modal-actions"><button class="btn" id="pin-no">Huỷ</button>
      <button class="btn primary" id="pin-yes">Mở khoá</button></div>`);
    const input = m.querySelector('#pin-in');
    input.focus();
    m.querySelector('#pin-no').onclick = () => {
      closeModal(); resolve(false);
    };
    const go = async () => {
      const r = await window.api.profileUnlock(pr.id, input.value);
      if (!r.ok) { toast(r.error, true); input.select(); return; }
      closeModal();
      await refreshState();
      resolve(true);
    };
    m.querySelector('#pin-yes').onclick = go;
    input.onkeydown = (e) => { if (e.key === 'Enter') go(); };
  });
}
function profilePinFlow(pr) {
  const m = modal(`<h2>Khoá PIN — ${esc(pr.name)}</h2>
    <p class="muted-text">${pr.pinSet
      ? 'Hồ sơ đang có PIN. Nhập PIN mới để đổi, hoặc để trống PIN mới để xoá khoá.'
      : 'Đặt PIN 4–12 chữ số. Mở tài khoản trong hồ sơ này sẽ hỏi PIN.'}
    PIN chỉ lưu dạng băm PBKDF2, không lưu PIN gốc.
    Máy tính không có vân tay/khuôn mặt trong app này.</p>
    ${pr.pinSet ? `<div class="field"><label>PIN hiện tại</label>
      <input type="password" inputmode="numeric" id="pp-cur"></div>` : ''}
    <div class="field"><label>PIN mới</label>
      <input type="password" inputmode="numeric" id="pp-new"></div>
    <div class="field"><label>Nhập lại PIN mới</label>
      <input type="password" inputmode="numeric" id="pp-new2"></div>
    <div class="modal-actions"><button class="btn" id="pp-no">Huỷ</button>
    <button class="btn primary" id="pp-yes">Lưu PIN</button></div>`);
  m.querySelector('#pp-no').onclick = () => profilesModal();
  m.querySelector('#pp-yes').onclick = async () => {
    const pin = m.querySelector('#pp-new').value.trim();
    if (pin && pin !== m.querySelector('#pp-new2').value.trim()) {
      toast('Hai lần nhập PIN chưa khớp.', true); return;
    }
    const cur = m.querySelector('#pp-cur')
      ? m.querySelector('#pp-cur').value : '';
    const r = await window.api.profilePinSet(pr.id, pin, cur);
    if (!r.ok) { toast(r.error, true); return; }
    await refreshState();
    toast(pin ? 'Đã đặt khoá PIN cho hồ sơ ' + pr.name
      : 'Đã xoá khoá PIN hồ sơ ' + pr.name);
    profilesModal();
  };
}
function profileWireguardFlow(pr) {
  const m = modal(`<h2>WireGuard — ${esc(pr.name)}</h2>
    <p class="muted-text">${esc(pr.wireguardStatus || '')}</p>
    ${pr.wireguardSet ? `<div class="job"><div class="job-meta">
      ${esc(pr.wireguardName || 'Cấu hình đã lưu')} ·
      ${esc(pr.wireguardSummary || '')}</div></div>` : ''}
    <div class="field"><label>Tên cấu hình</label>
      <input type="text" id="wg-name"
        value="${esc(pr.wireguardName || '')}"
        placeholder="Ví dụ: VPN văn phòng"></div>
    <div class="field"><label>Dán nội dung file .conf</label>
      <textarea id="wg-text" rows="8" spellcheck="false"
        placeholder="[Interface]&#10;PrivateKey = ...&#10;Address = 10.0.0.2/32&#10;&#10;[Peer]&#10;PublicKey = ...&#10;AllowedIPs = 0.0.0.0/0&#10;Endpoint = vpn.example.com:51820"></textarea></div>
    <div class="field"><label>Hoặc chọn file .conf</label>
      <input type="file" id="wg-file" accept=".conf,.txt"></div>
    <p class="muted-text">Cấu hình được kiểm tra rồi lưu mã hoá trên máy;
    khoá riêng không hiện lại trong giao diện.</p>
    <div class="modal-actions">
      ${pr.wireguardSet ? '<button class="btn" id="wg-export">Xuất .conf</button><button class="btn danger" id="wg-clear">Xoá cấu hình</button>' : ''}
      <button class="btn" id="wg-no">Đóng</button>
      <button class="btn primary" id="wg-yes">Lưu mã hoá</button></div>`);
  m.querySelector('#wg-no').onclick = () => profilesModal();
  const file = m.querySelector('#wg-file');
  file.onchange = async () => {
    const f = file.files && file.files[0];
    if (!f) return;
    m.querySelector('#wg-text').value = await f.text();
    if (!m.querySelector('#wg-name').value) {
      m.querySelector('#wg-name').value =
        f.name.replace(/\.conf$/i, '');
    }
  };
  m.querySelector('#wg-yes').onclick = async () => {
    const r = await window.api.profileWireguardSet(pr.id,
      m.querySelector('#wg-name').value,
      m.querySelector('#wg-text').value);
    if (!r.ok) { toast(r.error, true); return; }
    await refreshState();
    toast('Đã lưu cấu hình WireGuard mã hoá. ' + r.status);
    profilesModal();
  };
  const exp = m.querySelector('#wg-export');
  if (exp) exp.onclick = async () => {
    const r = await window.api.profileWireguardExport(pr.id);
    if (r.ok) toast('Đã xuất: ' + r.path + '. ' + r.status);
    else if (!r.canceled) toast(r.error, true);
  };
  const clr = m.querySelector('#wg-clear');
  if (clr) clr.onclick = async () => {
    const r = await window.api.profileWireguardSet(pr.id, '', '');
    if (!r.ok) { toast(r.error, true); return; }
    await refreshState();
    toast('Đã xoá cấu hình WireGuard của hồ sơ ' + pr.name);
    profilesModal();
  };
}
function burnFlow(slot) {
  const a = accBySlot(slot || (state && state.activeSlot));
  if (!a) { toast('Hãy mở một tài khoản trước.', true); return; }
  const m = modal(`<h2>Đốt dữ liệu — ${esc(a.name)}</h2>
    <p class="muted-text">Xoá thật khỏi phân vùng của tài khoản này.
    Xoá cookie có thể làm đăng xuất các trang trong tài khoản.
    Tab ẩn danh đóng lại cũng tự đốt sạch.</p>
    <div class="group">
      <div class="row-item"><span class="grow">Cookie</span>${switchHtml('burn-cookie', true)}</div>
      <div class="row-item"><span class="grow">Bộ nhớ đệm (cache)</span>${switchHtml('burn-cache', true)}</div>
      <div class="row-item"><span class="grow">Lịch sử/lưu trữ trang (localStorage, IndexedDB…)</span>${switchHtml('burn-history', true)}</div>
    </div>
    <div class="modal-actions"><button class="btn" id="burn-no">Huỷ</button>
    <button class="btn danger" id="burn-yes">Đốt ngay</button></div>`);
  m.querySelector('#burn-no').onclick = closeModal;
  m.querySelector('#burn-yes').onclick = async () => {
    const r = await window.api.burnData({ slot: a.slot,
      cookies: m.querySelector('#burn-cookie').checked,
      cache: m.querySelector('#burn-cache').checked,
      history: m.querySelector('#burn-history').checked });
    if (!r.ok) { toast(r.error, true); return; }
    closeModal();
    toast('Đã đốt dữ liệu đã chọn của ' + a.name);
  };
}
function profilesModal() {
  const profiles = profilesList();
  const counts = window.Profiles
    ? Profiles.accountCountByProfile(
        state.accounts.filter((a) => a.created), profiles) : {};
  const m = modal(`<h2>Hồ sơ</h2>
    <p class="muted-text">Hồ sơ chứa nhiều tài khoản; mỗi tài khoản mở nhiều thẻ.
    Tài khoản cùng hồ sơ dùng chung proxy/danh tính/riêng tư/chặn quảng cáo của hồ sơ,
    trừ khi tài khoản đặt Riêng. Xoá hồ sơ chỉ chuyển tài khoản về Mặc định, không xoá tài khoản.</p>
    ${profiles.map((pr) => `<div class="job">
      <div class="job-top"><div class="job-prompt">${esc(pr.name)}</div>
      <span class="badge">${counts[pr.id] || 0} tài khoản</span></div>
      <div class="job-meta">${esc(profileSandboxSummary(pr.sandbox))}
        ${pr.pinSet ? ' · PIN ' + (pr.pinLocked ? 'đang khoá' : 'đang mở') : ''}
        ${pr.wireguardSet ? ' · WireGuard: ' + esc(pr.wireguardSummary || 'đã lưu mã hoá') + ' (chưa kết nối)' : ''}</div>
      <div class="job-btns">
        <button data-act="sandbox" data-id="${esc(pr.id)}">${icon('shield')}<span>Sandbox hồ sơ</span></button>
        <button data-act="pin" data-id="${esc(pr.id)}">${icon('lock')}<span>Khoá PIN</span></button>
        ${pr.pinSet && !pr.pinLocked ? `<button data-act="lock" data-id="${esc(pr.id)}">${icon('lock')}<span>Khoá ngay</span></button>` : ''}
        <button data-act="wireguard" data-id="${esc(pr.id)}">${icon('key')}<span>WireGuard</span></button>
        <button data-act="rename" data-id="${esc(pr.id)}">${icon('edit')}<span>Đổi tên</span></button>
        ${pr.id !== 'default' ? `<button data-act="delete" data-id="${esc(pr.id)}">${icon('trash')}<span>Xoá hồ sơ</span></button>` : ''}
      </div></div>`).join('')}
    <div class="group"><div class="group-title">Tài khoản theo hồ sơ</div>
    ${state.accounts.filter((a) => a.created).map((a) => `
      <div class="row-item"><span class="grow">${esc(a.name)}
        <span class="sub" style="display:block">${esc(profileNameOf(a))} · Sandbox: ${a.settings && a.settings.sandboxOverride ? 'Riêng' : 'Theo hồ sơ'}</span></span>
        <select class="mini-select pf-move" data-slot="${a.slot}">
          ${profiles.map((pr) => `<option value="${esc(pr.id)}"${pr.id === a.profileId ? ' selected' : ''}>${esc(pr.name)}</option>`).join('')}
        </select></div>`).join('') || '<p class="muted-text">Chưa có tài khoản.</p>'}
    </div>
    <div class="field"><label>Tên hồ sơ mới</label>
      <input type="text" id="pf-new-name" placeholder="Ví dụ: Khách A"></div>
    <div class="modal-actions">
      <button class="btn" id="pf-close">Đóng</button>
      <button class="btn primary" id="pf-create">Tạo hồ sơ</button>
    </div>`);
  m.querySelector('#pf-close').onclick = closeModal;
  m.querySelector('#pf-create').onclick = async () => {
    const r = await window.api.profileCreate(
      m.querySelector('#pf-new-name').value);
    if (!r.ok) { toast(r.error, true); return; }
    await refreshState();
    profilesModal();
  };
  m.querySelectorAll('.pf-move').forEach((sel) => {
    sel.onchange = async () => {
      const r = await window.api.profileMoveAccount(
        Number(sel.dataset.slot), sel.value);
      if (!r.ok) { toast(r.error, true); return; }
      await refreshState();
      toast('Đã chuyển tài khoản sang hồ sơ ' + profileNameOf(
        accBySlot(Number(sel.dataset.slot))));
      profilesModal();
    };
  });
  m.querySelectorAll('[data-act]').forEach((b) => {
    b.onclick = async () => {
      const pr = profilesList().find((x) => x.id === b.dataset.id);
      if (!pr) return;
      if (b.dataset.act === 'rename') {
        const mm = modal(`<h2>Đổi tên hồ sơ</h2>
          <div class="field"><label>Tên hồ sơ</label>
          <input type="text" id="pf-rn" value="${esc(pr.name)}"></div>
          <div class="modal-actions"><button class="btn" id="pf-rn-no">Huỷ</button>
          <button class="btn primary" id="pf-rn-yes">Lưu</button></div>`);
        mm.querySelector('#pf-rn-no').onclick = () => profilesModal();
        mm.querySelector('#pf-rn-yes').onclick = async () => {
          const r = await window.api.profileRename(pr.id,
            mm.querySelector('#pf-rn').value);
          if (!r.ok) { toast(r.error, true); return; }
          await refreshState(); profilesModal();
        };
      } else if (b.dataset.act === 'delete') {
        const ok = await confirmModal('Xoá hồ sơ?',
          'Xoá hồ sơ <b>' + esc(pr.name) + '</b>? Tài khoản trong hồ sơ '
          + 'chuyển về Mặc định, không tài khoản nào bị xoá.', 'Xoá hồ sơ', true);
        if (!ok) { profilesModal(); return; }
        const r = await window.api.profileDelete(pr.id);
        if (!r.ok) { toast(r.error, true); return; }
        await refreshState();
        toast('Đã xoá hồ sơ, chuyển ' + (r.moved || 0)
          + ' tài khoản về Mặc định');
        profilesModal();
      } else if (b.dataset.act === 'sandbox') {
        profileSandboxModal(pr);
      } else if (b.dataset.act === 'pin') {
        profilePinFlow(pr);
      } else if (b.dataset.act === 'lock') {
        await window.api.profileLock(pr.id);
        await refreshState();
        toast('Đã khoá hồ sơ ' + pr.name);
        profilesModal();
      } else if (b.dataset.act === 'wireguard') {
        profileWireguardFlow(pr);
      }
    };
  });
}
function profileSandboxModal(pr) {
  const sb = window.Sandbox
    ? Sandbox.normalizeSandbox(pr.sandbox) : pr.sandbox;
  const presets = window.Sandbox ? Sandbox.UA_PRESETS : [];
  const zones = window.Sandbox ? Sandbox.TIMEZONES : [''];
  const row = (id, label, on) =>
    `<div class="row-item"><span class="grow">${label}</span>${switchHtml(id, on)}</div>`;
  let uaPreset = sb.uaPreset;
  const m = modal(`<h2>Sandbox hồ sơ — ${esc(pr.name)}</h2>
    <p class="muted-text">Áp cho mọi tài khoản Theo hồ sơ trong hồ sơ này.
    Tài khoản đặt Riêng giữ cấu hình riêng.</p>
    <div class="segmented">${presets.map((u) =>
      `<button type="button" class="sb-ua${sb.uaPreset === u.id ? ' on' : ''}" data-v="${u.id}">${u.label}</button>`).join('')}</div>
    ${row('pf-desktop', 'Trang desktop', sb.desktopSite)}
    ${row('pf-proxy-on', 'Proxy của hồ sơ', sb.proxy.enabled)}
    <div class="sb-grid">
      <label class="sb-field">Loại proxy<select id="pf-proxy-type">${['http', 'https', 'socks5'].map((t) =>
        `<option value="${t}"${sb.proxy.type === t ? ' selected' : ''}>${t.toUpperCase()}</option>`).join('')}</select></label>
      <label class="sb-field">Port<input type="number" id="pf-proxy-port" min="1" max="65535" value="${sb.proxy.port || ''}"></label>
      <label class="sb-field wide">Host proxy<input type="text" id="pf-proxy-host" value="${esc(sb.proxy.host)}" autocomplete="off"></label>
      <label class="sb-field">Tên đăng nhập proxy<input type="text" id="pf-proxy-user" value="${esc(sb.proxy.username)}" autocomplete="off"></label>
      <label class="sb-field">Mật khẩu proxy<input type="password" id="pf-proxy-pass" value="${esc(sb.proxy.password)}" autocomplete="off"></label>
      <label class="sb-field wide">Múi giờ<select id="pf-tz">${zones.map((z) =>
        `<option value="${esc(z)}"${sb.timezone === z ? ' selected' : ''}>${z || 'Mặc định của máy'}</option>`).join('')}</select></label>
    </div>
    ${row('pf-block3p', 'Chặn cookie bên thứ ba', sb.blockThirdPartyCookies)}
    ${row('pf-webrtc', 'Ẩn IP qua WebRTC', sb.hideWebrtcIp)}
    ${row('pf-dnt', 'Do Not Track (DNT)', sb.dnt)}
    ${row('pf-gpc', 'Global Privacy Control', sb.gpc)}
    ${row('pf-adblock', 'Chặn quảng cáo / theo dõi (EasyList)', sb.adblock)}
    <div class="sb-grid">
      <label class="sb-field wide">Trang được miễn chặn (allowlist, cách nhau dấu phẩy)
        <input type="text" id="pf-ad-allow" value="${esc(sb.adblockAllowlist || '')}" placeholder="example.com, news.example.vn" autocomplete="off"></label>
      <label class="sb-field wide">URL cập nhật danh sách EasyList (https, tuỳ chọn)
        <input type="text" id="pf-ad-url" value="${esc(sb.adblockUpdateUrl || '')}" placeholder="https://easylist.to/easylist/easylist.txt" autocomplete="off"></label>
    </div>
    ${row('pf-dark', 'Trang tối', sb.darkPages)}
    ${row('pf-noimg', 'Không tải ảnh', sb.noImages)}
    <div class="modal-actions"><button class="btn" id="pf-sb-no">Huỷ</button>
    <button class="btn primary" id="pf-sb-yes">Lưu sandbox hồ sơ</button></div>`);
  m.querySelectorAll('.sb-ua').forEach((b) => b.onclick = () => {
    uaPreset = b.dataset.v;
    m.querySelectorAll('.sb-ua').forEach((x) =>
      x.classList.toggle('on', x === b));
  });
  m.querySelector('#pf-sb-no').onclick = () => profilesModal();
  m.querySelector('#pf-sb-yes').onclick = async () => {
    const cfg = { uaPreset,
      desktopSite: m.querySelector('#pf-desktop').checked,
      proxy: { enabled: m.querySelector('#pf-proxy-on').checked,
        type: m.querySelector('#pf-proxy-type').value,
        host: m.querySelector('#pf-proxy-host').value.trim(),
        port: Number(m.querySelector('#pf-proxy-port').value) || 0,
        username: m.querySelector('#pf-proxy-user').value,
        password: m.querySelector('#pf-proxy-pass').value },
      blockThirdPartyCookies: m.querySelector('#pf-block3p').checked,
      hideWebrtcIp: m.querySelector('#pf-webrtc').checked,
      dnt: m.querySelector('#pf-dnt').checked,
      gpc: m.querySelector('#pf-gpc').checked,
      timezone: m.querySelector('#pf-tz').value,
      adblock: m.querySelector('#pf-adblock').checked,
      adblockAllowlist: m.querySelector('#pf-ad-allow').value.trim(),
      adblockUpdateUrl: m.querySelector('#pf-ad-url').value.trim(),
      darkPages: m.querySelector('#pf-dark').checked,
      noImages: m.querySelector('#pf-noimg').checked };
    const r = await window.api.profileSetSandbox(pr.id, cfg);
    if (!r.ok) { toast(r.error, true); return; }
    await refreshState();
    toast('Đã lưu sandbox hồ sơ ' + pr.name);
    profilesModal();
  };
}
function accountMenu(x, y, a) {
  const diag = tokenDiagText(a.slot);
  showMenu(x, y, [
    ['Mở', () => openAccountFlow(a.slot), '', 'external'],
    ['Thêm tài khoản', () => createAccountFlow(), '', 'plus'],
    '-',
    ['Làm mới % token', () => refreshTokenUsage(a.slot, false), '', 'refresh'],
    ...(diag ? [['Token: ' + diag,
      () => toast('Token ' + a.name + ': ' + diag), '', 'info']] : []),
    ['Mở Usage (Cài đặt → Chung)', () => refreshTokenUsage(a.slot, true), '', 'settings'],
    ['Đổi tên', () => renameFlow(a), '', 'edit'],
    ['Hồ sơ: ' + profileNameOf(a) + ' — chuyển / quản lý', () => profilesModal(), '', 'users'],
    ['Cài đặt tài khoản', () => accountSettingsModal(a.slot), '', 'settings'],
    ['Lịch gửi việc', () => jobsModal(a.slot), '', 'clock'],
    '-',
    ...(sleepModeOf(a) !== 0
      ? [['Đánh thức tài khoản', async () => {
          await window.api.updateAccount(a.slot, { sleepMode: 0 });
          toast('Đã đánh thức ' + a.name);
        }, '', 'power']]
      : [['Ngủ đông hiện xám', async () => {
          await window.api.updateAccount(a.slot, { sleepMode: 1 });
          toast(a.name + ' ngủ đông hiện xám — vẫn đăng nhập');
        }, '', 'power'],
        ['Ngủ đông ẩn', async () => {
          await window.api.updateAccount(a.slot, { sleepMode: 2 });
          toast(a.name + ' ngủ đông ẩn — vẫn đăng nhập, đánh thức trong Dashboard/Cài đặt');
        }, '', 'power']]),
    ['Đóng tài khoản', () => window.api.closeAccount(a.slot), '', 'power'],
    ['Xoá tài khoản', () => deleteAccountFlow(a), 'danger', 'trash'],
  ]);
}
document.addEventListener('click', (e) => {
  if (!e.target.closest('#ctx-menu')) {
    $('#ctx-menu').classList.add('hidden');
    if (!$('#modal-root').innerHTML) setOverlay(false);
  }
});
document.addEventListener('mousedown', (e) => {
  if (e.target.closest('#panel, #btn-menu, #btn-dashboard, #ctx-menu, ' +
      '#modal-root, #find-bar, #connector-overlay, .tab-rename, .dd-menu, .dd-wrap')) return;
  if (activePanel !== 'closed' ||
      !$('#find-bar').classList.contains('hidden')) closeDrawers();
}, true);

/* ---- Modal helpers ---- */
function setOverlay(_open) { /* DOM overlays sit above webviews by z-index. */ }
function modal(html) {
  setOverlay(true);
  const root = $('#modal-root');
  root.innerHTML = `<div class="modal-bg"><div class="modal">${html}</div></div>`;
  const bg = root.firstElementChild;
  bg.addEventListener('mousedown', (e) => { if (e.target === bg) closeModal(); });
  return bg.querySelector('.modal');
}
function closeModal() { const r = $('#modal-root'); r.innerHTML = ''; delete r.dataset.confirm; setOverlay(false); reportBounds(); }
function confirmModal(title, body, okLabel, danger) {
  return new Promise((resolve) => {
    $('#modal-root').dataset.confirm = '1';
    const m = modal(`<h2>${esc(title)}</h2><p class="muted-text confirm-text">${body}</p>
      <div class="modal-actions"><button class="btn" id="cf-no">Huỷ</button>
      <button class="btn ${danger ? 'danger' : 'primary'}" id="cf-yes">${esc(okLabel)}</button></div>`);
    m.querySelector('#cf-no').onclick = () => { closeModal(); resolve(false); };
    m.querySelector('#cf-yes').onclick = () => { closeModal(); resolve(true); };
  });
}
const switchHtml = (id, on) =>
  `<label class="switch"><input type="checkbox" id="${id}" ${on ? 'checked' : ''}><span></span></label>`;

function createAccountFlow() {
  const free = state.accounts.find((a) => !a.created) ||
    { slot: Math.max(0, ...state.accounts.map((a) => a.slot)) + 1 };
  const m = modal(`<h2>Thêm tài khoản</h2>
    <div class="field"><label>Tên tài khoản</label>
    <input type="text" id="new-name" value="Muse ${state.accounts.filter((a) => a.created).length + 1}"></div>
    <div class="field"><label>Hồ sơ</label>
    <select id="new-profile">${profilesList().map((pr) =>
      `<option value="${esc(pr.id)}">${esc(pr.name)}</option>`).join('')}</select></div>
    <div class="modal-actions"><button class="btn" id="cn-no">Huỷ</button>
    <button class="btn primary" id="cn-yes">Tạo & đăng nhập</button></div>`);
  const input = m.querySelector('#new-name');
  input.focus(); input.select();
  m.querySelector('#cn-no').onclick = closeModal;
  const go = async () => {
    const tapAt = performance.now();
    closeModal(); // screen reacts now; init continues async
    await window.api.createAccount(free.slot, input.value,
      (m.querySelector('#new-profile') || {}).value);
    console.info('[add-account] tap->created ms='
      + Math.round(performance.now() - tapAt));
  };
  m.querySelector('#cn-yes').onclick = go;
  input.onkeydown = (e) => { if (e.key === 'Enter') go(); };
}
function renameFlow(a) {
  const m = modal(`<h2>Đổi tên</h2>
    <div class="field"><label>Tên tài khoản</label>
    <input type="text" id="rn-name" value="${esc(a.name)}"></div>
    <div class="modal-actions"><button class="btn" id="rn-no">Huỷ</button>
    <button class="btn primary" id="rn-yes">Lưu</button></div>`);
  const input = m.querySelector('#rn-name');
  input.focus(); input.select();
  m.querySelector('#rn-no').onclick = closeModal;
  const go = async () => {
    await window.api.updateAccount(a.slot, { name: input.value });
    closeModal();
  };
  m.querySelector('#rn-yes').onclick = go;
  input.onkeydown = (e) => { if (e.key === 'Enter') go(); };
}
async function deleteAccountFlow(a) {
  const ok = await confirmModal('Xoá tài khoản?',
    `Xoá <b>${esc(a.name)}</b> cùng phiên đăng nhập, lịch gửi việc và quyền kết nối? Không thể hoàn tác.`,
    'Xoá tài khoản', true);
  if (ok) {
    await window.api.deleteAccount(a.slot);
    state = await window.api.getState();
    renderStrip();
    renderPanel();
    toast('Đã xoá tài khoản ' + a.name);
  }
}

/* ---- Per-account settings ---- */
/* 1.9.12 Danh tính & sandbox: identity/proxy/privacy/blocker/
 * page tools for THIS account only. Config shape + validation
 * come from sandbox.js (window.Sandbox), shared with main. */
function sandboxOfAcc(a) {
  return window.Sandbox
    ? (window.Profiles
        ? Profiles.effectiveSandbox(a, state && state.profiles)
        : Sandbox.normalizeSandbox(a.settings && a.settings.sandbox))
    : { uaPreset: 'default', desktopSite: true,
        proxy: { enabled: false, type: 'http', host: '', port: 0,
          username: '', password: '' },
        blockThirdPartyCookies: false, hideWebrtcIp: false,
        dnt: false, gpc: false, timezone: '', adblock: false,
        darkPages: false, noImages: false };
}
function sandboxGroupHtml(a) {
  const sb = sandboxOfAcc(a);
  const presets = window.Sandbox ? Sandbox.UA_PRESETS : [];
  const zones = window.Sandbox ? Sandbox.TIMEZONES : [''];
  const row = (id, label, sub, on) =>
    `<div class="row-item"><span class="grow">${label}` +
    (sub ? `<span class="sub" style="display:block">${sub}</span>` : '') +
    `</span>${switchHtml(id, on)}</div>`;
  return `
    <div class="group">
      <div class="group-title">Danh tính &amp; sandbox</div>
      <div class="row-item"><span class="grow">Hồ sơ: ${esc(profileNameOf(a))}<span class="sub" style="display:block">Sandbox đang áp: ${a.settings && a.settings.sandboxOverride ? 'Riêng' : 'Theo hồ sơ'} · mỗi tài khoản vẫn giữ đăng nhập/cookie riêng</span></span></div>
      <div class="segmented">
        <button type="button" class="sb-source${!(a.settings && a.settings.sandboxOverride) ? ' on' : ''}" data-v="profile">Theo hồ sơ</button>
        <button type="button" class="sb-source${a.settings && a.settings.sandboxOverride ? ' on' : ''}" data-v="own">Riêng</button>
      </div>
      <div class="row-item"><span class="grow">Theo hồ sơ = dùng proxy/danh tính của hồ sơ, sửa ở Menu → Hồ sơ. Riêng = các mục dưới chỉ áp cho tài khoản này.</span></div>
      <div class="segmented">${presets.map((u) =>
        `<button type="button" class="sb-ua${sb.uaPreset === u.id ? ' on' : ''}" data-v="${u.id}">${u.label}</button>`).join('')}</div>
      ${row('sb-desktop', 'Trang desktop', 'Tắt = giả lập điện thoại, trang hiện bản di động', sb.desktopSite)}
      ${row('sb-proxy-on', 'Proxy riêng', 'Đi qua proxy chỉ cho tài khoản này', sb.proxy.enabled)}
      <div class="sb-grid">
        <label class="sb-field">Loại proxy<select id="sb-proxy-type">${['http', 'https', 'socks5'].map((t) =>
          `<option value="${t}"${sb.proxy.type === t ? ' selected' : ''}>${t.toUpperCase()}</option>`).join('')}</select></label>
        <label class="sb-field">Port<input type="number" id="sb-proxy-port" min="1" max="65535" value="${sb.proxy.port || ''}" placeholder="8080"></label>
        <label class="sb-field wide">Host proxy<input type="text" id="sb-proxy-host" value="${esc(sb.proxy.host)}" placeholder="proxy.example.com hoặc 1.2.3.4" autocomplete="off"></label>
        <label class="sb-field">Tên đăng nhập proxy<input type="text" id="sb-proxy-user" value="${esc(sb.proxy.username)}" autocomplete="off"></label>
        <label class="sb-field">Mật khẩu proxy<input type="password" id="sb-proxy-pass" value="${esc(sb.proxy.password)}" autocomplete="off"></label>
        <label class="sb-field wide">Múi giờ trang web<select id="sb-tz">${zones.map((z) =>
          `<option value="${esc(z)}"${sb.timezone === z ? ' selected' : ''}>${z || 'Mặc định của máy'}</option>`).join('')}</select></label>
      </div>
      ${row('sb-block3p', 'Chặn cookie bên thứ ba', 'Trang khác không đặt/gửi cookie qua tài khoản này', sb.blockThirdPartyCookies)}
      ${row('sb-webrtc', 'Ẩn IP qua WebRTC', 'Chặn UDP không qua proxy để không lộ IP thật', sb.hideWebrtcIp)}
      ${row('sb-dnt', 'Do Not Track (DNT)', 'Gửi header DNT: 1', sb.dnt)}
      ${row('sb-gpc', 'Global Privacy Control', 'Gửi header Sec-GPC: 1', sb.gpc)}
      ${row('sb-adblock', 'Chặn quảng cáo / theo dõi (EasyList)',
        'Đã chặn <span class="sb-blocked">' + (a.sandboxBlocked || 0) +
        '</span> yêu cầu · ngoại lệ @@ đã cho qua ' +
        (a.adblockExceptions || 0) +
        ' · không chặn Muse/đăng nhập, không chặn cùng trang (first-party)',
        sb.adblock)}
      <div class="sb-grid">
        <label class="sb-field wide">Trang được miễn chặn (allowlist)
          <input type="text" id="sb-ad-allow" value="${esc(sb.adblockAllowlist || '')}" placeholder="example.com, news.example.vn" autocomplete="off"></label>
        <label class="sb-field wide">URL cập nhật EasyList (https, tuỳ chọn)
          <input type="text" id="sb-ad-url" value="${esc(sb.adblockUpdateUrl || '')}" placeholder="https://easylist.to/easylist/easylist.txt" autocomplete="off"></label>
      </div>
      ${row('sb-dark', 'Trang tối', 'Đảo màu trang web của tài khoản này', sb.darkPages)}
      ${row('sb-noimg', 'Không tải ảnh', 'Ảnh ngoài Muse bị chặn, tiết kiệm dữ liệu', sb.noImages)}
    </div>
    <div class="group">
      <div class="group-title">Công cụ trang</div>
      <div class="row-item"><span class="grow">Áp cho tab đang mở của tài khoản này</span></div>
      <div class="sb-tools">
        <button type="button" class="btn sb-tool" data-tool="reader">Chế độ đọc</button>
        <button type="button" class="btn sb-tool" data-tool="translate">Dịch sang tiếng Việt</button>
        <button type="button" class="btn sb-tool" data-tool="print">In trang</button>
        <button type="button" class="btn sb-tool" data-tool="pdf">Lưu PDF</button>
        <button type="button" class="btn sb-tool" data-tool="unlock-copy">Mở khoá sao chép</button>
        <button type="button" class="btn sb-tool" data-tool="editor">Chỉnh sửa trang (chỉ trên máy)</button>
        <button type="button" class="btn sb-tool" data-tool="editor-shot">Chụp trang đã sửa</button>
      </div>
    </div>`;
}
function accountSettingsModal(slot) {
  const a = accBySlot(slot);
  const ad = a.settings.autoDownload;
  const jobs = state.jobs.filter((j) => j.slot === slot);
  const jobsOn = jobs.filter((j) => j.enabled).length;
  const chip = (v, label) => `<button class="chip ad-type ${ad.types.includes(v) ? 'on' : ''}" data-v="${v}">${label}</button>`;
  const seg = (v, label) => `<button class="aa-seg ${a.settings.autoApprove === v ? 'on' : ''}" data-v="${v}">${label}</button>`;
  const m = modal(`
    <div class="modal-head">
      ${avatarHtml(a, 'as-avatar')}
      <input type="text" id="as-name" value="${esc(a.name)}" aria-label="Tên tài khoản">
    </div>
    <div class="group">
      <div class="group-title">Màu avatar</div>
      <div class="colors" id="as-colors">
        ${COLORS.map((c) => `<button data-c="${c}" style="background:${c}" class="${c === a.color ? 'on' : ''}" aria-label="Màu"></button>`).join('')}
      </div>
    </div>
    <div class="group">
      <div class="group-title">Tự tải file Muse gửi</div>
      <div class="row-item"><span class="grow">Tự tải về máy</span>${switchHtml('ad-on', ad.on)}</div>
      <div class="chips">${chip('documents', 'Tài liệu')}${chip('images', 'Ảnh')}${chip('videos', 'Video')}${chip('audio', 'Âm thanh')}</div>
      <div class="row-item"><span class="grow">Chỉ tải file mới</span>${switchHtml('ad-onlynew', ad.onlyNew)}</div>
      <div class="row-item clickable" id="as-dl-logs"><span class="grow">Lịch sử tải</span><span class="chev">›</span></div>
    </div>
    <div class="group">
      <div class="group-title">Tự duyệt khi Muse hỏi</div>
      <div class="segmented">${seg('off', 'Tắt')}${seg('except-payment', 'Trừ thanh toán')}${seg('all', 'Tất cả')}</div>
      <div class="row-item"><span class="grow">Duyệt ngầm<span class="sub" style="display:block">Ẩn hộp duyệt, không che màn hình</span></span>${switchHtml('aa-silent', a.settings.autoApproveSilent === true)}</div>
      <div class="row-item clickable" id="as-aa-logs"><span class="grow">Lịch sử tự duyệt</span><span class="chev">›</span></div>
    </div>
    <div class="group">
      <div class="group-title">Lịch gửi việc</div>
      <div class="row-item clickable" id="as-jobs"><span class="grow">${jobs.length ? jobsOn + '/' + jobs.length + ' lịch đang bật' : 'Chưa có lịch'}</span><span class="chev">›</span></div>
    </div>
    <div class="group">
      <div class="group-title">Ngủ đông tài khoản</div>
      <div class="segmented">${[0, 1, 2].map((m) =>
        `<button type="button" class="sleep-seg${sleepModeOf(a) === m ? ' on' : ''}" data-v="${m}">${['Đang thức', 'Ngủ đông hiện xám', 'Ngủ đông ẩn'][m]}</button>`).join('')}</div>
      <div class="row-item"><span class="grow">Hiện xám: ở lại thanh tài khoản, xám toàn bộ. Ẩn: rời thanh tài khoản.<span class="sub" style="display:block">Cả hai tắt chạy nền, vẫn đăng nhập như cũ; đánh thức dùng tiếp, không đăng nhập lại</span></span></div>
    </div>
    ${sandboxGroupHtml(a)}
    <div class="group">
      <div class="group-title">Chạy nền</div>
      <div class="row-item"><span class="grow">Giữ tài khoản luôn mở sẵn</span>${switchHtml('as-keep', a.settings.keepAlive)}</div>
    </div>
    <div class="modal-actions">
      <button class="btn" id="as-no">Đóng</button>
      <button class="btn primary" id="as-yes">Lưu</button>
    </div>`);
  let color = a.color;
  let approve = a.settings.autoApprove;
  m.querySelectorAll('#as-colors button').forEach((b) => b.onclick = () => {
    color = b.dataset.c;
    const av = m.querySelector('#as-avatar');
    av.style.background = color;
    av.style.setProperty('--ring-color', color);
    m.querySelectorAll('#as-colors button').forEach((x) => x.classList.toggle('on', x === b));
  });
  m.querySelectorAll('.ad-type').forEach((b) => b.onclick = () => b.classList.toggle('on'));
  m.querySelectorAll('.aa-seg').forEach((b) => b.onclick = () => {
    approve = b.dataset.v;
    m.querySelectorAll('.aa-seg').forEach((x) => x.classList.toggle('on', x === b));
  });
  let sleepMode = sleepModeOf(a);
  m.querySelectorAll('.sleep-seg').forEach((b) => b.onclick = () => {
    sleepMode = Number(b.dataset.v);
    m.querySelectorAll('.sleep-seg').forEach((x) =>
      x.classList.toggle('on', x === b));
  });
  let uaPreset = sandboxOfAcc(a).uaPreset;
  let sandboxOverride = !!(a.settings && a.settings.sandboxOverride);
  m.querySelectorAll('.sb-source').forEach((b) => b.onclick = () => {
    sandboxOverride = b.dataset.v === 'own';
    m.querySelectorAll('.sb-source').forEach((x) =>
      x.classList.toggle('on', x === b));
  });
  m.querySelectorAll('.sb-ua').forEach((b) => b.onclick = () => {
    uaPreset = b.dataset.v;
    m.querySelectorAll('.sb-ua').forEach((x) =>
      x.classList.toggle('on', x === b));
  });
  m.querySelectorAll('.sb-tool').forEach((b) => b.onclick = async () => {
    const tool = b.dataset.tool;
    const r = await window.api.sandboxPageTool(slot, tool);
    if (!r || !r.ok) {
      if (r && !r.canceled) {
        toast((r && r.error) || 'Không chạy được công cụ.', true);
      }
      return;
    }
    if (tool === 'reader') {
      toast(r.state === 'off' ? 'Đã tắt chế độ đọc.'
        : 'Chế độ đọc — bấm lại để tắt.');
      closeModal();
    } else if (tool === 'pdf') {
      toast('Đã lưu PDF: ' + r.path);
    } else if (tool === 'unlock-copy') {
      toast('Đã mở khoá sao chép trên trang này.');
    } else if (tool === 'editor') {
      toast(r.label || 'Chỉnh sửa trang · chỉ trên máy bạn');
      closeModal();
    } else if (tool === 'editor-shot') {
      toast('Đã chụp + sao chép ảnh: ' + r.path);
    } else closeModal();
  });
  m.querySelector('#as-no').onclick = closeModal;
  m.querySelector('#as-dl-logs').onclick = () => logsModal('downloads', slot);
  m.querySelector('#as-aa-logs').onclick = () => logsModal('approve', slot);
  m.querySelector('#as-jobs').onclick = () => jobsModal(slot);
  m.querySelector('#as-yes').onclick = async () => {
    const sandboxCfg = {
      uaPreset,
      desktopSite: m.querySelector('#sb-desktop').checked,
      proxy: {
        enabled: m.querySelector('#sb-proxy-on').checked,
        type: m.querySelector('#sb-proxy-type').value,
        host: m.querySelector('#sb-proxy-host').value.trim(),
        port: Number(m.querySelector('#sb-proxy-port').value) || 0,
        username: m.querySelector('#sb-proxy-user').value,
        password: m.querySelector('#sb-proxy-pass').value,
      },
      blockThirdPartyCookies: m.querySelector('#sb-block3p').checked,
      hideWebrtcIp: m.querySelector('#sb-webrtc').checked,
      dnt: m.querySelector('#sb-dnt').checked,
      gpc: m.querySelector('#sb-gpc').checked,
      timezone: m.querySelector('#sb-tz').value,
      adblock: m.querySelector('#sb-adblock').checked,
      adblockAllowlist: m.querySelector('#sb-ad-allow').value.trim(),
      adblockUpdateUrl: m.querySelector('#sb-ad-url').value.trim(),
      darkPages: m.querySelector('#sb-dark').checked,
      noImages: m.querySelector('#sb-noimg').checked,
    };
    if (window.Sandbox) {
      const v = Sandbox.validateProxy(sandboxCfg.proxy);
      if (!v.ok) { toast(v.errors.join(' '), true); return; }
    }
    // Theo hồ sơ: sandbox edits save to the PROFILE (shared);
    // Riêng: they save to this account only.
    if (!sandboxOverride) {
      const pr = await window.api.profileSetSandbox(
        a.profileId || 'default', sandboxCfg);
      if (pr && pr.ok === false) {
        toast(pr.error || 'Không lưu được sandbox hồ sơ.', true);
        return;
      }
    }
    const r = await window.api.updateAccount(slot, {
      name: m.querySelector('#as-name').value,
      color,
      sleepMode,
      settings: {
        autoDownload: {
          on: m.querySelector('#ad-on').checked,
          onlyNew: m.querySelector('#ad-onlynew').checked,
          types: [...m.querySelectorAll('.ad-type.on')].map((x) => x.dataset.v),
        },
        autoApprove: approve,
        autoApproveSilent: m.querySelector('#aa-silent').checked,
        keepAlive: m.querySelector('#as-keep').checked,
        sandbox: sandboxCfg,
        sandboxOverride,
      },
    });
    if (r && r.ok === false) {
      toast(r.error || 'Không lưu được cài đặt.', true);
      return;
    }
    closeModal();
    toast('Đã lưu cài đặt ' + a.name);
  };
}
function logsModal(kind, slot) {
  const titles = { approve: 'Lịch sử tự duyệt', downloads: 'Lịch sử tải file', jobs: 'Lịch sử gửi việc', team: 'Nhật ký Đội Muse' };
  const rows = (state.logs[kind] || []).filter((l) => !slot || l.slot === slot);
  const render = (l) => {
    if (kind === 'approve') return `<b>${esc(l.account || '')}</b> — ${l.action === 'clicked' ? 'đã tự duyệt' : 'bỏ qua (thanh toán)'} “${esc(l.label)}”<br>${esc(l.snippet || '')}<br>${fmtTime(l.time)}`;
    if (kind === 'downloads') return `<b>${esc(l.account || '')}</b> — ${esc(l.filename)} (${esc(l.state)})<br>${fmtTime(l.time)}`;
    if (kind === 'team') return `<b>${esc(l.workflow || 'Đội Muse')}</b> — ${esc(l.detail || '')}<br>${fmtTime(l.time)}`;
    const st = { done: 'đã gửi', failed: 'thất bại', missed: 'đã lỡ', 'done-missing-attachments': 'đã gửi, thiếu file đính kèm' }[l.state] || l.state;
    return `<b>${esc(l.account || '')}</b> — ${esc(st)}${l.catchUp ? ' (chạy bù)' : ''}: ${esc(l.prompt)}<br>${fmtTime(l.scheduled)}${l.detail ? ' · ' + esc(l.detail) : ''}`;
  };
  const m = modal(`<h2>${titles[kind]}</h2>
    ${rows.length ? rows.map((l) => `<div class="log">${render(l)}</div>`).join('') : '<p class="muted-text">Chưa có mục nào.</p>'}
    <div class="modal-actions"><button class="btn" id="lg-clear">Xoá lịch sử</button>
    <button class="btn primary" id="lg-close">Đóng</button></div>`);
  m.querySelector('#lg-close').onclick = closeModal;
  m.querySelector('#lg-clear').onclick = async () => { await window.api.clearLogs(kind); closeModal(); };
}

/* ---- Scheduled jobs ---- */
const DAY_LABELS = ['CN', 'T2', 'T3', 'T4', 'T5', 'T6', 'T7'];
const fmtSize = (n) => n >= 1048576 ? (n / 1048576).toFixed(1) + ' MB'
  : n >= 1024 ? Math.round(n / 1024) + ' KB' : n + ' B';
const fmtDateTime = (t) => {
  const d = new Date(t);
  const p = (x) => String(x).padStart(2, '0');
  return `${p(d.getDate())}/${p(d.getMonth() + 1)}/${d.getFullYear()} ${p(d.getHours())}:${p(d.getMinutes())}`;
};
function jobMeta(j) {
  const rep = j.repeat === 'once' ? 'Một lần'
    : j.repeat === 'daily' ? 'Hằng ngày'
    : (j.days || []).slice().sort().map((d) => DAY_LABELS[d]).join(', ');
  const target = j.target === 'new' ? 'chat mới' : j.target === 'url' ? 'chat theo link' : 'chat đang mở';
  const att = (j.attachments || []).length ? ` · ${j.attachments.length} file đính kèm` : '';
  const when = j.enabled && j.nextRun ? 'Lần tới: ' + fmtDateTime(j.nextRun)
    : j.repeat === 'once' && j.date ? `Ngày ${j.date.split('-').reverse().join('/')} ${j.time}`
    : `${rep} ${j.time}`;
  return `${when} · ${rep} · ${target}${att}`;
}
function jobsModal(slot) {
  const a = accBySlot(slot);
  const jobs = state.jobs.filter((j) => j.slot === slot).slice().sort((x, y) => {
    const nx = x.enabled && x.nextRun ? new Date(x.nextRun).getTime() : Infinity;
    const ny = y.enabled && y.nextRun ? new Date(y.nextRun).getTime() : Infinity;
    return nx - ny;
  });
  const m = modal(`<h2>Lịch gửi việc — ${esc(a.name)}</h2>
    ${jobs.length ? jobs.map((j) => `<div class="job">
      <div class="job-top"><div class="job-prompt">${esc(j.prompt)}</div>
      ${switchHtml('', j.enabled).replace('id=""', `class="job-on" data-id="${j.id}"`)}</div>
      <div class="job-meta">${esc(jobMeta(j))}</div>
      <div class="job-btns">
        <button class="job-run" data-id="${j.id}">${icon('send')}<span>Gửi ngay</span></button>
        <button class="job-edit" data-id="${j.id}">${icon('edit')}<span>Sửa</span></button>
        <button class="job-dup" data-id="${j.id}">${icon('copy')}<span>Nhân bản</span></button>
        <button class="job-del" data-id="${j.id}">${icon('trash')}<span>Xoá</span></button>
      </div></div>`).join('') : '<div class="schedule-empty"><b>Chưa có lịch nào</b><span>Thêm lịch để tự gửi việc cho Muse theo giờ hẹn.</span></div>'}
    <div class="modal-actions">
      <button class="btn" id="jb-logs">Lịch sử</button>
      <button class="btn" id="jb-close">Đóng</button>
      <button class="btn primary" id="jb-add">Thêm lịch</button>
    </div>`);
  m.querySelector('#jb-close').onclick = closeModal;
  m.querySelector('#jb-logs').onclick = () => jobsLogsRefresh(slot);
  m.querySelector('#jb-add').onclick = () => jobEditModal(slot, null);
  m.querySelectorAll('.job-on').forEach((c) => c.onchange = async () => {
    const j = state.jobs.find((x) => x.id === c.dataset.id);
    await window.api.saveJob({ ...j, enabled: c.checked });
    jobsModal(slot);
  });
  m.querySelectorAll('.job-run').forEach((b) => b.onclick = async () => {
    closeModal();
    toast('Đang gửi việc cho ' + a.name + '…');
    await window.api.runJobNow(b.dataset.id);
  });
  m.querySelectorAll('.job-edit').forEach((b) => b.onclick = () =>
    jobEditModal(slot, state.jobs.find((x) => x.id === b.dataset.id)));
  m.querySelectorAll('.job-dup').forEach((b) => b.onclick = async () => {
    await window.api.duplicateJob(b.dataset.id);
    state = await window.api.getState();
    jobsModal(slot);
  });
  m.querySelectorAll('.job-del').forEach((b) => b.onclick = async () => {
    await window.api.deleteJob(b.dataset.id);
    state = await window.api.getState();
    jobsModal(slot);
  });
}
async function jobsLogsRefresh(slot) {
  state = await window.api.getState();
  logsModal('jobs', slot);
}
function jobEditModal(slot, job) {
  const now = new Date();
  const p2 = (x) => String(x).padStart(2, '0');
  const today = `${now.getFullYear()}-${p2(now.getMonth() + 1)}-${p2(now.getDate())}`;
  const j = job || { slot, prompt: '', time: p2(now.getHours()) + ':' + p2(now.getMinutes()),
    repeat: 'once', days: [1, 2, 3, 4, 5], date: today, target: 'new', url: '', enabled: true, attachments: [] };
  let attachments = (j.attachments || []).map((x) => ({ ...x }));
  const m = modal(`<h2>${job ? 'Sửa lịch' : 'Thêm lịch'} gửi việc</h2>
    <div class="field"><label>Việc gửi cho Muse</label>
    <textarea id="je-prompt" placeholder="Ví dụ: tổng hợp báo cáo tuần…">${esc(j.prompt)}</textarea></div>
    <div class="row date-time-row">
      <div class="field"><label>Ngày</label><input type="date" id="je-date" value="${esc(j.date || today)}"></div>
      <div class="field"><label>Giờ</label><input type="time" id="je-time" value="${esc(j.time)}"></div>
    </div>
    <div class="field"><label>Lặp lại</label><select id="je-repeat">
      <option value="once" ${j.repeat === 'once' ? 'selected' : ''}>Một lần</option>
      <option value="daily" ${j.repeat === 'daily' ? 'selected' : ''}>Hằng ngày</option>
      <option value="weekdays" ${j.repeat === 'weekdays' ? 'selected' : ''}>Theo thứ</option>
    </select></div>
    <div class="field" id="je-days-wrap"><label>Ngày trong tuần</label>
      <div class="days" id="je-days">${DAY_LABELS.map((d, i) =>
        `<button data-d="${i}" class="${(j.days || []).includes(i) ? 'on' : ''}">${d}</button>`).join('')}</div></div>
    <div class="field"><label>File/ảnh đính kèm</label>
      <div class="drop-zone" id="je-drop">Thêm file/ảnh — bấm để chọn, hoặc kéo thả vào đây</div>
      <div class="att-list" id="je-atts"></div>
      <div class="att-total" id="je-att-total"></div>
    </div>
    <div class="row">
      <div class="field"><label>Gửi vào</label><select id="je-target">
        <option value="new" ${j.target === 'new' ? 'selected' : ''}>Chat mới</option>
        <option value="current" ${j.target === 'current' ? 'selected' : ''}>Chat đang mở</option>
        <option value="url" ${j.target === 'url' ? 'selected' : ''}>Link chat</option>
      </select></div>
      <div class="field" id="je-url-wrap"><label>Link chat</label>
      <input type="text" id="je-url" value="${esc(j.url || '')}" placeholder="https://muse.ai/…"></div>
    </div>
    <div class="modal-actions form-actions-fixed"><button class="btn" id="je-no">Huỷ</button>
    <button class="btn primary" id="je-yes">Lưu</button></div>`);
  m.classList.add('job-edit-modal');
  const renderAtts = () => {
    const list = m.querySelector('#je-atts');
    list.innerHTML = attachments.map((att, i) => {
      const ext = (att.name.split('.').pop() || 'file').slice(0, 4);
      const thumb = att.thumb
        ? `<img src="${att.thumb}" alt="">`
        : `<span class="att-ext">${esc(ext)}</span>`;
      return `<div class="att">${thumb}
        <div class="att-info"><div class="att-name">${esc(att.name)}</div>
        <div class="att-size">${fmtSize(att.size || 0)}</div></div>
        <button class="att-remove" data-i="${i}" title="Bỏ file này" aria-label="Bỏ file">×</button></div>`;
    }).join('');
    const total = attachments.reduce((sum, x) => sum + (x.size || 0), 0);
    m.querySelector('#je-att-total').textContent = attachments.length
      ? `${attachments.length} file · tổng ${fmtSize(total)}` : '';
    list.querySelectorAll('.att-remove').forEach((b) => b.onclick = () => {
      attachments.splice(+b.dataset.i, 1);
      renderAtts();
    });
  };
  renderAtts();
  if (job && attachments.some((x) => x.stored && !x.thumb)) {
    window.api.attachmentThumbs(job.id).then((r) => {
      if (!r.ok) return;
      attachments.forEach((x) => { if (x.stored && r.thumbs[x.stored]) x.thumb = r.thumbs[x.stored]; });
      renderAtts();
    }).catch(() => {});
  }
  const addFiles = (files) => {
    for (const f of files || []) {
      if (!attachments.some((x) => x.sourcePath && x.sourcePath === f.sourcePath)) attachments.push(f);
    }
    renderAtts();
  };
  const drop = m.querySelector('#je-drop');
  drop.onclick = async () => {
    const r = await window.api.pickAttachments();
    if (r.ok) addFiles(r.files);
  };
  drop.ondragover = (e) => { e.preventDefault(); drop.classList.add('over'); };
  drop.ondragleave = () => drop.classList.remove('over');
  drop.ondrop = async (e) => {
    e.preventDefault();
    drop.classList.remove('over');
    const paths = [...e.dataTransfer.files].map((f) => window.api.pathForFile(f)).filter(Boolean);
    if (paths.length) {
      const r = await window.api.statFiles(paths);
      if (r.ok) addFiles(r.files);
    }
  };
  const sync = () => {
    m.querySelector('#je-days-wrap').style.display = m.querySelector('#je-repeat').value === 'weekdays' ? '' : 'none';
    m.querySelector('#je-url-wrap').style.display = m.querySelector('#je-target').value === 'url' ? '' : 'none';
  };
  m.querySelector('#je-repeat').onchange = sync;
  m.querySelector('#je-target').onchange = sync;
  sync();
  m.querySelectorAll('#je-days button').forEach((b) => b.onclick = () => b.classList.toggle('on'));
  m.querySelector('#je-no').onclick = () => jobsModal(slot);
  m.querySelector('#je-yes').onclick = async () => {
    const prompt = m.querySelector('#je-prompt').value.trim();
    if (!prompt && !attachments.length) return toast('Hãy nhập việc gửi cho Muse.', true);
    const repeat = m.querySelector('#je-repeat').value;
    const days = [...m.querySelectorAll('#je-days button.on')].map((b) => +b.dataset.d);
    if (repeat === 'weekdays' && !days.length) return toast('Hãy chọn ít nhất một ngày.', true);
    if (repeat === 'once' && !m.querySelector('#je-date').value) return toast('Hãy chọn ngày gửi.', true);
    await window.api.saveJob({
      ...j, slot, prompt,
      time: m.querySelector('#je-time').value || '08:00',
      repeat, days,
      date: m.querySelector('#je-date').value,
      target: m.querySelector('#je-target').value,
      url: m.querySelector('#je-url').value.trim(),
      attachments: attachments.map(({ thumb, ...rest }) => rest),
      enabled: true,
    });
    state = await window.api.getState();
    toast('Đã lưu lịch.');
    jobsModal(slot);
  };
}

/* ---- General settings / about ---- */
function settingsModal() {
  const s = state.settings;
  const m = modal(`<h2>Cài đặt chung</h2>
    <div class="group">
      <div class="group-title">Chuyển tài khoản</div>
      <div class="row-item"><span class="grow">Tài khoản giữ mở sẵn</span>
        <input type="number" id="st-warm" class="mini-input" min="1" max="50" value="${s.warmLimit || 3}"></div>
      <div class="row-item"><span class="grow">Kiểu thanh thu gọn</span>
        <select id="st-layout" class="mini-input">
        <option value="single" ${s.collapsedLayout !== 'grid' ? 'selected' : ''}>1 cột cuộn dọc</option>
        <option value="grid" ${s.collapsedLayout === 'grid' ? 'selected' : ''}>Lưới 2 cột</option>
        </select></div>
    </div>
    <div class="group">
      <div class="group-title">Chạy nền</div>
      <div class="row-item"><span class="grow">Đóng cửa sổ thu xuống khay</span>${switchHtml('st-tray', s.closeToTray)}</div>
      <div class="row-item"><span class="grow">Khởi động cùng Windows</span>${switchHtml('st-auto', s.autoStart)}</div>
      <div class="row-item"><span class="grow">Khởi động thu nhỏ xuống khay</span>${switchHtml('st-min', s.startMinimized)}</div>
    </div>
    <div class="group">
      <div class="group-title">Lịch sử</div>
      <div class="row-item clickable" id="st-log-approve"><span class="grow">Tự duyệt</span><span class="chev">›</span></div>
      <div class="row-item clickable" id="st-log-downloads"><span class="grow">Tải file</span><span class="chev">›</span></div>
      <div class="row-item clickable" id="st-log-jobs"><span class="grow">Gửi việc</span><span class="chev">›</span></div>
    </div>
    <div class="modal-actions"><button class="btn" id="st-no">Đóng</button>
    <button class="btn primary" id="st-yes">Lưu</button></div>`);
  m.querySelector('#st-no').onclick = closeModal;
  m.querySelector('#st-log-approve').onclick = () => logsModal('approve');
  m.querySelector('#st-log-downloads').onclick = () => logsModal('downloads');
  m.querySelector('#st-log-jobs').onclick = () => logsModal('jobs');
  m.querySelector('#st-yes').onclick = async () => {
    await window.api.saveSettings({
      warmLimit: Math.max(1, Math.min(50, +m.querySelector('#st-warm').value || 3)),
      collapsedLayout: m.querySelector('#st-layout').value,
      closeToTray: m.querySelector('#st-tray').checked,
      autoStart: m.querySelector('#st-auto').checked,
      startMinimized: m.querySelector('#st-min').checked,
    });
    closeModal();
    toast('Đã lưu cài đặt.');
  };
}
function aboutModal() {
  const repo = (state.settings && state.settings.updateRepo) || 'leha-os/MuseLEHA';
  const m = modal(`<div class="about">
    <div class="about-logo">${LOGO_MARK}</div>
    <h2>MuseLEHA</h2>
    <p class="about-desc">Không gian làm việc đa tài khoản Muse trên Android và Windows.</p>
    <ul class="about-features">
      <li>Quản lý tối đa 15 tài khoản độc lập</li>
      <li>Chuyển tài khoản nhanh, giữ phiên làm việc riêng</li>
      <li>Đội Muse phối hợp giao việc và kiểm chéo</li>
      <li>Tự duyệt, tự tải file và lịch gửi việc theo từng tài khoản</li>
    </ul>
    <div class="about-info">
      <div class="about-row"><span>Phiên bản</span><b>1.9.18</b></div>
      <div class="about-row"><span>Ngày phát hành</span><b>27/12/2026</b></div>
      <div class="about-row"><span>Phát triển bởi</span><b>Le Ha</b></div>
      <div class="about-row"><span>Copyright</span><b>© 2026 Le Ha</b></div>
      <div class="about-row"><span>Giấy phép</span><b>Apache License 2.0</b></div>
    </div>
    <div class="about-actions">
      <button class="btn" id="ab-github">${icon('external')}<span>GitHub</span></button>
      <button class="btn" id="ab-update">${icon('refresh')}<span>Kiểm tra cập nhật</span></button>
      <button class="btn primary btn-compact" id="ab-close">Đóng</button>
    </div>
    </div>`);
  m.classList.add('about-modal');
  m.querySelector('#ab-github').onclick = () =>
    openExternalUrl('https://github.com/leha-os/MuseLEHA/releases/latest');
  m.querySelector('#ab-update').onclick = () => checkForUpdate(repo);
  m.querySelector('#ab-close').onclick = closeModal;
}
/* ---- Backup / restore ---- */
function backupFlow() {
  const m = modal(`<h2>Sao lưu mã hoá</h2>
    <p class="muted-text">Sao lưu gồm hồ sơ, tài khoản, cài đặt, tab và
    cookie/session trong mọi phân vùng — khôi phục xong dùng tiếp,
    <b>không đăng nhập lại</b>. Vì file chứa phiên đăng nhập nên
    <b>bắt buộc mã hoá</b> (AES-256-GCM + mật khẩu). Giữ file và
    mật khẩu như giữ mật khẩu đăng nhập.</p>
    <div class="field"><label>Mật khẩu mã hoá</label><input type="password" id="bk-pw"></div>
    <div class="field"><label>Nhập lại mật khẩu</label><input type="password" id="bk-pw2"></div>
    <div class="modal-actions"><button class="btn" id="bk-no">Huỷ</button>
    <button class="btn primary" id="bk-yes">Sao lưu</button></div>`);
  m.querySelector('#bk-no').onclick = closeModal;
  m.querySelector('#bk-yes').onclick = async () => {
    let password = '';
    {
      password = m.querySelector('#bk-pw').value;
      if (password.length < 4) return toast('Mật khẩu ít nhất 4 ký tự.', true);
      if (password !== m.querySelector('#bk-pw2').value) return toast('Hai lần nhập mật khẩu chưa khớp.', true);
    }
    closeModal();
    toast('Đang sao lưu…');
    const r = await window.api.backup(password);
    if (r.ok) toast(`Đã sao lưu ${r.files} file (${(r.bytes / 1048576).toFixed(1)} MB): ${r.filePath}`);
    else if (!r.canceled) toast('Sao lưu thất bại: ' + r.error, true);
  };
}
async function restoreFlow() {
  const pick = await window.api.restorePick();
  if (!pick.ok) return;
  let password = '';
  if (pick.encrypted) {
    password = await new Promise((resolve) => {
      const m = modal(`<h2>Nhập mật khẩu</h2>
        <p class="muted-text">${esc(pick.fileName)}</p>
        <div class="field" style="margin-top:12px"><label>Mật khẩu</label><input type="password" id="rs-pw"></div>
        <div class="modal-actions"><button class="btn" id="rs-no">Huỷ</button>
        <button class="btn primary" id="rs-yes">Kiểm tra</button></div>`);
      m.querySelector('#rs-pw').focus();
      m.querySelector('#rs-no').onclick = () => { closeModal(); resolve(null); };
      m.querySelector('#rs-yes').onclick = () => { const v = m.querySelector('#rs-pw').value; closeModal(); resolve(v); };
    });
    if (password === null) { await window.api.restoreCancel(); return; }
  }
  toast('Đang kiểm tra file sao lưu…');
  const prep = await window.api.restorePrepare(password);
  if (!prep.ok) { toast('Không khôi phục được: ' + prep.error, true); await window.api.restoreCancel(); return; }
  const s = prep.summary;
  const ok = await confirmModal('Khôi phục sao lưu?',
    `Khôi phục <b>${s.accounts} tài khoản</b> từ bản sao lưu ${esc(s.createdAt || '')}? ` +
    `${esc(s.warning || '')} (${s.partitions || 0} file phân vùng) ` +
    'Dữ liệu hiện tại sẽ bị ghi đè.',
    'Khôi phục', true);
  if (!ok) { await window.api.restoreCancel(); return; }
  const r = await window.api.restoreApply();
  if (!r.ok) toast('Khôi phục thất bại: ' + r.error, true);
}


/* ---- Grouped menu panel (right drawer) ----
 * The panel is DOM beside the content area: opening it shrinks the
 * content shrinks beside it; the account webview is
 * resized by CSS only, never destroyed or reloaded. */
let activePanel = 'closed';
let panelPinned = false;
function updatePanelPin() {
  // Pinned = docked grid column: content shrinks beside it, no
  // overlay. Unpinned = overlay drawer over the page.
  document.body.classList.toggle('panel-pinned', panelPinned);
  const btn = $('#panel-pin'); if (!btn) return;
  btn.classList.toggle('pinned', panelPinned);
  btn.setAttribute('aria-pressed', String(panelPinned));
  btn.title = panelPinned ? 'Bỏ ghim panel' : 'Ghim panel';
  btn.setAttribute('aria-label', btn.title);
}
const PANEL_TITLES = {
  menu: 'Menu', connectors: 'Kết nối', team: 'Đội Muse phối hợp',
  jobs: 'Lịch gửi việc', downloads: 'Tải về', logs: 'Nhật ký', settings: 'Cài đặt',
  dashboard: 'Bảng điều khiển', library: 'Thư viện chung',
};
function setPanel(name) {
  activePanel = name;
  $('#panel').classList.toggle('hidden', name === 'closed');
  $('#btn-menu').classList.toggle('active', name === 'menu');
  const dash = $('#btn-dashboard');
  if (dash) dash.classList.toggle('active', name === 'dashboard');
  if (name !== 'closed') {
    $('#panel-title').textContent = PANEL_TITLES[name] || 'Menu';
    $('#panel-back').classList.toggle('hidden', name === 'menu');
    renderPanel();
  }
  reportBounds();
  setTimeout(reportBounds, 60);
  setTimeout(reportBounds, 250);
}
/* Clicking the same button again closes its panel. */
function togglePanel(name) {
  if (panelPinned && activePanel === name) return; // pinned stays open
  setPanel(activePanel === name ? 'closed' : name);
}
function closeDrawers() {
  $('#ctx-menu').classList.add('hidden');
  const fb = $('#find-bar');
  if (fb && !fb.classList.contains('hidden')) {
    fb.classList.add('hidden');
    window.api.nav('find:');
  }
  if (activePanel !== 'closed' && !panelPinned) setPanel('closed');
}
function menuRow(iconName, label, sub, id, cls) {
  // Compact one-line row: icon + short label, destination/context
  // as a small muted note on the same line (never a second line),
  // so the whole menu fits one page without scrolling.
  return `<button class="menu-row menu-compact${cls ? ' ' + cls : ''}" id="${id}">${icon(iconName)}
    <span class="menu-label">${esc(label)}</span>
    ${sub ? `<span class="sub-inline">${esc(sub)}</span>` : ''}
    <span class="chev">›</span></button>`;
}
function panelMenu(body, acc) {
  // Compact one-page menu: frequent first, grouped by purpose,
  // icon + short full-diacritics label (Inter), one line per row,
  // no duplicates, no function removed (browser-open lives only
  // in the toolbar; add-account lives here and in the right-click
  // menus since its chrome button was removed).
  const tokenSub = acc ? tokenTitle(acc) : '';
  body.innerHTML = `
    <div class="group"><div class="group-title">Thường dùng</div>
      ${menuRow('users', 'Đội Muse', 'Khung trao đổi chung', 'm-team')}
      ${menuRow('clock', 'Lịch gửi việc', acc ? acc.name : '', 'm-jobs')}
      ${menuRow('download', 'File đã tải', 'Downloads/MuseLEHA', 'm-downloads')}
      ${menuRow('plus', 'Thêm tài khoản', 'Tài khoản Muse mới', 'm-add-account')}
      ${menuRow('users', 'Hồ sơ', 'Nhóm tài khoản · sandbox chung', 'm-profiles')}
      ${menuRow('video', 'Tải media', 'Video · nhạc · ảnh · kênh TikTok', 'm-media')}
      ${menuRow('edit', 'Chỉnh sửa trang', 'Chỉ trên máy bạn, không gửi đi đâu', 'm-editor')}
      ${menuRow('eyeoff', 'Tab ẩn danh mới', 'Đóng tab là đốt sạch', 'm-incognito')}
      ${menuRow('flame', 'Đốt dữ liệu', 'Cookie · cache · lịch sử', 'm-burn')}
    </div>
    ${acc ? `<div class="group"><div class="group-title">Tài khoản đang mở</div>
      ${menuRow('refresh', 'Làm mới % token', tokenSub, 'm-token')}
      ${menuRow('shield', 'Tự tải file · Tự duyệt', acc.name, 'm-acc-settings')}
      ${menuRow('edit', 'Đổi tên tài khoản', acc.name, 'm-rename')}
      ${menuRow('trash', 'Xoá tài khoản đang mở', acc.name, 'm-delete', 'danger-row')}
    </div>` : ''}
    <div class="group"><div class="group-title">Dữ liệu</div>
      ${menuRow('archive', 'Sao lưu', 'Toàn bộ tài khoản', 'm-backup')}
      ${menuRow('restore', 'Khôi phục', 'Từ file sao lưu', 'm-restore')}
      ${menuRow('list', 'Nhật ký', 'Tự duyệt · Tải file · Gửi việc', 'm-logs')}
    </div>
    <div class="group"><div class="group-title">Hệ thống</div>
      ${menuRow('grid', 'Bảng điều khiển', 'Tổng quan tài khoản Muse', 'm-dashboard')}
      ${menuRow('settings', 'Cài đặt chung', 'Giao diện · Sao lưu tự động', 'm-settings')}
      ${menuRow('info', 'Giới thiệu', 'MuseLEHA Desktop ' + state.version, 'm-about')}
    </div>`;
  const on = (id, fn) => { const el = body.querySelector('#' + id); if (el) el.onclick = fn; };
  on('m-add-account', () => { setPanel('closed'); createAccountFlow(); });
  on('m-profiles', () => { setPanel('closed'); profilesModal(); });
  on('m-media', () => { setPanel('closed'); mediaModal(); });
  on('m-editor', async () => {
    setPanel('closed');
    if (!acc) { toast('Hãy mở một tài khoản trước.', true); return; }
    const r = await window.api.sandboxPageTool(acc.slot, 'editor');
    if (r && r.ok) toast(r.label);
    else toast((r && r.error) || 'Không mở được trình chỉnh sửa.', true);
  });
  on('m-incognito', () => { setPanel('closed'); newIncognitoTab(); });
  on('m-burn', () => { setPanel('closed'); burnFlow(); });
  on('m-team', () => {
    setPanel('closed');
    if (window.__toggleTeamDrawer) window.__toggleTeamDrawer(true);
  });
  on('m-jobs', () => { if (acc) setPanel('jobs'); else toast('Hãy thêm tài khoản trước.', true); });
  on('m-downloads', () => setPanel('downloads'));
  on('m-token', () => { if (acc) refreshTokenUsage(acc.slot, false); });
  on('m-acc-settings', () => {
    if (acc) accountSettingsModal(acc.slot); else toast('Hãy thêm tài khoản trước.', true);
  });
  on('m-rename', () => { if (acc) renameFlow(acc); });
  on('m-backup', backupFlow);
  on('m-restore', restoreFlow);
  on('m-logs', () => setPanel('logs'));
  on('m-dashboard', () => setPanel('dashboard'));
  on('m-settings', () => setPanel('settings'));
  on('m-delete', () => { if (acc) deleteAccountFlow(acc); });
  on('m-about', aboutModal);
}

function accountOptions(selected, includeHa) {
  let html = includeHa
    ? `<option value="0" ${!selected ? 'selected' : ''}>Tự duyệt</option>` : '';
  for (const a of state.accounts) {
    if (!a.created) continue;
    html += `<option value="${a.slot}" ${a.slot === selected ? 'selected' : ''}>${esc(a.name)}</option>`;
  }
  return html;
}
const accountName = (slot) => {
  const a = accBySlot(slot);
  return a && a.name ? a.name : 'Tài khoản ' + slot;
};
const connectorName = (id) => {
  const c = (state.connectors || []).find((x) => x.id === id);
  return c ? c.name : id;
};

function panelConnectors(body) {
  const created = state.accounts.filter((a) => a.created);
  const pending = (state.connectorRequests || []).filter((r) => r.status === 'pending');
  const grants = (state.connectorGrants || []).filter((g) => g.active);
  body.innerHTML = `
    <div class="group"><div class="group-title">Muse chính duyệt</div>
      <div class="row-item"><span class="grow">Người duyệt yêu cầu</span>
        <select id="cn-approver" class="mini-select">${accountOptions(state.mainApproverSlot, true)}</select>
      </div>
    </div>
    <div class="group"><div class="group-title">Thêm kết nối</div>
      <div class="panel-form">
        <label class="form-label" for="cn-preset">Dịch vụ</label>
        <select id="cn-preset">
          ${(state.connectorPresets || []).map((p) =>
            `<option value="${p.id}">${esc(p.name)}${p.sensitive ? ' · Nhạy cảm' : ''}</option>`).join('')}
          <option value="">Tự nhập…</option>
        </select>
        <label class="form-label" for="cn-name">Tên kết nối</label>
        <input type="text" id="cn-name" placeholder="Ví dụ: Gmail">
        <label class="form-label" for="cn-url">Địa chỉ</label>
        <input type="text" id="cn-url" placeholder="Ví dụ: https://mail.google.com">
        <div class="row-item" style="padding:4px 0"><span class="grow">Nhạy cảm
          <span class="sub" style="display:block">Duyệt chặt, mặc định 15 phút</span></span>
          ${switchHtml('cn-sensitive', false)}</div>
        <button class="btn primary" id="cn-add">${icon('plus')}<span>Thêm kết nối</span></button>
      </div>
    </div>
    ${(state.connectors || []).length ? state.connectors.map((c) => `
    <div class="job">
      <div class="job-top"><div class="job-prompt">${esc(c.name)}
        ${c.sensitive ? '<span class="badge danger">Nhạy cảm</span>' : ''}
        <span class="badge ${c.connected || c.hasSession ? 'ok' : ''}">${
          c.open ? 'Đang mở' : (c.connected || c.hasSession ? 'Đã kết nối' : 'Chưa kết nối')}</span></div></div>
      <div class="job-meta">${esc(c.url)}${c.note ? '<br>' + esc(c.note) : ''}</div>
      <div class="job-btns">
        <button class="cn-open" data-id="${c.id}">${icon('external')}<span>${c.connected ? 'Mở' : 'Đăng nhập'}</span></button>
        <button class="cn-mark" data-id="${c.id}">${icon('check')}<span>${c.connected ? 'Bỏ đánh dấu' : 'Đã đăng nhập'}</span></button>
        <button class="cn-edit" data-id="${c.id}">${icon('edit')}<span>Sửa URL</span></button>
        <button class="cn-del" data-id="${c.id}">${icon('trash')}<span>Xoá</span></button>
      </div>
    </div>`).join('') : '<p class="muted-text">Chưa có kết nối nào.</p>'}
    <div class="group"><div class="group-title">Xin quyền vào kết nối</div>
      <div class="panel-form">
        <label class="form-label" for="rq-connector">Kết nối</label>
        <select id="rq-connector">${(state.connectors || []).map((c) =>
          `<option value="${c.id}">${esc(c.name)}</option>`).join('')}</select>
        <label class="form-label" for="rq-slot">Tài khoản xin quyền</label>
        <select id="rq-slot">${accountOptions(state.activeSlot || (created[0] && created[0].slot), false)}</select>
        <label class="form-label" for="rq-task">Việc cần làm</label>
        <input type="text" id="rq-task" placeholder="Ví dụ: kiểm tra repo">
        <label class="form-label" for="rq-minutes">Thời hạn</label>
        <select id="rq-minutes">
          <option value="15">15 phút</option>
          <option value="60" selected>1 giờ</option>
          <option value="480">Phiên làm việc (8 giờ)</option>
        </select>
        <button class="btn primary" id="rq-send">${icon('key')}<span>Gửi yêu cầu duyệt</span></button>
      </div>
    </div>
    ${pending.length ? `<div class="group"><div class="group-title">Chờ duyệt (${pending.length})</div>
      ${pending.map((r) => `<div class="row-item"><span class="grow">
        <b>${esc(accountName(r.slot))}</b> xin vào <b>${esc(connectorName(r.connectorId))}</b>
        <span class="sub" style="display:block">${r.minutes} phút${r.task ? ' · ' + esc(r.task) : ''} · ${fmtTime(r.createdAt)}</span></span>
        <button class="btn primary mini rq-approve" data-id="${r.id}">${icon('check')}<span>Duyệt</span></button>
        <button class="btn mini rq-deny" data-id="${r.id}">${icon('x')}<span>Từ chối</span></button>
      </div>`).join('')}</div>` : ''}
    ${grants.length ? `<div class="group"><div class="group-title">Quyền đang còn hạn</div>
      ${grants.map((g) => `<div class="row-item"><span class="grow">
        <b>${esc(accountName(g.slot))}</b> → <b>${esc(connectorName(g.connectorId))}</b>
        <span class="sub" style="display:block">Hết hạn ${fmtTime(g.expiresAt)}${g.task ? ' · ' + esc(g.task) : ''}</span></span>
        <button class="btn mini gr-open" data-id="${g.connectorId}" data-slot="${g.slot}">${icon('external')}<span>Mở</span></button>
        <button class="btn mini gr-revoke" data-id="${g.id}">${icon('x')}<span>Thu hồi</span></button>
      </div>`).join('')}</div>` : ''}
    <div class="group"><div class="group-title">Nhật ký kết nối</div>
      ${(state.connectorAudit || []).length
        ? state.connectorAudit.slice(0, 30).map((a) =>
          `<div class="log">${esc(a.text)}<br>${fmtTime(a.time)}</div>`).join('')
        : '<div class="row-item"><span class="grow muted-text">Chưa có nhật ký nào.</span></div>'}
    </div>`;
  const presetSel = body.querySelector('#cn-preset');
  const syncPreset = () => {
    const p = (state.connectorPresets || []).find((x) => x.id === presetSel.value);
    body.querySelector('#cn-name').value = p ? p.name : '';
    body.querySelector('#cn-url').value = p ? p.url : '';
    body.querySelector('#cn-sensitive').checked = p ? !!p.sensitive : false;
  };
  presetSel.onchange = syncPreset;
  syncPreset();
  body.querySelector('#cn-approver').onchange = async (e) => {
    await window.api.connectorSetApprover(+e.target.value);
    toast('Đã đặt người duyệt kết nối.');
  };
  body.querySelector('#cn-add').onclick = async () => {
    const r = await window.api.connectorAdd({
      presetId: presetSel.value,
      name: body.querySelector('#cn-name').value,
      url: body.querySelector('#cn-url').value,
      sensitive: body.querySelector('#cn-sensitive').checked,
    });
    if (!r.ok) return toast(r.error, true);
    state = await window.api.getState();
    renderPanel();
    toast('Đã thêm kết nối ' + r.connector.name + '. Bấm Đăng nhập để kết nối 1 lần.');
  };
  body.querySelectorAll('.cn-open').forEach((b) => b.onclick = async () => {
    const r = await window.api.connectorOpen(b.dataset.id, 0);
    if (r && r.ok && r.connector) openConnectorOverlay(r.connector);
    if (!r.ok) toast(r.error, true);
  });
  body.querySelectorAll('.cn-mark').forEach((b) => b.onclick = async () => {
    const c = state.connectors.find((x) => x.id === b.dataset.id);
    await window.api.connectorUpdate(b.dataset.id, { connected: !(c && c.connected) });
    state = await window.api.getState();
    renderPanel();
  });
  body.querySelectorAll('.cn-edit').forEach((b) => b.onclick = () => {
    const c = state.connectors.find((x) => x.id === b.dataset.id);
    const m = modal(`<h2>Sửa kết nối — ${esc(c.name)}</h2>
      <div class="field"><label>Tên</label><input type="text" id="ce-name" value="${esc(c.name)}"></div>
      <div class="field"><label>URL</label><input type="text" id="ce-url" value="${esc(c.url)}"></div>
      <div class="row-item"><span class="grow">Nhạy cảm</span>${switchHtml('ce-sensitive', c.sensitive)}</div>
      <div class="modal-actions"><button class="btn" id="ce-no">Huỷ</button>
      <button class="btn primary" id="ce-yes">${icon('check')}<span>Lưu</span></button></div>`);
    m.querySelector('#ce-no').onclick = closeModal;
    m.querySelector('#ce-yes').onclick = async () => {
      const r = await window.api.connectorUpdate(c.id, {
        name: m.querySelector('#ce-name').value,
        url: m.querySelector('#ce-url').value,
        sensitive: m.querySelector('#ce-sensitive').checked,
      });
      if (!r.ok) return toast(r.error, true);
      closeModal();
      state = await window.api.getState();
      renderPanel();
    };
  });
  body.querySelectorAll('.cn-del').forEach((b) => b.onclick = async () => {
    const c = state.connectors.find((x) => x.id === b.dataset.id);
    const ok = await confirmModal('Xoá kết nối?',
      `Xoá kết nối <b>${esc(c.name)}</b>?`,
      'Xoá hẳn', true);
    if (!ok) return;
    await window.api.connectorDelete(b.dataset.id);
    state = await window.api.getState();
    renderPanel();
    toast('Đã xoá kết nối ' + c.name);
  });
  const rqConnector = body.querySelector('#rq-connector');
  const syncRqMinutes = () => {
    const c = (state.connectors || []).find((x) => x.id === rqConnector.value);
    body.querySelector('#rq-minutes').value = c && c.sensitive ? '15' : '60';
  };
  rqConnector.onchange = syncRqMinutes;
  syncRqMinutes();
  body.querySelector('#rq-send').onclick = async () => {
    if (!(state.connectors || []).length) return toast('Hãy thêm kết nối trước.', true);
    if (!created.length) return toast('Hãy thêm tài khoản Muse trước.', true);
    const r = await window.api.connectorRequest({
      connectorId: body.querySelector('#rq-connector').value,
      slot: +body.querySelector('#rq-slot').value,
      task: body.querySelector('#rq-task').value,
      minutes: +body.querySelector('#rq-minutes').value,
    });
    if (!r.ok) return toast(r.error, true);
    state = await window.api.getState();
    renderPanel();
    toast('Đã gửi yêu cầu, chờ duyệt trong mục Kết nối.');
  };
  body.querySelectorAll('.rq-approve').forEach((b) => b.onclick = async () => {
    const r = await window.api.connectorDecide(b.dataset.id, true);
    if (!r.ok) return toast(r.error, true);
    state = await window.api.getState();
    renderPanel();
    toast('Đã duyệt, quyền có thời hạn và thu hồi được.');
  });
  body.querySelectorAll('.rq-deny').forEach((b) => b.onclick = async () => {
    await window.api.connectorDecide(b.dataset.id, false);
    state = await window.api.getState();
    renderPanel();
  });
  body.querySelectorAll('.gr-open').forEach((b) => b.onclick = async () => {
    const r = await window.api.connectorOpen(b.dataset.id, +b.dataset.slot);
    if (r && r.ok && r.connector) openConnectorOverlay(r.connector);
    if (!r.ok) toast(r.error, true);
  });
  body.querySelectorAll('.gr-revoke').forEach((b) => b.onclick = async () => {
    await window.api.connectorRevoke(b.dataset.id);
    state = await window.api.getState();
    renderPanel();
    toast('Đã thu hồi quyền.');
  });
}

function workflowForm(body, wf) {
  const created = state.accounts.filter((a) => a.created);
  const pick = (role, fallback) => accountOptions(
    wf ? wf.roles[role] : (created[fallback] ? created[fallback].slot : 0), false);
  body.innerHTML = `
    <div class="group"><div class="group-title">${wf ? 'Sửa quy trình' : 'Quy trình mới'}</div>
      <div class="panel-form">
        <label class="form-label" for="wf-name">Tên quy trình</label>
        <input type="text" id="wf-name" placeholder="Ví dụ: Làm báo cáo tuần" value="${esc(wf ? wf.name : '')}">
        <label class="form-label" for="wf-task">Việc cần phối hợp</label>
        <textarea id="wf-task" placeholder="Mô tả việc giao cho đội…">${esc(wf ? wf.task : '')}</textarea>
        <label class="form-label" for="wf-checklist">Checklist</label>
        <textarea id="wf-checklist" placeholder="Mỗi dòng một mục…">${
          esc(wf ? wf.checklist.join('\n') : '')}</textarea>
        <label class="form-label">File đầu vào (chuyển thẳng cho bước Làm)</label>
        <div id="wf-files" class="job-meta">${(wf && wf.inputFiles || []).map((f) => esc(f.name)).join(', ') || 'Chưa chọn file'}</div>
        <button class="btn" id="wf-pick-files">${icon('folder')}<span>Chọn file đầu vào</span></button>
        <label class="form-label">Phân chia file/module — Làm</label>
        <textarea id="wf-own-lam" placeholder="Mỗi dòng một file/module">${esc(wf && wf.ownership ? wf.ownership.lam : '')}</textarea>
        <label class="form-label">Phân chia file/module — Kiểm chéo</label>
        <textarea id="wf-own-kiem" placeholder="Mỗi dòng một file/module">${esc(wf && wf.ownership ? wf.ownership.kiem : '')}</textarea>
        <label class="form-label">Phân chia file/module — Chốt final</label>
        <textarea id="wf-own-chot" placeholder="Mỗi dòng một file/module">${esc(wf && wf.ownership ? wf.ownership.chot : '')}</textarea>
        <label class="form-label">Làm</label>
        <select id="wf-lam">${pick('lam', 0)}</select>
        <label class="form-label">Kiểm chéo</label>
        <select id="wf-kiem">${pick('kiem', 1)}</select>
        <label class="form-label">Chốt final</label>
        <select id="wf-chot">${pick('chot', 2)}</select>
        <div class="row">
          <div><label class="form-label">Số vòng kiểm</label>
            <input type="number" id="wf-rounds" min="1" max="5" value="${wf ? wf.rounds : 2}"></div>
          <div><label class="form-label">Cách nhau (phút)</label>
            <input type="number" id="wf-interval" min="1" max="240" value="${wf ? wf.intervalMinutes : 10}"></div>
        </div>
        <div class="row-item" style="padding:4px 0"><span class="grow">Chờ duyệt bước Chốt
          <span class="sub" style="display:block">Bước Chốt chỉ bật khi bạn bấm duyệt</span></span>
          ${switchHtml('wf-gate', wf ? wf.haGate : true)}</div>
        <div class="form-actions-fixed panel-actions">
        <button class="btn" id="wf-cancel">${icon('x')}<span>Huỷ</span></button>
        <button class="btn primary" id="wf-save">${icon('check')}<span>Lưu quy trình</span></button>
        </div>
      </div>
    </div>`;
  let wfInputFiles = (wf && wf.inputFiles) || [];
  body.querySelector('#wf-pick-files').onclick = async () => {
    const r = await window.api.pickAttachments();
    if (r.ok && r.files.length) {
      wfInputFiles = r.files.map((f) => ({ name: f.name, path: f.sourcePath, size: f.size }));
      body.querySelector('#wf-files').textContent = wfInputFiles.map((f) => f.name).join(', ');
    }
  };
  body.querySelector('#wf-cancel').onclick = () => renderPanel();
  body.querySelector('#wf-save').onclick = async () => {
    const r = await window.api.workflowSave({
      id: wf ? wf.id : '',
      name: body.querySelector('#wf-name').value,
      task: body.querySelector('#wf-task').value,
      checklist: body.querySelector('#wf-checklist').value,
      roles: {
        lam: +body.querySelector('#wf-lam').value,
        kiem: +body.querySelector('#wf-kiem').value,
        chot: +body.querySelector('#wf-chot').value,
      },
      inputFiles: wfInputFiles,
      ownership: {
        lam: body.querySelector('#wf-own-lam').value,
        kiem: body.querySelector('#wf-own-kiem').value,
        chot: body.querySelector('#wf-own-chot').value,
      },
      rounds: +body.querySelector('#wf-rounds').value,
      intervalMinutes: +body.querySelector('#wf-interval').value,
      haGate: body.querySelector('#wf-gate').checked,
    });
    if (!r.ok) return toast(r.error, true);
    state = await window.api.getState();
    renderPanel();
    toast('Đã lưu quy trình phối hợp.');
  };
}

function teamFmtSize(n) {
  if (!n) return '0 B';
  if (n < 1024) return n + ' B';
  if (n < 1048576) return (n / 1024).toFixed(1) + ' KB';
  return (n / 1048576).toFixed(1) + ' MB';
}
/* Compact Team stepper: Làm → Kiểm chéo → Chốt final on one row. */
function teamStepperHtml(currentStep, done) {
  const steps = [['lam', 'Làm'], ['kiem', 'Kiểm chéo'], ['chot', 'Chốt final']];
  const order = { lam: 0, kiem: 1, chot: 2 };
  const cur = currentStep ? (order[currentStep] || 0) : -1;
  return '<span class="team-stepper" aria-label="Làm → Kiểm chéo → Chốt final">' +
    steps.map(([key, label], i) =>
      `<span class="team-step ${done || i < cur ? 'done' : i === cur ? 'current' : ''}">${label}</span>`)
      .join('<span class="team-step-arrow" aria-hidden="true">→</span>') +
    '</span>';
}
/* Member chip: avatar initial, name, role, online dot, and an
   "Đang mở" tag for the account that is open. */
function teamMemberChipHtml(x) {
  const online = x.presence === 'online' || x.presence === 'typing' ||
    x.presence === 'working' || x.warm || x.active;
  const open = x.active || x.warm;
  return `<span class="team-member" title="${esc(x.presenceLabel || '')}">
    <span class="team-member-avatar" style="background:${esc(x.color || '#0e7c86')}">${esc((x.name || 'M').trim()[0].toUpperCase())}<span class="team-online-dot ${online ? 'online' : ''}"></span></span>
    <span class="team-member-name">${esc(x.name)}</span>
    <span class="team-member-role">${esc(x.role)}</span>
    ${open ? '<span class="team-open-tag">Đang mở</span>' : ''}</span>`;
}
function pipelineHtml(wf) {
  const pipe = wf.pipeline;
  if (!pipe) return '';
  const badges = teamStepperHtml(pipe.step, pipe.status === 'done');
  const statusText = {
    starting: 'Đang khởi động', sending: 'Đang chuyển file + gửi lệnh',
    'waiting-output': 'Đang chờ file kết quả (tự chuyển bước khi có file)',
    'waiting-approval': 'Chờ duyệt Chốt', 'needs-manual-attach': 'Cần đính kèm thủ công một chạm',
    done: 'Hoàn thành', failed: 'Thất bại: ' + (pipe.error || ''),
  }[pipe.status] || pipe.status;
  const stageFiles = wf.stageFiles || {};
  const fileList = ['input', 'output', 'review', 'final'].map((stage) =>
    (stageFiles[stage] || []).length
      ? `<div class="job-meta">${stage}/: ${(stageFiles[stage] || [])
          .map((f) => esc(f.name) + ' (' + teamFmtSize(f.size) + ')').join(', ')}</div>` : '')
    .join('');
  return `<div class="job-meta team-pipe-meta">${badges}<span>${esc(statusText)}</span>` +
    (pipe.round ? ' · vòng ' + pipe.round : '') + `</div>${fileList}
    <div class="job-btns">
      ${pipe.status === 'waiting-approval'
        ? `<button class="wf-advance" data-id="${wf.id}">${icon('check')}<span>Duyệt Chốt ngay</span></button>` : ''}
      ${pipe.status === 'needs-manual-attach'
        ? `<button class="wf-advance" data-id="${wf.id}">${icon('folder')}<span>Đính kèm ngay</span></button>` : ''}
      ${pipe.status === 'waiting-output'
        ? `<button class="wf-advance" data-id="${wf.id}">${icon('send')}<span>Bước xong, chuyển tiếp</span></button>` : ''}
      <button class="wf-folder" data-id="${wf.id}">${icon('folder')}<span>Mở thư mục Team</span></button>
    </div>`;
}
/* Members + roles, derived from the main approver and workflow
 * role assignments (Làm / Kiểm chéo / Chốt final). One compact
 * list shared by the Team drawer and the Team panel. */
function teamMembers() {
  const created = state.accounts.filter((a) => a.created);
  const roles = new Map();
  const add = (slot, role) => {
    if (!slot) return;
    if (!roles.has(slot)) roles.set(slot, []);
    if (!roles.get(slot).includes(role)) roles.get(slot).push(role);
  };
  add(state.mainApproverSlot, 'Muse chính');
  for (const wf of state.workflows || []) {
    add(wf.roles.lam, 'Làm');
    add(wf.roles.kiem, 'Kiểm chéo');
    add(wf.roles.chot, 'Chốt final');
  }
  return created.map((a) => ({
    name: a.name || ('Tài khoản ' + a.slot),
    color: a.color,
    slot: a.slot,
    active: !!a.active,
    warm: !!a.warm,
    presence: a.presence || (a.warm ? 'online' : 'idle'),
    presenceLabel: a.presenceLabel || (a.warm ? 'Đang mở sẵn' : 'Chưa mở'),
    role: (roles.get(a.slot) || ['Thành viên']).join(' · '),
  }));
}
/* 1.9.7 built-in workflow templates (WorkflowTemplates): six
 * automatic token-optimizing workflows. Router only proposes
 * assignment from stored token/Off state; Ha taps to assign. */
function wfTemplateAccountCard(a, note) {
  return `<div class="row-item"><span class="grow"><b>${esc(a.name || ('Tài khoản ' + a.slot))}</b>
    <span class="sub" style="display:block">${esc(note || '')}</span></span>
    ${tokenBadgesHtml(a)}${sleepModeOf(a) ? `<span class="badge">${sleepLabelOf(a)}</span>` : ''}</div>`;
}
function workflowTemplateDetail(body, templateId) {
  const t = WorkflowTemplates.templateById(templateId);
  if (!t) return renderPanel();
  const accounts = state.accounts.filter((a) => a.created);
  const router = WorkflowTemplates.propose(accounts);
  const bySlot = (slot) => accounts.find((a) => a.slot === slot) || {};
  const roleLabel = { lam: 'Làm', kiem: 'Kiểm chéo', chot: 'Chốt final' };
  body.innerHTML = `
    <div class="group"><div class="group-title">${esc(t.name)}</div>
      <div class="row-item"><span class="grow">Trạng thái
        <span class="sub" style="display:block">Kích hoạt: ${esc(t.trigger)}</span></span>
        <span class="badge">${esc(WorkflowTemplates.statusLabel('cho-duyet'))}</span></div>
      ${t.steps.map((step, i) => `<div class="row-item"><span class="grow">${i + 1}. ${esc(step)}</span></div>`).join('')}
      <div class="row-item"><span class="grow">Tiết kiệm token
        <span class="sub" style="display:block">${esc(t.tokenSaving)}</span></span></div>
      <div class="row-item"><span class="grow">Điểm dừng/báo cáo
        <span class="sub" style="display:block">${esc(t.stop)}</span></span></div>
    </div>
    <div class="group"><div class="group-title">Đề xuất phân vai theo token (chưa giao việc)</div>
      ${router.proposals.length ? router.proposals.map((pr) =>
        wfTemplateAccountCard(bySlot(pr.slot),
          roleLabel[pr.role] + ' · ' + pr.reason)).join('')
        : '<div class="row-item"><span class="grow muted-text">Chưa có tài khoản phù hợp (còn token, không Off).</span></div>'}
      ${router.excluded.map((ex) =>
        wfTemplateAccountCard(bySlot(ex.slot), 'Không đề xuất: ' + ex.reason)).join('')}
      <div class="panel-form">
        <button class="btn primary" id="wf-tpl-assign">${icon('check')}<span>Chị bấm giao việc theo đề xuất</span></button>
        <button class="btn" id="wf-tpl-edit">${icon('edit')}<span>Tự chọn phân vai</span></button>
        <button class="btn" id="wf-tpl-back">${icon('x')}<span>Quay lại</span></button>
      </div>
    </div>`;
  body.querySelector('#wf-tpl-back').onclick = () => renderPanel();
  body.querySelector('#wf-tpl-edit').onclick = () => {
    const input = WorkflowTemplates.instantiate(t.id, null);
    workflowForm(body, { ...input, checklist: input.checklist.split('\n'),
      roles: { lam: 0, kiem: 0, chot: 0 }, haGate: true });
  };
  body.querySelector('#wf-tpl-assign').onclick = async () => {
    if (!router.proposals.length) {
      return toast('Chưa có tài khoản phù hợp để giao việc.', true);
    }
    const roles = {};
    for (const pr of router.proposals) roles[pr.role] = pr.slot;
    const r = await window.api.workflowSave(
      WorkflowTemplates.instantiate(t.id, roles));
    if (!r.ok) return toast(r.error, true);
    state = await window.api.getState(); renderPanel();
    toast('Đã giao việc theo mẫu: ' + t.name);
  };
}
function panelTeam(body) {
  const gateJobs = state.jobs.filter((j) => j.gate === 'ha');
  const transfers = state.teamTransfers || [];
  const created = state.accounts.filter((a) => a.created);
  const members = teamMembers();
  const chat = state.teamChat || [];
  const chatPending = chat.filter((m) => m.status === 'awaiting-approval').length;
  body.innerHTML = `
    <div class="group"><div class="group-title">Khung trao đổi chung</div>
      <div class="row-item"><span class="grow">Bạn + mọi Muse/app trong một khung
        <span class="sub" style="display:block">${chat.length} tin · ${chatPending} chờ duyệt · hiện diện, chủ đề, thẻ sản phẩm, tự chuyển tiếp</span></span>
        <button class="btn primary mini" id="team-open-frame">${icon('users')}<span>Mở khung chung</span></button></div>
    </div>
    <div class="group"><div class="group-title">Thành viên & vai trò</div>
      <div class="team-members team-members-panel">
      ${teamMemberChipHtml({ name: userNameSafe(), color: '#0e7c86',
        role: 'Chủ đội · Duyệt Chốt', presence: 'online',
        presenceLabel: 'Đang điều phối', active: true })}
      ${members.length ? members.map(teamMemberChipHtml).join('')
        : '<span class="muted-text">Chưa có tài khoản Muse nào.</span>'}
      </div>
    </div>
    <div class="group"><div class="group-title">Quy trình</div>
      <div class="team-stepper-row">${teamStepperHtml(null, false)}</div>
      ${WorkflowTemplates.TEMPLATES.map((t) => `<button class="menu-row wf-template" data-id="${t.id}">${icon('users')}<span class="grow"><span class="menu-label">${esc(t.name)}</span><span class="sub">${esc(t.trigger)}</span></span><span class="chev">›</span></button>`).join('')}
      <div class="panel-form">
        <button class="btn primary" id="wf-add">${icon('plus')}<span>Thêm quy trình</span></button>
      </div>
    </div>
    ${gateJobs.length ? `<div class="group"><div class="group-title">Chờ duyệt bước Chốt</div>
      ${gateJobs.map((j) => `<div class="row-item"><span class="grow">
        <b>${esc(j.workflowName || 'Quy trình')}</b>
        <span class="sub" style="display:block">Chốt final: ${esc(accountName(j.slot))}</span></span>
        <button class="btn primary mini wf-gate" data-id="${j.id}">${icon('check')}<span>Duyệt</span></button>
      </div>`).join('')}</div>` : ''}
    ${(state.workflows || []).length ? state.workflows.map((wf) => `
    <div class="job">
      <div class="job-top"><div class="job-prompt">${esc(wf.name)}
        ${wf.templateId ? `<span class="badge">${esc(WorkflowTemplates.statusLabel(wf.status || 'cho-duyet'))}</span>` : ''} ${wf.haGate ? '<span class="badge">Chờ duyệt Chốt</span>' : ''}</div></div>
      <div class="job-meta">${esc(wf.task.slice(0, 160))}<br>
        Làm: ${esc(accountName(wf.roles.lam))} · Kiểm chéo: ${esc(accountName(wf.roles.kiem))}
        · Chốt: ${esc(accountName(wf.roles.chot))}<br>
        ${wf.rounds} vòng · cách nhau ${wf.intervalMinutes} phút
        ${wf.checklist.length ? ' · checklist ' + wf.checklist.length + ' mục' : ''}
        ${wf.lastRunAt ? '<br>Chạy gần nhất: ' + fmtTime(wf.lastRunAt) : ''}
        ${wf.workspace ? '<br>' + esc(wf.workspace) : ''}</div>
      ${pipelineHtml(wf)}
      <div class="job-btns">
        <button class="wf-run" data-id="${wf.id}">${icon('play')}<span>Chạy ngay</span></button>
        <button class="wf-edit" data-id="${wf.id}">${icon('edit')}<span>Sửa</span></button>
        <button class="wf-del" data-id="${wf.id}">${icon('trash')}<span>Xoá</span></button>
      </div>
    </div>`).join('') : '<div class="workflow-empty"><b>Chưa có quy trình nào</b><span>Chọn một mẫu ở trên hoặc thêm quy trình mới.</span></div>'}
    <div class="group"><div class="group-title">Trao đổi</div>
      ${transfers.length ? transfers.slice(0, 12).map((t) => `<div class="row-item"><span class="grow">
        <b>${esc(t.name || '')}</b> <span class="sub" style="display:block">
        ${esc(accountName(t.fromSlot) || 'Hệ thống')} → ${esc(accountName(t.toSlot) || 'Thu file')} ·
        ${teamFmtSize(t.size)} · ${esc(t.status)} · ${t.progress || 0}% · ${fmtTime(t.time)}</span></span>
        <span class="badge">${t.progress || 0}%</span></div>`).join('')
        : '<div class="row-item"><span class="grow muted-text">Chưa chuyển file nào.</span></div>'}
      ${(state.logs.team || []).length
        ? state.logs.team.slice(0, 20).map((l) =>
          `<div class="log"><b>${esc(l.workflow || '')}</b> — ${esc(l.detail || '')}<br>${fmtTime(l.time)}</div>`).join('')
        : ''}
    </div>
    <div class="group"><div class="group-title">Gửi file trực tiếp giữa các Muse</div>
      <div class="panel-form">
        <label class="form-label">Từ tài khoản</label>
        <select id="team-from">${accountOptions(state.activeSlot, false)}</select>
        <label class="form-label">Tới tài khoản</label>
        <select id="team-to">${accountOptions(created[1] ? created[1].slot : state.activeSlot, false)}</select>
        <button class="btn primary" id="team-send">${icon('send')}<span>Chọn file, đính kèm ngay</span></button>
        <button class="btn" id="team-confirm">${icon('check')}<span>Gửi ngay (xác nhận)</span></button>
      </div>
    </div>`;
  body.querySelectorAll('.wf-template').forEach((b) => b.onclick = () =>
    workflowTemplateDetail(body, b.dataset.id));
  body.querySelector('#wf-add').onclick = () => {
  const openFrame = body.querySelector('#team-open-frame');
  if (openFrame) openFrame.onclick = () => $('#btn-team-drawer').click();
    if (state.accounts.filter((a) => a.created).length < 1) {
      return toast('Hãy thêm tài khoản Muse trước.', true);
    }
    workflowForm(body, null);
  };
  body.querySelectorAll('.wf-run').forEach((b) => b.onclick = async () => {
    const r = await window.api.workflowRun(b.dataset.id);
    if (!r.ok) return toast(r.error, true);
    state = await window.api.getState();
    renderPanel();
    toast('Pipeline nhanh đã chạy: Làm → Kiểm chéo → Chốt' +
      (r.gate ? '; bước Chốt chờ duyệt.' : '.'));
  });
  body.querySelectorAll('.wf-advance').forEach((b) => b.onclick = async () => {
    const r = await window.api.workflowAdvance(b.dataset.id);
    if (!r.ok) return toast(r.error, true);
    state = await window.api.getState(); renderPanel();
  });
  body.querySelectorAll('.wf-folder').forEach((b) => b.onclick = async () => {
    await window.api.workflowOpenFolder(b.dataset.id);
  });
  const teamSend = body.querySelector('#team-send');
  if (teamSend) teamSend.onclick = async () => {
    const r = await window.api.teamSendFile({
      fromSlot: +body.querySelector('#team-from').value,
      toSlot: +body.querySelector('#team-to').value,
    });
    if (!r.ok && !r.canceled) return toast(r.error, true);
    if (r.ok) toast('Đã đính kèm vào ô soạn tin, kiểm tra rồi bấm Gửi ngay.');
    state = await window.api.getState(); renderPanel();
  };
  const teamConfirm = body.querySelector('#team-confirm');
  if (teamConfirm) teamConfirm.onclick = async () => {
    const r = await window.api.teamConfirmSend();
    if (!r.ok) return toast(r.error || 'Không gửi được.', true);
    toast('Đã gửi file.');
    state = await window.api.getState(); renderPanel();
  };
  body.querySelectorAll('.wf-edit').forEach((b) => b.onclick = () =>
    workflowForm(body, state.workflows.find((x) => x.id === b.dataset.id)));
  body.querySelectorAll('.wf-del').forEach((b) => b.onclick = async () => {
    const wf = state.workflows.find((x) => x.id === b.dataset.id);
    const ok = await confirmModal('Xoá quy trình?',
      `Xoá quy trình <b>${esc(wf.name)}</b>?`,
      'Xoá', true);
    if (!ok) return;
    await window.api.workflowDelete(b.dataset.id);
    state = await window.api.getState();
    renderPanel();
  });
  body.querySelectorAll('.wf-gate').forEach((b) => b.onclick = async () => {
    const r = await window.api.workflowApproveGate(b.dataset.id);
    if (!r.ok) return toast(r.error, true);
    state = await window.api.getState();
    renderPanel();
    toast('Đã duyệt bước Chốt, lệnh sẽ gửi sau khoảng 1 phút.');
  });
}

function panelJobs(body, acc) {
  const jobs = state.jobs.filter((j) => j.slot === acc.slot).slice().sort((x, y) => {
    const nx = x.enabled && x.nextRun ? new Date(x.nextRun).getTime() : Infinity;
    const ny = y.enabled && y.nextRun ? new Date(y.nextRun).getTime() : Infinity;
    return nx - ny;
  });
  body.innerHTML = `<p class="muted-text" style="margin-bottom:12px">${esc(acc.name)}</p>` +
    (jobs.length ? jobs.map((j) => `<div class="job">
      <div class="job-top"><div class="job-prompt">${esc(j.prompt)}</div>
      ${switchHtml('', j.enabled).replace('id=""', `class="pjob-on" data-id="${j.id}"`)}</div>
      <div class="job-meta">${esc(jobMeta(j))}${j.gate === 'ha' ? ' · chờ duyệt bước Chốt' : ''}</div>
      <div class="job-btns">
        <button class="pjob-run" data-id="${j.id}">${icon('send')}<span>Gửi ngay</span></button>
        <button class="pjob-edit" data-id="${j.id}">${icon('edit')}<span>Sửa</span></button>
        <button class="pjob-dup" data-id="${j.id}">${icon('copy')}<span>Nhân bản</span></button>
        <button class="pjob-del" data-id="${j.id}">${icon('trash')}<span>Xoá</span></button>
      </div></div>`).join('') : '<div class="schedule-empty"><b>Chưa có lịch nào</b><span>Thêm lịch để tự gửi việc cho Muse theo giờ hẹn.</span></div>') +
    `<button class="btn primary" id="pjob-add" style="width:100%;margin-top:4px">${icon('plus')}<span>Thêm lịch</span></button>`;
  body.querySelector('#pjob-add').onclick = () => jobEditModal(acc.slot, null);
  body.querySelectorAll('.pjob-on').forEach((c) => c.onchange = async () => {
    const j = state.jobs.find((x) => x.id === c.dataset.id);
    await window.api.saveJob({ ...j, enabled: c.checked });
  });
  body.querySelectorAll('.pjob-run').forEach((b) => b.onclick = async () => {
    toast('Đang gửi việc cho ' + acc.name + '…');
    await window.api.runJobNow(b.dataset.id);
  });
  body.querySelectorAll('.pjob-edit').forEach((b) => b.onclick = () =>
    jobEditModal(acc.slot, state.jobs.find((x) => x.id === b.dataset.id)));
  body.querySelectorAll('.pjob-dup').forEach((b) => b.onclick = async () => {
    await window.api.duplicateJob(b.dataset.id);
    state = await window.api.getState(); renderPanel();
  });
  body.querySelectorAll('.pjob-del').forEach((b) => b.onclick = async () => {
    await window.api.deleteJob(b.dataset.id);
    state = await window.api.getState(); renderPanel();
  });
}

/* ---- 1.9.15 media downloader UI ----
 * General media + TikTok/other public channel batch. YouTube
 * downloading is noted only: no YouTube button/list here and
 * main rejects youtube URLs. No DRM/paywall bypass, watermark
 * is kept and labelled as-is. */
let mediaItemsCache = [];
let mediaChannelItems = [];
function mediaQueueHtml(items) {
  if (!items || !items.length) {
    return '<p class="muted-text">Hàng đợi trống.</p>';
  }
  const stateLabel = { queued: 'Đang chờ', running: 'Đang tải',
    paused: 'Tạm dừng', done: 'Xong', failed: 'Lỗi',
    cancelled: 'Đã huỷ' };
  return items.map((it) => `<div class="job">
    <div class="job-top"><div class="job-prompt">${esc(it.title || it.dest || it.url)}</div>
    <span class="badge">${stateLabel[it.state] || it.state}</span></div>
    <div class="job-meta">${esc(it.label || it.kind || '')}
      ${it.totalBytes ? ' · ' + fmtSize(it.doneBytes) + ' / ' + fmtSize(it.totalBytes)
        : it.doneBytes ? ' · ' + fmtSize(it.doneBytes) : ''}
      ${it.speed ? ' · ' + esc(it.speed) : ''}
      ${it.eta ? ' · còn ' + esc(it.eta) : ''}
      ${it.watermarked ? ' · có watermark (giữ nguyên như nguồn)' : ''}
      ${it.error ? '<br>' + esc(it.error) : ''}</div>
    <div class="job-btns">
      ${it.state === 'running' || it.state === 'queued'
        ? `<button data-mq="pause" data-id="${it.id}">Tạm dừng</button>` : ''}
      ${it.state === 'paused'
        ? `<button data-mq="resume" data-id="${it.id}">Tải tiếp</button>` : ''}
      ${it.state === 'failed' || it.state === 'cancelled'
        ? `<button data-mq="retry" data-id="${it.id}">Thử lại</button>` : ''}
      ${['queued', 'running', 'paused', 'failed'].includes(it.state)
        ? `<button data-mq="cancel" data-id="${it.id}">Huỷ</button>` : ''}
    </div></div>`).join('');
}
function bindMediaQueue(root) {
  root.querySelectorAll('[data-mq]').forEach((b) => {
    b.onclick = async () => {
      const r = await window.api.mediaQueueAct(
        b.dataset.id, b.dataset.mq);
      if (r && !r.ok) toast(r.error, true);
    };
  });
}
function renderMediaQueue() {
  const el = document.querySelector('#media-queue');
  if (!el) return;
  el.innerHTML = mediaQueueHtml(state && state.mediaQueue);
  bindMediaQueue(el);
}
async function mediaModal() {
  const acc = activeAcc();
  const slot = acc ? acc.slot : 0;
  const m = modal(`<h2>Tải media</h2>
    <p class="muted-text">Video/nhạc/ảnh/HLS/DASH công khai trên trang
    đang mở, chất lượng cao nhất, hàng đợi nền, tải tiếp khi đứt mạng.
    Chỉ lấy tiếng, lưu ảnh hàng loạt, tải cả kênh TikTok công khai.
    Không phá DRM/trả phí/đăng nhập, không gỡ watermark.</p>
    <div id="media-note"></div>
    <div class="group"><div class="group-title">Media trên trang đang mở</div>
      <div id="media-list"><p class="muted-text">Đang quét trang…</p></div>
      <div class="job-btns">
        <button id="media-rescan">Quét lại</button>
        <button id="media-all-images">Lưu tất cả ảnh</button>
      </div>
    </div>
    <div class="group"><div class="group-title">Tải cả kênh (TikTok / kênh công khai khác)</div>
      <div class="field"><label>Địa chỉ kênh</label>
        <input type="text" id="ch-url" placeholder="https://www.tiktok.com/@tenkenh"></div>
      <div class="row">
        <div class="field"><label>Từ mục</label><input type="number" id="ch-from" min="1" value="1"></div>
        <div class="field"><label>Đến mục (0 = hết)</label><input type="number" id="ch-to" min="0" value="0"></div>
        <div class="field"><label>Số lượng tối đa (0 = không giới hạn)</label><input type="number" id="ch-count" min="0" value="0"></div>
      </div>
      <div id="ch-info" class="job-meta"></div>
      <div class="job-btns">
        <button id="ch-collect">Lấy danh sách kênh</button>
        <button id="ch-start">Tải các mục đã chọn</button>
      </div>
      <p class="muted-text">Mục đã tải được bỏ qua (dedupe), mỗi kênh một
      thư mục riêng, tải giãn cách và tự dừng khi bị giới hạn (429)
      hoặc gặp tường đăng nhập.</p>
    </div>
    <div class="group"><div class="group-title">Hàng đợi tải</div>
      <div id="media-queue"></div>
      <div class="job-btns"><button id="mq-clear">Dọn mục đã xong</button>
      <button id="mq-open">Mở thư mục tải về</button></div>
    </div>
    <div class="modal-actions"><button class="btn primary" id="media-close">Đóng</button></div>`);
  m.querySelector('#media-close').onclick = closeModal;
  m.querySelector('#mq-open').onclick = () => window.api.openDownloads();
  m.querySelector('#mq-clear').onclick = async () => {
    await window.api.mediaQueueAct('', 'clear-finished');
  };
  renderMediaQueue();
  const renderList = () => {
    const el = m.querySelector('#media-list');
    if (!mediaItemsCache.length) {
      el.innerHTML = '<p class="muted-text">Chưa thấy media công khai '
        + 'trên trang này. Mở trang video/ảnh rồi quét lại.</p>';
      return;
    }
    el.innerHTML = mediaItemsCache.map((it, i) => `<div class="job">
      <div class="job-top"><div class="job-prompt">${esc(it.label || it.kind)} · ${esc(it.kind)}</div></div>
      <div class="job-meta">${esc(it.url.slice(0, 110))}${esc(it.watermarkLabel || '')}</div>
      <div class="job-btns">
        <button data-mi="${i}" data-mode="best">Tải chất lượng cao nhất</button>
        ${it.kind !== 'image' ? `<button data-mi="${i}" data-mode="audio">Chỉ lấy tiếng</button>` : ''}
        <button data-mi="${i}" data-mode="quality">Chọn chất lượng…</button>
      </div></div>`).join('');
    el.querySelectorAll('[data-mi]').forEach((b) => {
      b.onclick = () => mediaEnqueueFlow(
        mediaItemsCache[+b.dataset.mi], b.dataset.mode, slot);
    });
  };
  const scan = async () => {
    const r = await window.api.mediaList(slot);
    mediaItemsCache = (r && r.items) || [];
    m.querySelector('#media-note').innerHTML = r && r.youtubeNoted
      ? '<p class="muted-text">' + esc(r.youtubeNoted) + '</p>' : '';
    renderList();
  };
  m.querySelector('#media-rescan').onclick = scan;
  m.querySelector('#media-all-images').onclick = async () => {
    const images = mediaItemsCache.filter((it) => it.kind === 'image');
    if (!images.length) { toast('Trang này chưa có ảnh để lưu.', true); return; }
    let n = 0;
    for (const it of images) {
      const r = await window.api.mediaEnqueue({ slot, url: it.url,
        kind: 'image', title: it.label || 'anh',
        watermarked: it.watermarked });
      if (r && r.ok) n++;
    }
    toast('Đã xếp hàng ' + n + ' ảnh.');
  };
  m.querySelector('#ch-collect').onclick = async () => {
    const url = m.querySelector('#ch-url').value.trim();
    if (!url) { toast('Nhập địa chỉ kênh trước.', true); return; }
    m.querySelector('#ch-info').textContent = 'Đang lấy danh sách…';
    const r = await window.api.mediaChannelCollect(slot, url);
    if (!r.ok) {
      m.querySelector('#ch-info').textContent = r.error;
      toast(r.error, true);
      return;
    }
    mediaChannelItems = r.items;
    m.querySelector('#ch-info').textContent =
      'Thấy ' + r.items.length + ' mục · thư mục kênh: ' + r.folder;
  };
  m.querySelector('#ch-start').onclick = async () => {
    const url = m.querySelector('#ch-url').value.trim();
    if (!mediaChannelItems.length) {
      toast('Lấy danh sách kênh trước.', true); return;
    }
    toast('Đang xếp hàng tải kênh…');
    const r = await window.api.mediaChannelStart({ slot,
      pageUrl: url, items: mediaChannelItems,
      from: Number(m.querySelector('#ch-from').value) || 1,
      to: Number(m.querySelector('#ch-to').value) || 0,
      count: Number(m.querySelector('#ch-count').value) || 0 });
    if (r.queued) {
      toast('Đã xếp hàng ' + r.queued + ' mục'
        + (r.skipped ? ' · bỏ qua ' + r.skipped + ' mục đã tải/ngoài khoảng' : ''));
    }
    if (!r.ok) toast(r.error, true);
    else if (r.errors && r.errors.length) {
      toast('Một số mục lỗi: ' + r.errors[0], true);
    }
  };
  scan();
}
async function mediaEnqueueFlow(item, mode, slot) {
  if (!item) return;
  if (mode === 'quality'
      && (item.kind === 'hls' || item.kind === 'dash')) {
    const r = await window.api.mediaProbe(slot, item.url);
    if (!r.ok) { toast(r.error, true); return; }
    const m = modal(`<h2>Chọn chất lượng</h2>
      ${r.variants.map((v, i) => `<div class="row-item clickable" data-v="${i}">
        <span class="grow">${esc(v.label || 'Mặc định')}${v.audioOnly ? ' · chỉ tiếng' : ''}</span>
        <span class="chev">›</span></div>`).join('')}
      <div class="modal-actions"><button class="btn" id="mq-no">Huỷ</button></div>`);
    m.querySelector('#mq-no').onclick = () => mediaModal();
    m.querySelectorAll('[data-v]').forEach((el) => {
      el.onclick = async () => {
        const v = r.variants[+el.dataset.v];
        const res = await window.api.mediaEnqueue({ slot,
          url: v.url, kind: item.kind, title: item.label || 'media',
          label: v.label, audioOnly: !!v.audioOnly,
          watermarked: item.watermarked });
        toast(res && res.ok ? 'Đã xếp hàng tải.'
          : (res && res.error) || 'Không xếp hàng được.',
          !(res && res.ok));
        mediaModal();
      };
    });
    return;
  }
  const r = await window.api.mediaEnqueue({ slot, url: item.url,
    kind: item.kind, title: item.label || 'media',
    audioOnly: mode === 'audio', watermarked: item.watermarked });
  toast(r && r.ok ? 'Đã xếp hàng tải (nền, tải tiếp được).'
    : (r && r.error) || 'Không xếp hàng được.', !(r && r.ok));
}
function panelDownloads(body) {
  const rows = state.logs.downloads || [];
  body.innerHTML =
    `<button class="btn primary" id="pdl-open" style="width:100%;margin-bottom:14px">${icon('folder')}<span>Mở thư mục tải về</span></button>` +
    `<button class="btn" id="pdl-media" style="width:100%;margin-bottom:14px">${icon('video')}<span>Tải media / kênh TikTok</span></button>` +
    '<div class="group"><div class="group-title">Hàng đợi media</div>' +
    '<div id="media-queue">' + mediaQueueHtml(state.mediaQueue) + '</div></div>' +
    (rows.length ? rows.map((l) =>
      `<div class="log"><b>${esc(l.account || '')}</b> — ${esc(l.filename)} (${esc(l.state)})<br>${fmtTime(l.time)}</div>`).join('')
      : '<p class="muted-text">Chưa tải file nào.</p>');
  body.querySelector('#pdl-open').onclick = () => window.api.openDownloads();
  body.querySelector('#pdl-media').onclick = () => mediaModal();
  bindMediaQueue(body);
}
function panelLogs(body) {
  const all = [
    ...(state.logs.approve || []).map((l) => ({ ...l, kind: 'approve' })),
    ...(state.logs.downloads || []).map((l) => ({ ...l, kind: 'downloads' })),
    ...(state.logs.jobs || []).map((l) => ({ ...l, kind: 'jobs' })),
    ...(state.logs.team || []).map((l) => ({ ...l, kind: 'team' })),
  ].sort((x, y) => (y.time || 0) - (x.time || 0)).slice(0, 120);
  const render = (l) => {
    if (l.kind === 'approve') return `<b>${esc(l.account || '')}</b> — ${l.action === 'clicked' ? 'đã tự duyệt' : 'bỏ qua (thanh toán)'} “${esc(l.label)}”<br>${fmtTime(l.time)}`;
    if (l.kind === 'downloads') return `<b>${esc(l.account || '')}</b> — tải ${esc(l.filename)} (${esc(l.state)})<br>${fmtTime(l.time)}`;
    if (l.kind === 'team') return `<b>${esc(l.workflow || 'Đội Muse')}</b> — ${esc(l.detail || '')}<br>${fmtTime(l.time)}`;
    const st = { done: 'đã gửi việc', failed: 'gửi việc thất bại', missed: 'lỡ lịch', 'done-missing-attachments': 'đã gửi, thiếu file' }[l.state] || l.state;
    return `<b>${esc(l.account || '')}</b> — ${esc(st)}: ${esc(l.prompt)}<br>${fmtTime(l.time)}`;
  };
  body.innerHTML = all.length
    ? all.map((l) => `<div class="log">${render(l)}</div>`).join('')
    : '<p class="muted-text">Chưa có nhật ký nào.</p>';
}
function panelSettings(body, acc) {
  const s = state.settings || {};
  const seg = (id, v, label, cur) =>
    `<button class="seg-btn ${cur === v ? 'on' : ''}" data-set="${id}" data-v="${v}">${label}</button>`;
  body.innerHTML = `
    <div class="group">
      <div class="group-title">Giao diện</div>
      <div class="row-item"><span class="grow">Chủ đề</span></div>
      <div class="segmented">${seg('themeName', 'mono', 'Mono', s.themeName || 'mono')}${seg('themeName', 'warm', 'Warm', s.themeName || 'mono')}${seg('themeName', 'midnight', 'Midnight', s.themeName || 'mono')}</div>
      <div class="row-item"><span class="grow">Chế độ sáng/tối</span></div>
      <div class="segmented">${seg('theme', 'light', 'Sáng', s.theme || 'system')}${seg('theme', 'dark', 'Tối', s.theme || 'system')}${seg('theme', 'system', 'Hệ thống', s.theme || 'system')}</div>
      <div class="row-item"><span class="grow">Ngôn ngữ</span></div>
      <div class="segmented">${seg('language', 'vi', 'Tiếng Việt', s.language || 'vi')}${seg('language', 'en', 'English', s.language || 'vi')}</div>
      <div class="row-item"><span class="grow">Kiểu thanh thu gọn</span></div>
      <div class="segmented">${seg('collapsedLayout', 'single', '1 cột', s.collapsedLayout || 'single')}${seg('collapsedLayout', 'grid', 'Lưới 2 cột', s.collapsedLayout || 'single')}</div>
      <div class="panel-form">
        <label class="form-label">Tài khoản giữ mở sẵn (hiệu năng)</label>
        <input type="number" id="ps-warm" min="1" max="50" value="${s.warmLimit || 3}">
      </div>
      <div class="row-item"><span class="grow">Phím Enter<span class="sub" style="display:block">Shift+Enter làm ngược lại</span></span>
        ${switchHtml('ps-enter-send', s.enterToSend !== false)}</div>
      <div class="job-meta" id="ps-enter-label">${s.enterToSend !== false ? 'Enter = Gửi · Shift+Enter = Xuống hàng' : 'Enter = Xuống hàng · Shift+Enter = Gửi'}</div>
      <div class="row-item"><span class="grow">Tỷ lệ giao diện</span></div>
      <div class="segmented">${[80, 90, 100, 110, 125, 150].map((v) =>
        `<button class="seg-btn ${Number(s.uiScale || 100) === v ? 'on' : ''}" data-set="uiScale" data-v="${v}">${v}%</button>`).join('')}</div>
      <div class="row-item"><span class="grow">Tăng tốc phần cứng<span class="sub" style="display:block">Tắt nếu app chụp màn hình (Voxtex) chụp bị đen — khởi động lại app để áp dụng</span></span>
        ${switchHtml('ps-hwaccel', s.hardwareAcceleration !== false)}</div>
      <div class="row-item clickable" id="ps-shortcuts">${icon('list')}<span class="grow">Phím tắt</span><span class="chev">›</span></div>
      <div class="row-item clickable" id="ps-export">${icon('download')}<span class="grow">Xuất cài đặt</span><span class="chev">›</span></div>
      <div class="row-item clickable" id="ps-import">${icon('archive')}<span class="grow">Nhập cài đặt</span><span class="chev">›</span></div>
      <div class="panel-form">
        <label class="form-label">Kho lưu trữ GitHub (owner/repo)</label>
        <input type="text" id="ps-repo" value="${esc(s.updateRepo || '')}" placeholder="owner/repo">
        <button class="btn" id="ps-update">${icon('refresh')}<span>Kiểm tra cập nhật</span></button>
      </div>
    </div>
    <div class="group">
      <div class="group-title">Tài khoản đang mở</div>
      <div class="row-item clickable" id="ps-acc">${icon('settings')}<span class="grow">${esc(acc ? acc.name : 'Chưa có tài khoản')}</span><span class="chev">›</span></div>
      <div class="row-item"><span class="grow">Duyệt ngầm<span class="sub" style="display:block">Ẩn hộp duyệt, không che màn hình</span></span>
        ${switchHtml('ps-silent', acc && acc.settings.autoApproveSilent === true)}</div>
      ${acc ? `<div class="row-item clickable danger-row" id="ps-delete">${icon('trash')}<span class="grow">Xoá tài khoản này</span><span class="chev">›</span></div>` : ''}
    </div>
    <div class="group">
      <div class="group-title">Sao lưu tự động</div>
      <div class="row-item"><span class="grow">Bật sao lưu tự động</span>
        ${switchHtml('ps-ab-on', !!(s.autoBackup && s.autoBackup.enabled))}</div>
      <div class="panel-form">
        <label class="form-label">Tần suất</label>
        <select id="ps-ab-freq">
          <option value="daily" ${!s.autoBackup || s.autoBackup.frequency !== 'weekly' ? 'selected' : ''}>Hằng ngày</option>
          <option value="weekly" ${s.autoBackup && s.autoBackup.frequency === 'weekly' ? 'selected' : ''}>Hằng tuần</option>
        </select>
        <label class="form-label">Giờ sao lưu</label>
        <input type="time" id="ps-ab-time" value="${esc((s.autoBackup && s.autoBackup.time) || '02:00')}">
        <label class="form-label">Thứ trong tuần (0=Chủ nhật)</label>
        <input type="number" id="ps-ab-day" min="0" max="6" value="${s.autoBackup ? (s.autoBackup.day ?? 1) : 1}">
        <label class="form-label">Thư mục đích</label>
        <input type="text" id="ps-ab-dest" value="${esc((s.autoBackup && s.autoBackup.destination) || '')}" placeholder="Documents/MuseLEHA/Backup">
        <button class="btn" id="ps-ab-pick">${icon('folder')}<span>Chọn thư mục</span></button>
        <label class="form-label">Mật khẩu mã hoá sao lưu tự động ${s.autoBackup && s.autoBackup.hasPassword ? '(đã đặt — nhập để đổi)' : '(bắt buộc, file chứa session)'}</label>
        <input type="password" id="ps-ab-pass" autocomplete="new-password">
        <label class="form-label">Giữ lại số bản</label>
        <input type="number" id="ps-ab-keep" min="1" max="100" value="${s.autoBackup ? (s.autoBackup.retention || 7) : 7}">
        <div class="job-meta">${state.lastBackup
          ? 'Sao lưu gần nhất: ' + fmtTime(state.lastBackup.time) + ' · ' +
            (state.lastBackup.ok ? 'thành công' : 'thất bại: ' + esc(state.lastBackup.error || '')) +
            '<br>' + esc(state.lastBackup.path || '')
          : 'Chưa sao lưu lần nào.'}</div>
        <button class="btn" id="ps-ab-save">${icon('check')}<span>Lưu lịch sao lưu</span></button>
        <button class="btn primary" id="ps-ab-run">${icon('archive')}<span>Sao lưu ngay</span></button>
      </div>
    </div>
    <div class="group">
      <div class="group-title">Dữ liệu</div>
      <div class="row-item clickable" id="ps-backup">${icon('archive')}<span class="grow">Sao lưu</span><span class="chev">›</span></div>
      <div class="row-item clickable" id="ps-restore">${icon('restore')}<span class="grow">Khôi phục</span><span class="chev">›</span></div>
      <div class="row-item clickable" id="ps-downloads">${icon('download')}<span class="grow">File đã tải</span><span class="chev">›</span></div>
    </div>
    <div class="group">
      <div class="group-title">Chung</div>
      <div class="row-item clickable" id="ps-general">${icon('settings')}<span class="grow">Cài đặt chung</span><span class="chev">›</span></div>
      <div class="row-item clickable" id="ps-about">${icon('info')}<span class="grow">Giới thiệu</span><span class="chev">›</span></div>
    </div>`;
  body.querySelector('#ps-acc').onclick = () => {
    if (acc) accountSettingsModal(acc.slot); else toast('Hãy thêm tài khoản trước.', true);
  };
  const silent = body.querySelector('#ps-silent');
  silent.disabled = !acc;
  silent.onchange = async () => {
    if (acc) await window.api.updateAccount(acc.slot, { settings: { autoApproveSilent: silent.checked } });
  };
  const del = body.querySelector('#ps-delete');
  if (del) del.onclick = () => deleteAccountFlow(acc);
  body.querySelector('#ps-warm').onchange = async (e) => {
    await window.api.saveSettings({
      warmLimit: Math.max(1, Math.min(50, +e.target.value || 3)) });
    toast('Đã lưu cài đặt.');
  };
  body.querySelector('#ps-ab-pick').onclick = async () => {
    const r = await window.api.pickFolder();
    if (r.ok) body.querySelector('#ps-ab-dest').value = r.folder;
  };
  body.querySelector('#ps-ab-save').onclick = async () => {
    await window.api.saveSettings({ autoBackup: {
      enabled: body.querySelector('#ps-ab-on').checked,
      frequency: body.querySelector('#ps-ab-freq').value,
      time: body.querySelector('#ps-ab-time').value || '02:00',
      day: Math.max(0, Math.min(6, +body.querySelector('#ps-ab-day').value || 0)),
      destination: body.querySelector('#ps-ab-dest').value.trim(),
      retention: Math.max(1, Math.min(100, +body.querySelector('#ps-ab-keep').value || 7)),
      password: body.querySelector('#ps-ab-pass').value || undefined,
    } });
    state = await window.api.getState(); renderPanel();
    toast('Đã lưu lịch sao lưu tự động.');
  };
  body.querySelector('#ps-ab-run').onclick = async () => {
    toast('Đang sao lưu…');
    const r = await window.api.autoBackupRun();
    if (r.ok) toast('Đã sao lưu: ' + r.filePath);
    else toast('Sao lưu thất bại: ' + r.error, true);
    state = await window.api.getState(); renderPanel(); renderStrip();
  };
  body.querySelector('#ps-backup').onclick = backupFlow;
  body.querySelector('#ps-restore').onclick = restoreFlow;
  body.querySelector('#ps-downloads').onclick = () => window.api.openDownloads();
  body.querySelector('#ps-general').onclick = settingsModal;
  body.querySelector('#ps-about').onclick = aboutModal;
  body.querySelectorAll('.seg-btn').forEach((b) => b.onclick = async () => {
    await window.api.saveSettings({ [b.dataset.set]: b.dataset.v });
    state = await window.api.getState();
    applyAppearance();
    renderPanel();
  });
  body.querySelector('#ps-enter-send').onchange = async (e) => {
    await window.api.saveSettings({ enterToSend: e.target.checked });
    state = await window.api.getState(); renderPanel();
    toast(e.target.checked ? 'Enter = Gửi' : 'Enter = Xuống hàng');
  };
  body.querySelector('#ps-hwaccel').onchange = async (e) => {
    await window.api.saveSettings({ hardwareAcceleration: e.target.checked });
    toast('Đã lưu. Khởi động lại app để áp dụng tăng tốc phần cứng.');
  };
  body.querySelector('#ps-shortcuts').onclick = shortcutsModal;
  body.querySelector('#ps-export').onclick = exportSettings;
  body.querySelector('#ps-import').onclick = importSettings;
  body.querySelector('#ps-update').onclick = async () => {
    const repo = body.querySelector('#ps-repo').value.trim();
    await window.api.saveSettings({ updateRepo: repo });
    checkForUpdate(repo);
  };
}

/* ---- Shared library (1.8.9): Kiến thức / Phong cách / File ----
 * Logical tabs, search + tag chips, item cards, and a clear
 * approval queue (what changed, Duyệt/Từ chối) on top. */
let libraryTab = 'knowledge';
let libraryQuery = '';
let libraryTag = '';
function panelLibrary(body) {
  const lib = state.library || { version: 0, approvalGate: true, style: {}, items: [], pending: [], history: [], synced: {} };
  const created = state.accounts.filter((a) => a.created);
  const items = lib.items || [];
  const typeLabel = { note: 'Ghi chú', doc: 'Tài liệu', code: 'Code', image: 'Ảnh', file: 'File',
    sheet: 'Bảng tính', pdf: 'PDF', link: 'Liên kết', prompt: 'Prompt', style: 'Phong cách' };
  const typeIcon = { note: 'book', doc: 'list', code: 'list', image: 'grid',
    file: 'folder', sheet: 'list', pdf: 'book', link: 'external',
    prompt: 'send', style: 'edit' };
  const counts = LibraryModel.counts(items);
  const tags = LibraryModel.allTags(items);
  const shown = LibraryModel.filterItems(items,
    { tab: libraryTab, query: libraryQuery, tag: libraryTag });
  const styleFields = [['tone', 'Giọng điệu'], ['format', 'Định dạng'],
    ['taste', 'Gu thiết kế'], ['dos', 'Nên làm'], ['donts', 'Không nên']];
  const pendingHtml = (lib.pending || []).length ? `
    <div class="group lib-queue"><div class="group-title">Chờ duyệt (${lib.pending.length})</div>
      ${lib.pending.map((x) => {
        const d = LibraryModel.diffSummary(
          (x.snapshot && x.snapshot.items) || [], items);
        return `<div class="lib-card lib-pending-card">
          <div class="lib-card-head">${icon('shield')}
            <b>${esc(x.note || 'Cập nhật thư viện')}</b>
            <span class="badge">Chờ duyệt</span></div>
          <div class="job-meta">Từ: ${esc(x.from || 'Bạn')} · ${fmtTime(x.time)} ·
            +${d.added} mới · ${d.changed} sửa · −${d.removed} xoá ·
            tổng ${d.total} mục</div>
          <div class="job-btns">
            <button class="lib-approve" data-id="${x.id}">${icon('check')}<span>Duyệt &amp; đồng bộ</span></button>
            <button class="lib-reject" data-id="${x.id}">${icon('x')}<span>Từ chối</span></button>
          </div></div>`;
      }).join('')}
    </div>` : '';
  const cardsHtml = shown.length ? shown.map(({ item: it, index: i }) => `
    <article class="lib-card">
      <div class="lib-card-head">${icon(typeIcon[it.type] || 'book')}
        <b>${esc(it.title || '(không tiêu đề)')}</b>
        <span class="badge">${esc(typeLabel[it.type] || it.type)}</span></div>
      ${it.type === 'image' && it.path
        ? `<img class="lib-thumb" src="file://${esc(it.path)}" alt="">` : ''}
      ${it.type === 'code'
        ? `<pre class="lib-code">${esc((it.content || '').slice(0, 600))}</pre>`
        : `<p class="lib-card-body">${esc((it.content || it.url || it.path || '').slice(0, 320))}</p>`}
      ${LibraryModel.parseTags(it.tags).length
        ? `<div class="lib-tags">${LibraryModel.parseTags(it.tags)
            .map((t) => `<button class="lib-tag" data-tag="${esc(t)}">#${esc(t)}</button>`).join('')}</div>` : ''}
      <div class="job-btns">
        ${it.url ? `<button class="lib-open" data-url="${esc(it.url)}">${icon('external')}<span>Mở liên kết</span></button>` : ''}
        <button class="lib-del" data-i="${i}">${icon('trash')}<span>Xoá</span></button>
      </div>
    </article>`).join('')
    : `<div class="lib-empty">${icon('book')}
        <b>Chưa có mục nào ở đây</b>
        <span>${libraryQuery || libraryTag
          ? 'Không khớp tìm kiếm/thẻ đang chọn.'
          : 'Thêm mục đầu tiên ở khung bên dưới.'}</span></div>`;
  body.innerHTML = `
    <div class="lib-head">
      <div><b>Thư viện chung</b><span>Phiên bản ${lib.version} ·
        ${items.length} mục đã duyệt</span></div>
      <label class="lib-gate"><span>Duyệt trước khi đồng bộ</span>
        <input type="checkbox" id="lib-gate" ${lib.approvalGate ? 'checked' : ''}></label>
    </div>
    <p class="muted-text">Cập nhật một lần, app gửi gói ngữ cảnh cho từng Muse khi giao việc. App không ghi trực tiếp vào bộ nhớ riêng của từng tài khoản.</p>
    ${pendingHtml}
    <div class="lib-tabs" role="tablist" aria-label="Thư viện chung">
      ${LibraryModel.TABS.map((t) => `
        <button role="tab" aria-selected="${libraryTab === t.key}"
          class="lib-tab ${libraryTab === t.key ? 'on' : ''}" data-tab="${t.key}">
          ${icon(t.icon)}<span>${t.label}</span>
          <span class="lib-tab-count">${counts[t.key]}</span></button>`).join('')}
    </div>
    <div class="lib-search-row">
      <input id="lib-search" type="search" placeholder="Tìm tiêu đề, nội dung, thẻ…"
        value="${esc(libraryQuery)}" aria-label="Tìm trong thư viện">
      ${libraryTag ? `<button class="lib-tag on" id="lib-tag-clear">#${esc(libraryTag)} ×</button>` : ''}
    </div>
    ${tags.length ? `<div class="lib-tags lib-all-tags">${tags.map((t) =>
      `<button class="lib-tag ${libraryTag === t ? 'on' : ''}" data-tag="${esc(t)}">#${esc(t)}</button>`).join('')}</div>` : ''}
    ${libraryTab === 'style' ? `
    <div class="group"><div class="group-title">Phong cách chung</div>
      <div class="panel-form">
      ${styleFields.map(([k, l]) =>
        `<label class="form-label">${l}</label><input id="lib-style-${k}" value="${esc(lib.style[k] || '')}">`).join('')}
      <button class="btn primary" id="lib-style-save">${icon('check')}<span>Lưu phong cách</span></button>
      </div></div>` : styleFields.map(([k]) =>
        `<input type="hidden" id="lib-style-${k}" value="${esc(lib.style[k] || '')}">`).join('')}
    <div class="lib-cards">${cardsHtml}</div>
    <div class="group"><div class="group-title">Thêm vào ${esc(
      LibraryModel.TABS.find((t) => t.key === libraryTab).label)}</div>
      <div class="panel-form">
      <label class="form-label">Loại</label>
      <select id="lib-type">${Object.entries(typeLabel)
        .filter(([k]) => LibraryModel.categoryOf({ type: k }) === libraryTab)
        .map(([k, v]) => `<option value="${k}">${v}</option>`).join('')}</select>
      <label class="form-label">Tiêu đề</label><input id="lib-title">
      <label class="form-label">Nội dung/liên kết/đường dẫn file</label>
      <textarea id="lib-content" rows="3"></textarea>
      <label class="form-label">Thẻ (tags, cách nhau bằng dấu phẩy)</label>
      <input id="lib-tags" placeholder="vd: thương hiệu, code, mẫu">
      <button class="btn primary" id="lib-add">${icon('plus')}<span>Thêm vào thư viện</span></button>
      </div></div>
    <div class="group"><div class="group-title">Đồng bộ cho Muse</div>
      ${created.map((a) => `<label class="row-item"><input type="checkbox" class="lib-sync-acc" value="${a.slot}" checked>
        <span class="grow">${esc(a.name || ('Tài khoản ' + a.slot))}</span>
        <span class="badge">${(lib.synced || {})[a.slot] === lib.version ? 'Đã đồng bộ v' + lib.version : 'Chưa đồng bộ' + ((lib.synced || {})[a.slot] ? ' (v' + lib.synced[a.slot] + ')' : '')}</span></label>`).join('')
        || '<div class="row-item"><span class="grow muted-text">Chưa có tài khoản Muse.</span></div>'}
      <button class="btn primary" id="lib-sync" style="width:100%">${icon('send')}<span>Gửi gói ngữ cảnh v${lib.version}</span></button>
    </div>
    ${(lib.history || []).length ? `<div class="group"><div class="group-title">Lịch sử phiên bản</div>
      ${lib.history.map((h) => `<div class="row-item"><span class="grow">v${h.version} · ${esc(h.note || '')}<span class="sub" style="display:block">${fmtTime(h.time)}</span></span>
        <button class="btn mini lib-rollback" data-v="${h.version}">Quay lại</button></div>`).join('')}</div>` : ''}`;
  const collect = (nextItems) => ({
    style: Object.fromEntries(styleFields
      .map(([k]) => [k, (body.querySelector('#lib-style-' + k) || {}).value || ''])
      .map(([k, v]) => [k, String(v).trim()])),
    items: nextItems });
  const propose = async (nextItems, note) => {
    const r = await window.api.libraryPropose(
      { ...collect(nextItems), note, from: userNameSafe() });
    toast(r.pending ? 'Đã gửi chờ duyệt — chưa đồng bộ.'
      : 'Đã cập nhật thư viện v' + r.version + '.');
    state = await window.api.getState(); renderPanel();
  };
  body.querySelectorAll('.lib-tab').forEach((b) => b.onclick = () => {
    libraryTab = b.dataset.tab; renderPanel();
  });
  const search = body.querySelector('#lib-search');
  search.oninput = () => {
    libraryQuery = search.value;
    const pos = search.selectionStart;
    renderPanel();
    const next = body.querySelector('#lib-search');
    if (next) { next.focus(); next.setSelectionRange(pos, pos); }
  };
  body.querySelectorAll('.lib-tag[data-tag]').forEach((b) =>
    b.onclick = () => {
      libraryTag = libraryTag === b.dataset.tag ? '' : b.dataset.tag;
      renderPanel();
    });
  const clearTag = body.querySelector('#lib-tag-clear');
  if (clearTag) clearTag.onclick = () => { libraryTag = ''; renderPanel(); };
  body.querySelector('#lib-gate').onchange = async (e) => {
    await window.api.libraryGate(e.target.checked);
    state = await window.api.getState(); renderPanel();
  };
  const styleSave = body.querySelector('#lib-style-save');
  if (styleSave) styleSave.onclick = () =>
    propose(items, 'Cập nhật phong cách chung');
  body.querySelector('#lib-add').onclick = () => {
    const title = body.querySelector('#lib-title').value.trim();
    if (!title) return toast('Nhập tiêu đề.', true);
    const type = body.querySelector('#lib-type').value;
    const content = body.querySelector('#lib-content').value.trim();
    const item = { type, title,
      tags: body.querySelector('#lib-tags').value.trim(),
      content, url: /^https?:/i.test(content) ? content : '',
      path: /^[a-zA-Z]:\\|^\//.test(content) ? content : '' };
    propose([...items, item], 'Thêm: ' + title);
  };
  body.querySelectorAll('.lib-del').forEach((b) => b.onclick = () =>
    propose(items.filter((_, i) => i !== Number(b.dataset.i)),
      'Xoá nội dung'));
  body.querySelectorAll('.lib-open').forEach((b) => b.onclick = () =>
    openExternalUrl(b.dataset.url));
  body.querySelectorAll('.lib-approve').forEach((b) => b.onclick = async () => {
    await window.api.libraryDecide(b.dataset.id, true);
    state = await window.api.getState(); renderPanel();
    toast('Đã duyệt phiên bản mới.');
  });
  body.querySelectorAll('.lib-reject').forEach((b) => b.onclick = async () => {
    await window.api.libraryDecide(b.dataset.id, false);
    state = await window.api.getState(); renderPanel();
    toast('Đã từ chối đề xuất.');
  });
  body.querySelectorAll('.lib-rollback').forEach((b) => b.onclick = async () => {
    await window.api.libraryRollback(Number(b.dataset.v));
    state = await window.api.getState(); renderPanel();
    toast('Đã quay lại phiên bản cũ.');
  });
  body.querySelector('#lib-sync').onclick = async () => {
    const slots = [...body.querySelectorAll('.lib-sync-acc:checked')]
      .map((x) => Number(x.value));
    if (!slots.length) return toast('Chọn ít nhất một Muse.', true);
    const r = await window.api.librarySync(slots);
    toast(r.ok ? 'Đã gửi gói ngữ cảnh v' + r.version + '.'
      : 'Một số Muse chưa nhận được: ' +
        (r.results || []).filter((x) => !x.ok).map((x) => x.error).join('; '),
      !r.ok);
    state = await window.api.getState(); renderPanel();
  };
}
function userNameSafe() {
  return (state && state.settings && state.settings.userDisplayName) || 'Bạn';
}

function renderPanel() {
  if (activePanel === 'closed' || !state) return;
  const body = $('#panel-body');
  const acc = activeAcc();
  if (activePanel === 'menu') panelMenu(body, acc);
  else if (activePanel === 'connectors') panelConnectors(body);
  else if (activePanel === 'team') panelTeam(body);
  else if (activePanel === 'library') panelLibrary(body);
  else if (activePanel === 'jobs') {
    if (acc) panelJobs(body, acc);
    else body.innerHTML = '<p class="muted-text">Hãy thêm tài khoản trước.</p>';
  } else if (activePanel === 'downloads') panelDownloads(body);
  else if (activePanel === 'logs') panelLogs(body);
  else if (activePanel === 'settings') panelSettings(body, acc);
  else if (activePanel === 'dashboard') panelDashboard(body);
}


/* ---- Appearance: theme + language (persisted in settings) ---- */
function applyAppearance() {
  const s = (state && state.settings) || {};
  const theme = ['light', 'dark', 'system'].includes(s.theme) ? s.theme : 'system';
  const themeName = ['mono', 'warm', 'midnight'].includes(s.themeName)
    ? s.themeName : 'mono';
  const dark = theme === 'dark' ||
    (theme === 'system' && matchMedia('(prefers-color-scheme: dark)').matches);
  document.documentElement.dataset.theme = dark ? 'dark' : 'light';
  document.documentElement.dataset.themePref = theme;
  document.documentElement.dataset.themeName = themeName;
  const themeNameLabel = { mono: 'Mono', warm: 'Warm', midnight: 'Midnight' }[themeName];
  const tl = $('#theme-label');
  if (tl) tl.textContent = theme === 'dark' ? 'Tối' : theme === 'light' ? 'Sáng' : 'Hệ thống';
  const themeBtn = $('#btn-theme');
  if (themeBtn) themeBtn.dataset.tip = 'Chủ đề ' + themeNameLabel + ' · ' +
    (tl ? tl.textContent : '');
  const lang = s.language === 'en' ? 'en' : 'vi';
  const ll = $('#lang-label');
  if (ll) ll.textContent = lang.toUpperCase();
  document.body.classList.toggle('collapsed', !!s.sidebarCollapsed);
  panelPinned = !!s.panelPinned; updatePanelPin();
  if (typeof updateCollapseToggle === 'function') updateCollapseToggle();
  document.body.classList.toggle('collapsed-grid', s.collapsedLayout === 'grid');
  const layoutLabel = $('#layout-label');
  if (layoutLabel) layoutLabel.textContent =
    s.collapsedLayout === 'grid' ? 'Lưới 2 cột' : '1 cột';
  // UI scale: zoom the app chrome only. The guest page area is never
  // scaled, so it always fills the remaining window frame exactly.
  const uiScale = [80, 90, 100, 110, 125, 150].includes(Number(s.uiScale))
    ? Number(s.uiScale) : 100;
  document.documentElement.style.setProperty('--chrome-zoom', String(uiScale / 100));
  document.documentElement.style.fontSize = (14 * uiScale / 100) + 'px';
  if (window.MuseI18n) window.MuseI18n.setLanguage(lang);
  reportBounds();
}
matchMedia('(prefers-color-scheme: dark)').addEventListener('change', applyAppearance);

/* ---- Dashboard ---- */
function panelDashboard(body) {
  const created = state.accounts.filter((a) => a.created);
  const grants = (state.connectorGrants || []).filter((g) => g.active);
  const downloads = (state.logs.downloads || []).slice(0, 5);
  const health = (a) => sleepModeOf(a) ? sleepLabelOf(a) + ' — vẫn đăng nhập' : a.active ? 'Đang hoạt động' : a.warm ? 'Đang mở sẵn' : 'Chưa mở';
  body.innerHTML = `
    <div class="group"><div class="group-title">Tài khoản</div>
      ${created.length ? created.map((a) => `<div class="row-item clickable dash-acc" data-slot="${a.slot}">
        ${avatarHtml(a)}<span class="grow">${esc(a.name)}
        <span class="sub" style="display:block">Hồ sơ ${esc(profileNameOf(a))} · ${health(a)}</span></span>${tokenBadgesHtml(a)}
        <span class="badge ${a.active && !sleepModeOf(a) ? 'ok' : ''}">${sleepModeOf(a) ? sleepLabelOf(a) + ' — bấm để đánh thức' : a.active ? 'Đang hoạt động' : a.warm ? 'Đang mở sẵn' : 'Chưa mở'}</span>
      </div>`).join('') : '<div class="row-item"><span class="grow muted-text">Chưa có dữ liệu.</span></div>'}
    </div>
    <div class="group"><div class="group-title">Kết nối</div>
      <div class="row-item"><span class="grow">Kết nối</span><span class="badge">${(state.connectors || []).length}</span></div>
      <div class="row-item"><span class="grow">Kết nối đang cấp quyền</span><span class="badge ${grants.length ? 'ok' : ''}">${grants.length}</span></div>
    </div>
    <div class="group"><div class="group-title">Đội Muse phối hợp</div>
      <div class="row-item"><span class="grow">Quy trình Đội Muse</span><span class="badge">${(state.workflows || []).length}</span></div>
      <div class="row-item"><span class="grow">Lịch gửi việc</span><span class="badge">${state.jobs.filter((j) => j.enabled).length}</span></div>
    </div>
    <div class="group"><div class="group-title">File đã tải gần đây</div>
      ${downloads.length ? downloads.map((l) =>
        `<div class="dash-dl">${icon('download')}<span class="dash-dl-main">
          <span class="dash-dl-name" title="${esc(l.filename || '')}">${esc(l.filename || '')}</span>
          <span class="sub">${esc(l.account || '')}${l.size ? ' · ' + teamFmtSize(l.size) : ''} · ${fmtTime(l.time)}</span></span>
          <button class="btn mini dash-dl-open">Mở thư mục</button></div>`).join('')
        : '<div class="row-item"><span class="grow muted-text">Chưa có dữ liệu.</span></div>'}
    </div>`;
  body.querySelectorAll('.dash-acc').forEach((el) => el.onclick = () => {
    const acc = accBySlot(+el.dataset.slot);
    if (acc && sleepModeOf(acc)) wakeAccountFlow(acc);
    else openAccountFlow(+el.dataset.slot);
  });
  body.querySelectorAll('.dash-dl-open').forEach((el) => el.onclick = () =>
    window.api.openDownloads());
}

/* ---- Command palette (Ctrl+K) ---- */
function paletteItems() {
  const items = [];
  for (const a of state.accounts) {
    if (a.created) items.push({ label: a.name,
      sub: sleepModeOf(a) ? sleepLabelOf(a) : 'Tài khoản', icon: 'users',
      run: () => sleepModeOf(a) ? wakeAccountFlow(a)
        : openAccountFlow(a.slot) });
  }
  for (const c of state.connectors || []) {
    items.push({ label: c.name, sub: 'Kết nối', icon: 'plug',
      run: () => setPanel('connectors') });
  }
  const actions = [
    ['Bảng điều khiển', 'dashboard', () => setPanel('dashboard')],
    ['Kết nối', 'connectors', () => setPanel('connectors')],
    ['Lịch gửi việc', 'jobs', () => setPanel('jobs')],
    ['File đã tải', 'downloads', () => setPanel('downloads')],
    ['Nhật ký', 'logs', () => setPanel('logs')],
    ['Cài đặt', 'settings', () => setPanel('settings')],
    ['Thêm tài khoản', 'plus', createAccountFlow],
    ['Sao lưu', 'archive', backupFlow],
    ['Tải media', 'video', mediaModal],
    ['Chỉnh sửa trang (chỉ trên máy)', 'edit', async () => {
      const acc = activeAcc();
      if (acc) await window.api.sandboxPageTool(acc.slot, 'editor');
    }],
    ['Tab ẩn danh mới', 'eyeoff', () => newIncognitoTab()],
    ['Đốt dữ liệu', 'flame', () => burnFlow()],
    ['Hồ sơ · PIN · WireGuard', 'users', profilesModal],
    ['Khôi phục', 'restore', restoreFlow],
    ['Phím tắt', 'list', shortcutsModal],
    ['Trang chủ Muse', 'home', () => window.api.nav('home')],
    ['Tải lại trang', 'refresh', () => reloadActivePage(false)],
  ];
  for (const [label, ic, run] of actions) items.push({ label, sub: 'Menu', icon: ic, run });
  return items;
}
function openPalette() {
  const items = paletteItems();
  const m = modal(`<h2>Tìm kiếm nhanh</h2>
    <div class="field"><input type="text" id="pal-q"
      placeholder="Gõ để tìm tài khoản, kết nối, chức năng…"></div>
    <div id="pal-list"></div>`);
  const list = m.querySelector('#pal-list');
  const q = m.querySelector('#pal-q');
  const render = () => {
    const needle = q.value.trim().toLowerCase();
    const hits = items.filter((i) =>
      !needle || (i.label + ' ' + i.sub).toLowerCase().includes(needle)).slice(0, 12);
    list.innerHTML = hits.length ? hits.map((i, idx) =>
      `<button class="menu-row pal-row" data-i="${idx}">${icon(i.icon)}
       <span class="grow"><span class="menu-label">${esc(i.label)}</span>
       <span class="sub">${esc(i.sub)}</span></span></button>`).join('')
      : '<p class="muted-text">Không tìm thấy kết quả.</p>';
    list.querySelectorAll('.pal-row').forEach((el) => el.onclick = () => {
      closeModal();
      hits[+el.dataset.i].run();
    });
  };
  q.oninput = render;
  q.onkeydown = (e) => {
    if (e.key === 'Enter') {
      const first = list.querySelector('.pal-row');
      if (first) first.click();
    }
  };
  render();
  q.focus();
}

/* ---- Shortcuts, settings export/import, update check ---- */
function shortcutsModal() {
  const rows = [
    ['Ctrl+K', 'Tìm kiếm nhanh'], ['Ctrl+T', 'Tab mới'], ['Ctrl+W', 'Đóng tab'], ['Ctrl+Tab', 'Chuyển tab'],
    ['Ctrl+=/Ctrl+-/Ctrl+0', 'Thu phóng trang'],
    ['Ctrl+F', 'Tìm trong trang'], ['Ctrl+R', 'Tải lại trang'],
    ['Alt+←/Alt+→', 'Quay lại/Tiến'],
  ];
  const m = modal(`<h2>Phím tắt</h2>
    <div class="group">${rows.map(([k, v]) =>
      `<div class="row-item"><span class="grow">${v}</span><kbd>${k}</kbd></div>`).join('')}
    </div>
    <div class="modal-actions"><button class="btn primary" id="sc-close">Đóng</button></div>`);
  m.querySelector('#sc-close').onclick = closeModal;
}
function exportSettings() {
  const data = JSON.stringify({ app: 'MuseLEHA', version: state.version,
    settings: state.settings }, null, 2);
  const a = document.createElement('a');
  a.href = URL.createObjectURL(new Blob([data], { type: 'application/json' }));
  a.download = 'museleha-settings.json';
  a.click();
  URL.revokeObjectURL(a.href);
  toast('Đã xuất cài đặt.');
}
function importSettings() {
  const input = document.createElement('input');
  input.type = 'file';
  input.accept = 'application/json';
  input.onchange = async () => {
    try {
      const parsed = JSON.parse(await input.files[0].text());
      if (!parsed || typeof parsed.settings !== 'object') throw new Error('bad');
      await window.api.saveSettings(parsed.settings);
      state = await window.api.getState();
      applyAppearance();
      renderPanel();
      toast('Đã nhập cài đặt.');
    } catch (_) { toast('File cài đặt không hợp lệ.', true); }
  };
  input.click();
}
async function checkForUpdate(repo) {
  if (!/^[\w.-]+\/[\w.-]+$/.test(repo || '')) {
    return toast('Nhập owner/repo để kiểm tra cập nhật.', true);
  }
  toast('Đang kiểm tra cập nhật…');
  try {
    const res = await fetch(`https://api.github.com/repos/${repo}/releases/latest`,
      { headers: { Accept: 'application/vnd.github+json' } });
    if (!res.ok) throw new Error(String(res.status));
    const rel = await res.json();
    const latest = String(rel.tag_name || '').replace(/^v/, '');
    if (latest && latest !== state.version) {
      toast('Có bản mới: ' + latest);
      if (rel.html_url) openExternalUrl(rel.html_url);
    } else toast('Bạn đang dùng bản mới nhất.');
  } catch (_) { toast('Không kiểm tra được cập nhật.', true); }
}


/* ---- Wiring ---- */
for (const [id, label] of [['btn-add-app', 'Thêm ứng dụng'],
    ['btn-theme', 'Chế độ sáng/tối'], ['btn-lang', 'Ngôn ngữ']]) {
  const el = document.getElementById(id);
  if (el) { el.dataset.tip = label; el.removeAttribute('title'); }
}
/* Add-account lives in Menu + right-click (no chrome button). */
$('#sidebar').addEventListener('contextmenu', (e) => {
  if (e.target.closest('.acc-item')) return; // account menu handles it
  e.preventDefault();
  showMenu(e.clientX, e.clientY, [
    ['Thêm tài khoản', () => createAccountFlow(), '', 'plus'],
    ['Bảng điều khiển', () => setPanel('dashboard'), '', 'grid'],
    ['Cài đặt chung', () => setPanel('settings'), '', 'settings'],
  ]);
});
$('#btn-add-app').onclick = appCatalogFlow;
$('#side-filter').addEventListener('input', (e) => {
  sidebarFilter = e.target.value;
  renderStrip();
});
async function toggleAccountColumn() {
  const collapsed = !document.body.classList.contains('collapsed');
  document.body.classList.toggle('collapsed', collapsed);
  updateCollapseToggle();
  await window.api.saveSettings({ sidebarCollapsed: collapsed });
  state = await window.api.getState();
  applyAppearance(); updateCollapseToggle();
  reportBounds(); setTimeout(reportBounds, 60);
}
function updateCollapseToggle() {
  const btn = $('#btn-collapse'); if (!btn) return;
  const collapsed = document.body.classList.contains('collapsed');
  btn.dataset.tip = collapsed ? 'Mở cột tài khoản (Ctrl+B)' : 'Thu gọn cột tài khoản (Ctrl+B)';
  btn.removeAttribute('title');
  btn.setAttribute('aria-label', btn.dataset.tip);
  btn.setAttribute('aria-expanded', String(!collapsed));
}
$('#btn-collapse').onclick = toggleAccountColumn;
$('#btn-theme').onclick = async () => {
  const order = ['system', 'light', 'dark'];
  const cur = (state.settings && state.settings.theme) || 'system';
  await window.api.saveSettings({ theme: order[(order.indexOf(cur) + 1) % 3] });
  state = await window.api.getState();
  applyAppearance();
};
$('#btn-lang').onclick = async () => {
  const next = state.settings && state.settings.language === 'en' ? 'vi' : 'en';
  await window.api.saveSettings({ language: next });
  location.reload();
};
document.addEventListener('keydown', (e) => {
  if (e.key === 'Escape') {
    if (!$('#ctx-menu').classList.contains('hidden')) {
      $('#ctx-menu').classList.add('hidden');
    } else if (!$('#connector-overlay').classList.contains('hidden')) {
      closeConnectorOverlay();
    } else if ($('#modal-root').innerHTML &&
        !$('#modal-root').dataset.confirm) {
      closeModal();
    } else if (activePanel !== 'closed' ||
        !$('#find-bar').classList.contains('hidden')) {
      closeDrawers();
    }
  } else if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'f') {
    e.preventDefault(); openFindBar();
  } else if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'b') {
    e.preventDefault(); toggleAccountColumn();
  } else if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
    e.preventDefault();
    if ($('#modal-root').innerHTML) closeModal(); else openPalette();
  } else if ((e.ctrlKey || e.metaKey) && (e.key === '=' || e.key === '+')) {
    e.preventDefault(); zoomStep(1);
  } else if ((e.ctrlKey || e.metaKey) && e.key === '-') {
    e.preventDefault(); zoomStep(-1);
  } else if ((e.ctrlKey || e.metaKey) && e.key === '0') {
    e.preventDefault();
    if (state && state.activeSlot) setZoom(state.activeSlot, 100);
  } else if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'r') {
    e.preventDefault(); reloadActivePage(false);
  } else if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 't') {
    e.preventDefault(); newTab();
  } else if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'w') {
    e.preventDefault();
    if (activeApp) closeAppTab(appTabsOf(currentApp().app, currentApp().acc).activeId);
    else if (state && state.activeSlot) closeTab(state.activeSlot, tabsOf(state.activeSlot).activeId);
  } else if (e.ctrlKey && e.key === 'Tab') {
    e.preventDefault(); cycleTab(e.shiftKey);
  }
});
function openFindBar() {
  $('#find-bar').classList.remove('hidden');
  $('#find-input').focus(); $('#find-input').select();
}
$('#tb-find').onclick = openFindBar;
$('#btn-menu').onclick = () => togglePanel('menu');
$('#panel-close').onclick = () => setPanel('closed');
$('#panel-pin').onclick = async () => {
  panelPinned = !panelPinned; updatePanelPin();
  await window.api.saveSettings({ panelPinned });
};
$('#panel-back').onclick = () => setPanel('menu');
$('#empty-add').onclick = createAccountFlow;
/* No Back button in the chrome (1.9.5, saves space): Alt+←,
   mouse back button and the page's own history still work. The
   main process handles Alt+←/→ while the guest page has focus;
   this covers shell focus. */
function navBack() {
  const wv = activeApp && activeAppWebview();
  if (wv) { if (wv.canGoBack()) wv.goBack(); } else window.api.nav('back');
}
function navForward() {
  const wv = activeApp && activeAppWebview();
  if (wv) { if (wv.canGoForward()) wv.goForward(); } else window.api.nav('forward');
}
document.addEventListener('keydown', (e) => {
  if (e.altKey && e.key === 'ArrowLeft') { e.preventDefault(); navBack(); }
  else if (e.altKey && e.key === 'ArrowRight') { e.preventDefault(); navForward(); }
});
document.addEventListener('mousedown', (e) => {
  if (e.button === 3) { e.preventDefault(); navBack(); }
  else if (e.button === 4) { e.preventDefault(); navForward(); }
});
$('#tb-forward').onclick = () => {
  const wv = activeApp && activeAppWebview();
  if (wv) { if (wv.canGoForward()) wv.goForward(); } else window.api.nav('forward');
};
$('#tb-reload').onclick = () => reloadActivePage(false);
const emptyReload = $('#empty-reload');
if (emptyReload) emptyReload.onclick = () => reloadActivePage(true);
$('#tb-home').onclick = () => {
  const cur = currentApp();
  const wv = activeApp && activeAppWebview();
  if (cur && wv) wv.src = cur.app.url; else window.api.nav('home');
};
$('#tb-copy').onclick = async () => {
  const wv = activeApp && activeAppWebview();
  if (wv) { await navigator.clipboard.writeText(wv.getURL()); }
  else await window.api.nav('copy-link');
  toast('Đã sao chép liên kết.');
};
$('#tb-browser').onclick = () => {
  const wv = activeApp && activeAppWebview();
  if (wv) openExternalUrl(wv.getURL());
  else window.api.nav('open-browser');
};
const gBtn = $('#btn-google-browser');
if (gBtn) gBtn.onclick = () => {
  const wv = activeApp && activeAppWebview();
  const url = googleFallbackUrl || (wv && wv.getURL()) || 'https://mail.google.com/';
  openExternalUrl(url);
};
const gHide = $('#btn-google-hide');
if (gHide) gHide.onclick = () => $('#google-fallback').classList.add('hidden');
$('#tb-zoom-in').onclick = () => zoomStep(1);
$('#tb-zoom-out').onclick = () => zoomStep(-1);
$('#tb-zoom-label').onclick = () => {
  if (activeApp) {
    const cur = currentApp();
    if (cur) { cur.acc.zoom = 100; const wv = activeAppWebview();
      if (wv) { try { wv.setZoomFactor(1); } catch (_) {} }
      $('#tb-zoom-label').textContent = '100%';
      persistAppTabs(cur.app, cur.acc); }
  } else if (state && state.activeSlot) setZoom(state.activeSlot, 100);
};
const findBar = $('#find-bar');
$('#find-input').addEventListener('input', (e) => window.api.nav('find:' + e.target.value));
$('#find-input').addEventListener('keydown', (e) => {
  if (e.key === 'Escape') { findBar.classList.add('hidden'); reportBounds(); window.api.nav('find:'); }
});
$('#find-close').onclick = () => { findBar.classList.add('hidden'); reportBounds(); window.api.nav('find:'); };

window.api.onEvent((ev) => {
  if (ev.type === 'ensure-webview') { ensureWebview(ev.slot); syncWebviews(); }
  else if (ev.type === 'destroy-webview') { destroyWebview(ev.slot); syncWebviews(); }
  else if (ev.type === 'destroy-connector-webview') closeConnectorOverlay();
  else if (ev.type === 'destroy-app-webviews') {
    for (const [key, wv] of [...appWebviews]) {
      if (!ev.appId || wv.dataset.app === ev.appId) { wv.remove(); appWebviews.delete(key); }
    }
    if (ev.appId) {
      for (const key of [...appTabState.keys()]) {
        if (key.startsWith(ev.appId + ':')) appTabState.delete(key);
      }
    }
  }
  else if (ev.type === 'tab-new') newTab();
    else if (ev.type === 'tab-new-url') {
      if (ev.slot && ev.slot !== state.activeSlot) {
        window.api.openAccount(ev.slot);
        setTimeout(() => newTab(ev.slot, ev.url), 350);
      } else newTab(ev.slot, ev.url);
    }
  else if (ev.type === 'tab-close') {
    if (activeApp) closeAppTab(appTabsOf(currentApp().app, currentApp().acc).activeId);
    else if (state && state.activeSlot) closeTab(state.activeSlot, tabsOf(state.activeSlot).activeId);
  }
  else if (ev.type === 'tab-cycle') cycleTab(ev.shift);
  else if (ev.type === 'tab-title' && ev.slot && ev.tabId) {
    const tab = tabsOf(ev.slot).tabs.find((t) => t.id === ev.tabId);
    if (tab) {
      const a = accBySlot(ev.slot);
      const name = TabTitle.chatName(ev.name, a && a.name);
      let changed = false;
      if (ev.url && TabTitle.threadKey(ev.url) !== TabTitle.threadKey(tab.url)) {
        tab.url = ev.url;
        tab.autoTitle = '';
        tab.customTitle = namesOf(ev.slot)[TabTitle.threadKey(ev.url)] || '';
        changed = true;
      }
      if (name && name !== tab.autoTitle) { tab.autoTitle = name; changed = true; }
      if (changed) {
        if (ev.slot === (state && state.activeSlot)) renderTabs();
        persistTabs(ev.slot);
      }
    }
  }
  else if (ev.type === 'auth-popup-closed') {
    // Sign-in popup closed: cookies landed in this partition. If
    // the visible page is still on a sign-in screen, refresh once.
    syncWebviews();
    const wv = currentWebview();
    try {
      const url = wv && wv.getURL && wv.getURL();
      // No auto-reload after popup close (1.8.17): user reloads manually.
    } catch (_) {}
  }
  else if (ev.type === 'team-message') {
    window.api.getState().then((s) => {
      state = s;
      if (window.__renderTeamDrawer) window.__renderTeamDrawer();
      if (activePanel === 'team') renderPanel();
    });
  }
  else if (ev.type === 'page-click') closeDrawers();
  else if (ev.type === 'window-state') setMaximizedIcon(ev.maximized);
  else if (ev.type === 'palette-open') openPalette();
  else if (ev.type === 'pin-required') {
    const pr = profilesList().find((x) => x.id === ev.profileId)
      || { id: ev.profileId, name: ev.profileName || 'Hồ sơ' };
    pinUnlockFlow(pr).then((ok) => {
      if (ok && ev.slot) window.api.openAccount(ev.slot);
    });
  }
  else if (ev.type === 'media-queue') {
    if (state) state.mediaQueue = ev.items;
    renderMediaQueue();
    if (activePanel === 'downloads') renderPanel();
  }
  else if (ev.type === 'zoom-step') zoomStep(ev.dir);
  else if (ev.type === 'zoom-reset') {
    if (state && state.activeSlot) setZoom(state.activeSlot, 100);
  }
  else if (ev.type === 'state') {
    const prevSlot = state && state.activeSlot;
    state = ev.state;
    if (state.activeSlot && state.activeSlot !== prevSlot) {
      scheduleTokenRefresh(state.activeSlot, 0);
    }
    const fixed = StateRecovery.repairActiveState(state);
    if (fixed.repaired && fixed.activeSlot && !activeApp) {
      state.activeSlot = fixed.activeSlot;
      window.api.openAccount(fixed.activeSlot);
    }
    applyAppearance(); renderStrip(); renderTabs(); syncWebviews();
    if (activePanel !== 'closed') renderPanel();
  }
  else if (ev.type === 'reload-request') reloadActivePage(false);
  else if (ev.type === 'nav-state' && state && ev.slot === state.activeSlot) {
    $('#url-text').textContent = ev.url || 'muse.ai';
    $('#tb-forward').disabled = !ev.canForward;
  } else if (ev.type === 'loading' && state && ev.slot === state.activeSlot) {
    $('#progress-bar').style.width = ev.loading ? '70%' : '0';
  } else if (ev.type === 'download') {
    /* Silent downloads (1.9.11): started/completed/interrupted are
       reported only by the OS notification/download panel, never
       by an in-app toast. History stays in File đã tải. */
  } else if (ev.type === 'auto-approve') {
    if (ev.action === 'clicked') {
      toast('Đã tự duyệt', false, { chip: true, ms: 1800, force: true });
    } else if (ev.action === 'skipped-payment') {
      toast('Cần bạn duyệt (liên quan thanh toán)', true, { force: true });
    }
  } else if (ev.type === 'find-open') {
    findBar.classList.remove('hidden'); reportBounds();
    $('#find-input').focus();
    $('#find-input').select();
  } else if (ev.type === 'team-transfer') {
    window.api.getState().then((s) => { state = s; if (activePanel === 'team') renderPanel(); });
  } else if (ev.type === 'logs') {
    window.api.getState().then((s) => { state = s; renderPanel(); });
  }
});
$('#tab-add').onclick = () => newTab();
// Tab names: page-title events only; no polling.
// Spellcheck permanently off in the shell UI too.
(function noSpellcheck() {
  const kill = () => document.querySelectorAll('textarea, input, [contenteditable]')
    .forEach((el) => el.setAttribute('spellcheck', 'false'));
  kill();
  let pending = false;
  new MutationObserver(() => {
    if (pending) return; pending = true;
    setTimeout(() => { pending = false; kill(); }, 800);
  }).observe(document.body, { childList: true, subtree: true });
})();
$('#connector-close').onclick = closeConnectorOverlay;
$('#connector-reload').onclick = () => { if (connectorView) try { connectorView.reload(); } catch (_) {} };
/* Windows Snap / narrow widths: auto-collapse the sidebar below
 * 900px (half/quarter snap, small monitors); the user's own collapse
 * setting is untouched and restored when the window widens again. */
const snapQuery = matchMedia('(max-width: 899px)');
const applySnap = () => document.body.classList.toggle('auto-collapsed', snapQuery.matches);
snapQuery.addEventListener('change', applySnap);
applySnap();
window.api.getState().then((s) => {
  state = s; applyAppearance();
  activeApp = null;
  renderStrip(); syncWebviews();
  if (state.activeSlot) scheduleTokenRefresh(state.activeSlot, 0);
});

/* ---- 1.8.5: custom Master UI dropdowns (zero native <select>) ----
 * Every native select is hidden and replaced by a rounded button +
 * card menu: icon, label, check on the selected row, hover, dark/
 * light via theme vars, arrows/Enter/Esc keyboard, click-outside
 * close. The hidden select stays the source of truth, so existing
 * value reads and onchange handlers keep working unchanged. */
(function customDropdowns() {
  const CHEV = '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M6 9l6 6 6-6"/></svg>';
  const CHECK = '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M5 12.5l4.5 4.5L19 7.5"/></svg>';
  let openMenu = null;
  function closeMenu() {
    if (openMenu) { openMenu.menu.remove(); openMenu.btn.setAttribute('aria-expanded', 'false'); openMenu = null; }
  }
  document.addEventListener('click', (e) => {
    if (openMenu && !openMenu.wrap.contains(e.target) && !openMenu.menu.contains(e.target)) closeMenu();
  }, true);
  document.addEventListener('keydown', (e) => { if (e.key === 'Escape') closeMenu(); }, true);
  window.addEventListener('resize', closeMenu);
  function labelOf(sel) {
    const o = sel.options[sel.selectedIndex];
    return o ? o.textContent.trim() : '';
  }
  function enhance(sel) {
    if (sel.dataset.ddDone) return;
    sel.dataset.ddDone = '1';
    const wrap = document.createElement('span');
    wrap.className = 'dd-wrap';
    sel.parentNode.insertBefore(wrap, sel);
    wrap.appendChild(sel);
    sel.classList.add('dd-native');
    sel.setAttribute('aria-hidden', 'true');
    sel.tabIndex = -1;
    const btn = document.createElement('button');
    btn.type = 'button';
    btn.className = 'dd-btn';
    btn.setAttribute('aria-haspopup', 'listbox');
    btn.setAttribute('aria-expanded', 'false');
    if (sel.id) btn.dataset.for = sel.id;
    const sync = () => {
      btn.innerHTML = '<span class="dd-label"></span>' + CHEV;
      btn.querySelector('.dd-label').textContent = labelOf(sel);
      btn.disabled = sel.disabled;
    };
    sync();
    wrap.appendChild(btn);
    sel.addEventListener('change', sync);
    new MutationObserver(sync).observe(sel, { childList: true, subtree: true, attributes: true });
    function choose(value) {
      if (sel.value !== value) {
        sel.value = value;
        sel.dispatchEvent(new Event('input', { bubbles: true }));
        sel.dispatchEvent(new Event('change', { bubbles: true }));
      }
      sync(); closeMenu(); btn.focus();
    }
    function open() {
      closeMenu();
      const menu = document.createElement('div');
      menu.className = 'dd-menu';
      menu.setAttribute('role', 'listbox');
      [...sel.options].forEach((o) => {
        const row = document.createElement('button');
        row.type = 'button';
        row.className = 'dd-row' + (o.value === sel.value ? ' selected' : '');
        row.setAttribute('role', 'option');
        row.setAttribute('aria-selected', o.value === sel.value ? 'true' : 'false');
        row.disabled = o.disabled;
        row.innerHTML = '<span class="dd-row-label"></span><span class="dd-check">' +
          (o.value === sel.value ? CHECK : '') + '</span>';
        row.querySelector('.dd-row-label').textContent = o.textContent.trim();
        row.onclick = () => choose(o.value);
        menu.appendChild(row);
      });
      document.body.appendChild(menu);
      const r = btn.getBoundingClientRect();
      menu.style.minWidth = Math.max(r.width, 180) + 'px';
      menu.style.left = Math.min(r.left, innerWidth - menu.offsetWidth - 8) + 'px';
      const below = innerHeight - r.bottom;
      menu.style.top = (below > menu.offsetHeight + 12 || below > r.top
        ? r.bottom + 6 : r.top - menu.offsetHeight - 6) + 'px';
      btn.setAttribute('aria-expanded', 'true');
      openMenu = { menu, btn, wrap };
      const rows = [...menu.querySelectorAll('.dd-row:not(:disabled)')];
      let idx = Math.max(0, rows.findIndex((x) => x.classList.contains('selected')));
      const paint = () => rows.forEach((x, i) => x.classList.toggle('active', i === idx));
      paint();
      menu.tabIndex = -1; menu.focus();
      menu.addEventListener('keydown', (e) => {
        if (e.key === 'ArrowDown') { e.preventDefault(); idx = Math.min(rows.length - 1, idx + 1); paint(); rows[idx].scrollIntoView({ block: 'nearest' }); }
        else if (e.key === 'ArrowUp') { e.preventDefault(); idx = Math.max(0, idx - 1); paint(); rows[idx].scrollIntoView({ block: 'nearest' }); }
        else if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); rows[idx].click(); }
        else if (e.key === 'Escape') { e.preventDefault(); closeMenu(); btn.focus(); }
        else if (e.key === 'Tab') closeMenu();
      });
    }
    btn.onclick = (e) => {
      e.stopPropagation();
      if (openMenu && openMenu.btn === btn) closeMenu(); else open();
    };
    btn.addEventListener('keydown', (e) => {
      if (e.key === 'ArrowDown' || e.key === 'Enter' || e.key === ' ') { e.preventDefault(); open(); }
    });
  }
  function sweep(root) {
    (root.querySelectorAll ? root.querySelectorAll('select:not([data-dd-done])') : [])
      .forEach(enhance);
  }
  sweep(document);
  new MutationObserver((muts) => {
    for (const m of muts) for (const n of m.addedNodes) {
      if (n.nodeType !== 1) continue;
      if (n.tagName === 'SELECT') enhance(n); else sweep(n);
    }
  }).observe(document.body, { childList: true, subtree: true });
})();

/* ---- 1.8.5: right Team drawer — direct talk + file/product exchange ----
 * Two coordination modes: "Bạn điều phối" (you assign/files/approve
 * the whole team) and "Muse chính điều phối" (you talk only to the
 * main Muse, it assigns/collects/reports). Mode + display name
 * persist in settings; default display name is the generic "Bạn". */
(function teamDrawer() {
  const drawer = $('#team-drawer');
  if (!drawer) return;
  let files = [];
  let threadFilter = 'all';
  let replyTo = null;
  const mode = () => (state && state.settings && state.settings.teamMode) || 'user';
  const userName = () => (state && state.settings && state.settings.userDisplayName) || 'Bạn';
  const statusText = {
    sending: 'Đang chuyển tiếp…', sent: 'Đã chuyển tiếp',
    'awaiting-approval': 'Chờ duyệt', approved: 'Đã duyệt',
    rejected: 'Đã từ chối', failed: 'Chưa gửi được',
    collected: 'Đã thu sản phẩm',
  };
  function messageHtml(m) {
    const mine = m.from && m.from.kind === 'user';
    const product = m.kind === 'product';
    const filesHtml = (m.files || []).map((f) => f.thumb || f.image
      ? `<span class="team-file-card">${f.thumb
          ? `<img src="${esc(f.thumb)}" alt="">` : icon('grid')}
          <small>${esc(f.name)}${f.size ? ' · ' + teamFmtSize(f.size) : ''}</small></span>`
      : `<span class="team-file-card">${icon('folder')}
          <small>${esc(f.name)}${f.size ? ' · ' + teamFmtSize(f.size) : ''}</small></span>`
    ).join('');
    return `<article class="team-bubble ${mine ? 'mine' : ''} ${product ? 'product' : ''}"
        data-id="${esc(m.id)}">
      <header><span class="team-dot" style="background:${esc((m.from || {}).color || '#0e7c86')}"></span>
        <b>${esc((m.from || {}).label || 'Bạn')}</b>
        ${m.to && m.to.length ? `<span class="team-to">→ ${esc(m.to.join(', '))}</span>` : ''}
        <time>${fmtTime(m.time)}</time></header>
      ${m.replyTo ? '<div class="team-reply-ref">Trả lời tin trước</div>' : ''}
      ${m.text ? `<p>${esc(m.text)}</p>` : ''}
      ${filesHtml ? `<div class="team-file-cards">${filesHtml}</div>` : ''}
      <footer><span class="badge ${m.status === 'failed' ? 'danger' : ''}">${esc(statusText[m.status] || m.status || '')}</span>
        ${m.detail ? `<span class="team-detail">${esc(m.detail)}</span>` : ''}
        <button class="btn mini team-reply-btn" data-id="${esc(m.id)}">Trả lời</button>
        ${m.status === 'awaiting-approval' ? `
          <button class="btn mini primary team-approve" data-id="${esc(m.id)}">Duyệt${product ? ' sản phẩm' : ' & gửi'}</button>
          <button class="btn mini team-reject" data-id="${esc(m.id)}">Từ chối</button>` : ''}
      </footer></article>`;
  }
  function renderTeamDrawer() {
    if (!state) return;
    const m = mode();
    $('#team-mode-user').classList.toggle('on', m === 'user');
    $('#team-mode-main').classList.toggle('on', m === 'main');
    const nameEl = $('#team-user-name');
    if (document.activeElement !== nameEl) nameEl.value = userName();
    $('#team-user-avatar').textContent = (userName()[0] || 'B').toUpperCase();
    const created = state.accounts.filter((a) => a.created);
    const target = $('#team-target');
    const prev = target.value;
    const mainSlot = state.mainApproverSlot;
    target.innerHTML = (m === 'main'
      ? `<option value="${mainSlot || (created[0] && created[0].slot) || ''}">Muse chính${mainSlot ? ': ' + esc(accountName(mainSlot)) : ''}</option>`
      : `<option value="all">Tất cả Muse + ứng dụng</option>` +
        created.map((a) => `<option value="${a.slot}">${esc(a.name || ('Tài khoản ' + a.slot))}</option>`).join('') +
        (state.apps || []).flatMap((app) => (app.accounts || []).map((acc) =>
          `<option value="app:${app.id}:${acc.id}">${esc(app.name)} · ${esc(acc.name)}</option>`)).join(''));
    if ([...target.options].some((o) => o.value === prev)) target.value = prev;
    // Presence: user + every Muse + every app account, one frame.
    const members = teamMembers();
    const appMembers = (state.apps || []).flatMap((app) =>
      (app.accounts || []).map((acc) => ({
        name: app.name + ' · ' + acc.name, color: app.color || '#666',
        role: 'Ứng dụng', presence: 'idle',
        presenceLabel: 'Mở app để nhận việc' })));
    const allMembers = [
      { name: userName(), color: '#0e7c86', role: 'Chủ đội · Duyệt',
        presence: 'online', presenceLabel: 'Đang điều phối', active: true },
      ...members, ...appMembers];
    $('#team-members').innerHTML = allMembers.map(teamMemberChipHtml).join('');
    const typing = allMembers.filter((x) => x.presence === 'typing');
    const working = allMembers.filter((x) => x.presence === 'working');
    $('#team-presence').innerHTML =
      (typing.length
        ? `<span class="team-typing">${esc(typing.map((x) => x.name).join(', '))} đang soạn/đang trả lời…</span>`
        : working.length
          ? `<span class="team-typing">${esc(working.map((x) => x.name).join(', '))} đang làm việc</span>`
          : '<span class="muted-text">Mọi người trong cùng một khung trao đổi.</span>');
    const wfs = state.workflows || [];
    $('#team-pipeline').innerHTML = wfs.length
      ? wfs.map((wf) => `<div class="team-pipe"><b>${esc(wf.name)}</b>${teamStepperHtml(wf.pipeline && wf.pipeline.step, wf.pipeline && wf.pipeline.status === 'done')}<span class="team-pipe-roles">${esc(accountName(wf.roles.lam))} · ${esc(accountName(wf.roles.kiem))} · ${esc(accountName(wf.roles.chot))}</span>${wf.pipeline ? `<span class="badge">${esc(wf.pipeline.status || '')}</span>` : ''}</div>`).join('')
      : '<div class="workflow-empty"><b>Chưa có quy trình</b><span>Giao việc trực tiếp ở khung bên dưới.</span></div>';
    // Threads + chronological common feed.
    const messages = TeamModel.sortMessages(state.teamChat || []);
    const threads = TeamModel.threadsOf(messages);
    const threadSel = $('#team-thread');
    const prevThread = threadFilter;
    const otherThreads = threads.filter((t) => t.id !== 'direct');
    threadSel.innerHTML = '<option value="">Chủ đề khác…</option>' +
      otherThreads.map((t) =>
        `<option value="${esc(t.id)}">${esc(t.label)} (${t.count})</option>`).join('');
    threadFilter = (prevThread === 'all' || prevThread === 'direct' ||
      otherThreads.some((t) => t.id === prevThread)) ? prevThread : 'all';
    threadSel.value = (threadFilter === 'all' || threadFilter === 'direct')
      ? '' : threadFilter;
    const segAll = $('#team-thread-all');
    const segDirect = $('#team-thread-direct');
    if (segAll) segAll.classList.toggle('on', threadFilter === 'all');
    if (segDirect) segDirect.classList.toggle('on', threadFilter === 'direct');
    const pending = messages.filter((x) => x.status === 'awaiting-approval').length;
    $('#team-pending-badge').textContent = pending ? pending + ' chờ duyệt' : '';
    const legacy = [];
    for (const t of state.teamTransfers || []) {
      if (!messages.some((x) => (x.files || []).some((f) => f.name === t.name))) {
        legacy.push({ id: 'legacy-' + t.id, time: t.time, kind: 'product',
          threadId: t.workflowId ? 'wf:' + t.workflowId : 'direct',
          threadLabel: t.workflow || 'Trao đổi chung',
          from: { kind: 'muse', slot: t.fromSlot,
            label: accountName(t.fromSlot) || 'Hệ thống', color: '#0e7c86' },
          to: t.toSlot ? [accountName(t.toSlot)] : [],
          text: t.name || 'File', files: [{ name: t.name, size: t.size }],
          status: t.status === 'collected' ? 'awaiting-approval' : 'sent',
          detail: (t.status || '') + ' ' + (t.progress || 0) + '%' });
      }
    }
    const feed = TeamModel.sortMessages([...messages, ...legacy])
      .filter((x) => threadFilter === 'all' || x.threadId === threadFilter);
    const feedEl = $('#team-feed');
    const nearBottom = feedEl.scrollHeight - feedEl.scrollTop -
      feedEl.clientHeight < 120;
    feedEl.innerHTML = feed.length ? feed.slice(-120).map(messageHtml).join('')
      : '<div class="team-msg"><span>Chưa có trao đổi nào. Nhắn ở ô dưới để giao việc cho cả đội.</span></div>';
    if (nearBottom) feedEl.scrollTop = feedEl.scrollHeight;
    feedEl.querySelectorAll('.team-reply-btn').forEach((b) => {
      b.onclick = () => {
        replyTo = b.dataset.id;
        const chip = $('#team-reply');
        chip.classList.remove('hidden');
        chip.innerHTML = 'Đang trả lời một tin trong khung chung ' +
          '<button class="btn mini" id="team-reply-cancel">Huỷ</button>';
        chip.querySelector('#team-reply-cancel').onclick = () => {
          replyTo = null; chip.classList.add('hidden');
        };
        $('#team-msg').focus();
      };
    });
    feedEl.querySelectorAll('.team-approve,.team-reject').forEach((b) => {
      b.onclick = async () => {
        const approve = b.classList.contains('team-approve');
        if (String(b.dataset.id).startsWith('legacy-')) {
          toast(approve ? 'Đã duyệt sản phẩm.' : 'Đã từ chối sản phẩm.');
          b.closest('.team-bubble').style.opacity = approve ? '1' : '.45';
          return;
        }
        const r = await window.api.teamChatDecide(b.dataset.id, approve);
        toast(r.ok ? (approve ? 'Đã duyệt.' : 'Đã từ chối.')
          : (r.error || 'Không xử lý được.'), !r.ok);
        state = await window.api.getState(); renderTeamDrawer();
      };
    });
  }
  window.__renderTeamDrawer = renderTeamDrawer;
  function toggle(force) {
    const show = force !== undefined ? force : drawer.classList.contains('hidden');
    drawer.classList.toggle('hidden', !show);
    if (show) renderTeamDrawer();
  }
  window.__toggleTeamDrawer = toggle;
  $('#btn-team-drawer').onclick = (e) => { e.stopPropagation(); toggle(); };
  $('#team-close').onclick = () => toggle(false);
  document.addEventListener('keydown', (e) => { if (e.key === 'Escape') toggle(false); });
  document.addEventListener('click', (e) => {
    if (!drawer.classList.contains('hidden') && !drawer.contains(e.target) &&
        !e.target.closest('.dd-menu, .dd-wrap') &&
        e.target.id !== 'btn-team-drawer' && !$('#btn-team-drawer').contains(e.target)) toggle(false);
  }, true);
  async function setMode(m) {
    if (state) { state.settings.teamMode = m; await window.api.saveSettings({ teamMode: m }); }
    renderTeamDrawer();
  }
  $('#team-mode-user').onclick = () => setMode('user');
  $('#team-mode-main').onclick = () => setMode('main');
  $('#team-user-name').addEventListener('change', async (e) => {
    const v = e.target.value.trim() || 'Bạn';
    if (state) { state.settings.userDisplayName = v; await window.api.saveSettings({ userDisplayName: v }); }
    renderTeamDrawer();
  });
  $('#team-thread').addEventListener('change', (e) => {
    if (!e.target.value) return;
    threadFilter = e.target.value; renderTeamDrawer();
  });
  const segAllBtn = $('#team-thread-all');
  const segDirectBtn = $('#team-thread-direct');
  if (segAllBtn) segAllBtn.onclick = () => {
    threadFilter = 'all'; renderTeamDrawer();
  };
  if (segDirectBtn) segDirectBtn.onclick = () => {
    threadFilter = 'direct'; renderTeamDrawer();
  };
  function addFiles(list) {
    for (const f of list) files.push(f);
    $('#team-previews').innerHTML = files.map((f) =>
      f.type && f.type.startsWith('image/')
        ? `<span class="team-thumb"><img src="${URL.createObjectURL(f)}" alt=""><small>${esc(f.name)}</small></span>`
        : `<span class="team-thumb file"><small>${esc(f.name)}</small></span>`).join('');
  }
  $('#team-files').addEventListener('change', (e) => addFiles([...e.target.files]));
  const drop = $('#team-drop');
  drop.addEventListener('dragover', (e) => { e.preventDefault(); drop.classList.add('over'); });
  drop.addEventListener('dragleave', () => drop.classList.remove('over'));
  drop.addEventListener('drop', (e) => { e.preventDefault(); drop.classList.remove('over'); addFiles([...e.dataTransfer.files]); });
  drawer.addEventListener('paste', (e) => {
    const fs2 = [...(e.clipboardData.files || [])];
    if (fs2.length) addFiles(fs2);
  });
  async function sendTeam() {
    const msg = $('#team-msg').value.trim();
    if (!msg && !files.length) return toast('Nhập nội dung hoặc đính kèm file.', true);
    const paths = files.map((f) => window.api.pathForFile(f)).filter(Boolean);
    const tv = $('#team-target').value;
    const autoRelay = $('#team-auto-relay').checked;
    const threadId = threadFilter !== 'all' ? threadFilter : 'direct';
    const threadLabel = threadId === 'direct' ? 'Trao đổi chung'
      : ($('#team-thread').selectedOptions[0] || {}).textContent || 'Chủ đề';
    $('#team-send-now').disabled = true;
    try {
      const r = await window.api.teamSendPaths({
        paths, message: msg, autoRelay, threadId, threadLabel,
        replyTo: replyTo || '',
        all: tv === 'all',
        targets: tv === 'all' || tv.startsWith('app:') ? [] : [Number(tv)],
        appTargets: tv === 'all'
          ? (state.apps || []).flatMap((app) => (app.accounts || [])
              .map((acc) => app.id + ':' + acc.id))
          : tv.startsWith('app:') ? [tv.slice(4)] : [],
      });
      if (!r.ok && !r.held) return toast(r.error || 'Không gửi được.', true);
      toast(r.held ? 'Đã đăng vào khung chung, chờ duyệt trước khi chuyển tiếp.'
        : 'Đã đăng vào khung chung và chuyển tiếp cho đội.');
      files = []; $('#team-previews').innerHTML = ''; $('#team-msg').value = '';
      replyTo = null; $('#team-reply').classList.add('hidden');
      state = await window.api.getState(); renderTeamDrawer();
    } finally { $('#team-send-now').disabled = false; }
  }
  $('#team-send-now').onclick = sendTeam;
  $('#team-msg').addEventListener('keydown', (e) => {
    const enterToSend = !state || !state.settings ||
      state.settings.enterToSend !== false;
    if (e.key === 'Enter' && !e.isComposing &&
        ((enterToSend && !e.shiftKey) || (!enterToSend && e.shiftKey))) {
      e.preventDefault(); sendTeam();
    }
  });
  // Resizable width (drag left edge), persisted locally.
  const savedW = Number(localStorage.getItem('teamDrawerWidth')) || 420;
  drawer.style.width = Math.min(680, Math.max(320, savedW)) + 'px';
  $('#team-resize').addEventListener('mousedown', (e) => {
    e.preventDefault();
    const move = (ev) => {
      const w = Math.min(680, Math.max(320, innerWidth - ev.clientX));
      drawer.style.width = w + 'px'; localStorage.setItem('teamDrawerWidth', w);
    };
    const up = () => { removeEventListener('mousemove', move); removeEventListener('mouseup', up); };
    addEventListener('mousemove', move); addEventListener('mouseup', up);
  });
})();

/* ---- 1.8.5: two-column left sidebar ----
 * Column 1: app rail (Muse, Gmail, Facebook, Zalo, ChatGPT, custom
 * apps, add app). Column 2: accounts of the selected app. */
(function twoColumnSidebar() { return; // Muse-only: no left auxiliary sidebar
  const sidebar = $('#sidebar');
  if (!sidebar || $('#app-rail')) return;
  const rail = document.createElement('div');
  rail.id = 'app-rail';
  const col = document.createElement('div');
  col.id = 'acc-col';
  const brand = $('#brand');
  const museBtn = document.createElement('button');
  museBtn.id = 'rail-muse';
  museBtn.className = 'rail-app active';
  museBtn.dataset.tip = 'Muse';
  museBtn.setAttribute('aria-label', 'Muse');
  museBtn.innerHTML = '<img src="logo.png" alt="">'; // icon-only, tooltip = title
  museBtn.onclick = () => {
    activeApp = null;
    if (window.api.setActiveApp) window.api.setActiveApp(null);
    if (state && state.activeSlot) window.api.openAccount(state.activeSlot);
    renderStrip(); syncWebviews();
  };
  rail.appendChild(brand);
  rail.appendChild(museBtn);
  rail.appendChild($('#app-strip'));
  rail.appendChild($('#btn-add-app'));
  const title = document.createElement('div');
  title.id = 'acc-col-title';
  title.innerHTML = '<span id="acc-col-name">Muse</span>';
  col.appendChild(title);
  col.appendChild($('#side-search'));
  col.appendChild($('#side-scroll'));
  col.appendChild($('#side-foot'));
  title.appendChild(brand.querySelector('#btn-collapse'));
  sidebar.appendChild(rail);
  sidebar.appendChild(col);
  sidebar.querySelectorAll('.side-label').forEach((el) => el.remove());
})();

/* ---- 1.8.6: frameless window controls ---- */
function setMaximizedIcon(maximized) {
  const btn = document.querySelector('#wc-max');
  if (!btn) return;
  btn.title = maximized ? 'Khôi phục' : 'Phóng to';
  btn.setAttribute('aria-label', btn.title);
  btn.innerHTML = maximized
    ? '<svg viewBox="0 0 24 24" aria-hidden="true"><rect x="8" y="8" width="11" height="11" rx="1.5"/><path d="M5 15V6a2 2 0 0 1 2-2h9"/></svg>'
    : '<svg viewBox="0 0 24 24" aria-hidden="true"><rect x="6" y="6" width="12" height="12" rx="1.5"/></svg>';
}
(function windowControls() {
  const wire = (id, action) => {
    const el = document.querySelector(id);
    if (el) el.onclick = async () => {
      const r = await window.api.windowControl(action);
      if (r) setMaximizedIcon(r.maximized);
    };
  };
  wire('#wc-min', 'minimize');
  wire('#wc-max', 'maximize-toggle');
  wire('#wc-close', 'close');
  const bar = document.querySelector('#titlebar');
  if (bar) bar.addEventListener('dblclick', async (e) => {
    if (e.target.closest('#window-controls')) return;
    const r = await window.api.windowControl('maximize-toggle');
    if (r) setMaximizedIcon(r.maximized);
  });
})();
