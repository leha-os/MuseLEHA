'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/** Preload for account/app/connector <webview> pages and sign-in
 * popup windows: minimal bridge for the injected automation, plus
 * removal of the remaining Electron identity signals a page can
 * read (navigator.webdriver, navigator.userAgentData brands).
 * The account slot is resolved in the main process from the sender
 * webContents id; pages cannot supply it. */
const { contextBridge, ipcRenderer, webFrame } = require('electron');
contextBridge.exposeInMainWorld('__muselehaBridge', {
  send: (type, data) => ipcRenderer.send('page-event', { type, data }),
});

// Runs in the page's main world before page scripts. The UA string
// is already plain Chrome (set by the main process); make
// userAgentData agree with it instead of naming Electron, and keep
// webdriver undefined. Best-effort: any failure leaves the page
// untouched rather than breaking sign-in.
try {
  webFrame.executeJavaScript(`(function () {
    try {
      Object.defineProperty(navigator, 'webdriver',
        { get: function () { return undefined; }, configurable: true });
    } catch (e) {}
    try {
      var ua = navigator.userAgent || '';
      var m = /Chrome\\/(\\d+)(?:\\.(\\d+\\.\\d+\\.\\d+))?/.exec(ua);
      var major = m ? m[1] : '131';
      var full = m && m[2] ? major + '.' + m[2] : major + '.0.0.0';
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
      var orig = navigator.userAgentData;
      var platform = (orig && orig.platform) ||
        (/Macintosh/.test(ua) ? 'macOS' : /Linux/.test(ua) ? 'Linux' : 'Windows');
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
              out.platformVersion = platform === 'Windows' ? '15.0.0' : '';
            } else if (h === 'wow64') out.wow64 = false;
            else if (h === 'formFactors') out.formFactors = ['Desktop'];
          });
          return Promise.resolve(out);
        },
        toJSON: function () {
          return { brands: brands, mobile: false, platform: platform };
        },
      };
      Object.defineProperty(navigator, 'userAgentData',
        { get: function () { return data; }, configurable: true });
    } catch (e) {}
  })()`);
} catch (_) {}
