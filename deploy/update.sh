#!/usr/bin/env bash
# Brings the server up to date: a backup first, then the latest main, then a rebuild and a restart.
# By hand: ./deploy/update.sh. From a phone: the "Update the server" workflow on GitHub, which can
# run this script and nothing else (deploy/phone-key.sh).
# What it prints can be read by anyone on GitHub, so it shows no log of the app.
set -euo pipefail

update() {
    cd "$(dirname "$0")/.."
    ./deploy/backup.sh
    git pull --ff-only
    docker compose -f deploy/compose.prod.yaml up -d --build

    local site
    site="$(sed -n 's/^SITE_ADDRESS=//p' deploy/.env)"
    for _ in $(seq 60); do
        # Through Caddy on this very machine, as a visitor would come in.
        if curl -fs -o /dev/null --max-time 5 --resolve "$site:443:127.0.0.1" "https://$site/login.html"; then
            echo "The app is up, on: $(git log -1 --format='%h %s (%cr)')"
            exit 0
        fi
        sleep 3
    done
    echo "The app does not answer after 3 minutes. On the server: docker compose -f deploy/compose.prod.yaml logs app" >&2
    exit 1
}

# Read whole before it runs: git pull may replace this very file.
update
