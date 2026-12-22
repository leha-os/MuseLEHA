'use strict';
/**
 * Connector logic tests. Copyright 2026 Le Ha.
 * SPDX-License-Identifier: Apache-2.0
 */
const test = require('node:test');
const assert = require('node:assert');
const c = require('../app/connectors');

test('presets cover the required services', () => {
  const names = c.PRESETS.map((p) => p.name).join(' ');
  for (const n of ['GitHub', 'Facebook', 'Google', 'Cloudflare', 'aaPanel',
    'phpMyAdmin', 'Hosting', 'WordPress']) {
    assert.ok(names.includes(n), n);
  }
  assert.strictEqual(c.PRESETS.find((p) => p.id === 'aapanel').sensitive, true);
  assert.strictEqual(c.PRESETS.find((p) => p.id === 'github').sensitive, false);
});

test('makeConnector from preset and custom, rejects bad url', () => {
  const a = c.makeConnector({ presetId: 'cloudflare' }, 1000, 'x1');
  assert.ok(a.ok);
  assert.strictEqual(a.connector.sensitive, true);
  assert.strictEqual(a.connector.connected, false);
  const b = c.makeConnector({ name: 'Panel riêng', url: 'https://panel.example.com/', sensitive: true }, 1000, 'x2');
  assert.ok(b.ok);
  assert.ok(b.connector.id.startsWith('panel-rieng-'));
  assert.strictEqual(c.makeConnector({ name: 'X', url: 'javascript:alert(1)' }).ok, false);
  assert.strictEqual(c.makeConnector({ name: '', url: 'https://x.example' }).ok, false);
});

test('sensitive grants default to 15 minutes and expire', () => {
  const conn = c.makeConnector({ presetId: 'phpmyadmin' }, 0, 's').connector;
  const req = c.makeRequest({ slot: 2, task: 'check db' }, conn, 10000, 'r1').request;
  assert.strictEqual(req.minutes, 15);
  assert.strictEqual(req.status, 'pending');
  const grant = c.grantFromRequest(req, conn, 10000, 'g1');
  assert.strictEqual(grant.expiresAt, 10000 + 15 * 60000);
  assert.ok(c.grantActive(grant, 10000 + 14 * 60000));
  assert.ok(!c.grantActive(grant, 10000 + 16 * 60000));
  assert.strictEqual(c.activeGrant([grant], conn.id, 2, 10000).id, grant.id);
  assert.strictEqual(c.activeGrant([grant], conn.id, 3, 10000), null);
  grant.revoked = true;
  assert.ok(!c.grantActive(grant, 10000));
});

test('minutes are clamped and audit is capped newest-first', () => {
  assert.strictEqual(c.clampMinutes(99999, false), 480);
  assert.strictEqual(c.clampMinutes(0, true), 15);
  let audit = [];
  for (let i = 0; i < 5; i++) audit = c.pushAudit(audit, 'e' + i, i, 3);
  assert.deepStrictEqual(audit.map((a) => a.text), ['e4', 'e3', 'e2']);
});
