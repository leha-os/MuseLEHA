# Vendored AndroidX libraries (1.9.13)

MuseLEHA's Android build is manual (aapt2 + javac + d8, no Gradle).
From 1.9.13 the two jars below are vendored in-tree so the manual
pipeline can compile and dex them; `android/build.sh` puts both on
the javac classpath and passes both to d8. They are unmodified
binaries from Google Maven, Apache License 2.0 (see LICENSE.txt in
each folder).

## androidx.webkit 1.12.1

- Purpose: `ProxyController`/`ProxyConfig` (PROXY_OVERRIDE, real
  per-process proxy), `WebViewFeature` feature checks, and
  `WebViewCompat.addDocumentStartJavaScript` (identity script at
  document start). Each MuseLEHA account runs in its own process,
  so the process-wide proxy override is per-account in practice.
- Source: https://dl.google.com/dl/android/maven2/androidx/webkit/webkit/1.12.1/webkit-1.12.1.aar
- AAR SHA256: `18a0a51ad129e0c8563f031d46c8a7e61169f56ae84e562a0d75686941262111`
  (matches the .sha256 published beside the AAR on Google Maven)
- Vendored file: `androidx-webkit-1.12.1/webkit-1.12.1-classes.jar`
  (the AAR's `classes.jar`, byte-identical; the AAR has no native
  libraries, no resources beyond an empty values.xml, R.txt empty)
- classes.jar SHA256: `b03291b19348fdb4e7c5a97b316a19d71a583f45e68fd2b9ea2ea0a867e25cad`
- minSdk of the library: 21 (MuseLEHA minSdk 26).

## androidx.annotation-jvm 1.8.1

- Purpose: annotation classes referenced by androidx.webkit
  (compile-time and dex completeness; no runtime behaviour).
  This is the JVM artifact; the plain `annotation` artifact is an
  empty KMP metadata jar with no classes.
- Source: https://dl.google.com/dl/android/maven2/androidx/annotation/annotation-jvm/1.8.1/annotation-jvm-1.8.1.jar
- SHA256: `9aab326d9492800991854360ac248f493ce7f7c3183519309b78ace9e240f6f6`
- Vendored file: `androidx-annotation-jvm-1.8.1/annotation-jvm-1.8.1.jar`

## Known transitive reference not vendored

`androidx.webkit.WebViewAssetLoader` references
`androidx.core.util.Pair` (androidx.core). MuseLEHA never uses
WebViewAssetLoader, so androidx.core is not vendored; d8 may warn
about the missing class but the referenced code path is dead.
If AssetLoader is ever adopted, vendor androidx.core then.

## Updating

Download the new AAR/jar from Google Maven, verify the published
.sha256, replace the jar + LICENSE.txt, rename the folder to the
new version, update the paths in `android/build.sh` and the
hashes above, then rebuild and re-test proxy apply on a device.
