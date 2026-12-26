'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/**
 * Media download engine (1.9.15): parallel queue with
 * pause/resume (HTTP Range on a .part file)/cancel/retry,
 * speed + ETA. Fetch is injectable for tests; production uses
 * the main-process global fetch with the account session's
 * cookies supplied by main. No DRM/paywall/login bypass: a
 * 401/403/429 or an HTML login page fails the item honestly.
 * YouTube URLs are rejected by media.downloadGate upstream
 * and re-checked here (noted only, no YouTube downloader).
 */
const fs = require('fs');
const path = require('path');
const media = require('./media');

function partPath(dest) { return dest + '.part'; }

/**
 * Download one URL to dest, resuming from dest.part when the
 * server honours Range. opts: {headers, fetchImpl, signal,
 * onProgress(done,total), segments:[urls] for HLS/DASH concat}
 */
async function downloadFile(opts) {
  const gate = media.downloadGate(opts.url);
  if (gate) throw new Error(gate);
  const fetchImpl = opts.fetchImpl || fetch;
  fs.mkdirSync(path.dirname(opts.dest), { recursive: true });
  if (opts.segments && opts.segments.length) {
    return downloadSegments(opts, fetchImpl);
  }
  const part = partPath(opts.dest);
  let done = 0;
  try { done = fs.statSync(part).size; } catch (_) {}
  const headers = { ...(opts.headers || {}) };
  if (done > 0) headers.Range = 'bytes=' + done + '-';
  let res = await fetchImpl(opts.url, {
    headers, signal: opts.signal, redirect: 'follow' });
  if (res.status === 416 && done > 0) {
    // Range beyond EOF: the .part is already the whole file.
    fs.renameSync(part, opts.dest);
    return { bytes: done, resumed: true };
  }
  if (res.status === 429) {
    throw new Error(media.stopReason(429));
  }
  if (res.status === 401 || res.status === 403) {
    throw new Error(media.stopReason(res.status));
  }
  if (!res.ok && res.status !== 206) {
    throw new Error('Máy chủ trả HTTP ' + res.status + '.');
  }
  const ctype = (res.headers.get('content-type') || '').toLowerCase();
  if (ctype.includes('text/html')
      && media.classify(opts.url) !== 'other') {
    throw new Error('Máy chủ trả trang HTML (có thể cần đăng '
      + 'nhập) — chỉ tải nội dung công khai, không lưu file lỗi.');
  }
  let total = 0;
  const range = res.headers.get('content-range') || '';
  const m = /\/(\d+)\s*$/.exec(range);
  if (res.status === 206 && m) total = Number(m[1]);
  else if (res.status === 200) {
    done = 0; // server ignored Range: restart cleanly
    total = Number(res.headers.get('content-length')) || 0;
  }
  const out = fs.createWriteStream(part,
    { flags: done > 0 && res.status === 206 ? 'a' : 'w' });
  try {
    for await (const chunk of res.body) {
      if (opts.signal && opts.signal.aborted) {
        throw Object.assign(new Error('paused'), { paused: true });
      }
      done += chunk.length;
      if (!out.write(chunk)) {
        await new Promise((r) => out.once('drain', r));
      }
      if (opts.onProgress) opts.onProgress(done, total);
    }
  } catch (e) {
    out.destroy();
    if (e && (e.paused || e.name === 'AbortError')) {
      throw Object.assign(new Error('paused'), { paused: true });
    }
    throw e;
  }
  await new Promise((r) => out.end(r));
  if (total > 0 && done < total) {
    throw new Error('Tải chưa đủ (' + done + '/' + total
      + ' byte) — bấm thử lại để tải tiếp phần còn thiếu.');
  }
  fs.renameSync(part, opts.dest);
  return { bytes: done, resumed: done > 0 };
}

/** HLS/DASH: append segments in order; .part length is the
 * resume cursor only at segment granularity via opts.doneSegments
 * persisted by the queue item. */
