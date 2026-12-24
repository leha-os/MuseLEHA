const test=require('node:test');const assert=require('node:assert');const fs=require('fs');const path=require('path');
const read=f=>fs.readFileSync(path.join(__dirname,'..','app',f),'utf8');
test('no auto reload loops',()=>{
 const r=read('renderer.js'),m=read('main.js');
 assert.ok(!/retry\('Trang|setTimeout\(\(\) => reloadActivePage/.test(r));
 assert.ok(!r.includes("wv.reload(); } catch (_) { retry"));
 assert.ok(m.includes('__muselehaCrashAt'));
 assert.ok(m.includes('tokenOnly'));
 assert.ok(!m.includes("did-navigate-in-page', (_e, url, isMainFrame) => {\n    if (isMainFrame) injectAutomation"));
 assert.ok(r.includes('300000'));
});
