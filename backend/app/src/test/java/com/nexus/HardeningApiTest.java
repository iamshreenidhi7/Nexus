package com.nexus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexus.support.IntegrationTest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.RequestBuilder;

/** IMPLEMENTATION_PLAN T20.2 (security headers) and T20.7 (NFR-PERF-01, NFR-PERF-04). */
class HardeningApiTest extends IntegrationTest {

    private static final int GRID_COLUMNS = 40;
    private static final int GRID_ROWS = 25;
    private static final int TIMED_RUNS = 7;

    @Test
    void apiResponsesForbidLoadingAndFraming() throws Exception {
        mockMvc.perform(get("/api/buildings"))
                .andExpect(header().string("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"));
    }

    /** NFR-PERF-01: under 200 ms server-side for a 1,000-node graph, graph loading included. */
    @Test
    void routeOnThousandNodeGraphIsUnderTwoHundredMilliseconds() throws Exception {
        long buildingId = createGridBuilding();
        long from = nodeIdIn(buildingId, "G_0_0");
        long to = nodeIdIn(buildingId, "G_" + (GRID_ROWS - 1) + "_" + (GRID_COLUMNS - 1));
        RequestBuilder route = write(post("/api/navigation/route"), "{\"buildingId\":" + buildingId
                + ",\"sourceNodeId\":" + from + ",\"destinationNodeId\":" + to + "}");

        mockMvc.perform(route).andExpect(jsonPath("$.status").value("FOUND"));
        assertThat(medianMillis(route)).isLessThan(200);
    }

    /** NFR-PERF-04 (server share): search well under the 500 ms budget. */
    @Test
    void searchIsFast() throws Exception {
        RequestBuilder search = get("/api/locations/search")
                .param("buildingId", Long.toString(seedBuildingId())).param("q", "lab");
        mockMvc.perform(search).andExpect(status().isOk());
        assertThat(medianMillis(search)).isLessThan(250);
    }

    private long medianMillis(RequestBuilder request) throws Exception {
        long[] millis = new long[TIMED_RUNS];
        for (int run = 0; run < TIMED_RUNS; run++) {
            long started = System.nanoTime();
            mockMvc.perform(request).andExpect(status().isOk());
            millis[run] = (System.nanoTime() - started) / 1_000_000;
        }
        Arrays.sort(millis);
        return millis[TIMED_RUNS / 2];
    }

    /** A 25 × 40 grid of nodes 2 m apart on one floor, with corridors to each neighbour. */
    private long createGridBuilding() {
        String name = "Perf Grid " + System.nanoTime();
        Long buildingId = jdbcTemplate.queryForObject(
                "insert into nexus.buildings (name) values (?) returning id", Long.class, name);
        Long floorId = jdbcTemplate.queryForObject("insert into nexus.floors (building_id, level, name, short_label, "
                + "elevation_m, width_m, depth_m) values (?, 0, 'Ground', 'G', 0, 100, 100) returning id",
                Long.class, buildingId);
        List<Object[]> nodes = new ArrayList<>();
        for (int row = 0; row < GRID_ROWS; row++) {
            for (int column = 0; column < GRID_COLUMNS; column++) {
                boolean corner = (row == 0 && column == 0) || (row == GRID_ROWS - 1 && column == GRID_COLUMNS - 1);
                nodes.add(new Object[] {buildingId, floorId, "G_" + row + "_" + column, corner ? "ENTRANCE" : "JUNCTION",
                        column * 2, row * 2, corner});
            }
        }
        jdbcTemplate.batchUpdate("insert into nexus.navigation_nodes (building_id, floor_id, code, type, x_m, y_m, "
                + "selectable) values (?, ?, ?, ?, ?, ?, ?)", nodes);
        List<Object[]> edges = new ArrayList<>();
        for (int row = 0; row < GRID_ROWS; row++) {
            for (int column = 0; column < GRID_COLUMNS; column++) {
                String code = "G_" + row + "_" + column;
                if (column + 1 < GRID_COLUMNS) {
                    edges.add(new Object[] {buildingId, buildingId, code, buildingId, "G_" + row + "_" + (column + 1)});
                }
                if (row + 1 < GRID_ROWS) {
                    edges.add(new Object[] {buildingId, buildingId, code, buildingId, "G_" + (row + 1) + "_" + column});
                }
            }
        }
        jdbcTemplate.batchUpdate("insert into nexus.navigation_edges (building_id, source_node_id, target_node_id, "
                + "type, distance_m) values (?, (select id from nexus.navigation_nodes where building_id = ? and code = ?), "
                + "(select id from nexus.navigation_nodes where building_id = ? and code = ?), 'CORRIDOR', 2.00)", edges);
        assertThat(jdbcTemplate.queryForObject("select count(*) from nexus.navigation_nodes where building_id = ?",
                Integer.class, buildingId)).isEqualTo(GRID_ROWS * GRID_COLUMNS);
        return buildingId;
    }

    private long nodeIdIn(long buildingId, String code) {
        Long id = jdbcTemplate.queryForObject(
                "select id from nexus.navigation_nodes where building_id = ? and code = ?", Long.class, buildingId, code);
        return id == null ? -1 : id;
    }
}
