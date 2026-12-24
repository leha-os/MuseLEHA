'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/** Download filename resolution: never a domain, always keep/infer extension. */

const MIME_EXT = {
  'application/pdf': 'pdf',
  'application/msword': 'doc',
  'application/vnd.openxmlformats-officedocument.wordprocessingml.document': 'docx',
  'application/vnd.ms-excel': 'xls',
  'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet': 'xlsx',
  'application/vnd.ms-powerpoint': 'ppt',
  'application/vnd.openxmlformats-officedocument.presentationml.presentation': 'pptx',
  'text/plain': 'txt',
  'text/markdown': 'md',
  'text/csv': 'csv',
  'application/rtf': 'rtf',
  'text/rtf': 'rtf',
  'application/zip': 'zip',
  'application/x-zip-compressed': 'zip',
  'application/x-rar-compressed': 'rar',
  'application/vnd.rar': 'rar',
  'application/x-7z-compressed': '7z',
  'application/vnd.android.package-archive': 'apk',
  'application/x-msdownload': 'exe',
  'application/octet-stream': '',
  'application/json': 'json',
  'application/xml': 'xml',
  'text/xml': 'xml',
  'text/html': 'html',
  'image/png': 'png',
  'image/jpeg': 'jpg',
  'image/gif': 'gif',
  'image/webp': 'webp',
  'image/svg+xml': 'svg',
  'image/bmp': 'bmp',
  'video/mp4': 'mp4',
  'video/quicktime': 'mov',
  'video/webm': 'webm',
  'video/x-matroska': 'mkv',
  'video/x-msvideo': 'avi',
  'audio/mpeg': 'mp3',
  'audio/wav': 'wav',
  'audio/x-wav': 'wav',
  'audio/ogg': 'ogg',
  'audio/mp4': 'm4a',
  'audio/flac': 'flac',
};
const KNOWN_EXT = new Set(Object.values(MIME_EXT).filter(Boolean).concat([
  'jpeg', 'htm', 'odt', 'ods', 'odp', 'tar', 'gz', 'epub', 'mp3', 'wav', 'mov', 'mkv',
  'msi', 'dmg', 'pkg', 'deb', 'rpm', 'iso', 'bz2', 'xz',
]));
// Extensions that are really domain TLDs: "muse.ai" is a host, not a file.
const TLD_LIKE = new Set(['ai', 'com', 'net', 'org', 'io', 'co', 'vn', 'app', 'dev',
  'cloud', 'site', 'online', 'info', 'me', 'tv', 'gg', 'xyz', 'top', 'pro', 'biz']);
const GENERIC = new Set(['', 'download', 'downloads', 'file', 'files', 'index',
  'untitled', 'document', 'attachment', 'blob', 'data', 'output', 'result',
  // Drive / viewer path segments are never the original filename
  // (…/file/d/<id>/view must not become "view.apk").
  'view', 'open', 'uc', 'edit', 'preview', 'viewer']);

