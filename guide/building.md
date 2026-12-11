# Building Jentastic

[← Back to the README](../README.md)

## Nix devshell (recommended)

```shell
nix develop
./gradlew :androidApp:assembleFdroidDebug
```

The flake provides JDK 25, JetBrains Runtime 25, Android SDK 37.2, build-tools 36.0.0 and 37.0.0, platform-tools,
the NixOS `aapt2` override, and the GL/X11 libraries Compose UI tests need. See
[docs/en/developer/nix-devshell.md](../docs/en/developer/nix-devshell.md) for details and troubleshooting.

## Standard Gradle

JDK 25 is required.

```shell
./gradlew :androidApp:assembleFdroidDebug      # debug build, upstream debug keystore
./gradlew :androidApp:assembleFdroidRelease    # release build, see signing below
```

No secrets file is needed: the build falls back to the tracked `secrets.defaults.properties`.

## Checks

```shell
./gradlew spotlessApply spotlessCheck detekt detektTypeResolved assembleDebug test allTests
```

Add `kmpSmokeCompile` when a Kotlin Multiplatform module changed.

## Release signing

Release builds are signed with a keystore configured through the git-ignored `keystore.properties`
(`storeFile`, `storePassword`, `keyAlias`, `keyPassword`). The key is never committed. Without that file the
release APK is left unsigned, so it can never carry the public debug key.

## GitHub Actions release

`.github/workflows/nexus-release.yml` is manual-only (`workflow_dispatch`). It builds
`:androidApp:assembleFdroidRelease`, verifies the APK signature, then publishes the universal and per-ABI APKs
with `SHA256SUMS` to a GitHub Release. It refuses to reuse an existing tag; `version_code` is optional and normally left empty.
Configure the four `NEXUS_*` secrets (`NEXUS_KEYSTORE_BASE64`, `NEXUS_KEYSTORE_PASSWORD`, `NEXUS_KEY_ALIAS`,
`NEXUS_KEY_PASSWORD`). No Google Play, Maps, Firebase or Datadog secrets are used.

## Versioning

Fork versions append two digits to the upstream line: `2.8.4` → `2.8.400`, `2.8.401`, … The current
version is `VERSION_NAME_BASE` in [`config.properties`](../config.properties). `versionCode` is `JENTASTIC_VERSION_CODE` in the same file: one fixed number per release, raised by
at least one each time, so the squashed public branch and the full history build the same code. `VERSION_CODE` in
the environment (or the workflow's `version_code` input) still overrides it; without either, the code falls back to
the git commit count plus `VERSION_CODE_OFFSET`.
