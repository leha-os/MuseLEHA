// Swipe-to-reply DOM/touch harness: extracts the injected script
// from SwipeReply.java and runs it against a fake DOM.
'use strict';
const fs = require('fs');
const path = require('path');
const java = fs.readFileSync(path.join(__dirname,
  '../../../../java/com/leha/museleha/SwipeReply.java'), 'utf8');
const body = java.slice(java.indexOf('public static String script()'));
let script = '';
for (const m of body.matchAll(/"((?:[^"\\]|\\.)*)"/g)) {
  script += JSON.parse('"' + m[1].replace(/\\'/g, "'") + '"');
}
// Constants concatenated in Java are not string literals; restore.
script = script.replace('var LOCK=,TRIG=,MAXT=,QMAX=;',
  'var LOCK=14,TRIG=56,MAXT=76,QMAX=200;');
if (!script.includes('__muselehaSwipeReply')) {
  throw new Error('script extraction failed');
}

class El {
  constructor(tag, text, rect) {
    this.tagName = tag.toUpperCase();
    this.innerText = text || '';
    this.textContent = text || '';
    this._rect = rect || {left:0,top:0,width:360,height:60,
      right:360,bottom:60};
    this.style = {}; this.children = []; this.parentElement = null;
    this.attrs = {}; this.value = '';
  }
  getBoundingClientRect() { return this._rect; }
  getAttribute(k) { return this.attrs[k] || null; }
  setAttribute(k, v) { this.attrs[k] = v; }
  appendChild(c) { c.parentElement = this; this.children.push(c); return c; }
  closest(sel) {
    let el = this;
    while (el) {
      if (sel.split(',').some(s => el.matches(s.trim()))) return el;
      el = el.parentElement;
    }
    return null;
  }
  matches(sel) {
    if (/^[a-z]+$/i.test(sel)) return this.tagName === sel.toUpperCase();
    const m = sel.match(/^\[([\w-]+)(?:\*="([^"]+)" i)?\]$/);
    if (m) {
      const v = this.attrs[m[1]];
      if (v == null) return false;
      return !m[2] || v.toLowerCase().includes(m[2].toLowerCase());
    }
    const eq = sel.match(/^\[([\w-]+)="([^"]+)"\]$/);
    if (eq) return this.attrs[eq[1]] === eq[2];
    return false;
  }
  querySelector(sel) {
    for (const c of this.children) {
      if (sel.split(',').some(s => c.matches(s.trim()))) return c;
      const deep = c.querySelector(sel);
      if (deep) return deep;
    }
    return null;
  }
  querySelectorAll(sel) {
    const out = [];
    const walk = el => { for (const c of el.children) {
      if (sel.split(',').some(s => c.matches(s.trim()))) out.push(c);
      walk(c); } };
    walk(this); return out;
  }
  focus() { this.focused = true; }
  scrollIntoView() {}
  dispatchEvent() { this.inputFired = true; }
  setSelectionRange(a, b) { this.sel = [a, b]; }
  click() { this.clicked = true; }
}

function setup(msgText) {
  const listeners = {};
  const bodyEl = new El('body', '', {left:0,top:0,width:400,height:800,right:400,bottom:800});
  const bubble = new El('div', msgText,
    {left:40,top:200,width:320,height:64,right:360,bottom:264});
  bubble.attrs['data-message-id'] = 'm1';
  const inner = new El('p', msgText,
    {left:56,top:216,width:288,height:32,right:344,bottom:248});
  bubble.appendChild(inner); bodyEl.appendChild(bubble);
  const composer = new El('textarea', '',
    {left:16,top:700,width:368,height:48,right:384,bottom:748});
  bodyEl.appendChild(composer);
  global.window = {};
  global.document = {
    body: bodyEl,
    createElement: t => new El(t),
    addEventListener: (type, fn) => { listeners[type] = fn; },
    querySelectorAll: sel => bodyEl.querySelectorAll(sel),
    createRange: () => ({selectNodeContents(){}, collapse(){}}),
    execCommand: () => false,
  };
  global.innerWidth = 400; global.innerHeight = 800;
  global.getSelection = () => '';
  global.Event = class { constructor(t) { this.type = t; } };
  global.HTMLTextAreaElement = function () {};
  Object.defineProperty(global.HTMLTextAreaElement, 'prototype',
    {value: {}});
  Object.defineProperty(global.HTMLTextAreaElement.prototype, 'value', {
    get() { return this._v || ''; },
    set(v) { this._v = v; this.value = v; },
  });
  eval(script);
  const fire = (type, x, y, target) => {
    const ev = {touches: [{clientX: x, clientY: y}],
      changedTouches: [{clientX: x, clientY: y}],
      target: target || inner, prevented: false,
      preventDefault() { this.prevented = true; }};
    listeners[type](ev);
    return ev;
  };
  return {bubble, inner, composer, fire};
}

let checks = 0;
function ok(cond, name) {
  checks++;
  if (!cond) throw new Error('FAIL: ' + name);
}

// 1. Right swipe past threshold -> quote in composer, cursor after.
{
  const {bubble, composer, fire} = setup('Tin cần trả lời');
  fire('touchstart', 100, 230);
  const mv = fire('touchmove', 150, 234);
  ok(bubble.style.transform === 'translateX(50px)', 'bubble follows finger');
  ok(mv.prevented, 'horizontal lock prevents scroll');
  fire('touchmove', 180, 236);
  fire('touchend', 180, 236);
  ok(composer.value === '> Tin cần trả lời\n\n',
    'quote inserted: ' + JSON.stringify(composer.value));
  ok(composer.focused, 'composer focused for immediate reply');
  ok(composer.sel && composer.sel[0] === composer.value.length,
    'cursor after quote');
}
// 2. Short swipe -> no quote, bubble returns.
{
  const {composer, fire} = setup('Ngắn');
  fire('touchstart', 100, 230);
  fire('touchmove', 130, 232);
  fire('touchend', 130, 232);
  ok(composer.value === '', 'short swipe does not quote');
}
// 3. Vertical scroll -> never locks, no quote.
{
  const {bubble, composer, fire} = setup('Cuộn dọc');
  fire('touchstart', 100, 230);
  const mv = fire('touchmove', 108, 320);
  fire('touchend', 108, 320);
  ok(!mv.prevented, 'vertical scroll not prevented');
  ok(!bubble.style.transform, 'bubble not moved on vertical scroll');
  ok(composer.value === '', 'vertical scroll does not quote');
}
// 4. Long message truncated at 200 chars.
{
  const {composer, fire} = setup('x'.repeat(300));
  fire('touchstart', 100, 230);
  fire('touchmove', 190, 232);
  fire('touchend', 190, 232);
  ok(composer.value.length < 220 && composer.value.includes('…'),
    'long quote truncated');
}
// 5. Existing draft kept after quote.
{
  const {composer, fire} = setup('Hỏi lại');
  composer.value = 'đang soạn dở';
  fire('touchstart', 100, 230);
  fire('touchmove', 190, 232);
  fire('touchend', 190, 232);
  ok(composer.value === '> Hỏi lại\n\nđang soạn dở',
    'draft preserved after quote');
}
console.log('SwipeReplyHarness: ' + checks + ' checks OK');
