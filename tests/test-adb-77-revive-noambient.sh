#!/bin/bash
# Shim test for adb-77-revive's ambient-mode guard (todo 1hbt). No real adb, curl or TV:
# fake `adb` and `curl` keep the Chromecast's screensaver_enabled in a temp file.
#   bash tests/test-adb-77-revive-noambient.sh
set -u
HERE=$(cd "$(dirname "$0")/.." && pwd)
W=$(mktemp -d)
mkdir -p "$W/bin" "$W/home/.config/tv-helper"
echo tok > "$W/home/.config/tv-helper/token"

cat > "$W/bin/adb" <<EOF
#!/bin/bash
echo "\$*" >> "$W/adb.log"
case "\$*" in
  *get-state*) echo device ;;
  *"settings get secure screensaver_enabled"*) printf '%s\r\n' "\$(cat "$W/ss")" ;;
  *"settings put secure screensaver_enabled "*) echo "\${@: -1}" > "$W/ss" ;;
esac
exit 0
EOF
cat > "$W/bin/curl" <<'EOF'
#!/bin/bash
echo '{"usage_access":true,"overlay":true}'
EOF
chmod +x "$W/bin/adb" "$W/bin/curl"

run() { env HOME="$W/home" PATH="$W/bin:$PATH" ADB="$W/bin/adb" "$@" bash "$HERE/tools/adb-77-revive" --quiet; }
fail=0
check() { if [ "$2" = "$3" ]; then echo "ok   $1"; else echo "FAIL $1: got '$2' want '$3'"; fail=1; fi; }

echo 1 > "$W/ss"; : > "$W/adb.log"
out=$(run env)
check "ambient on -> turned off" "$(cat "$W/ss")" 0
check "logs the fix even with --quiet" "$(echo "$out" | grep -c 'was 1; turned it off')" 1

: > "$W/adb.log"
out=$(run env)
check "already off -> no write" "$(grep -c 'settings put' "$W/adb.log")" 0
check "already off -> silent" "$out" ""

echo 1 > "$W/ss"
run env TV_AMBIENT_OFF=0 >/dev/null
check "TV_AMBIENT_OFF=0 leaves it alone" "$(cat "$W/ss")" 1

echo > "$W/ss"; : > "$W/adb.log"
run env >/dev/null
check "unreadable setting -> no write" "$(grep -c 'settings put' "$W/adb.log")" 0

command rm -rf "$W" </dev/null
exit $fail
