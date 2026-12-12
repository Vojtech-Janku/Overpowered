#!/usr/bin/env bash
# Dumps the database to ~/overpowered-backups and keeps the last 14 days.
# Nightly from cron (crontab -e):
#   30 3 * * * /home/ubuntu/Overpowered/deploy/backup.sh >> /home/ubuntu/overpowered-backups/backup.log 2>&1
# Restore one (this replaces what is in the database now):
#   docker compose -f deploy/compose.prod.yaml exec -T db sh -c 'pg_restore --clean --if-exists -U "$POSTGRES_USER" -d "$POSTGRES_DB"' < ~/overpowered-backups/<file>.dump
set -euo pipefail

cd "$(dirname "$0")"
backups="${BACKUP_DIR:-$HOME/overpowered-backups}"
mkdir -p "$backups"

file="$backups/overpowered-$(date +%Y-%m-%d-%H%M).dump"
# pg_dump runs inside the db container, which knows the user and database from deploy/.env.
docker compose -f compose.prod.yaml exec -T db sh -c 'pg_dump -Fc -U "$POSTGRES_USER" "$POSTGRES_DB"' > "$file.part"
mv "$file.part" "$file"
find "$backups" -name 'overpowered-*.dump' -mtime +14 -delete
echo "$(date -Is) saved $file ($(du -h "$file" | cut -f1))"
