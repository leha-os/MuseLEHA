package com.leha.museleha;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.widget.Toast;


/**
 * In-page automation for one account: auto-download of files Muse sends and
 * auto-approve of prompts Muse shows. A small JS MutationObserver is injected
 * once per page; the native bridge only exposes download/approveLog/
 * paymentPrompt. Settings are re-read natively on every bridge call, so
 * changing them takes effect without reload. Payment guard is keyword-based.
 */
public final class AutoEngine {
    private AutoEngine() {}

    public static final class Bridge {
        private final Context ctx;
        private final int slot;
        private final Handler main = new Handler(Looper.getMainLooper());
        private volatile String userAgent;

        public Bridge(Context ctx, int slot) {
            this.ctx = ctx.getApplicationContext();
            this.slot = slot;
        }

        public void setUserAgent(String ua) {
            this.userAgent = ua;
        }

        private volatile Downloader.Listener downloadUi;
        private volatile String pageUrl;
        private final java.util.Map<String, BlobSession> blobs =
                new java.util.HashMap<>();

        public void setDownloadUi(Downloader.Listener listener) {
            this.downloadUi = listener;
        }

        public void setPageUrl(String url) { this.pageUrl = url; }

        private volatile java.util.function.Consumer<String> titleUi;
        public void setTitleUi(java.util.function.Consumer<String> cb) {
            this.titleUi = cb;
        }

        /** Chat name from the page (tab/strip title, all accounts). */
        @JavascriptInterface
        public void chatTitle(final String name) {
            if (name == null) return;
            final String clean = name.replaceAll("\\s+", " ").trim();
            final String title = clean.length() > 90
                    ? clean.substring(0, 90) : clean;
            Store.State st = Store.loadState(ctx, slot);
            if (title.equals(st.title)) return; // no strip rebuild
            Store.saveState(ctx, slot, st.lastUrl, title, 0);
            java.util.function.Consumer<String> cb = titleUi;
            if (cb != null) main.post(() -> cb.accept(title));
        }

        private static final class BlobSession {
            java.io.File tmp;
            java.io.OutputStream out;
            String name;
            String mime;
            long total;
        }

        /** Manual tap on a file/attachment: ALWAYS downloads, even when
         *  auto-download is off for this account (1.7.3). */
        @JavascriptInterface
        public void manualDownload(final String url, final String filename) {
            if (url == null) return;
            main.post(() -> {
                Downloader.markSeenIfNew(ctx, slot, url);
                String saved = Downloader.enqueueManual(ctx, slot, url,
                        filename, null, userAgent, null, pageUrl, downloadUi);
                if (saved != null) {
                    AutoLog.add(ctx, slot, "download", "Tải tệp: " + saved);
                    if (downloadUi != null) downloadUi.onProgress(saved, 0, -1);
                } else if (downloadUi != null) {
                    downloadUi.onError(filename, "Liên kết tệp không hợp lệ", null);
                }
            });
        }

        @JavascriptInterface
        public void blobStart(String id, String name, String mime) {
            try {
                BlobSession s = new BlobSession();
                s.tmp = java.io.File.createTempFile("blob-", ".part",
                        ctx.getCacheDir());
                s.out = new java.io.FileOutputStream(s.tmp);
                s.name = name;
                s.mime = mime;
                synchronized (blobs) { blobs.put(id, s); }
                String expected = Downloader.fileNameFromUrl(null, name);
                if (downloadUi != null) {
                    main.post(() -> downloadUi.onProgress(expected, 0, -1));
                }
            } catch (Exception e) {
                blobError(id, "Không tạo được tệp tạm: " + e.getMessage());
            }
        }

        @JavascriptInterface
        public void blobChunk(String id, String base64) {
            BlobSession s;
            synchronized (blobs) { s = blobs.get(id); }
            if (s == null || base64 == null) return;
            try {
                byte[] bytes = android.util.Base64.decode(base64,
                        android.util.Base64.DEFAULT);
                synchronized (s) {
                    s.out.write(bytes);
                    s.total += bytes.length;
                }
                String expected = Downloader.fileNameFromUrl(null, s.name);
                long done = s.total;
                if (downloadUi != null) {
                    main.post(() -> downloadUi.onProgress(expected, done, -1));
                }
            } catch (Exception e) {
                blobError(id, "Ghi tệp lỗi: " + e.getMessage());
            }
        }

