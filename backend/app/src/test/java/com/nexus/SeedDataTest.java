package com.nexus;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexus.common.error.FieldError;
import com.nexus.graph.GraphRules;
import com.nexus.graph.GraphRules.NodeGeometry;
import com.nexus.graph.NodeType;
import com.nexus.routing.model.EdgeType;
import com.nexus.support.IntegrationTest;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.ConnectionCallback;

/**
 * IMPLEMENTATION_PLAN T5.5 / DATABASE.md §10.3–§10.4: the sample-building seed loads, re-running it
 * is a no-op, and every seeded node, edge and location passes the same graph rules the admin API
 * enforces.
 */
class SeedDataTest extends IntegrationTest {

    private static final String SEED_SCRIPT = "db/seed/R__sample_building.sql";

    @Autowired
    private Flyway flyway;

    @Test
    void seedLoadsTheDocumentedContentsWithoutUsers() throws IOException {
        long building = seedBuildingId();
        assertThat(building).isPositive();
        assertThat(count("select count(*) from nexus.floors where building_id = ?", building)).isEqualTo(3);
        assertThat(count("select count(*) from nexus.navigation_nodes where building_id = ? and type = 'ENTRANCE' "
                + "and selectable", building)).isEqualTo(2);
        assertThat(count("select count(*) from nexus.navigation_nodes where building_id = ? and type = 'ELEVATOR'",
                building)).isEqualTo(3);
        assertThat(count("select count(*) from nexus.locations l join nexus.floors f on f.id = l.floor_id "
                + "where f.building_id = ?", building)).isGreaterThanOrEqualTo(10);
        assertThat(count("select count(*) from nexus.locations l join nexus.floors f on f.id = l.floor_id "
                + "where f.building_id = ? and l.type = 'RESTROOM'", building)).isGreaterThanOrEqualTo(2);
        assertThat(count("select count(*) from nexus.locations l join nexus.floors f on f.id = l.floor_id "
                + "where f.building_id = ? and l.type = 'LAB'", building)).isGreaterThanOrEqualTo(2);
        assertThat(count("select count(*) from nexus.navigation_edges where building_id = ? and not bidirectional",
                building)).isGreaterThanOrEqualTo(1);
        // The seed itself creates no accounts; only the bootstrap does (DATABASE.md §10.4). Other tests
        // register users in the shared database, so check the script rather than the table.
        assertThat(seedScript().toLowerCase()).doesNotContainPattern("insert\\s+into\\s+(nexus\\.)?users\\b");
    }

    @Test
    void rerunningFlywayAndTheSeedScriptChangesNothing() throws IOException {
        Map<String, Long> before = tableCounts();

        assertThat(flyway.migrate().migrationsExecuted).as("Flyway re-run executes no migration").isZero();
        runSeedScriptAgain();

        assertThat(tableCounts()).isEqualTo(before);
        assertThat(count("select count(*) from nexus.buildings where lower(name) = lower('NEXUS Demo Block')"))
                .isEqualTo(1);
    }

