# MuseLEHA

[![CI](https://github.com/OWNER/REPO/actions/workflows/build.yml/badge.svg)](https://github.com/OWNER/REPO/actions/workflows/build.yml)
![Version](https://img.shields.io/badge/version-<!--VERSION-->1.9.18<!--/VERSION-->-blue)
![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-3DDC84?logo=android&logoColor=white)
![Windows](https://img.shields.io/badge/Windows-x64-0078D6?logo=windows&logoColor=white)
![License](https://img.shields.io/badge/license-Apache--2.0-green)

> Replace `OWNER/REPO` in the CI badge above with the real GitHub
> owner and repository name after the first push.

**MuseLEHA** is a multi-account workspace for Muse. On Android it
keeps up to **15 isolated Muse accounts** signed in at the same time;
the Windows desktop app in `desktop/` has **no account or app limit**.
Every account has its own profile and session and switches in place -
no reload, no lost draft. One account equals one Muse.

> MuseLEHA is an independent project by Le Ha. It is not affiliated
> with or endorsed by Meta or Muse.

Current release: **Desktop <!--VERSION-->1.9.18<!--/VERSION-->** (Windows) and
**Android <!--VERSION-->1.9.18<!--/VERSION-->** (versionCode 42, package `com.leha.museleha`),
install-over, shared version with Desktop.

## Overview

MuseLEHA wraps the Muse web app in a native, compact, professional
shell built for people who run several Muse accounts side by side and
coordinate them as a team. Every account keeps its own login, cookies,
settings, notes, avatar, colour, schedule and download rules. The app
adds the automation and coordination layer the web UI does not have:
scheduled sending with attachments, silent auto-approve (off by
default), automatic downloads with original filenames, encrypted
backup/restore that preserves logins, shared connectors, and a Team
Muse workflow engine (Do, Cross-check, Finalize) with an owner
approval gate.

## Features

- **15 isolated accounts** - separate WebView profile and process per
  account (`:acc01` to `:acc15`); switch instantly from the top strip,
  fixed "+ Add" button, rename and custom avatar per account.
- **No reload, no lost draft** - leaving, re-entering or switching
  accounts keeps the page, scroll position and unsent draft intact;
  light/dark theme switches in place.
- **Team Muse coordination** - Do -> Cross-check (checklist) ->
  Finalize workflows, roles per account, scheduled wake-ups, file
  exchange between accounts, bounded review rounds, an approval gate
  before anything is sent externally, one-tap templates and a
  step-by-step log.
- **Shared connectors** - one login per external service (GitHub,
  Facebook, Google, Cloudflare, hosting panels, WordPress and more)
  held in a separate vault, granted to individual Muse accounts for a
  limited time with revocable, logged access. Connectors are not
  accounts and never appear in the account strip. Sensitive panels
  default to short grants; cookies are never copied between profiles.
- **Silent auto-approve** - a visible per-account function, **off by
  default**. When enabled it approves routine prompts silently, while
  payment/purchase prompts always stay visible for the owner to
  decide. Every approval is logged.
- **Downloads done right** - automatic and manual downloads keep the
  original filename and extension (never a domain name or `.bin`);
  duplicates get ` (1)` before the extension; tapping an attached
  file in chat always downloads it, with progress and retry.
- **Scheduled sending** - exact date-and-time jobs per account, with
  attachments, catch-up runs after a missed slot, and notifications
  instead of silent failures.
- **Backup and restore** - full backup including login sessions,
  optional password encryption (AES-256-GCM), automatic scheduled
  backups, and restore without signing in again. PIN/biometric app
  lock, per-account settings cloning, separate windows and
  picture-in-picture.
- **Account management** - long-press an account tab (or Manage >
  Manage accounts) to delete an account completely; the freed slot is
  reused by "+ Add". Connectors can be deleted with their session.
- **Compact professional UI** - icon plus label on every button and
  menu, grouped menus (Page / Automation / Data / Manage), bundled
  font, no text-only menus. Desktop 1.8.x adds a collapsible left
  account sidebar, Light / Dark / System theme, full English /
  Vietnamese UI, a Ctrl+K command palette, Ctrl+Tab account
  switching, a status dashboard, settings export/import and an
  optional GitHub-releases update check. Panels and dialogs always
  render above the web view (the native view shrinks beside the
  panel and hides under dialogs, without reloading).
- **Unified 1.8.7** - Android and Desktop share one version and feature
  set where the platform allows: final logo, public copy, Team workflows
  with presets, shared knowledge/style library with approval gate,
  Master UI dropdowns/sheets, spellcheck permanently off, chat-name
  tabs/strip, deduplicated menus, shared connectors, and an
  **Enter = Send / Enter = New line** setting (Shift+Enter does the
  opposite) applied to every account/app composer. Android keeps its
  15-account cap, top account strip and no left rail; Desktop keeps
  unlimited accounts/apps and the two-column app/account sidebar.
- **Desktop multi-app workspace (1.8.5, refined in 1.8.6)** - a
  two-column left sidebar (icon-only apps, then the selected app's
  accounts, collapsible with Ctrl+B) with no account or app limit,
  Chrome-style chat tabs named after their conversation, custom
  dropdowns throughout, a pinnable side panel, find-in-page from the
  address bar, spellcheck underlines off, and a frameless window
  with a compact in-app drag bar (thick frame kept, so screenshot,
  split-screen and Snap tools work normally).
- **Team panel and shared library (Desktop 1.8.5)** - a right-hand
  team feed with file/image exchange, product approval cards and
  five ready-made workflows, coordinated by the owner or by a main
  Muse, across Muse, Gemini, Meta AI, ChatGPT and custom apps. The
  shared library holds knowledge, style, code, images and files in
  one place, versioned, and syncs to accounts only after owner
  approval.
- **Desktop 1.8.8 fixes** - Google/Gmail/Gemini sign-in popups open
  in-app on the same account session with no Electron menu window
  and no Electron user-agent/client-hint/`webdriver` signals (with
  an honest system-browser fallback if Google still refuses an
  embedded shell); instant tooltips on the collapsed account
  column; no click/hover layout jitter; the pinned side panel
  docks into the layout instead of overlaying; Team panel ordered
  members/roles, workflow, feed, composer; Mono / Warm / Midnight
  themes with Light / Dark / System mode, persisted.
- **One-command Windows build** - `npm run dist:win` in `desktop/`
  produces the NSIS installer `MuseLEHA-Setup-<version>.exe` and the
  portable `MuseLEHA-<version>-win64.zip` via electron-builder.

## Screenshots

Screenshots live in [`docs/screenshots/`](docs/screenshots/README.md).
Add current Android and Windows captures there and reference them
here, for example:

```markdown
![Account strip](docs/screenshots/android-account-strip.png)
![Team Muse](docs/screenshots/android-team.png)
![Desktop](docs/screenshots/windows-desktop.png)
```

## Installation

### Android

1. Download `MuseLEHA-<version>.apk` from the GitHub Releases page
   (or build it yourself, see below).
2. Open the APK on the device and allow installation from that source
   when Android asks.
3. Installing a newer APK over an older one keeps all logins,
   settings, notes, avatars and schedules. Minimum Android 8.0
   (API 26); target API 34.

Release APKs are signed with the maintainer key. A build produced by
CI without signing secrets uses an ephemeral debug key instead and
cannot be installed over a release build (different signature) - use
it only for testing on a clean install.

### Windows

1. Download `MuseLEHA-Setup-<version>.exe` from GitHub Releases and
   run it (per-user install, Start Menu and desktop shortcuts,
   uninstaller included), or download the portable
   `MuseLEHA-<version>-win64.zip`, unzip it anywhere and run the
   executable inside, keeping the sibling DLLs and `resources/`
   folder next to it.
2. The Windows build is not code-signed yet, so SmartScreen may warn
   on first run: choose **More info**, then **Run anyway**.

## Usage

1. Tap **+ Add** to create an account slot and sign in to Muse once.
2. Tap an account avatar in the top strip to switch accounts in
   place; long-press a tab for rename, note, avatar, colour, settings
   and delete.
3. Open the menu for Page, Automation, Data and Manage groups:
   downloads, silent auto-approve, scheduled jobs, backup/restore and
   app lock live there.
4. Use **Team Muse** in the header to order coordinated work across
   accounts, and the **Connectors** section to sign in to external
   services once and grant time-limited access to chosen accounts.

## Connectors

Connectors are shared, separately authenticated sessions for external
services - they are not Muse accounts and not extra apps. The owner
connects a service once; one main Muse approves other accounts'
requests for time-limited, revocable access, and every grant and use
is written to an audit log. Passwords and cookies are never copied
into account profiles. See [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md).

## Team coordination

Team Muse turns several accounts into a small production line:
a **Do** account produces the work, a **Cross-check** account reviews
it against a checklist and returns a PASS / NOT YET PASS verdict, and
a **Finalize** account ships the final result after the owner
approval gate. Workflows can wake accounts on a schedule, pass files
between steps, retry captures, and stop after a bounded number of
rounds. Every step is logged.

## Architecture

```mermaid
flowchart TB
    subgraph Android["Android app (android/, pure Java, no Gradle)"]
        Main["MainActivity<br/>account management"]
        Strip["Top account strip<br/>+ Add, menu, Team Muse"]
        subgraph Slots["15 isolated account processes"]
            A1[":acc01 WebView profile"]
            A2[":acc02 WebView profile"]
            A15[":acc15 WebView profile"]
        end
        Team["TeamEngine / TeamStore<br/>Do - Cross-check - Finalize"]
        Vault["VaultStore / VaultLogic<br/>connectors, grants, audit"]
        Auto["AutoEngine / Scheduler / Jobs<br/>auto-approve, downloads, schedule"]
        Backup["Backup / AutoBackup<br/>AES-256-GCM, session restore"]
    end
    subgraph Desktop["Windows app (desktop/, Electron)"]
        DMain["main process<br/>isolated partitions per account"]
    end
    Muse["Muse web app"]
    Services["External services<br/>GitHub, Google, Cloudflare, ..."]
    Strip --> Slots
    Main --> Slots
    Team --> Slots
    Vault --> Services
    Vault -. "time-limited grant" .-> Slots
    Auto --> Slots
    Backup --> Slots
    Slots --> Muse
    DMain --> Muse
```

More detail: [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md).

## Build from source

### Android

Requirements: JDK 17 and the Android SDK (build-tools 35.0.0,
platform android-34). No Gradle and no external libraries.

```bash
cd android
./test.sh    # JVM unit tests for the pure-logic classes
./build.sh   # APK into ../dist/MuseLEHA-<version>.apk
```

`build.sh` reads `JAVA_HOME` and `ANDROID_SDK` (or `ANDROID_HOME`)
from the environment and takes the version from
`android/version.properties`. Without signing variables it generates
an ephemeral debug keystore under `android/build/`; with
`KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`
set it produces a release-signed APK. See
[`docs/SECRETS.md`](docs/SECRETS.md).

### Windows

Requirements: Node.js 20 on Windows.

```bash
cd desktop
npm install        # or npm ci when a lockfile is present
npm test
npm run dist:win   # NSIS Setup exe + portable zip into desktop/dist/
```

### Repository scripts

```bash
npm run test:android     # Android unit tests
npm run build:android    # Android APK
npm run build:desktop    # Windows executable (on Windows)
./scripts/bump-version.sh 1.7.5        # bump version everywhere
./scripts/update-readme.sh             # sync README version badges
./scripts/changelog-from-commits.sh v1.7.4   # draft changelog entry
```

## GitHub Actions release workflow

[`.github/workflows/build.yml`](.github/workflows/build.yml) runs on
every push and pull request:

- **Android job** (Ubuntu, JDK 17, Android SDK): runs the unit tests,
  decodes the release keystore from secrets when present (otherwise
  uses an ephemeral debug key), builds the APK and uploads it as a
  workflow artifact.
- **Windows job** (`windows-latest`, Node 20): installs desktop
  dependencies (`npm ci` when a lockfile exists, otherwise
  `npm install`), runs desktop tests, builds the executable and
  uploads it as a workflow artifact.

Pushing a version tag publishes a release:

```bash
./scripts/bump-version.sh 1.7.5
git commit -am "Release 1.7.5"
git tag v1.7.5
git push origin main v1.7.5
```

On a `v*` tag the workflow additionally creates a GitHub Release with
the APK and the Windows build attached, regenerates the changelog
section from commits since the previous tag, updates the README
version markers, and commits those documentation updates back with
`[skip ci]`. Full procedure: [`docs/RELEASE.md`](docs/RELEASE.md).

## Signing secrets

Release signing is provided only through GitHub Actions secrets -
never commit a keystore, certificate or password. Required secrets:
`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`;
optional: `WINDOWS_CERT` (and related password) for Windows code
signing. Setup instructions: [`docs/SECRETS.md`](docs/SECRETS.md).

## Privacy and security

- Account profiles are isolated per account; logins, cookies and
  storage never leak between accounts or from connectors.
- Backups can be encrypted with a user password (AES-256-GCM);
  the app-lock PIN hash never leaves the device and is excluded
  from backups.
- Silent auto-approve is off by default, payment prompts are never
  auto-approved, and approvals are logged.
- Connector access is time-limited, revocable and audit-logged;
  passwords and cookies are not copied into account profiles.
- Signing keys live only in maintainer storage and GitHub secrets;
  CI builds without secrets are debug-signed and clearly not
  release builds.
- The app talks to Muse and to services the owner connects; there
  is no analytics or advertising SDK.

## Roadmap

- Publish current screenshots and a short demo video.
- Windows code signing in CI when a certificate is available.
- More connector presets and per-connector health checks.
- Richer Team Muse templates and reporting.
- Keep Android and desktop feature parity where the platforms allow.

## Contributing

Issues and pull requests are welcome. Please:

1. Keep the model intact: 1 account = 1 Muse, top account strip,
   no side rail, no pinning, connectors separate from accounts.
2. Run `android/test.sh` (and desktop tests for desktop changes)
   before opening a pull request.
3. Keep code comments in professional English; UI strings may be
   localized.
4. Never commit keystores, certificates, passwords, tokens or
   personal data. CI secret-scans the repository.
5. Update `CHANGELOG.md` for user-visible changes.

## License

MuseLEHA is licensed under the **Apache License, Version 2.0**.
Copyright Le Ha. See [`LICENSE`](LICENSE) and [`NOTICE`](NOTICE).

## Release distribution

Drive keeps only the latest version: after uploading a new build to
the shared Drive folder (`<AppName>/<YYYY-MM-DD>/`), older superseded
builds of the same app in that folder are moved to trash. The latest
Android APK and the latest desktop installer/portable/source remain.