        @JavascriptInterface
        public void blobEnd(String id) {
            BlobSession s;
            synchronized (blobs) { s = blobs.remove(id); }
            if (s == null) return;
            try {
                synchronized (s) { s.out.flush(); s.out.close(); }
            } catch (Exception ignored) {}
            AutoLog.add(ctx, slot, "download",
                    "Tải tệp (blob): " + s.name);
            Downloader.saveTempFile(ctx, slot, s.tmp, s.name, s.mime,
                    downloadUi);
        }

        @JavascriptInterface
        public void blobError(String id, String message) {
            BlobSession s;
            synchronized (blobs) { s = blobs.remove(id); }
            if (s != null) {
                try { s.out.close(); } catch (Exception ignored) {}
                if (s.tmp != null) s.tmp.delete();
            }
            String name = s != null && s.name != null ? s.name : "tep-tai-ve";
            AutoLog.add(ctx, slot, "download",
                    "Tải thất bại: " + name + " (" + message + ")");
            if (downloadUi != null) {
                main.post(() -> downloadUi.onError(name,
                        message + ". Bấm lại vào tệp để thử lại.", null));
            }
        }

        @JavascriptInterface
        public void download(final String url, final String filename) {
            if (url == null || !(url.startsWith("https://") || url.startsWith("http://"))) return;
            Store.Account account = Store.loadAccount(ctx, slot);
            if (!account.autoDownload) return;
            String name = Downloader.fileNameFromUrl(url, filename);
            int group = Downloader.typeGroupOf(name);
            if ((account.dlTypes & group) == 0) return;
            if (!Downloader.markSeenIfNew(ctx, slot, url)) return;
            main.post(() -> {
                String saved = Downloader.enqueue(ctx, slot, url, filename, null, userAgent);
                if (saved != null) {
                    AutoLog.add(ctx, slot, "download", "Tự tải tệp: " + saved);
                    Notify.show(ctx, Notify.CH_DOWNLOAD, 2000 + slot, slot,
                            "MuseLEHA tự tải tệp · " + account.displayName(),
                            saved + " → Downloads/MuseLEHA/"
                                    + Downloader.sanitize(account.displayName(), "Muse " + slot) + "/");
                } else {
                    AutoLog.add(ctx, slot, "download", "Tự tải thất bại: " + name);
                }
            });
        }

        @JavascriptInterface
        public void approveLog(String promptText) {
            Store.Account account = Store.loadAccount(ctx, slot);
            String snippet = snippet(promptText);
            AutoLog.add(ctx, slot, "approve", "Đã tự duyệt · "
                    + account.displayName() + " · " + clock() + ": " + snippet);
            Notify.show(ctx, Notify.CH_APPROVE, 3000 + slot, slot,
                    "MuseLEHA đã tự duyệt · " + account.displayName(), snippet);
        }

        @JavascriptInterface
        public void paymentPrompt(String promptText) {
            Store.Account account = Store.loadAccount(ctx, slot);
            String snippet = snippet(promptText);
            AutoLog.add(ctx, slot, "payment", "KHÔNG tự duyệt (thanh toán/"
                    + "mua hàng) · " + account.displayName() + " · "
                    + clock() + ": " + snippet);
            Notify.show(ctx, Notify.CH_APPROVE, 3100 + slot, slot,
                    "Cần bạn tự duyệt · " + account.displayName(),
                    "Muse hỏi việc có dấu hiệu thanh toán/mua hàng nên MuseLEHA "
                            + "không tự duyệt: " + snippet);
            main.post(() -> Toast.makeText(ctx,
                    "MuseLEHA: " + account.displayName()
                            + " có yêu cầu thanh toán/mua hàng, cần bạn tự duyệt",
                    Toast.LENGTH_LONG).show());
        }

        private String clock() {
            return new java.text.SimpleDateFormat("HH:mm dd/MM",
                    java.util.Locale.getDefault()).format(new java.util.Date());
        }

