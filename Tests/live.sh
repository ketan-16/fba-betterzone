#!/bin/bash
# Checks in the iPhone Simulator that the heart rate really appears in the Dynamic Island and on the Lock Screen.
set -euo pipefail
cd "$(dirname "$0")/.."
. Scripts/simulator-tools.sh
out=results; mkdir -p $out
build_app
fresh_phone

failed=0
leave_app() { xcrun simctl launch "$device" com.apple.Preferences > /dev/null; }
round() { # name, launch arguments
  name=$1; shift
  start_app "$name" "$@"; wait_for "LIVE started"; leave_app
  wait_for_live island "$name-island" 90 || failed=1
  press '"l" using command down'
  wait_for_live card "$name-lock" 30 || failed=1
  press '"h" using {command down, shift down}'; sleep 1; press '"h" using {command down, shift down}'; sleep 2   # unlock
}
round 1-first-use     -demoBPM 148 -demoDelay 12   # leaves before the first reading
round 2-again         -demoBPM 148 -demoDelay 12
round 3-after-reading -demoBPM 148
xcrun simctl terminate "$device" $app || true
for f in $out/*.log; do case $f in *system.log) ;; *) echo "--- $f"; tr -d '\r' < "$f" | grep '^LIVE' | head -4;; esac; done
[ $failed = 0 ] && echo "The Lock Screen display works"
exit $failed
