'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/**
 * Remaining-token percent reader: TWO meters, light automatic read.
 *
 * muse.ai Settings -> General -> Usage shows two meters, e.g.
 * "Free plan - 21% used / Weekly limit resets on ..." and
 * "Additional tokens - 0% used (31B tokens left)". Both are read
 * and shown as two badges: weekly (tokenPercent, ring colour) and
 * additional (tokenAdditionalPercent, "+" badge). Unknown stays
 * unknown (-1 -> "--"); values are never invented or merged.
 *
 * LIGHT automatic read only (post-1.9.6 direction): no deep chunk
 * scan, no HTML/RSC seeding fetches, no /api probing, no retry
 * timers, no polling, no page reload/navigation. One automatic
 * attempt, triggered by account open/switch/page load-finish,
 * does at most:
 *  1. Parse payloads already embedded in the page
 *     (__NEXT_DATA__ / RSC flight) -- zero network.
 *  2. One POST to the Usage dialog's own subscription action
 *     (fetchSubscriptionAction) when its id is already cached
 *     from an earlier successful read.
 *  3. If no cached id: check at most 6 already-loaded
 *     settings/subscription/usage chunks (browser cache) for the
 *     action id, then one POST per candidate (max 2).
 *  4. Light DOM read of dialog/menu/header/nav text only
 *     (covers the Usage dialog whenever it is open).
 * A failed attempt simply stops; the next open/switch/load-finish
 * (after a short fail gap) may try again. Manual fallback stays:
 * right-click account -> "Làm mới % token" / "Mở Usage" (opens
 * Settings -> General -> Usage, which also loads the settings
 * chunk so the action id can be cached for later light reads).
 * The last known pair is cached per account by the shell.
 */
