# Signing Secrets

Copyright Le Ha. Licensed under the Apache License, Version 2.0.

Release signing material must never be committed to this repository.
`.gitignore` blocks keystores, certificates, credentials files and
`.env` files, and CI secret-scans the tree. Keys live in exactly two
places: the maintainer's private storage, and GitHub Actions secrets.

## GitHub Actions secrets

Configure under **Settings > Secrets and variables > Actions**:

| Secret | Required | Purpose |
| --- | --- | --- |
| `KEYSTORE_BASE64` | For release APKs | Base64 of the Android release keystore file |
| `KEYSTORE_PASSWORD` | For release APKs | Keystore (store) password |
| `KEY_ALIAS` | For release APKs | Signing key alias inside the keystore |
| `KEY_PASSWORD` | For release APKs | Signing key password |
| `WINDOWS_CERT` | Optional | Base64 of a Windows code-signing certificate (PFX) |
| `WINDOWS_CERT_PASSWORD` | Optional | Password for `WINDOWS_CERT` |

Without the Android secrets, CI still builds and tests everything,
but signs the APK with an ephemeral debug key. Such APKs are for
testing only: Android will not install them over a release-signed
build because the signatures differ.

## Creating the Android keystore secret

On the maintainer machine, with the private keystore file:

```bash
# Linux
base64 -w0 museleha.keystore > keystore.b64
# macOS
base64 -i museleha.keystore -o keystore.b64
```

Paste the contents of `keystore.b64` into the `KEYSTORE_BASE64`
secret, then delete the `.b64` file. In CI the workflow decodes it
into the runner temp directory (`$RUNNER_TEMP`), passes its path to
`android/build.sh` via `KEYSTORE_PATH`, and the runner is discarded
after the job.

## Local release builds

```bash
export KEYSTORE_PATH=/private/path/museleha.keystore
export KEYSTORE_PASSWORD='...'
export KEY_ALIAS='museleha'
export KEY_PASSWORD='...'
cd android && ./build.sh
```

`KEYSTORE_PATH` may also point at a private directory containing
`museleha.keystore` and `credentials.properties`
(`alias=`, `storePassword=`, `keyPassword=`); missing values are
read from that file and never printed. Keep that directory outside
the repository.

## Rules

- Never commit `*.keystore`, `*.jks`, `*.p12`, `*.pfx`, `*.pem`,
  `*.key`, `credentials.properties` or real passwords/tokens.
- Never paste secret values into issues, pull requests, logs or
  release notes.
- If a key or password leaks, rotate it immediately: create a new
  keystore, update the secrets, and note that Android treats a new
  signing key as a different app signature for install-over upgrades.
- Pull requests from forks do not receive secrets; their CI builds
  use the ephemeral debug key automatically.
