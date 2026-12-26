#!/bin/bash
# Runs a simulated workout in the iPhone Simulator and checks every spoken prompt.
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p results
app=com.fba.betterzone

device=$(xcrun simctl list devices available -j | python3 -c '
import json, sys
found = [d["udid"] for r, ds in json.load(sys.stdin)["devices"].items() if "iOS" in r
         for d in ds if d["name"].startswith("iPhone")]
print(found[-1])')
xcrun simctl boot "$device" &
xcodebuild -project BetterZone.xcodeproj -scheme BetterZone -configuration Debug \
  -destination "id=$device" -derivedDataPath build CODE_SIGNING_ALLOWED=NO build \
  | grep -E 'error:|warning:|BUILD'
wait
xcrun simctl bootstatus "$device" -b > /dev/null
xcrun simctl install "$device" build/Build/Products/Debug-iphonesimulator/BetterZone.app

# First launch: the zone setup screen. This also renders the voice clips.
xcrun simctl launch "$device" $app > /dev/null
sleep 12
xcrun simctl io "$device" screenshot results/1-setup.png
xcrun simctl terminate "$device" $app
cp -R "$(xcrun simctl get_app_container "$device" $app data)/Library/Caches/voice-1" results/clips

xcrun simctl spawn "$device" defaults write $app zoneLimits -string "114,135,160"
xcrun simctl spawn "$device" defaults write $app headphonesOnly -bool NO
xcrun simctl launch --console-pty "$device" $app -simulate > results/log.txt 2>&1 &
sleep 25
xcrun simctl io "$device" screenshot results/2-workout.png
# Stop as soon as the simulated workout is over.
for _ in $(seq 60); do grep -q "SIMULATION DONE" results/log.txt && break; sleep 1; done
xcrun simctl terminate "$device" $app || true
wait || true

echo "--- spoken"
tr -d '\r' < results/log.txt | grep -E '^(VOICE|SIMULATION)' | tee results/spoken.txt
diff <(printf '%s\n' "VOICE zone1 -> clip" "VOICE zone2 -> clip" "VOICE zone3 -> clip" "VOICE zone4 -> clip" \
  "VOICE lost -> clip" "VOICE back -> clip" "VOICE zone2 -> clip" "SIMULATION DONE") results/spoken.txt
echo "Every prompt was spoken in the right order"

# Leave the app before the first reading. The Lock Screen display must already be up, and must
# still receive the heart rate in the background.
xcrun simctl launch --console-pty "$device" $app -demoBPM 126 -demoDelay 12 > results/live.txt 2>&1 &
for _ in $(seq 60); do grep -q "LIVE started" results/live.txt && break; sleep 1; done
xcrun simctl launch "$device" com.apple.Preferences > /dev/null
for _ in $(seq 40); do grep -q "LIVE shows .*background" results/live.txt && break; sleep 1; done
xcrun simctl io "$device" screenshot results/3-background.png
xcrun simctl terminate "$device" $app || true
echo "--- Lock Screen display"
tr -d '\r' < results/live.txt | grep '^LIVE' | head -5
grep -q "LIVE started (app open)" results/live.txt
grep -q "LIVE shows .*(app background)" results/live.txt
if grep -q "LIVE shows .*(app open)" results/live.txt; then echo "A reading arrived too early to prove anything"; exit 1; fi
echo "The Lock Screen display works when you leave before the first reading"
