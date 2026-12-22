'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/** Preload for Muse account <webview> pages: minimal bridge for the
 * injected automation. The account slot is resolved in the main
 * process from the sender webContents id. */
const { contextBridge, ipcRenderer } = require('electron');
contextBridge.exposeInMainWorld('__muselehaBridge', {
  send: (type, data) => ipcRenderer.send('page-event', { type, data }),
});
