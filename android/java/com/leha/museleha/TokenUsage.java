package com.leha.museleha;

/**
 * Remaining-token percents: weekly allowance + additional tokens.
 *
 * Light auto read only (replaces the old deep scan): ONE attempt with
 * the cached fetchSubscriptionAction server-action id, run inside the
 * signed-in muse.ai page on account open/switch and page finish.
 * No chunk fetching/scanning loops, no REST probing, no Java polling,
 * no retry/backoff, no navigation and no Settings opening — a failed
 * attempt just leaves the cached badges and waits for the next
 * open/switch (Java throttles attempts; see AccountActivity).
 *
 * The action id comes from localStorage
 * ("museleha.subscriptionActionId", cached by an earlier successful
 * read). Only when no id is cached do we look at inline scripts
 * already in the document (no network) for a
 * createServerReference(..., "fetchSubscriptionAction") id and cache
 * it; if none is there, the attempt ends with zero network calls and
 * an honest diagnostics reason instead of scanning chunks.
 *
 * Result is the string "weekly,additional" of remaining percents
 * 0..100, -1 per side when that side is not in the data (never a
 * guessed number). Parsing accepts explicit fields first by name
 * (weeklyPercentUsed / additionalPercentUsed /
 * additionalPercentRemaining / additionalPercent / ...) and generic
 * percentUsed / percentRemaining fields classified by the nearest
 * preceding weekly/subscription vs additional/top-up context, so
 * {"percentUsed":21,"additionalPercentUsed":0} and
 * {"weekly":{"percentUsed":40},"additional":{"percentUsed":0}} both
 * yield both badges. Bare *Percent fields count as percent used,
 * matching the percentUsed convention; fractions 0<v<1 scale x100.
 */
public final class TokenUsage {
    private TokenUsage() {}

    public static int levelColor(int pct) {
        if (pct < 0) return 0xFF64748B;
        if (pct < 20) return 0xFFDC2626;
        if (pct <= 50) return 0xFFD97706;
        return 0xFF16A34A;
    }

    public static String label(int pct) {
        return pct < 0 ? "--" : pct + "%";
    }

    /** "79%" or "79% · bổ sung 100%" when additional is known. */
    public static String pairLabel(int weekly, int additional) {
        if (additional < 0) return label(weekly);
        return label(weekly) + " · bổ sung " + label(additional);
    }

