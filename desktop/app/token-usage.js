'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/**
 * Remaining-token percent reader (option 1 badge + option 2 ring).
 * The Muse page does not expose a documented usage API to shells, so
 * this scans only account chrome (header/nav/aside/dialog/menu and
 * usage-labelled elements), never chat content, plus usage-like
 * localStorage keys. Unknown stays unknown (-1 -> "--" badge).
 */
(function (root, factory) {
  const api = factory();
  if (typeof module === 'object' && module.exports) module.exports = api;
  else root.TokenUsage = api;
})(typeof self !== 'undefined' ? self : this, function () {
  function clamp(n) {
    n = Math.round(Number(n));
    return Number.isFinite(n) ? Math.max(0, Math.min(100, n)) : -1;
  }
  function parseText(text) {
    const s = String(text || '').replace(/\s+/g, ' ');
    let m = s.match(/(\d{1,3}(?:[.,]\d+)?)\s*%\s*(remaining|left|còn lại|con lai)/i)
      || s.match(/(remaining|left|còn lại|con lai|còn|con)\D{0,24}?(\d{1,3}(?:[.,]\d+)?)\s*%/i);
    if (m) return clamp(parseFloat(String(m[2] && /^\d/.test(m[2]) ? m[2] : m[1]).replace(',', '.')));
    m = s.match(/(\d{1,3}(?:[.,]\d+)?)\s*%\s*(used|đã dùng|da dung|đã sử dụng)/i)
      || s.match(/(used|đã dùng|da dung|đã sử dụng)\D{0,24}?(\d{1,3}(?:[.,]\d+)?)\s*%/i);
    if (m) {
      const used = parseFloat(String(m[2] && /^\d/.test(m[2]) ? m[2] : m[1]).replace(',', '.'));
      return clamp(100 - used);
    }
    m = s.match(/([\d.,]+)\s*(?:\/|of|trên)\s*([\d.,]+)\s*(tokens?|credits?|lượt|tin nhắn)/i);
    if (m) {
      const used = parseFloat(m[1].replace(/[.,](?=\d{3}\b)/g, '').replace(',', '.'));
      const total = parseFloat(m[2].replace(/[.,](?=\d{3}\b)/g, '').replace(',', '.'));
      if (total > 0 && used >= 0 && used <= total) return clamp(100 - used / total * 100);
    }
    return -1;
  }
  function level(pct) {
    if (pct == null || pct < 0) return 'unknown';
    if (pct < 20) return 'low';
    if (pct <= 50) return 'mid';
    return 'high';
  }
  function label(pct) {
    return pct == null || pct < 0 ? '--' : clamp(pct) + '%';
  }
  // Self-contained page script: returns remaining percent or -1.
  const SCRIPT = `(function(){try{
    var KW=/(usage|token|subscription|allowance|credit|quota|plan|gói|hạn mức|dung lượng|còn lại)/i;
    function clamp(n){n=Math.round(Number(n));return isFinite(n)?Math.max(0,Math.min(100,n)):-1;}
    function parse(s){s=String(s||'').replace(/\\s+/g,' ');
      var m=s.match(/(\\d{1,3}(?:[.,]\\d+)?)\\s*%\\s*(remaining|left|còn lại|con lai)/i)
        ||s.match(/(remaining|left|còn lại|con lai|còn|con)\\D{0,24}?(\\d{1,3}(?:[.,]\\d+)?)\\s*%/i);
      if(m)return clamp(parseFloat(String(m[2]&&/^\\d/.test(m[2])?m[2]:m[1]).replace(',','.')));
      m=s.match(/(\\d{1,3}(?:[.,]\\d+)?)\\s*%\\s*(used|đã dùng|da dung|đã sử dụng)/i)
        ||s.match(/(used|đã dùng|da dung|đã sử dụng)\\D{0,24}?(\\d{1,3}(?:[.,]\\d+)?)\\s*%/i);
      if(m)return clamp(100-parseFloat(String(m[2]&&/^\\d/.test(m[2])?m[2]:m[1]).replace(',','.')));
      m=s.match(/([\\d.,]+)\\s*(?:\\/|of|trên)\\s*([\\d.,]+)\\s*(tokens?|credits?|lượt|tin nhắn)/i);
      if(m){var u=parseFloat(m[1].replace(/[.,](?=\\d{3}\\b)/g,'').replace(',','.')),
        t=parseFloat(m[2].replace(/[.,](?=\\d{3}\\b)/g,'').replace(',','.'));
        if(t>0&&u>=0&&u<=t)return clamp(100-u/t*100);}
      return -1;}
    var texts=[];
    var sel='header,nav,aside,[role="banner"],[role="navigation"],[role="complementary"],[role="dialog"],[role="menu"]';
    document.querySelectorAll(sel).forEach(function(el){
      texts.push(el.innerText||'');
      el.querySelectorAll('[aria-label],[title]').forEach(function(x){
        texts.push(x.getAttribute('aria-label')||'');texts.push(x.getAttribute('title')||'');});
    });
    document.querySelectorAll('[aria-label],[title],[data-testid]').forEach(function(x){
      var a=(x.getAttribute('aria-label')||'')+' '+(x.getAttribute('title')||'')+' '+(x.getAttribute('data-testid')||'');
      if(KW.test(a)){texts.push(a);texts.push(x.innerText||'');}
    });
    if(/settings|account|subscription|usage|billing|plan/i.test(location.pathname)){
      texts.push((document.body&&document.body.innerText||'').slice(0,20000));
    }
    for(var i=0;i<texts.length;i++){var p=parse(texts[i]);if(p>=0)return p;}
    var bars=document.querySelectorAll('[role="progressbar"],progress');
    for(var j=0;j<bars.length;j++){var b=bars[j],ctx='',n=b;
      for(var k=0;k<4&&n;k++){ctx+=' '+(n.getAttribute&&((n.getAttribute('aria-label')||'')+' '+(n.className||''))||'');n=n.parentElement;}
      if(!KW.test(ctx))continue;
      var now=parseFloat(b.getAttribute('aria-valuenow')||b.value);
      var max=parseFloat(b.getAttribute('aria-valuemax')||b.max||100);
      if(isFinite(now)&&max>0){var usedPct=now/max*100;
        return clamp(/remaining|left|còn/i.test(ctx)?usedPct:100-usedPct);}}
    function walk(o,depth){if(!o||depth>4||typeof o!=='object')return -1;
      var keys=Object.keys(o);
      for(var a=0;a<keys.length;a++){var key=keys[a],v=o[key];
        if(typeof v==='number'&&isFinite(v)){
          if(/percentRemaining|remainingPercent|remaining_percent/i.test(key))return clamp(v<=1?v*100:v);
          if(/percentUsed|usedPercent|usagePercent|used_percent/i.test(key))return clamp(100-(v<=1?v*100:v));}}
      var used=null,total=null;
      keys.forEach(function(key){var v=o[key];if(typeof v!=='number')return;
        if(/^(used|usage|consumed)$/i.test(key))used=v;
        if(/^(limit|total|allowance|quota|cap)$/i.test(key))total=v;});
      if(used!=null&&total>0&&used<=total)return clamp(100-used/total*100);
      for(var b2=0;b2<keys.length;b2++){var r=walk(o[keys[b2]],depth+1);if(r>=0)return r;}
      return -1;}
    try{for(var s2=0;s2<localStorage.length;s2++){var lk=localStorage.key(s2);
      if(!KW.test(lk||''))continue;var raw=localStorage.getItem(lk)||'';
      var p2=parse(raw);if(p2>=0)return p2;
      try{var r2=walk(JSON.parse(raw),0);if(r2>=0)return r2;}catch(e){}}}catch(e){}
    return -1;
  }catch(e){return -1;}})()`;
  return { clamp, parseText, level, label, SCRIPT };
});
