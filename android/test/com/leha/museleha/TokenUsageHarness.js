// Extracts TokenUsage.FETCH_SCRIPT from the Java source and runs
// the LIGHT token attempt against stubs: one POST with the cached
// fetchSubscriptionAction id, weekly+additional pair out, no chunk
// scan / REST probing / navigation ever.
const fs = require('fs');
const src = fs.readFileSync(__dirname + '/../../../../java/com/leha/museleha/TokenUsage.java', 'utf8');
function extract(name) {
  const start = src.indexOf('String ' + name);
  const seg = src.slice(start, src.indexOf('\n\n', start));
  const lits = seg.match(/"(?:[^"\\]|\\.)*"/g) || [];
  return lits.map(s => JSON.parse(s)).join('');
}
const FETCH = extract('FETCH_SCRIPT');
let pass = 0, fail = 0;
function check(name, got, want) {
  if (got === want) { pass++; } else { fail++; console.log('FAIL', name, 'got', got, 'want', want); }
}
function runFetch(scenario) {
  const store = Object.assign({}, scenario.store || {});
  global.window = {};
  global.self = {};
  global.location = { hostname: scenario.hostname || 'muse.ai',
    pathname: '/chat/abc', search: '', href: 'https://muse.ai/chat/abc' };
  global.localStorage = {
    getItem: k => (k in store ? store[k] : null),
    setItem: (k, v) => { store[k] = String(v); },
    removeItem: k => { delete store[k]; },
    length: 0, key: () => null,
  };
  global.document = {
    querySelectorAll: sel => sel.includes('script')
      ? (scenario.inline || []).map(textContent => ({ textContent }))
      : [],
  };
  const calls = [];
  global.fetch = async (url, opts = {}) => {
    calls.push({ url: String(url), opts });
    const r = scenario.respond(String(url), opts);
    return { ok: r.status >= 200 && r.status < 300, status: r.status,
      text: async () => r.body || '' };
  };
  return Promise.resolve(eval(FETCH))
    .then(pair => ({ pair, calls, store,
      diag: global.window.__muselehaTokenDiag }));
}
const ID1 = 'a'.repeat(48), ID2 = 'b'.repeat(48);
const cached = { 'museleha.subscriptionActionId': ID1 };
(async () => {
  let r = await runFetch({ store: cached, respond: () => ({ status: 200,
    body: '1:{"percentUsed":21,"additionalPercentUsed":0,"tier":"FREE"}' }) });
  check('pair percentUsed+additionalPercentUsed', r.pair, '79,100');
  check('single POST only', r.calls.length, 1);
  check('POST current route', r.calls[0].url, '/chat/abc');
  check('POST Next-Action cached id', r.calls[0].opts.headers['Next-Action'], ID1);
  check('diag source action-cache', r.diag.source, 'action-cache');

  r = await runFetch({ store: cached, respond: () => ({ status: 200,
    body: '{"weekly":{"percentUsed":40},"additional":{"percentUsed":10}}' }) });
  check('pair nested weekly/additional', r.pair, '60,90');
  r = await runFetch({ store: cached, respond: () => ({ status: 200,
    body: '{"additional":{"percentUsed":0},"weekly":{"percentUsed":92}}' }) });
  check('pair nested additional first', r.pair, '8,100');

  r = await runFetch({ store: cached, respond: () => ({ status: 200,
    body: '{"weeklyPercentRemaining":63,"additionalPercent":25}' }) });
  check('pair weeklyRemaining+additionalPercent', r.pair, '63,75');
  r = await runFetch({ store: cached, respond: () => ({ status: 200,
    body: '{"percentUsed":0.21,"additionalPercentRemaining":0.5}' }) });
  check('pair fractions', r.pair, '79,50');
  r = await runFetch({ store: cached, respond: () => ({ status: 200,
    body: '{"additionalTokens":{"percentUsed":6},"subscription":{"percentUsed":100}}' }) });
  check('pair additionalTokens+subscription', r.pair, '0,94');

  r = await runFetch({ store: cached, respond: () => ({ status: 200,
    body: '1:{"percentUsed":37}' }) });
  check('weekly only, additional -1', r.pair, '63,-1');

  r = await runFetch({ respond: () => ({ status: 200, body: '{}' }) });
  check('no cache -> -1,-1', r.pair, '-1,-1');
  check('no cache -> zero network (no chunk scan)', r.calls.length, 0);
  check('no cache diag', r.diag.reason.includes('đã lưu'), true);

  r = await runFetch({
    inline: ['x=createServerReference("' + ID2
      + '",callServer,void 0,findSourceMapURL,"fetchSubscriptionAction")'],
    respond: (url, opts) => opts.headers['Next-Action'] === ID2
      ? { status: 200, body: '{"percentUsed":10,"additionalPercentUsed":20}' }
      : { status: 404, body: '' },
  });
  check('inline id pair', r.pair, '90,80');
  check('inline id cached', r.store['museleha.subscriptionActionId'], ID2);
  check('inline single POST', r.calls.length, 1);

  r = await runFetch({ store: cached,
    respond: () => ({ status: 200, body: '<html>chat</html>' }) });
  check('stale -> -1,-1', r.pair, '-1,-1');
  check('stale single POST, no retry/scan', r.calls.length, 1);
  check('stale id dropped', r.store['museleha.subscriptionActionId'], undefined);

  r = await runFetch({ store: cached,
    respond: () => ({ status: 401, body: '' }) });
  check('401 -> -1,-1', r.pair, '-1,-1');
  check('401 diag', r.diag.reason.includes('401'), true);
  check('401 keeps cached id', r.store['museleha.subscriptionActionId'], ID1);
  check('401 single POST', r.calls.length, 1);

  r = await runFetch({ store: cached, hostname: 'example.com',
    respond: () => ({ status: 200, body: '{"percentUsed":1}' }) });
  check('wrong host -> -1,-1', r.pair, '-1,-1');
  check('wrong host zero network', r.calls.length, 0);

  for (const banned of ['_next/static', '/api/subscription',
      'buildManifest', 'getEntriesByType', 'OPEN_USAGE',
      'FETCH_POLL', 'weekly limit resets']) {
    check('no deep-scan token: ' + banned, src.includes(banned), false);
  }

  console.log(`TokenUsageHarness total ${pass}/${pass + fail} PASS`);
  process.exit(fail ? 1 : 0);
})();
