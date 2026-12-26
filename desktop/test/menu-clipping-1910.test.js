// 1.9.10 audit: Menu two-line rows must not clip or ellipsize titles.
const test = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const path = require('node:path');
const root = path.join(__dirname, '..', '..');
const read = p => fs.readFileSync(path.join(root, p), 'utf8');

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
  assert.ok(rowFn.includes('s.setEllipsize(null)'));
});

test('Menu cells wrap height, no fixed 44dp cell', () => {
  const acc = read('android/java/com/leha/museleha/AccountActivity.java');
  const grid = acc.slice(acc.indexOf('private void menuGrid'));
  assert.ok(!grid.slice(0, 2600).includes('Ui.dp(this, rowDp)'));
  assert.ok(grid.includes('WRAP_CONTENT, 1f'));
  assert.ok(!acc.includes('row.setMinimumHeight(0)'));
});

test('Desktop menu labels wrap, no ellipsis', () => {
  const css = read('desktop/app/styles.css');
  assert.ok(css.includes('.menu-label,.menu-row .sub,.row-item .sub{white-space:normal'));
  assert.ok(/\.menu-row\{[^}]*min-height:52px/.test(css));
  assert.ok(/\.menu-row\{[^}]*white-space:normal/.test(css));
});

test('version 1.9.10 / versionCode 37 everywhere', () => {
  assert.ok(read('version.properties').includes('versionName=1.9.10'));
  assert.ok(read('version.properties').includes('versionCode=37'));
  assert.ok(read('android/AndroidManifest.xml').includes('android:versionCode="37"'));
  assert.strictEqual(JSON.parse(read('package.json')).version, '1.9.10');
});
