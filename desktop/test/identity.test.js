'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
const { test } = require('node:test');
const assert = require('node:assert');
const identity = require('../app/identity');

test('cleanUA is plain desktop Chrome, no Electron/app tokens', () => {
  const ua = identity.cleanUA('140.0.7339.0', 'win32');
  assert.match(ua, /Chrome\/140\.0\.7339\.0 Safari\/537\.36$/);
  assert.doesNotMatch(ua, /electron|museleha/i);
});

test('client hints match the UA major/full version, no Electron brand', () => {
  const h = identity.clientHintHeaders('140.0.7339.0', 'win32');
  assert.match(h['sec-ch-ua'], /"Google Chrome";v="140"/);
  assert.match(h['sec-ch-ua-full-version-list'], /"Chromium";v="140\.0\.7339\.0"/);
  assert.strictEqual(h['sec-ch-ua-platform'], '"Windows"');
  assert.doesNotMatch(JSON.stringify(h), /electron|museleha/i);
});

test('normalizeRequestHeaders kills case-variant duplicates and Electron values', () => {
  const out = identity.normalizeRequestHeaders({
    'Sec-CH-UA': '"Electron";v="45", "Chromium";v="140"',
    'SEC-CH-UA-FULL-VERSION-LIST': '"Electron";v="45.7.0"',
    'User-Agent': 'Mozilla/5.0 Electron/45.7.0 MuseLEHA/1.8.7',
    'X-Custom': 'keep-me',
    'X-Leak': 'Electron/45',
  }, '140.0.7339.0', 'win32');
  const keys = Object.keys(out).map((k) => k.toLowerCase());
  assert.strictEqual(keys.filter((k) => k === 'sec-ch-ua').length, 1);
  assert.strictEqual(keys.filter((k) => k === 'user-agent').length, 1);
  assert.doesNotMatch(JSON.stringify(out), /electron|museleha/i);
  assert.strictEqual(out['X-Custom'], 'keep-me');
  assert.strictEqual(out['X-Leak'], undefined);
});

test('Google/Gmail/Gemini sign-in popups stay in-app', () => {
  assert.strictEqual(identity.popupDecision(
    'https://accounts.google.com/o/oauth2/auth?client_id=x',
    'https://gemini.google.com/app'), 'popup');
  assert.strictEqual(identity.popupDecision(
    'https://accounts.google.com/signin', 'https://mail.google.com/'), 'popup');
  assert.strictEqual(identity.popupDecision(
    'https://accounts.google.com/', 'https://muse.ai/'), 'popup');
});

test('same-site and generic auth-subdomain popups stay in-app', () => {
  assert.strictEqual(identity.popupDecision(
    'https://chatgpt.com/auth/login', 'https://chatgpt.com/'), 'popup');
  assert.strictEqual(identity.popupDecision(
    'https://login.example-service.com/oauth', 'https://example-service.com/'),
    'popup');
  assert.strictEqual(identity.popupDecision('about:blank', 'https://muse.ai/'),
    'popup');
});

test('unrelated links go to the system browser, junk is denied', () => {
  assert.strictEqual(identity.popupDecision(
    'https://example.com/article', 'https://muse.ai/'), 'external');
  assert.strictEqual(identity.popupDecision(
    'http://accounts.google.com/', 'https://mail.google.com/'), 'external');
  assert.strictEqual(identity.popupDecision('mailto:a@b.c', ''), 'external');
  assert.strictEqual(identity.popupDecision('javascript:alert(1)', ''), 'deny');
  assert.strictEqual(identity.popupDecision('file:///etc/passwd', ''), 'deny');
  assert.strictEqual(identity.popupDecision('not a url', ''), 'deny');
});

test('theme name/mode normalize to Mono/Warm/Midnight + light/dark/system', () => {
  assert.strictEqual(identity.normalizeThemeName('warm'), 'warm');
  assert.strictEqual(identity.normalizeThemeName('midnight'), 'midnight');
  assert.strictEqual(identity.normalizeThemeName('bogus'), 'mono');
  assert.strictEqual(identity.normalizeThemeMode('dark'), 'dark');
  assert.strictEqual(identity.normalizeThemeMode('bogus'), 'system');
});

test('Google/Gemini permissions incl. WebAuthn only on trusted hosts', () => {
  assert.strictEqual(identity.permissionAllowed(
    'publickey-credentials-get', 'https://accounts.google.com/'), true);
  assert.strictEqual(identity.permissionAllowed(
    'publickey-credentials-create', 'https://accounts.google.com/'), true);
  assert.strictEqual(identity.permissionAllowed(
    'media', 'https://gemini.google.com/app'), true);
  assert.strictEqual(identity.permissionAllowed(
    'media', 'https://mail.google.com/'), true);
  assert.strictEqual(identity.permissionAllowed(
    'media', 'https://evil.example/'), false);
  assert.strictEqual(identity.permissionAllowed(
    'publickey-credentials-get', 'http://accounts.google.com/'), false);
  assert.strictEqual(identity.permissionAllowed(
    'fullscreen', 'https://example.com/'), true);
});
