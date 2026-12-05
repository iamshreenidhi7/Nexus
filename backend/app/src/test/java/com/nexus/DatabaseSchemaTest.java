package com.nexus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.nexus.support.IntegrationTest;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Guards the named physical database contract in DATABASE.md. Keep these lists in sync whenever a
 * reviewed migration adds or removes a documented constraint or non-constraint index.
 */
class DatabaseSchemaTest extends IntegrationTest {

    private static final Set<String> REQUIRED_CONSTRAINTS = Set.of(
            "users_pk", "users_name_not_blank_ck", "users_email_format_ck", "users_role_ck",
            "users_password_hash_ck", "buildings_pk", "buildings_name_not_blank_ck", "floors_pk",
            "floors_building_fk", "floors_building_level_uq", "floors_building_label_uq",
            "floors_id_building_uq", "floors_level_ck", "floors_size_ck", "floors_name_not_blank_ck",
            "floors_short_label_not_blank_ck", "navigation_nodes_pk", "nodes_floor_fk",
            "nodes_building_code_uq", "nodes_id_building_uq", "nodes_id_floor_uq", "nodes_type_ck",
            "nodes_code_format_ck", "nodes_coords_ck", "navigation_edges_pk", "edges_source_fk",
            "edges_target_fk", "edges_no_self_loop_ck", "edges_distance_ck", "edges_type_ck",
            "edges_stairs_inaccessible_ck", "edges_available_only_elevator_ck", "locations_pk",
            "locations_floor_fk", "locations_node_fk", "locations_type_ck", "locations_rect_ck",
            "locations_floor_room_code_uq", "locations_name_not_blank_ck", "obstacles_pk",
            "obstacles_edge_fk", "obstacles_created_by_fk", "obstacles_resolved_by_fk",
            "obstacles_resolved_order_ck", "obstacles_resolver_ck", "route_history_pk",
            "history_building_fk", "history_user_fk", "history_algorithm_ck", "history_path_ck",
            "history_values_ck");

    private static final Set<String> REQUIRED_INDEXES = Set.of(
            "users_email_lower_uq", "buildings_name_lower_uq", "nodes_floor_idx", "edges_pair_uq",
            "edges_source_idx", "edges_target_idx", "locations_floor_id_idx", "locations_node_idx",
            "obstacles_one_active_uq", "obstacles_edge_idx", "history_created_at_idx");

    @Test
    void appliesEveryVersionedMigrationToTheEmptyDatabase() {
        List<String> versions = jdbcTemplate.queryForList(
                "select version from nexus.flyway_schema_history where success and version is not null "
                        + "order by installed_rank",
                String.class);

        assertThat(versions).containsExactly("1", "2", "3", "4", "5", "6", "7");
    }

    @Test
    void containsEveryNamedConstraintAndIndexDocumentedForTheSchema() {
        Set<String> constraints = new HashSet<>(jdbcTemplate.queryForList(
                "select conname from pg_constraint c join pg_namespace n on n.oid = c.connamespace "
                        + "where n.nspname = 'nexus'",
                String.class));
        Set<String> indexes = new HashSet<>(jdbcTemplate.queryForList(
                "select indexname from pg_indexes where schemaname = 'nexus'", String.class));

        assertThat(constraints).containsAll(REQUIRED_CONSTRAINTS);
        assertThat(indexes).containsAll(REQUIRED_INDEXES);
    }

    /**
     * DATABASE.md §8.2 (DB2): the runtime role gets DML only, history is append-only and obstacles
     * are never deleted directly. Skipped against an external test database without {@code nexus_app}.
     */
    @Test
    void runtimeRoleHasOnlyTheDocumentedPrivileges() {
        Boolean roleExists = jdbcTemplate.queryForObject(
                "select exists (select 1 from pg_roles where rolname = 'nexus_app')", Boolean.class);
        assumeTrue(Boolean.TRUE.equals(roleExists), "nexus_app role not present in this database");

        assertThat(privilege("schema", "nexus", "USAGE")).isTrue();
        assertThat(privilege("schema", "nexus", "CREATE")).as("no DDL for the runtime role").isFalse();
        for (String table : TABLES) {
            assertThat(privilege("table", "nexus." + table, "SELECT")).as(table + " SELECT").isTrue();
            assertThat(privilege("table", "nexus." + table, "INSERT")).as(table + " INSERT").isTrue();
            assertThat(privilege("table", "nexus." + table, "TRUNCATE")).as(table + " TRUNCATE").isFalse();
            assertThat(privilege("table", "nexus." + table, "UPDATE"))
                    .as(table + " UPDATE").isEqualTo(!table.equals("route_history"));
            assertThat(privilege("table", "nexus." + table, "DELETE"))
                    .as(table + " DELETE").isEqualTo(!table.equals("obstacles"));
        }
        assertThat(privilege("table", "nexus.flyway_schema_history", "INSERT"))
                .as("runtime role cannot rewrite migration history").isFalse();
    }

    private static final List<String> TABLES = List.of("users", "buildings", "floors", "navigation_nodes",
            "navigation_edges", "locations", "obstacles", "route_history");

    private boolean privilege(String kind, String object, String privilege) {
        String function = kind.equals("schema") ? "has_schema_privilege" : "has_table_privilege";
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject(
                "select " + function + "('nexus_app', ?, ?)", Boolean.class, object, privilege));
    }
}
