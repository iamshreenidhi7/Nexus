package com.nexus.graph;

import com.nexus.routing.model.Edge;
import com.nexus.routing.model.EdgeType;
import com.nexus.routing.model.Graph;
import com.nexus.routing.model.Node;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Builds the immutable routing-engine {@link Graph} for one building per request from two
 * projection queries (ARCHITECTURE §5.3, PRD D12 a). This is the only place {@code NUMERIC} metres
 * become the engine's {@code double}s.
 *
 * <p>Plain JDBC row mapping keeps loading a 1,000-node graph well inside NFR-PERF-01's 200 ms;
 * entity or proxy-based projections cost over 100 ms at that size.
 */
@Service
public class GraphLoader {

    private static final String NODES = "select n.id, n.x_m, n.y_m, f.elevation_m "
            + "from nexus.navigation_nodes n join nexus.floors f on f.id = n.floor_id where n.building_id = ?";
    private static final String EDGES = "select id, source_node_id, target_node_id, type, distance_m, bidirectional, "
            + "accessible, blocked, available from nexus.navigation_edges where building_id = ?";

    private final JdbcTemplate jdbcTemplate;

    public GraphLoader(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(readOnly = true)
    public Graph load(long buildingId) {
        List<Node> nodes = jdbcTemplate.query(NODES, (row, index) -> new Node(row.getLong(1), row.getDouble(2),
                row.getDouble(3), row.getDouble(4)), buildingId);
        List<Edge> edges = jdbcTemplate.query(EDGES, (row, index) -> new Edge(row.getLong(1), row.getLong(2),
                row.getLong(3), EdgeType.valueOf(row.getString(4)), row.getDouble(5), row.getBoolean(6),
                row.getBoolean(7), row.getBoolean(8), row.getBoolean(9)), buildingId);
        return new Graph(nodes, edges);
    }
}