async function downloadSegments(opts, fetchImpl) {
  const part = partPath(opts.dest);
  let doneSegs = Math.max(0, opts.doneSegments || 0);
  let done = 0;
  try { done = fs.statSync(part).size; } catch (_) {}
  if (doneSegs === 0) done = 0;
  const out = fs.createWriteStream(part,
    { flags: doneSegs > 0 ? 'a' : 'w' });
  try {
    for (let i = doneSegs; i < opts.segments.length; i++) {
      if (opts.signal && opts.signal.aborted) {
        throw Object.assign(new Error('paused'),
          { paused: true, doneSegments: i });
      }
      const gate = media.downloadGate(opts.segments[i]);
      if (gate) throw new Error(gate);
      const res = await fetchImpl(opts.segments[i], {
        headers: opts.headers || {}, signal: opts.signal,
        redirect: 'follow' });
      if (res.status === 429 || res.status === 401
          || res.status === 403) {
        throw new Error(media.stopReason(res.status));
      }
      if (!res.ok) {
        throw new Error('Đoạn ' + (i + 1) + ' HTTP ' + res.status);
      }
      for await (const chunk of res.body) {
        done += chunk.length;
        if (!out.write(chunk)) {
          await new Promise((r) => out.once('drain', r));
        }
      }
      if (opts.onSegment) opts.onSegment(i + 1, done);
      if (opts.onProgress) opts.onProgress(done, 0);
    }
  } catch (e) {
    out.destroy();
    if (e && (e.paused || e.name === 'AbortError')) {
      throw Object.assign(new Error('paused'),
        { paused: true, doneSegments: e.doneSegments || doneSegs });
    }
    throw e;
  }
  await new Promise((r) => out.end(r));
  fs.renameSync(part, opts.dest);
  return { bytes: done, segments: opts.segments.length };
}

/**
 * Queue: unlimited items, `parallel` running at once.
 * downloadOne(item, signal, report) does the real work.
 */
function createQueue(opts) {
  const parallel = Math.max(1, Math.min(8, opts.parallel || 3));
  const items = [];
  let seq = 0;
  const emit = () => { if (opts.onUpdate) opts.onUpdate(snapshot()); };
  function snapshot() {
    return items.map((it) => {
      const now = Date.now();
      return { id: it.id, url: it.url, title: it.title,
        kind: it.kind, label: it.label, state: it.state,
        dest: it.dest, error: it.error || '',
        doneBytes: it.doneBytes || 0,
        totalBytes: it.totalBytes || 0,
        speed: media.humanSpeed(media.speedBps(it, now)),
        eta: media.humanEta(media.etaSeconds(it, now)),
        channelId: it.channelId || '',
        watermarked: !!it.watermarked };
    });
  }
  function pump() {
    for (const it of media.nextRunnable(items, parallel)) {
      run(it);
    }
    emit();
  }
  async function run(it) {
    it.state = 'running';
    it.startedAtMs = Date.now() - (it.elapsedMs || 0);
    it.error = '';
    it.controller = new AbortController();
    emit();
    try {
      const r = await opts.downloadOne(it, it.controller.signal,
        (done, total) => {
          it.doneBytes = done;
          if (total) it.totalBytes = total;
          emit();
        });
      if (it.state === 'cancelled') return;
      it.state = 'done';
      it.doneBytes = (r && r.bytes) || it.doneBytes;
      if (opts.onDone) opts.onDone(it);
    } catch (e) {
      if (it.state === 'cancelled') { emit(); return; }
      if (e && e.paused) {
        it.state = 'paused';
        if (e.doneSegments != null) it.doneSegments = e.doneSegments;
      } else {
        it.state = 'failed';
        it.error = String((e && e.message) || e);
        if (opts.onFailed) opts.onFailed(it);
      }
    } finally {
      it.elapsedMs = Date.now() - it.startedAtMs;
      it.controller = null;
      pump();
    }
  }
  return {
    items,
    snapshot,
    add(input) {
      const gate = media.downloadGate(input.url);
      if (gate) return { ok: false, error: gate };
      const it = { id: 'md' + (++seq) + Date.now().toString(36),
        state: 'queued', doneBytes: 0, totalBytes: 0,
        doneSegments: 0, elapsedMs: 0, ...input };
      items.push(it);
      pump();
      return { ok: true, id: it.id };
    },
    act(id, action) {
      const it = items.find((x) => x.id === id);
      if (!it) return { ok: false, error: 'Không tìm thấy mục tải.' };
      const next = media.queueTransition(it.state, action);
      if (!next) {
        return { ok: false,
          error: 'Không ' + action + ' được khi đang ' + it.state };
      }
      if (action === 'pause' && it.controller) {
        it.controller.abort(); // run() marks paused, .part kept
        return { ok: true };
      }
      if (action === 'cancel') {
        it.state = 'cancelled';
        if (it.controller) it.controller.abort();
        try { fs.unlinkSync(partPath(it.dest)); } catch (_) {}
        pump();
        return { ok: true };
      }
      it.state = next;
      if (action === 'retry') { it.error = ''; }
      pump();
      return { ok: true };
    },
    clearFinished() {
      for (let i = items.length - 1; i >= 0; i--) {
        if (['done', 'cancelled'].includes(items[i].state)) {
          items.splice(i, 1);
        }
      }
      emit();
      return { ok: true };
    },
  };
}

module.exports = { downloadFile, createQueue, partPath };
