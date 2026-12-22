'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/**
 * MuseLEHA backup container: plain ZIP, or MLEHA1-encrypted ZIP.
 * MLEHA1 format: magic "MLEHA1" + salt(16) + iv(12) + AES-256-GCM ciphertext + authTag(16)
 * Key: PBKDF2-HMAC-SHA256, 120000 iterations, 32 bytes. Same spirit as Android.
 * ZIP writer/reader implemented on Node zlib (deflate) - no dependencies.
 */
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const zlib = require('zlib');
const { pipeline } = require('stream/promises');
const { Transform } = require('stream');

const MAGIC = Buffer.from('MLEHA1', 'ascii');
const ITERATIONS = 120000;

// ---------- CRC32 ----------
const CRC_TABLE = (() => {
  const t = new Int32Array(256);
  for (let n = 0; n < 256; n++) {
    let c = n;
    for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
    t[n] = c;
  }
  return t;
})();
function crc32(buf, crc = 0) {
  let c = crc ^ -1;
  for (let i = 0; i < buf.length; i++) c = CRC_TABLE[(c ^ buf[i]) & 0xff] ^ (c >>> 8);
  return (c ^ -1) >>> 0;
}

// ---------- ZIP write (streaming, data descriptors) ----------
async function writeZip(entries, outPath) {
  // entries: [{name (posix), filePath} | {name, data:Buffer}]
  const out = fs.createWriteStream(outPath);
  let offset = 0;
  const write = (buf) =>
    new Promise((res, rej) => {
      offset += buf.length;
      out.write(buf, (e) => (e ? rej(e) : res()));
    });
  const central = [];
  for (const entry of entries) {
    const nameBuf = Buffer.from(entry.name, 'utf8');
    const localOffset = offset;
    const header = Buffer.alloc(30);
    header.writeUInt32LE(0x04034b50, 0);
    header.writeUInt16LE(20, 4); // version needed
    header.writeUInt16LE(0x0808, 6); // flags: data descriptor + UTF-8
    header.writeUInt16LE(8, 8); // deflate
    header.writeUInt16LE(0, 10); // time
    header.writeUInt16LE(0x21, 12); // date 1980-01-01
    header.writeUInt32LE(0, 14); // crc (in descriptor)
    header.writeUInt32LE(0, 18); // comp size
    header.writeUInt32LE(0, 22); // raw size
    header.writeUInt16LE(nameBuf.length, 26);
    header.writeUInt16LE(0, 28);
    await write(header);
    await write(nameBuf);

    let crc = 0;
    let rawSize = 0;
    let compSize = 0;
    const crcTap = new Transform({
      transform(chunk, enc, cb) {
        crc = crc32(chunk, crc);
        rawSize += chunk.length;
        cb(null, chunk);
      },
    });
    const countTap = new Transform({
      transform(chunk, enc, cb) {
        compSize += chunk.length;
        offset += chunk.length;
        cb(null, chunk);
      },
    });
    const source = entry.data ? require('stream').Readable.from([entry.data]) : fs.createReadStream(entry.filePath);
    await pipeline(source, crcTap, zlib.createDeflateRaw({ level: 6 }), countTap, out, { end: false });

    const desc = Buffer.alloc(16);
    desc.writeUInt32LE(0x08074b50, 0);
    desc.writeUInt32LE(crc >>> 0, 4);
    desc.writeUInt32LE(compSize, 8);
    desc.writeUInt32LE(rawSize, 12);
    await write(desc);
    central.push({ nameBuf, crc: crc >>> 0, compSize, rawSize, localOffset });
  }
  const cdStart = offset;
  for (const c of central) {
    const cd = Buffer.alloc(46);
    cd.writeUInt32LE(0x02014b50, 0);
    cd.writeUInt16LE(20, 4);
    cd.writeUInt16LE(20, 6);
    cd.writeUInt16LE(0x0808, 8);
    cd.writeUInt16LE(8, 10);
    cd.writeUInt16LE(0, 12);
    cd.writeUInt16LE(0x21, 14);
    cd.writeUInt32LE(c.crc, 16);
    cd.writeUInt32LE(c.compSize, 20);
    cd.writeUInt32LE(c.rawSize, 24);
    cd.writeUInt16LE(c.nameBuf.length, 28);
    cd.writeUInt32LE(c.localOffset, 42);
    await write(cd);
    await write(c.nameBuf);
  }
  const cdSize = offset - cdStart;
  const eocd = Buffer.alloc(22);
  eocd.writeUInt32LE(0x06054b50, 0);
  eocd.writeUInt16LE(central.length, 8);
  eocd.writeUInt16LE(central.length, 10);
  eocd.writeUInt32LE(cdSize, 12);
  eocd.writeUInt32LE(cdStart, 16);
  await write(eocd);
  await new Promise((res, rej) => out.end((e) => (e ? rej(e) : res())));
  return { files: central.length, bytes: offset };
}

