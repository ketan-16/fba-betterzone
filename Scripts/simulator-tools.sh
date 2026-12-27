# Shared by the Simulator scripts. Source it from the project folder.
app=com.fba.betterzone

device=$(xcrun simctl list devices available -j | python3 -c '
import json, sys
found = [d for r, ds in json.load(sys.stdin)["devices"].items() if "iOS" in r for d in ds if d["name"].startswith("iPhone")]
pro = [d for d in found if d["name"].endswith("Pro")] or found
print(pro[-1]["udid"])')

build_app() {
  xcodebuild -project BetterZone.xcodeproj -scheme BetterZone -configuration Debug \
    -destination "id=$device" -derivedDataPath build CODE_SIGNING_ALLOWED=NO build | grep -E 'error:|BUILD'
}
settle() { # until the Mac is mostly idle, 10 minutes at most
  # A phone that just started loads all of Apple's widgets. On a busy Mac, iOS then gives up on drawing ours
  # ("ActivityRenderer: Runtime timer expired" in chronod's log) and only tries again after a restart.
  local from=$SECONDS idle=0
  while [ $((SECONDS - from)) -lt 600 ]; do
    idle=$(top -l 2 -n 0 -s 4 | awk '/CPU usage/ {v = $7} END {print int(v)}')
    [ "$idle" -ge 50 ] && break
    sleep 4
  done
  echo "Settled after $((SECONDS - from)) s, $idle% idle"
}
fresh_phone() { # restarted, unlocked, with the app and its zones set up
  xcrun simctl shutdown "$device" 2> /dev/null || true
  xcrun simctl bootstatus "$device" -b > /dev/null
  open -a Simulator --args -CurrentDeviceUDID "$device"
  settle
  xcrun simctl install "$device" build/Build/Products/Debug-iphonesimulator/BetterZone.app
  xcrun simctl spawn "$device" defaults write $app zoneLimits -string "114,135,160"
}
start_app() { # log name, launch arguments
  log=$out/$1.log; shift
  xcrun simctl terminate "$device" $app 2> /dev/null || true
  xcrun simctl launch --console-pty "$device" $app "$@" > "$log" 2>&1 &
}
wait_for() { # text the app prints when it is ready
  for _ in $(seq 90); do grep -q "$1" "$log" && return; sleep 1; done
  echo "Timed out waiting for '$1'"; cat "$log"; return 1
}
snap() { xcrun simctl io "$device" screenshot "$out/$1.png" 2> /dev/null; }
unlock() { for _ in 1 2; do press '"h" using {command down, shift down}'; sleep 1; done; }
press() { osascript -e 'tell application "Simulator" to activate' -e 'delay 1' -e "tell application \"System Events\" to keystroke $1"; }

# Looks at the screen itself: the app cannot tell whether iOS really drew the Lock Screen display.
wait_for_live() { # island or card, screenshot name, seconds to wait
  local from=$SECONDS
  while [ $((SECONDS - from)) -le "$3" ]; do
    snap "$2"
    if python3 Scripts/live-visible.py "$1" "$out/$2.png"; then echo "$2: visible after $((SECONDS - from)) s"; return; fi
    sleep 2
  done
  echo "$2: NOT visible after $3 s"
  xcrun simctl spawn "$device" log show --last 4m --style compact --predicate \
    'process IN {"liveactivitiesd", "chronod", "SpringBoard", "BetterZoneWidget", "BetterZoneWidgetExtension"} AND eventMessage CONTAINS[c] "betterzone"' \
    > "$out/$2-system.log" 2>&1 || true
  if xcrun simctl spawn "$device" log show --last 10m --predicate 'process == "chronod"' 2> /dev/null | grep -q 'Runtime timer for target.*expired'; then
    echo "iOS gave up drawing it because this Mac is too busy. Run the check again."
  fi
  return 1
}
