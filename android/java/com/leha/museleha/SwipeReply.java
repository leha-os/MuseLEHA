package com.leha.museleha;

/**
 * Swipe-to-reply in the chat WebView (Ha 27/12/2026: swipe a
 * message sideways = reply/quote it immediately, like a messaging
 * app). Replaces the old crude touch handler that dumped a raw
 * "> ..." quote under the composer with no visual feedback.
 *
 * Gesture: swipe RIGHT on a message bubble; the bubble follows the
 * finger, a reply icon fades in, past the threshold releasing
 * quotes that message into the composer (native reply button of
 * the page first when present, otherwise a "> ..." quote inserted
 * at the start of the composer, cursor after it, keyboard open).
 * Never sends automatically. Vertical scrolling, links/buttons and
 * text selection are not hijacked: the gesture only locks when the
 * horizontal movement clearly dominates.
 */
public final class SwipeReply {
    private SwipeReply() {}

    /** Horizontal lock-in distance (CSS px). */
    public static final int LOCK_PX = 14;
    /** Release distance that triggers the reply (CSS px). */
    public static final int TRIGGER_PX = 56;
    /** Max bubble travel while swiping (CSS px). */
    public static final int MAX_TRAVEL_PX = 76;
    /** Quote truncation length. */
    public static final int QUOTE_MAX_CHARS = 200;

    /** Pure gesture classification, mirrored by the injected JS. */
    public static boolean locksHorizontally(double dx, double dy) {
        return dx > LOCK_PX && dx > Math.abs(dy) * 1.6;
    }

    public static boolean triggers(double dx, double dy) {
        return dx >= TRIGGER_PX && dx > Math.abs(dy) * 1.6;
    }

    /** Quote block inserted into the composer, truncated politely. */
    public static String quoteText(String text) {
        String t = text == null ? "" : text.trim();
        if (t.length() > QUOTE_MAX_CHARS) {
            t = t.substring(0, QUOTE_MAX_CHARS) + "…";
        }
        StringBuilder sb = new StringBuilder();
        for (String line : t.split("\n", -1)) {
            sb.append("> ").append(line).append("\n");
        }
        return sb.append("\n").toString();
    }

