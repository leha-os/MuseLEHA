'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/**
 * Navigation diagnostics (1.9.4): every main-frame navigation,
 * manual reload, injection, crash and blocked navigation is
 * appended to userData/nav-diagnostics.log with its trigger, so a
 * "still reloading" report can be traced to an exact cause instead
 * of guessing. URLs are reduced to host+path (no query/fragment,
 * no tokens). Pure formatting here; main.js owns the file.
 */
function sanitizeUrl(url) {
  try {
    const u = new URL(String(url || ''));
    return u.hostname + u.pathname.slice(0, 160);
  } catch (_) { return String(url || '').slice(0, 80); }
}
function formatNavLine(timeIso, event, fields) {
  const parts = [timeIso, event];
  for (const [k, v] of Object.entries(fields || {})) {
    if (v === undefined || v === null || v === '') continue;
    parts.push(k + '=' + String(v).replace(/\s+/g, '_').slice(0, 200));
  }
  return parts.join(' ') + '\n';
}
module.exports = { sanitizeUrl, formatNavLine };