// ---------- ZIP read ----------
function readCentralDirectory(zipPath) {
  const fd = fs.openSync(zipPath, 'r');
  try {
    const size = fs.fstatSync(fd).size;
    if (size < 22) throw new Error('File sao lưu quá nhỏ / hỏng.');
    const tailLen = Math.min(size, 22 + 65536);
    const tail = Buffer.alloc(tailLen);
    fs.readSync(fd, tail, 0, tailLen, size - tailLen);
    let eocdPos = -1;
    for (let i = tailLen - 22; i >= 0; i--) {
      if (tail.readUInt32LE(i) === 0x06054b50) { eocdPos = i; break; }
    }
    if (eocdPos < 0) throw new Error('Không phải file sao lưu MuseLEHA hợp lệ (thiếu EOCD).');
    const count = tail.readUInt16LE(eocdPos + 10);
    const cdSize = tail.readUInt32LE(eocdPos + 12);
    const cdStart = tail.readUInt32LE(eocdPos + 16);
    const cd = Buffer.alloc(cdSize);
    fs.readSync(fd, cd, 0, cdSize, cdStart);
    const entries = [];
    let p = 0;
    for (let i = 0; i < count; i++) {
      if (cd.readUInt32LE(p) !== 0x02014b50) throw new Error('File sao lưu hỏng (central directory).');
      const method = cd.readUInt16LE(p + 10);
      const crc = cd.readUInt32LE(p + 16);
      const compSize = cd.readUInt32LE(p + 20);
      const rawSize = cd.readUInt32LE(p + 24);
      const nameLen = cd.readUInt16LE(p + 28);
      const extraLen = cd.readUInt16LE(p + 30);
      const commentLen = cd.readUInt16LE(p + 32);
      const localOffset = cd.readUInt32LE(p + 42);
      const name = cd.subarray(p + 46, p + 46 + nameLen).toString('utf8');
      entries.push({ name, method, crc, compSize, rawSize, localOffset });
      p += 46 + nameLen + extraLen + commentLen;
    }
    return entries;
  } finally {
    fs.closeSync(fd);
  }
}

function isSafeEntryName(name) {
  if (!name || name.includes('\0')) return false;
  const norm = name.replace(/\\/g, '/');
  if (norm.startsWith('/') || /^[a-zA-Z]:/.test(norm)) return false;
  const parts = norm.split('/');
  if (parts.some((s) => s === '..')) return false;
  return true;
}

