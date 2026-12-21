#!/usr/bin/env bash
set -euo pipefail

# DHANNO AI Master Brain — PostgreSQL Restore Script
# Usage: DATABASE_URL="postgres://..." CONFIRM_RESTORE=YES ./restore.sh ./backups/dhanno_backup_XXXX.sql.gz

BACKUP_FILE="${1:-}"
if [[ -z "$BACKUP_FILE" || ! -f "$BACKUP_FILE" ]]; then
  echo "ERROR: Provide a valid backup .sql.gz file path." >&2
  exit 1
fi
if [[ -z "${DATABASE_URL:-}" ]]; then
  echo "ERROR: DATABASE_URL environment variable is required." >&2
  exit 1
fi
if [[ "${CONFIRM_RESTORE:-NO}" != "YES" ]]; then
  echo "SAFETY STOP: Set CONFIRM_RESTORE=YES to proceed with database restore." >&2
  exit 1
fi
if [[ -f "${BACKUP_FILE}.sha256" ]]; then
  sha256sum -c "${BACKUP_FILE}.sha256"
fi

gunzip -c "$BACKUP_FILE" | psql "$DATABASE_URL"
echo "Restore completed from $BACKUP_FILE"
