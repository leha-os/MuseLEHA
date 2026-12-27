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
        + "var seen={},found=0;"
        + "function keyOf(el){"
        + "  var a=el.closest?el.closest('a[href]'):null;"
        + "  if(a){try{var u=new URL(a.href);"
        + "    return u.pathname.replace(/\\/+$/,'');}catch(e){return a.href;}}"
        + "  var holder=el.closest?el.closest('[data-conversation-id],[data-chat-id],[data-thread-id]'):null;"
        + "  if(holder){return 'id:'+(holder.getAttribute('data-conversation-id')"
        + "    ||holder.getAttribute('data-chat-id')"
        + "    ||holder.getAttribute('data-thread-id'));}"
        + "  return null;}"
        + "function mark(el){var k=keyOf(el);"
        + "  if(k&&!seen[k]){seen[k]=1;found++;}}"
        + "var links=document.querySelectorAll('a[href]');"
        + "var convLinks=0;"
        + "var unreadRe=/unread|chưa đọc|tin mới|new message/i;"
        + "for(var i=0;i<links.length;i++){var a=links[i];"
        + "  var href=a.getAttribute('href')||'';"
        + "  var isConv=/\\/(chat|conversation|side-chat|thread)s?\\//i.test(href)"
        + "    ||/chat|conversation/i.test(a.getAttribute('data-testid')||'');"
        + "  if(!isConv)continue;convLinks++;"
        + "  var hay=(a.getAttribute('aria-label')||'')+' '+(a.className||'')"
        + "    +' '+(a.getAttribute('data-unread')||'');"
        + "  var bad=unreadRe.test(hay)||a.getAttribute('data-unread')==='true';"
        + "  if(!bad){var dots=a.querySelectorAll("
        + "    '[data-testid*=\"unread\" i],[aria-label*=\"unread\" i],"
        + "     [class*=\"unread\" i]');"
        + "    if(dots.length)bad=true;}"
        + "  if(bad)mark(a);}"
        + "var marks=document.querySelectorAll("
        + "  '[aria-label*=\"unread\" i],[data-unread=\"true\"],"
        + "   [data-testid*=\"unread\" i]');"
        + "for(var j=0;j<marks.length;j++)mark(marks[j]);"
        + "if(convLinks===0&&found===0)return JSON.stringify({count:-1});"
        + "return JSON.stringify({count:found});"
        + "}catch(e){return JSON.stringify({count:-1});}})()";
}
