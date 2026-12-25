#!/usr/bin/env bash
# Re-signs a release APK with CastLite's private key.
#
#   SIGNING_KEY="<password>:<base64 of the .p12 file>" scripts/sign-release.sh app.apk
#
# The key in keystore/debug.keystore is public (it's in this repository), so anybody could
# sign an app with it. The private key lives only in the GitHub secret SIGNING_KEY.
# keystore/signing.lineage is the old key's signed statement that the new one takes over:
# Android 9+ then installs the update over an app signed with the old key, and from that
# moment refuses anything signed with the old key alone. (The lineage file isn't secret.)
#
# Without SIGNING_KEY the APK keeps the old signature, unless REQUIRE_KEY=1.
set -euo pipefail
apk="$1"
root="$(cd "$(dirname "$0")/.." && pwd)"
apksigner="${APKSIGNER:-$(ls "${ANDROID_HOME:?}"/build-tools/*/apksigner | sort -V | tail -1)}"

if [ -z "${SIGNING_KEY:-}" ]; then
  if [ "${REQUIRE_KEY:-0}" = 1 ]; then
    echo "::error::SIGNING_KEY is missing, but the installed apps already use the private key. An update signed with the old key would be refused by every phone and TV." >&2
    exit 1
  fi
  echo "::warning::No SIGNING_KEY secret: $apk keeps the old, public signature."
  exit 0
fi

tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
chmod 700 "$tmp"
printf '%s' "${SIGNING_KEY#*:}" | tr -d '[:space:]' | base64 -d > "$tmp/new.p12"
printf '%s' "${SIGNING_KEY%%:*}" | tr -d '[:space:]' > "$tmp/pass"

"$apksigner" sign \
  --ks "$root/keystore/debug.keystore" --ks-pass pass:android --ks-key-alias androiddebugkey --key-pass pass:android \
  --next-signer --ks "$tmp/new.p12" --ks-type PKCS12 --ks-pass "file:$tmp/pass" --ks-key-alias castlite \
  --lineage "$root/keystore/signing.lineage" \
  --rotation-min-sdk-version 28 \
  --in "$apk" --out "$tmp/signed.apk"
"$apksigner" verify --min-sdk-version 24 "$tmp/signed.apk"
mv "$tmp/signed.apk" "$apk"
echo "Signed $apk with the private key."
