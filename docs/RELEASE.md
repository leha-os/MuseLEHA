# Release Guide

Copyright Le Ha. Licensed under the Apache License, Version 2.0.

## Versioning

- The release version lives in `android/version.properties`
  (`versionName` / `versionCode`), mirrored to the root
  `version.properties`, `package.json`, the Android manifest and the
  README version markers by `scripts/bump-version.sh`.
- Tags are `v<versionName>`, for example `v1.7.4`.

## Cutting a release

```bash
./scripts/bump-version.sh 1.7.5        # updates version files + README
# edit CHANGELOG.md, or draft it from commits:
./scripts/changelog-from-commits.sh v1.7.4 1.7.5 >> /tmp/entry.md
git add -A
git commit -m "Release 1.7.5"
git tag v1.7.5
git push origin main v1.7.5
```

## What CI does

`.github/workflows/build.yml`:

1. **Every push / pull request**
   - Android job (Ubuntu, JDK 17, Android SDK): unit tests, then an
     APK build. If the signing secrets exist, the APK is
     release-signed; otherwise an ephemeral debug key is used.
   - Windows job (`windows-latest`, Node 20): desktop tests and the
     portable executable build.
   - Both builds are uploaded as workflow artifacts.
2. **Version tags (`v*`) only**
   - The same two builds run, then a GitHub Release is created for
     the tag with the APK and the Windows build attached. Release
     notes are generated from commits since the previous tag.
   - The README version markers and a generated CHANGELOG section
     are committed back to the default branch with `[skip ci]`, so
     documentation always matches the latest release. This step is
     guarded to tag builds and uses `permissions: contents: write`.

## Manual verification checklist

- Install the release APK over the previous version on a real device;
  confirm logins, settings, notes and schedules survive.
- Switch accounts and confirm no page reload and no lost draft.
- Download an attached file from chat and confirm the original
  filename and extension.
- Run `MuseLEHA.exe` from the unzipped Windows folder and confirm
  accounts load.
- Confirm the GitHub Release assets match the tag version and that
  the README badge shows the new version after the `[skip ci]`
  commit.

## Rollback

Releases are immutable once published. To roll back, publish a new
patch version (for example `1.7.6`) containing the fix; Android
install-over upgrades require a higher `versionCode`, so never reuse
a version code.
