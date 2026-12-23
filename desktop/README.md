# MuseLEHA Desktop 1.8.8

Windows desktop app for running unlimited isolated Muse accounts and apps
side by side, with shared connectors and team coordination workflows.

Copyright 2026 Le Ha. Licensed under the Apache License, Version 2.0;
see `LICENSE`.

## Features

- Unlimited Muse accounts in isolated persistent partitions, plus
  an expandable app catalog (Facebook, Zalo Web, Gmail, Meta AI,
  ChatGPT, Gemini, YouTube, TikTok, GitHub, Google Drive, WhatsApp
  Web, Telegram Web and custom apps), each app with unlimited
  accounts, isolated partitions and its own top tabs. A compact,
  collapsible left sidebar (176 px, 56 px icon rail, single-column
  scroll or 2-column grid, with search/filter) lists every
  account with the unified Muse logo mark, name, session-health
  indicator and a labelled Add button. Right-click an account to
  open, rename, configure, schedule, close, or delete it. Deleting
  clears the login session, scheduled jobs and connector grants,
  and frees the slot.
- Professional compact UI: Mono / Warm / Midnight themes, each with
  Light / Dark / System mode (persisted, Settings + sidebar button), full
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
  passed; the cross-checker must state a verdict and you approve the
  final step before it is sent.
- Chrome-like tabs per account: a tab is named after its chat/thread
  automatically (never the generic page title), double-click or
  right-click a tab to rename it, and right-click > "Reset to chat
  name" restores the automatic name. Custom names are remembered per
  account and thread across restarts; duplicate tabs are numbered.
  Composer drafts are kept per account, tab and thread, restored only
  while unsent, and cleared the moment a message is sent.
- Team fast bus: workflow files move account-to-account in-app.
  Input files are attached to the Do step automatically, downloaded
  output is collected and attached to Cross-check immediately, review
  files go back to Do, and the final step waits for one-click owner
  approval. `Documents/MuseLEHA/Team/<workflow>/{input,output,review,final}`
  is silent storage/audit. Manual direct file sending between any two
  accounts attaches to the target composer and waits for confirmation.
  Per-role file/module ownership and a merge checklist support code
  splitting. If muse.ai blocks attachment injection, the step pauses
  with paths on the clipboard for one-click manual attach.
- Full backup (all Muse/app/connector partitions, config, tabs, team
  workflows; optional password) and automatic backup on a
  daily/weekly schedule to a chosen folder with retention, run-now
  and last-backup status. Restore preserves logins where the session
  is still valid.
- Per-account auto-download with the original filename preserved,
  auto-approve (except payments, with a silent mode), scheduled jobs
  with exact date/time and attachments, keep-alive, tray operation.
- Backup/restore of all accounts and connectors in one file
  (optionally password-encrypted). Windows backups do not restore on
  Android and vice versa.

- Sign-in popups (Google/Gmail/Gemini and other providers) open as
  a real in-app window on the same account session/partition with
  no Electron menu bar; the user agent, client hints,
  `navigator.webdriver` and `userAgentData` carry no Electron
  signals. Google may still refuse sign-in inside any embedded
  shell - the app then offers the system browser honestly, without
  claiming the session transfers back.
- The pinned side panel docks into the layout (content shrinks
  beside it); unpinned it overlays. The collapsed account column
  shows instant tooltips, and the Team panel is ordered members &
  roles, workflow, feed, composer.

## Build

Requires Node.js 20+.

```sh
npm install
npm test
npm run dist:win
```

One command builds both Windows artifacts with electron-builder
into `dist/`: the NSIS installer `MuseLEHA-Setup-1.8.8.exe` and the
portable `MuseLEHA-1.8.8-win64.zip` (unzip and run `MuseLEHA.exe`).
The binaries are unsigned, so Windows SmartScreen may warn on first
launch ("More info" then "Run anyway").

## Layout

- `app/` - Electron main process, renderer, and pure logic modules
  (`connectors.js`, `workflows.js`, `filename.js`, `schedule.js`,
  `backup.js`).
- `tools/build-exe.js` - portable Windows packaging with resedit
  icon/version branding.
- `test/` - Node test suite for the pure logic modules.
