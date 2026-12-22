'use strict';
/**
 * Workflow logic tests. Copyright 2026 Le Ha.
 * SPDX-License-Identifier: Apache-2.0
 */
const test = require('node:test');
const assert = require('node:assert');
const w = require('../app/workflows');

function sample(patch) {
  return w.normalizeWorkflow({
    name: 'Báo cáo tuần', task: 'Viết báo cáo', checklist: '- Đủ số liệu\n- Đúng hạn',
    roles: { lam: 1, kiem: 2, chot: 3 }, ...(patch || {}),
  }, 1000, 'wf1').workflow;
}

test('defaults: 2 rounds, owner gate on, checklist parsed', () => {
  const wf = sample();
  assert.strictEqual(wf.rounds, 2);
  assert.strictEqual(wf.haGate, true);
  assert.deepStrictEqual(wf.checklist, ['Đủ số liệu', 'Đúng hạn']);
  assert.strictEqual(w.normalizeWorkflow({ task: '', roles: {} }).ok, false);
  assert.strictEqual(w.normalizeWorkflow({ task: 'x', roles: { lam: 1 } }).ok, false);
});

test('run builds ordered jobs, final step gated off by default', () => {
  let n = 0;
  const jobs = w.buildOrderJobs(sample(), new Date(2026, 11, 22, 9, 0), () => 'r' + (++n));
  assert.deepStrictEqual(jobs.map((j) => j.workflowStep),
    ['lam', 'kiem', 'lam', 'kiem', 'chot']);
  assert.deepStrictEqual(jobs.map((j) => j.slot), [1, 2, 1, 2, 3]);
  assert.ok(jobs.slice(0, 4).every((j) => j.enabled && j.repeat === 'once'));
  assert.strictEqual(jobs[4].enabled, false);
  assert.strictEqual(jobs[4].gate, 'ha');
  assert.ok(jobs[1].prompt.includes('KẾT LUẬN: ĐẠT'));
  assert.ok(jobs[0].time < jobs[1].time && jobs[1].time < jobs[2].time);
});

test('gate off enables final step; rounds clamped', () => {
  const jobs = w.buildOrderJobs(sample({ haGate: false, rounds: 99 }),
    new Date(2026, 11, 22, 9, 0), () => 'x');
  assert.strictEqual(jobs.length, 11);
  assert.strictEqual(jobs[jobs.length - 1].enabled, true);
});
