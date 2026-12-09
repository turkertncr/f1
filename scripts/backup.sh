#!/usr/bin/env bash
# Daily PostgreSQL backup for the docker compose stack.
#
# Dumps the f1app database from the running `db` container in pg_dump's custom
# format (compressed, restorable with pg_restore) and deletes dumps older than
# KEEP_DAYS. Meant to run from cron on the server, e.g.:
#   0 3 * * * /home/ubuntu/f1/scripts/backup.sh >> /home/ubuntu/backups/backup.log 2>&1
#
# Restore:
#   docker compose exec -T db pg_restore -U appuser -d f1app --clean --if-exists < FILE
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
BACKUP_DIR="${BACKUP_DIR:-$HOME/backups}"
KEEP_DAYS="${KEEP_DAYS:-7}"
DB_NAME="f1app"

cd "$PROJECT_DIR"
mkdir -p "$BACKUP_DIR"

# DB_USERNAME may be overridden in .env; fall back to the compose default.
DB_USER="$(grep -E '^DB_USERNAME=' .env 2>/dev/null | cut -d= -f2- || true)"
DB_USER="${DB_USER:-appuser}"

stamp="$(date +%Y%m%d-%H%M%S)"
target="$BACKUP_DIR/$DB_NAME-$stamp.dump"
tmp="$target.partial"

# Write to a temp name first so a failed dump never looks like a valid backup.
if docker compose exec -T db pg_dump -U "$DB_USER" -d "$DB_NAME" -Fc > "$tmp"; then
    mv "$tmp" "$target"
    echo "$(date -Is) backup ok: $target ($(du -h "$target" | cut -f1))"
else
    rm -f "$tmp"
    echo "$(date -Is) backup FAILED" >&2
    exit 1
fi

find "$BACKUP_DIR" -name "$DB_NAME-*.dump" -mtime +"$KEEP_DAYS" -delete
