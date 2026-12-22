# MuseLEHA for Android

Native Android shell (pure Java, no Gradle, no external libraries) that
keeps up to 15 isolated Muse accounts warm and switchable in place:
1 account = 1 Muse, a top account strip with a fixed "+ Add" button,
no side rail and no pinning. See the repository root `README.md` for
the full feature list.

## Layout

- `java/com/leha/museleha/` - application source
- `res/` - resources (icons, fonts, themes)
- `test/com/leha/museleha/` - JVM unit tests and Node harnesses
- `AndroidManifest.xml` - package `com.leha.museleha`, minSdk 26, targetSdk 34
- `version.properties` - single source of truth for versionName/versionCode
- `build.sh` - CI-friendly build (aapt2 + javac + d8 + zipalign + apksigner)
- `test.sh` - compile and run the JVM unit tests

## Build

```bash
./test.sh    # unit tests
./build.sh   # APK into ../dist/ (ephemeral debug signing by default)
```

Release signing is supplied through environment variables only
(`KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`);
see `../docs/SECRETS.md`. Never commit a keystore or credentials.

Copyright Le Ha. Licensed under the Apache License, Version 2.0.
