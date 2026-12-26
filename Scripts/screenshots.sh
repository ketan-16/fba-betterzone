#!/bin/bash
# Takes the README screenshots in the iPhone Simulator, in dark and light mode, using the debug-only demo mode.
set -euo pipefail
cd "$(dirname "$0")/.."
app=com.fba.betterzone

device=$(xcrun simctl list devices available -j | python3 -c '
import json, sys
found = [d for r, ds in json.load(sys.stdin)["devices"].items() if "iOS" in r for d in ds if d["name"].startswith("iPhone")]
pro = [d for d in found if d["name"].endswith("Pro")] or found
print(pro[-1]["udid"])')
xcodebuild -project BetterZone.xcodeproj -scheme BetterZone -configuration Debug \
  -destination "id=$device" -derivedDataPath build CODE_SIGNING_ALLOWED=NO build | grep -E 'error:|BUILD'

start_app() { # log name, launch arguments
  log=$out/$1.log; shift
  xcrun simctl terminate "$device" $app 2> /dev/null || true
  xcrun simctl launch --console-pty "$device" $app "$@" > "$log" 2>&1 &
}
wait_for() { # text the app prints when it is ready
  for _ in $(seq 90); do grep -q "$1" "$log" && return; sleep 1; done
  echo "Timed out waiting for '$1'"; cat "$log"; exit 1
}
snap() { sleep 2; xcrun simctl io "$device" screenshot "$out/$1.png" 2> /dev/null; }
press() { osascript -e 'tell application "Simulator" to activate' -e 'delay 1' -e "tell application \"System Events\" to keystroke $1"; }

for look in dark light; do
  out=shots/$look; mkdir -p "$out"
  xcrun simctl shutdown "$device" 2> /dev/null || true     # a fresh, unlocked phone each time
  xcrun simctl bootstatus "$device" -b > /dev/null
  open -a Simulator --args -CurrentDeviceUDID "$device"
  xcrun simctl install "$device" build/Build/Products/Debug-iphonesimulator/BetterZone.app
  xcrun simctl spawn "$device" defaults write $app zoneLimits -string "114,135,160"
  xcrun simctl ui "$device" appearance $look
  xcrun simctl status_bar "$device" override --time 9:41 --batteryState charged --batteryLevel 100 \
    --cellularMode active --cellularBars 4 --wifiBars 3

  start_app off;                                       wait_for "SCREEN READY"; snap off
  start_app connect -demoIdle YES;                     wait_for "DEMO READY"; snap connect
  start_app zone2 -demoBPM 126;                        wait_for "DEMO READY"; snap zone2
  start_app zone3 -demoBPM 148;                        wait_for "DEMO READY"; snap zone3
  start_app zone4 -demoBPM 168;                        wait_for "DEMO READY"; snap zone4
  start_app settings -demoBPM 126 -demoSettings YES;   wait_for "DEMO READY"; snap settings
  start_app live -demoBPM 148;                         wait_for "LIVE shows"
  press '"h" using {command down, shift down}'; snap home
  press '"l" using command down'; snap lock
done
xcrun simctl terminate "$device" $app 2> /dev/null || true
find shots -name '*.png' | sort
