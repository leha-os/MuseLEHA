// 1.9.10 audit: Menu two-line rows must not clip or ellipsize titles.
const test = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const path = require('node:path');
const root = path.join(__dirname, '..', '..');
const read = p => fs.readFileSync(path.join(root, p), 'utf8').replace(/\r\n/g, '\n');

test('Android two-line row min height fits both text lines', () => {
  const ui = read('android/java/com/leha/museleha/Ui.java');
  const two = Number(ui.match(/TWO_LINE_ROW_MIN_DP = (\d+)/)[1]);
  const rowSp = Number(ui.match(/ROW_TEXT_SP = ([\d.]+)f/)[1]);
  const secSp = Number(ui.match(/SECONDARY_SP = ([\d.]+)f/)[1]);
  // line heights at 1.35x (Vietnamese diacritics) + 6+6 padding + 2 gap
  assert.ok(two >= Math.ceil(rowSp * 1.35 + secSp * 1.35 + 14),
    `two-line min ${two}dp too small for ${rowSp}+${secSp}sp`);
  assert.ok(ui.includes('twoLine\n                ? TWO_LINE_ROW_MIN_DP'));
});

test('Android row titles/subs wrap, never ellipsize', () => {
  const ui = read('android/java/com/leha/museleha/Ui.java');
  const rowFn = ui.slice(ui.indexOf('public static LinearLayout row(Context ctx, int resId'));
  assert.ok(!rowFn.slice(0, 2600).includes('setSingleLine(true)'));
  assert.ok(rowFn.includes('t.setEllipsize(null)'));
  // Sub is built by Ui.subtext (9sp Light pale grey), which
  // itself clears ellipsize; row keeps it wrapping max 2 lines.
  assert.ok(rowFn.includes('TextView s = subtext(ctx, sub)'));
  assert.ok(ui.includes('public static TextView subtext'));
  assert.ok(/SECONDARY_SP = 9f/.test(ui));
  // Dual token: additional bold, weekly pale (strip + pair).
  const acc = read('android/java/com/leha/museleha/AccountActivity.java');
  assert.ok(acc.includes('0xBFFFFFFF'));
  assert.ok(ui.includes('tokenPair'));
  const css = read('desktop/app/styles.css');
  assert.ok(css.includes('.acc-badges.dual .token-pill.weekly'));
});

test('Menu 1.9.18 one column, max 2 layers, no duplicates', () => {
  const acc = read('android/java/com/leha/museleha/AccountActivity.java');
  const menu = acc.slice(acc.indexOf('private void buildMenuSheet'),
    acc.indexOf('private void backupRestoreSheet'));
  assert.ok(!acc.includes('private void menuGrid'));
  for (const g of ['Thường dùng', 'Tài khoản', 'Trang hiện tại',
    'Hệ thống']) assert.ok(menu.includes(g), g);
  for (const dup of ['Trạng thái token', '"Thêm tài khoản"',
    'showPanel(1)']) assert.ok(!menu.includes(dup), dup);
  assert.ok(menu.includes('openSettings(slot(), "jobs")'));
  assert.ok(menu.includes('MuseLEHA 1.9.18 · Giới thiệu'));
  assert.ok(!menu.includes('selectedBg'));
});

test('Desktop menu labels wrap, no ellipsis', () => {
  const css = read('desktop/app/styles.css');
  assert.ok(css.includes('.menu-label,.menu-row .sub,.row-item .sub{white-space:normal'));
  assert.ok(/\.menu-row\{[^}]*min-height:52px/.test(css));
  assert.ok(/\.menu-row\{[^}]*white-space:normal/.test(css));
});

test('desktop version 1.9.18 (root/Android bump is separate)', () => {
  assert.strictEqual(JSON.parse(read('desktop/package.json')).version, '1.9.18');
});
