#!/usr/bin/env bash
# Run Jentastic Desktop from a source checkout on a Wayland session.
#
# Compose Desktop is X11-only, so start xwayland-satellite when no X display is
# present. Everything else (JDK 25, mapped Skiko libs, libnotify) comes from the
# repository's Nix devshell, which is also where xwayland-satellite comes from.
set -euo pipefail

cd "$(dirname "$0")/.."

exec nix develop --command bash -c '
set -euo pipefail

if [ -z "${DISPLAY:-}" ] && [ -n "${WAYLAND_DISPLAY:-}" ]; then
  if [ ! -S /tmp/.X11-unix/X0 ]; then
    echo "Starting xwayland-satellite on :0" >&2
    xwayland-satellite :0 &
    for _ in $(seq 1 50); do
      [ -S /tmp/.X11-unix/X0 ] && break
      sleep 0.1
    done
    if [ ! -S /tmp/.X11-unix/X0 ]; then
      echo "error: xwayland-satellite did not create display :0" >&2
      exit 1
    fi
  fi
  export DISPLAY=:0
fi

exec ./gradlew :desktopApp:run --no-daemon --console=plain "$@"
' -- "$@"
