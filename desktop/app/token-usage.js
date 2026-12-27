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
 * sees a number and the badge stayed "--". Reads, in order:
 *  1. BACKGROUND FETCH (FETCH_SCRIPT, 1.9.5): the shell runs it
 *     automatically, throttled, when an account opens / is switched
 *     to / finishes loading. It calls the same subscription server
 *     action the Usage dialog calls, inside the signed-in page:
 *     no navigation, no reload, no Settings open, no polling loop.
 *     (1.9.4 regressed this to manual-only, so the badge stayed
 *     "--" until the user right-clicked; the fetch/XHR observer
 *     from 1.8.16 stays removed because cloning page responses
 *     interfered with streaming chat.)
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
          const usedKey = /(percent|percentage|pct)[_-]?(used|usage|utili[sz]ation)|(used|usage|utili[sz]ation)[_-]?(percent|percentage|pct)|usage[_-]?percent/i.test(key);
          const remKey = /(percent|percentage|pct)[_-]?(remaining|left)|(remaining|left)[_-]?(percent|percentage|pct)/i.test(key);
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

  // 1.9.7: two meters. weekly = plan/weekly allowance remaining %;
  // additional = top-up tokens remaining % (-1 absent/unknown, badge
  // hidden; never a fake 0%). additionalUnlimited only when the
  // source itself says never-expires/unlimited for that meter.
  function emptyMeters() {
    return { weekly: -1, additional: -1, additionalUnlimited: false,
      additionalLeft: '' };
  }
  function parseMetersText(text) {
    const out = emptyMeters();
    const s = String(text || '').replace(/\s+/g, ' ');
    if (!s) return out;
    const addAt = s.search(/additional tokens?|extra tokens?|bonus tokens?|top-?up tokens?|purchased tokens?|token bổ sung|token cộng thêm|token thưởng/i);
    const weeklyText = addAt >= 0 ? s.slice(0, addAt) : s;
    const addText = addAt >= 0 ? s.slice(addAt, addAt + 600) : '';
    out.weekly = parseText(weeklyText);
    if (addText) {
      // Parse the additional segment on its own: strip its label so
      // parseText does not reject it as "not weekly".
      const stripped = addText.replace(
        /additional tokens?|extra tokens?|bonus tokens?|top-?up tokens?|purchased tokens?|token bổ sung|token cộng thêm|token thưởng/i, 'usage');
      out.additional = parseText(stripped);
      out.additionalUnlimited =
        /never expires|no expiry|không hết hạn|vô hạn|unlimited/i.test(addText);
      const left = addText.match(
        /([\d.,]+\s*[KMB]?)\s*(?:tokens?|token)\s*(?:left|remaining|còn lại|còn)\b/i)
        || addText.match(
        /(?:left|remaining|còn lại|còn)\D{0,16}?([\d.,]+\s*[KMB]?)\s*(?:tokens?|token)\b/i);
      if (left) out.additionalLeft = left[1].replace(/\s+/g, '') + ' token';
    }
    return out;
  }
  function parseMetersFlight(text) {
    const out = parseMetersText(String(text || '').slice(0, 20000));
    const t = String(text || '');
    if (!t) return out;
    const usedRe = /\\?"([A-Za-z0-9_-]*(?:percentUsed|percent_used|usedPercent|usagePercent|usage_percent|percentUsage)[A-Za-z0-9_-]*)\\?"\s*:\s*(\d{1,3}(?:\.\d+)?)/gi;
    const remRe = /\\?"([A-Za-z0-9_-]*(?:percentRemaining|percent_remaining|remainingPercent|percentLeft)[A-Za-z0-9_-]*)\\?"\s*:\s*(\d{1,3}(?:\.\d+)?)/gi;
    const scan = (re, isUsed) => {
      let m;
      while ((m = re.exec(t)) !== null) {
        let v = parseFloat(m[2]);
        if (!Number.isFinite(v) || v < 0 || v > 100) continue;
        if (v > 0 && v < 1) v *= 100;
        const pct = clamp(isUsed ? 100 - v : v);
        const before = (t.slice(Math.max(0, m.index - 220), m.index)
          + ' ' + m[1]).toLowerCase();
        const add = Math.max(before.lastIndexOf('additional'),
          before.lastIndexOf('topup'), before.lastIndexOf('top-up'),
          before.lastIndexOf('bonus'), before.lastIndexOf('extra'),
          before.lastIndexOf('purchased'));
        const week = Math.max(before.lastIndexOf('weekly'),
          before.lastIndexOf('subscription'), before.lastIndexOf('plan'));
        if (add > week && add >= 0) {
          if (out.additional < 0) out.additional = pct;
        } else if (out.weekly < 0) out.weekly = pct;
      }
    };
    scan(usedRe, true);
    if (out.weekly < 0 || out.additional < 0) scan(remRe, false);
    if (/(additional|extra|bonus|top-?up|purchased)[\s\S]{0,300}?(never expires|unlimited|no expiry|không hết hạn|vô hạn)/i.test(t)) {
      out.additionalUnlimited = true;
    }
    if (out.weekly < 0) {
      try {
        const o = parseMetersObject(JSON.parse(t));
        if (o.weekly >= 0) out.weekly = o.weekly;
        if (out.additional < 0) out.additional = o.additional;
        out.additionalUnlimited = out.additionalUnlimited
          || o.additionalUnlimited;
        if (!out.additionalLeft) out.additionalLeft = o.additionalLeft;
      } catch (e) {}
    }
    return out;
  }
  function parseMetersObject(rootObj) {
    const out = emptyMeters();
    const asPct = (v) => {
      const n = Number(v);
      if (!Number.isFinite(n) || n < 0) return -1;
      return n <= 1 ? n * 100 : (n <= 100 ? n : -1);
    };
    const walk = (o, ctx, depth) => {
      if (!o || depth > 8 || typeof o !== 'object') return;
      for (const key of Object.keys(o)) {
        const v = o[key];
        const kctx = (ctx + ' ' + key).toLowerCase();
        const sibling = o && typeof o === 'object'
          ? String(o.type || o.kind || o.name || o.label || '') : '';
        const isAdd = /additional|top.?up|bonus|extra|purchased/
          .test(kctx + ' ' + sibling.toLowerCase());
        if (typeof v === 'number' && Number.isFinite(v)) {
          const usedKey = /(percent|percentage|pct)[_-]?(used|usage|utili[sz]ation)|(used|usage|utili[sz]ation)[_-]?(percent|percentage|pct)|usage[_-]?percent/i.test(key);
          const remKey = /(percent|percentage|pct)[_-]?(remaining|left)|(remaining|left)[_-]?(percent|percentage|pct)/i.test(key);
          const usageCtx = /usage|weekly|allowance|quota|subscription|token|limit|plan|additional|percent/.test(kctx + ' ' + sibling.toLowerCase());
          if (usageCtx && (usedKey || remKey)) {
            const p = asPct(v);
            if (p >= 0) {
              const pct = clamp(usedKey ? 100 - p : p);
              if (isAdd) { if (out.additional < 0) out.additional = pct; }
              else if (out.weekly < 0) out.weekly = pct;
            }
          }
        } else if (typeof v === 'boolean' && v
            && /unlimited|never.?expir|no.?expiry/.test(kctx)
            && /additional|top.?up|bonus|token/.test(kctx)) {
          out.additionalUnlimited = true;
        } else if (typeof v === 'string'
            && /usage|weekly|allowance|quota|additional/.test(kctx)) {
          const mm = parseMetersText(v);
          if (out.weekly < 0) out.weekly = mm.weekly;
          if (out.additional < 0) out.additional = mm.additional;
          out.additionalUnlimited = out.additionalUnlimited
            || mm.additionalUnlimited;
          if (!out.additionalLeft) out.additionalLeft = mm.additionalLeft;
        }
        walk(v, ctx + ' ' + key, depth + 1);
      }
    };
    try { walk(rootObj, '', 0); } catch (e) {}
    return out;
  }
  // Accept a number (legacy weekly), a meters object, or junk.
  function normalizeMeters(x) {
    const out = emptyMeters();
    if (typeof x === 'number' && x >= 0 && x <= 100) {
      out.weekly = clamp(x); return out;
    }
    if (x && typeof x === 'object') {
      if (x.weekly >= 0 && x.weekly <= 100) out.weekly = clamp(x.weekly);
      if (x.additional >= 0 && x.additional <= 100) {
        out.additional = clamp(x.additional);
      }
      out.additionalUnlimited = !!x.additionalUnlimited;
      out.additionalLeft = String(x.additionalLeft || '');
    }
    return out;
  }
  function metersKnown(m) {
    return !!m && (m.weekly >= 0 || m.additional >= 0
      || m.additionalUnlimited);
  }

  /**
   * Remaining percent from a server-action (RSC flight) response, or
   * -1. Accepts the percentUsed shape the Usage dialog renders plus
   * renamed/escaped variants, then falls back to the generic JSON
   * and text parsers. The additional-tokens meter never wins: a
   * percentUsed that only appears after an "additional" label in
   * the same payload is skipped in favour of an earlier one.
   */
  function parseFlight(text) {
    const t = String(text || '');
    try { if (typeof window !== 'undefined') window.__muselehaMeters = parseMetersFlight(t); } catch (e) {}
    if (!t) return -1;
    const usedRe = /\\?"([A-Za-z0-9_-]*(?:percentUsed|percent_used|usedPercent|usagePercent|usage_percent|percentUsage)[A-Za-z0-9_-]*)\\?"\s*:\s*(\d{1,3}(?:\.\d+)?)/g;
    const remRe = /\\?"([A-Za-z0-9_-]*(?:percentRemaining|percent_remaining|remainingPercent|percentLeft)[A-Za-z0-9_-]*)\\?"\s*:\s*(\d{1,3}(?:\.\d+)?)/g;
    let m, firstUsed = null, firstRem = null;
    while ((m = usedRe.exec(t)) !== null) {
      let v = parseFloat(m[2]);
      if (!Number.isFinite(v) || v < 0 || v > 100) continue;
      if (v > 0 && v < 1) v *= 100; // fraction form 0.21 = 21%
      const before = t.slice(Math.max(0, m.index - 160), m.index);
      const add = Math.max(before.toLowerCase().lastIndexOf('additional'),
        before.toLowerCase().lastIndexOf('topup'),
        before.toLowerCase().lastIndexOf('top-up'));
      const week = Math.max(before.toLowerCase().lastIndexOf('weekly'),
        before.toLowerCase().lastIndexOf('subscription'),
        before.toLowerCase().lastIndexOf('plan'));
      if (add > week && add >= 0) continue; // top-up meter, not weekly
      firstUsed = v; break;
    }
    if (firstUsed != null) return clamp(100 - firstUsed);
    while ((m = remRe.exec(t)) !== null) {
      let v = parseFloat(m[2]);
      if (v > 0 && v < 1) v *= 100;
      if (Number.isFinite(v) && v >= 0 && v <= 100) { firstRem = v; break; }
    }
    if (firstRem != null) return clamp(firstRem);
    try { const p = parseObject(JSON.parse(t)); if (p >= 0) return p; } catch (e) {}
    return parseText(t.slice(0, 20000));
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
    'var parseText=' + parseText.toString() + ';\n' +
    'var parseObject=' + parseObject.toString() + ';\n' +
    'var emptyMeters=' + emptyMeters.toString() + ';\n' +
    'var parseMetersText=' + parseMetersText.toString() + ';\n' +
    'var parseMetersObject=' + parseMetersObject.toString() + ';\n' +
    'var parseMetersFlight=' + parseMetersFlight.toString() + ';\n' +
    'var normalizeMeters=' + normalizeMeters.toString() + ';\n' +
    'var metersKnown=' + metersKnown.toString() + ';\n';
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
   * Background fetch: call the same subscription server action the
   * Settings -> General -> Usage dialog itself calls
   * (fetchSubscriptionAction), from inside the signed-in page, so
   * the percent updates without opening Settings, navigating, or
   * reloading. One in-flight request per page; a fresh in-page
   * result (<60s) is returned without a new request. Resolves
   * remaining percent or -1, and always leaves a diagnostics
   * record on window.__muselehaTokenDiag (read via DIAG_SCRIPT,
   * shown in the Token menu) so a "--" badge says WHY: not signed
   * in, action not found in N chunks, POST status, 200 without
   * percentUsed, timeout. Fallback order, each bounded:
   *  1. Embedded __NEXT_DATA__ / RSC flight (self.__next_f).
   *  2. Cached action id (dropped + rediscovered on any failure).
   *  3. Server HTML + RSC flight of this route and "/" (seeds
   *     chunk references; payload may carry the subscription).
   *  4. Chunk scan: script/link/performance seeds, inline scripts,
   *     build manifests, explicit chunk refs, then webpack
   *     runtime-map pair urls LAST (they are the only map to the
   *     lazy Settings chunk but mostly unrelated -- scanning them
   *     first exhausted the old budget before the real chunk).
   *     Candidate ids are tried as soon as found; failures resume
   *     the scan for more candidates. 45s deadline, per-fetch
   *     timeouts, priority batches.
   *  5. Same-origin /api/... endpoints discovered in page/chunks,
   *     then known subscription/usage shapes (GET only).
   * The same core runs on Android (TokenUsage.FETCH_SCRIPT);
   * keep the two in sync.
   */
  const FETCH_SCRIPT = '(async function(){try{\n' +
    'if (!/(^|\\.)muse\\.ai$/i.test(location.hostname)) {' +
    ' window.__muselehaTokenDiag = { at: Date.now(), ok: false,' +
    ' source: "", reason: "không phải muse.ai", scanned: 0,' +
    ' queued: 0, candidates: 0, statuses: [], endpoints: 0,' +
    ' path: location.pathname || "" }; return -1; }\n' +
    'if (typeof window.__muselehaUsagePct === "number" && window.__muselehaUsagePct >= 0 &&\n' +
    '    Date.now() - (window.__muselehaUsageAt || 0) < 60000) return window.__muselehaUsagePct;\n' +
    'if (window.__muselehaUsageFetch) return window.__muselehaUsageFetch;\n' +
    shared +
    'var parseFlight=' + parseFlight.toString() + ';\n' +
    'var actionIdsIn=' + actionIdsIn.toString() + ';\n' +
    'var run = (async function(){\n' + `
    var diag = { at: Date.now(), ok: false, source: '', reason: '',
      scanned: 0, queued: 0, candidates: 0, statuses: [],
      endpoints: 0, path: '' };
    try { diag.path = location.pathname || ''; } catch (e) {}
    function saveDiag() {
      try { window.__muselehaTokenDiag = diag; } catch (e) {}
      try {
        localStorage.setItem('museleha.tokenDiag', JSON.stringify(diag));
      } catch (e) {}
    }
    function done(pct, source) {
      diag.ok = pct >= 0;
      diag.source = source || diag.source;
      diag.reason = pct >= 0 ? '' : diag.reason;
      saveDiag();
      return pct;
    }
    function fetchT(url, opts, ms) {
      opts = opts || {};
      if (typeof AbortController === 'undefined') return fetch(url, opts);
      var ctl = new AbortController();
      var timer = setTimeout(function () {
        try { ctl.abort(); } catch (e) {}
      }, ms || 8000);
      opts.signal = ctl.signal;
      return fetch(url, opts).then(function (r) {
        clearTimeout(timer); return r;
      }, function (e) { clearTimeout(timer); throw e; });
    }
    var deadline = Date.now() + 45000;
    var endpoints = [], endpointSeen = {};
    function addEndpoint(u) {
      u = String(u || '');
      if (!/^\\/api\\/[A-Za-z0-9._\\-\\/]+$/.test(u)) return;
      if (!/(subscription|usage|billing|entitlement|quota|allowance|plan)/i.test(u)) return;
      if (endpointSeen[u] || endpoints.length >= 10) return;
      endpointSeen[u] = 1; endpoints.push(u);
    }
    function addEndpointsFrom(text) {
      var re = /\\/api\\/[A-Za-z0-9._\\-\\/]+/g, m;
      var t = String(text || '').replace(/\\\\\\//g, '/');
      while ((m = re.exec(t)) !== null) addEndpoint(m[0].replace(/\\/$/, ''));
    }
    // 1) Embedded payloads already on the page: __NEXT_DATA__
    // (pages router) and the RSC flight array self.__next_f
    // (app router). Either may carry the subscription object.
    var embedded = '', nextBuildId = null;
    try {
      var nd = document.getElementById('__NEXT_DATA__');
      if (nd && nd.textContent) {
        embedded += nd.textContent + '\\n';
        try {
          nextBuildId = (JSON.parse(nd.textContent) || {}).buildId || null;
        } catch (e) {}
      }
    } catch (e) {}
    try {
      var nf = (typeof self !== 'undefined' && self.__next_f) ||
        window.__next_f;
      if (nf && nf.length) {
        var parts = [];
        (function collect(o, depth) {
          if (parts.join('').length > 2000000 || depth > 4) return;
          if (typeof o === 'string') { parts.push(o); return; }
          if (o && typeof o === 'object') {
            for (var i = 0; i < o.length; i++) collect(o[i], depth + 1);
          }
        })(nf, 0);
        embedded += parts.join('\\n');
      }
    } catch (e) {}
    if (embedded) {
      addEndpointsFrom(embedded);
      var ep = parseFlight(embedded);
      if (ep >= 0) return done(ep, 'rsc/next-data');
    }
    var queue = [], seenUrl = {}, scanned = 0;
    function chunkScore(u, base) {
      if (/(settings|subscription|usage|billing|account|profile|plan)/i.test(u)) return 0;
      if (/(runtime|main|webpack|turbopack|manifest)/i.test(u)) return 1;
      return base == null ? 2 : base;
    }
    function addChunk(u, base) {
      try { u = new URL(u, location.href).href; } catch (e) { return; }
      if (!/_next\\/static\\//.test(u) || !/\\.js(\\?|#|$)/.test(u)) return;
      if (seenUrl[u] || queue.length + scanned >= 640) return;
      seenUrl[u] = 1;
      queue.push({ u: u, s: chunkScore(u, base) });
      diag.queued = queue.length + scanned;
    }
    function addRefs(text) {
      var t = String(text || '').replace(/\\\\\\//g, '/'), m;
      var re1 = /_next\\/static\\/[A-Za-z0-9._\\-\\/\\[\\]]+?\\.js/g;
      while ((m = re1.exec(t)) !== null) addChunk('/' + m[0], 2);
      var re2 = /["']([^"']*?chunks\\/[^"']+?\\.js)["']/g;
      while ((m = re2.exec(t)) !== null) {
        var p = m[1];
        if (p.indexOf('_next/') >= 0) {
          addChunk('/' + p.replace(/^.*?(_next\\/)/, '$1'), 2);
        } else {
          addChunk('/_next/static/' + p.replace(/^\\.?\\//, ''), 2);
        }
      }
      // Webpack runtime chunk map: 1234:"abcdef0123" entries name
      // lazy chunks static/chunks/1234.abcdef0123.js. This is the
      // ONLY map to a lazy Settings chunk, but most entries are
      // unrelated, so pair-generated urls scan LAST (score 3) and
      // never crowd out explicitly referenced chunks.
      if (t.indexOf('static/chunks/') >= 0) {
        var pairs = t.match(/\\d{2,6}:"[0-9a-f]{8,32}"/g) || [];
        if (pairs.length >= 8) {
          for (var i = 0; i < pairs.length && i < 384; i++) {
            var pm = pairs[i].match(/(\\d{2,6}):"([0-9a-f]{8,32})"/);
            if (pm) {
              addChunk('/_next/static/chunks/' + pm[1] + '.' +
                pm[2] + '.js', 3);
            }
          }
        }
      }
    }
    var candidates = [], candidateSeen = {};
    function addCandidates(text) {
      var ids = actionIdsIn(text), added = 0;
      for (var i = 0; i < ids.length; i++) {
        if (candidateSeen[ids[i]] || candidates.length >= 6) continue;
        candidateSeen[ids[i]] = 1;
        candidates.push(ids[i]);
        added++;
      }
      diag.candidates = candidates.length;
      return added;
    }
    if (embedded) { addRefs(embedded); addCandidates(embedded); }
    if (nextBuildId) {
      addChunk('/_next/static/' + nextBuildId + '/_buildManifest.js', 1);
      addChunk('/_next/static/' + nextBuildId + '/_ssgManifest.js', 1);
    }
    try {
      document.querySelectorAll('script[src]').forEach(function (sc) {
        addChunk(sc.src, 2);
      });
      document.querySelectorAll('link[href]').forEach(function (l) {
        addChunk(l.href, 2);
      });
      document.querySelectorAll('script:not([src])').forEach(function (sc) {
        var t = sc.textContent || '';
        if (!t || t.length > 2000000) return;
        addRefs(t); addEndpointsFrom(t); addCandidates(t);
      });
    } catch (e) {}
    try {
      performance.getEntriesByType('resource').forEach(function (r) {
        addChunk(r.name, 2);
      });
    } catch (e) {}
    var posts = 0;
    async function postAction(id, fullMatrix) {
      var paths = [];
      try {
        if (location.pathname) paths.push(location.pathname);
      } catch (e) {}
      if (paths.indexOf('/') < 0) paths.push('/');
      var bodies = fullMatrix
        ? ['[{"includeAgreement":false}]', '[{}]', '[]',
           '[{"includeAgreement":true}]']
        : ['[{"includeAgreement":false}]'];
      for (var pi = 0; pi < paths.length; pi++) {
        for (var bi = 0; bi < bodies.length; bi++) {
          if (posts >= 14 || Date.now() > deadline) return -1;
          if (pi > 0 && bi > 0 && !fullMatrix) continue;
          posts++;
          try {
            var res = await fetchT(paths[pi], {
              method: 'POST', credentials: 'include',
              cache: 'no-store',
              headers: { 'Next-Action': id,
                'Accept': 'text/x-component',
                'Content-Type': 'text/plain;charset=UTF-8' },
              body: bodies[bi] }, 10000);
            diag.statuses.push(res.status);
            var pct = parseFlight(await res.text());
            if (pct >= 0) return pct;
            if (res.status === 401 || res.status === 403) return -1;
          } catch (e) {
            diag.statuses.push(0);
          }
        }
      }
      return -1;
    }
    async function tryCandidates(fromIdx) {
      for (var i = fromIdx; i < candidates.length; i++) {
        var pct = await postAction(candidates[i], i === fromIdx);
        if (pct >= 0) {
          try {
            localStorage.setItem(
              'museleha.subscriptionActionId', candidates[i]);
          } catch (e) {}
          return pct;
        }
        if (diag.statuses.indexOf(401) >= 0 ||
            diag.statuses.indexOf(403) >= 0) break;
      }
      return -1;
    }
    // 2) Cached action id from a previous successful read.
    var cached = null;
    try {
      cached = localStorage.getItem('museleha.subscriptionActionId');
    } catch (e) {}
    if (cached && /^[0-9a-f]{32,64}$/i.test(cached)) {
      candidateSeen[cached] = 1;
      candidates.push(cached);
      diag.candidates = candidates.length;
      var cp = await postAction(cached, true);
      if (cp >= 0) return done(cp, 'action-cache');
      // Stale id: drop it and rediscover below instead of
      // returning a final -1 (the pre-1.9.5 stuck-"--" bug).
      try {
        localStorage.removeItem('museleha.subscriptionActionId');
      } catch (e) {}
      candidates = [];
      diag.candidates = 0;
    }
    // 3) Seed from server HTML + RSC flight of this route and "/":
    // references every chunk the shell knows, and the flight
    // payload itself may contain the subscription object.
    var seedUrls = [];
    try {
      if (location.pathname && location.pathname !== '/') {
        seedUrls.push(location.pathname);
      }
    } catch (e) {}
    seedUrls.push('/');
    for (var si = 0; si < seedUrls.length; si++) {
      try {
        var hr = await fetchT(seedUrls[si],
          { credentials: 'include' }, 10000);
        var html = await hr.text();
        addRefs(html); addEndpointsFrom(html); addCandidates(html);
        var hp = parseFlight(html);
        if (hp >= 0) return done(hp, 'html-rsc');
        var bid = html.match(
          /_next\\/static\\/([A-Za-z0-9_-]{8,})\\/(?:_buildManifest|_ssgManifest|_middlewareManifest)/) ||
          html.match(/_next\\/static\\/((?!chunks\\/)[A-Za-z0-9_-]{8,})\\//);
        if (bid) {
          addChunk('/_next/static/' + bid[1] + '/_buildManifest.js', 1);
          addChunk('/_next/static/' + bid[1] + '/_ssgManifest.js', 1);
        }
      } catch (e) {}
    }
    try {
      var rscUrl = (location.pathname || '/') +
        (location.search ? location.search + '&' : '?') + '_rsc=1';
      var rr = await fetchT(rscUrl, { credentials: 'include',
        headers: { 'RSC': '1', 'Accept': 'text/x-component' } }, 10000);
      var rsc = await rr.text();
      addRefs(rsc); addEndpointsFrom(rsc); addCandidates(rsc);
      var rp = parseFlight(rsc);
      if (rp >= 0) return done(rp, 'rsc-flight');
    } catch (e) {}
    if (candidates.length) {
      var ip = await tryCandidates(0);
      if (ip >= 0) return done(ip, 'action-inline');
    }
    // 4) Scan chunks in priority batches. As soon as a chunk
    // yields candidate ids, try them; if they fail, resume
    // scanning for more candidates instead of giving up.
    var triedUpTo = candidates.length;
    while (queue.length && scanned < 480 && Date.now() < deadline) {
      queue.sort(function (a, b) { return a.s - b.s; });
      var batch = queue.splice(0, 12);
      scanned += batch.length;
      diag.scanned = scanned;
      var texts = await Promise.all(batch.map(function (it) {
        return fetchT(it.u, { credentials: 'omit',
          cache: 'force-cache' }, 8000)
          .then(function (r) { return r.ok ? r.text() : ''; })
          .catch(function () { return ''; });
      }));
      var foundHere = false;
      for (var j = 0; j < texts.length; j++) {
        if (!texts[j]) continue;
        if (addCandidates(texts[j]) > 0) foundHere = true;
        addEndpointsFrom(texts[j]);
      }
      for (var k = 0; k < texts.length; k++) {
        if (texts[k] && texts[k].length < 4000000) addRefs(texts[k]);
      }
      if (foundHere && candidates.length > triedUpTo) {
        var bp = await tryCandidates(triedUpTo);
        triedUpTo = candidates.length;
        if (bp >= 0) return done(bp, 'action-chunk');
        if (diag.statuses.indexOf(401) >= 0 ||
            diag.statuses.indexOf(403) >= 0) break;
      }
    }
    // 5) Same-origin REST endpoints: discovered in page/chunks
    // first, then the known shapes. GET only, percent fields only.
    ['/api/subscription', '/api/account/subscription',
     '/api/user/subscription', '/api/usage', '/api/account/usage',
     '/api/billing/subscription', '/api/entitlements',
     '/api/me/subscription'].forEach(addEndpoint);
    diag.endpoints = endpoints.length;
    for (var ei = 0; ei < endpoints.length; ei++) {
      if (Date.now() > deadline) break;
      try {
        var er = await fetchT(endpoints[ei], {
          credentials: 'include', cache: 'no-store',
          headers: { 'Accept': 'application/json' } }, 8000);
        diag.statuses.push(er.status);
        if (!er.ok) continue;
        var xp = parseFlight(await er.text());
        if (xp >= 0) return done(xp, 'api:' + endpoints[ei]);
      } catch (e) { diag.statuses.push(0); }
    }
    if (diag.statuses.indexOf(401) >= 0 ||
        diag.statuses.indexOf(403) >= 0) {
      diag.reason = 'chưa đăng nhập hoặc bị chặn (401/403)';
    } else if (!candidates.length) {
      diag.reason = 'không tìm thấy fetchSubscriptionAction trong ' +
        scanned + ' chunk';
    } else if (diag.statuses.indexOf(200) >= 0) {
      diag.reason = 'action/API trả 200 nhưng không có percentUsed';
    } else if (Date.now() >= deadline) {
      diag.reason = 'quét chunk quá lâu (timeout), đã quét ' +
        scanned + ' chunk';
    } else {
      diag.reason = 'action POST lỗi (' +
        diag.statuses.join(',') + ')';
    }
    return done(-1, '');
    })();
    window.__muselehaUsageFetch = run.then(function(pct){
      window.__muselehaUsageFetch = null;
      if (pct >= 0) { window.__muselehaUsagePct = pct; window.__muselehaUsageAt = Date.now(); }
      return pct;
    }, function(){ window.__muselehaUsageFetch = null; return -1; });
    return window.__muselehaUsageFetch;
  } catch(e){ return -1; } })()`;

  // 1.9.7 LIGHT auto read: existing page payload only, plus at most
  // ONE short POST with the cached action id. No chunk scan, no seed
  // HTML/RSC fetch, no retry chain -- that deep path is manual-only
  // (FETCH_SCRIPT via "Làm mới % token"). Resolves a meters object.
  const LIGHT_SCRIPT = '(async function(){try{\n' + shared + `
    var t0 = Date.now();
    function diag(ok, source, reason) {
      var d = { at: t0, ok: ok, source: source || '', reason: reason || '',
        scanned: 0, queued: 0, candidates: 0, statuses: [],
        endpoints: 0, path: location.pathname || '',
        mode: 'light', durationMs: Date.now() - t0 };
      try { window.__muselehaTokenDiag = d; } catch (e) {}
      try { localStorage.setItem('museleha.tokenDiag',
        JSON.stringify(d)); } catch (e) {}
    }
    if (!/(^|\\.)muse\\.ai$/i.test(location.hostname)) {
      diag(false, '', 'không phải muse.ai'); return emptyMeters();
    }
    if (window.__muselehaMeters && metersKnown(window.__muselehaMeters)
        && Date.now() - (window.__muselehaUsageAt || 0) < 60000) {
      diag(true, 'light:cache', ''); return window.__muselehaMeters;
    }
    // Existing payload: Usage dialog text if open, embedded flight.
    var body = (document.body && document.body.innerText) || '';
    if (/weekly limit resets|additional tokens|giới hạn tuần/i.test(body)) {
      var bm = parseMetersText(body.slice(0, 20000));
      if (metersKnown(bm)) {
        window.__muselehaMeters = bm;
        window.__muselehaUsageAt = Date.now();
        diag(true, 'light:usage-text', ''); return bm;
      }
    }
    var embedded = '';
    try {
      var nd = document.getElementById('__NEXT_DATA__');
      if (nd && nd.textContent) embedded += nd.textContent.slice(0, 500000);
    } catch (e) {}
    try {
      var nf = window.__next_f;
      if (nf && nf.length) {
        var parts = [];
        (function collect(o, depth) {
          if (parts.join('').length > 500000 || depth > 4) return;
          if (typeof o === 'string') { parts.push(o); return; }
          if (o && typeof o === 'object') {
            for (var i = 0; i < o.length; i++) collect(o[i], depth + 1);
          }
        })(nf, 0);
        embedded += parts.join('\\n');
      }
    } catch (e) {}
    if (embedded) {
      var em = parseMetersFlight(embedded);
      if (metersKnown(em)) {
        window.__muselehaMeters = em;
        window.__muselehaUsageAt = Date.now();
        diag(true, 'light:embedded', ''); return em;
      }
    }
    // One short POST with the cached action id only.
    var cached = null;
    try { cached = localStorage.getItem(
      'museleha.subscriptionActionId'); } catch (e) {}
    if (!cached) {
      diag(false, '', 'chưa có action-id cache (đọc nhẹ bỏ qua)');
      return emptyMeters();
    }
    try {
      var ctl = typeof AbortController !== 'undefined'
        ? new AbortController() : null;
      var timer = ctl ? setTimeout(function () {
        try { ctl.abort(); } catch (e) {}
      }, 4000) : null;
      var res = await fetch(location.pathname || '/', {
        method: 'POST', credentials: 'include', cache: 'no-store',
        headers: { 'Next-Action': cached,
          'Accept': 'text/x-component',
          'Content-Type': 'text/plain;charset=UTF-8' },
        body: '[{"includeAgreement":false}]',
        signal: ctl ? ctl.signal : undefined });
      if (timer) clearTimeout(timer);
      var text = await res.text();
      var m = parseMetersFlight(text);
      if (metersKnown(m)) {
        window.__muselehaMeters = m;
        window.__muselehaUsagePct = m.weekly;
        window.__muselehaUsageAt = Date.now();
        diag(true, 'light:cached-action', ''); return m;
      }
      diag(false, '', 'action cache HTTP ' + res.status
        + ' không có meter');
      return emptyMeters();
    } catch (e) {
      diag(false, '', 'đọc nhẹ lỗi/timeout');
      return emptyMeters();
    }
  } catch(e){ return emptyMeters(); } })()`;
  const METERS_SCRIPT = `(function(){try{
    return window.__muselehaMeters || null;
  } catch(e){ return null; } })()`;

  /** Last background-fetch diagnostics as JSON ('' when none). */
  const DIAG_SCRIPT = `(function(){try{
    if (window.__muselehaTokenDiag) {
      return JSON.stringify(window.__muselehaTokenDiag);
    }
    return localStorage.getItem('museleha.tokenDiag') || '';
  } catch(e){ return ''; } })()`;

  /* Unread-conversation count (1.9.16): distinct chats with
     new messages, deduped by href; -1 unknown. Same script
     as Android UnreadChats.SCRIPT. */
  const UNREAD_SCRIPT = "(function(){try{var seen={},found=0;function keyOf(el){  var a=el.closest?el.closest('a[href]'):null;  if(a){try{var u=new URL(a.href);    return u.pathname.replace(/\\/+$/,'');}catch(e){return a.href;}}  var holder=el.closest?el.closest('[data-conversation-id],[data-chat-id],[data-thread-id]'):null;  if(holder){return 'id:'+(holder.getAttribute('data-conversation-id')    ||holder.getAttribute('data-chat-id')    ||holder.getAttribute('data-thread-id'));}  return null;}function mark(el){var k=keyOf(el);  if(k&&!seen[k]){seen[k]=1;found++;}}var links=document.querySelectorAll('a[href]');var convLinks=0;var unreadRe=/unread|ch\u01b0a \u0111\u1ecdc|tin m\u1edbi|new message/i;for(var i=0;i<links.length;i++){var a=links[i];  var href=a.getAttribute('href')||'';  var isConv=/\\/(chat|conversation|side-chat|thread)s?\\//i.test(href)    ||/chat|conversation/i.test(a.getAttribute('data-testid')||'');  if(!isConv)continue;convLinks++;  var hay=(a.getAttribute('aria-label')||'')+' '+(a.className||'')    +' '+(a.getAttribute('data-unread')||'');  var bad=unreadRe.test(hay)||a.getAttribute('data-unread')==='true';  if(!bad){var dots=a.querySelectorAll(    '[data-testid*=\"unread\" i],[aria-label*=\"unread\" i],     [class*=\"unread\" i]');    if(dots.length)bad=true;}  if(bad)mark(a);}var marks=document.querySelectorAll(  '[aria-label*=\"unread\" i],[data-unread=\"true\"],   [data-testid*=\"unread\" i]');for(var j=0;j<marks.length;j++)mark(marks[j]);if(convLinks===0&&found===0)return JSON.stringify({count:-1});return JSON.stringify({count:found});}catch(e){return JSON.stringify({count:-1});}})()";
  function unreadLabel(n){return n<=0?'':(n>99?'99+':String(n));}

  return { clamp, parseText, parseObject, parseFlight, parseMetersText, parseMetersObject, parseMetersFlight, normalizeMeters, metersKnown, emptyMeters, actionIdIn, actionIdsIn, level, label, SCRIPT, FETCH_SCRIPT, LIGHT_SCRIPT, METERS_SCRIPT, DIAG_SCRIPT, UNREAD_SCRIPT, unreadLabel, OBSERVER, OPEN_USAGE_SCRIPT };
});
