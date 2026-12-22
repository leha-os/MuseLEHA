# MuseLEHA Desktop 1.7.5

Windows desktop app by Le Ha for running 15 isolated Muse accounts
side by side, with shared connectors and team coordination workflows.

Copyright 2026 Le Ha. Licensed under the Apache License, Version 2.0;
see `LICENSE`.

## Features

- 15 Muse accounts in isolated persistent partitions. The top tab
  strip shows every account name with the Muse asterisk mark in a
  colour ring, plus a labelled "+ Them" (add) button. Right-click a
  tab to open, rename, configure, schedule, close, or delete the
  account. Deleting clears the login session, scheduled jobs and
  connector grants, and frees the slot.
- No left rail. A grouped Menu panel (Page / Connectors / Automation /
  Data / Manage) opens beside the page without reloading it.
- Connectors: shared service logins (GitHub, Facebook, Google,
  Cloudflare, aaPanel, phpMyAdmin, Hosting/cPanel, WordPress, or a
  custom URL), each in its own `persist:connector-<id>` window.
  Sign in once; other accounts request access, the designated main
  Muse (or Ha) approves from the queue, grants are time-limited
  (sensitive panels default to 15 minutes), revocable, and
  audit-logged. Passwords and cookies are never shown in the app.
- Team coordination: workflows assign the Do / Cross-check / Final
  roles to accounts with a checklist, 2 check rounds by default, and
  an owner gate on the final step by default. Running a workflow
  creates the ordered sequence of scheduled order jobs and logs it.
  The app cannot read Muse replies, so it never claims a check
  passed; the cross-checker must state a verdict and Ha approves the
  final step before it is sent.
- Per-account auto-download with the original filename preserved,
  auto-approve (except payments, with a silent mode), scheduled jobs
  with exact date/time and attachments, keep-alive, tray operation.
- Backup/restore of all accounts and connectors in one file
  (optionally password-encrypted). Windows backups do not restore on
  Android and vice versa.

## Build

Requires Node.js and the Electron win32-x64 prebuilt (taken from the
local `@electron/get` cache when present, so the build works offline).

```sh
npm test
node tools/build-exe.js --out <delivery-dir>
```

This produces `MuseLEHA-1.7.5.exe` and `MuseLEHA-1.7.5-win64.zip`.
The zip is the runnable portable package: the executable needs its
sibling DLLs and `resources` folder. The binary is unsigned, so
Windows SmartScreen may warn on first launch ("More info" then
"Run anyway").

## Layout

- `app/` - Electron main process, renderer, and pure logic modules
  (`connectors.js`, `workflows.js`, `filename.js`, `schedule.js`,
  `backup.js`).
- `tools/build-exe.js` - portable Windows packaging with resedit
  icon/version branding.
- `test/` - Node test suite for the pure logic modules.
