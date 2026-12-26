'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/**
 * Account sleep (Ngủ đông) + token badge rules (1.9.11), pure
 * logic shared by main, renderer and tests.
 *
 * Sleep modes: 0 awake, 1 hibernate-visible-gray (stays on the
 * rail, fully grayscale, background off), 2 hibernate-hidden
 * (off the rail, background off). Both keep login/session.
 * Legacy off=true migrates to mode 2; off stays derived
 * (mode != 0) so every existing background gate keeps working.
 *
 * Badge rule (Ha 27/12): two badges only when BOTH meters are
 * known (additional % or unlimited, plus weekly), additional
 * first. No additional token -> single weekly badge, never a
 * "--" supplementary placeholder. Additional-only -> single
 * additional badge.
 */
(function (root, factory) {
  const api = factory();
  if (typeof module === 'object' && module.exports) module.exports = api;
  else root.AccountState = api;
})(typeof self !== 'undefined' ? self : this, function () {
  const SLEEP_AWAKE = 0;
  const SLEEP_GRAY = 1;
  const SLEEP_HIDDEN = 2;
  const SLEEP_LABELS = ['Đang thức', 'Ngủ đông hiện xám',
    'Ngủ đông ẩn'];

  function normalizeSleepMode(raw, legacyOff) {
    const n = Number(raw);
    if (n === SLEEP_GRAY || n === SLEEP_HIDDEN) return n;
    if (n === SLEEP_AWAKE && raw !== undefined && raw !== null
        && raw !== '') return SLEEP_AWAKE;
    return legacyOff === true ? SLEEP_HIDDEN : SLEEP_AWAKE;
  }
  function sleepModeOf(a) {
    if (!a) return SLEEP_AWAKE;
    return normalizeSleepMode(a.sleepMode, a.off);
  }
  function isSleeping(a) { return sleepModeOf(a) !== SLEEP_AWAKE; }
  function isGraySleep(a) { return sleepModeOf(a) === SLEEP_GRAY; }
  function isHiddenSleep(a) {
    return sleepModeOf(a) === SLEEP_HIDDEN;
  }
  /** Visible on strip/rail: awake + gray-sleeping; hidden only
   *  when it is the currently open account. */
  function visibleOnRail(a, isActive) {
    return !isHiddenSleep(a) || !!isActive;
  }
  function sleepLabel(a) { return SLEEP_LABELS[sleepModeOf(a)]; }

  function pct(v) {
    if (v == null || v === '') return -1;
    const n = Number(v);
    if (!Number.isFinite(n) || n < 0) return -1;
    return Math.min(100, Math.round(n));
  }
  function hasAdditional(a) {
    return !!a && (pct(a.tokenAdditionalPercent) >= 0
      || a.tokenAdditionalUnlimited === true);
  }
  /** Ordered badge descriptors: additional first when present. */
  function badges(a) {
    if (!a) return [];
    const weekly = pct(a.tokenWeeklyPercent != null
      ? a.tokenWeeklyPercent : a.tokenPercent);
    const additional = pct(a.tokenAdditionalPercent);
    const unlimited = a.tokenAdditionalUnlimited === true;
    const out = [];
    if (additional >= 0 || unlimited) {
      out.push({ kind: 'additional',
        label: additional >= 0 ? additional + '%' : '∞',
        percent: additional, unlimited });
    }
    if (weekly >= 0) {
      out.push({ kind: 'weekly', label: weekly + '%',
        percent: weekly, unlimited: false });
    }
    return out;
  }
  return { SLEEP_AWAKE, SLEEP_GRAY, SLEEP_HIDDEN, SLEEP_LABELS,
    normalizeSleepMode, sleepModeOf, isSleeping, isGraySleep,
    isHiddenSleep, visibleOnRail, sleepLabel, hasAdditional,
    badges };
});
