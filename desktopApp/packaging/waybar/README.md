# Waybar module

Waybar is not the active bar on dash (Noctalia v5 is), but the status bridge
serves both. `jentastic-ctl waybar` prints a JSON object with a `text`,
`tooltip` and `class`, so the module is a plain custom module.

## Install

1. Make sure `jentastic-ctl` is on `PATH` (it ships with the desktop packaging;
   in a dev tree it lives at `desktopApp/packaging/linux/jentastic-ctl`).
2. Merge `jentastic-mesh.jsonc` into your Waybar config and add
   `"custom/jentastic"` to a `modules-left`/`modules-center`/`modules-right`
   array.
3. Include `jentastic-mesh.css` from your Waybar stylesheet.

On niri, Waybar needs a full restart after adding a module (`SIGUSR2` does not
re-register module IPC listeners reliably).

## Notes

- Data exists only while Jentastic Desktop runs. With the window closed to the
  tray the app keeps the radio connection and keeps publishing.
- The tooltip reports the connection state, node id, battery, online/total node
  count, unread messages, version, and the age of the last heartbeat.
- Left click runs `jentastic-ctl open`: it raises the running app through its
  StatusNotifierItem (works while the window is hidden to the tray) and only
  launches `jentastic-desktop` when no instance is running.
