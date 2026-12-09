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

### Rehearsal (2026-12-09, local Docker — not the production test)

Every script was run end to end against stand-ins, so the production run is a repeat of
known-good steps:

1. A PostgreSQL 16 "production" container with TLS on; `provision-roles.sql` run over
   `sslmode=require` as the admin user, exactly as the file header documents.
2. The backend started with `nexus_owner` for Flyway and `nexus_app` at runtime: all
   7 migrations and the seed applied; every app connection was `nexus_app` over SSL;
   `nexus_owner` owned schema `nexus`; `nexus_app` could not create objects or update
   `route_history`. An admin blocked a corridor through the API.
3. `backup.sh` produced a GPG-encrypted dump (files `0600`) and refused a URL without TLS.
4. `restore-test.sh`, run from another directory into an empty scratch database: checksum
   OK, restore OK, `verify-restore.sql` passed (7 migrations, 1 admin, the blocked edge
   matched its active obstacle), then `NexusApplicationTest`, `DatabaseSchemaTest` and
   `SeedGraphAllPairsTest` passed (the privilege check skips by design: a scratch database
   has no `nexus_app` role).

Fixes from the rehearsal: the checksum file now stores the bare file name (it failed when
checked from another directory); the restore test clears live closures in the scratch copy
before the routing tests (any real backup with an open closure failed the seed-shape check);
`.gitattributes` keeps `*.sh`/`*.sql` LF so Windows checkouts still run in Linux containers.

Running the jar directly on a Windows machine whose time zone is `Asia/Calcutta`: start it
with `-Duser.timezone=UTC`, as PostgreSQL 16 on Debian rejects that legacy zone name. The
production Docker image already runs in UTC.

### Production checklist (needs the hosting account)

- [ ] T0.4 Confirm the database plan allows two login roles, TLS, private access and
      ≥ 7-day daily backups; otherwise record DB2 option (b) in DATABASE.md §14.
- [ ] T21.1 Create the instance and run `provision-roles.sql` (passwords from a password
      manager, passed only via `--set`).
- [ ] T21.1 Enter `NEXUS_DB_URL` (with `sslmode=require`), both usernames and passwords in
      Render; deploy; confirm `/actuator/health` is `UP`.
- [ ] T21.7 Generate the backup GPG key pair offline; store the private key with Person 4
      and the project owner; run `backup.sh`.
- [ ] T21.7 Run `restore-test.sh` on that backup into a scratch database, drop the scratch
      database afterwards, and log the result below.

### Restore test log

| Date | Backup | Result | Run by |
|---|---|---|---|
| — | — | Production test not yet run (due before the MVP demo); see the rehearsal above | — |
