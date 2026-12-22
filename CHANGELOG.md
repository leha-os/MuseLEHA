# Changelog

All notable changes to MuseLEHA are documented here. The format is
based on Keep a Changelog, and this project adheres to semantic
versioning for the Android app (`android/version.properties`).

<!-- CHANGELOG:INSERT -->

## [1.8.3] - 2026-12-22

### Fixed
- Desktop full-frame layout: the app now uses a fixed grid shell
  (sidebar + tab strip + toolbar + page) pinned to the window frame,
  the account page fills the remaining area exactly at every window
  size, Snap layout and DPI scale, and the side panel overlays the
  page instead of squeezing it. UI scale now zooms the app chrome
  only, never the page area.

## [1.8.2] - 2026-12-22

- Desktop architecture fix: account pages are now DOM `<webview>`
  elements in the flex layout (`persist:accNN`, connectors
  `persist:vault`) instead of a native view layer with manual bounds,
  so the Muse page always fills the window, the composer stays
  visible, and panels/dialogs overlay above the page.
- Windows Snap / split-screen: standard resizable frame, fluid
  layout at half/quarter widths, sidebar auto-collapses below 900px,
  panel overlays full-height below 700px, DPI scaling handled by
  Chromium layout.
- Existing logins migrate automatically from the old partition names.
- Chrome-like per-account tab strip (restore, Ctrl+T/W/Tab, drag
  reorder), page zoom 50-200% per account (Ctrl+=/-/0, pinch),
  interface scale 80-150%, redesigned About dialog and a
  professional copywriting sweep (EN/VI).

## [1.8.1] - 2026-12-22

- Desktop: web view now follows window resize/maximize/restore and
  sidebar/panel changes; composer stays visible.
- Desktop: settings/quick panel is never covered by the web layer.
- Desktop: narrower left sidebar (176px, 56px collapsed), icon-only
  menu button.



## [1.8.0] - 2026-12-22

Desktop public-grade rebuild: collapsible left account sidebar,
compact Master UI, Light/Dark/System theme, full English/Vietnamese
UI, Ctrl+K command palette, Ctrl+Tab switching, status dashboard,
settings export/import, GitHub-releases update check, panel/dialog
z-order fix over the web view, and one-command NSIS Setup + portable
zip build (`npm run dist:win`). Drive distribution keeps only the
latest version.


## [1.7.5] - 2026-12-22

### Fixed

- Desktop branding is now one unified logo mark everywhere: the same
  eight-point teal-to-blue spark in the app icon, header, empty state,
  account avatars and About dialog (previously the Windows icon, the
  blue empty-state tile and the outline avatar mark all differed).
- Desktop buttons and labels no longer break mid-phrase: buttons are
  nowrap with content-sized minimum width, and menu labels truncate
  with an ellipsis instead of wrapping onto broken lines.
- Android performance: smooth mode pauses page scanning for hidden
  accounts and returning to the app no longer reloads the page.

## [1.7.4] - 2026-12-22

### Added

- Delete an account completely from the long-press account menu or
  Manage > Manage accounts: login, profile and schedule for that slot
  are removed and the freed slot is reused by "+ Add". Deleting the
  last account leaves one fresh empty slot.
- Delete a shared connector together with its login session from the
  connector detail screen.
- Professional GitHub repository layout: Android source under
  `android/`, Windows desktop under `desktop/`, CI builds for both,
  tag-driven GitHub Releases, Apache-2.0 licensing.

### Changed

- Removed the account pinning/priority feature entirely, in line with
  the 1 account = 1 Muse model: accounts always appear in slot order,
  with no pin toggle, star badge or priority reordering.
- Code comments standardized to professional English with SPDX
  Apache-2.0 headers.

## [1.7.3] - 2026-12-22

### Fixed

- Tapping an attached file in chat now always downloads it, keeping
  the original filename and extension, with progress and retry into
  `Downloads/MuseLEHA/<account>/`.

## [1.7.2] - 2026-12-22

### Fixed

- Download filename resolution and manual-download classification for
  document, image, video, audio and archive links (never a domain
  name, never `.bin`).

## [1.7.0] - 2026-12-21

### Added

- Master UI: Muse logo, MuseLEHA name and current account in the
  header, Team Muse button in the header, top account avatar strip
  with a fixed "+ Add" button, icon-plus-label grouped menus
  (Page / Automation / Data / Manage), in-place light/dark theme.
- Team Muse coordination: Do, Cross-check and Finalize roles,
  scheduled wake-ups, file exchange, bounded rounds, owner approval
  gate, one-tap templates and step logs.
- Shared connectors vault: one login per external service, granted
  to accounts for a limited time with revocable, logged access;
  connectors are separate from the account strip.
- Silent auto-approve as a visible per-account function, off by
  default, never for payment prompts, with an approval log.

## [1.6.0] - 2026-12-21

### Added

- Scheduled sending with exact date and time and attachments.
- Backup/restore preserving login sessions, optional AES-256-GCM
  password encryption, automatic backups, PIN/biometric app lock,
  per-account settings cloning, separate windows and
  picture-in-picture.

## [1.5.0] - 2026-12-21

### Changed

- Layout model settled: account avatars on top, instant in-place
  switching without reload or draft loss, notes only in
  edit/settings, rename and custom avatar per account.

## [1.0.0] - 2026-12-21

### Added

- First MuseLEHA release: multiple isolated Muse accounts in one
  Android app, each with its own profile, settings and downloads.
