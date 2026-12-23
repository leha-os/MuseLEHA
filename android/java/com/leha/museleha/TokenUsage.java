package com.leha.museleha;

/** Remaining-token percent reader: scans account chrome only. */
public final class TokenUsage {
    private TokenUsage() {}
    public static final String SCRIPT =
            "(function(){try{\n    var KW=/(usage|token|subscription|allowance|credit|quota|plan|gói|hạn mức|dung lượng|còn lại)/i;\n    function clamp(n){n=Math.round(Number(n));return isFinite("
            + "n)?Math.max(0,Math.min(100,n)):-1;}\n    function parse(s){s=String(s||'').replace(/\\s+/g,' ');\n      var m=s.match(/(\\d{1,3}(?:[.,]\\d+)?)\\s*%\\s*(remaining|left|còn lại|con lai)/i)\n"
            + "        ||s.match(/(remaining|left|còn lại|con lai|còn|con)\\D{0,24}?(\\d{1,3}(?:[.,]\\d+)?)\\s*%/i);\n      if(m)return clamp(parseFloat(String(m[2]&&/^\\d/.test(m[2])?m[2]:m[1]).replac"
            + "e(',','.')));\n      m=s.match(/(\\d{1,3}(?:[.,]\\d+)?)\\s*%\\s*(used|đã dùng|da dung|đã sử dụng)/i)\n        ||s.match(/(used|đã dùng|da dung|đã sử dụng)\\D{0,24}?(\\d{1,3}(?:[.,]\\d+)?)\\s"
            + "*%/i);\n      if(m)return clamp(100-parseFloat(String(m[2]&&/^\\d/.test(m[2])?m[2]:m[1]).replace(',','.')));\n      m=s.match(/([\\d.,]+)\\s*(?:\\/|of|trên)\\s*([\\d.,]+)\\s*(tokens?|credit"
            + "s?|lượt|tin nhắn)/i);\n      if(m){var u=parseFloat(m[1].replace(/[.,](?=\\d{3}\\b)/g,'').replace(',','.')),\n        t=parseFloat(m[2].replace(/[.,](?=\\d{3}\\b)/g,'').replace(',','.'))"
            + ";\n        if(t>0&&u>=0&&u<=t)return clamp(100-u/t*100);}\n      return -1;}\n    var texts=[];\n    var sel='header,nav,aside,[role=\"banner\"],[role=\"navigation\"],[role=\"complementary\""
            + "],[role=\"dialog\"],[role=\"menu\"]';\n    document.querySelectorAll(sel).forEach(function(el){\n      texts.push(el.innerText||'');\n      el.querySelectorAll('[aria-label],[title]').for"
            + "Each(function(x){\n        texts.push(x.getAttribute('aria-label')||'');texts.push(x.getAttribute('title')||'');});\n    });\n    document.querySelectorAll('[aria-label],[title],[data"
            + "-testid]').forEach(function(x){\n      var a=(x.getAttribute('aria-label')||'')+' '+(x.getAttribute('title')||'')+' '+(x.getAttribute('data-testid')||'');\n      if(KW.test(a)){texts"
            + ".push(a);texts.push(x.innerText||'');}\n    });\n    if(/settings|account|subscription|usage|billing|plan/i.test(location.pathname)){\n      texts.push((document.body&&document.body.i"
            + "nnerText||'').slice(0,20000));\n    }\n    for(var i=0;i<texts.length;i++){var p=parse(texts[i]);if(p>=0)return p;}\n    var bars=document.querySelectorAll('[role=\"progressbar\"],progr"
            + "ess');\n    for(var j=0;j<bars.length;j++){var b=bars[j],ctx='',n=b;\n      for(var k=0;k<4&&n;k++){ctx+=' '+(n.getAttribute&&((n.getAttribute('aria-label')||'')+' '+(n.className||''"
            + "))||'');n=n.parentElement;}\n      if(!KW.test(ctx))continue;\n      var now=parseFloat(b.getAttribute('aria-valuenow')||b.value);\n      var max=parseFloat(b.getAttribute('aria-value"
            + "max')||b.max||100);\n      if(isFinite(now)&&max>0){var usedPct=now/max*100;\n        return clamp(/remaining|left|còn/i.test(ctx)?usedPct:100-usedPct);}}\n    function walk(o,depth){"
            + "if(!o||depth>4||typeof o!=='object')return -1;\n      var keys=Object.keys(o);\n      for(var a=0;a<keys.length;a++){var key=keys[a],v=o[key];\n        if(typeof v==='number'&&isFinit"
            + "e(v)){\n          if(/percentRemaining|remainingPercent|remaining_percent/i.test(key))return clamp(v<=1?v*100:v);\n          if(/percentUsed|usedPercent|usagePercent|used_percent/i.t"
            + "est(key))return clamp(100-(v<=1?v*100:v));}}\n      var used=null,total=null;\n      keys.forEach(function(key){var v=o[key];if(typeof v!=='number')return;\n        if(/^(used|usage|c"
            + "onsumed)$/i.test(key))used=v;\n        if(/^(limit|total|allowance|quota|cap)$/i.test(key))total=v;});\n      if(used!=null&&total>0&&used<=total)return clamp(100-used/total*100);\n  "
            + "    for(var b2=0;b2<keys.length;b2++){var r=walk(o[keys[b2]],depth+1);if(r>=0)return r;}\n      return -1;}\n    try{for(var s2=0;s2<localStorage.length;s2++){var lk=localStorage.key"
            + "(s2);\n      if(!KW.test(lk||''))continue;var raw=localStorage.getItem(lk)||'';\n      var p2=parse(raw);if(p2>=0)return p2;\n      try{var r2=walk(JSON.parse(raw),0);if(r2>=0)return "
            + "r2;}catch(e){}}}catch(e){}\n    return -1;\n  }catch(e){return -1;}})()";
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