function safeDecode(s) {
  try { return decodeURIComponent(String(s || '').replace(/\+/g, ' ')); }
  catch (_) { return String(s || ''); }
}
function baseName(name) {
  let n = safeDecode(name).split(/[?#]/)[0].replace(/\\/g, '/');
  n = n.split('/').filter(Boolean).pop() || '';
  return n.trim();
}
function sanitize(name) {
  let n = baseName(name)
    .replace(/[<>:"/\\|?*\u0000-\u001f]/g, '_')
    .replace(/\s+/g, ' ')
    .replace(/[. ]+$/g, '')
    .trim();
  if (/^(con|prn|aux|nul|com[1-9]|lpt[1-9])(\.|$)/i.test(n)) n = '_' + n;
  return n;
}
function splitExt(name) {
  const m = /^(.*)\.([A-Za-z0-9]{1,10})$/.exec(name);
  if (!m || !m[1]) return { base: name, ext: '' };
  return { base: m[1], ext: m[2].toLowerCase() };
}
/** True when the candidate is a bare host/domain, e.g. muse.ai, MUmuse.aimuse.ai */
function isDomainLike(name, url) {
  const n = name.toLowerCase();
  try {
    const host = new URL(url).hostname.toLowerCase();
    if (n === host || n === 'www.' + host) return true;
  } catch (_) {}
  const { base, ext } = splitExt(n);
  if (!ext || !TLD_LIKE.has(ext)) return false;
  // "report.ai" could be a real Adobe Illustrator file; only reject when the
  // whole name looks like host labels (no spaces/underscores/dashes-with-words
  // typical of files) AND ext is not a plausible document type here.
  return /^[a-z0-9-]+(\.[a-z0-9-]+)*$/.test(n) && !base.includes(' ') && !base.includes('_');
}
function parseContentDisposition(cd) {
  if (!cd) return '';
  const star = /filename\*\s*=\s*(?:UTF-8|utf-8)''([^;]+)/i.exec(cd);
  if (star) return safeDecode(star[1].replace(/^"|"$/g, ''));
  const plain = /filename\s*=\s*"([^"]+)"/i.exec(cd) || /filename\s*=\s*([^;]+)/i.exec(cd);
  if (plain) {
    const raw = plain[1].trim();
    // RFC 2047 encoded-word occasionally seen from servers.
    const ew = /^=\?[^?]+\?[Bb]\?([^?]+)\?=$/.exec(raw);
    if (ew) { try { return Buffer.from(ew[1], 'base64').toString('utf8'); } catch (_) {} }
    return safeDecode(raw);
  }
  return '';
}
function urlFileName(url) {
  try {
    const u = new URL(url);
    const seg = u.pathname.split('/').filter(Boolean).pop() || '';
    // Signed URLs often carry the real name in a query param.
    for (const key of ['filename', 'file_name', 'name', 'download', 'response-content-disposition']) {
      const v = u.searchParams.get(key);
      if (v) {
        const fromCd = parseContentDisposition(v);
        if (fromCd) return fromCd;
        if (/\.[A-Za-z0-9]{2,5}$/.test(v)) return v;
      }
    }
    return safeDecode(seg);
  } catch (_) { return ''; }
}
function stamp(now) {
  const d = now || new Date();
  const p = (x) => String(x).padStart(2, '0');
  return `${d.getFullYear()}${p(d.getMonth() + 1)}${p(d.getDate())}-${p(d.getHours())}${p(d.getMinutes())}${p(d.getSeconds())}`;
}
/**
 * Resolve final filename.
 * opts: { contentDisposition, suggested (download attr / page), electronName,
 *         url, mime, now }
 * Returns { filename, htmlErrorPage } - htmlErrorPage true when the payload is
 * an HTML page but a non-HTML file was expected (login/error page): caller
 * must cancel instead of saving it as the file.
 */
function resolveFilename(opts) {
  const o = opts || {};
  const mime = String(o.mime || '').split(';')[0].trim().toLowerCase();
  const mimeExt = MIME_EXT[mime] || '';
  const cdName = parseContentDisposition(o.contentDisposition);
  // Original filename first: Content-Disposition, then a suggested
  // name that carries a real extension (download attr / link text),
  // then Electron's name when it carries one (Drive sends the real
  // name there / in CD even when the page suggested "view"), then
  // the remaining fallbacks.
  const hasKnownExt = (n) => {
    const { ext } = splitExt(sanitize(n || ''));
    return !!ext && KNOWN_EXT.has(ext);
  };
  const candidates = [cdName,
    hasKnownExt(o.suggested) ? o.suggested : '',
    hasKnownExt(o.electronName) ? o.electronName : '',
    o.suggested, urlFileName(o.url), o.electronName];

  let expectedExt = '';
  for (const c of candidates) {
    const { ext } = splitExt(sanitize(c || ''));
    if (ext && KNOWN_EXT.has(ext) && ext !== 'html' && ext !== 'htm') { expectedExt = ext; break; }
  }
  const htmlErrorPage = mime === 'text/html' && !!expectedExt;

  let chosen = '';
  for (const c of candidates) {
    const n = sanitize(c || '');
    if (!n) continue;
    if (isDomainLike(n, o.url)) continue;
    const { base, ext } = splitExt(n);
    if (GENERIC.has(base.toLowerCase()) && !ext) continue;
    if (GENERIC.has(n.toLowerCase())) continue;
    chosen = n;
    break;
  }
  if (!chosen) {
    chosen = 'Muse-file-' + stamp(o.now);
  }
  let { base, ext } = splitExt(chosen);
  if (ext && TLD_LIKE.has(ext) && isDomainLike(chosen, o.url)) {
    base = chosen; ext = '';
  }
  if (!ext || !KNOWN_EXT.has(ext)) {
    const add = mimeExt || expectedExt;
    if (add) {
      // Keep unknown suffix as part of base only if it looks intentional.
      if (ext && !KNOWN_EXT.has(ext) && ext.length <= 5 && !TLD_LIKE.has(ext)) {
        chosen = chosen + '.' + add;
      } else if (ext && TLD_LIKE.has(ext)) {
        chosen = base + '.' + add;
      } else {
        chosen = base + '.' + add;
      }
    }
  }
  // Cap length, preserving extension (Windows path limits).
  const parts = splitExt(chosen);
  const maxBase = 150;
  if (parts.base.length > maxBase) {
    chosen = parts.base.slice(0, maxBase).trim() + (parts.ext ? '.' + parts.ext : '');
  }
  return { filename: sanitize(chosen) || ('Muse-file-' + stamp(o.now) + (mimeExt ? '.' + mimeExt : '')),
    htmlErrorPage };
}
/** "report.pdf" -> "report (1).pdf" using existsFn(name) for collisions. */
function dedupeName(filename, existsFn) {
  const { base, ext } = splitExt(filename);
  let name = filename;
  let i = 1;
  while (existsFn(name)) name = `${base} (${i++})${ext ? '.' + ext : ''}`;
  return name;
}
module.exports = { resolveFilename, dedupeName, parseContentDisposition,
  isDomainLike, sanitize, MIME_EXT };