        private String snippet(String s) {
            if (s == null) return "";
            String t = s.replaceAll("\\s+", " ").trim();
            return t.length() > 220 ? t.substring(0, 220) + "…" : t;
        }
    }

    /** Attach bridge (once) and inject the observer script for this page. */
    public static void attachAndInject(WebView webView, Bridge bridge, int slot) {
        try {
            webView.addJavascriptInterface(bridge, "MuseLEHA");
        } catch (Exception ignored) {
        }
        Store.Account account = Store.loadAccount(webView.getContext(), slot);
        boolean smooth = Store.smoothMode(webView.getContext());
        String config = "{autoDownload:" + account.autoDownload
                + ",onlyNew:" + account.dlOnlyNew
                + ",silentApprove:" + account.silentApprove
                + ",approveMode:" + account.approveMode
                + ",debounceMs:" + Perf.debounceMs(smooth)
                + ",intervalMs:" + Perf.approveIntervalMs(smooth)
                + ",enterToSend:" + Store.enterToSend(webView.getContext())
                + "}";
        bridge.setPageUrl(webView.getUrl());
        // Manual file tap handler is cheap and always needed; the heavy
        // MutationObserver/polling only runs when a feature needs it.
        // One evaluateJavascript for all page scripts (was 3 bridge
        // round-trips on every page-finish).
        String all = DownloadScript.script()
                + composerPageScript(Store.enterToSend(webView.getContext()));
        if (Perf.needsObserver(account.autoDownload, account.approveMode)) {
            all += buildScript(config);
        }
        webView.evaluateJavascript(all, null);
    }

