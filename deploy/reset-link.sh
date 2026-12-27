#!/usr/bin/env bash
# For a player who forgot the password and has no email in the game: prints a link that sets a new
# one, once, within a day. Send it to that player only: whoever opens it gets the account.
#   ./deploy/reset-link.sh <username>
set -euo pipefail

if [ $# -ne 1 ]; then
    echo "Which player? ./deploy/reset-link.sh <username>" >&2
    exit 2
fi
cd "$(dirname "$0")"
site="$(sed -n 's/^SITE_ADDRESS=//p' .env)"
token="$(openssl rand -hex 32)"
# As the app does it (AccountLinks): the database gets only the hash of what is in the link.
hash="$(printf %s "$token" | sha256sum | cut -d' ' -f1)"

made="$(./psql.sh -qAt -v ON_ERROR_STOP=1 -v player="$1" -v hash="$hash" <<'SQL'
INSERT INTO account_link (token_hash, user_id, purpose, created_at, expires_at)
SELECT :'hash', id, 'RESET_PASSWORD', now(), now() + interval '1 day' FROM app_user WHERE username = lower(:'player')
RETURNING 'made';
SQL
)"
if [ "$made" = made ]; then
    echo "https://$site/reset.html#$token"
    exit 0
fi

echo "No player logs in as \"$1\". Similar ones, the login name first:" >&2
./psql.sh -qAt -F '  ' -v ON_ERROR_STOP=1 -v player="$1" >&2 <<'SQL'
SELECT username, display_name FROM app_user
WHERE strpos(username, lower(:'player')) > 0 OR strpos(lower(display_name), lower(:'player')) > 0
ORDER BY username;
SQL
exit 1
