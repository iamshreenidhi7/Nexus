-- NEXUS managed PostgreSQL provisioning (IMPLEMENTATION_PLAN T21.1, DATABASE.md §8.2 DB2, §9.2).
--
-- Run ONCE against a new, empty production (or staging) database, before the first backend
-- deploy, connected as the provider's administrative user over TLS:
--
--   psql "host=<host> port=5432 dbname=<db> user=<admin> sslmode=require" \
--        --set=owner_password="$NEXUS_DB_MIGRATION_PASSWORD" \
--        --set=app_password="$NEXUS_DB_PASSWORD" \
--        --set=db_name=<db> \
--        --file=database/scripts/provision-roles.sql
--
-- Never commit the passwords; pass them only through the environment. If the plan allows only
-- one database user, skip this script and run migrations and the app with that user (DB2 (b)).
--
-- Afterwards set in the backend host: NEXUS_DB_MIGRATION_USERNAME=nexus_owner,
-- NEXUS_DB_USERNAME=nexus_app and NEXUS_DB_URL=jdbc:postgresql://<host>:5432/<db>?sslmode=require.
-- Flyway (running as nexus_owner) creates schema nexus and applies the runtime grants in V1/V6/V7.

\set ON_ERROR_STOP on

-- Migration owner: owns schema nexus and runs DDL at startup.
CREATE ROLE nexus_owner LOGIN PASSWORD :'owner_password';
-- Runtime role: DML only; grants arrive from Flyway V1 default privileges.
CREATE ROLE nexus_app LOGIN PASSWORD :'app_password';

-- Only the two NEXUS roles may connect; nobody may create objects in public.
REVOKE ALL ON DATABASE :"db_name" FROM PUBLIC;
GRANT CONNECT ON DATABASE :"db_name" TO nexus_owner, nexus_app;
GRANT CREATE ON DATABASE :"db_name" TO nexus_owner;
REVOKE CREATE ON SCHEMA public FROM PUBLIC;

-- Verify (expect: nexus_owner t f, nexus_app t f — can log in, not superuser).
SELECT rolname, rolcanlogin, rolsuper FROM pg_roles WHERE rolname IN ('nexus_owner', 'nexus_app') ORDER BY 1;
