package com.leha.museleha;

/**
 * Pure-Java holder for the manual-download click intercept script (1.7.3).
 * Root cause fixed: attachment/file taps in Muse chat did nothing because
 * (a) links open a new window (target=_blank / window.open) while the
 * WebView had multiple windows disabled, and (b) many files are delivered
 * as blob:/data: URLs created in-page, which Android WebView cannot
 * download at all. This script captures those taps and hands them to the
 * native bridge; blob/data payloads are streamed to native in base64
 * chunks. Manual taps always download, regardless of the auto-download
 * toggle. Kept Android-free so a Node harness can exercise it.
 */
public final class DownloadScript {
    private DownloadScript() {}

    public static String script() {
        return "(function(){"
            + "if(window.__muselehaDl)return;window.__muselehaDl=1;"
            + "var EXTS=['pdf','docx','doc','xlsx','xls','pptx','ppt','txt','md','csv','zip','rar','7z','tar','gz','apk','json','xml','png','jpeg','jpg','gif','webp','svg','bmp','heic','mp4','mov','webm','mkv','avi','m4v','mp3','wav','m4a','ogg','flac','aac','epub','exe'];"
            + "function extOf(s){var m=/\\.([a-z0-9]{1,10})(?:[?#]|$)/i.exec(s||'');return m?m[1].toLowerCase():'';}"
            + "function isDriveFile(href){return !!href&&/(drive\\.google\\.com\\/(file\\/d\\/|open\\?[^#]*\\bid=|uc\\?[^#]*\\bid=)|docs\\.google\\.com\\/[^/]+\\/d\\/|drive\\.usercontent\\.google\\.com\\/download\\?[^#]*\\bid=)/i.test(href)&&href.indexOf('/folders/')<0;}"
            + "function onDrive(){return /(^|\\.)(drive|docs)\\.google\\.com$/i.test(location.hostname);}"
            + "function driveName(){var n=nameFromText(document.title);if(n)return n;"
            + " var els=document.querySelectorAll('[title],[aria-label]');"
            + " for(var i=0;i<els.length;i++){var t=els[i].getAttribute('title')||els[i].getAttribute('aria-label')||'';"
            + " var m=nameFromText(t);if(m)return m;}"
            + " return nameFromText(document.body?document.body.innerText.substring(0,2000):'');}"
            + "function isFileHref(href,dl){if(!href)return false;"
            + " if(isDriveFile(href))return true;"
            + " if(/^(blob:|data:)/i.test(href))return true;"
            + " if(dl!==null&&dl!==undefined)return true;"
            + " if(!/^https?:/i.test(href))return false;"
            + " var path=href.split('?')[0].split('#')[0].toLowerCase();"
            + " if(EXTS.indexOf(extOf(path))>=0)return true;"
            + " if(/\\/(download|downloads|attachments?|export)(\\/|$)/.test(path))return true;"
            + " if(path.indexOf('/files/')>=0&&path.split('/').pop().indexOf('.')>=0)return true;"
            + " return false;}"
            + "function nameFromText(t){if(!t)return '';"
            + " var re=new RegExp('[^\\\\s\\\\\\\\/]+\\\\.('+EXTS.join('|')+')','i');"
            + " var m=(''+t).match(re);return m?m[0].trim():'';}"
            + "function fileNameOf(a){var d=a.getAttribute?a.getAttribute('download'):null;"
            + " if(d&&nameFromText(d))return d;"
            + " var cand=[a.getAttribute&&a.getAttribute('aria-label'),a.title,a.textContent];"
            + " for(var i=0;i<cand.length;i++){var n=nameFromText(cand[i]);if(n)return n;}"
            + " var el=a;for(var k=0;k<5&&el;k++){el=el.parentElement;"
            + "  if(el){var n2=nameFromText(el.textContent);if(n2)return n2;}}"
            + " if(d)return d;"
            + " try{var seg=new URL(a.href).pathname.split('/').pop();"
            + "  return decodeURIComponent(seg||'');}catch(e){return '';}}"
            + "var seq=0;"
            + "function streamBlob(url,name){var id='b'+(++seq)+'_'+Date.now();"
            + " fetch(url).then(function(r){return r.blob();}).then(function(blob){"
            + "  try{MuseLEHA.blobStart(id,name||'',blob.type||'');}catch(e){}"
            + "  var CH=192*1024,off=0;"
            + "  function next(){if(off>=blob.size){"
            + "    try{MuseLEHA.blobEnd(id);}catch(e){}return;}"
            + "   var slice=blob.slice(off,off+CH);off+=CH;"
            + "   var fr=new FileReader();"
            + "   fr.onload=function(){var s=''+fr.result;"
            + "    var comma=s.indexOf(',');"
            + "    try{MuseLEHA.blobChunk(id,comma>=0?s.substring(comma+1):s);}catch(e){}"
            + "    next();};"
            + "   fr.onerror=function(){try{MuseLEHA.blobError(id,'Không đọc được tệp trong trang');}catch(e){}};"
            + "   fr.readAsDataURL(slice);}"
            + "  next();"
            + " }).catch(function(e){try{MuseLEHA.blobError(id,'Không lấy được tệp: '+e);}catch(x){}});}"
            + "function handle(href,name){"
            + " if(/^(blob:|data:)/i.test(href)){streamBlob(href,name);return true;}"
            + " try{MuseLEHA.manualDownload(href,name||'');}catch(e){}"
            + " return true;}"
            + "window.__muselehaDlHandle=handle;"
            + "window.__muselehaDlIsFile=isFileHref;"
            // Capture real taps on file/attachment anchors (incl. _blank).
            + "document.addEventListener('click',function(ev){"
            + " var el=ev.target&&ev.target.closest?ev.target.closest('a[href],button,[role=button]'):null;"
            + " if(!el)return;"
            + " var a=el.tagName==='A'?el:(el.closest?el.closest('a[href]'):null);"
            + " var href=a?a.href:'';"
            + " var label=((el.getAttribute&&el.getAttribute('aria-label'))||el.title||el.textContent||'').trim();"
            + " var driveBtn=onDrive()&&isDriveFile(location.href)"
            + " &&/(download|tải xuống|tai xuong)/i.test(label);"
            + " if(driveBtn){ev.preventDefault();ev.stopPropagation();ev.stopImmediatePropagation&&ev.stopImmediatePropagation();"
            + "  handle(isDriveFile(href)?href:location.href,driveName());return;}"
            + " if(!a)return;"
            + " if(onDrive()&&isDriveFile(href)&&!/(download|tải xuống)/i.test(label)"
            + " &&href.indexOf('export=download')<0&&href.indexOf('usercontent')<0)return;"
            + " var dl=a.getAttribute('download');"
            + " if(!isFileHref(a.href,dl))return;"
            + " ev.preventDefault();ev.stopPropagation();"
            + " handle(a.href,isDriveFile(a.href)?(nameFromText(label)||fileNameOf(a)):fileNameOf(a));"
            + "},true);"
            // Programmatic a.click() (dynamic download anchors, blob files).
            + "var origClick=HTMLAnchorElement.prototype.click;"
            + "HTMLAnchorElement.prototype.click=function(){"
            + " var dl=this.getAttribute?this.getAttribute('download'):null;"
            + " if(this.href&&isFileHref(this.href,dl)){"
            + "  handle(this.href,fileNameOf(this));return;}"
            + " return origClick.apply(this,arguments);};"
            // window.open to a file: download instead of a dead popup.
            + "var origOpen=window.open;"
            + "window.open=function(url){"
            + " if(url&&isFileHref(''+url,null)){"
            + "  var nm='';try{nm=decodeURIComponent((''+url).split('?')[0].split('/').pop());}catch(e){}"
            + "  handle(''+url,nm);return null;}"
            + " return origOpen.apply(window,arguments);};"
            + "})();";
    }
}
