'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/**
 * Browser identity + popup routing (pure logic, unit-tested).
 *
 * Sign-in providers (Google above all) reject embedded shells whose
 * user agent or client hints still carry Electron/app tokens, and
 * OAuth flows expect a real popup window that keeps window.opener.
 * This module builds a plain desktop-Chrome identity from the bundled
 * Chromium version and decides, for every window.open, whether it is
 * an in-app sign-in popup (same session/partition, opener preserved),
 * an external link for the system browser, or denied outright.
 *
 * Honest limit: matching Chrome's UA/client hints removes the
 * Electron signals, but a provider may still refuse sign-in inside
 * any embedded shell. The UI keeps an explicit system-browser
 * fallback for that case; it never claims a bypass.
 */

// Hosts whose popups are sign-in / account flows and must stay
// in-app on the opener's session so cookies land in the right
// partition and window.opener postMessage keeps working.
const AUTH_SUFFIXES = [
  'muse.ai', 'meta.ai', 'meta.com', 'facebook.com', 'instagram.com',
  'google.com', 'googleapis.com', 'gstatic.com', 'youtube.com',
  'apple.com', 'microsoft.com', 'microsoftonline.com', 'live.com',
  'openai.com', 'chatgpt.com', 'anthropic.com', 'claude.ai',
  'github.com', 'gitlab.com', 'bitbucket.org', 'x.com', 'twitter.com',
  'zalo.me', 'whatsapp.com', 'telegram.org', 'tiktok.com',
];
// Generic sign-in subdomains on any service (accounts.*, login.*,
// auth.*, oauth.*, signin.*, sso.*, id.*).
const AUTH_LABELS = new Set([
  'accounts', 'login', 'auth', 'oauth', 'signin', 'sign-in', 'sso', 'id',
]);

function hostOf(url) {
  try { return new URL(url).hostname.toLowerCase(); } catch (_) { return ''; }
}

function isAuthHost(host) {
  const h = String(host || '').toLowerCase();
  if (!h) return false;
  if (AUTH_SUFFIXES.some((s) => h === s || h.endsWith('.' + s))) return true;
  const labels = h.split('.');
  return labels.length > 2 && AUTH_LABELS.has(labels[0]);
}

function relatedHosts(a, b) {
  if (!a || !b) return false;
  return a === b || a.endsWith('.' + b) || b.endsWith('.' + a);
}

/**
 * Decide a window.open / target=_blank request.
 * Returns 'popup' (in-app window, same session, opener preserved),
 * 'external' (system browser), or 'deny'.
 */
// Code-hosting pages are external links (GitHub release etc.);
// only their login/OAuth paths stay in-app as sign-in popups.
const CODE_HOSTS = ['github.com', 'gitlab.com', 'bitbucket.org'];
function isExternalLink(url, currentUrl) {
  let u;
  try { u = new URL(String(url || '')); } catch (_) { return false; }
  if (u.protocol !== 'https:' && u.protocol !== 'http:') return false;
  const host = u.hostname.toLowerCase();
  if (relatedHosts(host, hostOf(currentUrl))) return false;
  if (CODE_HOSTS.some((h) => host === h || host.endsWith('.' + h))) {
    return !/(login|oauth|signin|sign-in|sso)/i.test(u.pathname);
  }
  return !isAuthHost(host);
}

function popupDecision(url, openerUrl) {
  const raw = String(url || '');
  if (raw === 'about:blank') return 'popup'; // window.open('') flows
  let u;
  try { u = new URL(raw); } catch (_) { return 'deny'; }
  if (/^(mailto|tel|sms):$/i.test(u.protocol)) return 'external';
  if (u.protocol !== 'https:' && u.protocol !== 'http:') return 'deny';
  if (u.protocol === 'https:' && !isExternalLink(raw, openerUrl)) {
    return 'popup';
  }
  return 'external';
}

function chromeMajor(chromeVersion) {
  return String(chromeVersion || '131').split('.')[0];
}

