#!/bin/sh
# Weekly off-platform logical backup (DATABASE.md §11, decision DB4 (a)).
#
# Produces an encrypted pg_dump in custom format. The dump is encrypted to a GPG public key, so
# the machine running this script cannot decrypt old backups; the private key is held offline by
# Person 4 and the project owner. Store the output only in the restricted backup location.
#
# Required environment:
#   NEXUS_BACKUP_DB_URL         postgresql://nexus_owner@<host>:5432/<db>?sslmode=require
#   PGPASSWORD                  password of that user (never pass it on the command line)
#   NEXUS_BACKUP_GPG_RECIPIENT  key ID or e-mail of the backup public key (already imported)
# Optional:
#   NEXUS_BACKUP_DIR            output directory (default: ./backups)
#
# Usage: database/scripts/backup.sh
set -eu

: "${NEXUS_BACKUP_DB_URL:?Set NEXUS_BACKUP_DB_URL}"
: "${PGPASSWORD:?Set PGPASSWORD}"
: "${NEXUS_BACKUP_GPG_RECIPIENT:?Set NEXUS_BACKUP_GPG_RECIPIENT}"

case "$NEXUS_BACKUP_DB_URL" in
  *sslmode=require*|*sslmode=verify-ca*|*sslmode=verify-full*) ;;
  *) echo "Refusing to back up without TLS: add sslmode=require (or stricter) to NEXUS_BACKUP_DB_URL" >&2; exit 1 ;;
esac

dir="${NEXUS_BACKUP_DIR:-./backups}"
stamp="$(date -u +%Y%m%dT%H%M%SZ)"
out="$dir/nexus-$stamp.dump.gpg"
umask 077
mkdir -p "$dir"

# --no-owner/--no-privileges keep the dump restorable into a scratch database with other roles.
# Plain dump never touches disk: it is streamed straight into gpg.
pg_dump --dbname="$NEXUS_BACKUP_DB_URL" --schema=nexus --format=custom --compress=9 \
        --no-owner --no-privileges \
  | gpg --batch --yes --encrypt --recipient "$NEXUS_BACKUP_GPG_RECIPIENT" --output "$out"

# Integrity record for the restore test. Store the bare file name so the check works from any
# directory and after the pair is copied elsewhere (restore-test.sh checks it in the file's folder).
(cd "$dir" && sha256sum "$(basename "$out")" > "$(basename "$out").sha256")
echo "Backup written: $out"
