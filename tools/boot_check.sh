#!/usr/bin/env bash
# Boots the dev server without a game client, with the test pack loaded, and says whether HelixCore came up.
# Unit tests do not run Main.setup; this does. Usage: bash tools/boot_check.sh [seconds, default 90]
set -u
cd "$(dirname "$0")/.."
seconds="${1:-90}"
log="build/boot-check.log"
packs="src/main/resources/packs"   # the dev server's data folder is src/main/resources

mkdir -p build "$packs"
cp packs/helix-test.json "$packs/helix-test.json"
timeout "$seconds" ./gradlew runServer > "$log" 2>&1
rm -f "$packs/helix-test.json"
rmdir "$packs" 2>/dev/null

fail=0
check() { # check <what> <pattern>
  if grep -q "$2" "$log"; then echo "ok    $1"; else echo "FAIL  $1"; fail=1; fi
}
check "the server booted" "Hytale Server Booted"
check "HelixCore is enabled" "Enabled plugin OFATech:HelixCore"
check "the test pack loaded clean" "Loaded data pack helix-test.json with 0 problem"
if grep -q "Failed to setup plugin\|HelixCore is off" "$log"; then
  echo "FAIL  a plugin failed to set up:"; grep -n -A6 "Failed to setup plugin\|HelixCore is off" "$log" | cut -c1-200 | head -20; fail=1
fi
# Errors of our own; the server's "[SERR] Reallocate" lines are its usual noise.
if grep "SEVERE" "$log" | grep -v "SERR" | grep -qi "helixcore\|controlcore"; then
  echo "FAIL  errors from the mods:"; grep "SEVERE" "$log" | grep -v "SERR" | grep -i "helixcore\|controlcore" | cut -c1-200 | head -10; fail=1
fi
echo "log: $log"
exit $fail
