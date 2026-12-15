#!/bin/sh
set -eu
: "${PICO_HOME:=$HOME/Library/PICO/sdk}"
export ANDROID_AVD_HOME="$HOME/.pico/avd"
export ANDROID_SDK_ROOT="$PICO_HOME"
exec "$PICO_HOME/6.3/emulator/emulator" -avd "${PICO_AVD:-$(basename "$(find "$ANDROID_AVD_HOME" -maxdepth 1 -name "*.ini" | head -n 1)" .ini)}" -sysdir "$PICO_HOME/6.3/emulator/system-images/system-images" -no-snapshot
