# Jentastic desktop app (Linux)

[← Back to the README](../README.md)

`:desktopApp` is the Compose Desktop host. It runs the same `core:*` and `feature:*` modules as the
Android app (messaging, nodes, channels, map, traceroute, firmware, settings, Nexus diagnostics), with
TCP, serial/USB and BLE transports, a StatusNotifierItem tray and native notifications. On Linux the
tray tooltip and menu mirror the radio (connection, node, battery, online/total nodes, unread); left
click reveals and focuses the window (dropping behind other windows included) and the menu can copy
the node ID.

```shell
./scripts/desktop-dev-run.sh        # starts xwayland-satellite if needed, then :desktopApp:run
```

See [Desktop on NixOS](../docs/en/developer/desktop-nixos.md) for the full runbook: XWayland,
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
- Waybar module: [`desktopApp/packaging/waybar/`](../desktopApp/packaging/waybar/).

**Packaging state.** `:desktopApp:createDistributable` produces a jpackage app-image that runs on
NixOS with an `LD_LIBRARY_PATH` for `libGL`/X11, but there is no Nix package or AppImage wrapper in
this tree yet, and the app has no single-instance lock (use `jentastic-ctl open`). The update check is
disabled by default (`JENTASTIC_UPDATE_CHECK=1` opts in once it points at a Jentastic release feed).