    @Test
    void everySeededNodeEdgeAndLocationPassesTheGraphRules() {
        long building = seedBuildingId();
        Map<Long, NodeGeometry> nodes = new HashMap<>();
        List<String> violations = new ArrayList<>();

        jdbcTemplate.query("select n.id, n.floor_id, n.type, n.x_m, n.y_m, f.elevation_m, f.width_m, f.depth_m, n.code "
                        + "from nexus.navigation_nodes n join nexus.floors f on f.id = n.floor_id "
                        + "where n.building_id = ?",
                rs -> {
                    nodes.put(rs.getLong("id"), new NodeGeometry(rs.getLong("id"), building, rs.getLong("floor_id"),
                            NodeType.valueOf(rs.getString("type")), rs.getDouble("x_m"), rs.getDouble("y_m"),
                            rs.getDouble("elevation_m")));
                    report(violations, "node " + rs.getString("code"), GraphRules.checkNodeInsideFloor(
                            rs.getBigDecimal("x_m"), rs.getBigDecimal("y_m"),
                            rs.getBigDecimal("width_m"), rs.getBigDecimal("depth_m")));
                },
                building);

        jdbcTemplate.query("select id, source_node_id, target_node_id, type, distance_m, accessible, label "
                        + "from nexus.navigation_edges where building_id = ?",
                rs -> {
                    NodeGeometry source = nodes.get(rs.getLong("source_node_id"));
                    NodeGeometry target = nodes.get(rs.getLong("target_node_id"));
                    report(violations, "edge " + rs.getString("label"), GraphRules.checkEdge(
                            EdgeType.valueOf(rs.getString("type")), source, target,
                            rs.getBigDecimal("distance_m"), rs.getBoolean("accessible")));
                },
                building);

        jdbcTemplate.query("select l.name, l.rect_x_m, l.rect_y_m, l.rect_width_m, l.rect_depth_m, "
                        + "f.width_m, f.depth_m, n.floor_id as node_floor, l.floor_id "
                        + "from nexus.locations l join nexus.floors f on f.id = l.floor_id "
                        + "join nexus.navigation_nodes n on n.id = l.node_id where f.building_id = ?",
                rs -> {
                    String what = "location " + rs.getString("name");
                    report(violations, what, GraphRules.checkRectInsideFloor(rs.getBigDecimal("rect_x_m"),
                            rs.getBigDecimal("rect_y_m"), rs.getBigDecimal("rect_width_m"),
                            rs.getBigDecimal("rect_depth_m"), rs.getBigDecimal("width_m"), rs.getBigDecimal("depth_m")));
                    if (rs.getLong("node_floor") != rs.getLong("floor_id")) {
                        violations.add(what + ": routing node is on another floor");
                    }
                },
                building);

        assertThat(nodes).hasSizeBetween(20, 30);
        assertThat(violations).as("graph rule violations in the seed").isEmpty();
    }

    @Test
    void seedFloorsHaveTheDocumentedLevelsAndElevations() {
        List<Map<String, Object>> floors = jdbcTemplate.queryForList(
                "select level, short_label, elevation_m from nexus.floors where building_id = ? order by level",
                seedBuildingId());

        assertThat(floors).extracting(row -> ((Number) row.get("level")).intValue()).containsExactly(0, 1, 2);
        assertThat(floors).extracting(row -> row.get("short_label")).containsExactly("G", "1", "2");
        assertThat(floors).extracting(row -> ((BigDecimal) row.get("elevation_m")).stripTrailingZeros())
                .containsExactly(BigDecimal.ZERO, new BigDecimal("4"), new BigDecimal("8"));
    }

    private static void report(List<String> violations, String what, List<FieldError> errors) {
        errors.forEach(error -> violations.add(what + ": " + error.field() + " " + error.message()));
    }

    /** Runs the seed SQL directly, bypassing Flyway's checksum, to prove its own existence guard. */
    private void runSeedScriptAgain() throws IOException {
        String sql = seedScript();
        jdbcTemplate.execute((ConnectionCallback<Void>) connection -> {
            try (Statement statement = connection.createStatement()) {
                String previous;
                try (var rs = statement.executeQuery("show search_path")) {
                    rs.next();
                    previous = rs.getString(1);
                }
                statement.execute("set search_path to nexus");
                try {
                    statement.execute(sql);
                } finally {
                    statement.execute("set search_path to " + previous);
                }
            }
            return null;
        });
    }

    private static String seedScript() throws IOException {
        try (InputStream in = new ClassPathResource(SEED_SCRIPT).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private Map<String, Long> tableCounts() {
        Map<String, Long> counts = new HashMap<>();
        for (String table : List.of("buildings", "floors", "navigation_nodes", "navigation_edges", "locations",
                "obstacles")) {
            counts.put(table, count("select count(*) from nexus." + table));
        }
        return counts;
    }

    private long count(String sql, Object... args) {
        Long value = jdbcTemplate.queryForObject(sql, Long.class, args);
        return value == null ? 0 : value;
    }
}
