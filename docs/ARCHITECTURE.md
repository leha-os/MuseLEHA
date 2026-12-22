# MuseLEHA Architecture

Copyright Le Ha. Licensed under the Apache License, Version 2.0.

## Product model

- **1 account = 1 Muse.** Up to 15 accounts, shown in slot order in a
  top account strip with a fixed "+ Add" button. There is no side
  rail, no pinning/priority ordering and no separate saved-chat list.
- **Connectors are not accounts.** External services (GitHub, Google,
  Facebook, Cloudflare, hosting panels, WordPress and similar) live in
  a shared connectors vault with their own sessions, granted to Muse
  accounts for a limited time. They never appear in the account strip.
- **Team coordination lives in the menu/header**, not in extra tabs:
  Do, Cross-check and Finalize roles run across existing accounts.

## Repository layout

| Path | Contents |
| --- | --- |
| `android/` | Android app: pure Java, no Gradle, no external libraries |
| `desktop/` | Windows desktop app (Electron) |
| `docs/` | Architecture, release and secrets documentation |
| `scripts/` | Version bump, README sync and changelog helpers |
| `.github/workflows/` | CI build and tag-driven release automation |
| `version.properties` | Mirror of `android/version.properties` (release version) |

## Android app

Package `com.leha.museleha`, minSdk 26, targetSdk 34. The build is a
manual pipeline (`android/build.sh`): aapt2 compiles and links
resources, javac compiles Java 11 sources against `android.jar`, d8
dexes, then zipalign and apksigner produce the APK. The manifest copy
used for linking is patched from `android/version.properties`, so the
version can never drift between files.

### Process and profile isolation

Each account slot runs in its own process (`:acc01` to `:acc15`) with
its own WebView data directory, so cookies, local storage and cache
are fully isolated. Switching accounts brings the existing warm
activity forward instead of reloading the page, which preserves the
page, scroll position and any unsent draft. Theme changes rebuild
only the native chrome and re-attach the same WebView.

Key components in `android/java/com/leha/museleha/`:

| Component | Responsibility |
| --- | --- |
| `MainActivity` | Account management, backup/restore entry points, app lock |
| `AccountActivity` | Per-account shell: strip, menus, settings panels, search |
| `AccountService` | Foreground service keeping an account process alive |
| `Store` | Accounts, settings and per-account state persistence |
| `TeamEngine` / `TeamStore` / `TeamActivity` | Team Muse workflow state machine, storage and UI |
| `VaultLogic` / `VaultStore` / `VaultActivity` | Connector grants, approval rules, audit log and UI |
| `AutoEngine` / `AutoLog` | In-page automation bridge, silent auto-approve, logging |
| `Downloader` / `DownloadScript` / `FileNames` | Downloads with original filenames and extensions |
| `Jobs` / `Scheduler` / `Receivers` | Scheduled sending, alarms, boot recovery |
| `Backup` / `AutoBackup` / `Crypto` | Encrypted backup/restore including login sessions |
| `AppLock` | PIN and biometric app lock |
| `DeleteLogic` | Pure slot/connector deletion decisions (unit-tested) |

Pure-logic classes (`FileNames`, `TeamEngine`, `VaultLogic`,
`DeleteLogic`) have no Android dependencies and are unit-tested on
the JVM by `android/test.sh`; Node harnesses cover the injected
download and auto-approve scripts.

### Automation safety rules

- Silent auto-approve is a visible per-account function and is off
  by default. Payment/purchase prompts are never auto-approved and
  always stay visible. Every approval is logged.
- Downloads keep the original filename and extension; a domain name
  is never used as a filename and `.bin` is never invented.
- Scheduled jobs that miss their slot run as catch-up within a grace
  window and notify instead of failing silently.

### Connectors and grants

One login per service is held in the vault profile. A main Muse
approves other accounts' access requests; grants are time-limited
(sensitive panels default to short grants), revocable, and written to
an audit log. Passwords and cookies are never copied into account
profiles, and connector sessions can be deleted independently.

### Team Muse coordination

A workflow assigns Do, Cross-check and Finalize roles to accounts.
The Cross-check account reviews against a checklist and returns a
PASS / NOT YET PASS verdict; rounds are bounded, files are exchanged
between steps, accounts can be woken on a schedule, and an owner
approval gate must pass before results are sent externally. Every
step transition is logged (`TeamEngine` is the pure state machine).

## Windows desktop app

`desktop/` contains the Electron app: isolated session partitions per
account, the same account model and automation concepts, packaged as
a portable Windows x64 folder (`MuseLEHA.exe` plus sibling DLLs and
`resources/`). Build with `npm run build:exe` on Windows; see
`desktop/` documentation.

## Data and privacy boundaries

- Per-account profiles, connector sessions and team data are stored
  only on the device, in app-private storage.
- Backups may include login sessions and can be encrypted with a
  user password (AES-256-GCM). The app-lock PIN hash is excluded
  from backups and never leaves the device.
- No analytics or advertising SDK is included.
