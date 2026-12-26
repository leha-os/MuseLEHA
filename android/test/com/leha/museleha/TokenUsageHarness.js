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

// ---- FETCH_SCRIPT (1.9.5 background subscription fetch) ----
const FETCH = extract('FETCH_SCRIPT');
function runFetch(scenario) {
  const store = Object.assign({}, scenario.store || {});
  global.window = {};
  global.self = scenario.nextF ? { __next_f: scenario.nextF } : {};
  global.location = { hostname: 'muse.ai', pathname: '/chat/abc',
    search: '', href: 'https://muse.ai/chat/abc' };
  global.localStorage = {
    getItem: k => (k in store ? store[k] : null),
    setItem: (k, v) => { store[k] = String(v); },
    removeItem: k => { delete store[k]; },
    length: 0, key: () => null,
  };
  global.document = {
    body: { innerText: '' },
    querySelectorAll: sel => {
      if (sel.includes('script[src]')) {
        return (scenario.scripts || []).map(src => ({ src }));
      }
      if (sel.includes('link')) {
        return (scenario.links || []).map(href => ({ href }));
      }
      if (sel.includes('script')) {
        return (scenario.inline || [])
          .map(textContent => ({ textContent }));
      }
      return [];
    },
    getElementById: () => scenario.nextData
      ? { textContent: JSON.stringify(scenario.nextData) } : null,
  };
  global.performance = { getEntriesByType: () => scenario.resources || [] };
  const calls = [];
  global.fetch = async (url, opts = {}) => {
    calls.push({ url: String(url), opts });
    const r = scenario.respond(String(url), opts);
    return { ok: r.status >= 200 && r.status < 300, status: r.status,
      text: async () => r.body || '' };
  };
  return Promise.resolve(eval(FETCH))
    .then(pct => ({ pct, calls, store,
      diag: global.window.__muselehaTokenDiag }));
}
const ID1 = 'a'.repeat(48), ID2 = 'b'.repeat(48);
(async () => {
  // Stale cached id: POST 200 HTML (no percentUsed) must rediscover,
  // not return final -1 (the pre-1.9.5 bug). Chunk uses
  // createServerReference with ')' in args before the action name.
  let r = await runFetch({
    store: { 'museleha.subscriptionActionId': ID1 },
    scripts: ['https://muse.ai/_next/static/chunks/main-1.js'],
    respond: (url, opts) => {
      if (opts.method === 'POST') {
        return opts.headers['Next-Action'] === ID2
          ? { status: 200, body: '1:{"percentUsed":37}' }
          : { status: 200, body: '<html>chat</html>' };
      }
      if (url.endsWith('main-1.js')) return { status: 200, body:
        'x=createServerReference("' + ID2 + '",callServer,void 0,'
        + 'findSourceMapURL,"fetchSubscriptionAction")' };
      return { status: 404, body: '' };
    },
  });
  check('fetch stale cache rediscovers', r.pct, 63);
  check('fetch caches new id',
    r.store['museleha.subscriptionActionId'], ID2);
  check('fetch posts to current route first',
    r.calls.find(c => c.opts.method === 'POST').url, '/chat/abc');
  check('fetch sends flight Accept header',
    r.calls.find(c => c.opts.method === 'POST').opts.headers.Accept,
    'text/x-component');

  // Lazy Settings chunk only in _buildManifest: discovery must find it.
  r = await runFetch({
    scripts: ['https://muse.ai/_next/static/chunks/main-1.js'],
    nextData: { buildId: 'BUILD9' },
    respond: (url, opts) => {
      if (opts.method === 'POST') return { status: 200,
        body: '0:{"subscription":{"percentUsed":92}}' };
      if (url.includes('_buildManifest')) return { status: 200, body:
        'self.__BUILD_MANIFEST={"/":['
        + '"static/chunks/settings-9.js"]} ' };
      if (url.endsWith('settings-9.js')) return { status: 200, body:
        'createServerReference("' + ID1 + '",s,void 0,f,'
        + '"fetchSubscriptionAction")' };
      if (url === '/') return { status: 200, body: '<html></html>' };
      return { status: 404, body: '' };
    },
  });
  check('fetch build-manifest discovery', r.pct, 8);

  // No action anywhere: same-origin REST fallback, remainingPercent.
  r = await runFetch({
    respond: url => url === '/api/subscription'
      ? { status: 200, body: '{"remainingPercent":42}' }
      : { status: 404, body: '' },
  });
  check('fetch REST fallback', r.pct, 42);

  // Nothing readable: honest -1, never a guessed number, with
  // a diagnostics reason for the Token menu.
  r = await runFetch({ respond: () => ({ status: 404, body: '' }) });
  check('fetch unknown -> -1', r.pct, -1);
  check('fetch diag reason not-found',
    r.diag.reason.includes('không tìm thấy fetchSubscriptionAction'), true);

  // RSC flight embedded percent: no action fetch needed.
  r = await runFetch({
    nextF: [[1, 'x{"subscription":{"percentUsed":21}}']],
    respond: () => ({ status: 404, body: '' }),
  });
  check('fetch RSC embedded', r.pct, 79);
  check('fetch RSC source', r.diag.source, 'rsc/next-data');
  check('fetch RSC no network', r.calls.length, 0);

  // Webpack runtime-map lazy Settings chunk (Android previously
  // never queued pair urls, so discovery always failed).
  const pairs = ['7777:"abcdef0123"'];
  for (let i = 0; i < 9; i++) pairs.push((1000 + i) + ':"0123456789"');
  r = await runFetch({
    scripts: ['https://muse.ai/_next/static/chunks/webpack-runtime.js'],
    respond: (url, opts) => {
      if (opts.method === 'POST') {
        return { status: 200, body: '1:{"percentUsed":37}' };
      }
      if (url.includes('webpack-runtime')) return { status: 200, body:
        'var u="static/chunks/"+id+"."+h+".js";var m={' +
        pairs.join(',') + '};' };
      if (url.includes('7777.abcdef0123')) return { status: 200, body:
        'createServerReference("' + ID1 + '",s,void 0,f,' +
        '"fetchSubscriptionAction")' };
      return { status: 404, body: '' };
    },
  });
  check('fetch webpack-pair lazy chunk', r.pct, 63);

  // Wrong candidate id first, right one second.
  r = await runFetch({
    scripts: ['https://muse.ai/_next/static/chunks/settings-1.js'],
    respond: (url, opts) => {
      if (opts.method === 'POST') {
        return opts.headers['Next-Action'] === ID2
          ? { status: 200, body: '1:{"percentUsed":10}' }
          : { status: 404, body: '' };
      }
      if (url.includes('settings-1')) return { status: 200, body:
        'createServerReference("' + ID1 + '",s,void 0,f,' +
        '"fetchSubscriptionAction");' +
        'createServerReference("' + ID2 + '",s,void 0,f,' +
        '"fetchSubscriptionAction")' };
      return { status: 404, body: '' };
    },
  });
  check('fetch wrong-then-right candidate', r.pct, 90);
  check('fetch caches right candidate',
    r.store['museleha.subscriptionActionId'], ID2);

  // Discovered /api endpoint fallback.
  r = await runFetch({
    scripts: ['https://muse.ai/_next/static/chunks/main-1.js'],
    respond: url => {
      if (url.includes('main-1')) return { status: 200,
        body: 'fetch("/api/account/usage-summary")' };
      if (url === '/api/account/usage-summary') return { status: 200,
        body: '{"percentUsed":55}' };
      return { status: 404, body: '' };
    },
  });
  check('fetch discovered api endpoint', r.pct, 45);

  // 401 diagnostics: signed-out reason, honest -1.
  r = await runFetch({
    store: { 'museleha.subscriptionActionId': ID1 },
    respond: (url, opts) => opts.method === 'POST'
      ? { status: 401, body: '' } : { status: 404, body: '' },
  });
  check('fetch 401 -> -1', r.pct, -1);
  check('fetch diag 401', r.diag.reason.includes('401'), true);


  // ---- LIGHT_SCRIPT two meters (supplementary must be extracted) ----
  const LIGHT = extract('LIGHT_SCRIPT');
  async function runLight(bodyText, nextF) {
    global.window = nextF ? { __next_f: nextF } : {};
    global.self = global.window;
    global.location = { hostname: 'muse.ai', pathname: '/chat/x' };
    global.localStorage = { getItem: () => null, setItem: () => {},
      removeItem: () => {}, length: 0, key: () => null };
    global.document = { body: { innerText: bodyText },
      getElementById: () => null, querySelectorAll: () => [] };
    return eval(LIGHT);
  }
  let lm = await runLight('Free plan 100% used Weekly limit resets Dec 18 ' +
    'Additional tokens 0% used (31B tokens left), Never expires');
  check('light weekly 0', lm.weekly, 0);
  check('light additional 100', lm.additional, 100);
  check('light additional unlimited', lm.additionalUnlimited, true);
  lm = await runLight('Weekly limit 100% used Bonus tokens 25% used, never expires');
  check('light bonus label additional', lm.additional, 75);
  lm = await runLight('chat', [[1,
    '{"percentUsed":100,"additionalPercentUsed":10}']]);
  check('light flight weekly', lm.weekly, 0);
  check('light flight additionalPercentUsed', lm.additional, 90);
  lm = await runLight('chat', [[1,
    '{"weeklyPercentRemaining":94,"additionalPercentRemaining":88}']]);
  check('light flight weekly remaining', lm.weekly, 94);
  check('light flight additional remaining', lm.additional, 88);

  console.log(`TokenUsageHarness total ${pass}/${pass + fail} PASS`);
  process.exit(fail ? 1 : 0);
})();
