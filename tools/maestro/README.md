# Maestro flows (Android, test-only)

UI flows for `com.leha.museleha`, run against a debug/release APK on an
emulator or device with Maestro installed (see `docs/TOOLS-1.9.10.md`).
Flows assert on visible Vietnamese labels, so they need at least one
named account already set up; they never enter credentials or secrets.

Run one flow: `maestro test tools/maestro/team.yaml`
Run all:      `maestro test tools/maestro/`
