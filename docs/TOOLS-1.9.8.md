# MuseLEHA 1.9.10 — tooling: adopted vs deferred

Rule for this pass: low-risk, no secrets, nothing added to the runtime
build or shipped app. Everything below is config/docs only; no
`package.json`, Gradle, or version file was touched.

## Adopted (config added in this pass)

| Tool | Version/config | Licence | Runtime vs test | Size impact | What was added |
|---|---|---|---|---|---|
| Style Dictionary | v4 (`style-dictionary@^4`, dev-only, not installed) | Apache-2.0 | build-time/test only | 0 in app; dev install only | `tools/design-tokens/tokens.json` + `style-dictionary.config.mjs` generating CSS variables + Android constant listing into `tools/design-tokens/dist/` |
| Playwright | `@playwright/test@^1.49` (dev-only, not installed) | Apache-2.0 | test only | 0 in app; browser download only on the test machine | `tools/playwright/playwright.config.ts` + `specs/desktop-smoke.spec.ts` (shell, Team drawer, About via Electron launch) |
| Maestro | Maestro CLI 1.x/2.x (external binary, not vendored) | Apache-2.0 | test only | 0 in app | `tools/maestro/*.yaml` flows: account switch/badge, menu, settings, schedule, add job, auto-approve hide, team |
| Dependabot | GitHub-native config | n/a (GitHub service) | CI only | 0 | `.github/dependabot.yml` (npm `/desktop`, npm `/desktop/app`, github-actions; weekly) |
| CodeQL | `github/codeql-action@v3` | MIT (action) | CI only | 0 | `.github/workflows/codeql.yml` (javascript-typescript; java-kotlin with `build-mode: none`, since Android has no Gradle build for autobuild) |
| Gitleaks | `gitleaks/gitleaks-action@v2` | MIT | CI only | 0 | `.github/workflows/gitleaks.yml` (full-history secret scan; uses only the default `GITHUB_TOKEN`, no added secrets) |
| OSV-Scanner | `google/osv-scanner-action@v2.2.3` reusable workflow | Apache-2.0 | CI only | 0 | `.github/workflows/osv-scanner.yml` (recursive dependency vulnerability scan) |

Notes:

- Style Dictionary is deliberately **not wired into the runtime
  build**: `Ui.java` constants remain the source of truth for 1.9.10.
  `tokens.json` mirrors them; generated output is for diffing/CSS
  adoption. Wiring it in (generated `UiTokens.java`, Desktop CSS vars)
  is a follow-up once the token set survives a release unchanged.
- Playwright specs are smoke-level and text-based; they need a
  dev-only install (`npm i -D @playwright/test` in a scratch/tools
  workspace, not in the shipped Desktop package) plus the Electron
  binary from the existing Desktop devDependencies. They were not run
  in this pass (no dependencies installed here).
- Maestro flows assert on visible Vietnamese labels and need one named
  account set up; they enter no credentials. Not run in this pass (no
  emulator/device here).
- CI workflows use least-privilege `permissions:` and no repository
  secrets beyond the default `GITHUB_TOKEN`.

## Deferred (documented, not added)

| Tool | Licence | Why deferred | Trial plan |
|---|---|---|---|
| electron-updater | MIT | Runtime dependency + publish/update-feed decisions (GitHub Releases provider, signing, staged rollout, downgrade policy) are release-process changes, not a UI pass. Adding it without a signed, tested update channel risks broken self-updates. | Trial on a branch: add as Desktop dependency, point `publish` at GitHub Releases, test update 1.9.6 → 1.9.10 on a clean Windows VM (check signature, restart-to-install, offline failure), keep the manual "Kiểm tra cập nhật" releases link as fallback, then decide. |
| Sentry (Android/Desktop) | MIT SDKs / BSL server | Needs a DSN/account decision, privacy review (account names, chat content must never be sent), and adds runtime size + network calls. | Decide hosting (sentry.io vs self-host), scrub PII by allowlist, trial in a debug build, measure APK/installer size delta before adopting. |
| AndroidX | Apache-2.0 | The Android UI is intentionally programmatic with no AndroidX; adopting it is an architecture migration (appcompat/material, build changes) with regression risk across every screen. | Only if a concrete need appears (e.g. a component that cannot be built with framework widgets); migrate one screen behind the existing `Ui` API first. |

## Verification in this pass

- `tokens.json` parses as JSON; all `.github` and Maestro YAML parses.
- Playwright/Maestro/Style Dictionary were **not executed** (tools not
  installed in this environment); configs are ready to run after the
  dev-only installs above.
