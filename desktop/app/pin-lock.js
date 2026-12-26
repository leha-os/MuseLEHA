'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/**
 * Profile PIN lock (1.9.15): PBKDF2-HMAC-SHA256, 120k iterations,
 * 16-byte salt, record "v1$<iter>$<saltB64>$<hashB64>" — identical
 * format to Android PinLock.java. PIN itself is never stored.
 * Desktop has no biometric prompt: PIN only (stated in UI).
 */
const crypto = require('crypto');

const ITERATIONS = 120000;
const FAILS_PER_LOCK = 5;

function validPin(pin) {
  const p = String(pin == null ? '' : pin).trim();
  return /^\d{4,12}$/.test(p);
}
function createRecord(pin) {
  if (!validPin(pin)) return '';
  const salt = crypto.randomBytes(16);
  const hash = crypto.pbkdf2Sync(String(pin).trim(), salt,
    ITERATIONS, 32, 'sha256');
  return 'v1$' + ITERATIONS + '$' + salt.toString('base64')
    + '$' + hash.toString('base64');
}
function hasRecord(record) {
  return typeof record === 'string' && record.startsWith('v1$');
}
function verify(record, pin) {
  if (!hasRecord(record) || pin == null) return false;
  try {
    const parts = record.split('$');
    if (parts.length !== 4) return false;
    const iterations = Number(parts[1]);
    if (!(iterations >= 10000 && iterations <= 2000000)) return false;
    const salt = Buffer.from(parts[2], 'base64');
    const expected = Buffer.from(parts[3], 'base64');
    const actual = crypto.pbkdf2Sync(String(pin).trim(), salt,
      iterations, expected.length, 'sha256');
    return actual.length === expected.length
      && crypto.timingSafeEqual(actual, expected);
  } catch (_) { return false; }
}
function lockoutSeconds(failures) {
  if (failures < FAILS_PER_LOCK) return 0;
  const block = Math.floor(failures / FAILS_PER_LOCK);
  return block === 1 ? 30 : block === 2 ? 60 : 300;
}
/** Pure unlock attempt against a profile record. Returns
 * {ok, failures, lockedUntilMs, error}; caller persists the
 * counters and only then marks the profile unlocked. */
function attempt(profile, pin, nowMs) {
  const now = nowMs || Date.now();
  const failures = Math.max(0,
    Math.floor(Number(profile && profile.pinFailures) || 0));
  const lockedUntilMs = Math.max(0,
    Number(profile && profile.pinLockedUntilMs) || 0);
  if (!hasRecord(profile && profile.pinRecord)) {
    return { ok: true, failures: 0, lockedUntilMs: 0, error: '' };
  }
  if (lockedUntilMs > now) {
    return { ok: false, failures, lockedUntilMs,
      error: 'Nhập sai nhiều lần — thử lại sau '
        + Math.ceil((lockedUntilMs - now) / 1000) + ' giây.' };
  }
  if (verify(profile.pinRecord, pin)) {
    return { ok: true, failures: 0, lockedUntilMs: 0, error: '' };
  }
  const next = failures + 1;
  const wait = lockoutSeconds(next);
  return { ok: false, failures: next,
    lockedUntilMs: wait ? now + wait * 1000 : 0,
    error: wait ? 'PIN sai. Khoá tạm ' + wait + ' giây.'
      : 'PIN sai.' };
}
function isLocked(profile, unlockedIds) {
  return hasRecord(profile && profile.pinRecord)
    && !(unlockedIds && unlockedIds.has(profile.id));
}
module.exports = { ITERATIONS, FAILS_PER_LOCK, validPin,
  createRecord, hasRecord, verify, lockoutSeconds, attempt,
  isLocked };
