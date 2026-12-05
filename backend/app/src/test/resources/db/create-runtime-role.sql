-- Testcontainers init script (DATABASE.md §8.2, DB2): creates the least-privilege runtime role
-- before Flyway runs, exactly as infrastructure/db/init/01-create-runtime-role.sh does locally,
-- so V1/V6/V7 apply their grants and revokes and DatabaseSchemaTest can verify them.
-- Tests still connect as the container's owner user; nexus_app never logs in here.
CREATE ROLE nexus_app NOLOGIN;
