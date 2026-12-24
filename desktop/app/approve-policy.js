'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/**
 * Auto-approve policy (pure logic, unit-tested).
 *
 * Rules (user-directed):
 *  - Auto-approve and silent ("duyệt ngầm") are explicit opt-in
 *    settings, both DEFAULT OFF for new accounts. A stored value
 *    only counts when it was actually enabled.
 *  - When silent is enabled, the approval dialog is hidden the
 *    moment it is detected (before paint where possible) and the
 *    approve button is clicked immediately — no waiting period
 *    with the dialog covering the screen.
 *  - Payment-related prompts are NEVER hidden. In
 *    'except-payment' mode they are not clicked either: they stay
 *    fully visible for the user. Even in the explicit 'all' mode
 *    a payment prompt stays visible while it is clicked.
 *
 * approveDecision is deliberately self-contained so page-script.js
 * can embed its source verbatim into the injected page script: one
 * implementation for the in-page scanner and for unit tests.
 */
const AUTO_APPROVE_MODES = ['off', 'except-payment', 'all'];

/** Stored mode -> valid mode; anything unset/unknown is OFF. */
function normalizeAutoApproveMode(value) {
  return AUTO_APPROVE_MODES.includes(value) ? value : 'off';
}

/** Silent counts only when explicitly enabled (=== true). */
function normalizeAutoApproveSilent(value) {
  return value === true;
}

/**
 * Decide one candidate button.
 * input: { label, context, mode, silent, hasDialog }
 * returns { action: 'click'|'skip-payment'|'ignore', hide, payment }
 *   hide=true only for a silent, non-payment dialog approval.
 */
function approveDecision(input) {
  var STRONG = ['approve', 'allow', 'accept', 'đồng ý', 'duyệt',
    'chấp nhận', 'cho phép', 'đồng ý cho phép', 'allow once',
    'approve once', 'allow access', 'grant access', 'authorize',
    'authorise', 'cấp quyền', 'đồng ý cấp quyền'];
  var WEAK = ['confirm', 'tiếp tục', 'ok', 'xác nhận', 'continue',
    'yes', 'có'];
  var PAYMENT = ['thanh toán', 'mua hàng', 'mua ngay', 'checkout',
    'purchase', 'payment', 'pay now', 'đặt hàng', 'order total',
    'tổng tiền', '₫', 'vnd', 'usd', '$', 'thẻ tín dụng',
    'credit card', 'billing'];
  var NEGATIVE = ['deny', 'reject', 'cancel', 'decline', 'not now',
    'later', 'từ chối', 'huỷ', 'hủy', 'để sau', 'không cho phép',
    "don't allow", 'do not allow'];
  function norm(s) {
    return String(s || '').trim().toLowerCase()
      .replace(/[^\p{L}\p{N}\s$₫']/gu, ' ').replace(/\s+/g, ' ').trim();
  }
  var label = norm(input && input.label);
  var ctx = norm(input && input.context);
  var mode = (input && input.mode) || 'off';
  var ignore = { action: 'ignore', hide: false, payment: false };
  if (mode !== 'except-payment' && mode !== 'all') return ignore;
  if (!label || label.length > 48) return ignore;
  for (var i = 0; i < NEGATIVE.length; i++) {
    if (label.indexOf(NEGATIVE[i]) >= 0) return ignore;
  }
  function matches(list) {
    for (var j = 0; j < list.length; j++) {
      if (label === list[j] || label.indexOf(list[j] + ' ') === 0) {
        return true;
      }
    }
    return false;
  }
  var strong = matches(STRONG);
  var weak = !strong && matches(WEAK);
  if (!strong && !weak) return ignore;
  var hasDialog = !!(input && input.hasDialog);
  // Weak labels (OK/Continue/…) only count inside a real dialog,
  // and a bare strong label outside a dialog needs approval-ish
  // context so ordinary chat content is never auto-clicked.
  if (weak && !hasDialog) return ignore;
  if (!hasDialog &&
      !/(cho phép|quyền|permission|approve|duyệt|allow|accept|authorize|cấp quyền)/.test(ctx)) {
    return ignore;
  }
  var payment = false;
  for (var k = 0; k < PAYMENT.length; k++) {
    if (ctx.indexOf(PAYMENT[k]) >= 0) { payment = true; break; }
  }
  if (payment && mode === 'except-payment') {
    return { action: 'skip-payment', hide: false, payment: true };
  }
  return {
    action: 'click',
    // Payment prompts stay visible even in 'all' mode; silent
    // hiding applies only to an enabled silent setting + dialog.
    hide: !payment && (input && input.silent) === true && hasDialog,
    payment: payment,
  };
}

module.exports = {
  AUTO_APPROVE_MODES, normalizeAutoApproveMode,
  normalizeAutoApproveSilent, approveDecision,
};
