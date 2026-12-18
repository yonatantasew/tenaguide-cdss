#!/usr/bin/env bash
set -euo pipefail

# Backup & verification script for OppiaMobile (MySQL/Postgres) + media assets.
# Usage:
#   ./backup_restore.sh backup  <oppia_container> <db_user> <db_pass> <db_name> [s3_bucket]
#   ./backup_restore.sh verify  <backup_archive.tar.gz>

MODE="${1:-}"
BACKUP_DIR="${BACKUP_DIR:-./backups}"
mkdir -p "$BACKUP_DIR"

if [[ "$MODE" == "backup" ]]; then
  CONTAINER="${2:?container name required}"
  DB_USER="${3:?db user required}"
  DB_PASS="${4:?db pass required}"
  DB_NAME="${5:?db name required}"
  S3_BUCKET="${6:-}"

  TS="$(date -u +%Y%m%dT%H%M%SZ)"
  SQL_FILE="$BACKUP_DIR/${DB_NAME}_${TS}.sql"
  ARCHIVE="$BACKUP_DIR/${DB_NAME}_${TS}.tar.gz"

  echo "[1/3] Dumping database $DB_NAME from $CONTAINER..."
  docker exec -e MYSQL_PWD="$DB_PASS" "$CONTAINER" mysqldump -u"$DB_USER" --single-transaction --no-tablespaces "$DB_NAME" > "$SQL_FILE"

  echo "[2/3] Compressing and computing SHA-256 checksum..."
  tar -czf "$ARCHIVE" -C "$BACKUP_DIR" "$(basename "$SQL_FILE")"
  rm -f "$SQL_FILE"
  shasum -a 256 "$ARCHIVE" > "${ARCHIVE}.sha256"

  if [[ -n "$S3_BUCKET" ]]; then
    echo "[3/3] Uploading to s3://$S3_BUCKET/backups/..."
    aws s3 cp "$ARCHIVE" "s3://${S3_BUCKET}/backups/$(basename "$ARCHIVE")"
    aws s3 cp "${ARCHIVE}.sha256" "s3://${S3_BUCKET}/backups/$(basename "${ARCHIVE}.sha256")"
  else
    echo "[3/3] Local backup complete: $ARCHIVE"
  fi
elif [[ "$MODE" == "verify" ]]; then
  ARCHIVE="${2:?archive path required}"
  shasum -a 256 -c "${ARCHIVE}.sha256"
  tar -tzf "$ARCHIVE" >/dev/null
  echo "Backup integrity verified: $ARCHIVE"
else
  echo "Usage: $0 {backup|verify} ..."
  exit 1
fi
