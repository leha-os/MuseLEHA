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
 * input: { label, context, mode, silent, hasDialog,
 *          buttonCount, hasFormControls }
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
  // 1.9.7 narrow payment: action or card fields only. Bare
  // price/subscription/billing/invoice/amount words do not block.
  var PAYMENT = ['thanh toán', 'mua hàng', 'mua ngay', 'checkout',
    'purchase', 'payment', 'pay now', 'buy now', 'đặt hàng',
    'complete payment', 'complete purchase', 'place order',
    'gia hạn gói', 'đăng ký gói', 'nâng cấp gói', 'trả phí',
    'thẻ tín dụng', 'credit card', 'card number', 'số thẻ'];
  var IRREVERSIBLE = ['irreversible', 'cannot be undone',
    "can't be undone", 'permanently delete', 'delete permanently',
    'delete forever', 'erase all', 'không thể hoàn tác',
    'không thể khôi phục', 'xóa vĩnh viễn', 'xoá vĩnh viễn',
    'xóa toàn bộ dữ liệu', 'xoá toàn bộ dữ liệu'];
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
  if (!label || label.length > 96) return ignore;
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
  // 1.9.13 bug fix: general dialogs (Muse Settings) are also
  // role=dialog with Allow/Confirm buttons and must never be
  // treated as approval prompts. Real tool/permission prompts
  // are small: few buttons, no form controls/settings nav.
  var buttonCount = (input && input.buttonCount) || 0;
  if (buttonCount > 5) return ignore;
  if (input && input.hasFormControls) return ignore;
  if (buttonCount > 3
      && /(cài đặt|settings|preferences|tùy chọn)/.test(ctx)) {
    return ignore;
  }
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
  if (!payment
      && /(pay|purchase|buy|thanh toán|mua|trả)[^.]{0,60}(\$\s?\d|\d[\d.,]*\s?(₫|vnd|usd))/.test(ctx)) {
    payment = true;
  }
  var irreversible = false;
  for (var q = 0; q < IRREVERSIBLE.length; q++) {
    if (ctx.indexOf(IRREVERSIBLE[q]) >= 0) { irreversible = true; break; }
  }
  // Payment/irreversible: NEVER auto-hidden, NEVER auto-approved,
  // in any mode (1.9.7; 'all' no longer clicks payment visibly).
  if (payment || irreversible) {
    return { action: 'skip-payment', hide: false, payment: true,
      irreversible: irreversible };
  }
  return {
    action: 'click',
    // Silent hiding only for enabled silent + dialog/card prompt.
    hide: (input && input.silent) === true && hasDialog,
    payment: payment,
    irreversible: false,
  };
}

module.exports = {
  AUTO_APPROVE_MODES, normalizeAutoApproveMode,
  normalizeAutoApproveSilent, approveDecision,
};
