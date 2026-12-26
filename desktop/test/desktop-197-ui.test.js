'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/* 1.9.7 Desktop presentation: static assertions over renderer,
   index, i18n and styles (no DOM, no core-logic files). */
const test = require('node:test');
const assert = require('node:assert');
const fs = require('fs');
const path = require('path');
const read = (f) => fs.readFileSync(path.join(__dirname, '..', f), 'utf8');
const renderer = read('app/renderer.js');
const index = read('app/index.html');
const i18n = read('app/i18n.js');
const css = read('app/styles.css');

test('1.9.7 UI: two token badges from the core interface contract', () => {
  for (const field of ['tokenWeeklyPercent', 'tokenAdditionalPercent',
    'tokenAdditionalUnlimited', 'tokenUpdatedAt']) {
    assert.ok(renderer.includes(field), field);
  }
  // Legacy tokenPercent remains the weekly fallback.
  assert.ok(renderer.includes('a.tokenWeeklyPercent != null'));
  assert.ok(renderer.includes(': a.tokenPercent'));
  // Weekly badge coloured by remaining level; additional fixed purple/blue.
  assert.ok(renderer.includes('token-pill weekly ${TokenUsage.level(weekly)}'));
  assert.ok(renderer.includes('token-pill additional'));
  assert.ok(css.includes('.token-pill.weekly.high'));
  assert.ok(css.includes('.token-pill.weekly.mid'));
  assert.ok(css.includes('.token-pill.weekly.low'));
  assert.ok(css.includes('--token-additional:#7c3aed'));
  assert.ok(css.includes('--token-additional-2:#2563eb'));
  // Both slots ALWAYS shown; unknown supplementary = "--" placeholder.
  assert.ok(renderer.includes('const weekLabel = weekly >= 0'));
  assert.ok(renderer.includes('const addLabel = additional >= 0'));
  assert.ok(renderer.includes("unlimited ? '∞' : '--'"));
  assert.ok(renderer.includes('if (!Number.isFinite(n) || n < 0) return -1;'));
  // Unknown weekly shows -- only when never read; unlimited shows infinity.
  assert.ok(renderer.includes("const addLabel = additional >= 0"));
  assert.ok(renderer.includes("'Token bổ sung --'"));
  assert.ok(renderer.indexOf('token-pill additional') < renderer.indexOf('token-pill weekly'), 'additional badge first');
  assert.ok(renderer.includes("weekly >= 0 ? weekly + '%' : '--'"));
  assert.ok(renderer.includes("'∞'"));
  // Tooltips.
  assert.ok(renderer.includes("'Hạn mức tuần còn ' + pct + '%'"));
  assert.ok(renderer.includes("'Token bổ sung còn ' + pct + '%'"));
  assert.ok(renderer.includes('không hết hạn'));
  // Badges beside the name in the rail, never overlaid on the logo.
  assert.ok(renderer.includes(
    '<span class="acc-label">${esc(a.name)}</span>${tokenBadgesHtml(a)}'));
  const avatar = renderer.slice(renderer.indexOf('function avatarHtml'),
    renderer.indexOf('/* External http/https'));
  assert.ok(!avatar.includes('token-badge'));
  assert.ok(!avatar.includes('token-ring'));
  // Fixed badge column: no layout jump when the second badge appears.
  assert.ok(css.includes('.acc-badges{'));
  assert.ok(css.includes('width:42px;flex:0 0 42px'));
});

test('1.9.7 UI: silent downloads, no in-app download toast', () => {
  assert.ok(!renderer.includes("toast('Đang tải:"));
  assert.ok(!renderer.includes("toast('Đã tải:"));
  assert.ok(!renderer.includes("toast('Tải file ' + ev.state"));
  assert.ok(renderer.includes('Silent downloads (1.9.10)'));
});

