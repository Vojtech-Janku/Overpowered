#!/usr/bin/env bash
# Opens the game's database, to look something up or change it with SQL:
#   ./deploy/psql.sh                                      \dt lists the tables, \q leaves
#   ./deploy/psql.sh -c 'SELECT username FROM app_user'   one question, one answer
# A change is made at once and can't be undone. Before one, run ./deploy/backup.sh.
set -euo pipefail

cd "$(dirname "$0")"
options=()
[ -t 0 ] && [ -t 1 ] || options=(-T) # not typed at a terminal: another script, or a pipe
# psql runs inside the db container, which knows the user and database from deploy/.env.
exec docker compose -f compose.prod.yaml exec "${options[@]}" db \
    sh -c 'exec psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" "$@"' psql "$@"
