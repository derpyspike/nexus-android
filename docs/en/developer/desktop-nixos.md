---
title: Desktop on NixOS
parent: Developer Guide
nav_order: 13
last_updated: 2026-10-25
description: Run the Compose Desktop client on NixOS with XWayland on niri, libnotify notifications, the bar status bridge and the current packaging limits.
aliases:
  - desktop
  - linux-desktop
  - nixos
  - wayland
  - xwayland
  - noctalia
  - waybar
  - jentastic-ctl
---

# Desktop on NixOS

`:desktopApp` is the Compose Desktop host for the shared KMP modules. It builds and runs on
NixOS, but two host details differ from a conventional distribution: Compose Desktop is X11-only,
and native notifications load `libnotify` through JNA. The repository's flake provides both, and
`scripts/desktop-dev-run.sh` wires them together. The flake itself — JDK, Android SDK and Gradle
cache — is documented in [Nix Devshell](nix-devshell).

## What runs on NixOS

The desktop host uses the same `core:*` and `feature:*` modules as the Android app, so messaging,
nodes, channels, the map, traceroute, firmware and settings are shared. On the JVM it adds:

- TCP, serial/USB (`jSerialComm`) and BLE (`Kable`/`btleplug`) transports.
- A StatusNotifierItem tray with a live tooltip and menu.
- Native notifications through `libnotify`, falling back to tray balloons.
- A status bridge (`status.json`) for Noctalia and Waybar.

> ℹ️ **Note:** The desktop host has no single-instance lock. Use `jentastic-ctl open` from a bar
> or shortcut; it raises the running window through the tray item instead of starting a second
> copy.

## Prerequisites

- Nix with flakes enabled. Either set `nix.settings.experimental-features = [ "nix-command" "flakes" ];`
  or pass `--extra-experimental-features "nix-command flakes"`.
