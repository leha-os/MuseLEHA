package com.leha.museleha;

/**
 * Pure-Java holder for the manual-download tap intercept script.
 *
 * Root causes fixed (Drive APK link in Muse chat did nothing):
 * (a) Muse renders file links as cards/buttons wrapping the anchor, as
 *     data-href buttons, or as plain-text URLs — the old handler only
 *     looked for an anchor ancestor of the tapped node and missed all
 *     of those shapes;
 * (b) the page's own pointer/click handlers could open a dead Drive
 *     preview popup before a bubble-phase handler ran — we now act on
 *     a capture-phase pointerup tap (with scroll-movement guard) and
 *     suppress the following click, deduped so one tap = one download;
 * (c) when the native bridge was absent the old handler still called
 *     preventDefault, swallowing the tap — now an unhandled tap falls
 *     through to native navigation / DownloadListener handling;
 * (d) blob:/data: payloads are streamed to native in base64 chunks
 *     (Android WebView cannot download them itself).
 * Manual taps always download, regardless of the auto-download toggle.
 * Kept Android-free so a Node harness can exercise it.
 */
public final class DownloadScript {
    private DownloadScript() {}

    public static String script() {
        return "(function(){"
            + "if(window.__muselehaDl)return;window.__muselehaDl=1;"
            + "var EXTS=['pdf','docx','doc','xlsx','xls','pptx','ppt','txt','md','csv','zip','rar','7z','tar','gz','apk','json','xml','png','jpeg','jpg','gif','webp','svg','bmp','heic','mp4','mov','webm','mkv','avi','m4v','mp3','wav','m4a','ogg','flac','aac','epub','exe','msi','pkg','deb','rpm','bz2','xz','xapk','mobi','azw3','psd','ai','sketch','fig','blend','dwg','dxf','stl','obj','db','sqlite','img','woff','woff2','ttf','otf','avif','tiff','opus'];"
            + "function extOf(s){var m=/\\.([a-z0-9]{1,10})(?:[?#]|$)/i.exec(s||'');return m?m[1].toLowerCase():'';}"
            + "function isDriveFile(href){return !!href&&/(drive\\.google\\.com\\/(file\\/d\\/|open\\?[^#]*\\bid=|uc\\?[^#]*\\bid=)|docs\\.google\\.com\\/[^/]+\\/d\\/|drive\\.usercontent\\.google\\.com\\/download\\?[^#]*\\bid=)/i.test(href)&&href.indexOf('/folders/')<0;}"
            + "function onDrive(){return /(^|\\.)(drive|docs)\\.google\\.com$/i.test(location.hostname);}"
            + "function abs(href){try{return new URL(href,location.href).href;}catch(e){return href||'';}}"
            + "function stripUrls(t){return (''+(t||'')).replace(/https?:\\/\\/\\S+/gi,' ');}"
            + "function allNames(t){var re=new RegExp('[^\\\\s\\\\\\\\/]+\\\\.('+EXTS.join('|')+')','gi');"
            + " var out=[],m,s=stripUrls(t);while((m=re.exec(s))){var n=m[0].trim();"
            + " if(out.indexOf(n)<0)out.push(n);}return out;}"
            + "function nameFromText(t){var n=allNames(t);return n.length?n[0]:'';}"
            // Only trust an ancestor's text when it names exactly one
            // file; a message with several files must not rename the
            // tapped one after its neighbour.
            + "function soleName(t){var n=allNames(t);return n.length===1?n[0]:'';}"
            + "function driveName(){var n=nameFromText(document.title);if(n)return n;"
            + " var els=document.querySelectorAll?document.querySelectorAll('[title],[aria-label]'):[];"
            + " for(var i=0;i<els.length;i++){var t=els[i].getAttribute('title')||els[i].getAttribute('aria-label')||'';"
            + " var m=soleName(t);if(m)return m;}"
            + " return soleName(document.body?document.body.innerText.substring(0,2000):'');}"
            + "function isFileHref(href,dl){if(!href)return false;"
            + " if(isDriveFile(href))return true;"
            + " if(/^(blob:|data:)/i.test(href))return true;"
            + " if(dl!==null&&dl!==undefined)return true;"
            + " if(!/^https?:/i.test(href))return false;"
            + " var path=href.split('?')[0].split('#')[0].toLowerCase();"
            + " if(EXTS.indexOf(extOf(path))>=0)return true;"
            + " if(/\\/(download|downloads|attachments?|export)(\\/|$)/.test(path))return true;"
            + " if(/[?&](download|dl|attachment)=/i.test(href)||href.indexOf('export=download')>=0)return true;"
            + " if(path.indexOf('/files/')>=0&&path.split('/').pop().indexOf('.')>=0)return true;"
            + " return false;}"
            + "function fileNameOf(a){var d=a.getAttribute?a.getAttribute('download'):null;"
            + " if(d&&nameFromText(d))return d;"
            + " var cand=[a.getAttribute&&a.getAttribute('aria-label'),a.title,a.textContent];"
            + " for(var i=0;i<cand.length;i++){var n=soleName(cand[i])||nameFromText(cand[i]);if(n)return n;}"
            + " var el=a;for(var k=0;k<5&&el;k++){el=el.parentElement;"
            + "  if(el){var n2=soleName(el.textContent);if(n2)return n2;}}"
            + " if(d)return d;"
            + " try{var seg=new URL(a.href).pathname.split('/').pop();"
            + "  var dec=decodeURIComponent(seg||'');"
            + "  return EXTS.indexOf(extOf(dec))>=0?dec:'';}catch(e){return '';}}"
            + "function bridgeOk(){return typeof MuseLEHA!=='undefined'"
            + " &&MuseLEHA&&typeof MuseLEHA.manualDownload==='function';}"
            + "var seq=0,lastKey='',lastAt=0;"
            + "function streamBlob(url,name){var id='b'+(++seq)+'_'+Date.now();"
            + " fetch(url).then(function(r){return r.blob();}).then(function(blob){"
            + "  try{MuseLEHA.blobStart(id,name||'',blob.type||'',url);}catch(e){}"
            + "  var CH=512*1024,off=0;"
            + "  function next(){if(off>=blob.size){"
            + "    try{MuseLEHA.blobEnd(id);}catch(e){}return;}"
            + "   var slice=blob.slice(off,off+CH);off+=CH;"
            + "   var fr=new FileReader();"
            + "   fr.onload=function(){var s=''+fr.result;"
            + "    var comma=s.indexOf(',');"
            + "    try{MuseLEHA.blobChunk(id,comma>=0?s.substring(comma+1):s);}catch(e){}"
            + "    next();};"
            + "   fr.onerror=function(){try{MuseLEHA.blobError(id,'Không đọc được tệp trong trang',url,name||'');}catch(e){}};"
            + "   fr.readAsDataURL(slice);}"
            + "  next();"
            + " }).catch(function(e){try{MuseLEHA.blobError(id,'Không lấy được tệp: '+e,url,name||'');}catch(x){}});}"
            // Returns true only when native actually took the download;
            // false lets the tap fall through to native URL handling.
            + "function handle(href,name){"
            + " if(!href||!bridgeOk())return false;"
            + " var key=href+'|'+(name||'');var now=Date.now();"
            + " if(key===lastKey&&now-lastAt<1500)return true;"
            + " lastKey=key;lastAt=now;"
            + " if(/^(blob:|data:)/i.test(href)){streamBlob(href,name);return true;}"
            + " try{MuseLEHA.manualDownload(href,name||'',location.href);}catch(e){lastKey='';return false;}"
            + " return true;}"
            + "window.__muselehaDlHandle=handle;"
            + "window.__muselehaDlIsFile=isFileHref;"
            + "function labelOf(el){return ((el.getAttribute&&el.getAttribute('aria-label'))"
            + " ||el.title||el.textContent||'').trim();}"
            + "var DL_LABEL=/(download|tải xuống|tai xuong|tải về|tai ve)/i;"
            + "function hrefOf(el){if(!el||!el.getAttribute)return '';"
            + " var h=el.href||el.getAttribute('href')||el.getAttribute('data-href')"
            + " ||el.getAttribute('data-url')||el.getAttribute('data-download-url')||'';"
            + " return h?abs(h):'';}"
            + "function driveUrlInText(t){var m=/https?:\\/\\/(?:drive\\.google\\.com\\/(?:file\\/d\\/[A-Za-z0-9_-]+|open\\?[^\\s]*\\bid=[A-Za-z0-9_-]+|uc\\?[^\\s]*\\bid=[A-Za-z0-9_-]+)|docs\\.google\\.com\\/[^/\\s]+\\/d\\/[A-Za-z0-9_-]+|drive\\.usercontent\\.google\\.com\\/download\\?[^\\s]*\\bid=[A-Za-z0-9_-]+)[^\\s\"'<>)]*/i.exec(t||'');"
            + " return m?m[0].replace(/[.,;]+$/,''):'';}"
            + "function fileUrlInText(t){var m=/https?:\\/\\/[^\\s\"'<>)]+\\.(?:pdf|docx?|xlsx?|pptx?|zip|rar|7z|apk|exe|msi|dmg|iso|epub|csv|txt|md|json|png|jpe?g|gif|webp|mp4|mov|mp3|wav)(?:[?#][^\\s\"'<>)]*)?/i.exec(t||'');"
            + " return m?m[0].replace(/[.,;]+$/,''):'';}"
            + "function inComposer(el){var n=el;for(var i=0;i<6&&n;i++){"
            + " if(n.tagName==='TEXTAREA'||n.tagName==='INPUT'"
            + " ||(n.getAttribute&&n.getAttribute('contenteditable')==='true'))return true;"
            + " n=n.parentElement;}return false;}"
            // Resolve a tap to {href,name} across every shape Muse/Drive
            // render: anchor, card/button wrapping an anchor, data-href
            // button, download button beside a file link, Drive preview
            // download button, and plain-text Drive URLs in a message.
            + "function candidateFrom(path){"
            + " var interactive=null;"
            + " for(var i=0;i<path.length;i++){var el=path[i];"
            + "  if(!el||!el.tagName)continue;"
            + "  if(inComposer(el))return null;"
            + "  var role=el.getAttribute&&el.getAttribute('role');"
            + "  var isBtn=el.tagName==='BUTTON'||role==='button';"
            + "  if(isBtn&&!interactive)interactive=el;"
            + "  var href=hrefOf(el);"
            + "  var dl=el.getAttribute?el.getAttribute('download'):null;"
            + "  if(href&&isFileHref(href,dl)){"
            + "   var nm=isDriveFile(href)?(soleName(labelOf(el))||fileNameOf(el)):fileNameOf(el);"
            + "   return {href:href,name:nm};}"
            + "  if(el.querySelector){"
            + "   var inner=el.querySelector('a[href]');"
            + "   if(inner){var ih=hrefOf(inner);"
            + "    var idl=inner.getAttribute?inner.getAttribute('download'):null;"
            + "    if(ih&&isFileHref(ih,idl)&&(isBtn||el.tagName==='A'"
            + "     ||(labelOf(el).length<=80&&DL_LABEL.test(labelOf(el))))"
            + "     )"
            + "     return {href:ih,name:soleName(labelOf(el))||fileNameOf(inner)};}}"
            + " }"
            + " var btn=interactive;"
            + " if(btn&&DL_LABEL.test(labelOf(btn))){"
            + "  if(onDrive()&&isDriveFile(location.href))"
            + "   return {href:location.href,name:driveName()};"
            + "  var up=btn;"
            + "  for(var k=0;k<6&&up;k++){up=up.parentElement;"
            + "   if(up&&up.querySelector){var links=up.querySelectorAll"
            + "    ?up.querySelectorAll('a[href]'):[];"
            + "    for(var j=0;j<links.length;j++){var lh=hrefOf(links[j]);"
            + "     var ldl=links[j].getAttribute?links[j].getAttribute('download'):null;"
            + "     if(lh&&isFileHref(lh,ldl))"
            + "      return {href:lh,name:soleName(up.textContent)||fileNameOf(links[j])};}"
            + "    var du=driveUrlInText(up.textContent);"
            + "    if(du)return {href:du,name:soleName(up.textContent)};}}"
            + "  if(onDrive())return {href:location.href,name:driveName()};"
            + " }"
            + " for(var p=0;p<path.length&&p<3;p++){var node=path[p];"
            + "  if(!node||!node.tagName)continue;"
            + "  var text=node.textContent||'';"
            + "  if(text.length>1200)continue;"
            + "  var found=driveUrlInText(text)||fileUrlInText(text);"
            + "  if(found&&!onDrive()&&(interactive||text.length<=600))"
            + "   return {href:found,name:soleName(text)};}"
            + " return null;}"
            + "function pathOf(ev){"
            + " if(ev.composedPath){try{var p=ev.composedPath();"
            + "  if(p&&p.length)return p;}catch(e){}}"
            + " var out=[],el=ev.target;"
            + " while(el&&out.length<12){out.push(el);el=el.parentElement;}"
            + " return out;}"
            + "function act(ev){"
            + " try{var sel=window.getSelection&&window.getSelection();"
            + "  if(sel&&(''+sel).trim())return false;}catch(e){}"
            + " var c=candidateFrom(pathOf(ev));"
            + " if(!c)return false;"
            + " if(!handle(c.href,c.name))return false;"
            + " ev.preventDefault();ev.stopPropagation();"
            + " if(ev.stopImmediatePropagation)ev.stopImmediatePropagation();"
            + " return true;}"
            // Capture-phase click: beats the page's bubble handlers.
            + "document.addEventListener('click',function(ev){act(ev);},true);"
            // Pointer tap: act before click handlers that open a preview
            // popup; a scroll (movement / long press) never downloads.
            + "var down=null;"
            + "document.addEventListener('pointerdown',function(ev){"
            + " down={x:ev.clientX,y:ev.clientY,t:Date.now()};},true);"
            + "document.addEventListener('pointercancel',function(){down=null;},true);"
            + "document.addEventListener('pointerup',function(ev){"
            + " if(!down)return;var d=down;down=null;"
            + " if(Date.now()-d.t>800)return;"
            + " var dx=ev.clientX-d.x,dy=ev.clientY-d.y;"
            + " if(dx*dx+dy*dy>144)return;"
            + " act(ev);},true);"
            // Drive confirm/download forms submitted in-page.
            + "document.addEventListener('submit',function(ev){"
            + " var f=ev.target;if(!f)return;"
            + " var action=abs(f.action||(f.getAttribute&&f.getAttribute('action'))||'');"
            + " if(action&&isFileHref(action,null)&&handle(action,driveName())){"
            + "  ev.preventDefault();ev.stopPropagation();}},true);"
            // Programmatic a.click() (dynamic download anchors, blob files).
            + "var origClick=HTMLAnchorElement.prototype.click;"
            + "HTMLAnchorElement.prototype.click=function(){"
            + " var dl=this.getAttribute?this.getAttribute('download'):null;"
            + " if(this.href&&isFileHref(this.href,dl)"
            + "  &&handle(this.href,fileNameOf(this)))return;"
            + " return origClick.apply(this,arguments);};"
            // window.open to a file: download instead of a dead popup.
            + "var origOpen=window.open;"
            + "window.open=function(url){"
            + " if(url){var u=abs(''+url);"
            + "  if(isFileHref(u,null)){"
            + "   var nm='';try{var seg=decodeURIComponent(u.split('?')[0].split('/').pop());"
            + "    if(EXTS.indexOf(extOf(seg))>=0)nm=seg;}catch(e){}"
            + "   if(handle(u,nm))return null;}}"
            + " return origOpen.apply(window,arguments);};"
            + "})();";
    }
}
