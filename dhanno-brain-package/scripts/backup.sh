#!/usr/bin/env bash
set -euo pipefail

# DHANNO AI Master Brain — PostgreSQL Backup Script
# Usage: DATABASE_URL="postgres://..." ./backup.sh ./backups

OUT_DIR="${1:-./backups}"
TIMESTAMP="$(date -u +%Y%m%dT%H%M%SZ)"
TARGET_FILE="${OUT_DIR}/dhanno_backup_${TIMESTAMP}.sql.gz"

if [[ -z "${DATABASE_URL:-}" ]]; then
  echo "ERROR: DATABASE_URL environment variable is required." >&2
  exit 1
fi

mkdir -p "$OUT_DIR"
pg_dump --no-owner --no-privileges "$DATABASE_URL" | gzip > "$TARGET_FILE"
sha256sum "$TARGET_FILE" > "${TARGET_FILE}.sha256"
echo "Backup created: $TARGET_FILE"