- A graphical session. X11 works directly. On Wayland, Compose Desktop needs XWayland; the
  [quick start](#quick-start) starts it on niri with `xwayland-satellite`.
- A notification daemon for native toasts. Noctalia provides one; `dunst` or `mako` work too.
- For Bluetooth, BlueZ must be running (`hardware.bluetooth.enable = true;` on NixOS) and the
  user must be allowed to use it.
- For serial, the user must be able to open `/dev/ttyACM*` and `/dev/ttyUSB*` (usually the
  `dialout` group; sign out and back in after changing it).

## Quick start

```shell
git clone <your-fork-url> jentastic-android
cd jentastic-android
./scripts/desktop-dev-run.sh
```

The script enters the Nix devshell, and on a Wayland session without `DISPLAY` it starts the
flake's `xwayland-satellite` on `:0`, waits for the socket, exports `DISPLAY=:0`, and then runs
`./gradlew :desktopApp:run --no-daemon`. Extra arguments are passed to Gradle.

The first launch opens **Connections**. Choose **Bluetooth**, **Network** (TCP) or **USB**, or
start **Demo Mode** to explore without a node.

> ⚠️ **Important:** Compose Desktop's Skiko runtime in this project is X11-only. Running with no
> `DISPLAY` fails with `java.awt.HeadlessException`, and a Wayland socket alone is not enough.

## Manual run

Inside the devshell, `xwayland-satellite` comes from the flake:

```shell
nix develop
xwayland-satellite :0 &
export DISPLAY=:0
./gradlew :desktopApp:run --no-daemon
```

If XWayland is already running — GNOME and KDE start one, and niri may already have one — skip
the satellite and export the existing display. `xwayland-satellite` only serves the session it
was started in.

> 💡 **Tip:** `--no-daemon` is deliberate. A Gradle daemon keeps the environment it was started
> with, so exporting `DISPLAY` after the daemon started does not reach the app. `./gradlew --stop`
> before the next run has the same effect.

## Why XWayland

Skiko 0.150.2 ships only `libskiko-linux-x64.so` for Linux, and that build talks X11. Compose
Desktop also drives AWT and OpenGL through the X11 toolkit, so a Wayland-only compositor such as
niri needs an XWayland server. The flake packages `xwayland-satellite` for this; the dev script
starts it before Gradle.

## Notifications

The Linux sender uses JNA to call `libnotify` directly. JNA searches `LD_LIBRARY_PATH` for
`libnotify.so`; the devshell adds `pkgs.libnotify` to that path. Without the library, the app
logs `libnotify not available` and falls back to tray notifications.

Noctalia owns `org.freedesktop.Notifications` on this setup. On another desktop, make sure exactly
one notification daemon owns that name.

## Status bridge and bars

While the app runs it writes `$XDG_RUNTIME_DIR/jentastic/status.json` (falling back to
`~/.meshtastic/run/status.json`) every five seconds. Schema 2 carries the connection state, node
name and id, battery and voltage when reported, online/total node counts, unread messages and the
latest message plus unread count for up to five channels. A clean quit deletes the file; consumers
treat a missing pid or a heartbeat older than 16 seconds as stale.

`jentastic-ctl` lives in `desktopApp/packaging/linux/` and needs `python3`; `open` also uses
`busctl`:

```shell
jentastic-ctl status          # human summary, including recent channel messages
jentastic-ctl status --json   # raw snapshot with running/stale/ageSeconds
jentastic-ctl waybar          # Waybar custom-module JSON
jentastic-ctl open            # raise the running window, or start the app
```

- **Noctalia v5:** the widget and status panel are vendored in the dotfiles repo
  (`noctalia/.config/noctalia/plugins-src/mesh`). Install them with
  `cd ~/dotfiles && ./link.sh && ./noctalia/install-plugins.sh`. The installer registers the local
  source, enables `jentastic/mesh`, and links `jentastic-ctl` from `JENTASTIC_REPO`
  (default `~/forgejo/jentastic-android`). The widget opens a panel with the node card,
  battery/nodes/unread tiles, recent messages per channel and Open/Copy actions.
- **Waybar:** `desktopApp/packaging/waybar/` contains a `custom/jentastic` module, its style file
  and a short README.

Bar data exists only while the app runs. Closing the window to the tray keeps it alive; quitting
the app removes the snapshot.

> ℹ️ **Note:** Under Noctalia 5.3.0 on niri, an inline tray click does not carry an
> `xdg-activation` token, so AWT cannot raise an already-mapped window on its own. The app
> additionally calls `niri msg action focus-window` when `NIRI_SOCKET` is set. Other compositors
> rely on the upstream fix (noctalia-dev/noctalia#4459).

## Packaging

`createDistributable` produces a jpackage app-image:

```shell
./gradlew :desktopApp:createDistributable
```

The output is `desktopApp/build/compose/binaries/main/app/Jentastic Desktop/`. The launcher is a
Nix-patched ELF (it carries a JBR and GTK rpath), but the app still needs the graphics and
notification libraries at runtime. Run it from the devshell environment, or set
`LD_LIBRARY_PATH` to the devshell's value (libglvnd, Mesa, X11, fontconfig, freetype, alsa-lib,
libnotify) before starting it. Without `libGL.so.1` the first map composition fails; without the
X11 libraries the window never opens.

> ⚠️ **Important:** There is no Nix package or AppImage wrapper in the tree yet.
> `packageDistributionForCurrentOS` builds `.deb`, `.rpm` and `.AppImage` outputs, but those need
> the same library wrapper on NixOS. Use the dev runner until that lands.

## Verification

```shell
nix develop --command ./gradlew :desktopApp:spotlessCheck :desktopApp:detekt :desktopApp:test
```

For a running instance:

```shell
jentastic-ctl status --json | jq .
niri msg windows | grep Jentastic      # niri
busctl --user list | grep StatusNotifierItem
```

## Troubleshooting

| Symptom | Cause / fix |
| :--- | :--- |
| `java.awt.HeadlessException` | No `DISPLAY`. Start `xwayland-satellite` and export `DISPLAY=:0`, or use `scripts/desktop-dev-run.sh`. |
| `libnotify.so: cannot open shared object file` | JNA cannot find the library. Run inside `nix develop` (the flake adds `pkgs.libnotify`), or add `libnotify` to `LD_LIBRARY_PATH`. |
| `libGL.so.1` / `libX11` missing | The packaged app-image is running without the Nix library path. Set `LD_LIBRARY_PATH` as described in [Packaging](#packaging), or use the dev runner. |
| `Could not own org.kde.StatusNotifierItem-<pid>-1` | Another instance or a sandbox owns the name. The app falls back to its unique bus name; the tray still works. |
| Tray icon visible but clicks do nothing on niri | Noctalia 5.3.0 does not provide an activation token for inline tray items. Update Noctalia for the upstream fix; the app's niri focus fallback handles the D-Bus call once it arrives. |
| Bluetooth scan finds nothing | BlueZ is not running or the user lacks permission. Enable `hardware.bluetooth`, restart the session, and check `bluetoothctl show`. |
| `status.json` missing or stale | The app is not running, or the heartbeat is older than 16 s. Start it with `jentastic-ctl open`; a tray-resident window keeps publishing. |
| Gradle runs with an old `DISPLAY` | A daemon from an earlier session is reused. Use `./gradlew --no-daemon` or run `./gradlew --stop` first. |

## See also

- [Nix Devshell](nix-devshell) — what the flake pins, and the Android build it also serves
- [Transport](transport) — how the TCP, serial and BLE transports are wired
- [Contributing](contributing) — verification gates and branch workflow
