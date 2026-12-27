#!/usr/bin/env bash
# Build the debug APK signed with Anvil's own key, and prove that it is.
#
# The key comes from KEYSTORE_BASE64 and KEYSTORE_PASSWORD. With neither, the
# build goes ahead on a throwaway key and is NAMED for it, because it looks
# exactly like the real one until Android refuses to install it.
set -euo pipefail
cd "$(dirname "$0")/.."

# The certificate every copy of Anvil has to carry. Public: it is in every APK.
# Changing it means nobody's installed copy can be updated.
WANT=038c28c4053901f13814ba1c077ad49029ebd918eed322f8ebef88ed7db640a1

OUT=${GITHUB_OUTPUT:-/dev/null}
# a pasted secret picks up line ends; neither value contains any whitespace
key=$(printf %s "${KEYSTORE_BASE64:-}" | tr -d '[:space:]')
pass=$(printf %s "${KEYSTORE_PASSWORD:-}" | tr -d '[:space:]')
unset KEYSTORE_BASE64 KEYSTORE_PASSWORD

if [ -z "$key" ] && [ -z "$pass" ]; then
  echo "::warning title=Not signed with Anvil's key::No signing secrets, so this APK will not install over another build."
  ./gradlew :app:assembleDebug --no-daemon
  echo "name=anvil-debug-apk-throwaway-key" >> "$OUT"
  exit 0
fi
if [ -z "$key" ] || [ -z "$pass" ]; then
  echo "::error::Only one of ANVIL_KEYSTORE_BASE64 and ANVIL_KEYSTORE_PASSWORD is set."
  exit 1
fi

dir=$(mktemp -d)
trap 'rm -rf "$dir"' EXIT
if ! (umask 077; printf %s "$key" | base64 -d > "$dir/anvil.p12") 2>/dev/null; then
  echo "::error::ANVIL_KEYSTORE_BASE64 is not the whole key. Paste the file's entire contents again."
  exit 1
fi
if ! PASS="$pass" keytool -list -keystore "$dir/anvil.p12" -storepass:env PASS -alias anvil >/dev/null 2>&1; then
  echo "::error::The key and the password do not go together. Paste both secrets again."
  exit 1
fi

ANVIL_KEYSTORE="$dir/anvil.p12" ANVIL_KEYSTORE_PASSWORD="$pass" \
  ./gradlew :app:assembleDebug --no-daemon

tool=$(ls "$ANDROID_HOME"/build-tools/*/apksigner | sort -V | tail -1)
got=$("$tool" verify --print-certs app/build/outputs/apk/debug/app-debug.apk 2>/dev/null |
  sed -n 's/.*certificate SHA-256 digest: //p' | head -1)
if [ "$got" != "$WANT" ]; then
  echo "::error::Signed by $got, which is not Anvil's key. It would not install as an update."
  exit 1
fi
echo "Signed with Anvil's key."
echo "name=anvil-debug-apk" >> "$OUT"
