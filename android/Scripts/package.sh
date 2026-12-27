#!/bin/bash
# Builds the signed APK for a release. GitHub Actions runs this for every version tag.
# Needs KEYSTORE_FILE (the signing key as base64) and KEYSTORE_PASSWORD.
set -euo pipefail
cd "$(dirname "$0")/.."
: "${KEYSTORE_FILE:?the signing key is missing}" "${KEYSTORE_PASSWORD:?the signing password is missing}"
export VERSION="${VERSION:-${GITHUB_REF_NAME#v}}"
KEYSTORE="$(mktemp -d)/release.p12"; export KEYSTORE
trap 'rm -f "$KEYSTORE"' EXIT
base64 --decode <<< "$KEYSTORE_FILE" > "$KEYSTORE"

./gradlew --console=plain --no-configuration-cache testDebugUnitTest assembleRelease
mkdir -p dist
cp app/build/outputs/apk/release/app-release.apk dist/BetterZone.apk

# Phones only accept updates signed with the same key, so never publish anything else.
signer=$("$(find "$ANDROID_HOME/build-tools" -name apksigner | sort -V | tail -1)" verify --print-certs dist/BetterZone.apk)
echo "$signer"
grep -q "$(cat Scripts/certificate.sha256)" <<< "$signer"