    /** Spellcheck off + Enter send/newline + chat-title reporting.
     *  Re-injection only updates the Enter mode. */
    static String composerPageScript(boolean enterToSend) {
        return "(function(){window.__muselehaEnterToSend=" + enterToSend + ";"
            + "if(window.__muselehaComposer)return;"
            + "window.__muselehaComposer=true;"
            + "function killSpell(){document.querySelectorAll('textarea,input,[contenteditable]')"
            + ".forEach(function(el){el.setAttribute('spellcheck','false');});"
            + "if(document.body)document.body.setAttribute('spellcheck','false');}"
            + "killSpell();document.addEventListener('focusin',function(e){var el=e.target;if(el&&el.setAttribute)el.setAttribute('spellcheck','false');},true);"
            + "function isComposer(el){return !!el&&(el.tagName==='TEXTAREA'"
            + "||el.getAttribute('contenteditable')==='true'"
            + "||el.getAttribute('role')==='textbox');}"
            + "function findSend(c){var btns=document.querySelectorAll('button,[role=\"button\"]');"
            + "var cand=null;btns.forEach(function(b){if(b.disabled||b.offsetParent===null)return;"
            + "var label=((b.getAttribute('aria-label')||'')+' '+(b.innerText||'')).toLowerCase();"
            + "if(/(^|\\s)(send|gửi)(\\s|$)/.test(label))cand=b;});"
            + "if(cand)return cand;var cr=c.getBoundingClientRect();var best=null,bd=1e9;"
            + "btns.forEach(function(b){if(b.disabled||b.offsetParent===null)return;"
            + "var r=b.getBoundingClientRect();if(r.width>80||r.height>80)return;"
            + "var d=Math.abs(r.bottom-cr.bottom)+Math.abs(r.right-cr.right);"
            + "if(d<bd&&r.bottom>cr.top-40){bd=d;best=b;}});return best;}"
            + "function newline(el){el.focus();"
            + "if(el.tagName==='TEXTAREA'||el.tagName==='INPUT'){"
            + "var st=el.selectionStart==null?el.value.length:el.selectionStart;"
            + "var en=el.selectionEnd==null?st:el.selectionEnd;"
            + "var proto=el.tagName==='TEXTAREA'?HTMLTextAreaElement.prototype:HTMLInputElement.prototype;"
            + "Object.getOwnPropertyDescriptor(proto,'value').set.call(el,"
            + "el.value.slice(0,st)+'\\n'+el.value.slice(en));"
            + "try{el.setSelectionRange(st+1,st+1);}catch(e){}"
            + "el.dispatchEvent(new Event('input',{bubbles:true}));}"
            + "else if(!document.execCommand('insertText',false,'\\n'))"
            + "document.execCommand('insertParagraph',false,null);}"
            + "document.addEventListener('keydown',function(ev){"
            + "if(!ev.isTrusted||ev.key!=='Enter'||ev.isComposing||ev.keyCode===229)return;"
            + "if(ev.ctrlKey||ev.metaKey||ev.altKey)return;"
            + "var el=ev.target;if(!isComposer(el))return;"
            + "var wantSend=(window.__muselehaEnterToSend!==false)!==!!ev.shiftKey;"
            + "ev.preventDefault();ev.stopPropagation();"
            + "if(wantSend){var btn=findSend(el);if(btn)btn.click();}"
            + "else newline(el);},true);"
            + "var tx=0,ty=0,tt=0,tel=null;"
            + "function msgEl(el){while(el&&el!==document.body){var t=(el.innerText||'').trim();"
            + "if(t.length>2&&t.length<4000&&el.getBoundingClientRect().height>24)return el;el=el.parentElement;}return null;}"
            + "function quote(el){var m=msgEl(el);if(!m)return;var text=(m.innerText||'').trim().slice(0,500);"
            + "var c=document.querySelector('textarea,[contenteditable=\"true\"],[role=\"textbox\"]');if(!c)return;c.focus();"
            + "var q=text.split('\\n').map(function(l){return '> '+l;}).join('\\n')+'\\n\\n';"
            + "if(c.tagName==='TEXTAREA'){var proto=HTMLTextAreaElement.prototype;"
            + "Object.getOwnPropertyDescriptor(proto,'value').set.call(c,q+c.value);"
            + "c.dispatchEvent(new Event('input',{bubbles:true}));}"
            + "else document.execCommand('insertText',false,q);}"
            + "document.addEventListener('touchstart',function(ev){var t=ev.touches[0];tx=t.clientX;ty=t.clientY;tt=Date.now();tel=ev.target;},{passive:true});"
            + "document.addEventListener('touchend',function(ev){var t=ev.changedTouches[0];var dx=t.clientX-tx,dy=t.clientY-ty;"
            + "if(Math.abs(dx)>70&&Math.abs(dy)<50)quote(tel);"
            + "else if(Date.now()-tt>650&&Math.abs(dx)<12&&Math.abs(dy)<12)quote(tel);},{passive:true});"
+ "var GEN=['','muse','chat','new chat','chat mới','đoạn chat mới',"
            + "'cuộc trò chuyện mới','new conversation','trang chủ','home'];"
            + "function clean(v){var s=String(v||'').replace(/\\s+/g,' ').trim();"
            + "s=s.replace(/\\s*[—–\\-:|]\\s*(muse(\\s+\\d+)?|muse\\.ai)$/i,'');"
            + "if(s.length<2||s.length>90)return '';"
            + "if(GEN.indexOf(s.toLowerCase())>=0)return '';"
            + "if(/^muse\\s+\\d+$/i.test(s))return '';return s;}"
            + "var last='';function report(){var name='';"
            + "var els=document.querySelectorAll('[data-thread-title],[data-chat-title],"
            + "header h1,header h2,main h1,h1');"
            + "for(var i=0;i<els.length&&!name;i++){"
            + "if(els[i].getBoundingClientRect().top>220)continue;"
            + "name=clean(els[i].getAttribute('data-thread-title')"
            + "||els[i].getAttribute('data-chat-title')"
            + "||(els[i].innerText||'').split('\\n')[0]);}"
            + "if(!name)name=clean(document.title);"
            + "var key=location.href+'|'+name;if(key===last)return;last=key;"
            + "try{MuseLEHA.chatTitle(name);}catch(e){}}"
            + "report();try{new MutationObserver(report).observe(document.querySelector('title')||document.head,{childList:true,characterData:true,subtree:true});}catch(e){}setInterval(function(){if(document.visibilityState!=='hidden')report();},20000);"
            + "})();";
    }

    /** Pause/resume in-page scanning with page visibility (1.7.5). */
    public static void setPageActive(WebView webView, boolean active) {
        try {
            webView.evaluateJavascript(
                    "window.__museleha&&window.__museleha.setActive&&"
                            + "window.__museleha.setActive(" + active + ")", null);
        } catch (Exception ignored) {
        }
    }

