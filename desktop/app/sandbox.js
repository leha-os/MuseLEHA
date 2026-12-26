'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/**
 * Per-profile sandbox (1.9.12), pure logic shared by main,
 * renderer and tests. Config lives at account.settings.sandbox
 * and is normalized here so a missing/legacy account behaves
 * exactly as before (every feature off, default identity).
 *
 * Isolation rule: nothing in this module holds shared mutable
 * state. normalize/merge always return fresh objects, and the
 * main process reads the config of ONE slot per session, so
 * account A's proxy/UA/blocker can never leak into account B.
 */
(function (root, factory) {
  const api = factory();
  if (typeof module === 'object' && module.exports) module.exports = api;
  else root.Sandbox = api;
})(typeof self !== 'undefined' ? self : this, function () {
  const UA_PRESETS = [
    { id: 'default', label: 'Mặc định' },
    { id: 'firefox-pc', label: 'Firefox PC' },
    { id: 'chrome-pc', label: 'Chrome PC' },
    { id: 'safari-mac', label: 'Safari macOS' },
  ];
  const PROXY_TYPES = ['http', 'https', 'socks5'];
  const TIMEZONES = ['', 'Asia/Ho_Chi_Minh', 'Asia/Singapore',
    'Asia/Tokyo', 'Asia/Shanghai', 'Europe/London', 'Europe/Paris',
    'America/New_York', 'America/Chicago', 'America/Los_Angeles',
    'Australia/Sydney', 'UTC'];

  function defaultSandbox() {
    return {
      uaPreset: 'default',
      desktopSite: true,
      proxy: { enabled: false, type: 'http', host: '', port: 0,
        username: '', password: '' },
      blockThirdPartyCookies: false,
      hideWebrtcIp: false,
      dnt: false,
      gpc: false,
      timezone: '',
      adblock: false,
      adblockAllowlist: '',
      adblockUpdateUrl: '',
      darkPages: false,
      noImages: false,
    };
  }
  const str = (v, max) => String(v == null ? '' : v).slice(0, max);
  function validTimezone(tz) {
    if (!tz) return true;
    try {
      new Intl.DateTimeFormat('en-US', { timeZone: tz });
      return true;
    } catch (_) { return false; }
  }
  function normalizeSandbox(raw) {
    const d = defaultSandbox();
    const r = (raw && typeof raw === 'object' && !Array.isArray(raw))
      ? raw : {};
    const p = (r.proxy && typeof r.proxy === 'object'
      && !Array.isArray(r.proxy)) ? r.proxy : {};
    const port = Math.floor(Number(p.port));
    const tz = str(r.timezone, 64).trim();
    return {
      uaPreset: UA_PRESETS.some((u) => u.id === r.uaPreset)
        ? r.uaPreset : d.uaPreset,
      // Only an explicit false turns desktop-site off.
      desktopSite: r.desktopSite !== false,
      proxy: {
        enabled: p.enabled === true,
        type: PROXY_TYPES.includes(p.type) ? p.type : 'http',
        host: str(p.host, 255).trim(),
        port: (port >= 1 && port <= 65535) ? port : 0,
        username: str(p.username, 128),
        password: str(p.password, 256),
      },
      blockThirdPartyCookies: r.blockThirdPartyCookies === true,
      hideWebrtcIp: r.hideWebrtcIp === true,
      dnt: r.dnt === true,
      gpc: r.gpc === true,
      timezone: validTimezone(tz) ? tz : '',
      adblock: r.adblock === true,
      adblockAllowlist: str(r.adblockAllowlist, 2000),
      adblockUpdateUrl: str(r.adblockUpdateUrl, 500),
      darkPages: r.darkPages === true,
      noImages: r.noImages === true,
    };
  }
  /** Merge a patch into one account's config. Never mutates the
   *  inputs, so patching A cannot touch B's stored object. */
  function mergeSandbox(current, patch) {
    const cur = normalizeSandbox(current);
    const p = (patch && typeof patch === 'object') ? patch : {};
    return normalizeSandbox({ ...cur, ...p,
      proxy: { ...cur.proxy,
        ...((p.proxy && typeof p.proxy === 'object') ? p.proxy : {}) } });
  }

  /* ---- Browser identity ---- */
  function presetUA(preset, chromeVersion) {
    const v = chromeVersion || '140.0.0.0';
    switch (preset) {
      case 'firefox-pc':
        return 'Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) ' +
          'Gecko/20100101 Firefox/140.0';
      case 'chrome-pc':
        return 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) ' +
          'AppleWebKit/537.36 (KHTML, like Gecko) Chrome/' + v +
          ' Safari/537.36';
      case 'safari-mac':
        return 'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) ' +
          'AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.4 ' +
          'Safari/605.1.15';
      default: return '';
    }
  }
  const MOBILE_UA = 'Mozilla/5.0 (Linux; Android 14; Pixel 8) ' +
    'AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 ' +
    'Mobile Safari/537.36';
  /** UA for this account. desktopSite off = phone identity so
   *  sites serve their mobile layout; on = the chosen preset
   *  (or the app default when preset is 'default'). */
  function effectiveUA(rawCfg, defaultUA, chromeVersion) {
    const cfg = normalizeSandbox(rawCfg);
    if (!cfg.desktopSite) return MOBILE_UA;
    return presetUA(cfg.uaPreset, chromeVersion) || defaultUA || '';
  }

  function hostOf(url) {
    try { return new URL(String(url || '')).hostname.toLowerCase(); }
    catch (_) { return ''; }
  }
  // Same-site approximation: registrable domain (eTLD+1) with
  // a short list of two-label public suffixes. api.example.com
  // and news.example.com are first-party to each other.
  const TWO_LABEL_SUFFIXES = new Set(['co.uk', 'org.uk', 'com.vn',
    'net.vn', 'org.vn', 'com.au', 'net.au', 'co.jp', 'com.br',
    'com.cn', 'com.tw', 'co.kr', 'com.sg', 'com.my', 'co.id']);
  function siteOf(host) {
    const labels = String(host || '').split('.').filter(Boolean);
    if (labels.length <= 2) return labels.join('.');
    const last2 = labels.slice(-2).join('.');
    return TWO_LABEL_SUFFIXES.has(last2)
      ? labels.slice(-3).join('.') : last2;
  }
  function relatedHosts(a, b) {
    if (!a || !b) return false;
    return siteOf(a) === siteOf(b);
  }
  /** Third-party = request host unrelated to the page (referrer)
   *  host. No referrer (main frame, typed URL) is first-party:
   *  we never strip cookies we cannot attribute. */
  function isThirdParty(url, referrer) {
    const h = hostOf(url);
    const r = hostOf(referrer);
    if (!h || !r) return false;
    return !relatedHosts(h, r);
  }

  /**
   * Apply this account's identity/privacy to outgoing headers.
   * Input headers are the already-cleaned Chrome identity from
   * identity.js; Firefox/Safari must not keep Chrome client
   * hints (that mismatch is itself a fingerprint).
   */
  function applySandboxHeaders(headers, rawCfg, opts) {
    const cfg = normalizeSandbox(rawCfg);
    const o = opts || {};
    const out = { ...(headers || {}) };
    const drop = (re) => {
      for (const k of Object.keys(out)) if (re.test(k)) delete out[k];
    };
    if (!cfg.desktopSite || cfg.uaPreset !== 'default') {
      drop(/^user-agent$/i);
      out['User-Agent'] = effectiveUA(cfg, o.defaultUA,
        o.chromeVersion);
      if (!cfg.desktopSite) out['sec-ch-ua-mobile'] = '?1';
      else if (cfg.uaPreset === 'firefox-pc'
          || cfg.uaPreset === 'safari-mac') drop(/^sec-ch-ua/i);
    }
    if (cfg.dnt) { drop(/^dnt$/i); out.DNT = '1'; }
    if (cfg.gpc) { drop(/^sec-gpc$/i); out['Sec-GPC'] = '1'; }
    if (cfg.blockThirdPartyCookies
        && isThirdParty(o.url, o.referrer)) drop(/^cookie$/i);
    return out;
  }
  /** Remove Set-Cookie from a response (third-party cookie
   *  blocking, response side). Returns a fresh header object. */
  function stripSetCookie(headers) {
    const out = {};
    for (const [k, v] of Object.entries(headers || {})) {
      if (/^set-cookie$/i.test(k)) continue;
      out[k] = v;
    }
    return out;
  }

  /* ---- Proxy ---- */
  function validateProxy(rawProxy) {
    const p = normalizeSandbox({ proxy: rawProxy }).proxy;
    const errors = [];
    if (!p.enabled) return { ok: true, errors, proxy: p };
    if (!p.host) errors.push('Chưa nhập host proxy.');
    else if (/[\s/@]/.test(p.host) || p.host.includes('://')) {
      errors.push('Host proxy không hợp lệ (chỉ host/IP, ' +
        'không kèm scheme hay đường dẫn).');
    } else if (!/^[A-Za-z0-9._-]+$/.test(p.host)
        && !/^\[?[0-9a-fA-F:]+\]?$/.test(p.host)) {
      errors.push('Host proxy không hợp lệ.');
    }
    if (!p.port) errors.push('Port proxy phải từ 1 đến 65535.');
    return { ok: errors.length === 0, errors, proxy: p };
  }
  /** Electron session.setProxy proxyRules for this account, or
   *  '' when disabled/invalid (caller then forces direct). */
  function buildProxyRules(rawProxy) {
    const { ok, proxy: p } = validateProxy(rawProxy);
    if (!ok || !p.enabled) return '';
    const host = (p.host.includes(':') && !p.host.startsWith('['))
      ? '[' + p.host + ']' : p.host;
    const hp = host + ':' + p.port;
    if (p.type === 'socks5') return 'socks5://' + hp;
    if (p.type === 'https') return 'https=' + hp;
    return 'http=' + hp + ';https=' + hp;
  }

  /* ---- Ad / tracker blocker ---- */
  // Small built-in list of well-known ad/tracker hosts. Suffix
  // match: listing a domain covers its subdomains.
  const TRACKER_DOMAINS = [
    'doubleclick.net', 'googlesyndication.com',
    'googleadservices.com', 'google-analytics.com',
    'googletagmanager.com', 'adservice.google.com', '2mdn.net',
    'connect.facebook.net', 'analytics.twitter.com',
    'ads-twitter.com', 'snap.licdn.com', 'px.ads.linkedin.com',
    'bat.bing.com', 'clarity.ms', 'hotjar.com', 'fullstory.com',
    'mouseflow.com', 'mixpanel.com', 'cdn.segment.com',
    'api.amplitude.com', 'scorecardresearch.com', 'quantserve.com',
    'adnxs.com', 'adsrvr.org', 'amazon-adsystem.com', 'criteo.com',
    'criteo.net', 'taboola.com', 'outbrain.com', 'pubmatic.com',
    'rubiconproject.com', 'openx.net', 'smartadserver.com',
    'teads.tv', 'moatads.com', 'adsafeprotected.com',
    'casalemedia.com', 'mc.yandex.ru', 'ads.yahoo.com',
    'advertising.com', 'adform.net', 'bidswitch.net',
    'media.net', 'mgid.com', 'revcontent.com',
  ];
  // Never blocked, whatever the toggles say: the app itself and
  // sign-in flows must keep working.
  const PROTECTED_SUFFIXES = [
    'muse.ai', 'anthropic.com', 'claude.ai', 'meta.ai',
    'accounts.google.com', 'login.microsoftonline.com',
    'appleid.apple.com', 'auth0.com', 'okta.com',
  ];
  const AUTH_LABELS = new Set(['accounts', 'login', 'auth',
    'oauth', 'signin', 'sign-in', 'sso', 'id']);
  function isProtectedHost(host) {
    const h = String(host || '').toLowerCase();
    if (!h) return true; // unparseable: do not block
    if (PROTECTED_SUFFIXES.some((s) => h === s
        || h.endsWith('.' + s))) return true;
    const labels = h.split('.');
    return labels.length > 2 && AUTH_LABELS.has(labels[0]);
  }
  function matchTracker(url) {
    const h = hostOf(url);
    if (!h || isProtectedHost(h)) return false;
    return TRACKER_DOMAINS.some((d) => h === d
      || h.endsWith('.' + d));
  }
  function shouldBlockRequest(rawCfg, url, resourceType, pageUrl,
      matcher) {
    const cfg = normalizeSandbox(rawCfg);
    if (resourceType === 'mainFrame' || !cfg.adblock) return false;
    // 1.9.15 EasyList matcher (exceptions/cosmetic/allowlist/
    // first-party) when main supplies one; legacy host list else.
    if (matcher) return matcher.shouldBlock(url, pageUrl, false);
    return matchTracker(url);
  }
  /** No-images: cancel image loads except on protected hosts
   *  (Muse chat images/avatars keep working). */
  function shouldBlockImage(rawCfg, url, resourceType) {
    const cfg = normalizeSandbox(rawCfg);
    if (!cfg.noImages || resourceType !== 'image') return false;
    return !isProtectedHost(hostOf(url));
  }

  /* ---- Page tools ---- */
  const DARK_CSS = 'html{filter:invert(1) hue-rotate(180deg)!important;' +
    'background:#111!important}' +
    'img,video,canvas,iframe,picture,svg image{' +
    'filter:invert(1) hue-rotate(180deg)!important}';
  const NO_IMAGES_CSS = 'img,picture,video,canvas{' +
    'visibility:hidden!important}';
  const READER_SCRIPT = `(function(){
    if (window.__muselehaReader) { location.reload(); return 'off'; }
    var cand = document.querySelector('article')
      || document.querySelector('main')
      || document.querySelector('[role="main"]') || document.body;
    var clone = cand.cloneNode(true);
    clone.querySelectorAll('script,style,nav,header,footer,aside,' +
      'form,iframe,noscript,button,input,select,textarea')
      .forEach(function(n){ n.remove(); });
    var paras = Array.prototype.slice.call(
      clone.querySelectorAll('p,h1,h2,h3,h4,li,blockquote,pre'));
    var body = paras.map(function(n){
      return '<p>' + n.textContent.trim()
        .replace(/&/g,'&amp;').replace(/</g,'&lt;') + '</p>';
    }).filter(function(s){ return s.length > 12; }).join('');
    if (!body) body = '<p>' + (clone.innerText || '')
      .replace(/&/g,'&amp;').replace(/</g,'&lt;') + '</p>';
    var title = (document.title || '').replace(/&/g,'&amp;')
      .replace(/</g,'&lt;');
    document.body.innerHTML =
      '<article style="max-width:720px;margin:40px auto;' +
      'padding:0 20px;font:18px/1.75 Georgia,serif;color:#1a1a1a">' +
      '<h1 style="font-size:30px;line-height:1.3">' + title +
      '</h1>' + body + '</article>';
    document.body.style.background = '#fdfcf8';
    window.__muselehaReader = true;
    window.scrollTo(0, 0);
    return 'on';
  })()`;
  const UNLOCK_COPY_SCRIPT = `(function(){
    ['copy','cut','contextmenu','selectstart','dragstart']
      .forEach(function(ev){
        document.addEventListener(ev, function(e){
          e.stopImmediatePropagation();
        }, true);
      });
    document.querySelectorAll('*').forEach(function(n){
      n.removeAttribute('oncopy'); n.removeAttribute('oncut');
      n.removeAttribute('oncontextmenu');
      n.removeAttribute('onselectstart');
      n.style.setProperty('user-select', 'text', 'important');
      n.style.setProperty('-webkit-user-select', 'text',
        'important');
    });
    if (document.body) {
      document.body.oncopy = null;
      document.body.oncontextmenu = null;
      document.body.onselectstart = null;
    }
    return 'ok';
  })()`;
  /** Google Translate proxy URL for the current page, or ''
   *  when it cannot/should not be translated this way. */
  function translateUrl(rawUrl, targetLang) {
    let u;
    try { u = new URL(String(rawUrl || '')); } catch (_) { return ''; }
    if (u.protocol !== 'https:' && u.protocol !== 'http:') return '';
    const host = u.hostname.toLowerCase();
    if (host.endsWith('.translate.goog')
        || isProtectedHost(host)) return '';
    const tl = /^[a-z]{2}(-[A-Za-z]{2})?$/.test(targetLang || '')
      ? targetLang : 'vi';
    const proxied = host.replace(/\./g, '-') + '.translate.goog';
    const q = new URLSearchParams(u.search);
    q.set('_x_tr_sl', 'auto');
    q.set('_x_tr_tl', tl);
    q.set('_x_tr_hl', tl);
    return 'https://' + proxied + u.pathname + '?' + q.toString()
      + u.hash;
  }

  return {
    UA_PRESETS, PROXY_TYPES, TIMEZONES, MOBILE_UA,
    TRACKER_DOMAINS, PROTECTED_SUFFIXES,
    defaultSandbox, normalizeSandbox, mergeSandbox,
    presetUA, effectiveUA, hostOf, relatedHosts, isThirdParty,
    applySandboxHeaders, stripSetCookie,
    validateProxy, buildProxyRules,
    isProtectedHost, matchTracker, shouldBlockRequest,
    shouldBlockImage, validTimezone,
    DARK_CSS, NO_IMAGES_CSS, READER_SCRIPT, UNLOCK_COPY_SCRIPT,
    translateUrl,
  };
});
