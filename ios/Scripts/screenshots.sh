#!/bin/bash
# Takes the README screenshots in the iPhone Simulator, in dark and light mode, using the debug-only demo mode.
set -euo pipefail
cd "$(dirname "$0")/.."
. Scripts/simulator-tools.sh
build_app
fresh_phone
xcrun simctl status_bar "$device" override --time 9:41 --batteryState charged --batteryLevel 100 \
  --cellularMode active --cellularBars 4 --wifiBars 3

shot() { sleep 2; snap "$1"; }

for look in dark light; do
  out=shots/$look; mkdir -p "$out"
  xcrun simctl ui "$device" appearance $look

  start_app off;                                       wait_for "SCREEN READY"; shot off
  start_app connect -demoIdle YES;                     wait_for "DEMO READY"; shot connect
  start_app zone2 -demoBPM 126;                        wait_for "DEMO READY"; shot zone2
  start_app zone3 -demoBPM 148;                        wait_for "DEMO READY"; shot zone3
  start_app zone4 -demoBPM 168;                        wait_for "DEMO READY"; shot zone4
  start_app settings -demoBPM 126 -demoSettings YES;   wait_for "DEMO READY"; shot settings
  start_app live -demoBPM 148;                         wait_for "LIVE shows"
  press '"h" using {command down, shift down}'; wait_for_live island home 240
  press '"l" using command down'; wait_for_live card lock 60
  unlock
done
xcrun simctl terminate "$device" $app 2> /dev/null || true
find shots -name '*.png' | sort
