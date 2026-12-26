package com.leha.museleha;

/**
 * "Chỉnh sửa trang" playful page editor (1.9.15): tap text to
 * edit inline, recolour text/background, hide/move elements, add
 * text/sticker/emoji overlays, undo/reset. LOCAL ONLY: the script
 * contains no network calls at all and edits live only in this
 * page copy — nothing is sent to any server; reloading restores
 * the original page. The script is injected ONLY when the user
 * opens the editor (perf guardrail: zero cost otherwise).
 * Desktop mirrors the identical script in page-editor.js.
 */
public final class PageEditor {
    private PageEditor() {}

    public static final String LABEL =
            "Chỉnh sửa trang · chỉ trên máy bạn, không gửi đi đâu";
    /** Script size budget (bytes, UTF-8) enforced by tests. */
    public static final int SCRIPT_BUDGET_BYTES = 24 * 1024;

    public static String script() {
        return SCRIPT;
    }

    public static int scriptBytes() {
        return SCRIPT.getBytes(java.nio.charset.StandardCharsets.UTF_8)
                .length;
    }

    /** Command call into the injected editor (arg JSON-escaped). */
    public static String command(String action, String arg) {
        String a = arg == null ? "" : arg
                .replace("\\", "\\\\").replace("'", "\\'")
                .replace("\n", "\\n").replace("\r", "");
        return "window.__muselehaEditor&&window.__muselehaEditor('"
                + action + "','" + a + "')";
    }