(function (root, factory) {
  const api = factory();
  if (typeof module === 'object' && module.exports) module.exports = api;
  else root.TokenUsage = api;
})(typeof self !== 'undefined' ? self : this, function () {
  function clamp(n) {
    n = Math.round(Number(n));
    return Number.isFinite(n) ? Math.max(0, Math.min(100, n)) : -1;
  }
  function num(s) {
    return parseFloat(String(s).replace(',', '.'));
  }
  /**
   * Remaining percents from UI text: {weekly, additional}, -1 when
   * a meter is absent. The nearest meter label before each match
   * decides which badge it belongs to, so the additional meter is
   * never mistaken for weekly (and vice versa).
   */
  function parseTextPair(text) {
    const s = String(text || '').replace(/\s+/g, ' ');
    const out = { weekly: -1, additional: -1 };
    if (!s || s.indexOf('%') < 0 && !/tokens?\s*(left|remaining)/i.test(s)) {
      if (!/[\d.,]+\s*(?:\/|of|trên)\s*[\d.,]+\s*(tokens?|credits?)/i.test(s)) return out;
    }
    const patterns = [
      [/(\d{1,3}(?:[.,]\d+)?)\s*%\s*(?:used|đã dùng|đã sử dụng)/gi, 'used', 1],
      [/(?:used|đã dùng|đã sử dụng)\D{0,20}?(\d{1,3}(?:[.,]\d+)?)\s*%/gi, 'used', 1],
      [/(\d{1,3}(?:[.,]\d+)?)\s*%\s*(?:of|trên|của)\s+[^.]{0,48}?(?:limit|allowance|quota|giới hạn|hạn mức)/gi, 'used', 1],
      [/(?:usage|mức sử dụng|sử dụng)\D{0,24}?(\d{1,3}(?:[.,]\d+)?)\s*%/gi, 'used', 1],
      [/(\d{1,3}(?:[.,]\d+)?)\s*%\s*(?:remaining|left|còn lại)/gi, 'remaining', 1],
      [/(?:remaining|left|còn lại|còn)\D{0,20}?(\d{1,3}(?:[.,]\d+)?)\s*%/gi, 'remaining', 1],
      [/([\d.,]+)\s*(?:\/|of|trên)\s*([\d.,]+)\s*(?:tokens?|credits?|lượt|tin nhắn)/gi, 'ratio', 0],
    ];
    let bestWeekly = null, bestAdditional = null;
    for (const [re, kind, gi] of patterns) {
      let m;
      while ((m = re.exec(s)) !== null) {
        let pct;
        if (kind === 'ratio') {
          const used = parseFloat(m[1].replace(/[.,](?=\d{3}\b)/g, '').replace(',', '.'));
          const total = parseFloat(m[2].replace(/[.,](?=\d{3}\b)/g, '').replace(',', '.'));
          if (!(total > 0 && used >= 0 && used <= total)) continue;
          pct = clamp(100 - used / total * 100);
        } else {
          const v = num(m[gi]);
          if (!Number.isFinite(v) || v < 0 || v > 100) continue;
          pct = clamp(kind === 'used' ? 100 - v : v);
        }
        if (pct < 0) continue;
        const before = s.slice(Math.max(0, m.index - 90), m.index + m[0].length);
        const lastIdx = (re2) => {
          let idx = -1, mm; const g = new RegExp(re2.source, 'gi');
          while ((mm = g.exec(before)) !== null) idx = mm.index;
          return idx;
        };
        const addIdx = lastIdx(/additional tokens?|token bổ sung|bổ sung/);
        const weekIdx = Math.max(
          lastIdx(/weekly|giới hạn hàng tuần|hàng tuần/),
          lastIdx(/\b(free|power|maximum)\s+plan\b|gói\s+(miễn phí|power|maximum)/));
        if (addIdx > weekIdx && addIdx >= 0) {
          if (!bestAdditional) bestAdditional = { pct, score: 4 };
          continue;
        }
        let score = 0;
        if (weekIdx >= 0) score += 4;
        if (/usage|sử dụng|allowance|quota|hạn mức/i.test(before)) score += 1;
        if (!bestWeekly || score > bestWeekly.score) bestWeekly = { pct, score };
      }
    }
    if (bestWeekly && bestWeekly.score > -2) out.weekly = bestWeekly.pct;
    if (bestAdditional) out.additional = bestAdditional.pct;
    return out;
  }
  function parseText(text) { return parseTextPair(text).weekly; }
  /**
   * Remaining percents from a usage/subscription JSON payload the
   * page itself loaded: {weekly, additional}. Only usage-context
   * fields count; additional/top-up context feeds the additional
   * badge, everything else usage-like feeds weekly.
   */
  function parseObjectPair(rootObj) {
    const out = { weekly: -1, additional: -1 };
    let bestWeekly = null, bestAdditional = null;
    const consider = (pct, ctx) => {
      if (pct == null || pct < 0) return;
      if (/additional|top.?up|bonus|extra/i.test(ctx)) {
        if (!bestAdditional) bestAdditional = { pct: clamp(pct), score: 4 };
        return;
      }
      let score = 0;
      if (/weekly/i.test(ctx)) score += 4;
      if (/subscription|allowance|quota|plan/i.test(ctx)) score += 2;
      if (!bestWeekly || score > bestWeekly.score) {
        bestWeekly = { pct: clamp(pct), score };
      }
    };
    const asPct = (v) => {
      const n = Number(v);
      if (!Number.isFinite(n) || n < 0) return -1;
      return n <= 1 ? n * 100 : (n <= 100 ? n : -1);
    };
    const CTX = /usage|weekly|allowance|quota|subscription|token|limit|plan|additional|top.?up/i;
    const walk = (o, ctx, depth) => {
      if (!o || depth > 8 || typeof o !== 'object') return;
      const keys = Object.keys(o);
      let used = null, total = null;
      for (const key of keys) {
        const v = o[key];
        const kctx = ctx + ' ' + key;
        if (typeof v === 'number' && Number.isFinite(v)) {
          const usedKey = /(percent|percentage|pct)[_-]?(used|usage|utili[sz]ation)|^(used|usage|utili[sz]ation)[_-]?(percent|percentage|pct)$|usage[_-]?percent/i.test(key);
          const remKey = /(percent|percentage|pct)[_-]?(remaining|left)|^(remaining|left)[_-]?(percent|percentage|pct)$/i.test(key);
          if (usedKey && CTX.test(kctx)) { const p = asPct(v); if (p >= 0) consider(100 - p, kctx); }
          else if (remKey && CTX.test(kctx)) { const p = asPct(v); if (p >= 0) consider(p, kctx); }
          if (/^(used|usage|consumed|spent)$/i.test(key)) used = v;
          if (/^(limit|total|allowance|quota|cap|maximum)$/i.test(key)) total = v;
        } else if (typeof v === 'string' && CTX.test(kctx)) {
          const pair = parseTextPair(v);
          if (pair.weekly >= 0) consider(pair.weekly, kctx);
          if (pair.additional >= 0) consider(pair.additional, kctx + ' additional');
        }
      }
      if (used != null && total > 0 && used <= total && CTX.test(ctx)) {
        consider(100 - used / total * 100, ctx);
      }
      for (const key of keys) walk(o[key], ctx + ' ' + key, depth + 1);
    };
    try { walk(rootObj, '', 0); } catch (e) { /* fall through */ }
    if (bestWeekly && bestWeekly.score > -2) out.weekly = bestWeekly.pct;
    if (bestAdditional) out.additional = bestAdditional.pct;
    return out;
  }
  function parseObject(rootObj) { return parseObjectPair(rootObj).weekly; }
  function level(pct) {
    if (pct == null || pct < 0) return 'unknown';
    if (pct < 20) return 'low';
    if (pct <= 50) return 'mid';
    return 'high';
  }
  function label(pct) {
    return pct == null || pct < 0 ? '--' : clamp(pct) + '%';
  }

  /**
   * Remaining percents from a server-action (RSC flight) response:
   * {weekly, additional}. Accepts the percentUsed shape the Usage
   * dialog renders plus renamed/escaped variants (including
   * additionalPercentUsed-style keys), then falls back to the
   * generic JSON and text parsers, filling only missing meters.
   */
  function parseFlightPair(text) {
    const t = String(text || '');
    const out = { weekly: -1, additional: -1 };
    if (!t) return out;
    const classify = (key, index) => {
      if (/additional|top.?up/i.test(key)) return 'additional';
      if (/weekly/i.test(key)) return 'weekly';
      const before = t.slice(Math.max(0, index - 160), index).toLowerCase();
      const add = Math.max(before.lastIndexOf('additional'),
        before.lastIndexOf('topup'), before.lastIndexOf('top-up'));
      const week = Math.max(before.lastIndexOf('weekly'),
        before.lastIndexOf('subscription'), before.lastIndexOf('plan'));
      return add > week && add >= 0 ? 'additional' : 'weekly';
    };
    const scan = (re, isUsed) => {
      let m;
      while ((m = re.exec(t)) !== null) {
        let v = parseFloat(m[2]);
        if (!Number.isFinite(v) || v < 0 || v > 100) continue;
        if (v > 0 && v < 1) v *= 100; // fraction form 0.21 = 21%
        const meter = classify(m[1], m.index);
        if (out[meter] >= 0) continue; // first value per meter wins
        out[meter] = clamp(isUsed ? 100 - v : v);
      }
    };
    scan(/\\?"((?:additional|topup|weekly)?[Pp]ercentUsed|percent_used|additional_percent_used|usedPercent|usagePercent|usage_percent|percentUsage)\\?"\s*:\s*(\d{1,3}(?:\.\d+)?)/g, true);
    scan(/\\?"((?:additional|topup|weekly)?[Pp]ercentRemaining|percent_remaining|additional_percent_remaining|remainingPercent|percentLeft)\\?"\s*:\s*(\d{1,3}(?:\.\d+)?)/g, false);
    if (out.weekly >= 0 && out.additional >= 0) return out;
    try {
      const p = parseObjectPair(JSON.parse(t));
      if (out.weekly < 0) out.weekly = p.weekly;
      if (out.additional < 0) out.additional = p.additional;
    } catch (e) {}
    if (out.weekly < 0 || out.additional < 0) {
      const p = parseTextPair(t.slice(0, 20000));
      if (out.weekly < 0) out.weekly = p.weekly;
      if (out.additional < 0) out.additional = p.additional;
    }
    return out;
  }
  function parseFlight(text) { return parseFlightPair(text).weekly; }
  /** Coerce a script result (number | JSON string | object) to a pair. */
  function normalizePair(v) {
    const out = { weekly: -1, additional: -1 };
    if (v == null) return out;
    if (typeof v === 'number') { out.weekly = clamp(v); return out; }
    let o = v;
    if (typeof v === 'string') {
      try { o = JSON.parse(v); } catch (e) { return out; }
    }
    if (o && typeof o === 'object') {
      const w = o.weekly != null ? o.weekly : o.tokenPercent;
      const a = o.additional != null ? o.additional : o.tokenAdditionalPercent;
      if (w != null && Number(w) >= 0) out.weekly = clamp(w);
      if (a != null && Number(a) >= 0) out.additional = clamp(a);
    }
    return out;
  }
  /** Fill missing meters of `into` from `from`; returns `into`. */
  function mergePair(into, from) {
    const f = normalizePair(from);
    if (into.weekly < 0) into.weekly = f.weekly;
    if (into.additional < 0) into.additional = f.additional;
    return into;
  }
  /**
   * Server-action id for fetchSubscriptionAction inside a JS chunk,
   * or null. Next.js emits createServerReference("<id>", ...,
   * "fetchSubscriptionAction"), but minifiers/bundlers vary quoting,
   * argument order and spacing, and the id length has changed
   * across Next versions -- so accept the name and a 32-64 hex id
   * in either order within a small window, not one exact shape.
   * (The old single regex missed those variants, discovery returned
   * null, and the badge stayed "--".)
   */
  function actionIdsIn(text) {
    const t = String(text || ''), out = [], seen = {};
    if (t.indexOf('fetchSubscriptionAction') < 0) return out;
    const push = (id) => {
      if (id && !seen[id] && out.length < 6) { seen[id] = 1; out.push(id); }
    };
    let m;
    const re1 = /createServerReference\(\s*["']([0-9a-f]{32,64})["'][\s\S]{0,400}?["']fetchSubscriptionAction["']/gi;
    while ((m = re1.exec(t)) !== null) push(m[1]);
    const re2 = /["']fetchSubscriptionAction["'][\s\S]{0,400}?["']([0-9a-f]{32,64})["']/gi;
    while ((m = re2.exec(t)) !== null) push(m[1]);
    let idx = 0;
    while ((idx = t.indexOf('fetchSubscriptionAction', idx)) >= 0 &&
           out.length < 6) {
      const win = t.slice(Math.max(0, idx - 600), idx + 600);
      const re3 = /["']([0-9a-f]{32,64})["']/gi;
      let wm;
      while ((wm = re3.exec(win)) !== null) push(wm[1]);
      idx += 23;
    }
    return out;
  }
  function actionIdIn(text) {
    const ids = actionIdsIn(text);
    return ids.length ? ids[0] : null;
  }
  const shared = 'var clamp=' + clamp.toString() + ';\n' +
    'var num=' + num.toString() + ';\n' +
    'var parseTextPair=' + parseTextPair.toString() + ';\n' +
    'var parseText=' + parseText.toString() + ';\n' +
    'var parseObjectPair=' + parseObjectPair.toString() + ';\n' +
    'var parseObject=' + parseObject.toString() + ';\n' +
    'var parseFlightPair=' + parseFlightPair.toString() + ';\n' +
    'var normalizePair=' + normalizePair.toString() + ';\n' +
    'var mergePair=' + mergePair.toString() + ';\n';
  // Light DOM read: dialog/menu/header/nav text + progress bars
  // only. No full-page text walk, no storage scan. Resolves a JSON
  // pair string {"weekly":n,"additional":n} (-1 = unknown).
  const SCRIPT = '(function(){try{\n' + shared + `
    var pair = { weekly: -1, additional: -1 };
    if (window.__muselehaUsagePair &&
        Date.now() - (window.__muselehaUsageAt || 0) < 15 * 60 * 1000) {
      mergePair(pair, window.__muselehaUsagePair);
    }
    var KW = /(usage|weekly limit|allowance|quota|additional tokens|token bổ sung|giới hạn hàng tuần|mức sử dụng|hạn mức|đã dùng)/i;
    var roots = document.querySelectorAll(
      '[role="dialog"],[role="menu"],dialog,aside,header,nav,' +
      '[role="banner"],[role="navigation"],[role="complementary"]');
    roots.forEach(function (el) {
      var t = el.innerText || '';
      if (t && t.length < 20000 && KW.test(t)) mergePair(pair, parseTextPair(t));
    });
    if (pair.weekly < 0 || pair.additional < 0) {
      var bars = document.querySelectorAll('[role="progressbar"],progress');
      for (var j = 0; j < bars.length; j++) {
        var b = bars[j], ctx2 = '', n2 = b;
        for (var k2 = 0; k2 < 5 && n2; k2++) {
          ctx2 += ' ' + ((n2.getAttribute && (n2.getAttribute('aria-label') || '')) || '') +
            ' ' + (n2.innerText || '');
          n2 = n2.parentElement;
        }
        if (!KW.test(ctx2)) continue;
        var meter = /additional|bổ sung/i.test(ctx2) ? 'additional' : 'weekly';
        if (pair[meter] >= 0) continue;
        var now = parseFloat(b.getAttribute('aria-valuenow') || b.value);
        var max = parseFloat(b.getAttribute('aria-valuemax') || b.max || 100);
        if (isFinite(now) && max > 0) {
          var usedPct = now / max * 100;
          pair[meter] = clamp(/remaining|left|còn lại/i.test(ctx2) ? usedPct : 100 - usedPct);
        }
      }
    }
    if (pair.weekly >= 0 || pair.additional >= 0) {
      window.__muselehaUsagePair = pair;
      window.__muselehaUsagePct = pair.weekly;
      window.__muselehaUsageAt = Date.now();
    }
    return JSON.stringify(pair);
  } catch (e) { return JSON.stringify({ weekly: -1, additional: -1 }); } })()`;
  /**
   * Manual fallback: open Settings -> General -> Usage in the
   * account tab so the percent is on screen and scannable. Clicks
   * only exact Settings/General/menu items; never Upgrade, Manage
   * subscription, or anything destructive. Resolves a status word.
   */
  const OPEN_USAGE_SCRIPT = `(async function(){try{
    var sleep = function (ms) { return new Promise(function (r) { setTimeout(r, ms); }); };
    function visible(el) {
      if (!el) return false;
      var r = el.getBoundingClientRect();
      var st = getComputedStyle(el);
      return r.width > 0 && r.height > 0 && st.visibility !== 'hidden' && st.display !== 'none';
    }
    function label(el) {
      return ((el.getAttribute && (el.getAttribute('aria-label') || '')) + ' ' +
        (el.innerText || el.textContent || '')).replace(/\\s+/g, ' ').trim();
    }
    function find(re, maxLen) {
      var els = document.querySelectorAll(
        'button,[role="button"],[role="menuitem"],[role="tab"],a,[role="option"]');
      for (var i = 0; i < els.length; i++) {
        if (!visible(els[i])) continue;
        var t = label(els[i]);
        if (t.length <= (maxLen || 40) && re.test(t)) return els[i];
      }
      return null;
    }
    function usageVisible() {
      var t = (document.body && document.body.innerText) || '';
      return /(usage|sử dụng)/i.test(t) && /\\d{1,3}\\s*%\\s*(used|đã dùng)/i.test(t);
    }
    if (usageVisible()) return 'usage-visible';
    var settingsRe = /^(settings|cài đặt)$/i;
    var settings = find(settingsRe);
    if (!settings) {
      var menu = find(/^(menu|settings|cài đặt|profile|account|tài khoản|hồ sơ)$/i) ||
        find(/(open menu|mở menu|account menu|menu tài khoản)/i, 60);
      if (menu) { menu.click(); await sleep(700); }
      settings = find(settingsRe) || find(/^(settings|cài đặt)\\b/i, 40);
    }
    if (settings) { settings.click(); await sleep(900); }
    if (usageVisible()) return 'usage-visible';
    var general = find(/^(general|chung|tổng quan)$/i);
    if (general) { general.click(); await sleep(700); }
    var heads = document.querySelectorAll('h1,h2,h3,[role="heading"],div,span');
    for (var i = 0; i < heads.length; i++) {
      var t = (heads[i].innerText || '').trim();
      if (/^(usage|mức sử dụng|sử dụng)$/i.test(t) && visible(heads[i])) {
        heads[i].scrollIntoView({ block: 'center' });
        break;
      }
    }
    await sleep(400);
    return usageVisible() ? 'usage-visible' : 'settings-opened';
  } catch (e) { return 'error'; } })()`;

  /**
   * Light background fetch: resolves a JSON pair string, leaves a
   * diagnostics record on window.__muselehaTokenDiag. At most:
   * embedded payload parse (no network), one POST with the cached
   * subscription action id, or -- with no cached id -- checking
   * <=6 already-loaded settings/subscription/usage chunks from
   * cache for the id and one POST per candidate (max 2). No deep
   * chunk scan, no HTML/RSC seeding, no endpoint probing, no
   * retry, no navigation/reload. One in-flight run per page; a
   * fresh in-page pair (<60s) returns without any request.
   */
  const FETCH_SCRIPT = '(async function(){try{\n' +
    'if (!/(^|\\.)muse\\.ai$/i.test(location.hostname)) {' +
    ' window.__muselehaTokenDiag = { at: Date.now(), ok: false,' +
    ' source: "", reason: "không phải muse.ai", scanned: 0,' +
    ' statuses: [], path: location.pathname || "" };' +
    ' return JSON.stringify({ weekly: -1, additional: -1 }); }\n' +
    'if (window.__muselehaUsagePair &&\n' +
    '    Date.now() - (window.__muselehaUsageAt || 0) < 60000) {\n' +
    '  return JSON.stringify(window.__muselehaUsagePair); }\n' +
    'if (window.__muselehaUsageFetch) return window.__muselehaUsageFetch;\n' +
    shared +
    'var actionIdsIn=' + actionIdsIn.toString() + ';\n' +
    'var run = (async function(){\n' + `
    var diag = { at: Date.now(), ok: false, source: '', reason: '',
      scanned: 0, statuses: [], path: '' };
    try { diag.path = location.pathname || ''; } catch (e) {}
    function saveDiag() {
      try { window.__muselehaTokenDiag = diag; } catch (e) {}
      try {
        localStorage.setItem('museleha.tokenDiag', JSON.stringify(diag));
      } catch (e) {}
    }
    function done(pair, source) {
      pair = normalizePair(pair);
      diag.ok = pair.weekly >= 0 || pair.additional >= 0;
      diag.source = source || diag.source;
      diag.reason = diag.ok ? '' : diag.reason;
      saveDiag();
      return pair;
    }
    function fetchT(url, opts, ms) {
      opts = opts || {};
      if (typeof AbortController === 'undefined') return fetch(url, opts);
      var ctl = new AbortController();
      var timer = setTimeout(function () {
        try { ctl.abort(); } catch (e) {}
      }, ms || 6000);
      opts.signal = ctl.signal;
      return fetch(url, opts).then(function (r) {
        clearTimeout(timer); return r;
      }, function (e) { clearTimeout(timer); throw e; });
    }
    // 1) Embedded payloads already on the page (zero network).
    var embedded = '';
    try {
      var nd = document.getElementById('__NEXT_DATA__');
      if (nd && nd.textContent) embedded += nd.textContent + '\\n';
    } catch (e) {}
    try {
      var nf = (typeof self !== 'undefined' && self.__next_f) ||
        window.__next_f;
      if (nf && nf.length) {
        var parts = [], total = 0;
        (function collect(o, depth) {
          if (total > 500000 || depth > 4) return;
          if (typeof o === 'string') { parts.push(o); total += o.length; return; }
          if (o && typeof o === 'object') {
            for (var i = 0; i < o.length; i++) collect(o[i], depth + 1);
          }
        })(nf, 0);
        embedded += parts.join('\\n');
      }
    } catch (e) {}
    if (embedded) {
      var ep = parseFlightPair(embedded);
      if (ep.weekly >= 0 || ep.additional >= 0) return done(ep, 'rsc/next-data');
    }
    // One POST to the Usage subscription action, current route.
    async function postAction(id) {
      try {
        var res = await fetchT(location.pathname || '/', {
          method: 'POST', credentials: 'include', cache: 'no-store',
          headers: { 'Next-Action': id,
            'Accept': 'text/x-component',
            'Content-Type': 'text/plain;charset=UTF-8' },
          body: '[{"includeAgreement":false}]' }, 6000);
        diag.statuses.push(res.status);
        var pair = parseFlightPair(await res.text());
        if (pair.weekly >= 0 || pair.additional >= 0) {
          try {
            localStorage.setItem('museleha.subscriptionActionId', id);
          } catch (e) {}
          return pair;
        }
      } catch (e) { diag.statuses.push(0); }
      return null;
    }
    // 2) Cached action id from an earlier successful read.
    var cached = null;
    try {
      cached = localStorage.getItem('museleha.subscriptionActionId');
    } catch (e) {}
    if (cached && /^[0-9a-f]{32,64}$/i.test(cached)) {
      var cp = await postAction(cached);
      if (cp) return done(cp, 'action-cache');
      if (diag.statuses.indexOf(401) >= 0 ||
          diag.statuses.indexOf(403) >= 0) {
        diag.reason = 'chưa đăng nhập hoặc bị chặn (401/403)';
        return done(null, '');
      }
      // Stale id: drop it; the loaded-chunk check below may
      // rediscover a current one in the same light attempt.
      try {
        localStorage.removeItem('museleha.subscriptionActionId');
      } catch (e) {}
    }
    // 3) Already-loaded settings/subscription/usage chunks only
    // (browser cache, max 6): the settings chunk is present once
    // Settings was opened in this session. No other chunk is
    // fetched -- that deep scan is exactly what was removed.
    var urls = [], seenUrl = {};
    function addUrl(u) {
      u = String(u || '');
      if (!/\\.js(\\?|#|$)/.test(u)) return;
      if (!/(settings|subscription|usage|billing)/i.test(u)) return;
      if (seenUrl[u] || urls.length >= 6) return;
      seenUrl[u] = 1; urls.push(u);
    }
    try {
      document.querySelectorAll('script[src]').forEach(function (sc) {
        addUrl(sc.src);
      });
    } catch (e) {}
    try {
      performance.getEntriesByType('resource').forEach(function (r) {
        addUrl(r.name);
      });
    } catch (e) {}
    var candidates = [];
    for (var ui = 0; ui < urls.length && candidates.length < 2; ui++) {
      diag.scanned++;
      try {
        var cr = await fetchT(urls[ui],
          { credentials: 'omit', cache: 'force-cache' }, 4000);
        if (!cr.ok) continue;
        var ids = actionIdsIn(await cr.text());
        for (var ii = 0; ii < ids.length && candidates.length < 2; ii++) {
          if (candidates.indexOf(ids[ii]) < 0) candidates.push(ids[ii]);
        }
      } catch (e) {}
    }
    for (var ci = 0; ci < candidates.length; ci++) {
      var pp = await postAction(candidates[ci]);
      if (pp) return done(pp, 'action-loaded-chunk');
      if (diag.statuses.indexOf(401) >= 0 ||
          diag.statuses.indexOf(403) >= 0) break;
    }
    if (diag.statuses.indexOf(401) >= 0 ||
        diag.statuses.indexOf(403) >= 0) {
      diag.reason = 'chưa đăng nhập hoặc bị chặn (401/403)';
    } else if (!cached && !candidates.length) {
      diag.reason = 'chưa có mã Usage đã nhớ — mở Usage một lần ' +
        '(chuột phải tài khoản → Mở Usage) để lần sau tự đọc nhẹ';
    } else if (diag.statuses.indexOf(200) >= 0) {
      diag.reason = 'action trả 200 nhưng không có percentUsed';
    } else {
      diag.reason = 'action POST lỗi (' + diag.statuses.join(',') + ')';
    }
    return done(null, '');
    })();
    window.__muselehaUsageFetch = run.then(function(pair){
      window.__muselehaUsageFetch = null;
      if (pair.weekly >= 0 || pair.additional >= 0) {
        window.__muselehaUsagePair = pair;
        window.__muselehaUsagePct = pair.weekly;
        window.__muselehaUsageAt = Date.now();
      }
      return JSON.stringify(pair);
    }, function(){
      window.__muselehaUsageFetch = null;
      return JSON.stringify({ weekly: -1, additional: -1 });
    });
    return window.__muselehaUsageFetch;
  } catch(e){ return JSON.stringify({ weekly: -1, additional: -1 }); } })()`;
  /** Last background-fetch diagnostics as JSON ('' when none). */
  const DIAG_SCRIPT = `(function(){try{
    if (window.__muselehaTokenDiag) {
      return JSON.stringify(window.__muselehaTokenDiag);
    }
    return localStorage.getItem('museleha.tokenDiag') || '';
  } catch(e){ return ''; } })()`;

  return { clamp, parseText, parseTextPair, parseObject, parseObjectPair,
    parseFlight, parseFlightPair, normalizePair, mergePair,
    actionIdIn, actionIdsIn, level, label,
    SCRIPT, FETCH_SCRIPT, DIAG_SCRIPT, OPEN_USAGE_SCRIPT };
});