    /**
     * Single cached-action attempt. Resolves to "weekly,additional".
     * In-page dedupe + 60s result cache sit under the Java throttle,
     * so repeated evaluateJavascript calls cannot stack POSTs.
     */
    public static final String FETCH_SCRIPT =
            "(async function(){try{\n"
            + "  var diag={at:Date.now(),ok:false,source:'',reason:'',\n"
            + "    status:0,path:''};\n"
            + "  try{diag.path=location.pathname||'';}catch(e){}\n"
            + "  function saveDiag(){try{window.__muselehaTokenDiag=diag;\n"
            + "    localStorage.setItem('museleha.tokenDiag',\n"
            + "      JSON.stringify(diag));}catch(e){}}\n"
            + "  function done(pair,source,reason){\n"
            + "    diag.ok=pair!=='-1,-1';diag.source=source||'';\n"
            + "    diag.reason=diag.ok?'':(reason||'chưa đọc được');\n"
            + "    saveDiag();return pair;}\n"
            + "  if(!/(^|\\.)muse\\.ai$/i.test(location.hostname))\n"
            + "    return done('-1,-1','','không phải muse.ai');\n"
            + "  if(window.__muselehaUsageFetch)\n"
            + "    return window.__muselehaUsageFetch;\n"
            + "  if(typeof window.__muselehaUsagePair==='string'\n"
            + "      &&window.__muselehaUsagePair!=='-1,-1'\n"
            + "      &&Date.now()-(window.__muselehaUsageAt||0)<60000)\n"
            + "    return window.__muselehaUsagePair;\n"
            + "  var run=(async function(){\n"
            + "    function parsePair(text){\n"
            + "      var t=String(text||''),weekly=-1,additional=-1,m;\n"
            + "      var re=/\\\\?\"([A-Za-z][A-Za-z0-9_]*)\\\\?\"\\s*:\\s*(\\d{1,3}(?:\\.\\d+)?)/g;\n"
            + "      while((m=re.exec(t))!==null){\n"
            + "        if(weekly>=0&&additional>=0)break;\n"
            + "        var key=m[1].toLowerCase();\n"
            + "        if(key.indexOf('percent')<0&&key.indexOf('pct')<0)\n"
            + "          continue;\n"
            + "        var v=parseFloat(m[2]);\n"
            + "        if(!isFinite(v)||v<0||v>100)continue;\n"
            + "        if(v>0&&v<1)v=v*100;\n"
            + "        var remaining=/remain|left/.test(key)?v:100-v;\n"
            + "        remaining=Math.max(0,Math.min(100,\n"
            + "          Math.round(remaining)));\n"
            + "        var isAdd=/additional|topup|top_up|extra|bonus/.test(key);\n"
            + "        var isWeek=/weekly|subscription|plan/.test(key);\n"
            + "        if(!isAdd&&!isWeek){\n"
            + "          var before=t.slice(Math.max(0,m.index-200),\n"
            + "            m.index).toLowerCase();\n"
            + "          var addAt=Math.max(before.lastIndexOf('additional'),\n"
            + "            before.lastIndexOf('topup'),\n"
            + "            before.lastIndexOf('top-up'));\n"
            + "          var weekAt=Math.max(before.lastIndexOf('weekly'),\n"
            + "            before.lastIndexOf('subscription'),\n"
            + "            before.lastIndexOf('plan'));\n"
            + "          isAdd=addAt>=0&&addAt>weekAt;\n"
            + "        }\n"
            + "        if(isAdd){if(additional<0)additional=remaining;}\n"
            + "        else if(weekly<0)weekly=remaining;\n"
            + "      }\n"
            + "      return weekly+','+additional;\n"
            + "    }\n"
            + "    function inlineActionId(){\n"
            + "      try{\n"
            + "        var scripts=document.querySelectorAll(\n"
            + "          'script:not([src])');\n"
            + "        for(var i=0;i<scripts.length;i++){\n"
            + "          var t=scripts[i].textContent||'';\n"
            + "          if(t.length>2000000\n"
            + "              ||t.indexOf('fetchSubscriptionAction')<0)\n"
            + "            continue;\n"
            + "          var m=t.match(/createServerReference\\(\\s*[\"']([0-9a-f]{32,64})[\"'][\\s\\S]{0,400}?[\"']fetchSubscriptionAction[\"']/i)\n"
            + "            ||t.match(/[\"']fetchSubscriptionAction[\"'][\\s\\S]{0,400}?[\"']([0-9a-f]{32,64})[\"']/i);\n"
            + "          if(m)return m[1];\n"
            + "        }\n"
            + "      }catch(e){}\n"
            + "      return null;\n"
            + "    }\n"
            + "    var id=null,source='action-cache';\n"
            + "    try{id=localStorage.getItem(\n"
            + "      'museleha.subscriptionActionId');}catch(e){}\n"
            + "    if(!id||!/^[0-9a-f]{32,64}$/i.test(id)){\n"
            + "      id=inlineActionId();source='action-inline';\n"
            + "      if(id){try{localStorage.setItem(\n"
            + "        'museleha.subscriptionActionId',id);}catch(e){}}\n"
            + "    }\n"
            + "    if(!id)return done('-1,-1','',\n"
            + "      'chưa có mã fetchSubscriptionAction đã lưu');\n"
            + "    var opts={method:'POST',credentials:'include',\n"
            + "      cache:'no-store',\n"
            + "      headers:{'Next-Action':id,\n"
            + "        'Accept':'text/x-component',\n"
            + "        'Content-Type':'text/plain;charset=UTF-8'},\n"
            + "      body:'[{\"includeAgreement\":false}]'};\n"
            + "    var timer=null;\n"
            + "    if(typeof AbortController!=='undefined'){\n"
            + "      var ctl=new AbortController();opts.signal=ctl.signal;\n"
            + "      timer=setTimeout(function(){try{ctl.abort();}\n"
            + "        catch(e){}},8000);\n"
            + "    }\n"
            + "    try{\n"
            + "      var res=await fetch(location.pathname||'/',opts);\n"
            + "      if(timer)clearTimeout(timer);\n"
            + "      diag.status=res.status;\n"
            + "      var pair=parsePair(await res.text());\n"
            + "      if(pair!=='-1,-1')return done(pair,source,'');\n"
            + "      if(res.status===401||res.status===403)\n"
            + "        return done(pair,'',\n"
            + "          'chưa đăng nhập hoặc bị chặn (401/403)');\n"
            + "      try{localStorage.removeItem(\n"
            + "        'museleha.subscriptionActionId');}catch(e){}\n"
            + "      return done(pair,'',res.status===200\n"
            + "        ?'action trả 200 nhưng không có percent'\n"
            + "        :'action POST lỗi HTTP '+res.status);\n"
            + "    }catch(e){\n"
            + "      if(timer)clearTimeout(timer);\n"
            + "      return done('-1,-1','','action POST lỗi mạng/timeout');\n"
            + "    }\n"
            + "  })();\n"
            + "  window.__muselehaUsageFetch=run.then(function(pair){\n"
            + "    window.__muselehaUsageFetch=null;\n"
            + "    if(pair!=='-1,-1'){\n"
            + "      window.__muselehaUsagePair=pair;\n"
            + "      window.__muselehaUsageAt=Date.now();\n"
            + "    }\n"
            + "    return pair;\n"
            + "  },function(){window.__muselehaUsageFetch=null;\n"
            + "    return '-1,-1';});\n"
            + "  return window.__muselehaUsageFetch;\n"
            + "}catch(e){return '-1,-1';}})()\n";

    /**
     * Start the single attempt and report through the bridge
     * (MuseLEHA.tokenPercents(weekly, additional), -1s included so
     * Java can clear its in-flight flag). No polling fallback.
     */
    public static final String FETCH_START_SCRIPT =
            "(function(){try{Promise.resolve("
            + FETCH_SCRIPT
            + ").then(function(pair){"
            + "var p=String(pair||'-1,-1').split(',');"
            + "var w=parseInt(p[0],10),a=parseInt(p[1],10);"
            + "if(window.MuseLEHA&&MuseLEHA.tokenPercents){"
            + "try{MuseLEHA.tokenPercents(isFinite(w)?w:-1,"
            + "isFinite(a)?a:-1);}catch(e){}}},"
            + "function(){if(window.MuseLEHA&&MuseLEHA.tokenPercents){"
            + "try{MuseLEHA.tokenPercents(-1,-1);}catch(e){}}});}"
            + "catch(e){if(window.MuseLEHA&&MuseLEHA.tokenPercents){"
            + "try{MuseLEHA.tokenPercents(-1,-1);}catch(e2){}}}"
            + "return -2;})()";

    /** Last attempt diagnostics as JSON ("" when none). */
    public static final String DIAG_SCRIPT =
            "(function(){try{"
            + "if(window.__muselehaTokenDiag)"
            + "return JSON.stringify(window.__muselehaTokenDiag);"
            + "return localStorage.getItem('museleha.tokenDiag')||'';"
            + "}catch(e){return '';}})()";
}
