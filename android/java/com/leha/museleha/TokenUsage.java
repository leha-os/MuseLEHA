package com.leha.museleha;

/**
 * Remaining-token percent reader (weekly allowance).
 *
 * Where the number actually lives on muse.ai (verified from public
 * reports of the signed-in UI, 2026-12): Settings -> General -> Usage
 * shows e.g. "Free plan 21% used, Weekly limit resets on Dec 18" and a
 * separate "Additional tokens 0% used (31B tokens left), Never
 * expires" meter. The chat page chrome does NOT show it, which is why
 * the old chrome-only scan almost always returned -1 and the badge
 * stayed "--". So this script, in order:
 *   1. Usage-dialog segment of the page text (before "Additional
 *      tokens", so the top-up meter is never mistaken for weekly).
 *   2. Any dialog/menu text with the same signature.
 *   3. Page chrome (header/nav/aside) aria/title/text.
 *   4. Embedded script/RSC payload keys (percentUsed etc.) if the
 *      server shipped subscription data with the page.
 *   5. Progress bars labelled usage, then localStorage.
 * Returns remaining percent 0..100, or -1 when not present (never a
 * guessed number). Manual refresh (menu) opens Settings->General in
 * the account's own session so step 1 can read it, then caches it.
 */
public final class TokenUsage {
    private TokenUsage() {}

    public static final String SCRIPT =
            "(function(){try{"
            + "function clamp(n){n=Math.round(Number(n));"
            + "return isFinite(n)?Math.max(0,Math.min(100,n)):-1;}"
            + "function num(s){return parseFloat(String(s).replace(',','.'));}"
            + "function parseUsed(s){s=String(s||'').replace(/\\s+/g,' ');"
            + "var m=s.match(/(\\d{1,3}(?:[.,]\\d+)?)\\s*%\\s*(remaining|left|còn lại|con lai)/i)"
            + "||s.match(/(remaining|left|còn lại|con lai)\\D{0,24}?(\\d{1,3}(?:[.,]\\d+)?)\\s*%/i);"
            + "if(m)return clamp(num(/^\\d/.test(m[1])?m[1]:m[2]));"
            + "m=s.match(/(\\d{1,3}(?:[.,]\\d+)?)\\s*%\\s*(used|đã dùng|da dung|đã sử dụng)/i)"
            + "||s.match(/(used|đã dùng|da dung|đã sử dụng)\\D{0,24}?(\\d{1,3}(?:[.,]\\d+)?)\\s*%/i);"
            + "if(m)return clamp(100-num(/^\\d/.test(m[1])?m[1]:m[2]));"
            + "return -1;}"
            // Weekly segment: text before the Additional-tokens meter.
            + "function weeklySegment(s){s=String(s||'');"
            + "var i=s.search(/additional tokens|token bổ sung|token cộng thêm/i);"
            + "return i>=0?s.slice(0,i):s;}"
            + "function looksLikeUsage(s){"
            + "return /weekly limit resets|giới hạn tuần|additional tokens/i.test(s)"
            + "||(/usage|mức sử dụng/i.test(s)&&/\\d{1,3}\\s*%\\s*(used|đã dùng)/i.test(s)"
            + "&&/plan|gói/i.test(s));}"
            // 1) Whole-page text when the Usage dialog is open.
            + "var body=(document.body&&document.body.innerText)||'';"
            + "if(looksLikeUsage(body)){var p=parseUsed(weeklySegment(body));"
            + "if(p>=0)return p;}"
            // 2) Dialogs/menus (settings may render in a portal).
            + "var dialogs=document.querySelectorAll("
            + "'[role=\"dialog\"],[role=\"menu\"],[role=\"alertdialog\"]');"
            + "for(var d=0;d<dialogs.length;d++){var dt=dialogs[d].innerText||'';"
            + "if(looksLikeUsage(dt)){var pd=parseUsed(weeklySegment(dt));"
            + "if(pd>=0)return pd;}}"
            // 3) Chrome text/aria (in case Muse surfaces it there).
            + "var KW=/(usage|token|subscription|allowance|quota|plan|gói|hạn mức|còn lại)/i;"
            + "var texts=[];"
            + "document.querySelectorAll('header,nav,aside,[role=\"banner\"],"
            + "[role=\"navigation\"],[role=\"complementary\"]').forEach(function(el){"
            + "texts.push(el.innerText||'');"
            + "el.querySelectorAll('[aria-label],[title]').forEach(function(x){"
            + "texts.push(x.getAttribute('aria-label')||'');"
            + "texts.push(x.getAttribute('title')||'');});});"
            + "document.querySelectorAll('[aria-label],[title]').forEach(function(x){"
            + "var a=(x.getAttribute('aria-label')||'')+' '+(x.getAttribute('title')||'');"
            + "if(KW.test(a)){texts.push(a);texts.push(x.innerText||'');}});"
            + "for(var i=0;i<texts.length;i++){"
            + "if(/additional/i.test(texts[i]))continue;"
            + "var pc=parseUsed(texts[i]);if(pc>=0)return pc;}"
            // 4) Embedded payload keys (RSC/JSON shipped with the page).
            + "var scripts=document.querySelectorAll('script');"
            + "for(var s=0;s<scripts.length;s++){var st=scripts[s].textContent||'';"
            + "if(st.length>400000)continue;"
            + "var m=st.match(/\"?(percentRemaining|remainingPercent|remaining_percent)\"?\\s*[:=]\\s*(\\d+(?:\\.\\d+)?)/);"
            + "if(m){var v=num(m[2]);return clamp(v<=1?v*100:v);}"
            + "m=st.match(/\"?(percentUsed|usedPercent|usagePercent|used_percent)\"?\\s*[:=]\\s*(\\d+(?:\\.\\d+)?)/);"
            + "if(m){var v2=num(m[2]);return clamp(100-(v2<=1?v2*100:v2));}}"
            // 5) Labelled progress bars.
            + "var bars=document.querySelectorAll('[role=\"progressbar\"],progress');"
            + "for(var j=0;j<bars.length;j++){var b=bars[j],ctx='',n=b;"
            + "for(var k=0;k<5&&n;k++){ctx+=' '+((n.getAttribute&&"
            + "((n.getAttribute('aria-label')||'')+' '+(n.className||'')))||'');"
            + "n=n.parentElement;}"
            + "if(!KW.test(ctx)||/additional/i.test(ctx))continue;"
            + "var now=parseFloat(b.getAttribute('aria-valuenow')||b.value);"
            + "var max=parseFloat(b.getAttribute('aria-valuemax')||b.max||100);"
            + "if(isFinite(now)&&max>0){var usedPct=now/max*100;"
            + "return clamp(/remaining|left|còn/i.test(ctx)?usedPct:100-usedPct);}}"
            // 6) localStorage JSON with usage keys.
            + "function walk(o,depth){if(!o||depth>4||typeof o!=='object')return -1;"
            + "var keys=Object.keys(o);"
            + "for(var a=0;a<keys.length;a++){var key=keys[a],v=o[key];"
            + "if(typeof v==='number'&&isFinite(v)){"
            + "if(/percentRemaining|remainingPercent/i.test(key))"
            + "return clamp(v<=1?v*100:v);"
            + "if(/percentUsed|usedPercent|usagePercent/i.test(key))"
            + "return clamp(100-(v<=1?v*100:v));}}"
            + "for(var b2=0;b2<keys.length;b2++){"
            + "var r=walk(o[keys[b2]],depth+1);if(r>=0)return r;}"
            + "return -1;}"
            + "try{for(var s2=0;s2<localStorage.length;s2++){"
            + "var lk=localStorage.key(s2);if(!KW.test(lk||''))continue;"
            + "try{var r2=walk(JSON.parse(localStorage.getItem(lk)||''),0);"
            + "if(r2>=0)return r2;}catch(e){}}}catch(e){}"
            + "return -1;"
            + "}catch(e){return -1;}})()";