async function extractZip(zipPath, destDir, allowedPrefix) {
  const entries = readCentralDirectory(zipPath);
  for (const e of entries) {
    if (!isSafeEntryName(e.name)) throw new Error('File sao lưu chứa đường dẫn không an toàn: ' + e.name);
    if (allowedPrefix && !allowedPrefix(e.name)) {
      throw new Error('File sao lưu chứa mục không thuộc MuseLEHA: ' + e.name);
    }
  }
  const fd = fs.openSync(zipPath, 'r');
  try {
    for (const e of entries) {
      if (e.name.endsWith('/')) continue;
      const lh = Buffer.alloc(30);
      fs.readSync(fd, lh, 0, 30, e.localOffset);
      if (lh.readUInt32LE(0) !== 0x04034b50) throw new Error('File sao lưu hỏng (local header).');
      const nameLen = lh.readUInt16LE(26);
      const extraLen = lh.readUInt16LE(28);
      const dataStart = e.localOffset + 30 + nameLen + extraLen;
      const dest = path.join(destDir, ...e.name.replace(/\\/g, '/').split('/'));
      fs.mkdirSync(path.dirname(dest), { recursive: true });
      const src = fs.createReadStream(zipPath, { start: dataStart, end: dataStart + e.compSize - 1 });
      const outStream = fs.createWriteStream(dest);
      if (e.method === 8) await pipeline(src, zlib.createInflateRaw(), outStream);
      else if (e.method === 0) await pipeline(src, outStream);
      else throw new Error('Phương thức nén không hỗ trợ: ' + e.method);
      const st = fs.statSync(dest);
      if (st.size !== e.rawSize) throw new Error('Giải nén sai kích thước: ' + e.name);
      if (crc32(fs.readFileSync(dest)) !== e.crc) throw new Error('Sai CRC (file hỏng): ' + e.name);
    }
  } finally {
    fs.closeSync(fd);
  }
  return entries;
}

// ---------- MLEHA1 encryption ----------
function deriveKey(password, salt) {
  return crypto.pbkdf2Sync(password, salt, ITERATIONS, 32, 'sha256');
}
async function encryptFile(inPath, outPath, password) {
  const salt = crypto.randomBytes(16);
  const iv = crypto.randomBytes(12);
  const key = deriveKey(password, salt);
  const cipher = crypto.createCipheriv('aes-256-gcm', key, iv);
  const out = fs.createWriteStream(outPath);
  out.write(Buffer.concat([MAGIC, salt, iv]));
  await pipeline(fs.createReadStream(inPath), cipher, out, { end: false });
  out.write(cipher.getAuthTag());
  await new Promise((res, rej) => out.end((e) => (e ? rej(e) : res())));
}
function isEncrypted(filePath) {
  const fd = fs.openSync(filePath, 'r');
  try {
    const buf = Buffer.alloc(MAGIC.length);
    const n = fs.readSync(fd, buf, 0, MAGIC.length, 0);
    return n === MAGIC.length && buf.equals(MAGIC);
  } finally {
    fs.closeSync(fd);
  }
}
async function decryptFile(inPath, outPath, password) {
  const size = fs.statSync(inPath).size;
  const headLen = MAGIC.length + 16 + 12;
  if (size < headLen + 16) throw new Error('File sao lưu mã hoá bị hỏng (quá ngắn).');
  const fd = fs.openSync(inPath, 'r');
  const head = Buffer.alloc(headLen);
  fs.readSync(fd, head, 0, headLen, 0);
  const tag = Buffer.alloc(16);
  fs.readSync(fd, tag, 0, 16, size - 16);
  fs.closeSync(fd);
  if (!head.subarray(0, MAGIC.length).equals(MAGIC)) throw new Error('Không phải file MLEHA1.');
  const salt = head.subarray(MAGIC.length, MAGIC.length + 16);
  const iv = head.subarray(MAGIC.length + 16, headLen);
  const decipher = crypto.createDecipheriv('aes-256-gcm', deriveKey(password, salt), iv);
  decipher.setAuthTag(tag);
  try {
    await pipeline(
      fs.createReadStream(inPath, { start: headLen, end: size - 17 }),
      decipher,
      fs.createWriteStream(outPath)
    );
  } catch (e) {
    try { fs.unlinkSync(outPath); } catch (_) {}
    throw new Error('Sai mật khẩu hoặc file sao lưu đã hỏng.');
  }
}

module.exports = { writeZip, readCentralDirectory, extractZip, isSafeEntryName, encryptFile, decryptFile, isEncrypted, crc32, MAGIC };
