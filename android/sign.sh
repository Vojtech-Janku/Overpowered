#!/usr/bin/env bash
# android/sign.sh <unsigned apk> <signed apk>: signs the app with ANDROID_KEY, the text new-key.sh prints, and
# prints the key's fingerprint the way .well-known/assetlinks.json writes it.
set -euo pipefail
umask 077
# The newest build tools; a name with a dash is a test version, like 37.0.0-rc1.
tools="$(find "$ANDROID_HOME/build-tools" -mindepth 1 -maxdepth 1 ! -name '*-*' | sort -V | tail -n 1)"
dir="$(mktemp -d)"
trap 'rm -rf "$dir"' EXIT

printf '%s\n' "$ANDROID_KEY" | tr -d '\r' > "$dir/secret"
PASSWORD="$(head -n 1 "$dir/secret")"
export PASSWORD
tail -n +2 "$dir/secret" | base64 -d > "$dir/key.p12"

"$tools/zipalign" -f -p 4 "$1" "$dir/aligned.apk"
"$tools/apksigner" sign --ks "$dir/key.p12" --ks-type PKCS12 --ks-key-alias overpowered \
    --ks-pass env:PASSWORD --out "$2" "$dir/aligned.apk"
"$tools/apksigner" verify --print-certs "$2" \
    | sed -n 's/^.*certificate SHA-256 digest: //p' | head -n 1 | tr a-f A-F | sed 's/../&:/g; s/:$//'
