'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/** Preload for account/app/connector <webview> pages and sign-in
 * popup windows: minimal bridge for the injected automation, plus
 * removal of the remaining Electron identity signals a page can
 * read (navigator.webdriver, userAgentData brands, Node globals).
 * The account slot is resolved in the main process from the sender
 * webContents id; pages cannot supply it.
 *
 * Honest limit: this only makes the shell present the same public
 * identity as desktop Chrome. It is not a bypass — a provider may
 * still refuse sign-in inside any embedded shell, and the UI keeps
 * an explicit system-browser fallback for that case. */
const { contextBridge, ipcRenderer, webFrame } = require('electron');
const TokenUsage = require('./token-usage');
contextBridge.exposeInMainWorld('__muselehaBridge', {
  send: (type, data) => ipcRenderer.send('page-event', { type, data }),
});

// Runs in the page's main world before page scripts. The UA string
// is already plain Chrome (set by the main process); make every
// other public signal agree with it: webdriver === false (what real
// Chrome reports — undefined would itself be a fingerprint), no
// Node/Electron globals, userAgentData brands = Chromium/Google
// Chrome, languages/platform/vendor consistent with the UA.
// Best-effort: any failure leaves the page untouched rather than
// breaking sign-in.
try {
  webFrame.executeJavaScript(`(function () {
    function def(obj, key, value) {
      try {
        Object.defineProperty(obj, key,
          { get: function () { return value; }, configurable: true });
      } catch (e) {}
    }
    try {
      var ua = navigator.userAgent || '';
      var m = /Chrome\\/(\\d+)(?:\\.(\\d+\\.\\d+\\.\\d+))?/.exec(ua);
      var major = m ? m[1] : '131';
      var full = m && m[2] ? major + '.' + m[2] : major + '.0.0.0';
      var isMac = /Macintosh/.test(ua);
      var isLinux = /Linux/.test(ua) && !/Android/.test(ua);
      var platform = isMac ? 'macOS' : isLinux ? 'Linux' : 'Windows';
      var navPlatform = isMac ? 'MacIntel' : isLinux ? 'Linux x86_64' : 'Win32';

      def(navigator, 'webdriver', false);
      def(navigator, 'vendor', 'Google Inc.');
      def(navigator, 'platform', navPlatform);
      def(navigator, 'productSub', '20030107');
      def(navigator, 'language', 'vi-VN');
      def(navigator, 'languages', ['vi-VN', 'vi', 'en-US', 'en']);
      if (!navigator.hardwareConcurrency) {
        def(navigator, 'hardwareConcurrency', 8);
      }
      if (!navigator.deviceMemory) def(navigator, 'deviceMemory', 8);
      if (!navigator.maxTouchPoints) def(navigator, 'maxTouchPoints', 0);

      // No Node/Electron globals in a normal Chrome page.
      ['process', 'require', 'module', 'Buffer', 'global',
       '__dirname', '__filename', 'Electron'].forEach(function (k) {
        try { delete window[k]; } catch (e) {}
        if (k in window) def(window, k, undefined);
      });
      try {
        if (window.chrome && window.chrome.runtime &&
            window.chrome.runtime.id) {
          // An extension-style runtime id is an embedded-shell tell;
          // plain web pages do not have one.
          delete window.chrome.runtime.id;
        }
      } catch (e) {}

      var brands = [
        { brand: 'Chromium', version: major },
        { brand: 'Google Chrome', version: major },
        { brand: 'Not-A.Brand', version: '99' },
      ];
      var fullBrands = [
        { brand: 'Chromium', version: full },
        { brand: 'Google Chrome', version: full },
        { brand: 'Not-A.Brand', version: '99.0.0.0' },
      ];
      var data = {
        brands: brands,
        mobile: false,
        platform: platform,
        getHighEntropyValues: function (hints) {
          var out = { brands: brands, mobile: false, platform: platform };
          (hints || []).forEach(function (h) {
            if (h === 'fullVersionList') out.fullVersionList = fullBrands;
            else if (h === 'uaFullVersion') out.uaFullVersion = full;
            else if (h === 'architecture') out.architecture = 'x86';
            else if (h === 'bitness') out.bitness = '64';
            else if (h === 'model') out.model = '';
            else if (h === 'platformVersion') {
              out.platformVersion = platform === 'Windows' ? '15.0.0'
                : platform === 'macOS' ? '15.0.0' : '';
            } else if (h === 'wow64') out.wow64 = false;
            else if (h === 'formFactors') out.formFactors = ['Desktop'];
          });
          return Promise.resolve(out);
        },
        toJSON: function () {
          return { brands: brands, mobile: false, platform: platform };
        },
      };
      def(navigator, 'userAgentData', data);

      // Passkey/WebAuthn permission queries must not report the
      // embedded-shell default 'denied' on a sign-in page; the main
      // process grants these on trusted auth hosts.
      try {
        var perms = navigator.permissions;
        if (perms && perms.query && !perms.__muselehaPatched) {
          var origQuery = perms.query.bind(perms);
          perms.query = function (desc) {
            var name = desc && desc.name;
            if (name === 'publickey-credentials-get' ||
                name === 'publickey-credentials-create') {
              return Promise.resolve({
                name: name, state: 'granted', onchange: null,
                addEventListener: function () {},
                removeEventListener: function () {},
                dispatchEvent: function () { return true; },
              });
            }
            return origQuery(desc);
          };
          perms.__muselehaPatched = true;
        }
      } catch (e) {}
    } catch (e) {}
  })()`);
} catch (_) {}

// Remaining-token observer (1.8.16): muse.ai shows usage only in
// Settings -> General -> Usage, so the shell badge needs the same
// counter the page itself loads. This only observes usage-like JSON
// responses on muse.ai and keeps the percent number on window for
// the shell's scanner; it makes no requests of its own.
// 1.9.4: token observer REMOVED. Wrapping fetch/XHR and cloning
// /api/ responses (incl. streaming chat) interfered with the page
// and looked like constant reloading. Token % (weekly +
// additional badges) is read by the shell via the LIGHT
// FETCH_SCRIPT on account open/switch/load-finish only --
// no observer, no deep chunk scan, no retry, no polling,
// no navigation or reload.