    /**
     * User-initiated fallback: open Settings, then General, in this
     * account's own muse.ai session so the Usage meter renders and
     * SCRIPT can read it. Clicks only elements labelled Settings /
     * Cài đặt and General / Chung. Returns "opening" or "not-found";
     * the caller polls SCRIPT afterwards and reports honestly.
     */
    public static final String OPEN_USAGE_SCRIPT =
            "(function(){try{"
            + "function label(el){return ((el.getAttribute&&"
            + "(el.getAttribute('aria-label')||''))+' '+(el.innerText||''))"
            + ".replace(/\\s+/g,' ').trim().toLowerCase();}"
            + "function find(re){var els=document.querySelectorAll("
            + "'button,[role=\"button\"],[role=\"menuitem\"],a');"
            + "for(var i=0;i<els.length;i++){var l=label(els[i]);"
            + "if(re.test(l)&&els[i].offsetParent!==null)return els[i];}"
            + "return null;}"
            + "function clickGeneral(tries){"
            + "var g=find(/^(general|chung|cài đặt chung)$/);"
            + "if(g){g.click();return;}"
            + "if(tries>0)setTimeout(function(){clickGeneral(tries-1);},600);}"
            + "if(/weekly limit resets|additional tokens/i.test("
            + "(document.body&&document.body.innerText)||''))return 'already';"
            + "var s=find(/^(settings|cài đặt)$/);"
            + "if(!s)s=find(/(^|\\s)(settings|cài đặt)(\\s|$)/);"
            + "if(!s)return 'not-found';"
            + "s.click();setTimeout(function(){clickGeneral(6);},700);"
            + "return 'opening';"
            + "}catch(e){return 'not-found';}})()";

    public static int levelColor(int pct) {
        if (pct < 0) return 0xFF64748B;
        if (pct < 20) return 0xFFDC2626;
        if (pct <= 50) return 0xFFD97706;
        return 0xFF16A34A;
    }

    public static String label(int pct) {
        return pct < 0 ? "--" : pct + "%";
    }
}
