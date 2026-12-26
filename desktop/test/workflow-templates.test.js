'use strict';
/** Built-in workflow template tests. Copyright 2026 Le Ha.
 *  SPDX-License-Identifier: Apache-2.0 */
const test = require('node:test');
const assert = require('node:assert');
const wt = require('../app/workflow-templates');
const w = require('../app/workflows');

const acc = (patch) => ({ slot: 1, name: 'A', created: true, off: false,
  tokenPercent: 50, tokenAdditionalPercent: -1,
  tokenAdditionalUnlimited: false, ...(patch || {}) });

test('six built-in templates with trigger/steps/token/stop', () => {
  assert.strictEqual(wt.TEMPLATES.length, 6);
  assert.deepStrictEqual(wt.TEMPLATES.map((t) => t.name), [
    'Brief một lượt tới final', 'Gom bổ sung theo phiên bản',
    'Ảnh lỗi thành brief sửa', 'Điều phối theo token',
    'Kiểm chéo/bàn giao chuẩn bằng chứng', 'Theo dõi điểm chặn duyệt']);
  for (const t of wt.TEMPLATES) {
    assert.ok(t.trigger && t.steps.length >= 4 && t.tokenSaving && t.stop);
    assert.ok(t.checklist.length >= 2);
  }
  assert.deepStrictEqual(wt.STATUSES.map((s) => s.label),
    ['Chờ duyệt', 'Đang làm', 'Chờ kiểm chéo', 'Chờ chị chốt',
     'Hoàn tất', 'Tạm dừng']);
});

test('router excludes Off and 0%-both, additional/infinite first', () => {
  const r = wt.propose([
    acc({ slot: 1, name: 'Off', off: true, tokenAdditionalUnlimited: true }),
    acc({ slot: 2, name: 'Dead', tokenPercent: 0, tokenAdditionalPercent: 0 }),
    acc({ slot: 3, name: 'Weekly', tokenPercent: 97 }),
    acc({ slot: 4, name: 'Infinite', tokenPercent: 0,
      tokenAdditionalUnlimited: true }),
    acc({ slot: 5, name: 'Additional', tokenPercent: 0,
      tokenAdditionalPercent: 80 }),
  ]);
  assert.strictEqual(r.autoAssign, false);
  assert.strictEqual(r.needsHaTap, true);
  assert.deepStrictEqual(r.proposals.map((p) => p.slot), [4, 5, 3]);
  assert.deepStrictEqual(r.excluded.map((e) => e.slot), [1, 2]);
  assert.ok(r.excluded[0].reason.includes('Ngủ đông'));
  assert.ok(r.proposals[0].reason.includes('vô hạn'));
});

test('unknown token is not dead; no eligible -> no proposal', () => {
  const r = wt.propose([acc({ slot: 1, tokenPercent: -1 })]);
  assert.strictEqual(r.proposals.length, 3);
  const none = wt.propose([acc({ off: true })]);
  assert.strictEqual(none.proposals.length, 0);
  assert.strictEqual(none.autoAssign, false);
});

test('instantiate never auto-assigns: roles empty until Ha confirms', () => {
  const input = wt.instantiate('dieu-phoi-token', null);
  assert.deepStrictEqual(input.roles, { lam: 0, kiem: 0, chot: 0 });
  assert.strictEqual(input.status, 'cho-duyet');
  assert.strictEqual(w.normalizeWorkflow(input).ok, false);
  const confirmed = wt.instantiate('dieu-phoi-token',
    { lam: 4, kiem: 5, chot: 3 });
  const made = w.normalizeWorkflow(confirmed, 1000, 'wf9');
  assert.strictEqual(made.ok, true);
  assert.strictEqual(made.workflow.templateId, 'dieu-phoi-token');
  assert.strictEqual(made.workflow.status, 'cho-duyet');
  assert.ok(made.workflow.task.includes('Tiết kiệm token'));
});
