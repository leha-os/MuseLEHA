'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/** Preload for Muse account pages: minimal bridge for injected automation. */
const { contextBridge, ipcRenderer } = require('electron');
const slotArg = process.argv.find((a) => a.startsWith('--museleha-slot='));
const slot = slotArg ? parseInt(slotArg.split('=')[1], 10) : 0;
contextBridge.exposeInMainWorld('__muselehaBridge', {
  slot,
  send: (type, data) => ipcRenderer.send('page-event', { slot, type, data }),
});
