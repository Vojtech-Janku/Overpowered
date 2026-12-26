#!/usr/bin/env bash
# Run once on the server, to update it from a phone afterwards (deploy/README.md, step 9).
# Makes an SSH key that can start deploy/update.sh and nothing else, and prints the text to paste into
# GitHub as the secret SERVER_KEY. The key is not kept here. Run it again for a new key; the old one stops working.
set -euo pipefail
cd "$(dirname "$0")"

site="$(sed -n 's/^SITE_ADDRESS=//p' .env)"
dir="$(mktemp -d)"
trap 'rm -rf "$dir"' EXIT
ssh-keygen -q -t ed25519 -N '' -C overpowered-update -f "$dir/key"

keys="$HOME/.ssh/authorized_keys"
mkdir -p "$HOME/.ssh"
chmod 700 "$HOME/.ssh"
touch "$keys"
chmod 600 "$keys"
sed -i '/ overpowered-update$/d' "$keys"
# On a line of its own, even if the last key there has no line end.
[ -z "$(tail -c 1 "$keys")" ] || echo >> "$keys"
echo "restrict,command=\"$PWD/update.sh\" $(cat "$dir/key.pub")" >> "$keys"

echo "Copy everything between the two lines into the GitHub secret SERVER_KEY:" >&2
echo "--------" >&2
echo "$site $(cut -d ' ' -f 1,2 /etc/ssh/ssh_host_ed25519_key.pub)"
cat "$dir/key"
echo "--------" >&2
