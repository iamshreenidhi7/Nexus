#!/bin/sh
# Backup restore test (DATABASE.md §11, IMPLEMENTATION_PLAN T21.7).
#
# Restores an encrypted backup produced by backup.sh into a SCRATCH database, runs the SQL sanity
# checks, then runs the backend's schema validation and the all-pairs routing test against it.
# Run before the MVP demo and once per quarter afterwards; record the outcome in database/README.md.
#
# Never point this at production: the scratch database is overwritten, and the integration tests
# add their own test accounts to it. Drop the scratch database when done.
#
# Required environment:
#   NEXUS_RESTORE_DB_URL   postgresql://<user>@<host>:5432/<scratch_db>   (empty scratch database)
#   NEXUS_TEST_DB_URL      jdbc:postgresql://<host>:5432/<scratch_db>      (same database, JDBC form)
#   NEXUS_TEST_DB_USERNAME / NEXUS_TEST_DB_PASSWORD, PGPASSWORD
#
# Usage: database/scripts/restore-test.sh backups/nexus-<stamp>.dump.gpg
set -eu

backup="${1:?Usage: restore-test.sh <backup.dump.gpg>}"
: "${NEXUS_RESTORE_DB_URL:?Set NEXUS_RESTORE_DB_URL (scratch database)}"
: "${NEXUS_TEST_DB_URL:?Set NEXUS_TEST_DB_URL (JDBC URL of the same scratch database)}"

case "$NEXUS_RESTORE_DB_URL" in
  *prod*) echo "Refusing: NEXUS_RESTORE_DB_URL looks like a production database" >&2; exit 1 ;;
esac

root="$(cd "$(dirname "$0")/../.." && pwd)"

if [ -f "$backup.sha256" ]; then
  echo "== Checking backup integrity"
  (cd "$(dirname "$backup")" && sha256sum --check "$(basename "$backup").sha256")
else
  echo "Refusing: no checksum file $backup.sha256 next to the backup" >&2
  exit 1
fi

echo "== Restoring $backup into the scratch database"
# Decrypted data is streamed into pg_restore and never written to disk.
gpg --batch --decrypt "$backup" \
  | pg_restore --dbname="$NEXUS_RESTORE_DB_URL" --no-owner --no-privileges --exit-on-error

echo "== SQL sanity checks"
psql "$NEXUS_RESTORE_DB_URL" --quiet --file="$root/database/scripts/verify-restore.sql"

echo "== Clearing live closures in the scratch copy"
# Closures and elevator outages are transient operational state; the checks above have already
# verified they restored consistently. The routing tests run on the building as designed, so reopen
# everything here. This only ever touches the scratch database named in NEXUS_RESTORE_DB_URL.
psql "$NEXUS_RESTORE_DB_URL" --quiet -v ON_ERROR_STOP=1 <<'SQL'
UPDATE nexus.obstacles SET resolved_at = now() WHERE resolved_at IS NULL;
UPDATE nexus.navigation_edges SET blocked = false, available = true WHERE blocked OR NOT available;
SQL

echo "== Schema validation and all-pairs routing test against the restored data"
# NexusApplicationTest starts the backend (Flyway validate + Hibernate ddl-auto=validate);
# DatabaseSchemaTest checks every named constraint; SeedGraphAllPairsTest runs PRD SC-2/3/4.
# A failure in SeedGraphAllPairsTest's shape assertions can be expected if admins have
# intentionally edited the demo building since the backup; judge it, do not ignore it.
cd "$root/backend"
mvn --batch-mode --no-transfer-progress --projects app --also-make test \
    -Dtest='NexusApplicationTest,DatabaseSchemaTest,SeedGraphAllPairsTest' \
    -Dsurefire.failIfNoSpecifiedTests=false

echo "== Restore test passed for $backup"