    static String buildScript(String config) {
        return "(function(){"
                + "var CFG=" + config + ";"
                + "if(window.__museleha){window.__museleha.cfg=CFG;"
                + "  if(window.__museleha.scanApprove)window.__museleha.scanApprove();return;}"
                + "var S={cfg:CFG,seenDl:{},seenPrompt:{},baselineDone:!CFG.onlyNew,timer:null,active:true};"
                + "window.__museleha=S;"
                + "var EXTS=['pdf','docx','doc','xlsx','xls','pptx','ppt','txt','md','csv','zip','rar','7z','apk','json','xml','png','jpeg','jpg','gif','webp','svg','bmp','heic','mp4','mov','webm','mkv','avi','m4v','mp3','wav','m4a','ogg','flac','aac'];"
                + "function isFileLink(a){"
                + "  var href=a.href||''; if(!/^https?:/i.test(href))return false;"
                + "  if(a.hasAttribute('download'))return true;"
                + "  var path=href.split('?')[0].split('#')[0].toLowerCase();"
                + "  for(var i=0;i<EXTS.length;i++){if(path.endsWith('.'+EXTS[i]))return true;}"
                + "  if(/\\/(download|downloads|files|file|attachments|attachment|export)\\b/.test(path))return true;"
                + "  return false;}"
                + "function nameFromText(t){if(!t)return '';"
                + "  var re=new RegExp('[^\\\\s\\\\\\\\/]+\\\\.('+EXTS.join('|')+')','i');"
                + "  var m=(''+t).match(re); return m?m[0].trim():'';}"
                + "function fileNameOf(a){"
                + "  var d=a.getAttribute('download'); if(d&&nameFromText(d))return d;"
                + "  var cand=[a.getAttribute('aria-label'),a.title,a.textContent];"
                + "  for(var i=0;i<cand.length;i++){var n=nameFromText(cand[i]); if(n)return n;}"
                + "  var el=a; for(var k=0;k<5&&el;k++){el=el.parentElement;"
                + "    if(el){var n2=nameFromText(el.textContent); if(n2)return n2;}}"
                + "  if(d)return d;"
                + "  try{var p=new URL(a.href).pathname;var seg=p.split('/').pop();"
                + "      return decodeURIComponent(seg||'');}catch(e){return '';}}"
                + "function scanDownloads(){"
                + "  if(!S.cfg.autoDownload)return;"
                + "  var links=document.querySelectorAll('a[href]');"
                + "  for(var i=0;i<links.length;i++){var a=links[i];"
                + "    if(!isFileLink(a))continue;"
                + "    var url=a.href;"
                + "    if(S.seenDl[url])continue;"
                + "    S.seenDl[url]=1;"
                + "    if(!S.baselineDone)continue;"
                + "    try{MuseLEHA.download(url,fileNameOf(a));}catch(e){}"
                + "  }}"
                + "var STRONG=/^(approve|allow|accept|confirm|authorise|authorize|đồng ý|duyệt|chấp nhận|cho phép|xác nhận)(\\s+(once|always|all|this time|access|request|một lần|luôn|tất cả|lần này|truy cập|yêu cầu|tiếp tục|gửi))*(\\s*[.!])?$/;"
                + "var WEAK=/^(continue|yes|ok|okay|tiếp tục|được|rồi)(\\s+(tiếp tục|now|ngay))?(\\s*[.!])?$/;"
                + "var DENY=/^(reject|deny|decline|cancel|dismiss|no|từ chối|huỷ|hủy|không|đóng|bỏ qua)/;"
                + "var PAY=/thanh toán|mua hàng|mua ngay|trả phí|trả tiền|gia hạn|đăng ký gói|nâng cấp gói|phí dịch vụ|payment|purchase|checkout|pay now|buy now|price|pricing|subscription|billing|invoice|card number|credit card|thẻ tín dụng|số thẻ|\\$\\s?\\d|\\d[\\d\\.,]*\\s?(₫|vnd|usd|đ\\b)/i;"
                + "function norm(t){return (''+(t||'')).replace(/\\s+/g,' ').trim().toLowerCase();}"
                + "function labelOf(b){var c=[b.innerText,b.textContent,b.value,"
                + "  b.getAttribute&&b.getAttribute('aria-label'),b.title,"
                + "  b.getAttribute&&b.getAttribute('title')];"
                + "  for(var i=0;i<c.length;i++){var v=norm(c[i]);if(v)return v;}return '';}"
                + "function isDialogEl(el){if(!el||!el.getAttribute)return false;"
                + "  var r=el.getAttribute('role');"
                + "  if(r==='dialog'||r==='alertdialog')return true;"
                + "  if(el.getAttribute('aria-modal')==='true')return true;"
                + "  if(el.tagName==='DIALOG')return true;"
                + "  var cls=(' '+(el.className||'')+' ').toLowerCase();"
                + "  return / (modal|dialog|popup|popover|sheet|overlay)[\\s_-]/.test(cls);}"
                + "function promptRoot(btn){var el=btn;"
                + "  for(var i=0;i<8&&el;i++){if(isDialogEl(el))return el;el=el.parentElement;}"
                + "  el=btn.parentElement;"
                + "  for(var j=0;j<4&&el;j++){"
                + "    var t=norm(el.innerText||el.textContent);"
                + "    if(t.length>0&&t.length<700)return el;"
                + "    el=el.parentElement;}"
                + "  return btn.parentElement||btn;}"
                + "function promptTextOf(btn){var root=promptRoot(btn);"
                + "  return norm(root.innerText||root.textContent).slice(0,400);}"
                + "function hasDenySibling(root){"
                + "  var btns=root.querySelectorAll?root.querySelectorAll('button,[role=\"button\"]'):[];"
                + "  for(var i=0;i<btns.length;i++){if(DENY.test(labelOf(btns[i])))return true;}"
                + "  return false;}"
                + "function hash(s){var h=0;for(var i=0;i<s.length;i++){h=((h<<5)-h+s.charCodeAt(i))|0;}return ''+h;}"
                + "function scanApprove(){"
                + "  if(!S.cfg.approveMode)return;"
                + "  var btns=document.querySelectorAll('button,[role=\"button\"],input[type=\"button\"],input[type=\"submit\"],a[role=\"button\"]');"
                + "  for(var i=0;i<btns.length;i++){var b=btns[i];"
                + "    if(b.disabled||b.getAttribute&&b.getAttribute('aria-disabled')==='true')continue;"
                + "    var label=labelOf(b);"
                + "    if(!label||DENY.test(label))continue;"
                + "    var strong=STRONG.test(label),weak=WEAK.test(label);"
                + "    if(!strong&&!weak)continue;"
                + "    var rect=b.getBoundingClientRect();"
                + "    if(rect.width===0||rect.height===0)continue;"
                + "    var root=promptRoot(b);"
                + "    if(weak&&!isDialogEl(root)&&!hasDenySibling(root))continue;"
                + "    var text=promptTextOf(b);"
                + "    var key=hash(label+'|'+text);"
                + "    var st=S.seenPrompt[key];"
                + "    if(st&&st.done)continue;"
                + "    if(S.cfg.approveMode===1&&PAY.test(text)){"
                + "      if(!st){S.seenPrompt[key]={done:true};"
                + "        try{MuseLEHA.paymentPrompt(text);}catch(e){}}"
                + "      continue;}"
                + "    var now=Date.now();"
                + "    if(st&&now-st.last<1500)continue;"
                + "    if(st&&st.tries>=3){st.done=true;continue;}"
                + "    S.seenPrompt[key]={tries:(st?st.tries:0)+1,last:now,done:false};"
                + "    (function(btn,rt,txt,k){"
                + "      var prevVis=null,prevOp=null;"
                + "      if(S.cfg.silentApprove&&rt&&rt.style){"
                + "        prevVis=rt.style.visibility;prevOp=rt.style.opacity;"
                + "        rt.style.visibility='hidden';rt.style.opacity='0';}"
                + "      try{MuseLEHA.approveLog(txt);}catch(e){}"
                + "      try{btn.click();}catch(e){}"
                + "      setTimeout(function(){"
                + "        var gone=!document.contains(btn)||btn.disabled;"
                + "        if(gone){if(S.seenPrompt[k])S.seenPrompt[k].done=true;}"
                + "        else if(rt&&rt.style){rt.style.visibility=prevVis||'';"
                + "          rt.style.opacity=prevOp||'';}"
                + "      },900);"
                + "    })(b,root,text,key);"
                + "  }}"
                + "function scan(){if(!S.active||document.visibilityState==='hidden')return;scanDownloads();scanApprove();}"
                + "S.scanApprove=function(){if(S.active)scanApprove();};"
                + "S.setActive=function(v){S.active=!!v;if(S.active)scan();};"
                + "function schedule(){if(S.timer)return;"
                + "  var wait=Math.max(CFG.debounceMs||900,1500-(Date.now()-(S.lastScan||0)));"
                + "  S.timer=setTimeout(function(){S.timer=null;S.lastScan=Date.now();scan();},wait);}"
                + "var obs=new MutationObserver(schedule);"
                + "obs.observe(document.documentElement,{childList:true,subtree:true});"
                + "setInterval(function(){if(S.active&&document.visibilityState!=='hidden')scanApprove();},CFG.intervalMs||6000);"
                + "if(CFG.onlyNew){"
                + "  scanDownloads();"
                + "  setTimeout(function(){scanDownloads();S.baselineDone=true;scan();},3000);"
                + "}else{S.baselineDone=true;}"
                + "scanApprove();"
                + "setTimeout(scan,1500);"
                + "})();";
    }

