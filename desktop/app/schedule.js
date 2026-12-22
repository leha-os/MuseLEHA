'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/** Pure scheduling logic for MuseLEHA jobs (testable without Electron).
 * Job: {id, slot, prompt, time:"HH:MM", repeat:"once"|"daily"|"weekdays",
 *       days:[0..6] (0=Sun, for weekdays), date:"YYYY-MM-DD" (for once),
 *       target:"new"|"url"|"current", url, enabled}
 */
function parseTime(t) {
  const m = /^(\d{1,2}):(\d{2})$/.exec(t || '');
  if (!m) return null;
  const h = +m[1], mi = +m[2];
  if (h > 23 || mi > 59) return null;
  return { h, mi };
}
function occurrenceId(job, date) {
  return job.id + '@' + date.toISOString();
}
/** Next run strictly after `from` (Date), or null. */
function nextRun(job, from) {
  if (!job || !job.enabled) return null;
  const t = parseTime(job.time);
  if (!t) return null;
  if (job.repeat === 'once') {
    if (!job.date) return null;
    const d = new Date(job.date + 'T00:00:00');
    d.setHours(t.h, t.mi, 0, 0);
    return d > from ? d : null;
  }
  for (let add = 0; add < 8; add++) {
    const d = new Date(from);
    d.setDate(d.getDate() + add);
    d.setHours(t.h, t.mi, 0, 0);
    if (d <= from) continue;
    if (job.repeat === 'daily') return d;
    if (job.repeat === 'weekdays' && (job.days || []).includes(d.getDay())) return d;
  }
  return null;
}
/** Most recent scheduled occurrence at or before `now`, looking back up to 8 days. */
function lastOccurrence(job, now) {
  if (!job || !job.enabled) return null;
  const t = parseTime(job.time);
  if (!t) return null;
  if (job.repeat === 'once') {
    if (!job.date) return null;
    const d = new Date(job.date + 'T00:00:00');
    d.setHours(t.h, t.mi, 0, 0);
    return d <= now ? d : null;
  }
  for (let sub = 0; sub < 8; sub++) {
    const d = new Date(now);
    d.setDate(d.getDate() - sub);
    d.setHours(t.h, t.mi, 0, 0);
    if (d > now) continue;
    if (job.repeat === 'daily') return d;
    if (job.repeat === 'weekdays' && (job.days || []).includes(d.getDay())) return d;
  }
  return null;
}
module.exports = { parseTime, nextRun, lastOccurrence, occurrenceId };
