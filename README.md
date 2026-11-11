# Jentastic-Android

A debranded, Nexus-firmware-aware fork of [Meshtastic-Android](https://github.com/meshtastic/Meshtastic-Android),
maintained by **Jennifer Sanchez**.

- **Application ID:** `com.derpyspike.jentastic`
- **Current fork line:** `2.8.410`
- **License:** GPL-3.0-or-later (see [LICENSE](LICENSE))
- **Upstream remote:** `upstream` → `https://github.com/meshtastic/Meshtastic-Android.git`

> Based on Meshtastic-Android, Copyright (c) Meshtastic LLC. Meshtastic® is a registered trademark of
> Meshtastic LLC. Jentastic is an independent community project, not affiliated with or endorsed by
> Meshtastic LLC, and is distributed under the GNU GPL v3 or later.

## Fork changes at a glance

| Area | What changed |
| :--- | :--- |
| **Identity** | Renamed to Jentastic, new lavender/white J logo, `com.derpyspike.jentastic` application ID, fork versioning, full trademark/non-affiliation notice. |
| **Theme** | Green brand palette replaced with lavender; notification accent and success/status colours updated. |
| **Chat** | RSSI/SNR on every received LoRa message, relay name + hex, hops used/start, Nexus frequency error + coding rate, OK-to-MQTT emoji, pink signal colour for zero-hop messages, ACK relay list. |
| **Nodes** | Relay name + hex, signal metrics for relayed nodes, FE/CR for direct nodes, hops used/start, OK-to-MQTT emoji, “Only infrastructure” filter, `No NodeInfo XXXX` placeholders. |
| **Traceroutes** | Zero-hop broadcast traceroute button and a grouped results screen; RSSI/SNR/Δf/CR on cards and in the detail popup. |
| **Games** | Chess over direct messages or a channel named Games, with the new compact `JCHESS/1` protocol and legacy `CHESS/1` interoperability. |
| **Packet lookup** | “View on Meshview” for chat messages and debug-log packets, with a configurable instance URL. |
| **Nexus** | Node-detail menu sending RSSI, TELEMETRY, RT, INFO, SETTINGS and STATS commands on the first channel named Jenny, else Nexus. |
| **Build** | Nix flake with JDK 25, JetBrains Runtime 25, Android SDK 37.2 and Compose UI-test graphics libraries. |
| **Devices** | Recent network devices capacity increased from 3 to 8. |
| **Data** | Room schema v71 with automatic migrations for the added node and log columns. |

## Branding and legal identity

- Every user-visible app-identity string says **Jentastic**, including permissions, onboarding, notifications,
  desktop tray text, share subjects, the widget label and the in-app About screen.
- App-identity strings were updated in all bundled locales; ecosystem references to Meshtastic devices, firmware,
  networks and the community are intentionally kept, because they describe compatible hardware/protocols rather
  than this app's name.
- The launcher, splash, notification, widget and desktop icons use a new lavender **J** mark. Vector, PNG, ICO,
  ICNS and tray assets are all replaced.
- The About footer carries the GPL attribution, the Meshtastic® trademark statement and a clear non-affiliation
  statement. The copyright notice is `translatable="false"` so every locale shows the same legal text.
- Generated placeholder node names are **`No NodeInfo XXXX`**. Legacy `Meshtastic XXXX` / `Jentastic XXXX` names
  are normalised on read.
- Export filenames, discovery reports and the HUD image title use the Jentastic name.
- The launcher label in debug builds is still the upstream per-flavor `Fdroid Debug` / `Google Debug` overlay;
  release builds show **Jentastic**.

## Chat and packet diagnostics

### Signal metrics

- **RSSI and SNR** are shown for every received non-MQTT message, not only zero-hop/direct ones.
- The signal-quality screen's chart stacks a **frequency error / coding rate** panel under the RSSI/SNR/noise
  panel whenever the radio reported those Nexus diagnostics.
- **Direct messages** (zero-hop, non-MQTT) render their RSSI/SNR line in pastel pink so they stand out from
  relayed messages. Relayed messages keep the modem-preset-aware quality colours.
- **Relay node**: shown as `relay Name 0xAB` (short name + uppercase low byte), falling back to `0xAB` when the
  node is not known. Direct packets show the sender as the last relay, which is expected.
- **Hops**: shown as `used/start`, e.g. `2/5`, using the packet's `hop_start`. When the start value is unknown,
  the plain used count is shown.

### Nexus diagnostics

Nexus firmware extends `MeshPacket` with receiver-side fields that upstream protobufs do not declare:

- `rx_frequency_error` (tag 63, fixed32 float, Hz)
- `rx_coding_rate` (tag 64, varint 1–7; display denominator is raw + 4)

The app parses these directly from the raw `FromRadio` bytes before Wire can discard them. Parsing is
bounds-checked and every failure path returns “absent”, so stock firmware, truncated packets and malformed
frames cannot break the receive pipeline.

- Chat shows `Δf -123 Hz` and `CR 7` only when present.
- The same values are persisted on mesh logs for traceroute cards/details.

### OK to MQTT

`Data.bitfield` bit 0 is exposed as an **OK-to-MQTT** flag:

- **✅** — sender marked the packet OK to forward over MQTT.
- **🚫** — sender marked it not OK.
- Nothing is shown on firmware that does not report the bitfield.

Shown in the chat diagnostics row and in the node list (from each node's latest packet).

### ACK relays (`Relayed Nx by:`)

For sent messages the app stores every ACK it receives, including:

- the ACK's last relay byte (`relay_node`),
- the ACK's RSSI / SNR,
- Nexus frequency error / coding rate,
- hops used on the ACK's return path.

The bubble status and delivery dialog show:

```text
Relayed 2x by:
Node R2D2 0xAB · -127 dBm · +5.5 dB · Δf -120 Hz · CR 7 · 2 hops,
Node 0xCD · -101 dBm · +8.0 dB · Δf 34 Hz · CR 5 · 1 hops
```

The chat bubble includes the same detail inline; the delivery popup shows it over multiple lines.

> **Limitation:** these are ACK **return-path** relays and the ACK copy's signal metrics, not the relays that
> forwarded the original transmission. The mesh wire format only carries one `relay_node` byte per packet. Nexus
> firmware keeps a real forward-path list internally in `PacketHistory.relayed_by`, but does not expose it to
> the phone.

### JenCore metadata

When Nexus bridges a JenCore/MeshCore frame, the chat diagnostics row adds an **MC** marker and the
JenCore fields the firmware carries: route (`flood`/`direct`/`T-flood`/`T-direct`), hash width (`1B`/`2B`/`3B`),
path hops, region slot when known, relay (`0xAB12` or the last path hash), payload type, and the path tail
as whole public-key prefixes (marked with `…` when the firmware truncated it). RSSI, SNR, Δf and CR keep
showing alongside them.

### Meshview packet lookup

- A **View on Meshview** action opens `https://meshview.meshtastic.es/packet/<packet id>` for a chat message
  (message actions sheet) and for every packet row in the debug log.
- The instance is configurable in the debug panel's settings (gear icon): enter any `http`/`https` root, and the
  app appends `/packet/<id>`. A blank or invalid URL hides both actions.
- The default is the public community instance; run your own Meshview if you prefer.

## Games

### Chess

Open **Play chess** from a direct message's actions sheet. The invite screen lets you choose:

- **Protocol** — `Jentastic (JCHESS/1)` (compact, human-readable, batched moves) or `Legacy (CHESS/1)` for
  mvisions' games build. Both dialects are always decoded; the invite selects which one this game sends.
- **Transport** — a direct message, or a channel named **Games** (case-insensitive). Channel invites carry
  the target node id, so only that node accepts. Channel commands are visible to every channel member;
  the board stays on the two players' devices. The legacy protocol is direct-message only.

The board supports legal-move validation, castling, en passant, promotion (queen by default), draw offers,
threefold/fifty-move claims, resignation and a five-minute per-turn clock. Chat is the durable log, so a
restart replays the game from the conversation.

### Mines duel

Open **Play mines** from a direct message's actions sheet. Same protocol and transport choices as chess:
`Jentastic (JMINES/1)` or legacy `MINES/1`, over a direct message or the **Games** channel. The host holds
the secret 6×6 board (8 mines) and sends only revealed values; the guest asks for reveals. Safe cells score,
mines cost one of three lives; highest score wins when a player runs out of lives or all 28 safe cells are
revealed. A `sync` command recovers a guest that missed messages, and the session is persisted so a restart
keeps the board.

### Battleship

Open **Play battleship** from a direct message's actions sheet. Choose `Jentastic (JFLEET/1)` or
legacy `FLEET/1`, over a direct message or the **Games** channel. Standard 10×10 fleets (5, 4, 3, 3, 2);
each turn reports the previous shot (`none`/`miss`/`hit`/`sunk<len>`/`win`) and fires the next cell.
30-second shot cooldown and a reaction bar. Boards are seeded per game and rebuilt from DataStore.

## Node list

- Shows **relay Name 0xAB**, **RSSI/SNR** for relayed nodes, and **FE/CR for direct nodes only** (those values
  are properties of a direct reception).
- Hops are rendered as `used/start` when the start limit is known.
- OK-to-MQTT is shown with the same ✅/🚫 marker.
- The infrastructure filter is **“Only infrastructure”** (replacing upstream's “Exclude infrastructure”).
- Unknown nodes use `No NodeInfo XXXX` names.
- Recent Wi-Fi/network devices now keep **8** entries instead of 3.
- Filters include **Only JenCore nodes** and a per-role filter (uncheck a role to hide it).
- Each node keeps a lifetime **packet count** and a **today** count (resets at UTC midnight), shown in the
  node row and available as **Total packets** / **Packets today** sort orders.
- **Settings → Node list → Reset packet counters** zeroes those counts for every node (the JenCore flag is kept).
- **Traffic** (chart button in the Nodes app bar) has three tabs with pie charts. **Channels** names decrypted
  channel 0–7 from the radio's channel set (e.g. `Madrid (Channel 1)`) and hashes encrypted slots 0–255; **Ports**
  groups decrypted packets by port number; **Nodes** ranks nodes by lifetime packet count. Rows are ordered by
  percentage and expand to each node's share and count.
- Node rows and node details show a **`2.8+` / `2.7` firmware badge** beside the `!nodeid` when the node has
  reported its firmware version.
- Node detail shows total/today packets plus **pie charts** for per-port and per-channel counts, and position
  history labels the source as manual, internal GPS or external GPS.

## Map

- **JenCore nodes** draw with a green halo on both map engines so they stand apart from Meshtastic nodes.
- The map filter sheet's node section has **All nodes / Meshtastic / JenCore** chips; choosing one hides the other
  mesh from the map (and the camera mesh view).

## JenCore

- **JenCore tab** in the bottom navigation opens a local command console (runs on the radio via
  `/nexus-local JC ...`): Status, Identity, Stats, Discover, Neighbors and Contacts.
- **Trace / Ping** lets you choose a 1-, 2- or 4-byte trace, type a hex hash/path, or pick a known JenCore
  node's public-key prefix from the contact list. Replies arrive in the Nexus channel conversation.
- **Packets** merges converted-to-Meshtastic JenCore packets with the firmware's raw `JRAW` tunnel frames
  (enable with `/nexus FEATURES RAW_TUNNEL ON` on the radio). Raw MeshCore and RNode/Reticulum frames show their
  route, payload type, path, sender/destination hashes, RF diagnostics and copyable raw hex.
- **Contacts** lists MeshCore ADVERT contacts with name, node type, public key, last heard, path and signal.
- **Files** lists the radio's file manifest, downloads files over XModem, and uploads a phone file to a remote path.
  The **Vault** card downloads or opens `/nexus.bin` and shows the decoded Nexus vault: version, CRC, feature and
  filter masks, rate limits, aliases, macros, split/multi-SF, RNode/JenCore settings, regions and flood limits.
- JenCore metadata parsing accepts the firmware's current **24-byte** `jc_path` tail; an oversized tail is
  ignored without discarding the packet's flags, relay or RF diagnostics.

## Traceroutes

- **Zero-hop broadcast traceroute** button in the Nodes app bar. It sends `hop_start = hop_limit = 0`,
  `want_ack = false` to the broadcast address, sharing the existing 30-second traceroute cooldown. Direct
  neighbours answer individually; the firmware ignores multi-hop broadcast traceroutes.
- The button opens a **grouped zero-hop results screen**: one card per broadcast with every direct neighbour
  that answered, its round-trip time, and the reception's RSSI/SNR/Δf/CR. Replies are matched by the echoed
  request id (or, on firmware that sends `0`, by the broadcast's time window) and no longer appear as
  “Observed” entries in each responder's own traceroute history.
- Traceroute cards and the detail popup show **RSSI, SNR, Δf and CR** for the response packet, alongside the
  existing per-hop SNR, hops and round-trip duration.
- RSSI/SNR/FE/CR are persisted on the trace log itself, so they survive even if the original protobuf blob is
  unavailable.

## Nexus commands

Node detail has a **Nexus commands** overflow menu with:

| Label | Wire token |
| :--- | :--- |
| RSSI | `rssi` |
| TELEMETRY | `telemetry` |
| RT | `rt` |
| INFO | `info` |
| SETTINGS | `settings` |
| STATS | `stats` |

The app sends `/nexus-device !<8-hex-node-id> <token>` as a **broadcast text message** on the first configured
channel named **Jenny**, falling back to the first named **Nexus** (case-insensitive, trimmed). If neither
channel exists it shows a snackbar and sends nothing. The targeted command runs only on the node whose ID is in
the payload; the firmware's own security/authorisation rules still apply.

## Building

### Nix devshell (recommended)

```shell
nix develop
./gradlew :androidApp:assembleFdroidDebug
```

The flake provides JDK 25, JetBrains Runtime 25, Android SDK 37.2, build-tools 36.0.0 and 37.0.0,
platform-tools, the NixOS `aapt2` override, and the GL/X11 libraries Compose UI tests need. See
[docs/en/developer/nix-devshell.md](docs/en/developer/nix-devshell.md) for details and troubleshooting.

### Standard Gradle

```shell
./gradlew :androidApp:assembleFdroidDebug
./gradlew :androidApp:assembleFdroidRelease
```

Verification gates used for this fork:

```shell
./gradlew spotlessCheck detekt detektTypeResolved
./gradlew :feature:messaging:jvmTest :feature:node:jvmTest :core:data:jvmTest           :core:database:jvmTest :core:model:jvmTest :core:ui:jvmTest
```

Release builds use a fork-local keystore configured through the git-ignored `keystore.properties`; the key is
not committed. Debug builds continue to use the upstream tracked debug keystore.

### Desktop app (Linux)

`:desktopApp` is the Compose Desktop host. It runs the same `core:*` and `feature:*` modules as the
Android app (messaging, nodes, channels, map, traceroute, firmware, settings, Nexus diagnostics), with
TCP, serial/USB and BLE transports, a StatusNotifierItem tray and native notifications. On Linux the
tray tooltip and menu mirror the radio (connection, node, battery, online/total nodes, unread); left
click reveals and focuses the window (dropping behind other windows included) and the menu can copy
the node ID.

```shell
./scripts/desktop-dev-run.sh        # starts xwayland-satellite if needed, then :desktopApp:run
```

See [Desktop on NixOS](docs/en/developer/desktop-nixos.md) for the full runbook: XWayland,
libnotify, the status bridge/bar integration and the packaging limits.

Compose Desktop/Skiko is X11-only. On a Wayland session (niri here) run an XWayland server first;
the script does that automatically and sets `DISPLAY=:0`. The Nix devshell also provides `libnotify`
for notifications.

**Status bridge for bars.** While the app runs it writes a JSON snapshot to
`$XDG_RUNTIME_DIR/jentastic/status.json` (falling back to `~/.meshtastic/run/status.json`) every five
seconds: connection state, node id/name, battery/voltage when reported, online/total node count,
unread messages, and the latest text message plus unread count for up to five channels. `jentastic-ctl` (in `desktopApp/packaging/linux/`) reads it and adds freshness:

```shell
jentastic-ctl status          # human summary
jentastic-ctl status --json   # snapshot + running/stale/ageSeconds
jentastic-ctl waybar          # Waybar custom-module JSON
jentastic-ctl open            # raise the running window (via its tray item) or start the app
```

- Noctalia v5 widget + status panel: vendored in the dotfiles repo at
  `noctalia/.config/noctalia/plugins-src/mesh/`; install with `./link.sh` then
  `./noctalia/install-plugins.sh` there. Clicking the bar widget opens the panel with
  node/battery/nodes/unread and Open/Copy actions.
- Waybar module: `desktopApp/packaging/waybar/`.

**Packaging state.** `:desktopApp:createDistributable` produces a jpackage app-image that runs on
NixOS with an `LD_LIBRARY_PATH` for `libGL`/X11, but there is no Nix package or AppImage wrapper in
this tree yet, and the app has no single-instance lock (use `jentastic-ctl open`). The update check is
disabled by default (`JENTASTIC_UPDATE_CHECK=1` opts in once it points at a Jentastic release feed).

## Versioning

Fork versions append two digits to the upstream line: `2.8.4` → `2.8.400`, `2.8.401`, and so on. The current
build is **2.8.410**. `versionCode` remains the upstream git-commit-count + offset scheme.

## Database

Room schema is now **v71**. The fork adds:

- `nodes.relay_node`, `nodes.hop_start`, `nodes.frequency_error`, `nodes.coding_rate`, `nodes.ok_to_mqtt`
- `log.frequency_error`, `log.coding_rate`, `log.rssi`, `log.snr`

All are covered by automatic migrations from the upstream v65 schema used when this fork was created.

## Upstream relationship

This repository keeps GitHub as `upstream` and the Forgejo mirror as `origin`:

```shell
git remote -v
# origin   ssh://git@marshtomp.../jenny/jentastic-android.git
# upstream https://github.com/meshtastic/Meshtastic-Android.git
```

Fork-specific files are intentionally additive and live mostly in `flake.nix`, this README section,
`docs/en/developer/nix-devshell.md`, resources/theme files and the `core`/`feature` modules listed above.
Rebase on upstream carefully and re-run the verification gates plus documentation checks.

## Known limitations

- Nexus FE/CR only appear when the connected firmware actually sends tags 63/64. Stock Meshtastic firmware does
  not.
- ACK relay entries describe the return path; the wire format has no full forward relay list.
- `relay_node` is one byte, so node-name resolution can be ambiguous; the UI always keeps the hex value visible.
- Zero-hop broadcast replies depend on peer firmware; only direct neighbours answer. Replies that do not
  echo the request id are grouped with the most recent broadcast received in the previous 60 seconds.
- Screenshot reference images may lag behind UI changes; regenerate them on the CI/Ubuntu rendering environment.
- Fork commits created outside an unlocked GPG session may be unsigned.

---

## Upstream Meshtastic-Android README

The remainder of this file is the upstream Meshtastic-Android README, kept for reference.

---

<p align="center">
  <img src=".github/meshtastic_logo.png" alt="Meshtastic Logo" width="200"/>
</p>
<h1 align="center">Meshtastic-Android</h1>

![GitHub all releases](https://img.shields.io/github/downloads/meshtastic/meshtastic-android/total)
[![Android CI](https://github.com/meshtastic/Meshtastic-Android/actions/workflows/pull-request.yml/badge.svg?branch=main)](https://github.com/meshtastic/Meshtastic-Android/actions/workflows/pull-request.yml)
[![codecov](https://codecov.io/gh/meshtastic/Meshtastic-Android/graph/badge.svg)](https://codecov.io/gh/meshtastic/Meshtastic-Android)
[![Crowdin](https://badges.crowdin.net/e/f440f1a5e094a5858dd86deb1adfe83d/localized.svg)](https://crowdin.meshtastic.org/android)
[![CLA assistant](https://cla-assistant.io/readme/badge/meshtastic/Meshtastic-Android)](https://cla-assistant.io/meshtastic/Meshtastic-Android)
[![Fiscal Contributors](https://opencollective.com/meshtastic/tiers/badge.svg?label=Fiscal%20Contributors&color=deeppink)](https://opencollective.com/meshtastic/)
[![Vercel](https://img.shields.io/static/v1?label=Powered%20by&message=Vercel&style=flat&logo=vercel&color=000000)](https://vercel.com?utm_source=meshtastic&utm_campaign=oss)
[![Revved up by Develocity](https://img.shields.io/badge/Revved%20up%20by-Develocity-06A0CE?logo=Gradle&labelColor=02303A)](https://community.develocity.cloud/scans?search.rootProjectNames=MeshtasticAndroid)

The Meshtastic client for Android and Compose Desktop — an app for communicating over open-source mesh radios. For more information see our webpage: [meshtastic.org](https://www.meshtastic.org). The device-side code lives in the [firmware repository](https://github.com/meshtastic/firmware).

If you have questions or feedback please [Join our discussion forum](https://github.com/orgs/meshtastic/discussions) or the [Discord Group](https://discord.gg/meshtastic). We would love to hear from you!

## Features

Highlights of the 2.8 line:

- **Mesh network discovery** to surface nodes and channels around you, with **Mesh Beacon** invitations for joining nearby meshes.
- **Waypoint geofences** — draw zones on the map and get alerts when nodes cross them.
- **Secure key backup** — encrypted backup, restore, and delete for your device security keys.
- **NFC sharing** — write shared contacts and channels to NFC tags.
- **XEdDSA packet signing** indicators in the node and messaging UI.
- **Air-quality telemetry** — PM1.0, PM2.5, PM10, and CO₂ readings from supported sensors.
- **App Functions / system-AI integration** so on-device assistants can trigger common workflows.

## Get Meshtastic

The fastest way to get releases is [GitHub releases](https://github.com/meshtastic/Meshtastic-Android/releases); pair them with [Obtainium](https://github.com/ImranR98/Obtainium) for automatic updates.

With Obtainium installed, tap a link below on your phone to set it up with everything pre-configured. The `google` flavor adds Google Maps, Firebase Crashlytics, Datadog and the Google AI features; `fdroid` has none of them.

<!-- BEGIN GENERATED LINKS: obtainium/generate-links.py -->

| Channel | `google` flavor | `fdroid` flavor |
|---|---|---|
| **Latest release** | [Add](https://apps.obtainium.imranr.dev/redirect.html?r=obtainium://app/%7B%22id%22%3A%22com.geeksville.mesh%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fmeshtastic%2FMeshtastic-Android%22%2C%22author%22%3A%22meshtastic%22%2C%22name%22%3A%22Meshtastic%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22google-release%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22appName%5C%22%3A%5C%22Meshtastic%5C%22%7D%22%7D) | [Add](https://apps.obtainium.imranr.dev/redirect.html?r=obtainium://app/%7B%22id%22%3A%22com.geeksville.mesh%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fmeshtastic%2FMeshtastic-Android%22%2C%22author%22%3A%22meshtastic%22%2C%22name%22%3A%22Meshtastic%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22fdroid-.%2A-release%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22autoApkFilterByArch%5C%22%3Atrue%2C%5C%22appName%5C%22%3A%5C%22Meshtastic%5C%22%7D%22%7D) |
| **Open beta** | [Add](https://apps.obtainium.imranr.dev/redirect.html?r=obtainium://app/%7B%22id%22%3A%22com.geeksville.mesh%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fmeshtastic%2FMeshtastic-Android%22%2C%22author%22%3A%22meshtastic%22%2C%22name%22%3A%22Meshtastic%20Beta%22%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3Atrue%2C%5C%22filterReleaseTitlesByRegEx%5C%22%3A%5C%22-open%5C%22%2C%5C%22apkFilterRegEx%5C%22%3A%5C%22google-release%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22appName%5C%22%3A%5C%22Meshtastic%20Beta%5C%22%7D%22%7D) | [Add](https://apps.obtainium.imranr.dev/redirect.html?r=obtainium://app/%7B%22id%22%3A%22com.geeksville.mesh%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fmeshtastic%2FMeshtastic-Android%22%2C%22author%22%3A%22meshtastic%22%2C%22name%22%3A%22Meshtastic%20Beta%22%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3Atrue%2C%5C%22filterReleaseTitlesByRegEx%5C%22%3A%5C%22-open%5C%22%2C%5C%22apkFilterRegEx%5C%22%3A%5C%22fdroid-.%2A-release%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22autoApkFilterByArch%5C%22%3Atrue%2C%5C%22appName%5C%22%3A%5C%22Meshtastic%20Beta%5C%22%7D%22%7D) |

<!-- END GENERATED LINKS -->

What those two channels point at right now:

<!-- BEGIN GENERATED STATUS: obtainium/generate-links.py --refresh -->

| Channel | Currently | Released |
|---|---|---|
| **Latest release** | `v2.8.3` | 2026-10-19 |
| **Open beta** | *none published right now* | — |

<!-- END GENERATED STATUS -->

Closed-beta and per-commit snapshot channels, importable config files, and the setup details are in [Test Builds & Obtainium](docs/en/developer/test-builds.md). These links, files and the table above are generated — see [`obtainium/`](obtainium/).

These providers are also available but may update more slowly.

[<img src="https://fdroid.gitlab.io/artwork/badge/get-it-on.png"
alt="Get it on F-Droid"
width="24%">](https://f-droid.org/packages/com.geeksville.mesh/)
[<img src="https://gitlab.com/IzzyOnDroid/repo/-/raw/master/assets/IzzyOnDroid.png"
alt="Get it on IzzyOnDroid"
width="24%">](https://apt.izzysoft.de/fdroid/index/apk/com.geeksville.mesh)
[<img src="https://github.com/machiav3lli/oandbackupx/blob/034b226cea5c1b30eb4f6a6f313e4dadcbb0ece4/badge_github.png"
alt="Get it on GitHub"
width="24%">](https://github.com/meshtastic/Meshtastic-Android/releases)
[<img src="https://play.google.com/intl/en_us/badges/static/images/badges/en_badge_web_generic.png"
alt="Get it on Google Play"
width="24%">](https://play.google.com/store/apps/details?id=com.geeksville.mesh&referrer=utm_source%3Dgithub-android-readme)

Google Play is the last of these to update. To [join the Play Store testing program](https://play.google.com/apps/testing/com.geeksville.mesh), opt in to become a tester.
If you encounter any problems or have questions, [ask us on the discord](https://discord.gg/meshtastic), [create an issue](https://github.com/meshtastic/Meshtastic-Android/issues), or [post in the forum](https://github.com/orgs/meshtastic/discussions) and we'll help as we can.

### Desktop

**Meshtastic Desktop** installers (macOS DMG, Windows MSI/EXE, Linux DEB/RPM/AppImage) are available from [GitHub Releases](https://github.com/meshtastic/Meshtastic-Android/releases). A Flatpak is available on [Flathub](https://flathub.org/apps/org.meshtastic.MeshtasticDesktop) (packaging repo: [flathub/org.meshtastic.MeshtasticDesktop](https://github.com/flathub/org.meshtastic.MeshtasticDesktop)).

## Documentation

Both sites are published to GitHub Pages. The site root carries the docs of the latest production release, `/main/` is rebuilt from `main` whenever a push changes the docs, and `/api/` is rebuilt from `main` daily and on each production release.

| Site | URL | Contents |
|---|---|---|
| **User & Developer Docs** | [meshtastic.github.io/Meshtastic-Android](https://meshtastic.github.io/Meshtastic-Android/) | Jekyll site with the user and developer guides |
| **API Reference** | [meshtastic.github.io/Meshtastic-Android/api](https://meshtastic.github.io/Meshtastic-Android/api/) | Dokka-generated KDoc for all public APIs |

### Generating Locally

**User & Developer Docs (Jekyll):**
```shell
./gradlew publishDocsSite -Pdocs.channel=root
BUNDLE_GEMFILE=docs/Gemfile bundle exec jekyll serve \
  --source build/_site --baseurl ""
```

**API Reference (Dokka):**
```shell
./gradlew :dokkaGeneratePublicationHtml
# Output: build/dokka/html/index.html
```

## Architecture

### Modern Android Development (MAD)
The app follows modern Android development practices, built on top of a shared Kotlin Multiplatform (KMP) Core:
- **KMP Modules:** Business logic (`core:domain`), data sources (`core:data`, `core:database`, `core:datastore`), and communications (`core:network`, `core:ble`) are entirely platform-agnostic, targeting Android and Compose Desktop.
- **UI:** JetBrains Compose Multiplatform (Material 3) using Compose Multiplatform resources.
- **State Management:** Unidirectional Data Flow (UDF) with ViewModels, Coroutines, and Flow.
- **Dependency Injection:** Koin with Koin Annotations (K2 Compiler Plugin).
- **Navigation:** JetBrains Navigation 3 (Multiplatform routing with RESTful deep linking).
- **Data Layer:** Repository pattern with Room KMP (local DB), DataStore (prefs), and Protobuf (device comms). Protobuf models are consumed from the upstream `org.meshtastic:protobufs` Maven artifact, pinned in `gradle/libs.versions.toml`.

### Bluetooth Low Energy (BLE)
The BLE stack uses a multiplatform interface-driven architecture. Platform-agnostic interfaces live in `commonMain`, utilizing the **Kable** multiplatform BLE library to handle device communication across all supported targets (Android, Desktop). This provides a robust, Coroutine-based architecture for reliable device communication while remaining fully KMP compatible. See [core/ble/README.md](core/ble/README.md) for details.

### Module Documentation

Most modules have their own README with details on their responsibilities, API surface, and internal design.

| Module | Description |
|---|---|
| [androidApp](androidApp/README.md) | Android application host — activity, manifest, flavors, root Koin graph |
| [desktopApp](desktopApp/README.md) | Compose Desktop host — window, transports, packaging |
| [core/domain](core/domain/README.md) | Business-logic use cases (radio config, sessions, exports) |
| [core/repository](core/repository/README.md) | Data & infrastructure contracts (RadioTransport, NodeRepository, ServiceRepository) |
| [core/takserver](core/takserver/README.md) | Meshtastic ↔ TAK (ATAK/iTAK) bridge — CoT server & conversion |
| [core/ble](core/ble/README.md) | Multiplatform BLE transport (Kable) |
| [core/network](core/network/README.md) | Internet comms: firmware metadata, map tiles, radio transports |
| [core/data](core/data/README.md) | Repository layer — orchestrates DB, network, and service data |
| [core/database](core/database/README.md) | Room KMP local persistence |
| [core/datastore](core/datastore/README.md) | DataStore preferences |
| [core/service](core/service/README.md) | Meshtastic Android service abstractions |
| [core/navigation](core/navigation/README.md) | Type-safe Navigation 3 route model |
| [core/resources](core/resources/README.md) | Centralized CMP string & drawable resources |
| [core/model](core/model/README.md) | Shared domain models |
| [core/ui](core/ui/README.md) | Shared UI components |
| [core/common](core/common/README.md) | Common utilities |
| [core/di](core/di/README.md) | Koin DI modules |
| [core/testing](core/testing/README.md) | Shared test fakes & utilities |
| [core/konsist](core/konsist/README.md) | Konsist architecture-rule tests (KMP boundary guards) |
| [core/nfc](core/nfc/README.md) | NFC support |
| [core/prefs](core/prefs/README.md) | Type-safe preferences over multiplatform DataStore |
| [core/barcode](core/barcode/README.md) | Barcode / QR scanning |
| [feature/messaging](feature/messaging/README.md) | Messaging UI feature |
| [feature/map](feature/map/README.md) | Map UI feature — shared state, policy, tile sources and the waypoint editor |
| [feature/map-maplibre](feature/map-maplibre/README.md) | MapLibre map surfaces shared by the `fdroid` flavor and Desktop |
| [feature/map-terrain](feature/map-terrain/README.md) | Offline terrain math (Terrarium decode, hillshade, contours) shared by both map stacks |
| [feature/coverage](feature/coverage/README.md) | Site Planner coverage computed in-process with ITU-R P.1812 (`kp1812`) |
| [feature/node](feature/node/README.md) | Node detail UI feature |
| [feature/settings](feature/settings/README.md) | Settings UI feature |
| [feature/firmware](feature/firmware/README.md) | Firmware update UI feature |
| [feature/intro](feature/intro/README.md) | Onboarding / intro UI feature |
| [feature/wifi-provision](feature/wifi-provision/README.md) | Wi-Fi provisioning UI feature |
| [feature/connections](feature/connections/README.md) | Device discovery & connection management (BLE / USB / TCP) |
| [feature/discovery](feature/discovery/README.md) | Mesh network discovery (scanner, AI summaries, Mesh Beacon) |
| [feature/docs](feature/docs/README.md) | In-app documentation browser with Chirpy AI assistant |
| [feature/widget](feature/widget/README.md) | Android home-screen Glance widget (live mesh stats) |
| [baselineprofile](baselineprofile/README.md) | Macrobenchmark Baseline Profile generation for `:androidApp` |

## Translations

You can help translate the app into your native language using [Crowdin](https://crowdin.meshtastic.org/android).

## Integration

The app includes a built-in local TAK server, turned on with **Enable Local TAK Server** under **Settings → Advanced → TAK Server**. It runs a loopback-only TLS (mTLS) server on port 8089 so ATAK on the same device can connect directly and route its traffic over the mesh. See [TAK Integration](docs/en/user/tak.md).

## Building the Android App
> [!WARNING]
> Debug and release builds install side by side to ease development, but don't run both at once — force-quit the one you are not using.

Follow the [Android development guide](https://meshtastic.org/docs/development/android/) to set up your environment.

On NixOS (or any machine with flakes), this fork also ships a reproducible toolchain: run `nix develop` from the repository root to get JDK 25, JetBrains Runtime 25, and Android SDK 37.2. See [Nix Devshell](docs/en/developer/nix-devshell.md).

Note: when building the `google` flavor locally you will need a [Google Maps Android SDK API key](https://developers.google.com/maps/documentation/android-sdk/get-api-key) to use Google Maps. Create `secrets.properties` at the repo root and set `MAPS_API_KEY=…`. Without it the build still succeeds with the placeholder key from `secrets.defaults.properties`, but map tiles will not load. For example:
```properties
# secrets.properties
MAPS_API_KEY=your_google_maps_api_key_here
```

## Contributing guidelines

For detailed instructions on how to contribute, please see our [CONTRIBUTING.md](CONTRIBUTING.md) file.
For details on our release process, see the [RELEASE_PROCESS.md](RELEASE_PROCESS.md) file.
Forking or rebranding the app? Read [Forks and rebrands](CONTRIBUTING.md#forks-and-rebrands) first.

## Repository Statistics

![Alt](https://repobeats.axiom.co/api/embed/1d75239069a6d671fe0b8f80b2e1bf590a98f0eb.svg "Repobeats analytics image")

Copyright 2025-2026, Meshtastic LLC. GPL-3.0 license
