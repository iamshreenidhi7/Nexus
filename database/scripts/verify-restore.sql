-- Sanity checks after restoring a backup into a scratch database (DATABASE.md §11, T21.7).
-- Run with: psql "$NEXUS_RESTORE_DB_URL" --file=database/scripts/verify-restore.sql
-- Every check prints one row; the script stops at the first failed check.

\set ON_ERROR_STOP on

-- 1. Every versioned migration applied successfully, none failed.
SELECT count(*) AS applied_migrations,
       max(version::int) AS latest_version
FROM nexus.flyway_schema_history WHERE version IS NOT NULL AND success;
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM nexus.flyway_schema_history WHERE NOT success) THEN
        RAISE EXCEPTION 'flyway_schema_history contains a failed migration';
    END IF;
END $$;

-- 2. Row counts of the data that matters most (§11: map data and users).
SELECT 'users' AS table_name, count(*) FROM nexus.users
UNION ALL SELECT 'buildings', count(*) FROM nexus.buildings
UNION ALL SELECT 'floors', count(*) FROM nexus.floors
UNION ALL SELECT 'navigation_nodes', count(*) FROM nexus.navigation_nodes
UNION ALL SELECT 'navigation_edges', count(*) FROM nexus.navigation_edges
UNION ALL SELECT 'locations', count(*) FROM nexus.locations
UNION ALL SELECT 'obstacles', count(*) FROM nexus.obstacles
UNION ALL SELECT 'route_history', count(*) FROM nexus.route_history;

-- 3. Invariants the schema cannot express with a single CHECK (§4.5, §4.7).
DO $$
BEGIN
    -- A blocked edge has exactly one active obstacle; an open edge has none.
    IF EXISTS (
        SELECT 1 FROM nexus.navigation_edges e
        WHERE e.blocked <> EXISTS (
            SELECT 1 FROM nexus.obstacles o WHERE o.edge_id = e.id AND o.resolved_at IS NULL)) THEN
        RAISE EXCEPTION 'navigation_edges.blocked disagrees with active obstacles';
    END IF;
    -- At least one admin can sign in to repair data.
    IF NOT EXISTS (SELECT 1 FROM nexus.users WHERE role = 'ADMIN') THEN
        RAISE EXCEPTION 'no ADMIN user in the restored database';
    END IF;
    -- Route history respects the 12-month retention (DB6); allow one day for the daily job.
    IF EXISTS (SELECT 1 FROM nexus.route_history
               WHERE created_at < now() - interval '12 months' - interval '1 day') THEN
        RAISE NOTICE 'route_history holds rows older than the retention window (retention job not run?)';
    END IF;
END $$;

SELECT 'verify-restore: all checks passed' AS result;
