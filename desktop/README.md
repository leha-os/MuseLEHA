# MuseLEHA Desktop 1.8.1

Windows desktop app by Le Ha for running 15 isolated Muse accounts
side by side, with shared connectors and team coordination workflows.

Copyright 2026 Le Ha. Licensed under the Apache License, Version 2.0;
see `LICENSE`.

## Features

- 15 Muse accounts in isolated persistent partitions. A compact,
  collapsible left sidebar (220 px, 64 px icon rail) lists every
  account with the unified Muse logo mark, name, session-health
  indicator and a labelled Add button. Right-click an account to
  open, rename, configure, schedule, close, or delete it. Deleting
  clears the login session, scheduled jobs and connector grants,
  and frees the slot.
- Professional compact UI: Light / Dark / System theme, full
  English / Vietnamese interface (persisted), Ctrl+K command
  palette, Ctrl+Tab account switching, status dashboard, keyboard
  shortcuts help, settings export/import and an optional
  GitHub-releases update check. Short labels only, no long
  explanatory paragraphs.
- A grouped Menu panel (Page / Connectors / Automation / Data /
  Manage) opens as a right drawer beside the page; the native web
  view shrinks beside it and hides under dialogs, so panels are
  always visible and clickable, without reloading the page.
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

Requires Node.js 20+.

```sh
npm install
npm test
npm run dist:win
```

One command builds both Windows artifacts with electron-builder
into `dist/`: the NSIS installer `MuseLEHA-Setup-1.8.1.exe` and the
portable `MuseLEHA-1.8.1-win64.zip` (unzip and run `MuseLEHA.exe`).
The binaries are unsigned, so Windows SmartScreen may warn on first
launch ("More info" then "Run anyway").

## Layout

- `app/` - Electron main process, renderer, and pure logic modules
  (`connectors.js`, `workflows.js`, `filename.js`, `schedule.js`,
  `backup.js`).
- `tools/build-exe.js` - portable Windows packaging with resedit
  icon/version branding.
- `test/` - Node test suite for the pure logic modules.
