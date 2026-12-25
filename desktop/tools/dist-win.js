'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/**
 * One-command Windows build: `npm run dist:win`.
 *
 * Produces both artifacts in dist/:
 *   MuseLEHA-Setup-<version>.exe    NSIS installer
 *   MuseLEHA-<version>-win64.zip    portable folder zip
 *
 * On Windows, electron-builder builds the NSIS installer and the zip
 * directly. On Linux, electron-builder cannot edit/sign the Windows
 * executable without Wine, so this script packages with
 * signAndEditExecutable disabled, brands the executable with resedit
 * (icon + version info, pure JS), rezips the portable folder, and
 * compiles the same NSIS installer with makensis when available.
 * Binaries are unsigned unless signing credentials are configured.
 */
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const { execFileSync, spawnSync } = require('child_process');

const ROOT = path.join(__dirname, '..');
const VERSION = require(path.join(ROOT, 'package.json')).version;
const DIST = path.join(ROOT, 'dist');
const UNPACKED = path.join(DIST, 'win-unpacked');
const SETUP = path.join(DIST, `MuseLEHA-Setup-${VERSION}.exe`);
const PORTABLE = path.join(DIST, `MuseLEHA-${VERSION}-win64.zip`);

function run(cmd, args, opts) {
  console.log('+', cmd, args.join(' '));
  execFileSync(cmd, args, { cwd: ROOT, stdio: 'inherit', ...opts });
}

function runBuilder(args, opts) {
  // Invoke electron-builder's JS entry point with the current Node.
  // Spawning node_modules/.bin/electron-builder.cmd via execFileSync
  // fails on Windows runners (Node refuses .cmd/.bat without a shell:
  // spawn EINVAL), which killed the CI portable/Setup build.
  const cli = path.join(ROOT, 'node_modules', 'electron-builder', 'cli.js');
  if (!fs.existsSync(cli)) {
    throw new Error('electron-builder not installed: run npm ci in desktop/');
  }
  run(process.execPath, [cli, ...args], opts);
}

function brandExe(exePath) {
  const ResEdit = require('resedit');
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
      OriginalFilename: 'MuseLEHA.exe',
      ProductName: 'MuseLEHA Desktop',
      ProductVersion: VERSION,
    });
    vi.outputToResourceEntries(res.entries);
  }
  res.outputResource(exe);
  const out = Buffer.from(exe.generate());
  if (out.subarray(0, 2).toString('latin1') !== 'MZ') throw new Error('bad MZ');
  fs.writeFileSync(exePath, out);
  console.log('icon + version info applied (resedit)');
}

function report(file) {
  const data = fs.readFileSync(file);
  console.log(path.basename(file) + ': ' + data.length + ' bytes sha256=' +
    crypto.createHash('sha256').update(data).digest('hex'));
}

function main() {
  fs.rmSync(DIST, { recursive: true, force: true });
  const env = { ...process.env, CSC_IDENTITY_AUTO_DISCOVERY: 'false' };
  if (process.platform === 'win32') {
    runBuilder(['--win', 'nsis', 'zip', '--x64', '--publish', 'never'], { env });
  } else {
    runBuilder(['--win', 'zip', '--x64', '--publish', 'never',
      '-c.win.signAndEditExecutable=false'], { env });
    brandExe(path.join(UNPACKED, 'MuseLEHA.exe'));
    // Portable zip with a top-level folder, rebuilt after branding.
    const folder = `MuseLEHA-${VERSION}-win64`;
    const stage = path.join(DIST, folder);
    fs.cpSync(UNPACKED, stage, { recursive: true });
    fs.rmSync(PORTABLE, { force: true });
    run('zip', ['-q', '-r', '-9', PORTABLE, folder], { cwd: DIST });
    fs.rmSync(stage, { recursive: true, force: true });
    const makensis = spawnSync('makensis', ['-VERSION'], { encoding: 'utf8' });
    if (makensis.status !== 0) {
      throw new Error('makensis not found: install NSIS (apt install nsis) ' +
        'or build on Windows, where electron-builder makes the installer.');
    }
    run('makensis', [
      `-DVERSION=${VERSION}`,
      `-DSRC_DIR=${UNPACKED}`,
      `-DOUT_FILE=${SETUP}`,
      path.join(__dirname, 'installer.nsi'),
    ]);
  }
  for (const file of [SETUP, PORTABLE]) {
    if (!fs.existsSync(file)) throw new Error('Missing artifact: ' + file);
    report(file);
  }
  console.log('NOTE: unsigned binaries; SmartScreen may warn on first launch.');
}

main();