    public static String script() {
        return "(function(){"
            + "if(window.__muselehaSwipeReply)return;"
            + "window.__muselehaSwipeReply=true;"
            + "var LOCK=" + LOCK_PX + ",TRIG=" + TRIGGER_PX
            + ",MAXT=" + MAX_TRAVEL_PX + ",QMAX=" + QUOTE_MAX_CHARS + ";"
            // ---- helpers ----
            + "function vis(el){if(!el)return false;var r=el.getBoundingClientRect();"
            + "return r.width>0&&r.height>0&&r.bottom>0&&r.top<innerHeight;}"
            + "function isComposer(el){return !!el&&(el.tagName==='TEXTAREA'"
            + "||el.getAttribute('contenteditable')==='true'"
            + "||el.getAttribute('role')==='textbox');}"
            + "function findComposer(){var cs=document.querySelectorAll("
            + "'textarea,[contenteditable=\"true\"],[role=\"textbox\"]');"
            + "var best=null,bb=-1;cs.forEach(function(c){if(!vis(c))return;"
            + "var r=c.getBoundingClientRect();"
            + "if(r.bottom>bb){bb=r.bottom;best=c;}});return best;}"
            + "function msgText(el){return ((el.innerText||el.textContent||'')"
            + ".replace(/[ \\t]+\\n/g,'\\n').trim());}"
            + "function interactive(el){return !!(el&&el.closest&&el.closest("
            + "'a,button,input,textarea,select,[contenteditable=\"true\"],"
            + "[role=\"button\"],[role=\"textbox\"],header,nav,aside,form'));}"
            + "function findMessage(target){"
            + "if(!target||!target.closest||interactive(target))return null;"
            + "var sem=target.closest('[data-message-id],[data-message],"
            + "[data-testid*=\"message\" i],[role=\"article\"],article');"
            + "if(sem&&msgText(sem)&&!sem.querySelector("
            + "'textarea,[contenteditable=\"true\"]'))return sem;"
            + "var el=target,best=null,guard=0;"
            + "while(el&&el!==document.body&&guard++<10){"
            + "var r=el.getBoundingClientRect(),t=msgText(el);"
            + "if(t.length>=1&&t.length<=4000&&r.height>=28&&r.height<=560"
            + "&&r.width>=innerWidth*0.4"
            + "&&!el.querySelector('textarea,[contenteditable=\"true\"]')){"
            + "if(best&&t.length>msgText(best).length*1.8)break;"
            + "best=el;}"
            + "if(r.height>560)break;"
            + "el=el.parentElement;}"
            + "return best;}"
            + "function quoteText(t){t=(t||'').trim();"
            + "if(t.length>QMAX)t=t.slice(0,QMAX)+'…';"
            + "return t.split('\\n').map(function(l){return '> '+l;})"
            + ".join('\\n')+'\\n\\n';}"
            + "function doReply(msg){"
            + "var btn=msg.querySelector('button[aria-label*=\"reply\" i],"
            + "button[aria-label*=\"trả lời\" i],"
            + "[role=\"button\"][aria-label*=\"reply\" i],"
            + "[role=\"button\"][aria-label*=\"trả lời\" i]');"
            + "if(btn&&vis(btn)){btn.click();return;}"
            + "var c=findComposer();if(!c)return;"
            + "var q=quoteText(msgText(msg));if(q.trim()==='>')return;"
            + "c.focus();"
            + "if(c.tagName==='TEXTAREA'||c.tagName==='INPUT'){"
            + "if(c.value.indexOf(q)===0)return;"
            + "var proto=c.tagName==='TEXTAREA'"
            + "?HTMLTextAreaElement.prototype:HTMLInputElement.prototype;"
            + "Object.getOwnPropertyDescriptor(proto,'value').set"
            + ".call(c,q+c.value);"
            + "try{c.setSelectionRange(q.length,q.length);}catch(e){}"
            + "c.dispatchEvent(new Event('input',{bubbles:true}));}"
            + "else{var cur=(c.innerText||'');"
            + "if(cur.indexOf(q.replace(/\\n+$/,''))!==0){"
            + "try{var sel=getSelection(),rg=document.createRange();"
            + "rg.selectNodeContents(c);rg.collapse(true);"
            + "sel.removeAllRanges();sel.addRange(rg);}catch(e){}"
            + "if(!document.execCommand('insertText',false,q))"
            + "c.textContent=q+cur;"
            + "c.dispatchEvent(new Event('input',{bubbles:true}));}}"
            + "try{c.scrollIntoView({block:'end'});}catch(e){}}"
            // ---- reply icon ----
            + "var icon=null;"
            + "function showIcon(msg,dx){"
            + "if(!icon){icon=document.createElement('div');"
            + "icon.setAttribute('aria-hidden','true');"
            + "icon.innerHTML='<svg width=\"20\" height=\"20\" viewBox=\"0 0 24 24\"'"
            + "+' fill=\"none\" stroke=\"#fff\" stroke-width=\"2.2\"'"
            + "+' stroke-linecap=\"round\" stroke-linejoin=\"round\">'"
            + "+'<path d=\"M9 17l-5-5 5-5\"/><path d=\"M4 12h9a7 7 0 0 1 7 7v1\"/></svg>';"
            + "icon.style.cssText='position:fixed;z-index:2147483647;width:36px;"
            + "height:36px;border-radius:50%;background:#0047D6;display:flex;"
            + "align-items:center;justify-content:center;pointer-events:none;"
            + "opacity:0;transition:opacity .12s';"
            + "document.body.appendChild(icon);}"
            + "var r=msg.getBoundingClientRect();"
            + "icon.style.left=Math.max(6,r.left+8)+'px';"
            + "icon.style.top=(r.top+r.height/2-18)+'px';"
            + "icon.style.opacity=String(Math.min(1,dx/TRIG));"
            + "icon.style.transform='scale('+(0.8+0.2*Math.min(1,dx/TRIG))+')';}"
            + "function hideIcon(){if(icon)icon.style.opacity='0';}"
            // ---- gesture ----
            + "var sx=0,sy=0,st=0,msg=null,locked=false,dead=false;"
            + "function reset(animate){"
            + "if(msg){msg.style.transition=animate?'transform .18s ease':'';"
            + "msg.style.transform='';"
            + "if(animate){var m=msg;setTimeout(function(){"
            + "m.style.transition='';},200);}}"
            + "hideIcon();msg=null;locked=false;dead=false;}"
            + "document.addEventListener('touchstart',function(ev){"
            + "if(ev.touches.length!==1){dead=true;return;}"
            + "var t=ev.touches[0];sx=t.clientX;sy=t.clientY;st=Date.now();"
            + "locked=false;dead=false;msg=findMessage(ev.target);"
            + "},{passive:true});"
            + "document.addEventListener('touchmove',function(ev){"
            + "if(!msg||dead||ev.touches.length!==1)return;"
            + "var t=ev.touches[0],dx=t.clientX-sx,dy=t.clientY-sy;"
            + "if(!locked){"
            + "if(dx>LOCK&&dx>Math.abs(dy)*1.6)locked=true;"
            + "else if(Math.abs(dy)>LOCK&&Math.abs(dy)>=Math.abs(dx))"
            + "{dead=true;return;}"
            + "else return;}"
            + "ev.preventDefault();"
            + "msg.style.transition='none';"
            + "msg.style.transform='translateX('"
            + "+Math.min(Math.max(dx,0),MAXT)+'px)';"
            + "showIcon(msg,dx);"
            + "},{passive:false});"
            + "document.addEventListener('touchend',function(ev){"
            + "if(!msg)return;"
            + "var t=ev.changedTouches[0],dx=t.clientX-sx,dy=t.clientY-sy;"
            + "var m=msg;"
            + "if(locked&&dx>=TRIG&&dx>Math.abs(dy)*1.6){"
            + "reset(true);doReply(m);}"
            + "else if(!locked&&!dead&&Date.now()-st>650"
            + "&&Math.abs(dx)<12&&Math.abs(dy)<12"
            + "&&!(getSelection&&String(getSelection()).length)){"
            + "reset(false);doReply(m);}"
            + "else reset(true);"
            + "},{passive:true});"
            + "document.addEventListener('touchcancel',function(){"
            + "reset(true);},{passive:true});"
            + "})();";
    }
}