function cleanUA(chromeVersion, platform) {
  const v = chromeVersion || '131.0.0.0';
  const osPart = platform === 'darwin'
    ? 'Macintosh; Intel Mac OS X 10_15_7'
    : platform === 'linux'
      ? 'X11; Linux x86_64'
      : 'Windows NT 10.0; Win64; x64';
  return 'Mozilla/5.0 (' + osPart + ') AppleWebKit/537.36 ' +
    '(KHTML, like Gecko) Chrome/' + v + ' Safari/537.36';
}

function clientHintHeaders(chromeVersion, platform) {
  const major = chromeMajor(chromeVersion);
  const full = chromeVersion || (major + '.0.0.0');
  const platformName = platform === 'darwin' ? '"macOS"'
    : platform === 'linux' ? '"Linux"' : '"Windows"';
  return {
    'User-Agent': cleanUA(chromeVersion, platform),
    'sec-ch-ua': '"Chromium";v="' + major + '", "Google Chrome";v="' +
      major + '", "Not-A.Brand";v="99"',
    'sec-ch-ua-full-version-list': '"Chromium";v="' + full +
      '", "Google Chrome";v="' + full + '", "Not-A.Brand";v="99.0.0.0"',
    'sec-ch-ua-mobile': '?0',
    'sec-ch-ua-platform': platformName,
    'Accept-Language': 'vi-VN,vi;q=0.9,en-US;q=0.8,en;q=0.7',
  };
}

/**
 * Rewrite outgoing request headers to the clean Chrome identity:
 * forced headers win over any case-variant Chromium already set
 * (Sec-CH-UA vs sec-ch-ua duplicates would leak the Electron brand),
 * and any other header whose value mentions Electron/the app is
 * dropped. Unrelated headers pass through untouched.
 */
function normalizeRequestHeaders(headers, chromeVersion, platform) {
  const forced = clientHintHeaders(chromeVersion, platform);
  const forcedKeys = new Set(Object.keys(forced).map((k) => k.toLowerCase()));
  const out = {};
  for (const [k, v] of Object.entries(headers || {})) {
    if (forcedKeys.has(k.toLowerCase())) continue;
    if (/electron|museleha/i.test(String(v))) continue;
    out[k] = v;
  }
  return { ...out, ...forced };
}

// Permissions a sign-in / meeting page legitimately needs. Granted
// only on trusted auth/app hosts (Google/Gemini/Gmail, Muse, Meta,
// Microsoft, Apple, OpenAI, GitHub, ... or a generic auth subdomain),
// never blanket-granted to arbitrary pages. WebAuthn/passkey names
// cover Chromium's publickey-credentials-* permission strings.
const TRUSTED_PERMISSIONS = new Set([
  'media', 'geolocation', 'notifications', 'fullscreen', 'pointerLock',
  'clipboard-read', 'clipboard-sanitized-write', 'display-capture',
  'publickey-credentials-get', 'publickey-credentials-create',
  'webauthn', 'midi', 'midiSysex', 'hid', 'usb', 'serial',
]);
const SAFE_PERMISSIONS = new Set(['fullscreen', 'clipboard-sanitized-write']);
function permissionAllowed(permission, url) {
  const perm = String(permission || '');
  let u;
  try { u = new URL(String(url || '')); } catch (_) { return false; }
  if (u.protocol !== 'https:') return false;
  if (isAuthHost(u.hostname)) return TRUSTED_PERMISSIONS.has(perm);
  return SAFE_PERMISSIONS.has(perm);
}

const THEME_NAMES = ['mono', 'warm', 'midnight'];
const THEME_MODES = ['light', 'dark', 'system'];
const normalizeThemeName = (v) => (THEME_NAMES.includes(v) ? v : 'mono');
const normalizeThemeMode = (v) => (THEME_MODES.includes(v) ? v : 'system');

module.exports = {
  AUTH_SUFFIXES, hostOf, isAuthHost, relatedHosts, popupDecision,
  isExternalLink,
  chromeMajor, cleanUA, clientHintHeaders, normalizeRequestHeaders,
  TRUSTED_PERMISSIONS, permissionAllowed,
  THEME_NAMES, THEME_MODES, normalizeThemeName, normalizeThemeMode,
};
