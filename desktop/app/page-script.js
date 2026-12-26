'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/**
 * Builds the script injected into Muse pages (auto-download, auto-approve,
 * scheduled send). Config is injected as JSON; re-injection only updates it.
 *
 * Download clicks and auto-approve decisions use the exact same
 * pure functions as the main process (embedded by source below):
 * file/Drive links download in the background on the account
 * session with no popup/modal/navigation, and silent auto-approve
 * hides the dialog the moment it appears, then clicks at once.
 * Payment prompts are never hidden (see approve-policy.js).
 */
const { classifyDownloadUrl } = require('./download-links');
const { approveDecision } = require('./approve-policy');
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
  var classifyDownloadUrl = ${classifyDownloadUrl.toString()};
  var approveDecision = ${approveDecision.toString()};
  document.addEventListener('mousedown', function () { bridge('page-click', {}); }, true);
  /* Manual file-link click: Drive file / APK / document links
   * download in the background (main process, account session,
   * original filename, silent). The click must not navigate
   * the chat away, open a Drive preview popup, or hand the URL to
   * the system browser. Folder/editor/page links pass through. */
  function linkFilenameHint(a) {
    var dl = a.getAttribute('download');
    if (dl) return dl;
    var texts = [a.getAttribute('title') || '', a.innerText || '',
      a.getAttribute('aria-label') || ''];
    for (var i = 0; i < texts.length; i++) {
      var m = /[^\\s<>\"']+\\.(apk|exe|msi|zip|rar|7z|pdf|docx?|xlsx?|pptx?|csv|txt|md|json|xml|epub|dmg|pkg|iso)/i
        .exec(texts[i]);
      if (m) return m[0];
    }
    return '';
  }
  function interceptDownloadClick(ev) {
    if (!ev.isTrusted) return;
    if (ev.type === 'auxclick' && ev.button !== 1) return;
    var a = ev.target && ev.target.closest
      ? ev.target.closest('a[href]') : null;
    if (!a || !/^https?:/i.test(a.href)) return;
    var hit = classifyDownloadUrl(a.href);
    if (!hit && !a.hasAttribute('download')) return;
    ev.preventDefault();
    ev.stopPropagation();
    bridge('manual-download', {
      url: hit ? hit.downloadUrl : a.href,
      originalUrl: a.href,
      driveId: hit ? hit.driveId : '',
      filename: linkFilenameHint(a),
    });
  }
  document.addEventListener('click', interceptDownloadClick, true);
  document.addEventListener('auxclick', interceptDownloadClick, true);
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
      // Drive file links download on click only (see interceptor
      // above); merely mentioning one must not auto-download it.
      var classified = classifyDownloadUrl(url);
      if (classified && classified.kind === 'drive') return;
      var ext = extOf(url);
      var isDownload = a.hasAttribute('download') || /\\/download(\\/|\\?|$)/i.test(url) || !!ext;
      if (!isDownload) return;
      if (ext && !typeAllowed(ext, ad.types)) return;
      if (!ext && !(ad.types || []).includes('all') && !(ad.types || []).includes('documents')) return;
      if (seenUrls.has(url)) return;
      seenUrls.add(url);
      if (!baselineDone && ad.onlyNew) { bridge('seen-url', { url: url }); return; }
      var filename = linkFilenameHint(a);
      if (!filename) {
        // Path segment only when it really is a filename (with an
        // extension) — never "view"/"download"/an opaque id.
        try {
          var seg = decodeURIComponent(new URL(url).pathname.split('/').pop() || '');
          if (/\\.[A-Za-z0-9]{2,5}$/.test(seg)) filename = seg;
        } catch (e) {}
      }
      bridge('auto-download', { url: url, filename: filename });
    });
    baselineDone = true;
  }
  function norm(s) { return (s || '').trim().toLowerCase().replace(/\\s+/g, ' '); }
  function hash(s) { var h = 0; for (var i = 0; i < s.length; i++) h = ((h << 5) - h + s.charCodeAt(i)) | 0; return '' + h; }
  /* Visibility that works for position:fixed dialogs: offsetParent
   * is null for fixed elements in Chrome, so the old check skipped
   * exactly the approval windows it was meant to handle. */
  function isVisible(el) {
    if (!el || !el.isConnected) return false;
    var r = el.getBoundingClientRect();
    if (r.width < 2 || r.height < 2) return false;
    var cs = getComputedStyle(el);
    return cs.display !== 'none' && cs.visibility !== 'hidden' &&
      Number(cs.opacity || 1) > 0;
  }
  function dialogContainer(btn) {
    var c = btn.closest('[role="dialog"],[role="alertdialog"],[aria-modal="true"]');
    if (c) {
      // Prefer a full-viewport fixed overlay ancestor (backdrop +
      // dialog) so hiding removes the whole covering layer.
      var el = c;
      for (var i = 0; i < 4 && el.parentElement; i++) {
        el = el.parentElement;
        var r = el.getBoundingClientRect();
        if (getComputedStyle(el).position === 'fixed' &&
            r.width >= innerWidth * 0.8 && r.height >= innerHeight * 0.8) {
          return el;
        }
      }
      return c;
    }
    // No semantic dialog: a fixed, viewport-covering ancestor with
    // modal-ish naming still counts as the approval window.
    var node = btn;
    for (var j = 0; j < 8 && node.parentElement; j++) {
      node = node.parentElement;
      var name = String(node.className || '') + ' ' + (node.id || '');
      if (!/(modal|dialog|overlay|popup|sheet)/i.test(name)) continue;
      var nr = node.getBoundingClientRect();
      if (nr.width >= 200 && nr.height >= 80 &&
          getComputedStyle(node).position === 'fixed') return node;
    }
    return null;
  }
  function hideDialog(el) {
    var prev = {
      visibility: el.style.getPropertyValue('visibility'),
      opacity: el.style.getPropertyValue('opacity'),
      pointerEvents: el.style.getPropertyValue('pointer-events'),
    };
    el.style.setProperty('visibility', 'hidden', 'important');
    el.style.setProperty('opacity', '0', 'important');
    el.style.setProperty('pointer-events', 'none', 'important');
    el.setAttribute('data-museleha-silent-hidden', '1');
    return prev;
  }
  function restoreDialog(el, prev) {
    if (!el.isConnected) return; // click closed it: nothing to undo
    el.removeAttribute('data-museleha-silent-hidden');
    [['visibility', prev.visibility], ['opacity', prev.opacity],
     ['pointer-events', prev.pointerEvents]].forEach(function (pair) {
      if (pair[1]) el.style.setProperty(pair[0], pair[1]);
      else el.style.removeProperty(pair[0]);
    });
  }
  var approveScanning = false;
  var approveAttempts = {};
  function collectButtons(root, out, depth) {
    if (!root || depth > 3) return out;
    try {
      root.querySelectorAll('button, [role="button"]').forEach(
        function (b) { out.push(b); });
      var hosts = root.querySelectorAll('*');
      for (var i = 0; i < hosts.length && i < 400; i++) {
        if (hosts[i].shadowRoot) {
          collectButtons(hosts[i].shadowRoot, out, depth + 1);
        }
      }
      root.querySelectorAll('iframe').forEach(function (f) {
        try {
          if (f.contentDocument) {
            collectButtons(f.contentDocument, out, depth + 1);
          }
        } catch (e) {}
      });
    } catch (e) {}
    return out;
  }
  function scanApprove() {
    var mode = cfg().autoApprove || 'off';
    if (mode === 'off' || approveScanning) return;
    approveScanning = true;
    try {
      var silent = cfg().autoApproveSilent === true;
      var btns = collectButtons(document, [], 0);
      btns.forEach(function (btn) {
        if (btn.disabled || !isVisible(btn)) return;
        if (btn.closest('[data-museleha-silent-hidden]')) return;
        var label = norm(btn.innerText || btn.getAttribute('aria-label') || '');
        if (!label || label.length > 96) return;
        var container = dialogContainer(btn);
        var ctxEl = container;
        if (!ctxEl) {
          ctxEl = btn;
          for (var i = 0; i < 8 && ctxEl.parentElement; i++) {
            ctxEl = ctxEl.parentElement;
            var t = ctxEl.innerText || '';
            if (t.length > 4000) break;
            // Long approval card in chat flow: deny sibling +
            // approval context makes it a prompt, not plain content.
            var sibs = ctxEl.querySelectorAll
              ? ctxEl.querySelectorAll('button,[role="button"]') : [];
            var hasDeny = false;
            sibs.forEach(function (b) {
              if (/^(reject|deny|decline|cancel|từ chối|huỷ|hủy|không)/.test(
                  norm(b.innerText || b.getAttribute('aria-label') || ''))) {
                hasDeny = true;
              }
            });
            if (hasDeny && t.length > 40) { container = ctxEl; break; }
          }
        }
        var ctx = norm(ctxEl.innerText || '');
        var rootEl = container || ctxEl;
        var decision = approveDecision({
          label: label, context: ctx, mode: mode, silent: silent,
          hasDialog: !!container,
          buttonCount: rootEl.querySelectorAll
            ? rootEl.querySelectorAll('button,[role="button"]').length
            : 0,
          hasFormControls: !!(rootEl.querySelector && rootEl.querySelector(
            'select,textarea,[role="switch"],[role="tab"],'
            + '[role="tablist"],input:not([type="checkbox"])'
            + ':not([type="button"]):not([type="submit"])')),
        });
        if (decision.action === 'ignore') return;
        var key = hash(mode + '|' + silent + '|' + label + '|' + ctx.slice(0, 300));
        if (approvedHashes.has(key)) return;
        var att = approveAttempts[key];
        if (att && Date.now() - att.last < 1200) return;
        if (decision.action === 'skip-payment') {
          // Payment/irreversible: never hidden, never clicked.
          approvedHashes.add(key);
          bridge('auto-approve', { label: label, snippet: ctx.slice(0, 200),
            action: 'skipped-payment', silent: silent });
          return;
        }
        approveAttempts[key] = {
          tries: (att ? att.tries : 0) + 1, last: Date.now() };
        // Hide first (synchronously, before the next paint), then
        // click immediately. No artificial delay with the dialog
        // covering the screen.
        var prev = null;
        if (decision.hide && container) prev = hideDialog(container);
        try { btn.click(); } catch (e) {}
        // Report once per prompt, not per retry click (1.9.13).
        if (!att) {
          bridge('auto-approve', { label: label,
            snippet: ctx.slice(0, 200),
            action: 'clicked', silent: silent, hidden: !!prev });
        }
        setTimeout(function () {
          var stillThere = btn.isConnected && isVisible(btn);
          if (!stillThere) {
            approvedHashes.add(key);
            delete approveAttempts[key];
            return;
          }
          var tries = (approveAttempts[key] || {}).tries || 1;
          if (tries >= 5) {
            // Give up controlled: restore + tell the user, never
            // leave an invisible modal or a silently stuck dialog.
            if (prev) restoreDialog(container, prev);
            approvedHashes.add(key);
            bridge('auto-approve', { label: label,
              snippet: ctx.slice(0, 200), action: 'failed',
              silent: silent });
          }
          // else: stays hidden; safety interval retries the click.
        }, 900);
      });
    } finally { approveScanning = false; }
  }
  var timer = null;
  function scan() {
    clearTimeout(timer);
    timer = setTimeout(scanDownloads, 700);
  }
  /* Approval dialogs are handled in the MutationObserver microtask
   * itself — before paint — so a silent approval may never be
   * seen at all. Downloads/chat-name keep the debounced scan.
   * 1.9.4: streaming chat mutates the DOM constantly; a full
   * approve scan (every button + ancestor innerText) per mutation
   * batch froze/flickered the page like reloading. Now: immediate
   * scan only when an added node looks like a dialog, otherwise
   * throttled to 2/sec, and no work at all when both features off. */
  var lastApproveScan = 0;
  var approveTimer = null;
  function mutationLooksLikeDialog(muts) {
    for (var i = 0; i < muts.length; i++) {
      var added = muts[i].addedNodes || [];
      for (var j = 0; j < added.length; j++) {
        var n = added[j];
        if (!n || n.nodeType !== 1) continue;
        if (n.matches && n.matches('[role="dialog"],[role="alertdialog"],[aria-modal="true"]')) return true;
        if (n.querySelector && n.querySelector('[role="dialog"],[role="alertdialog"],[aria-modal="true"]')) return true;
      }
    }
    return false;
  }
  new MutationObserver(function (muts) {
    var approveOn = (cfg().autoApprove || 'off') !== 'off';
    var downloadOn = !!(cfg().autoDownload && cfg().autoDownload.on);
    if (!approveOn && !downloadOn) return;
    if (approveOn) {
      var now = Date.now();
      if (mutationLooksLikeDialog(muts) || now - lastApproveScan >= 500) {
        lastApproveScan = now;
        scanApprove();
      } else if (!approveTimer) {
        approveTimer = setTimeout(function () {
          approveTimer = null;
          lastApproveScan = Date.now();
          scanApprove();
        }, 500);
      }
    }
    if (downloadOn) scan();
  }).observe(document.documentElement, { childList: true, subtree: true,
    attributes: true,
    attributeFilter: ['class', 'style', 'hidden', 'aria-hidden',
      'aria-modal', 'role', 'disabled', 'aria-disabled'] });
  // Safety-net: pre-existing/revealed dialogs + click retries.
  setInterval(function () {
    if (document.visibilityState === 'hidden') return;
    if ((cfg().autoApprove || 'off') !== 'off') scanApprove();
  }, 4000);
  scanApprove();
  scan();

  /* ---- Chat/thread name for the desktop tab strip ----
   * The page <title> is generic ("Chat - Muse 3"), so the real chat
   * name is read from the page itself: explicit title markers, the
   * header heading, then the selected sidebar entry for this thread.
   * Reported whenever it changes (SPA navigation, rename in Muse). */
  var GENERIC_NAMES = ['', 'muse', 'chat', 'new chat', 'chat mới',
    'đoạn chat mới', 'cuộc trò chuyện mới', 'new conversation',
    'search', 'tìm kiếm', 'home', 'trang chủ', 'muse.ai'];
  function cleanChatName(value) {
    var s = String(value == null ? '' : value).replace(/\\s+/g, ' ').trim();
    s = s.replace(/^(chat|đoạn chat|cuộc trò chuyện)\\s*[—–\\-:|]\\s*/i, '');
    s = s.replace(/\\s*[—–\\-:|]\\s*(muse(\\s+\\d+)?|muse\\.ai)$/i, '');
    return s.trim().slice(0, 120);
  }
  function usableChatName(value) {
    var s = cleanChatName(value);
    if (!s || s.length < 2 || s.length > 90) return '';
    var low = s.toLowerCase();
    if (GENERIC_NAMES.indexOf(low) >= 0 || /^muse\\s+\\d+$/.test(low)) return '';
    if (/^(tìm kiếm|search|menu|settings|cài đặt|new chat|chat mới)/i.test(s)) return '';
    return s;
  }
  function visibleText(el) {
    if (!el) return '';
    return (el.innerText || el.textContent || '').split('\\n')[0];
  }
  function threadIdFromUrl() {
    var m = /\\/(?:thread|chat|conversation|t)\\/([^/?#]+)/i.exec(location.pathname);
    return m ? decodeURIComponent(m[1]) : '';
  }
  function extractChatName() {
    var i, els, name;
    // 1. Explicit markers a chat UI may expose.
    els = document.querySelectorAll(
      '[data-thread-title],[data-chat-title],[data-testid*="thread-title"],' +
      '[data-testid*="chat-title"],[data-testid*="conversation-title"]');
    for (i = 0; i < els.length; i++) {
      name = usableChatName(els[i].getAttribute('data-thread-title') ||
        els[i].getAttribute('data-chat-title') || visibleText(els[i]));
      if (name) return name;
    }
    // 2. Selected sidebar entry pointing at this thread.
    var tid = threadIdFromUrl();
    if (tid) {
      els = document.querySelectorAll('a[href*="' + tid + '"]');
      for (i = 0; i < els.length; i++) {
        var a = els[i];
        var marked = a.getAttribute('aria-current') ||
          /active|selected|current/i.test(a.className || '') ||
          (a.closest && a.closest('[aria-current="page"],[aria-selected="true"]'));
        name = usableChatName(visibleText(a));
        if (name && marked) return name;
      }
      for (i = 0; i < els.length; i++) {
        name = usableChatName(visibleText(els[i]));
        if (name) return name;
      }
    }
    // 3. Header heading near the top of the main pane.
    els = document.querySelectorAll(
      'header h1, header h2, header [role="heading"], main h1, main h2, h1, [role="heading"]');
    for (i = 0; i < els.length; i++) {
      var r = els[i].getBoundingClientRect();
      if (r.top > 220) continue;
      name = usableChatName(visibleText(els[i]));
      if (name) return name;
    }
    // 4. Document title, when it carries a real name.
    return usableChatName(document.title);
  }
  var lastChatReport = '';
  function reportChatName() {
    var name = '';
    try { name = extractChatName(); } catch (e) {}
    var key = location.href + '|' + name;
    if (key === lastChatReport) return;
    lastChatReport = key;
    bridge('tab-title', { name: name, url: location.href,
      threadId: threadIdFromUrl(), title: document.title || '' });
  }
  window.__muselehaChatName = function () {
    var name = '';
    try { name = extractChatName(); } catch (e) {}
    return { name: name, url: location.href, threadId: threadIdFromUrl() };
  };
  reportChatName();
  // Spellcheck permanently off: no red underlines in any composer.
  function killSpellcheck() {
    document.querySelectorAll('textarea, input, [contenteditable]').forEach(function (el) {
      el.setAttribute('spellcheck', 'false');
    });
    if (document.body) document.body.setAttribute('spellcheck', 'false');
  }
  killSpellcheck(); document.addEventListener('focusin', killSpellcheck, true);
  // Enter behaviour (1.8.7): enterToSend=true -> Enter sends,
  // Shift+Enter newline; false -> Enter newline, Shift+Enter sends.
  function isComposerEl(el) {
    return !!el && (el.tagName === 'TEXTAREA' ||
      el.getAttribute('contenteditable') === 'true' ||
      el.getAttribute('role') === 'textbox');
  }
  function insertNewline(el) {
    el.focus();
    if (el.tagName === 'TEXTAREA' || el.tagName === 'INPUT') {
      var start = el.selectionStart == null ? el.value.length : el.selectionStart;
      var end = el.selectionEnd == null ? start : el.selectionEnd;
      var proto = el.tagName === 'TEXTAREA' ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;
      Object.getOwnPropertyDescriptor(proto, 'value').set.call(el,
        el.value.slice(0, start) + '\\n' + el.value.slice(end));
      try { el.setSelectionRange(start + 1, start + 1); } catch (e) {}
      el.dispatchEvent(new Event('input', { bubbles: true }));
    } else if (!document.execCommand('insertText', false, '\\n')) {
      document.execCommand('insertParagraph', false, null);
    }
  }
  document.addEventListener('keydown', function (ev) {
    if (!ev.isTrusted || ev.key !== 'Enter' || ev.isComposing || ev.keyCode === 229) return;
    if (ev.ctrlKey || ev.metaKey || ev.altKey) return;
    var el = ev.target;
    if (!isComposerEl(el)) return;
    var enterToSend = cfg().enterToSend !== false;
    var wantSend = enterToSend !== !!ev.shiftKey;
    ev.preventDefault(); ev.stopPropagation();
    if (wantSend) {
      var btn = findSendButton(el);
      if (btn) btn.click();
      else el.dispatchEvent(new KeyboardEvent('keydown',
        { key: 'Enter', code: 'Enter', keyCode: 13, bubbles: true }));
    } else insertNewline(el);
  }, true);
  reportChatName();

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
            if (!val || norm(val) !== norm(text)) {
              bridge('draft-clear', { path: location.pathname, text: text });
              resolve('ok');
            }
            else if (tries < 3) attempt();
            else resolve('error: đã bấm gửi nhưng ô nhập chưa trống');
          }, 1200);
        }, 500);
      })();
    });
  };
  window.__muselehaSetComposer = function (text) {
    var composer = findComposer();
    if (!composer) return 'not-found';
    setComposerText(composer, text);
    return 'ok';
  };
  window.__muselehaClickSend = function () {
    var composer = findComposer();
    if (!composer) return 'not-found';
    var btn = findSendButton(composer);
    if (btn) { btn.click(); return 'clicked'; }
    composer.dispatchEvent(new KeyboardEvent('keydown',
      { key: 'Enter', code: 'Enter', keyCode: 13, bubbles: true }));
    return 'enter';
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
