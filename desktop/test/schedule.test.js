'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
const test = require('node:test');
const assert = require('node:assert');
const { nextRun, lastOccurrence, occurrenceId, parseTime } = require('../app/schedule');

const base = { id: 'j1', slot: 1, prompt: 'x', enabled: true };
test('parseTime', () => {
  assert.deepStrictEqual(parseTime('08:30'), { h: 8, mi: 30 });
  assert.strictEqual(parseTime('25:00'), null);
  assert.strictEqual(parseTime('abc'), null);
});
test('daily next/last', () => {
  const job = { ...base, time: '08:00', repeat: 'daily' };
  const from = new Date('2026-12-21T07:00:00');
  assert.strictEqual(nextRun(job, from).getTime(), new Date('2026-12-21T08:00:00').getTime());
  assert.strictEqual(nextRun(job, new Date('2026-12-21T09:00:00')).getTime(),
    new Date('2026-12-22T08:00:00').getTime());
  assert.strictEqual(lastOccurrence(job, new Date('2026-12-21T09:00:00')).getTime(),
    new Date('2026-12-21T08:00:00').getTime());
});
test('weekdays next skips weekend', () => {
  // 2026-12-25 is a Friday; Mon-Fri job at 08:00 seen Fri 09:00 -> Mon 2026-12-28
  const job = { ...base, time: '08:00', repeat: 'weekdays', days: [1, 2, 3, 4, 5] };
  const next = nextRun(job, new Date('2026-12-25T09:00:00'));
  assert.strictEqual(next.getDay(), 1);
  assert.strictEqual(next.getDate(), 28);
});
test('once + disabled + occurrence id stable', () => {
  const job = { ...base, time: '10:15', repeat: 'once', date: '2026-12-22' };
  assert.strictEqual(nextRun(job, new Date('2026-12-21T00:00:00')).getTime(),
    new Date('2026-12-22T10:15:00').getTime());
  assert.strictEqual(nextRun(job, new Date('2026-12-23T00:00:00')), null);
  assert.strictEqual(nextRun({ ...job, enabled: false }, new Date()), null);
  const d = new Date('2026-12-22T10:15:00');
  assert.strictEqual(occurrenceId(job, d), occurrenceId(job, new Date(d.getTime())));
});
