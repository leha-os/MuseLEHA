'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/**
 * Build MuseLEHA-1.8.1.exe (Windows x64) from the official Electron
 * prebuilt: rename electron.exe, copy the app into resources/app, and
 * apply the icon and version info with resedit (a pure-JS PE editor,
 * so no Wine is needed). Electron is taken from the local
 * @electron/get cache when present, so the build works offline.
 *
 * Output (folder given with --out, default ./delivery):
 *   MuseLEHA-1.8.1.exe          branded executable
 *   MuseLEHA-1.8.1-win64.zip    portable folder: exe + DLLs + resources
 * The executable needs its sibling DLLs and resources folder, so the
 * zip is the runnable portable package; the bare .exe is provided
 * alongside it for convenience and is not standalone. The binary is
 * unsigned, so Windows SmartScreen may warn on first launch.
 */
const fs = require('fs');
const os = require('os');
const path = require('path');
const crypto = require('crypto');
const { execFileSync } = require('child_process');

const VERSION = '1.8.1';
const ELECTRON_VERSION = '45.7.0';
const ROOT = path.join(__dirname, '..');
const FOLDER = 'MuseLEHA-' + VERSION + '-win64';
const EXE_NAME = 'MuseLEHA-' + VERSION + '.exe';
const DIST = path.join(ROOT, 'dist', FOLDER);
const outArg = process.argv.indexOf('--out');
const OUT_DIR = outArg >= 0 && process.argv[outArg + 1]
  ? path.resolve(process.argv[outArg + 1])
  : path.join(ROOT, 'delivery');

/** Require a build dependency from this project or the legacy tree. */
function requireDep(name) {
  try {
    return require(name);
  } catch (_) {
    const candidates = [
      process.env.MUSELEHA_NODE_MODULES,
      path.join(ROOT, 'node_modules'),
      path.join(ROOT, '..', '..', 'museleha-desktop', 'node_modules'),
    ].filter(Boolean);
    const { createRequire } = require('module');
    for (const dir of candidates) {
      if (fs.existsSync(path.join(dir, name))) {
        return createRequire(path.join(dir, 'noop.js'))(name);
      }
    }
    throw new Error('Missing build dependency: ' + name +
      ' (install devDependencies or set MUSELEHA_NODE_MODULES)');
  }
}

function cachedElectronZip() {
  const cache = path.join(os.homedir(), '.cache', 'electron');
  const wanted = 'electron-v' + ELECTRON_VERSION + '-win32-x64.zip';
  const stack = [cache];
  while (stack.length) {
    const dir = stack.pop();
    let entries = [];
    try { entries = fs.readdirSync(dir, { withFileTypes: true }); } catch (_) { continue; }
    for (const e of entries) {
      const full = path.join(dir, e.name);
      if (e.isDirectory()) stack.push(full);
      else if (e.name === wanted) return full;
    }
  }
  return '';
}

async function electronZip() {
  const cached = cachedElectronZip();
  if (cached) return cached;
  const { downloadArtifact } = requireDep('@electron/get');
  return downloadArtifact({
    version: ELECTRON_VERSION, artifactName: 'electron',
    platform: 'win32', arch: 'x64',
  });
}

