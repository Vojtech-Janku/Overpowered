#!/usr/bin/env bash
# Run once on the server: makes the key that signs the Android app, and prints the text to paste into GitHub
# as the secret ANDROID_KEY. A phone takes an update only from the key that signed the app it has, so the key
# is kept in ~/overpowered-android-key.txt. Run again, it prints the same key.
set -euo pipefail
umask 077
file="$HOME/overpowered-android-key.txt"
dir="$(mktemp -d)"
trap 'rm -rf "$dir"' EXIT

if [ ! -s "$file" ]; then
    # Good for 30 years; Google Play asks for one that lasts beyond 2033.
    openssl req -x509 -newkey rsa:2048 -nodes -sha256 -days 10950 -subj /CN=Overpowered \
        -keyout "$dir/key.pem" -out "$dir/cert.pem" 2> /dev/null
    PASSWORD="$(openssl rand -hex 24)"
    export PASSWORD
    openssl pkcs12 -export -name overpowered -inkey "$dir/key.pem" -in "$dir/cert.pem" \
        -passout env:PASSWORD -out "$dir/key.p12"
    # The password on the first line, then the key.
    { echo "$PASSWORD"; base64 "$dir/key.p12"; } > "$dir/new"
    mv "$dir/new" "$file"
fi

echo "Copy everything between the two lines into the GitHub secret ANDROID_KEY:" >&2
echo "--------" >&2
cat "$file"
echo "--------" >&2
echo "The key is saved in $file. Keep a copy off the server, somewhere safe." >&2
echo "Its fingerprint, which anyone may see:" >&2
PASSWORD="$(head -n 1 "$file")"
export PASSWORD
tail -n +2 "$file" | base64 -d | openssl pkcs12 -nokeys -passin env:PASSWORD \
    | openssl x509 -noout -fingerprint -sha256 | cut -d = -f 2
