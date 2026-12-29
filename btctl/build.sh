#!/bin/bash
# Builds btctl.dex (see src/BtCtl.java) and, with --push HOST:PORT, copies it to the TV's /data/local/tmp.
set -euo pipefail
cd "$(dirname "$0")"
SDK=${ANDROID_SDK:-$HOME/Android/Sdk}
JAR=$SDK/platforms/android-34/android.jar
D8=$SDK/build-tools/34.0.0/d8
OUT=$(mktemp -d)
javac -source 11 -target 11 -cp "$JAR" -d "$OUT" src/BtCtl.java 2>&1 | grep -v 'warning: \[options\]' || true
"$D8" --min-api 31 --lib "$JAR" --output "$OUT" "$OUT"/BtCtl.class
command cp -f "$OUT/classes.dex" btctl.dex </dev/null
echo "built $(pwd)/btctl.dex"
if [ "${1:-}" = --push ]; then
    "${ADB:-$HOME/.local/bin/adb}" -s "$2" push btctl.dex /data/local/tmp/btctl.dex
fi
