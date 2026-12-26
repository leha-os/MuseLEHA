'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/**
 * WireGuard .conf import/validation (1.9.15), mirror of Android
 * WireGuard.java. Config is stored encrypted (Electron
 * safeStorage); summaries never show key material. Desktop does
 * not run a tunnel itself: guidance points to the official
 * WireGuard app with the imported conf (never fake "connected").
 */
const crypto = require('crypto');
function validKey(key) {
  const k = String(key || '').trim();
  if (k.length !== 44 || !k.endsWith('=')) return false;
  try { return Buffer.from(k, 'base64').length === 32; }
  catch (_) { return false; }
}
function validIp(ip) {
  if (!ip) return false;
  if (ip.includes(':')) return /^[0-9a-fA-F:]+$/.test(ip)
    && ip.length <= 45;
  const parts = ip.split('.');
  return parts.length === 4 && parts.every((p) =>
    /^\d{1,3}$/.test(p) && Number(p) <= 255);
}
function validCidrList(list, allowBare) {
  const s = String(list || '').trim();
  if (!s) return false;
  return s.split(',').every((part) => {
    const p = part.trim();
    if (!p) return false;
    const slash = p.indexOf('/');
    const ip = slash >= 0 ? p.slice(0, slash) : p;
    if (slash < 0 && !allowBare) return false;
    if (slash >= 0) {
      const bits = Number(p.slice(slash + 1));
      const max = ip.includes(':') ? 128 : 32;
      if (!(bits >= 0 && bits <= max)) return false;
    }
    return validIp(ip);
  });
}
function validEndpoint(endpoint) {
  const e = String(endpoint || '').trim();
  const colon = e.lastIndexOf(':');
  if (colon <= 0 || colon === e.length - 1) return false;
  let host = e.slice(0, colon);
  if (host.startsWith('[') && host.endsWith(']')) {
    host = host.slice(1, -1);
    if (!validIp(host)) return false;
  } else if (!validIp(host) && !/^[A-Za-z0-9._-]+$/.test(host)) {
    return false;
  }
  const port = Number(e.slice(colon + 1));
  return port >= 1 && port <= 65535;
}
function parse(text) {
  const c = { privateKey: '', address: '', dns: '', mtu: 0,
    publicKey: '', presharedKey: '', allowedIps: '', endpoint: '',
    persistentKeepalive: 0 };
  const fail = (error) => ({ ok: false, error, config: c });
  if (!text || !String(text).trim()) {
    return fail('Chưa có nội dung cấu hình WireGuard.');
  }
  if (String(text).length > 64 * 1024) {
    return fail('File cấu hình quá lớn.');
  }
  let section = '';
  let peers = 0;
  for (const raw of String(text).split('\n')) {
    const line = raw.trim();
    if (!line || line.startsWith('#') || line.startsWith(';')) continue;
    if (line.startsWith('[') && line.endsWith(']')) {
      section = line.slice(1, -1).trim().toLowerCase();
      if (section === 'peer') peers++;
      continue;
    }
    const eq = line.indexOf('=');
    if (eq < 0) return fail('Dòng cấu hình không hợp lệ (thiếu dấu =).');
    const key = line.slice(0, eq).trim().toLowerCase().replace(/ /g, '');
    let value = line.slice(eq + 1).trim();
    if (!key.includes('key')) {
      const hash = value.indexOf('#');
      if (hash > 0) value = value.slice(0, hash).trim();
    }
    if (section === 'interface') {
      if (key === 'privatekey') c.privateKey = value;
      else if (key === 'address') c.address = value;
      else if (key === 'dns') c.dns = value;
      else if (key === 'mtu') c.mtu = Number(value) || -1;
    } else if (section === 'peer' && peers <= 1) {
      if (key === 'publickey') c.publicKey = value;
      else if (key === 'presharedkey') c.presharedKey = value;
      else if (key === 'allowedips') c.allowedIps = value;
      else if (key === 'endpoint') c.endpoint = value;
      else if (key === 'persistentkeepalive') {
        c.persistentKeepalive = Number(value);
        if (Number.isNaN(c.persistentKeepalive)) {
          c.persistentKeepalive = -1;
        }
      }
    }
  }
  if (!validKey(c.privateKey)) {
    return fail('PrivateKey không hợp lệ (cần khoá WireGuard base64 32 byte).');
  }
  if (!validCidrList(c.address, true)) {
    return fail('Address không hợp lệ (ví dụ 10.0.0.2/32).');
  }
  if (c.dns && !validCidrList(c.dns, true)) return fail('DNS không hợp lệ.');
  if (c.mtu < 0 || c.mtu > 9000) return fail('MTU không hợp lệ.');
  if (!validKey(c.publicKey)) return fail('PublicKey của Peer không hợp lệ.');
  if (c.presharedKey && !validKey(c.presharedKey)) {
    return fail('PresharedKey không hợp lệ.');
  }
  if (!validCidrList(c.allowedIps, false)) {
    return fail('AllowedIPs không hợp lệ (ví dụ 0.0.0.0/0, ::/0).');
  }
  if (c.endpoint && !validEndpoint(c.endpoint)) {
    return fail('Endpoint không hợp lệ (host:port).');
  }
  if (c.persistentKeepalive < 0 || c.persistentKeepalive > 3600) {
    return fail('PersistentKeepalive không hợp lệ.');
  }
  return { ok: true, error: '', config: c };
}
function summary(c) {
  if (!c) return '';
  let s = c.endpoint || 'Chưa có endpoint';
  if (c.address) s += ' · ' + c.address;
  if (c.dns) s += ' · DNS ' + c.dns;
  if (c.allowedIps) s += ' · AllowedIPs ' + c.allowedIps;
  return s;
}
function isFullTunnel(c) {
  return !!c && String(c.allowedIps || '').split(',')
    .some((p) => ['0.0.0.0/0', '::/0'].includes(p.trim()));
}
function redact(text) {
  return String(text || '').split('\n').map((line) => {
    const low = line.toLowerCase();
    if (low.includes('privatekey') || low.includes('presharedkey')) {
      const eq = line.indexOf('=');
      return (eq >= 0 ? line.slice(0, eq + 1) : line) + ' •••• (đã ẩn)';
    }
    return line;
  }).join('\n');
}
const NOT_CONNECTED_LABEL = 'Chưa kết nối VPN — bản này mới lưu '
  + 'cấu hình WireGuard mã hoá theo hồ sơ; để kết nối thật, nhập '
  + 'file .conf này vào ứng dụng WireGuard chính thức trên máy.';
