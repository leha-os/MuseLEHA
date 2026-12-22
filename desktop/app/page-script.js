'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/**
 * Builds the script injected into Muse pages (auto-download, auto-approve,
 * scheduled send). Config is injected as JSON; re-injection only updates it.
 */
function buildPageScript(config) {
  return `
(function () {
  window.__muselehaConfig = ${JSON.stringify(config)};
  if (window.__muselehaInstalled) return 'updated';
  window.__muselehaInstalled = true;
  var seenUrls = new Set((window.__muselehaConfig.seenUrls || []));
  var baselineDone = false;
  var approvedHashes = new Set();
  var EXT = {
    documents: ['pdf','doc','docx','xls','xlsx','ppt','pptx','txt','md','csv','rtf','odt','zip','rar','7z','apk','exe','json','xml','html'],
    images: ['png','jpg','jpeg','gif','webp','svg','bmp'],
    videos: ['mp4','mov','webm','mkv','avi'],
    audio: ['mp3','wav','ogg','m4a','flac']
  };
  function cfg() { return window.__muselehaConfig || {}; }
  function bridge(type, data) {
    try { window.__muselehaBridge && window.__muselehaBridge.send(type, data); } catch (e) {}
  }
  function extOf(url) {
    try {
      var p = new URL(url, location.href).pathname.toLowerCase();
      var m = /\\.([a-z0-9]{2,5})$/.exec(p);
      return m ? m[1] : '';
    } catch (e) { return ''; }
  }
  function typeAllowed(ext, types) {
    if (!types || types.includes('all')) return true;
    for (var k in EXT) if (types.includes(k) && EXT[k].includes(ext)) return true;
    return false;
  }
  function scanDownloads() {
    var ad = cfg().autoDownload || {};
    if (!ad.on) { baselineDone = true; return; }
    var anchors = document.querySelectorAll('a[href]');
    anchors.forEach(function (a) {
      var url = a.href;
      if (!url || !/^https?:/i.test(url)) return;
      var ext = extOf(url);
      var isDownload = a.hasAttribute('download') || /\\/download(\\/|\\?|$)/i.test(url) || !!ext;
      if (!isDownload) return;
      if (ext && !typeAllowed(ext, ad.types)) return;
      if (!ext && !(ad.types || []).includes('all') && !(ad.types || []).includes('documents')) return;
      if (seenUrls.has(url)) return;
      seenUrls.add(url);
      if (!baselineDone && ad.onlyNew) { bridge('seen-url', { url: url }); return; }
      var filename = a.getAttribute('download') || '';
      if (!filename) {
        try { filename = decodeURIComponent(new URL(url).pathname.split('/').pop() || 'file'); } catch (e) { filename = 'file'; }
      }
      bridge('auto-download', { url: url, filename: filename });
    });
    baselineDone = true;
  }
  var STRONG = ['approve','allow','accept','đồng ý','duyệt','chấp nhận','cho phép','đồng ý cho phép','allow once','approve once'];
  var WEAK = ['confirm','tiếp tục','ok','xác nhận','continue','yes','có'];
  var PAYMENT = ['thanh toán','mua hàng','mua ngay','checkout','purchase','payment','pay now','đặt hàng','order total','tổng tiền','₫','vnd','usd','$'];
  function norm(s) { return (s || '').trim().toLowerCase().replace(/\\s+/g, ' '); }
  function hash(s) { var h = 0; for (var i = 0; i < s.length; i++) h = ((h << 5) - h + s.charCodeAt(i)) | 0; return '' + h; }
  function scanApprove() {
    var mode = cfg().autoApprove || 'off';
    if (mode === 'off') return;
    var btns = document.querySelectorAll('button, [role="button"]');
    btns.forEach(function (btn) {
      if (btn.disabled || btn.offsetParent === null) return;
      var label = norm(btn.innerText || btn.getAttribute('aria-label') || '');
      if (!label || label.length > 40) return;
      var strong = STRONG.includes(label);
      var weak = WEAK.includes(label);
      if (!strong && !weak) return;
      var container = btn.closest('[role="dialog"],[role="alertdialog"]');
      var ctxEl = container;
      if (!ctxEl) {
        ctxEl = btn;
        for (var i = 0; i < 6 && ctxEl.parentElement; i++) ctxEl = ctxEl.parentElement;
      }
      var ctx = norm(ctxEl.innerText || '');
      if (weak && !container && !/(cho phép|quyền|permission|approve|duyệt|tiếp tục\\?|xác nhận)/.test(ctx)) return;
      var key = hash(label + '|' + ctx.slice(0, 300));
      if (approvedHashes.has(key)) return;
      approvedHashes.add(key);
      var isPayment = PAYMENT.some(function (k) { return ctx.includes(k); });
      if (isPayment && mode === 'except-payment') {
        bridge('auto-approve', { label: label, snippet: ctx.slice(0, 200), action: 'skipped-payment' });
        return;
      }
      setTimeout(function () {
        try { btn.click(); } catch (e) {}
        bridge('auto-approve', { label: label, snippet: ctx.slice(0, 200), action: 'clicked' });
      }, 600);
    });
  }
  var timer = null;
  function scan() {
    clearTimeout(timer);
    timer = setTimeout(function () { scanDownloads(); scanApprove(); }, 700);
  }
  new MutationObserver(scan).observe(document.documentElement, { childList: true, subtree: true });
  scan();

  function findComposer() {
    var els = document.querySelectorAll('textarea, [contenteditable="true"], [role="textbox"]');
    var best = null;
    els.forEach(function (el) {
      if (el.offsetParent === null) return;
      var r = el.getBoundingClientRect();
      if (r.width < 120 || r.height < 20) return;
      if (!best || r.bottom > best.getBoundingClientRect().bottom) best = el;
    });
    return best;
  }
  function setComposerText(el, text) {
    el.focus();
    if (el.tagName === 'TEXTAREA' || el.tagName === 'INPUT') {
      var proto = el.tagName === 'TEXTAREA' ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;
      var setter = Object.getOwnPropertyDescriptor(proto, 'value').set;
      setter.call(el, text);
      el.dispatchEvent(new Event('input', { bubbles: true }));
      el.dispatchEvent(new Event('change', { bubbles: true }));
    } else {
      document.execCommand('selectAll', false, null);
      if (!document.execCommand('insertText', false, text)) {
        el.textContent = text;
        el.dispatchEvent(new InputEvent('input', { bubbles: true, data: text }));
      }
    }
  }
  function findSendButton(composer) {
    var btns = document.querySelectorAll('button, [role="button"]');
    var cand = null;
    btns.forEach(function (b) {
      if (b.disabled || b.offsetParent === null) return;
      var label = norm((b.getAttribute('aria-label') || '') + ' ' + (b.innerText || ''));
      if (/(^|\\s)(send|gửi)(\\s|$)/.test(label)) cand = b;
    });
    if (cand) return cand;
    // Fallback: enabled button nearest to the composer's bottom-right.
    var cr = composer.getBoundingClientRect();
    var bestDist = 1e9;
    btns.forEach(function (b) {
      if (b.disabled || b.offsetParent === null) return;
      var r = b.getBoundingClientRect();
      if (r.width > 80 || r.height > 80) return;
      var d = Math.abs(r.bottom - cr.bottom) + Math.abs(r.right - cr.right);
      if (d < bestDist && r.bottom > cr.top - 40) { bestDist = d; cand = b; }
    });
    return cand;
  }
  window.__muselehaSend = function (text) {
    return new Promise(function (resolve) {
      var tries = 0;
      (function attempt() {
        tries++;
        var composer = findComposer();
        if (!composer) {
          if (tries < 20) return setTimeout(attempt, 1000);
          return resolve('error: không tìm thấy ô nhập tin nhắn');
        }
        setComposerText(composer, text);
        setTimeout(function () {
          var btn = findSendButton(composer);
          if (!btn) {
            composer.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, bubbles: true }));
          } else {
            btn.click();
          }
          setTimeout(function () {
            var now = findComposer();
            var val = now ? (now.value !== undefined ? now.value : now.innerText) : '';
            if (!val || norm(val) !== norm(text)) resolve('ok');
            else if (tries < 3) attempt();
            else resolve('error: đã bấm gửi nhưng ô nhập chưa trống');
          }, 1200);
        }, 500);
      })();
    });
  };
  window.__muselehaClickAttach = function () {
    var composer = findComposer();
    var btns = document.querySelectorAll('button, [role="button"], label');
    var best = null, bestScore = -1;
    btns.forEach(function (b) {
      if (b.offsetParent === null) return;
      var label = norm((b.getAttribute('aria-label') || '') + ' ' + (b.getAttribute('title') || '') + ' ' + (b.innerText || ''));
      var score = 0;
      if (/(attach|đính kèm|dinh kem|upload|tải lên|tai len|add file|thêm file|add photos|thêm ảnh)/.test(label)) score += 10;
      if (composer) {
        var r = b.getBoundingClientRect(), cr = composer.getBoundingClientRect();
        if (Math.abs(r.bottom - cr.bottom) < 90 && r.left < cr.right) score += 3;
        if (r.width <= 56 && r.height <= 56) score += 1;
      }
      if (score > bestScore) { bestScore = score; best = b; }
    });
    if (best && bestScore >= 10) { best.click(); return 'clicked'; }
    return 'not-found';
  };
  window.__muselehaPreviewHas = function (names) {
    var text = document.body ? document.body.innerText : '';
    for (var i = 0; i < names.length; i++) {
      if (names[i] && text.includes(names[i])) return true;
    }
    var composer = findComposer();
    if (!composer) return false;
    var cr = composer.getBoundingClientRect();
    var imgs = document.querySelectorAll('img');
    for (var k = 0; k < imgs.length; k++) {
      var r = imgs[k].getBoundingClientRect();
      if (r.width >= 28 && r.height >= 28 && Math.abs(r.bottom - cr.bottom) < 260 && r.left >= cr.left - 60) return true;
    }
    return false;
  };
  window.__muselehaNewChat = function () {
    var els = document.querySelectorAll('button, a, [role="button"]');
    for (var i = 0; i < els.length; i++) {
      var label = norm((els[i].innerText || '') + ' ' + (els[i].getAttribute('aria-label') || ''));
      if (/(new chat|cuộc trò chuyện mới|đoạn chat mới|chat mới|new conversation)/.test(label)) {
        els[i].click();
        return 'clicked';
      }
    }
    return 'not-found';
  };
  return 'installed';
})()
`;
}
module.exports = { buildPageScript };
