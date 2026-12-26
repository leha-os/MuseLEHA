'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/**
 * EasyList-style ad/tracker blocker (1.9.15), mirror of Android
 * AdBlock.java: "||domain^", "||domain/path", "@@" exceptions,
 * "##" cosmetic rules, first-party exemption, protected auth/app
 * hosts, per-profile allowlist, bundled curated list + optional
 * https update URL. Pure logic; matching is set lookups only.
 */
(function (root, factory) {
  const api = factory();
  if (typeof module === 'object' && module.exports) module.exports = api;
  else root.AdBlock = api;
})(typeof self !== 'undefined' ? self : this, function () {
  const PROTECTED = ['muse.ai', 'anthropic.com', 'claude.ai',
    'meta.ai', 'accounts.google.com', 'login.microsoftonline.com',
    'appleid.apple.com', 'accounts.meta.com', 'auth0.com', 'okta.com'];
  const TWO_LABEL = new Set(['co.uk', 'org.uk', 'com.vn', 'net.vn',
    'org.vn', 'com.au', 'net.au', 'co.jp', 'com.br', 'com.cn',
    'com.tw', 'co.kr', 'com.sg', 'com.my', 'co.id']);
  const LEGACY_TRACKERS = ['doubleclick.net', 'googlesyndication.com',
    'googleadservices.com', 'google-analytics.com',
    'googletagmanager.com', 'adservice.google.com', '2mdn.net',
    'connect.facebook.net', 'analytics.twitter.com', 'ads-twitter.com',
    'snap.licdn.com', 'px.ads.linkedin.com', 'bat.bing.com',
    'clarity.ms', 'hotjar.com', 'fullstory.com', 'mouseflow.com',
    'mixpanel.com', 'cdn.segment.com', 'api.amplitude.com',
    'scorecardresearch.com', 'quantserve.com', 'adnxs.com',
    'adsrvr.org', 'amazon-adsystem.com', 'criteo.com', 'criteo.net',
    'taboola.com', 'outbrain.com', 'pubmatic.com', 'rubiconproject.com',
    'openx.net', 'smartadserver.com', 'teads.tv', 'moatads.com',
    'adsafeprotected.com', 'doubleverify.com', 'mc.yandex.ru',
    'ads.yahoo.com', 'advertising.com', 'adform.net', 'bidswitch.net',
    'media.net', 'mgid.com', 'revcontent.com'];

  function cleanHost(h) {
    let s = String(h || '').trim().toLowerCase();
    if (s.startsWith('*.')) s = s.slice(2);
    if (s.startsWith('.')) s = s.slice(1);
    const colon = s.indexOf(':');
    if (colon >= 0) s = s.slice(0, colon);
    return /^[a-z0-9._-]+$/.test(s) ? s : '';
  }
  function hostOf(url) {
    try { return new URL(String(url || '')).hostname.toLowerCase(); }
    catch (_) { return ''; }
  }
  function pathOf(url) {
    try { return new URL(String(url || '')).pathname.toLowerCase(); }
    catch (_) { return '/'; }
  }
  function siteOf(host) {
    const h = cleanHost(host);
    if (!h) return '';
    const labels = h.split('.');
    if (labels.length <= 2) return h;
    const last2 = labels.slice(-2).join('.');
    return TWO_LABEL.has(last2) ? labels.slice(-3).join('.') : last2;
  }
  function isProtectedHost(host) {
    const h = cleanHost(host);
    if (!h) return true;
    if (PROTECTED.some((s) => h === s || h.endsWith('.' + s))) return true;
    const labels = h.split('.');
    return labels.length > 2 && ['accounts', 'login', 'auth', 'oauth',
      'signin', 'sso'].includes(labels[0]);
  }
  function parse(text) {
    const r = { blockHosts: new Set(), blockPaths: [],
      exceptionHosts: new Set(), exceptionPaths: [],
      genericCosmetic: [], cosmetic: new Map(), total: 0, skipped: 0 };
    if (!text) return r;
    for (const raw of String(text).split('\n')) {
      const line = raw.trim();
      if (!line || line.startsWith('!') || line.startsWith('[')
          || line.startsWith('# ')) continue;
      r.total++;
      if (!parseLine(r, line)) r.skipped++;
    }
    return r;
  }
  function parseLine(r, line) {
    const cos = line.indexOf('##');
    if (cos >= 0 && !line.startsWith('||') && !line.startsWith('@@')) {
      const domains = line.slice(0, cos).trim();
      const selector = line.slice(cos + 2).trim();
      if (!selector || selector.length > 300
          || /[{}<]/.test(selector)) return false;
      if (!domains) { r.genericCosmetic.push(selector); return true; }
      let any = false;
      for (const d of domains.split(',')) {
        const dom = cleanHost(d.trim());
        if (!dom || d.trim().startsWith('~')) continue;
        if (!r.cosmetic.has(dom)) r.cosmetic.set(dom, []);
        r.cosmetic.get(dom).push(selector);
        any = true;
      }
      return any;
    }
    if (/#@#|#\$#|#%#/.test(line)) return false;
    const exception = line.startsWith('@@');
    let body = exception ? line.slice(2) : line;
    const dollar = body.indexOf('$');
    if (dollar >= 0) body = body.slice(0, dollar);
    body = body.trim();
    if (body.startsWith('||')) body = body.slice(2);
    else if (body.startsWith('|')) body = body.slice(1);
    if (body.endsWith('^')) body = body.slice(0, -1);
    if (body.endsWith('|')) body = body.slice(0, -1);
    if (!body || body.includes('*') || body.includes(' ')) return false;
    const slash = body.indexOf('/');
    const host = cleanHost(slash >= 0 ? body.slice(0, slash) : body);
    if (!host || !host.includes('.')) return false;
    if (slash >= 0) {
      const path = body.slice(slash).toLowerCase();
      if (path.length > 200) return false;
      (exception ? r.exceptionPaths : r.blockPaths).push(host + path);
    } else {
      (exception ? r.exceptionHosts : r.blockHosts).add(host);
    }
    return true;
  }
  function hostIn(set, host) {
    let h = host;
    for (;;) {
      if (set.has(h)) return true;
      const dot = h.indexOf('.');
      if (dot < 0) return false;
      h = h.slice(dot + 1);
      if (!h.includes('.')) return set.has(h);
    }
  }
  function pathIn(rules, host, path) {
    return rules.some((rule) => {
      const slash = rule.indexOf('/');
      const rh = rule.slice(0, slash);
      return (host === rh || host.endsWith('.' + rh))
        && path.startsWith(rule.slice(slash));
    });
  }
  function parseAllowlist(text) {
    const out = new Set();
    for (const part of String(text || '').split(/[,\s]+/)) {
      const h = cleanHost(part);
      if (h) out.add(h);
    }
    return out;
  }
  function createMatcher(rules, allowlist) {
    const m = { rules: rules || parse(''),
      allowlist: allowlist || new Set(), blocked: 0,
      allowedByException: 0,
      shouldBlock(url, pageUrl, isMainFrame) {
        if (isMainFrame || !url) return false;
        const u = String(url).trim().toLowerCase();
        if (!u.startsWith('http://') && !u.startsWith('https://')) {
          return false;
        }
        const host = hostOf(u);
        if (!host || isProtectedHost(host)) return false;
        const pageHost = pageUrl ? hostOf(String(pageUrl).toLowerCase()) : '';
        if (pageHost) {
          if (siteOf(host) === siteOf(pageHost)) return false;
          if (hostIn(m.allowlist, pageHost)
              || m.allowlist.has(siteOf(pageHost))) return false;
        }
        const path = pathOf(u);
        if (hostIn(m.rules.exceptionHosts, host)
            || pathIn(m.rules.exceptionPaths, host, path)) {
          m.allowedByException++;
          return false;
        }
        const hit = hostIn(m.rules.blockHosts, host)
          || pathIn(m.rules.blockPaths, host, path)
          || LEGACY_TRACKERS.some((d) => host === d
            || host.endsWith('.' + d));
        if (hit) m.blocked++;
        return hit;
      },
      cosmeticCss(pageHost) {
        const host = cleanHost(pageHost);
        if (!host || isProtectedHost(host)
            || hostIn(m.allowlist, host)) return '';
        let sels = [...m.rules.genericCosmetic];
        let h = host;
        for (;;) {
          const v = m.rules.cosmetic.get(h);
          if (v) sels.push(...v);
          const dot = h.indexOf('.');
          if (dot < 0) break;
          h = h.slice(dot + 1);
        }
        if (!sels.length) return '';
        if (sels.length > 400) sels = sels.slice(0, 400);
        return sels.join(',') + '{display:none!important}';
      },
    };
    return m;
  }
  function validUpdateUrl(url) {
    const u = String(url || '').trim();
    if (!u.toLowerCase().startsWith('https://')) return false;
    const host = hostOf(u.toLowerCase());
    return !!host && host.includes('.') && !u.includes('@')
      && u.length <= 500;
  }
  const BUNDLED_RULES = [
    '! MuseLEHA curated ad/tracker rules (1.9.15)',
    '||doubleclick.net^', '||googlesyndication.com^',
    '||googleadservices.com^', '||google-analytics.com^',
    '||googletagmanager.com^', '||googletagservices.com^',
    '||adservice.google.com^', '||2mdn.net^',
    '||connect.facebook.net^', '||analytics.twitter.com^',
    '||ads-twitter.com^', '||snap.licdn.com^',
    '||px.ads.linkedin.com^', '||bat.bing.com^', '||clarity.ms^',
    '||hotjar.com^', '||fullstory.com^', '||mouseflow.com^',
    '||mixpanel.com^', '||segment.io^', '||segment.com^',
    '||amplitude.com^', '||scorecardresearch.com^',
    '||quantserve.com^', '||quantcast.com^', '||adnxs.com^',
    '||adsrvr.org^', '||amazon-adsystem.com^', '||criteo.com^',
    '||criteo.net^', '||taboola.com^', '||outbrain.com^',
    '||pubmatic.com^', '||rubiconproject.com^', '||openx.net^',
    '||smartadserver.com^', '||teads.tv^', '||moatads.com^',
    '||adsafeprotected.com^', '||doubleverify.com^',
    '||mc.yandex.ru^', '||ads.yahoo.com^', '||advertising.com^',
    '||adform.net^', '||bidswitch.net^', '||media.net^',
    '||mgid.com^', '||revcontent.com^', '||demdex.net^',
    '||omtrdc.net^', '||everesttech.net^', '||bluekai.com^',
    '||krxd.net^', '||rlcdn.com^', '||tapad.com^',
    '||serving-sys.com^', '||casalemedia.com^', '||smartlook.com^',
    '||logrocket.com^', '||ads.linkedin.com^', '||ads.twitter.com^',
    '@@||connect.facebook.net/en_US/fbevents.js',
    '##.adsbygoogle', '##ins.adsbygoogle', '##[id^="google_ads_"]',
    '##[id^="div-gpt-ad"]', '##.ad-banner', '##.ad-container',
    '##.advertisement', '##iframe[src*="doubleclick"]',
    '##iframe[src*="googlesyndication"]',
    'youtube.com##.ytp-ad-overlay-container',
    'youtube.com##ytd-ad-slot-renderer', '',
  ].join('\n');
  let bundled = null;
  function bundledMatcher(allowlist) {
    if (!bundled) {
      bundled = createMatcher(parse(BUNDLED_RULES), allowlist);
      return bundled;
    }
    if (allowlist && allowlist.size !== bundled.allowlist.size) {
      return createMatcher(bundled.rules, allowlist);
    }
    return bundled;
  }
  return { parse, createMatcher, parseAllowlist, validUpdateUrl,
    bundledMatcher, BUNDLED_RULES, siteOf, isProtectedHost,
    cleanHost, hostOf };
});