test('1.9.7 UI: About screen text and external buttons', () => {
  assert.ok(renderer.includes('<h2>MuseLEHA</h2>'));
  assert.ok(!renderer.includes('MuseLEHA by LEHA'));
  assert.ok(renderer.includes(
    'Không gian làm việc đa tài khoản Muse trên Android và Windows.'));
  for (const feature of [
    'Quản lý tối đa 15 tài khoản độc lập',
    'Chuyển tài khoản nhanh, giữ phiên làm việc riêng',
    'Đội Muse phối hợp giao việc và kiểm chéo',
    'Tự duyệt, tự tải file và lịch gửi việc theo từng tài khoản',
  ]) assert.ok(renderer.includes(feature), feature);
  for (const row of ['Phiên bản', '1.9.10', 'Ngày phát hành', '26/12/2026',
    'Phát triển bởi', 'Le Ha', 'Copyright', '© 2026 Le Ha',
    'Apache License 2.0', 'GitHub', 'Kiểm tra cập nhật']) {
    assert.ok(renderer.includes(row), row);
  }
  // Old verbatim line and a lone copyright line are gone.
  assert.ok(!renderer.includes('15 tài khoản Muse, 1 tài khoản = 1 Muse'));
  assert.ok(!/>\s*© Le Ha\s*</.test(renderer));
  // Large padded contain logo, one non-scrolling frame, compact Close.
  assert.ok(css.includes('.about-logo{width:72px;height:72px'));
  assert.ok(/\.about-logo \.logo-mark\{[^}]*object-fit:contain/.test(css));
  assert.ok(!/\.about-logo \.logo-mark\{[^}]*object-fit:cover/.test(css));
  assert.ok(/\.about-modal\{[^}]*overflow:hidden/.test(css));
  assert.ok(renderer.includes('btn primary btn-compact'));
  // GitHub/update go through external open, never navigate the app view.
  assert.ok(renderer.includes(
    "openExternalUrl('https://github.com/leha-os/MuseLEHA/releases/latest')"));
  assert.ok(renderer.includes('function openExternalUrl(url)'));
  assert.ok(renderer.includes('window.api.openExternal(url)'));
  assert.ok(renderer.includes("window.open(url, '_blank', 'noopener')"));
});

test('1.9.7 UI: integer type scale and design tokens', () => {
  assert.ok(!/font-size:\d+\.\d+px/.test(css), 'odd .5px font size in styles.css');
  assert.ok(!/font-size:\d+\.\d+px/.test(renderer), 'odd .5px font size inline');
  for (const token of ['--font:"Inter"', '--page-margin:12px',
    '--radius-card:16px', '--radius-control:12px', '--header-h:48px',
    '--row-min:44px', '--icon-box:30px', '--control-h:44px',
    '--touch-min:44px', '--row-size:13px', '--secondary-size:11px',
    '--label-size:12px', '--sp-1:4px']) {
    assert.ok(css.includes(token), token);
  }
});

test('1.9.7 UI: placeholder and slash fixes, labels above fields', () => {
  for (const src of [renderer, index, i18n]) {
    assert.ok(!src.includes('Thêm file / ảnh'));
    assert.ok(!src.includes('file / ảnh'));
    assert.ok(!src.includes('cả đội / giao việc'));
  }
  assert.ok(index.includes('Thêm file/ảnh'));
  assert.ok(renderer.includes('Thêm file/ảnh'));
  assert.ok(renderer.includes('File/ảnh đính kèm'));
  assert.ok(index.includes('placeholder="Nhắn chung cho cả đội/giao việc…"'));
  // Labels above fields; placeholders are hints only.
  assert.ok(renderer.includes('<label class="form-label" for="cn-name">Tên kết nối</label>'));
  assert.ok(renderer.includes('<label class="form-label" for="wf-name">Tên quy trình</label>'));
  assert.ok(!renderer.includes('placeholder="Tên kết nối"'));
  assert.ok(!renderer.includes('placeholder="Tên quy trình"'));
  // Schedule: date/time on one row, empty card, fixed-bottom actions.
  assert.ok(renderer.includes('class="row date-time-row"'));
  assert.ok(renderer.includes('class="schedule-empty"'));
  assert.ok(renderer.includes('modal-actions form-actions-fixed'));
  assert.ok(css.includes('.form-actions-fixed{position:sticky'));
});

test('1.9.7 UI: Team Muse compact presentation', () => {
  assert.ok(renderer.includes('Làm → Kiểm chéo → Chốt final'));
  assert.ok(renderer.includes('function teamStepperHtml'));
  assert.ok(renderer.includes('function teamMemberChipHtml'));
  assert.ok(renderer.includes('team-online-dot'));
  assert.ok(renderer.includes('Đang mở'));
  assert.ok(index.includes('id="team-thread-all"'));
  assert.ok(index.includes('>Tất cả</button>'));
  assert.ok(index.includes('>Trao đổi chung</button>'));
  assert.ok(index.includes('team-compose compose-card'));
  assert.ok(index.includes('class="btn primary" id="team-send-now"'));
  assert.ok(css.includes('#team-pipeline .workflow-empty{margin:0 12px}'));
});
