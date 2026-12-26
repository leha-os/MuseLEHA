'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/**
 * Download-link classification (pure logic, unit-tested).
 *
 * A user click on a file link in a chat must download in the
 * background on the account's own session — never navigate the
 * chat away, never open a preview popup/modal, and never hand the
 * URL to the system browser (which loses the account session and
 * is why Drive APK/file clicks "failed"). Google Drive file links
 * are rewritten to the direct-download endpoint with confirm=t so
 * large files skip the virus-scan interstitial HTML page; the
 * original filename then comes from Content-Disposition.
 *
 * classifyDownloadUrl is deliberately self-contained (no module
 * references) so page-script.js can embed its source verbatim into
 * the injected page script: one implementation for the click
 * interceptor in the page and for main-process navigation/popup
 * routing.
 */
function classifyDownloadUrl(rawUrl) {
  var FILE_EXTS = ['apk', 'exe', 'msi', 'zip', 'rar', '7z', 'tar', 'gz',
    'bz2', 'xz', 'dmg', 'pkg', 'deb', 'rpm', 'iso', 'pdf', 'doc', 'docx',
    'xls', 'xlsx', 'ppt', 'pptx', 'odt', 'ods', 'odp', 'csv', 'epub',
    'txt', 'md', 'json', 'xml', 'rtf', 'xapk', 'mobi', 'azw3', 'psd',
    'ai', 'sketch', 'fig', 'blend', 'dwg', 'dxf', 'stl', 'obj', 'db',
    'sqlite', 'img', 'woff', 'woff2', 'ttf', 'otf', 'avif', 'tiff',
    'opus', 'png', 'jpg', 'jpeg', 'gif', 'webp', 'svg', 'mp4', 'mov',
    'webm', 'mkv', 'mp3', 'wav', 'm4a', 'flac'];
  var u;
  try { u = new URL(String(rawUrl || '')); } catch (e) { return null; }
  if (u.protocol !== 'https:' && u.protocol !== 'http:') return null;
  var host = u.hostname.toLowerCase();
  var path = u.pathname || '/';
  function driveDownload(id) {
    return 'https://drive.usercontent.google.com/download?id=' +
      encodeURIComponent(id) + '&export=download&confirm=t';
  }
  // Google Drive single-file links (view/open/uc/usercontent).
  // Folder links are NOT downloads: they stay browsable.
  var isDriveHost = host === 'drive.google.com' ||
    host === 'drive.usercontent.google.com' || host === 'docs.google.com';
  if (isDriveHost && !/\/folders\//.test(path)) {
    var m = /\/(?:file|document|spreadsheets|presentation|drawings)\/d\/([A-Za-z0-9_-]{8,})/.exec(path);
    var id = m ? m[1] : '';
    if (!id && (/\/(open|uc|download)$/.test(path) ||
        host === 'drive.usercontent.google.com')) {
      id = u.searchParams.get('id') || '';
      if (!/^[A-Za-z0-9_-]{8,}$/.test(id)) id = '';
    }
    if (id) {
      // Native Docs/Sheets/Slides/Drawings: export, don't open editor.
      var nm = /^\/(document|spreadsheets|presentation|drawings)\/d\//.exec(path);
      if (nm && host === 'docs.google.com' && !/\/export$/.test(path)) {
        var fmt = nm[1] === 'document' ? 'docx'
          : nm[1] === 'spreadsheets' ? 'xlsx'
          : nm[1] === 'presentation' ? 'pptx' : 'pdf';
        return { kind: 'drive', driveId: id,
          downloadUrl: 'https://docs.google.com/' + nm[1] + '/d/' + id +
            '/export?format=' + fmt, ext: fmt };
      }
      // Already a usercontent download URL: keep its params (uuid
      // etc.), just make sure the large-file confirm is present.
      var dl = host === 'drive.usercontent.google.com'
        ? (u.searchParams.get('confirm') ? u.href
          : u.href + (u.search ? '&' : '?') + 'confirm=t')
        : driveDownload(id);
      return { kind: 'drive', driveId: id, downloadUrl: dl, ext: '' };
    }
    if (host === 'drive.google.com' || host === 'docs.google.com') {
      return null; // Drive home / Docs editor / folder: browse, don't download
    }
  }
  // Direct file URL: known file extension on the path.
  var seg = path.split('/').filter(Boolean).pop() || '';
  var em = /\.([A-Za-z0-9]{2,5})$/.exec(seg);
  var ext = em ? em[1].toLowerCase() : '';
  if (ext && FILE_EXTS.indexOf(ext) >= 0) {
    return { kind: 'file', driveId: '', downloadUrl: u.href, ext: ext };
  }
  // Explicit download intent in the query, whatever the path.
  if (/[?&](download|dl|attachment)=/i.test(u.search) ||
      u.search.indexOf('export=download') >= 0) {
    return { kind: 'download-path', driveId: '', downloadUrl: u.href, ext: ext };
  }
  // Explicit download endpoints (…/download, …/download/<id>).
  if (/\/download(\/|$)/i.test(path)) {
    return { kind: 'download-path', driveId: '', downloadUrl: u.href, ext: ext };
  }
  return null;
}

/** Drive file id inside any Drive/download URL, or ''. */
function driveIdOf(rawUrl) {
  const c = classifyDownloadUrl(rawUrl);
  return (c && c.driveId) || '';
}

module.exports = { classifyDownloadUrl, driveIdOf };