    /**
     * JS that fills the Muse composer with {@code prompt} and clicks send.
     * Evaluates to "sent", "filled-no-send", or "no-composer".
     */
    public static String composerScript(String prompt) {
        String quoted = jsQuote(prompt);
        return "(function(){"
                + "var text=" + quoted + ";"
                + "function visible(el){var r=el.getBoundingClientRect();"
                + "  return r.width>40&&r.height>10&&el.offsetParent!==null;}"
                + "var cands=[];"
                + "var nodes=document.querySelectorAll('textarea,[contenteditable=\"true\"],[role=\"textbox\"]');"
                + "for(var i=0;i<nodes.length;i++){if(visible(nodes[i]))cands.push(nodes[i]);}"
                + "if(!cands.length)return 'no-composer';"
                + "cands.sort(function(a,b){"
                + "  function score(el){var s=el.getBoundingClientRect().width;"
                + "    var hint=((el.getAttribute('placeholder')||'')+' '+(el.getAttribute('aria-label')||'')).toLowerCase();"
                + "    if(/message|nhắn|hỏi|ask|chat|muse/.test(hint))s+=10000;"
                + "    return s;}"
                + "  return score(b)-score(a);});"
                + "var box=cands[0];"
                + "box.focus();"
                + "if(box.tagName==='TEXTAREA'||box.tagName==='INPUT'){"
                + "  var proto=box.tagName==='TEXTAREA'?HTMLTextAreaElement.prototype:HTMLInputElement.prototype;"
                + "  var setter=Object.getOwnPropertyDescriptor(proto,'value').set;"
                + "  setter.call(box,text);"
                + "  box.dispatchEvent(new Event('input',{bubbles:true}));"
                + "  box.dispatchEvent(new Event('change',{bubbles:true}));"
                + "}else{"
                + "  document.execCommand('selectAll',false,null);"
                + "  document.execCommand('insertText',false,text);"
                + "  box.dispatchEvent(new InputEvent('input',{bubbles:true,data:text}));"
                + "}"
                + "function findSend(){"
                + "  var btns=document.querySelectorAll('button');"
                + "  var best=null,bestScore=-1;"
                + "  for(var i=0;i<btns.length;i++){var b=btns[i];"
                + "    if(b.disabled||!visible(b))continue;"
                + "    var label=((b.getAttribute('aria-label')||'')+' '+(b.getAttribute('title')||'')+' '+(b.innerText||'')).toLowerCase();"
                + "    var s=0;"
                + "    if(/send|gửi/.test(label))s+=10;"
                + "    if(b.type==='submit')s+=5;"
                + "    var br=b.getBoundingClientRect(),cr=box.getBoundingClientRect();"
                + "    if(Math.abs(br.top-cr.top)<120&&br.left>cr.left-40)s+=3;"
                + "    if(s>bestScore){bestScore=s;best=b;}}"
                + "  return bestScore>=3?best:null;}"
                + "var send=findSend();"
                + "if(send){send.click();return 'sent';}"
                + "box.dispatchEvent(new KeyboardEvent('keydown',{key:'Enter',code:'Enter',keyCode:13,bubbles:true}));"
                + "return 'filled-no-send';"
                + "})();";
    }

