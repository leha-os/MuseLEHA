// Extracts TokenUsage.SCRIPT string literals from the Java source and
// runs it against stub DOMs shaped like the real muse.ai Usage UI.
const fs = require('fs');
const src = fs.readFileSync(__dirname + '/../../../../java/com/leha/museleha/TokenUsage.java', 'utf8');
function extract(name) {
  const start = src.indexOf('String ' + name);
  const end = src.indexOf(';', src.indexOf('")', start) + 2);
  const seg = src.slice(start, src.indexOf('\n\n', start));
  const lits = seg.match(/"(?:[^"\\]|\\.)*"/g) || [];
  return lits.map(s => JSON.parse(s)).join('');
}
const SCRIPT = extract('SCRIPT');
let pass = 0, fail = 0;
function check(name, got, want) {
  if (got === want) { pass++; } else { fail++; console.log('FAIL', name, 'got', got, 'want', want); }
}
function run(bodyText, opts = {}) {
  global.document = {
    body: { innerText: bodyText },
    querySelectorAll: (sel) => {
      if (sel.includes('dialog')) return opts.dialogs || [];
      if (sel === 'script') return opts.scripts || [];
      if (sel.includes('progressbar')) return opts.bars || [];
      return [];
    },
  };
  global.localStorage = opts.localStorage || { length: 0, key: () => null, getItem: () => null };
  return eval(SCRIPT);
}
// Real Usage dialog shapes (public reports, Dec 2026)
check('free 21% used + additional 0%',
  run('Settings\nGeneral\nUsage\nFree plan\n21% used\nWeekly limit resets on Dec 18\nAdditional tokens\n0% used (31B tokens left)\nNever expires\nUpgrade'), 79);
check('maximum 92% used + additional 10%',
  run('Usage\nMaximum plan\n92% used (222M tokens left, weekly limit resets Nov 21)\nAdditional tokens\n10% used (1.7B tokens left, never expires)'), 8);
check('100% used weekly, additional separate',
  run('Usage\nFree plan\n100% used\nWeekly limit resets Dec 17\nAdditional tokens\n6% used (18B tokens left)'), 0);
check('chat page no usage -> -1',
  run('New chat\nHello, I used 50% of my budget today\nSend'), -1);
check('additional only -> not weekly',
  run('Additional tokens\n0% used (31B tokens left)\nNever expires'), -1);
check('embedded percentUsed',
  run('chat', { scripts: [{ textContent: 'x{"percentUsed":37,"tier":"HATCH_FREE"}' }] }), 63);
check('embedded remainingPercent fraction',
  run('chat', { scripts: [{ textContent: '"remainingPercent":0.42' }] }), 42);
check('dialog portal',
  run('chat page', { dialogs: [{ innerText: 'Usage\nPower plan\n40% used\nWeekly limit resets on Jan 2\nAdditional tokens\n5% used' }] }), 60);
console.log(`TokenUsageHarness ${pass}/${pass + fail} PASS`);
process.exit(fail ? 1 : 0);