    private static final String SCRIPT = "(function(){"
+ "if(window.__muselehaEditor){window.__muselehaEditor('show','');return 'on';}"
+ "var mode='text',sel=null,undoStack=[],seq=0;"
+ "var COLORS=['#111827','#dc2626','#ea580c','#d97706','#16a34a',"
+ "'#0e7c86','#2563eb','#7c3aed','#db2777','#ffffff','#fef08a','#111111'];"
+ "var STICKERS=['😀','😂','🥳','😎','🤡','👑','🔥','💯','❤️','⭐','🎉','🍀'];"
+ "function snap(){try{var h=document.body.innerHTML;"
+ "if(h.length>2000000)return;undoStack.push(h);"
+ "if(undoStack.length>10)undoStack.shift();}catch(e){}}"
+ "var original='';try{original=document.body.innerHTML;}catch(e){}"
+ "var bar=document.createElement('div');bar.id='museleha-editor-bar';"
+ "bar.style.cssText='position:fixed;left:8px;right:8px;bottom:8px;"
+ "z-index:2147483647;background:#111827;color:#f9fafb;border-radius:14px;"
+ "padding:8px;font:13px/1.35 system-ui,sans-serif;"
+ "box-shadow:0 8px 28px rgba(0,0,0,.35)';"
+ "function btn(label,fn){var b=document.createElement('button');"
+ "b.textContent=label;b.style.cssText='margin:2px;padding:7px 10px;"
+ "border:1px solid #374151;border-radius:999px;background:#1f2937;"
+ "color:#f9fafb;font:600 12px system-ui,sans-serif';"
+ "b.onclick=function(e){e.stopPropagation();fn(b);};bar.appendChild(b);"
+ "return b;}"
+ "var title=document.createElement('div');"
+ "title.textContent='Chỉnh sửa trang · chỉ trên máy bạn, không gửi đi đâu';"
+ "title.style.cssText='font-weight:700;margin:0 2px 6px';"
+ "bar.appendChild(title);"
+ "var modes={};"
+ "[['text','Sửa chữ'],['color','Màu chữ'],['bg','Màu nền'],"
+ "['hide','Ẩn'],['move','Di chuyển']].forEach(function(m){"
+ "modes[m[0]]=btn(m[1],function(){mode=m[0];paint();});});"
+ "function paint(){Object.keys(modes).forEach(function(k){"
+ "modes[k].style.background=k===mode?'#0e7c86':'#1f2937';});}"
+ "var palette=document.createElement('div');"
+ "COLORS.forEach(function(c){var s=document.createElement('button');"
+ "s.style.cssText='width:26px;height:26px;margin:2px;border-radius:50%;"
+ "border:2px solid #4b5563;background:'+c;"
+ "s.onclick=function(e){e.stopPropagation();applyColor(c);};"
+ "palette.appendChild(s);});bar.appendChild(palette);"
+ "var stickers=document.createElement('div');"
+ "STICKERS.forEach(function(st){var s=document.createElement('button');"
+ "s.textContent=st;s.style.cssText='margin:2px;padding:4px 6px;"
+ "border:none;background:transparent;font-size:20px';"
+ "s.onclick=function(e){e.stopPropagation();addOverlay(st,44);};"
+ "stickers.appendChild(s);});bar.appendChild(stickers);"
+ "btn('Thêm chữ',function(){var t=prompt('Chữ muốn thêm:','Ha ha!');"
+ "if(t)addOverlay(t,28);});"
+ "btn('Hoàn tác',function(){undo();});"
+ "btn('Đặt lại',function(){reset();});"
+ "btn('Chụp / chia sẻ',function(){"
+ "if(window.__muselehaEditorShot)window.__muselehaEditorShot();"
+ "else if(window.MuseLEHA&&window.MuseLEHA.editorScreenshot)"
+ "window.MuseLEHA.editorScreenshot();});"
+ "btn('Đóng',function(){close();});"
+ "document.documentElement.appendChild(bar);paint();"
+ "function editable(el){return el&&el!==bar&&!bar.contains(el)"
+ "&&el!==document.body&&el!==document.documentElement;}"
+ "function mark(el){if(sel)sel.style.outline='';sel=el;"
+ "if(sel)sel.style.outline='2px dashed #0e7c86';}"
+ "function applyColor(c){if(!sel)return;snap();"
+ "if(mode==='bg')sel.style.backgroundColor=c;"
+ "else sel.style.color=c;}"
+ "function addOverlay(text,size){snap();var d=document.createElement('div');"
+ "d.textContent=text;d.className='museleha-overlay';"
+ "d.style.cssText='position:fixed;left:40%;top:35%;z-index:2147483646;"
+ "font-size:'+size+'px;font-weight:800;color:#dc2626;cursor:move;"
+ "text-shadow:0 2px 8px rgba(255,255,255,.8);user-select:none;"
+ "touch-action:none';document.documentElement.appendChild(d);"
+ "draggable(d);mark(d);}"
+ "function draggable(el){var sx=0,sy=0,ox=0,oy=0,on=false;"
+ "function down(e){on=true;var p=e.touches?e.touches[0]:e;"
+ "sx=p.clientX;sy=p.clientY;var r=el.getBoundingClientRect();"
+ "ox=r.left;oy=r.top;e.preventDefault();}"
+ "function mv(e){if(!on)return;var p=e.touches?e.touches[0]:e;"
+ "el.style.position='fixed';el.style.left=(ox+p.clientX-sx)+'px';"
+ "el.style.top=(oy+p.clientY-sy)+'px';el.style.margin='0';}"
+ "function up(){on=false;}"
+ "el.addEventListener('mousedown',down);"
+ "el.addEventListener('touchstart',down,{passive:false});"
+ "document.addEventListener('mousemove',mv);"
+ "document.addEventListener('touchmove',mv,{passive:false});"
+ "document.addEventListener('mouseup',up);"
+ "document.addEventListener('touchend',up);}"
+ "function undo(){var h=undoStack.pop();if(h==null)return;"
+ "document.body.innerHTML=h;mark(null);}"
+ "function reset(){if(original){snap();"
+ "document.body.innerHTML=original;}"
+ "document.querySelectorAll('.museleha-overlay')"
+ ".forEach(function(n){n.remove();});mark(null);}"
+ "function close(){bar.remove();mark(null);"
+ "document.querySelectorAll('[contenteditable=\"true\"]')"
+ ".forEach(function(n){n.removeAttribute('contenteditable');});"
+ "document.removeEventListener('click',onTap,true);"
+ "delete window.__muselehaEditor;}"
+ "function onTap(e){var el=e.target;"
+ "if(!editable(el))return;"
+ "if(mode==='text'){snap();mark(el);"
+ "el.setAttribute('contenteditable','true');el.focus();"
+ "e.preventDefault();e.stopPropagation();return;}"
+ "e.preventDefault();e.stopPropagation();mark(el);"
+ "if(mode==='hide'){snap();el.style.display='none';mark(null);}"
+ "else if(mode==='move'){snap();draggable(el);"
+ "el.style.cursor='move';}}"
+ "document.addEventListener('click',onTap,true);"
+ "window.__muselehaEditor=function(action,arg){"
+ "if(action==='show'){bar.style.display='block';return 'on';}"
+ "if(action==='hide-bar'){bar.style.display='none';"
+ "if(sel)sel.style.outline='';return 'hidden';}"
+ "if(action==='show-bar'){bar.style.display='block';return 'shown';}"
+ "if(action==='undo'){undo();return 'undo';}"
+ "if(action==='reset'){reset();return 'reset';}"
+ "if(action==='close'){close();return 'closed';}"
+ "if(action==='add-text'){addOverlay(arg||'Ha ha!',28);return 'added';}"
+ "if(action==='add-sticker'){addOverlay(arg||'😀',44);return 'added';}"
+ "return 'ok';};"
+ "return 'on';})()";
}
