'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/**
 * Remaining-token percent reader (option 1 badge + option 2 ring).
 *
 * Where the number actually lives on muse.ai (verified against the
 * documented UI, 2026-12-23): there is no standalone /usage page and
 * the chat chrome shows no percent. Usage is only inside the
 * Settings dialog: Settings -> General -> Usage, rendered as two
 * meters, e.g. "Free plan - 21% used / Weekly limit resets on ..."
 * and "Additional tokens - 0% used (31B tokens left)". The badge
 * tracks the weekly plan meter, never the additional-tokens meter.
 *
 * So a passive scan of header/nav (the 1.8.13 approach) almost never
 * sees a number and the badge stayed "--". 1.8.16 reads, in order:
 *  1. OBSERVER: a main-world preload hook that only *observes* the
 *     usage/subscription JSON the signed-in page itself loads (the
 *     same counter the Settings dialog renders) and keeps just the
 *     percent number on window. No extra requests, no data leaves
 *     the page, nothing is stored except the percent.
 *  2. DOM: dialog/menu/chrome text plus usage-labelled text nodes
 *     (covers the Settings dialog whenever it is open), progress
 *     bars near usage text, and usage-like web-storage keys.
 *  3. Manual fallback in the shell UI: right-click an account ->
 *     "Làm mới % token" rescans, and "Mở Usage" opens
 *     Settings -> General -> Usage in that account's tab
 *     (OPEN_USAGE_SCRIPT) and rescans. Unknown stays unknown
 *     (-1 -> "--" badge); the last known value is cached per
 *     account by the shell and shown with its update time.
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
   * Remaining percent from UI text, or -1. Weekly/plan meter wins;
   * an "Additional tokens" meter alone is not the weekly allowance
   * and returns -1 rather than a misleading badge.
   */
  function parseText(text) {
    const s = String(text || '').replace(/\s+/g, ' ');
    if (!s || s.indexOf('%') < 0 && !/tokens?\s*(left|remaining)/i.test(s)) {
      // Ratio form has no % either; fall through only for it.
      if (!/[\d.,]+\s*(?:\/|of|trên)\s*[\d.,]+\s*(tokens?|credits?)/i.test(s)) return -1;
    }
    const patterns = [
      // [regex, kind, groupIndexOfNumber]
      [/(\d{1,3}(?:[.,]\d+)?)\s*%\s*(?:used|đã dùng|đã sử dụng)/gi, 'used', 1],
      [/(?:used|đã dùng|đã sử dụng)\D{0,20}?(\d{1,3}(?:[.,]\d+)?)\s*%/gi, 'used', 1],
      [/(\d{1,3}(?:[.,]\d+)?)\s*%\s*(?:of|trên|của)\s+[^.]{0,48}?(?:limit|allowance|quota|giới hạn|hạn mức)/gi, 'used', 1],
      [/(?:usage|mức sử dụng|sử dụng)\D{0,24}?(\d{1,3}(?:[.,]\d+)?)\s*%/gi, 'used', 1],
      [/(\d{1,3}(?:[.,]\d+)?)\s*%\s*(?:remaining|left|còn lại)/gi, 'remaining', 1],
      [/(?:remaining|left|còn lại|còn)\D{0,20}?(\d{1,3}(?:[.,]\d+)?)\s*%/gi, 'remaining', 1],
      [/([\d.,]+)\s*(?:\/|of|trên)\s*([\d.,]+)\s*(?:tokens?|credits?|lượt|tin nhắn)/gi, 'ratio', 0],
    ];
    let best = null;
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
        // The nearest meter label wins: in "Free plan - 21% used ...
        // Additional tokens - 0% used" the second match belongs to
        // the additional meter even though "weekly" is still within
        // the look-back window.
        const lastIdx = (re) => {
          let idx = -1, mm; const g = new RegExp(re.source, 'gi');
          while ((mm = g.exec(before)) !== null) idx = mm.index;
          return idx;
        };
        const addIdx = lastIdx(/additional tokens?|token bổ sung|bổ sung/);
        const weekIdx = Math.max(
          lastIdx(/weekly|giới hạn hàng tuần|hàng tuần/),
          lastIdx(/\b(free|power|maximum)\s+plan\b|gói\s+(miễn phí|power|maximum)/));
        let score = 0;
        if (addIdx > weekIdx && addIdx >= 0) score -= 6;
        else {
          if (weekIdx >= 0) score += 4;
          if (/usage|sử dụng|allowance|quota|hạn mức/i.test(before)) score += 1;
        }
        if (!best || score > best.score) best = { pct, score };
      }
    }
    if (!best || best.score < -2) return -1;
    return best.pct;
  }
  /**
   * Remaining percent from a usage/subscription JSON payload the
   * page itself loaded, or -1. Only usage-context fields count;
   * "additional/top-up" meters are skipped in favour of weekly.
   */
  function parseObject(rootObj) {
    let best = null;
    const consider = (pct, ctx) => {
      if (pct == null || pct < 0) return;
      let score = 0;
      if (/weekly/i.test(ctx)) score += 4;
      if (/subscription|allowance|quota|plan/i.test(ctx)) score += 2;
      if (/additional|top.?up|bonus|extra/i.test(ctx)) score -= 6;
      if (!best || score > best.score) best = { pct: clamp(pct), score };
    };
    const asPct = (v) => {
      const n = Number(v);
      if (!Number.isFinite(n) || n < 0) return -1;
      return n <= 1 ? n * 100 : (n <= 100 ? n : -1);
    };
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
          const usageCtx = /usage|weekly|allowance|quota|subscription|token|limit|plan/i.test(kctx);
          if (usedKey && usageCtx) { const p = asPct(v); if (p >= 0) consider(100 - p, kctx); }
          else if (remKey && usageCtx) { const p = asPct(v); if (p >= 0) consider(p, kctx); }
          if (/^(used|usage|consumed|spent)$/i.test(key)) used = v;
          if (/^(limit|total|allowance|quota|cap|maximum)$/i.test(key)) total = v;
        } else if (typeof v === 'string' && /usage|weekly|allowance|quota/i.test(kctx)) {
          const p = parseText(v);
          if (p >= 0) consider(p, kctx);
        }
      }
      if (used != null && total > 0 && used <= total &&
          /usage|weekly|allowance|quota|subscription|token|limit|plan/i.test(ctx)) {
        consider(100 - used / total * 100, ctx);
      }
      for (const key of keys) walk(o[key], ctx + ' ' + key, depth + 1);
    };
    try { walk(rootObj, '', 0); } catch (e) { /* fall through */ }
    if (!best || best.score < -2) return -1;
    return best.pct;
  }
  function level(pct) {
    if (pct == null || pct < 0) return 'unknown';
    if (pct < 20) return 'low';
    if (pct <= 50) return 'mid';
    return 'high';
  }
  function label(pct) {
    return pct == null || pct < 0 ? '--' : clamp(pct) + '%';
  }
  const shared = 'var clamp=' + clamp.toString() + ';\n' +
    'var num=' + num.toString() + ';\n' +
    'var parseText=' + parseText.toString() + ';\n' +
    'var parseObject=' + parseObject.toString() + ';\n';
  // Self-contained page script: resolves remaining percent or -1.
  const SCRIPT = '(function(){try{\n' + shared + `
    if (typeof window.__muselehaUsagePct === 'number' &&
        window.__muselehaUsagePct >= 0 &&
        Date.now() - (window.__muselehaUsageAt || 0) < 15 * 60 * 1000) {
      return clamp(window.__muselehaUsagePct);
    }
    var KW = /(usage|weekly limit|allowance|quota|additional tokens|token bổ sung|giới hạn hàng tuần|mức sử dụng|hạn mức|đã dùng)/i;
    var texts = [];
    var roots = document.querySelectorAll(
      '[role="dialog"],[role="menu"],dialog,aside,header,nav,' +
      '[role="banner"],[role="navigation"],[role="complementary"]');
    roots.forEach(function (el) {
      var t = el.innerText || '';
      if (t && t.length < 20000) texts.push(t);
      el.querySelectorAll('[aria-label],[title]').forEach(function (x) {
        texts.push(x.getAttribute('aria-label') || '');
        texts.push(x.getAttribute('title') || '');
      });
    });
    // Usage-labelled text anywhere else (Settings dialog portals are
    // not always role=dialog), but never chat message content.
    try {
      var walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
      var node, seen = 0;
      while ((node = walker.nextNode()) && seen < 4000) {
        if (!/%|đã dùng/i.test(node.nodeValue || '')) continue;
        seen++;
        var el = node.parentElement;
        if (!el || el.closest('[data-message],[data-testid*="message"],article')) continue;
        var ctx = '', n = el;
        for (var k = 0; k < 4 && n; k++) {
          ctx = (n.innerText || n.textContent || '');
          if (ctx.length > 40 && KW.test(ctx)) break;
          n = n.parentElement;
        }
        if (ctx && ctx.length < 2000 && KW.test(ctx)) texts.push(ctx);
      }
    } catch (e) {}
    var best = -1, bestScore = -99;
    texts.forEach(function (t, i) {
      var p = parseText(t);
      if (p < 0) return;
      var score = i < roots.length ? 2 : 0;
      if (/weekly|hàng tuần/i.test(t)) score += 2;
      if (score > bestScore) { bestScore = score; best = p; }
    });
    if (best >= 0) return best;
    var bars = document.querySelectorAll('[role="progressbar"],progress');
    for (var j = 0; j < bars.length; j++) {
      var b = bars[j], ctx2 = '', n2 = b;
      for (var k2 = 0; k2 < 5 && n2; k2++) {
        ctx2 += ' ' + ((n2.getAttribute && (n2.getAttribute('aria-label') || '')) || '') +
          ' ' + (n2.innerText || '');
        n2 = n2.parentElement;
      }
      if (!KW.test(ctx2) || /additional|bổ sung/i.test(ctx2)) continue;
      var now = parseFloat(b.getAttribute('aria-valuenow') || b.value);
      var max = parseFloat(b.getAttribute('aria-valuemax') || b.max || 100);
      if (isFinite(now) && max > 0) {
        var usedPct = now / max * 100;
        return clamp(/remaining|left|còn lại/i.test(ctx2) ? usedPct : 100 - usedPct);
      }
    }
    [window.localStorage, window.sessionStorage].forEach(function (store) {
      if (best >= 0 || !store) return;
      try {
        for (var s2 = 0; s2 < store.length; s2++) {
          var lk = store.key(s2);
          if (!/(usage|subscription|allowance|quota|weekly)/i.test(lk || '')) continue;
          var raw = store.getItem(lk) || '';
          var p2 = parseText(raw);
          if (p2 < 0) { try { p2 = parseObject(JSON.parse(raw)); } catch (e) {} }
          if (p2 >= 0) { best = p2; return; }
        }
      } catch (e) {}
    });
    return best;
  } catch (e) { return -1; } })()`;
  /**
   * Main-world observer installed by the preload before page scripts.
   * Wraps fetch/XHR only to read usage-like JSON responses the page
   * itself requested; keeps just the percent. Any failure leaves the
   * page exactly as it was.
   */
  const OBSERVER = '(function(){try{\n' +
    'if (window.__muselehaUsageObserver) return;\n' +
    'if (!/(^|\\.)muse\\.ai$/i.test(location.hostname)) return;\n' +
    'window.__muselehaUsageObserver = true;\n' + shared + `
    var URL_KW = /(usage|subscription|allowance|quota|billing|entitlement|weekly|plan|account|profile|graphql|\\/api\\/)/i;
    function inspect(url, text) {
      try {
        if (!text || text.length > 2000000) return;
        if (!/percent|usage|allowance|quota|weekly/i.test(text.slice(0, 200000))) return;
        var pct = -1;
        try { pct = parseObject(JSON.parse(text)); } catch (e) {}
        if (pct < 0 && URL_KW.test(String(url || ''))) pct = parseText(text.slice(0, 20000));
        if (pct >= 0) {
          window.__muselehaUsagePct = pct;
          window.__muselehaUsageAt = Date.now();
        }
      } catch (e) {}
    }
    if (window.fetch && !window.fetch.__muselehaWrapped) {
      var origFetch = window.fetch;
      var wrapped = function () {
        var args = arguments;
        var p = origFetch.apply(this, args);
        try {
          var url = '';
          try { url = String((args[0] && args[0].url) || args[0] || ''); } catch (e) {}
          if (URL_KW.test(url)) {
            p.then(function (res) {
              try {
                var ct = (res.headers && res.headers.get('content-type')) || '';
                if (/json|text/i.test(ct) && res.clone) {
                  res.clone().text().then(function (t) { inspect(url, t); }, function () {});
                }
              } catch (e) {}
            }, function () {});
          }
        } catch (e) {}
        return p;
      };
      wrapped.__muselehaWrapped = true;
      window.fetch = wrapped;
    }
    if (window.XMLHttpRequest && !window.XMLHttpRequest.__muselehaWrapped) {
      var XHR = window.XMLHttpRequest;
      var origOpen = XHR.prototype.open;
      var origSend = XHR.prototype.send;
      XHR.prototype.open = function (method, url) {
        try { this.__muselehaUrl = String(url || ''); } catch (e) {}
        return origOpen.apply(this, arguments);
      };
      XHR.prototype.send = function () {
        try {
          var self = this;
          if (URL_KW.test(self.__muselehaUrl || '')) {
            self.addEventListener('load', function () {
              try {
                if (!self.responseType || self.responseType === 'text') {
                  inspect(self.__muselehaUrl, self.responseText || '');
                } else if (self.responseType === 'json' && self.response) {
                  var pct = parseObject(self.response);
                  if (pct >= 0) {
                    window.__muselehaUsagePct = pct;
                    window.__muselehaUsageAt = Date.now();
                  }
                }
              } catch (e) {}
            });
          }
        } catch (e) {}
        return origSend.apply(this, arguments);
      };
      XHR.__muselehaWrapped = true;
    }
  } catch (e) {} })()`;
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
   * Background fetch (1.9.1): call the same subscription server
   * action the Settings -> General -> Usage dialog itself calls
   * (fetchSubscriptionAction), from inside the signed-in page, so
   * the percent updates without opening Settings, navigating, or
   * reloading. The action id changes per deploy: cache it in
   * localStorage only after a successful parse, rediscover it from
   * the page's own static chunks on 400/404/409. Resolves remaining
   * percent or -1. One in-flight request per page.
   */
  const FETCH_SCRIPT = `(async function(){try{
    if (!/(^|\\.)muse\\.ai$/i.test(location.hostname)) return -1;
    if (window.__muselehaUsageFetch) return window.__muselehaUsageFetch;
    var run = (async function(){
      function parseFlight(text){
        var m = String(text||'').match(/\\\\?"percentUsed\\\\?"\\s*:\\s*(\\d{1,3}(?:\\.\\d+)?)/);
        if (!m) return -1;
        var used = parseFloat(m[1]);
        if (!isFinite(used) || used < 0 || used > 100) return -1;
        return Math.max(0, Math.min(100, Math.round(100 - used)));
      }
      async function postAction(id){
        var res = await fetch('/', { method:'POST', credentials:'include',
          headers:{ 'Next-Action': id, 'Content-Type':'text/plain;charset=UTF-8' },
          body:'[{"includeAgreement":false}]' });
        var text = await res.text();
        return { status: res.status, pct: parseFlight(text) };
      }
      function actionIdIn(text){
        var m = String(text||'').match(/createServerReference\\(\\s*["']([0-9a-f]{40,})["'][^)]{0,200}?["']fetchSubscriptionAction["']/);
        return m ? m[1] : null;
      }
      async function discover(){
        var urls = [], seen = {};
        function add(u){ try{ u = new URL(u, location.href).href; }catch(e){ return; }
          if (!/_next\\/static\\/(immutable\\/)?chunks\\/[^?#]+\\.js/.test(u)) return;
          if (seen[u] || urls.length >= 192) return; seen[u]=1; urls.push(u); }
        document.querySelectorAll('script[src]').forEach(function(s){ add(s.src); });
        try { performance.getEntriesByType('resource').forEach(function(r){ add(r.name); }); } catch(e){}
        if (urls.length < 20) {
          try {
            var html = await (await fetch('/', { credentials:'include' })).text();
            var re = /_next\\/static\\/(?:immutable\\/)?chunks\\/[^"'\\\\\\s]+\\.js/g, mm;
            while ((mm = re.exec(html)) !== null) add('/' + mm[0]);
          } catch(e){}
        }
        for (var i = 0; i < urls.length; i += 8) {
          var batch = urls.slice(i, i + 8);
          var texts = await Promise.all(batch.map(function(u){
            return fetch(u, { credentials:'omit', cache:'force-cache' })
              .then(function(r){ return r.ok ? r.text() : ''; })
              .catch(function(){ return ''; });
          }));
          for (var j = 0; j < texts.length; j++) {
            var id = actionIdIn(texts[j]);
            if (id) return id;
          }
        }
        return null;
      }
      var cached = null;
      try { cached = localStorage.getItem('museleha.subscriptionActionId'); } catch(e){}
      if (cached && /^[0-9a-f]{40,}$/i.test(cached)) {
        var first = await postAction(cached);
        if (first.pct >= 0) return first.pct;
        if ([400,404,409].indexOf(first.status) < 0) return -1;
        try { localStorage.removeItem('museleha.subscriptionActionId'); } catch(e){}
      }
      var id = await discover();
      if (!id) return -1;
      var second = await postAction(id);
      if (second.pct >= 0) {
        try { localStorage.setItem('museleha.subscriptionActionId', id); } catch(e){}
        return second.pct;
      }
      return -1;
    })();
    window.__muselehaUsageFetch = run.then(function(pct){
      window.__muselehaUsageFetch = null;
      if (pct >= 0) { window.__muselehaUsagePct = pct; window.__muselehaUsageAt = Date.now(); }
      return pct;
    }, function(){ window.__muselehaUsageFetch = null; return -1; });
    return window.__muselehaUsageFetch;
  } catch(e){ return -1; } })()`;

  return { clamp, parseText, parseObject, level, label, SCRIPT, FETCH_SCRIPT, OBSERVER, OPEN_USAGE_SCRIPT };
});
