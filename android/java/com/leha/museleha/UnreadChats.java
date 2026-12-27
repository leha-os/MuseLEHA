package com.leha.museleha;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/**
 * Unread-conversation count (Ha 27/12): red badge number =
 * how many distinct conversations / side chats have unread
 * new messages (1 conversation = 1, 2 = 2; NOT total
 * messages). Read lightly from the Muse page DOM alongside
 * the light token read: conversation links carrying an
 * unread indicator (aria-label / class / data attribute /
 * unread dot), deduped by conversation href so the same
 * conversation shown in several places counts once.
 * Unknown (no conversation list found) returns -1 and the
 * badge is never faked; 0 hides the badge.
 */
public final class UnreadChats {
    private UnreadChats() {}

    public static final int RED = 0xFFE5484D;

    /** Badge label: "" hidden, "1".."99", "99+" above. */
    public static String label(int count) {
        if (count <= 0) return "";
        return count > 99 ? "99+" : String.valueOf(count);
    }

    public static boolean visible(int count) {
        return count > 0;
    }

    /** Distinct conversation keys -> count (dedupe). */
    public static int countDistinct(Collection<String> keys) {
        if (keys == null) return -1;
        Set<String> seen = new HashSet<>();
        for (String k : keys) {
            if (k == null) continue;
            String t = k.trim();
            if (!t.isEmpty()) seen.add(t);
        }
        return seen.size();
    }

    /**
     * Light DOM scan. Returns JSON {"count":N} or {"count":-1}
     * when no conversation list is present (unknown, keep last
     * known / hidden rather than inventing a number).
     */
    public static final String SCRIPT =
        "(function(){try{"
        + "var seen={},found=0,numeric=0;"
        + "function keyOf(el){"
        + "  var a=el.closest?el.closest('a[href]'):null;"
        + "  if(a){try{var u=new URL(a.href);"
        + "    return u.pathname.replace(/[/]+$/,'');}catch(e){return a.href;}}"
        + "  var h=el.closest?el.closest('[data-conversation-id],[data-chat-id],[data-thread-id]'):null;"
        + "  if(h)return 'id:'+(h.getAttribute('data-conversation-id')"
        + "    ||h.getAttribute('data-chat-id')||h.getAttribute('data-thread-id'));"
        + "  var row=el.closest?el.closest('li,[role=\"listitem\"],button,[role=\"button\"],[role=\"option\"]'):null;"
        + "  var t=((row||el.parentElement||el).innerText||'').trim()"
        + "    .split('\\n')[0].slice(0,60);"
        + "  return t?'row:'+t:null;}"
        + "function mark(el){var k=keyOf(el);"
        + "  if(k&&!seen[k]){seen[k]=1;found++;}}"
        // 1) Explicit unread markers (aria/class/data/testid), any element.
        + "var marks=document.querySelectorAll("
        + "  '[aria-label*=\"unread\" i],[aria-label*=\"chưa đọc\" i],"
        + "   [data-unread=\"true\"],[data-testid*=\"unread\" i],"
        + "   [class*=\"unread\" i]');"
        + "for(var j=0;j<marks.length;j++){"
        + "  var al=marks[j].getAttribute('aria-label')||'';"
        + "  var nm=al.match(/(\\d+)\\s*(unread|chưa đọc)/i);"
        + "  if(nm)numeric=Math.max(numeric,parseInt(nm[1],10));"
        + "  mark(marks[j]);}"
        // 2) Blue unread dot (Ha screenshot: small blue dot beside the
        //    chat name; no unread class/aria). Small, round, blue-
        //    dominant, no text. Green presence dots are excluded.
        + "function isBlueDot(el){"
        + "  if((el.innerText||'').trim())return false;"
        + "  if(el.children&&el.children.length)return false;"
        + "  var cs=null;try{cs=getComputedStyle(el);}catch(e){}"
        + "  if(!cs)return false;"
        + "  var w=parseFloat(cs.width),h=parseFloat(cs.height);"
        + "  if(!(w>=5&&w<=16&&h>=5&&h<=16))return false;"
        + "  var bg=cs.backgroundColor||'';"
        + "  var m=bg.match(/rgba?\\((\\d+),\\s*(\\d+),\\s*(\\d+)(?:,\\s*([\\d.]+))?\\)/);"
        + "  if(!m)return false;"
        + "  if(m[4]!==undefined&&parseFloat(m[4])<0.5)return false;"
        + "  var r=+m[1],g=+m[2],b=+m[3];"
        + "  if(!(b>120&&b>r+50&&b>=g+10))return false;"
        + "  var rad=parseFloat(cs.borderTopLeftRadius)||0;"
        + "  if(rad<Math.min(w,h)/2-1)return false;"
        + "  var lab=((el.getAttribute('aria-label')||'')+' '"
        + "    +(el.getAttribute('title')||'')).toLowerCase();"
        + "  if(/online|presence|đang hoạt động|status/.test(lab))return false;"
        + "  return true;}"
        + "var all=document.querySelectorAll('span,div,i,em');"
        + "for(var d=0;d<all.length;d++){"
        + "  if(isBlueDot(all[d]))mark(all[d]);}"
        // 3) Numeric badge inside a conversation link/row.
        + "var links=document.querySelectorAll('a[href]');"
        + "var convLinks=0;"
        + "for(var i=0;i<links.length;i++){var a=links[i];"
        + "  var href=a.getAttribute('href')||'';"
        + "  if(!/\\/(chat|conversation|side-chat|thread)s?\\//i.test(href)"
        + "    &&!/chat|conversation/i.test(a.getAttribute('data-testid')||''))"
        + "    continue;"
        + "  convLinks++;"
        + "  var kids=a.querySelectorAll('span,div');"
        + "  for(var k=0;k<kids.length;k++){"
        + "    var tx=(kids[k].innerText||'').trim();"
        + "    if(/^\\d{1,3}\\+?$/.test(tx)&&kids[k].children.length===0){"
        + "      mark(a);break;}}}"
        + "var count=Math.max(found,numeric);"
        + "if(convLinks===0&&count===0&&marks.length===0)"
        + "  return JSON.stringify({count:-1});"
        + "return JSON.stringify({count:count});"
        + "}catch(e){return JSON.stringify({count:-1});}})()";
}
