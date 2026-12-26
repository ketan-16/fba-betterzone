#!/bin/bash
# Takes the README screenshots in the iPhone Simulator, using the debug-only demo mode.
# Usage: Scripts/screenshots.sh [dark|light]
set -euo pipefail
cd "$(dirname "$0")/.."
look=${1:-dark}
out=shots; mkdir -p $out
app=com.fba.betterzone

device=$(xcrun simctl list devices available -j | python3 -c '
import json, sys
found = [d for r, ds in json.load(sys.stdin)["devices"].items() if "iOS" in r for d in ds if d["name"].startswith("iPhone")]
pro = [d for d in found if d["name"].endswith("Pro")] or found
print(pro[-1]["udid"])')
xcrun simctl boot "$device" &
xcodebuild -project BetterZone.xcodeproj -scheme BetterZone -configuration Debug \
  -destination "id=$device" -derivedDataPath build CODE_SIGNING_ALLOWED=NO build | grep -E 'error:|BUILD'
wait
xcrun simctl bootstatus "$device" -b > /dev/null
open -a Simulator --args -CurrentDeviceUDID "$device" || true
xcrun simctl install "$device" build/Build/Products/Debug-iphonesimulator/BetterZone.app
xcrun simctl ui "$device" appearance "$look"
xcrun simctl status_bar "$device" override --time 9:41 --batteryState charged --batteryLevel 100 \
  --cellularMode active --cellularBars 4 --wifiBars 3
xcrun simctl spawn "$device" defaults write $app zoneLimits -string "114,135,160"

shot() { # name, seconds to settle, launch arguments
  local name=$1 wait=$2; shift 2
  xcrun simctl launch --terminate-running-process "$device" $app "$@" > /dev/null
  sleep "$wait"
  xcrun simctl io "$device" screenshot $out/$name.png 2> /dev/null
}
xcrun simctl launch "$device" $app > /dev/null; sleep 5   # the first launch is slower
xcrun simctl io "$device" screenshot $out/start.png 2> /dev/null
shot connect 12 -demoIdle YES
shot zone2 6 -demoBPM 126
shot zone3 6 -demoBPM 148
shot zone4 6 -demoBPM 168
shot settings 6 -demoBPM 126 -demoSettings YES
shot live 6 -demoBPM 148
# Live Activity: home screen, then Lock Screen.
osascript -e 'tell application "Simulator" to activate' -e 'delay 1' \
  -e 'tell application "System Events" to keystroke "h" using {command down, shift down}' || true
sleep 2; xcrun simctl io "$device" screenshot $out/home.png 2> /dev/null
osascript -e 'tell application "System Events" to keystroke "l" using command down' || true
sleep 2
# Answer iOS's first-time question about Live Activities.
osascript <<'APPLE' || true
tell application "System Events" to tell process "Simulator"
  repeat with e in (entire contents of window 1)
    try
      if (description of e is "Allow") or (name of e is "Allow") then
        click e
        return "allowed"
      end if
    end try
  end repeat
  return "prompt not found"
end tell
APPLE
sleep 2; xcrun simctl io "$device" screenshot $out/lock.png 2> /dev/null
ls $out
