#!/bin/bash
# Builds the unsigned IPAs. Needs Xcode; GitHub Actions runs this for every push and release.
#   BetterZone.ipa      full app, needs 2 App IDs
#   BetterZone-1ID.ipa  no Lock Screen display, needs 1 App ID
set -euo pipefail
cd "$(dirname "$0")/.."
xcodebuild -project BetterZone.xcodeproj -scheme BetterZone -configuration Release \
  -destination 'generic/platform=iOS' -derivedDataPath build CODE_SIGNING_ALLOWED=NO \
  ${VERSION:+MARKETING_VERSION="$VERSION"} build | grep -E 'error:|warning:|BUILD'

work=$(mktemp -d); mkdir "$work/Payload" dist
cp -R build/Build/Products/Release-iphoneos/BetterZone.app "$work/Payload/"
(cd "$work" && zip -qry full.ipa Payload)
rm -r "$work/Payload/BetterZone.app/PlugIns"
plutil -replace NSSupportsLiveActivities -bool NO "$work/Payload/BetterZone.app/Info.plist"
(cd "$work" && zip -qry one.ipa Payload)
mv "$work/full.ipa" dist/BetterZone.ipa
mv "$work/one.ipa" dist/BetterZone-1ID.ipa
(cd dist && shasum -a 256 ./*.ipa | sed 's# \./# #' > SHA256SUMS.txt && cat SHA256SUMS.txt)
