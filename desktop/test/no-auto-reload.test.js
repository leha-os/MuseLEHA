const test=require('node:test');const assert=require('node:assert');const fs=require('fs');const path=require('path');
const read=f=>fs.readFileSync(path.join(__dirname,'..','app',f),'utf8');
test('no auto reload or polling loops',()=>{const r=read('renderer.js'),m=read('main.js'),p=read('page-script.js');
assert.ok(!/setInterval\([^)]*(scanTokenUsage|scheduleTokenRefresh)/.test(r));assert.ok(r.includes('scheduleTokenRefresh'));assert.ok(!/setInterval\(\(\) => \{[^}]*extractTabName/.test(r));
assert.ok(!m.includes('wc.loadURL(a2.lastUrl'));assert.ok(!m.includes("did-finish-load', () => injectAutomation"));assert.ok(!m.includes('setInterval(function () { tryRestore'));
assert.ok(!p.includes('setInterval(reportChatName'));assert.ok(m.includes('manual reload only'));});
