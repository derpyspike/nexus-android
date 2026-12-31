<div align="center">

<img src="androidApp/src/main/ic_launcher2-playstore.png" alt="Jentastic logo" width="128" />

# Jentastic

**An unofficial Android and desktop client for Meshtastic® off-grid mesh radios,<br/>with extra diagnostics for Nexus firmware and OxiCore/MeshCore bridging.**

[![Version](https://img.shields.io/badge/version-2.8.529-b39ddb?style=flat-square)](https://github.com/derpyspike/nexus-android/releases)
[![License: GPL v3+](https://img.shields.io/badge/license-GPL--3.0--or--later-blue?style=flat-square)](LICENSE)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3ddc84?style=flat-square&logo=android&logoColor=white)](#install)
[![Desktop](https://img.shields.io/badge/desktop-Linux%20(Compose)-4285f4?style=flat-square&logo=linux&logoColor=white)](guide/desktop.md)
[![Kotlin Multiplatform](https://img.shields.io/badge/Kotlin-Multiplatform-7f52ff?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org/docs/multiplatform.html)
[![Fork of Meshtastic-Android](https://img.shields.io/badge/fork%20of-Meshtastic--Android-67ea94?style=flat-square)](https://github.com/meshtastic/Meshtastic-Android)

[Features](#features) · [Install](#install) · [Build](#build) · [Docs](#docs) · [Legal](#license-and-trademarks)

</div>

---

Jentastic is a fork of [Meshtastic-Android](https://github.com/meshtastic/Meshtastic-Android), maintained by
**derpyspike**. It works with stock Meshtastic firmware and shows more when the radio runs **Nexus** firmware.
Version **2.8.529**, Android 8.0+ (API 26), application ID `com.derpyspike.jentastic`.

> [!NOTE]
> Meshtastic® is a registered trademark of Meshtastic LLC. Jentastic is an independent community project. It is
> **not affiliated with or endorsed by** Meshtastic LLC. Based on Meshtastic-Android, Copyright (c) Meshtastic LLC,
> modified 2026 by derpyspike, and distributed under the GNU GPL v3 or later.

## Features

| | Area | What you get |
| :-: | :--- | :--- |
| 💬 | **Chat** | RSSI/SNR, relay, hops, frequency error and coding rate on every received message, plus the full ACK relay list. |
| 📡 | **Nodes** | Relay and signal details, firmware badges, infrastructure and OxiCore filters, packet counts. |
| 📊 | **Traffic** | Channels, Ports, Nodes and Relays tabs, with per-`relay_node` RSSI, SNR and frequency error. |
| 🧭 | **Requests** | Zero-hop broadcast traceroute, and traceroute or position requests on a channel you pick. |
| 🛰️ | **OxiCore** | Command console, trace/ping, raw packet log and a filterable MeshCore contact list. |
| 📁 | **Files and vault** | XModem transfers and a `/nexus.bin` vault viewer. |
| 🗺️ | **Map** | All nodes / Meshtastic / OxiCore filter. |
| 🖥️ | **Desktop** | The same app for Linux, with tray, notifications and a status bridge for bars. |

Details for each: **[feature guide](guide/features.md)**.

## Install

Get the APK and `SHA256SUMS` from [Releases](https://github.com/derpyspike/nexus-android/releases), or
[build it](guide/building.md). It installs next to the official Meshtastic app.

```shell
sha256sum -c SHA256SUMS --ignore-missing
```

## Build

JDK 25 is required; the Nix flake provides it together with the Android SDK.

```shell
nix develop
./gradlew :androidApp:assembleFdroidDebug
```

## Docs

| Guide | What is in it |
| :--- | :--- |
| [Features](guide/features.md) | Every fork feature in detail |
| [Voice notes](guide/voice.md) | Packet format, models and how to build with them |
| [Building](guide/building.md) | Nix and plain Gradle builds, checks, release signing, GitHub Actions, versioning |
| [Desktop](guide/desktop.md) | Running on Linux, tray, status bridge, Waybar, packaging state |
| [Reference](guide/reference.md) | Database changes and known limitations |
| [Developer docs](docs/en/developer/) | Architecture and contribution notes, mostly from upstream |

## License and trademarks

- **GPL-3.0-or-later**; see [LICENSE](LICENSE). The source for the published APKs is this repository.
- Based on Meshtastic-Android, Copyright (c) Meshtastic LLC and contributors. Modified 2026 by derpyspike.
- Meshtastic® is a registered trademark of Meshtastic LLC, used here only to describe compatibility. Jentastic is
  not affiliated with or endorsed by the Meshtastic project.
- Third-party licenses are listed in the app under **Settings → About → Acknowledgements**.
