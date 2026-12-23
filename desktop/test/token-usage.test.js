'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
const test = require('node:test');
const assert = require('node:assert');
const TokenUsage = require('../app/token-usage');

test('remaining percent forms', () => {
  assert.strictEqual(TokenUsage.parseText('82% remaining'), 82);
  assert.strictEqual(TokenUsage.parseText('Còn lại 35%'), 35);
  assert.strictEqual(TokenUsage.parseText('18% used'), 82);
  assert.strictEqual(TokenUsage.parseText('Đã dùng 70%'), 30);
  assert.strictEqual(TokenUsage.parseText('200 / 1000 tokens'), 80);
  assert.strictEqual(TokenUsage.parseText('hello 50%'), -1);
});
test('levels and label', () => {
  assert.strictEqual(TokenUsage.level(-1), 'unknown');
  assert.strictEqual(TokenUsage.level(10), 'low');
  assert.strictEqual(TokenUsage.level(50), 'mid');
  assert.strictEqual(TokenUsage.level(51), 'high');
  assert.strictEqual(TokenUsage.label(-1), '--');
  assert.strictEqual(TokenUsage.label(82), '82%');
  assert.ok(TokenUsage.SCRIPT.includes('progressbar'));
});
