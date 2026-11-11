---
title: Nix Devshell
parent: Developer Guide
nav_order: 12
last_updated: 2026-10-23
description: Reproducible Nix flake toolchain for this fork — JDK 25, JetBrains Runtime 25, and Android SDK 37.2 without installing anything on the host.
aliases:
  - nix
  - nix-flake
  - devshell
---

# Nix Devshell

This fork ships a `flake.nix` at the repository root that pins the complete
Android toolchain. It is additive: no Gradle script or
`config.properties` value is changed, so the flake can be dropped or rebased away
without touching the build.

## What it provides

| Component | Version | Why |
| :--- | :--- | :--- |
| JDK | 25 (`pkgs.jdk25`) | The build logic requires `jvmToolchain(25)`; Android bytecode targets 21. |
| JetBrains Runtime | 25 (`pkgs.jetbrains.jdk`) | `:desktopApp` pins a JBR 25 toolchain because ProGuard needs the `jmods` that Temurin 25 no longer ships. |
| Android SDK | Platform **37.2**, build-tools **36.0.0** and **37.0.0**, platform-tools, cmdline-tools | `config.properties` sets `COMPILE_SDK=37` and `COMPILE_SDK_MINOR=2`; AGP 9.5 asks for build-tools 36.0.0. |
| Gradle | wrapper (`9.9.0-milestone-2`) | Downloaded and checksum-verified by the existing wrapper; the flake does not replace it. |
| Helper tools | git, make, unzip/zip, curl, python3, jq, ripgrep, file, cacert | `scripts/sort-strings.py`, `scripts/*.sh`, and general Gradle work. |
| Graphics libs | libglvnd, Mesa, X11, fontconfig, freetype, ALSA | Compose UI tests load Skiko's `libskiko-linux-x64.so`, which needs `libGL.so.1` and the X11 stack. |

## Usage

```shell
cd jentastic-android
nix develop
./gradlew :androidApp:assembleFdroidDebug
```

`nix develop --command ./gradlew …` works too for one-off commands from scripts.
The shell prints the resolved `JAVA_HOME`, `ANDROID_HOME`, `GRADLE_USER_HOME`, and
whether `platforms/android-37.2` was found.

Useful targets:

```shell
./gradlew :androidApp:assembleFdroidDebug     # OSS debug APK
./gradlew :androidApp:assembleGoogleDebug     # Google flavor (placeholder Maps key)
./gradlew :androidApp:testFdroidDebugUnitTest
./gradlew spotlessApply detekt detektTypeResolved
./gradlew allTests kmpSmokeCompile
```

Output APKs land in `androidApp/build/outputs/apk/fdroid/debug/`
(`arm64-v8a`, `armeabi-v7a`, and `universal`).

## Why the flake patches `androidenv`

nixpkgs' `androidenv` catalog stops at **android-37.0**, while this project
compiles against **37.2**. `flake.nix` reads nixpkgs' `repo.json`, merges a 37.2
platform entry, and hands the result to `androidenv.composeAndroidPackages` via
`repoJson`. The entry is lifted from Google's
[`repository2-3.xml`](https://dl.google.com/android/repository/repository2-3.xml)
with the archive URL, size, and SHA-1 pinned, so the download is reproducible.

When upstream moves to a newer minor API or build-tools:

1. Update the entry in `flake.nix` (`packages.platforms."<version>"`, plus
   `platformVersions` and `buildToolsVersions`) from `repository2-3.xml`.
2. Run `nix flake lock` if the nixpkgs pin should move as well.
3. Re-run the build verification below.

## NixOS specifics handled by the shell

- **aapt2:** the `aapt2` binary AGP downloads from Maven cannot execute on NixOS
  (no `/lib64/ld-linux-*`). The shell writes
  `android.aapt2FromMavenOverride` into the project-local `GRADLE_USER_HOME`.
- **Toolchains:** `org.gradle.java.installations.paths` points at both JDKs so
  Gradle resolves JDK 25 and JBR 25 without auto-provisioning.
- **Gradle home:** `GRADLE_USER_HOME` is `<repo>/.gradle-nix` (git-ignored) so
  the generated `gradle.properties` and caches stay with the checkout.
- **Licenses:** `androidenv.override { licenseAccepted = true; }` installs the
  Android SDK licenses inside the Nix store; the SDK itself stays read-only.
- **Compose UI tests:** `LD_LIBRARY_PATH` points at libglvnd/Mesa/X11 so Skiko can
  load `libskiko-linux-x64.so`; without it every `runComposeUiTest` fails with
  `libGL.so.1: cannot open shared object file`.

## Verified

```text
$ nix develop --command bash -c './gradlew :androidApp:assembleFdroidDebug'
BUILD SUCCESSFUL in 9m 4s
480 actionable tasks: 467 executed, 5 from cache, 8 up-to-date
```

## Troubleshooting

| Symptom | Cause / fix |
| :--- | :--- |
| `Path 'flake.nix' … is not tracked by Git` | Nix only sees tracked files. `git add flake.nix flake.lock` (a commit is needed for a clean clone). |
| `The SDK directory is not writable` | AGP is trying to install a missing package. Add the requested version to `buildToolsVersions` / `platformVersions` rather than letting it write to the store. |
| `Cannot find a Java installation … vendor=JetBrains` | JBR is missing from `org.gradle.java.installations.paths`; re-enter the shell. |
| `Invalid Java installation found at ~/.jdks/jbr-21…` | Harmless auto-detection warning about an unrelated host JDK. |
| `remote build cache was disabled … due to errors` | Develocity has no CI credentials locally; harmless. |
| Disk usage grows quickly | `.gradle-nix` is several GB; delete it to reset caches. |

## Keeping the fork reviewable

The flake touches only `flake.nix`, `flake.lock`, `.gitignore`, and this page
(plus a README pointer). Nothing under `build-logic/`, `gradle/`, or
`config.properties` is modified, so upstream rebases should be conflict-free.
