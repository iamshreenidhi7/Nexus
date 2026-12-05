# NEXUS database operations

This directory contains the database-operational artifacts owned by Person 4. The
authoritative schema remains [DATABASE.md](../docs/DATABASE.md); Flyway SQL in
`backend/app/src/main/resources/db/migration/` is the only way to change it.

## Contents

| Path | Purpose |
|---|---|
| [`er-diagram.png`](er-diagram.png) / [`er-diagram.svg`](er-diagram.svg) | Entity relationship diagram of the eight tables (DATABASE.md §5.1) |
| [`scripts/generate-er-diagram.js`](scripts/generate-er-diagram.js) | Regenerates the SVG; render the PNG from it with headless Chromium (see the file header) |
| [`scripts/provision-roles.sql`](scripts/provision-roles.sql) | One-time creation of `nexus_owner` and `nexus_app` on a managed database (T21.1, DB2) |
| [`scripts/backup.sh`](scripts/backup.sh) | Weekly encrypted off-platform `pg_dump` (DB4) |
| [`scripts/restore-test.sh`](scripts/restore-test.sh) | Restores a backup into a scratch database and runs the checks below (T21.7) |
| [`scripts/verify-restore.sql`](scripts/verify-restore.sql) | SQL sanity checks used by the restore test |

![NEXUS ER diagram](er-diagram.png)

## Local PostgreSQL

1. Copy `backend/.env.example` to `backend/.env` and set different strong local
   values for `NEXUS_DB_MIGRATION_PASSWORD` and `NEXUS_DB_PASSWORD`.
2. From the repository root, start the database:

   ```sh
   docker compose --env-file backend/.env -f infrastructure/docker-compose.yml up -d
   ```

   The container creates `nexus_owner` as the Flyway owner and `nexus_app` as
   the runtime login. Flyway grants the runtime role only the privileges it
   needs when the backend first starts.
3. Run the backend with the same `backend/.env`; it applies the immutable
   migrations and validates the schema. Set `NEXUS_SEED_SAMPLE_DATA=true` to
   load the fictional demo building.

To reset only local development data, stop the stack and remove the named
`nexus-postgres-data` volume, then start it again. Never use that procedure
against a shared or production database.

## Migration and recovery rules

- Add schema changes as a new Flyway migration after updating `DATABASE.md`.
  Never edit an existing migration once it has reached `main`.
- Before a production release containing a migration, take a manual snapshot.
- Restore tests use a scratch database, then run Hibernate validation and the
  all-pairs routing test as specified in DATABASE.md §11.
- Production database access is backend-only over TLS; do not copy production
  data into local or test environments.

## Production provisioning (T21.1)

1. Create a managed PostgreSQL 16 instance in the same region as the backend, with
   private networking or an IP allowlist that admits only the backend, TLS required,
   and daily automated backups kept for at least 7 days (DATABASE.md §9.2, §11).
2. Connected as the provider's admin user over TLS, run
   [`scripts/provision-roles.sql`](scripts/provision-roles.sql) once, passing the two
   passwords through `psql --set` from the environment (usage in the file header).
3. In the backend host set `NEXUS_DB_URL` (with `sslmode=require`),
   `NEXUS_DB_MIGRATION_USERNAME=nexus_owner`, `NEXUS_DB_USERNAME=nexus_app` and both
   passwords, as listed in `infrastructure/render.yaml`.
4. On first start Flyway creates schema `nexus` and grants `nexus_app` only the
   privileges in DATABASE.md §8.2. `DatabaseSchemaTest` checks the same grants in CI.

If the hosting plan allows only one database user, skip step 2 and use that user for
both variables (DB2 option b); plan the switch for when the plan allows two roles.

## Backups and restore test (DB4, T21.7)

- **Daily:** provider-managed backups (no action beyond confirming retention ≥ 7 days).
- **Before a release with a migration:** take a manual provider snapshot.
- **Weekly:** run [`scripts/backup.sh`](scripts/backup.sh) from a trusted machine. It
  refuses connections without TLS, streams `pg_dump` straight into GPG public-key
  encryption, and writes a SHA-256 checksum next to the file. Keep the private key
  offline and the backup location access-restricted.
- **Restore test:** before the MVP demo and once per quarter, create an empty scratch
  database and run [`scripts/restore-test.sh`](scripts/restore-test.sh) with the latest
  weekly dump. It verifies the checksum, restores, runs
  [`scripts/verify-restore.sql`](scripts/verify-restore.sql), then runs
  `NexusApplicationTest` (Flyway and Hibernate validation), `DatabaseSchemaTest` and
  `SeedGraphAllPairsTest` against the restored data. Drop the scratch database after.

### Restore test log

| Date | Backup | Result | Run by |
|---|---|---|---|
| — | — | Not yet run (due before the MVP demo) | — |
