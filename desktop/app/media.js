'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/**
 * Pro media downloader logic (1.9.15), mirror of Android
 * MediaSniff.java: passive sniff classification, HLS/DASH
 * parsing, quality picking (highest = "nét căng"), audio-only,
 * public-page extraction, channel batch collect/select/dedupe/
 * throttle/stop policy, queue state (speed/ETA). Hard rules:
 * no DRM/paywall/login bypass, no watermark removal (labelled).
 * YouTube downloading is NOTED ONLY (1.9.15): no YouTube
 * download feature/UI -- youtube/youtu.be URLs are rejected
 * here, in the queue and in channel batch. General media and
 * TikTok/other public channel batch remain.
 */
(function (root, factory) {
  const api = factory();
  if (typeof module === 'object' && module.exports) module.exports = api;
  else root.MediaSniff = api;
})(typeof self !== 'undefined' ? self : this, function () {
  function classify(url, mime) {
    const u = String(url || '').toLowerCase();
    const m = String(mime || '').toLowerCase();
    const path = u.split('?')[0];
    if (path.endsWith('.m3u8') || m.includes('mpegurl')) return 'hls';
    if (path.endsWith('.mpd') || m.includes('dash+xml')) return 'dash';
    if (m.startsWith('video/') || /\.(mp4|webm|mov|mkv|m4v|ts)$/.test(path)) return 'video';
    if (m.startsWith('audio/') || /\.(mp3|m4a|aac|ogg|opus|wav|flac)$/.test(path)) return 'audio';
    if (m.startsWith('image/') || /\.(png|jpe?g|gif|webp|bmp|heic|avif)$/.test(path)) return 'image';
    return 'other';
  }
  const isMedia = (url, mime) => classify(url, mime) !== 'other';
  const YOUTUBE_NOTED_ONLY = 'Tải YouTube mới ghi nhận yêu cầu, '
    + 'chưa làm trong bản này — không có nút tải YouTube.';
  function hostOf(url) {
    try { return new URL(String(url || '')).hostname.toLowerCase(); }
    catch (_) { return ''; }
  }
  function isYouTubeUrl(url) {
    const h = hostOf(url);
    return h === 'youtu.be' || h === 'youtube.com'
      || h.endsWith('.youtube.com')
      || h === 'youtube-nocookie.com'
      || h.endsWith('.youtube-nocookie.com')
      || h.endsWith('.googlevideo.com');
  }
  /** Gate every download entry point. Returns '' or an error. */
  function downloadGate(url) {
    const u = String(url || '').trim();
    if (!/^https?:\/\//i.test(u)) {
      return 'Chỉ tải địa chỉ http/https công khai.';
    }
    if (isYouTubeUrl(u)) return YOUTUBE_NOTED_ONLY;
    return '';
  }
  function qualityLabel(it) {
    if (it.height > 0) return it.height + 'p';
    if (it.width > 0) return it.width + 'px';
    if (it.bandwidth > 0) return Math.round(it.bandwidth / 1000) + ' kbps';
    return it.audioOnly ? 'Âm thanh' : 'Mặc định';
  }
  const score = (it) => Math.max(it.width || 0, 0)
    * Math.max(it.height || 0, 0) * 1000 + (it.bandwidth || 0) / 1000;
  const sortByQuality = (items) => [...(items || [])]
    .sort((a, b) => score(b) - score(a));
  function pickHighest(items) {
    const sorted = sortByQuality(items);
    return sorted.find((it) => !it.audioOnly) || sorted[0] || null;
  }
  function pickAudioOnly(items) {
    let best = null;
    for (const it of items || []) {
      if (!it.audioOnly && it.kind !== 'audio') continue;
      if (!best || (it.bandwidth || 0) > (best.bandwidth || 0)) best = it;
    }
    return best;
  }
  function dedupe(items, cap) {
    const seen = new Map();
    for (const it of items || []) {
      if (!it || !it.url) continue;
      if (!seen.has(it.url)) seen.set(it.url, it);
      if (seen.size >= cap) break;
    }
    return [...seen.values()];
  }
  function resolve(base, rel) {
    const r = String(rel || '').trim();
    if (/^https?:\/\//i.test(r)) return r;
    try { return new URL(r, base).toString(); } catch (_) { return r; }
  }
  function attr(line, name) {
    const m = new RegExp(name + '=(?:"([^"]*)"|([^,]+))').exec(line);
    return m ? (m[1] != null ? m[1] : m[2].trim()) : '';
  }
  function parseHls(text, baseUrl) {
    const p = { master: false, encrypted: false, variants: [],
      segments: [], initSegment: '', live: false };
    if (!text) return p;
    let pending = null;
    let endList = false;
    for (const raw of String(text).split('\n')) {
      const line = raw.trim();
      if (!line) continue;
      if (line.startsWith('#EXT-X-STREAM-INF')) {
        p.master = true;
        pending = { kind: 'hls', url: '', label: '', width: 0,
          height: 0, bandwidth: Number(attr(line, 'BANDWIDTH')) || 0,
          audioOnly: false, watermarked: false };
        const wh = attr(line, 'RESOLUTION').toLowerCase().split('x');
        if (wh.length === 2) {
          pending.width = Number(wh[0]) || 0;
          pending.height = Number(wh[1]) || 0;
        }
        const codecs = attr(line, 'CODECS').toLowerCase();
        pending.audioOnly = !!codecs && !/avc|hev|vp9|av01/.test(codecs);
        pending.label = qualityLabel(pending);
      } else if (line.startsWith('#EXT-X-MEDIA')) {
        if (/^audio$/i.test(attr(line, 'TYPE'))) {
          const url = resolve(baseUrl, attr(line, 'URI'));
          if (url) p.variants.push({ kind: 'hls', url, audioOnly: true,
            label: 'Âm thanh ' + attr(line, 'NAME'), width: 0,
            height: 0, bandwidth: 0, watermarked: false });
        }
      } else if (line.startsWith('#EXT-X-KEY')) {
        const method = attr(line, 'METHOD');
        if (method && method.toUpperCase() !== 'NONE') p.encrypted = true;
      } else if (line.startsWith('#EXT-X-MAP')) {
        p.initSegment = resolve(baseUrl, attr(line, 'URI'));
      } else if (line.startsWith('#EXT-X-ENDLIST')) {
        endList = true;
      } else if (!line.startsWith('#')) {
        const url = resolve(baseUrl, line);
        if (pending) { pending.url = url; p.variants.push(pending); pending = null; }
        else p.segments.push(url);
      }
    }
    p.live = !p.master && !endList && p.segments.length > 0;
    return p;
  }
  const xmlAttr = (tag, name) => {
    const m = new RegExp(name + '\\s*=\\s*"([^"]*)"').exec(tag);
    return m ? m[1] : '';
  };
  function parseDash(text, baseUrl) {
    const d = { drm: false, representations: [], segments: {} };
    if (!text) return d;
    const src = String(text);
    d.drm = src.includes('ContentProtection');
    let base = baseUrl;
    const bm = /<BaseURL>([^<]+)<\/BaseURL>/.exec(src);
    if (bm) base = resolve(baseUrl, bm[1].trim());
    const sets = [...src.matchAll(
      /<AdaptationSet([^>]*)>([\s\S]*?)<\/AdaptationSet>/g)];
    if (sets.length) {
      for (const s of sets) parseDashSet(d, s[1], s[2], base);
    } else parseDashSet(d, '', src, base);
    return d;
  }
  function parseDashSet(d, setAttrs, body, base) {
    const setMime = xmlAttr(setAttrs, 'mimeType');
    const setType = xmlAttr(setAttrs, 'contentType');
    let tplInit = ''; let tplMedia = ''; let tplStart = 1;
    const tm = /<SegmentTemplate([^>]*)\/?>/.exec(body);
    if (tm) {
      tplInit = xmlAttr(tm[1], 'initialization');
      tplMedia = xmlAttr(tm[1], 'media');
      tplStart = Math.max(1, Number(xmlAttr(tm[1], 'startNumber')) || 1);
    }
    let segCount = [...body.matchAll(/<S[\s/>]/g)].length;
    for (const m of body.matchAll(/<S\s[^>]*?r="(\d+)"/g)) {
      segCount += Number(m[1]);
    }
    const listSegs = [...body.matchAll(/<SegmentURL[^>]*media="([^"]+)"/g)]
      .map((m) => resolve(base, m[1]));
    const reps = [...body.matchAll(
      /<Representation([^>]*)>([\s\S]*?)<\/Representation>|<Representation([^>]*)\/>/g)];
    for (const rep of reps) {
      const attrs = rep[1] != null ? rep[1] : rep[3];
      const inner = rep[2] || '';
      const mime = xmlAttr(attrs, 'mimeType') || setMime;
      const it = { kind: 'dash', url: '', label: '',
        width: Number(xmlAttr(attrs, 'width')) || 0,
        height: Number(xmlAttr(attrs, 'height')) || 0,
        bandwidth: Number(xmlAttr(attrs, 'bandwidth')) || 0,
        audioOnly: mime.startsWith('audio')
          || /^audio$/i.test(setType),
        watermarked: false };
      it.label = qualityLabel(it);
      const id = xmlAttr(attrs, 'id');
      const segs = [];
      const rb = /<BaseURL>([^<]+)<\/BaseURL>/.exec(inner);
      if (rb) {
        it.url = resolve(base, rb[1].trim());
        segs.push(it.url);
      } else if (listSegs.length) {
        segs.push(...listSegs);
        it.url = listSegs[0];
      } else if (tplMedia) {
        const fill = (tpl, n) => tpl
          .replace('$RepresentationID$', id)
          .replace('$Bandwidth$', String(it.bandwidth))
          .replace(/\$Number%0(\d+)d\$/,
            String(n).padStart(Number(RegExp.$1), '0'))
          .replace('$Number$', String(n));
        if (tplInit) segs.push(resolve(base, fill(tplInit, tplStart)));
        const n = Math.max(segCount, 1);
        for (let i = 0; i < n; i++) {
          segs.push(resolve(base, fill(tplMedia, tplStart + i)));
        }
        it.url = segs[0] || '';
      }
      if (!it.url) it.url = base;
      d.representations.push(it);
      d.segments[it.url + '|' + id] = segs;
    }
  }
  function extractionScript() {
    return "(function(){try{var out=[],seen={};"
      + "function add(url,kind,label,wm){if(!url||seen[url])return;"
      + "if(!/^https?:/.test(url))return;seen[url]=1;"
      + "out.push({url:url,kind:kind,label:label||'',watermarked:!!wm});}"
      + "document.querySelectorAll('video').forEach(function(v){"
      + "add(v.currentSrc||v.src,'video',document.title);"
      + "v.querySelectorAll('source').forEach(function(s){"
      + "add(s.src,'video',document.title);});});"
      + "document.querySelectorAll('audio').forEach(function(a){"
      + "add(a.currentSrc||a.src,'audio',document.title);});"
      + "document.querySelectorAll('img').forEach(function(i){"
      + "var u=i.currentSrc||i.src;"
      + "if(u&&(i.naturalWidth>=200||/\\.(png|jpe?g|webp)/i.test(u)))"
      + "add(u,'image',i.alt||'');});"
      + "var og=document.querySelector('meta[property=\"og:video\"]');"
      + "if(og)add(og.content,'video',document.title);"
      + "var ogi=document.querySelector('meta[property=\"og:image\"]');"
      + "if(ogi)add(ogi.content,'image',document.title);"
      + "var html=document.documentElement.innerHTML;"
      + "var re=/\"(?:playAddr|downloadAddr|url)\"\\s*:\\s*\"(https:[^\"]+?)\"/g,m;"
      + "var n=0;while((m=re.exec(html))&&n<40){n++;"
      + "var u=m[1].replace(/\\\\u002F/g,'/').replace(/\\\\\\//g,'/');"
      + "if(/\\.(mp4|m3u8|mpd|mp3|m4a)(\\?|$)/i.test(u))"
      + "add(u,/m3u8/i.test(u)?'hls':/mpd/i.test(u)?'dash':"
      + "/mp3|m4a/i.test(u)?'audio':'video',document.title,"
      + "/watermark/i.test(u));}"
      + "return JSON.stringify(out.slice(0,80));"
      + "}catch(e){return '[]';}})()";
  }
  const watermarkLabel = (it) => (it && it.watermarked
    ? ' · có watermark (giữ nguyên như nguồn)' : '');
  function collectChannelItems(html, pageUrl) {
    const out = new Map();
    if (!html || isYouTubeUrl(pageUrl)) return [];
    const text = String(html).replace(/\\u002F/g, '/').replace(/\\\//g, '/');
    for (const m of text.matchAll(
        /(https:\/\/www\.tiktok\.com\/@[A-Za-z0-9._-]+\/video\/(\d+))/g)) {
      const id = 'tt:' + m[2];
      if (!out.has(id)) out.set(id, { id, url: m[1], title: '' });
    }
    if (!out.size && pageUrl) {
      for (const m of text.matchAll(/href="([^"]*(?:\/video\/|\/watch)[^"]*)"/g)) {
        const url = resolve(pageUrl, m[1]);
        if (!isYouTubeUrl(url) && !out.has(url)) {
          out.set(url, { id: url, url, title: '' });
        }
      }
    }
    return [...out.values()];
  }
  function select(items, from1, to1, count) {
    const all = items || [];
    const from = Math.max(1, from1 || 1);
    const to = !to1 || to1 <= 0 ? all.length
      : Math.min(to1, all.length);
    const out = [];
    for (let i = from; i <= to && i <= all.length; i++) {
      out.push(all[i - 1]);
      if (count > 0 && out.length >= count) break;
    }
    return out;
  }
  const skipDownloaded = (items, downloadedIds) => (items || [])
    .filter((ci) => !downloadedIds || !downloadedIds.has(ci.id));
  const throttleMs = (index) => 1500 + (index % 5) * 250;
  function stopReason(httpStatus, bodyHint) {
    if (httpStatus === 429) {
      return 'Máy chủ giới hạn tốc độ (429) — đã dừng hàng loạt '
        + 'để tránh bị chặn. Thử lại sau.';
    }
    if (httpStatus === 401 || httpStatus === 403) {
      return 'Trang yêu cầu đăng nhập/quyền (' + httpStatus
        + ') — chỉ tải nội dung công khai, đã dừng.';
    }
    const b = String(bodyHint || '').toLowerCase();
    if (b.includes('sign in to confirm') || b.includes('loginwall')
        || b.includes('log in to continue')
        || b.includes('đăng nhập để tiếp tục')) {
      return 'Gặp tường đăng nhập — chỉ tải nội dung công khai, đã dừng.';
    }
    return '';
  }
  function channelFolder(channelName, pageUrl) {
    let name = String(channelName || '').trim();
    if (!name && pageUrl) {
      const m = /@([A-Za-z0-9._-]+)/.exec(pageUrl);
      if (m) name = m[1];
      else { try { name = new URL(pageUrl).hostname; } catch (_) {} }
    }
    name = name.replace(/[\\/:*?"<>|]/g, ' ').replace(/\s+/g, ' ').trim();
    if (name.length > 60) name = name.slice(0, 60).trim();
    return name || 'Kenh';
  }
  function nextRunnable(queue, parallel) {
    const q = queue || [];
    const running = q.filter((x) => x.state === 'running').length;
    const out = [];
    for (const item of q) {
      if (running + out.length >= Math.max(1, parallel || 1)) break;
      if (item.state === 'queued') out.push(item);
    }
    return out;
  }
  function speedBps(item, nowMs) {
    const dt = nowMs - (item.startedAtMs || 0);
    if (dt <= 0 || !(item.doneBytes > 0)) return 0;
    return Math.floor(item.doneBytes * 1000 / dt);
  }
  function etaSeconds(item, nowMs) {
    const speed = speedBps(item, nowMs);
    if (speed <= 0 || !(item.totalBytes > 0)) return -1;
    return Math.floor(Math.max(0, item.totalBytes - item.doneBytes) / speed);
  }
  function humanSpeed(bps) {
    if (!(bps > 0)) return '';
    if (bps < 1024) return bps + ' B/s';
    if (bps < 1024 * 1024) return Math.round(bps / 1024) + ' KB/s';
    return (bps / 1048576).toFixed(1) + ' MB/s';
  }
  function humanEta(seconds) {
    if (seconds < 0) return '';
    if (seconds < 60) return seconds + ' giây';
    if (seconds < 3600) return Math.floor(seconds / 60) + ' phút';
    return Math.floor(seconds / 3600) + ' giờ '
      + Math.floor((seconds % 3600) / 60) + ' phút';
  }
  /** Server-side twin of extractionScript for a fetched public
   * page (channel batch item pages). Same hard rules. */
  function extractFromHtml(html, pageUrl) {
    if (!html || isYouTubeUrl(pageUrl)) return [];
    const text = String(html).replace(/\\u002F/g, '/')
      .replace(/\\\//g, '/').replace(/&amp;/g, '&');
    const out = [];
    const seen = new Set();
    const add = (url, kind) => {
      const u = resolve(pageUrl, String(url || '').trim());
      if (!/^https?:/i.test(u) || seen.has(u) || isYouTubeUrl(u)) return;
      seen.add(u);
      out.push({ url: u, kind: kind || classify(u),
        label: '', watermarked: /watermark/i.test(u) });
    };
    for (const m of text.matchAll(
        /"(?:playAddr|downloadAddr|url|src)"\s*:\s*"(https:[^"]+?)"/g)) {
      if (/\.(mp4|m3u8|mpd|mp3|m4a)(\?|$)/i.test(m[1])) add(m[1]);
      if (out.length >= 40) break;
    }
    for (const m of text.matchAll(
        /<(?:video|audio|source)[^>]+src="([^"]+)"/gi)) add(m[1]);
    const og = /<meta[^>]+property="og:video(?::url)?"[^>]+content="([^"]+)"/i
      .exec(text) || /<meta[^>]+content="([^"]+)"[^>]+property="og:video/i
      .exec(text);
    if (og) add(og[1], 'video');
    return dedupe(out, 80);
  }
  const QUEUE_STATES = ['queued', 'running', 'paused', 'done',
    'failed', 'cancelled'];
  /** Pure queue transition; returns new state or '' if invalid. */
  function queueTransition(state, action) {
    const table = {
      queued: { start: 'running', pause: 'paused',
        cancel: 'cancelled' },
      running: { pause: 'paused', done: 'done', fail: 'failed',
        cancel: 'cancelled' },
      paused: { resume: 'queued', cancel: 'cancelled' },
      failed: { retry: 'queued', cancel: 'cancelled' },
      cancelled: { retry: 'queued' },
      done: {},
    };
    return (table[state] && table[state][action]) || '';
  }
  return { classify, isMedia, isYouTubeUrl, downloadGate,
    YOUTUBE_NOTED_ONLY, extractFromHtml, queueTransition,
    QUEUE_STATES, qualityLabel, sortByQuality,
    pickHighest, pickAudioOnly, dedupe, parseHls, parseDash,
    extractionScript, watermarkLabel, collectChannelItems, select,
    skipDownloaded, throttleMs, stopReason, channelFolder,
    nextRunnable, speedBps, etaSeconds, humanSpeed, humanEta,
    resolve };
});