/** AES-256-GCM wrap for the stored .conf when the OS keystore
 * (Electron safeStorage) is unavailable: key is a random
 * 32-byte value main keeps in safeStorage when possible, else
 * in a 0600 key file beside the config. Format:
 * wg1:<ivB64>:<tagB64>:<cipherB64>. Never log the plaintext. */
function encryptConfig(text, key) {
  if (!Buffer.isBuffer(key) || key.length !== 32) {
    throw new Error('Khoá mã hoá WireGuard không hợp lệ.');
  }
  const iv = crypto.randomBytes(12);
  const cipher = crypto.createCipheriv('aes-256-gcm', key, iv);
  const body = Buffer.concat(
    [cipher.update(String(text), 'utf8'), cipher.final()]);
  return 'wg1:' + iv.toString('base64') + ':'
    + cipher.getAuthTag().toString('base64') + ':'
    + body.toString('base64');
}
function decryptConfig(stored, key) {
  const parts = String(stored || '').split(':');
  if (parts.length !== 4 || parts[0] !== 'wg1') {
    throw new Error('Cấu hình WireGuard đã lưu không đọc được.');
  }
  const decipher = crypto.createDecipheriv('aes-256-gcm', key,
    Buffer.from(parts[1], 'base64'));
  decipher.setAuthTag(Buffer.from(parts[2], 'base64'));
  return Buffer.concat([decipher.update(
    Buffer.from(parts[3], 'base64')), decipher.final()])
    .toString('utf8');
}
module.exports = { parse, summary, isFullTunnel, redact,
  validEndpoint, validKey, NOT_CONNECTED_LABEL,
  encryptConfig, decryptConfig };
