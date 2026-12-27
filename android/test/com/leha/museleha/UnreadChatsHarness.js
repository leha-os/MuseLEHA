// DOM-sample harness for UnreadChats.SCRIPT (1.9.17): blue unread
// dot beside chat name (Ha screenshot), aria unread, numeric
// badge, dedupe by href, green presence dot excluded, unknown -1.
const fs = require('fs');
const java = fs.readFileSync(__dirname +
  '/../../../../java/com/leha/museleha/UnreadChats.java', 'utf8');
const parts = [...java.matchAll(/"((?:[^"\\]|\\.)*)"/g)]
  .map(m => JSON.parse('"' + m[1] + '"'));
const start = parts.findIndex(x => x.startsWith('(function'));
const script = parts.slice(start).join('');
if (!script.startsWith('(function')) throw new Error('script not found');

function el(o) {
  o = Object.assign({children: [], innerText: '', className: '',
    attrs: {}, parentElement: null, _cs: null}, o);
  o.getAttribute = k => (k in o.attrs ? o.attrs[k] : null);
  o.closest = sel => {
    let n = o;
    while (n) {
      if (sel.includes('a[href]') && n.tag === 'a' && n.href) return n;
      if (sel.includes('data-conversation-id') && n.attrs &&
          n.attrs['data-conversation-id']) return n;
      if (sel.includes('listitem') && (n.tag === 'li' ||
          n.attrs.role === 'listitem' || n.tag === 'button')) return n;
      n = n.parentElement;
    }
    return null;
  };
  o.querySelectorAll = () => o._kids || [];
  return o;
}
function dot(bg, parent) {
  const d = el({tag: 'span', parentElement: parent,
    _cs: {width: '9px', height: '9px', backgroundColor: bg,
      borderTopLeftRadius: '9999px'}});
  return d;
}
function run(setup) {
  const all = setup.all || [], links = setup.links || [],
        marks = setup.marks || [];
  global.document = {querySelectorAll: sel =>
    sel === 'a[href]' ? links :
    sel.startsWith('span,div') ? all : marks};
  global.getComputedStyle = e => e._cs;
  return JSON.parse(eval(script)).count;
}
let checks = 0;
function eq(want, got, what) {
  checks++;
  if (want !== got) throw new Error(what + ': want ' + want + ' got ' + got);
}
// Two blue dots in two chat rows + one green presence dot.
const row1 = el({tag: 'li', innerText: 'MuseLEHA\ntin mới'});
const row2 = el({tag: 'li', innerText: 'Đội Muse\n...'});
const row3 = el({tag: 'li', innerText: 'Main\nđang mở'});
eq(2, run({all: [dot('rgb(37, 99, 235)', row1),
  dot('rgb(0, 122, 255)', row2),
  dot('rgb(34, 197, 94)', row3)]}), 'blue dots count, green excluded');
// Same conversation link twice with dot: dedupe by href.
const a1 = el({tag: 'a', href: 'https://muse.ai/chat/abc',
  attrs: {href: '/chat/abc'}});
const a2 = el({tag: 'a', href: 'https://muse.ai/chat/abc',
  attrs: {href: '/chat/abc'}});
eq(1, run({all: [dot('rgb(37,99,235)', a1), dot('rgb(37,99,235)', a2)],
  links: [a1, a2]}), 'dedupe href');
// Aria numeric.
const m = el({tag: 'div', attrs: {'aria-label': '3 unread conversations'}});
eq(3, run({marks: [m]}), 'aria numeric');
// Numeric badge inside conversation link.
const badge = el({tag: 'span', innerText: '2'});
const a3 = el({tag: 'a', href: 'https://muse.ai/chat/xyz',
  attrs: {href: '/chat/xyz'}, _kids: [badge]});
eq(1, run({links: [a3]}), 'numeric badge in link');
// No list at all: unknown.
eq(-1, run({}), 'unknown -1');
// List present, no unread: 0 (badge hidden).
const a4 = el({tag: 'a', href: 'https://muse.ai/chat/ok',
  attrs: {href: '/chat/ok'}});
eq(0, run({links: [a4]}), 'zero hides');
console.log('UnreadChatsHarness: ' + checks + ' checks OK');
