'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
const test = require('node:test');
const assert = require('node:assert');
const { buildPageScript } = require('../app/page-script');

test('enter script honours both modes, Shift opposite', () => {
  for (const enterToSend of [true, false]) {
    const s = buildPageScript({ enterToSend });
    assert.ok(s.includes('"enterToSend":' + enterToSend));
    assert.ok(s.includes('var wantSend = enterToSend !== !!ev.shiftKey'));
    assert.ok(s.includes('ev.isComposing'));
    assert.ok(s.includes('insertNewline'));
    assert.ok(s.includes('findSendButton(el)'));
  }
});