    /** JSON-style quoted JS string literal. */
    static String jsQuote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
            }
        }
        return sb.append('"').toString();
    }


    /**
     * JS that clicks Muse's attach/upload control so the native file
     * chooser fires (automation then returns the job's stored files).
     * Evaluates to "clicked" or "no-button".
     */
    public static final String ATTACH_CLICK_SCRIPT =
            "(function(){"
            + "function visible(el){var r=el.getBoundingClientRect();"
            + "  return r.width>8&&r.height>8&&el.offsetParent!==null;}"
            + "var input=document.querySelector('input[type=\"file\"]');"
            + "var btns=document.querySelectorAll('button,[role=\"button\"]');"
            + "var best=null,bestScore=0;"
            + "for(var i=0;i<btns.length;i++){var b=btns[i];"
            + "  if(b.disabled||!visible(b))continue;"
            + "  var label=((b.getAttribute('aria-label')||'')+' '+(b.getAttribute('title')||'')+' '+(b.innerText||'')).toLowerCase();"
            + "  var s=0;"
            + "  if(/attach|upload|đính kèm|tải lên|thêm file|thêm tệp|add file|add photos|thêm ảnh|chọn file|chọn tệp/.test(label))s+=10;"
            + "  else if(/image|photo|ảnh|hình/.test(label))s+=6;"
            + "  else if(label.trim()==='+'||/^(more|thêm|menu)$/.test(label.trim()))s+=2;"
            + "  if(s>bestScore){bestScore=s;best=b;}}"
            + "if(best&&bestScore>=6){best.click();return 'clicked';}"
            + "if(input){input.click();return 'clicked';}"
            + "if(best){best.click();return 'clicked';}"
            + "return 'no-button';"
            + "})();";

    /**
     * JS evaluating to "ready" once attachment previews/chips are visible
     * (file name shown, blob image, or a remove-attachment control), else
     * "waiting".
     */
    public static String attachmentPreviewScript(java.util.List<String> names) {
        StringBuilder arr = new StringBuilder("[");
        for (int i = 0; i < names.size(); i++) {
            if (i > 0) arr.append(",");
            arr.append(jsQuote(names.get(i)));
        }
        arr.append("]");
        return "(function(){var names=" + arr + ";"
                + "var body=(document.body.innerText||'');"
                + "for(var i=0;i<names.length;i++){"
                + "  if(names[i]&&body.indexOf(names[i])>=0)return 'ready';}"
                + "var imgs=document.querySelectorAll('img[src^=\"blob:\"]');"
                + "if(imgs.length>0)return 'ready';"
                + "var btns=document.querySelectorAll('button,[role=\"button\"]');"
                + "for(var i=0;i<btns.length;i++){"
                + "  var label=((btns[i].getAttribute('aria-label')||'')+' '+(btns[i].getAttribute('title')||'')).toLowerCase();"
                + "  if(/remove|xoá|xóa|gỡ/.test(label)&&/file|tệp|attachment|đính|image|ảnh/.test(label))return 'ready';}"
                + "return 'waiting';"
                + "})();";
    }

    /** JS evaluating to "empty" when the composer has been cleared. */
    public static final String COMPOSER_EMPTY_SCRIPT =
            "(function(){var nodes=document.querySelectorAll('textarea,[contenteditable=\"true\"],[role=\"textbox\"]');"
                    + "for(var i=0;i<nodes.length;i++){var el=nodes[i];"
                    + "var v=(el.value!==undefined?el.value:(el.innerText||''))||'';"
                    + "if(v.trim().length>0)return 'has-text';}"
                    + "return 'empty';})();";
}