async function main() {
  const zipPath = await electronZip();
  console.log('electron zip:', zipPath);
  fs.rmSync(path.join(ROOT, 'dist'), { recursive: true, force: true });
  fs.mkdirSync(DIST, { recursive: true });
  fs.mkdirSync(OUT_DIR, { recursive: true });
  execFileSync('unzip', ['-q', '-o', zipPath, '-d', DIST]);

  const locales = path.join(DIST, 'locales');
  for (const f of fs.readdirSync(locales)) {
    if (!['vi.pak', 'en-US.pak'].includes(f)) fs.unlinkSync(path.join(locales, f));
  }
  const resources = path.join(DIST, 'resources');
  fs.rmSync(path.join(resources, 'default_app.asar'), { force: true });
  const appDest = path.join(resources, 'app');
  fs.mkdirSync(appDest, { recursive: true });
  for (const f of fs.readdirSync(path.join(ROOT, 'app'))) {
    fs.copyFileSync(path.join(ROOT, 'app', f), path.join(appDest, f));
  }
  fs.copyFileSync(path.join(ROOT, 'assets', 'icon.png'), path.join(appDest, 'icon.png'));
  fs.copyFileSync(path.join(ROOT, 'HUONG-DAN.txt'), path.join(DIST, 'HUONG-DAN.txt'));
  fs.copyFileSync(path.join(ROOT, 'LICENSE'), path.join(DIST, 'LICENSE'));

  const exePath = path.join(DIST, EXE_NAME);
  fs.renameSync(path.join(DIST, 'electron.exe'), exePath);
  brandExe(exePath);

  const exeOut = path.join(OUT_DIR, EXE_NAME);
  fs.copyFileSync(exePath, exeOut);
  const zipOut = path.join(OUT_DIR, FOLDER + '.zip');
  fs.rmSync(zipOut, { force: true });
  execFileSync('zip', ['-q', '-r', '-9', zipOut, FOLDER],
    { cwd: path.join(ROOT, 'dist') });

  for (const p of [exeOut, zipOut]) {
    const data = fs.readFileSync(p);
    console.log(path.basename(p) + ': ' + data.length + ' bytes sha256=' +
      crypto.createHash('sha256').update(data).digest('hex'));
  }
  console.log('PE header MZ:',
    fs.readFileSync(exeOut).subarray(0, 2).toString('latin1') === 'MZ' ? 'YES' : 'NO');
  console.log('portable folder total:', dirSize(DIST), 'bytes');
  console.log('NOTE: unsigned binary; the bare .exe needs the DLLs and ' +
    'resources from the zip beside it.');
}

function dirSize(dir) {
  let total = 0;
  for (const e of fs.readdirSync(dir, { withFileTypes: true })) {
    const p = path.join(dir, e.name);
    total += e.isDirectory() ? dirSize(p) : fs.statSync(p).size;
  }
  return total;
}

function brandExe(exePath) {
  try {
    const ResEdit = requireDep('resedit');
    const exe = ResEdit.NtExecutable.from(fs.readFileSync(exePath));
    const res = ResEdit.NtExecutableResource.from(exe);
    const iconFile = ResEdit.Data.IconFile.from(
      fs.readFileSync(path.join(ROOT, 'assets', 'icon.ico')));
    ResEdit.Resource.IconGroupEntry.replaceIconsForResource(
      res.entries, 1, 1033, iconFile.icons.map((i) => i.data));
    const vi = ResEdit.Resource.VersionInfo.fromEntries(res.entries)[0];
    if (vi) {
      const parts = VERSION.split('.').map(Number);
      vi.setFileVersion(parts[0], parts[1], parts[2], 0, 1033);
      vi.setProductVersion(parts[0], parts[1], parts[2], 0, 1033);
      vi.setStringValues({ lang: 1033, codepage: 1200 }, {
        CompanyName: 'Le Ha',
        FileDescription: 'MuseLEHA Desktop - unlimited Muse accounts and apps, connectors, team workflows',
        FileVersion: VERSION,
        InternalName: 'MuseLEHA',
        LegalCopyright: 'Copyright 2026 Le Ha. Apache-2.0',
        OriginalFilename: EXE_NAME,
        ProductName: 'MuseLEHA Desktop',
        ProductVersion: VERSION,
      });
      vi.outputToResourceEntries(res.entries);
    }
    res.outputResource(exe);
    const out = Buffer.from(exe.generate());
    ResEdit.NtExecutable.from(out);
    if (out.subarray(0, 2).toString('latin1') !== 'MZ') throw new Error('bad MZ');
    fs.writeFileSync(exePath, out);
    console.log('icon + version info applied (resedit)');
  } catch (e) {
    console.warn('WARNING: branding failed, keeping stock binary:', e.message);
  }
}

main().catch((e) => { console.error('BUILD FAILED:', e); process.exit(1); });
