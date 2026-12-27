#!/bin/sh
# Checks the zone logic on a Mac. Needs only the Swift compiler, not Xcode.
set -e
cd "$(dirname "$0")/.."
out="$(mktemp -d)/tests"
swiftc Shared/ZoneLimits.swift BetterZone/ZoneTracker.swift BetterZone/HeartRateMessage.swift Tests/main.swift -o "$out"
"$out"
