const test=require('node:test');const assert=require('node:assert');
const {sanitizeUrl,formatNavLine}=require('../app/nav-log');
const fs=require('fs');const path=require('path');
const read=f=>fs.readFileSync(path.join(__dirname,'..','app',f),'utf8');
test('nav log sanitizes url and formats line',()=>{
  assert.strictEqual(sanitizeUrl('https://muse.ai/chat/abc?token=secret#x'),'muse.ai/chat/abc');
  const line=formatNavLine('2026-12-24T00:00:00Z','nav-start',{slot:1,sameDoc:false,url:'muse.ai/'});
  assert.ok(line.includes('nav-start slot=1 sameDoc=false url=muse.ai/'));
});
test('1.9.4 reload guards',()=>{
  const m=read('main.js'),r=read('renderer.js'),pre=read('preload-page.js'),id=read('identity.js');
  assert.ok(!pre.includes('executeJavaScript(TokenUsage.OBSERVER)'),'token observer must not wrap fetch/XHR');
  assert.ok(id.includes("'meta.ai'"),'meta.ai navigation stays in-app');
  assert.ok(m.includes("logNav('nav-start'")&&m.includes("logNav('manual-reload'"));
  assert.ok(m.includes('lastStateJson'),'identical state pushes skipped');
  assert.ok(!/setInterval\([^)]*reload/.test(m+r));
  assert.ok(!m.includes('wc.reload(); }\n  wc.on')); // no crash auto-reload
});
