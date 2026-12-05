package com.nexus.routing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nexus.routing.model.Edge;
import com.nexus.routing.model.EdgeType;
import com.nexus.routing.model.Graph;
import com.nexus.routing.model.NavigationPreferences;
import com.nexus.routing.model.Node;
import com.nexus.routing.model.NoRouteReason;
import com.nexus.routing.model.RouteResult;
import com.nexus.routing.model.RouteStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * All-pairs property tests on the seed building design (PRD SC-2, SC-3, SC-4; IMPLEMENTATION_PLAN
 * T5.6) and the seed scenario tests T2, T3, T4, T6, T8 and T9.
 */
class SeedBuildingAllPairsTest {
    private static final double TOLERANCE = 1e-9;

    private static final NavigationPreferences DEFAULTS = NavigationPreferences.defaults();
    private static final NavigationPreferences AVOID_STAIRS = new NavigationPreferences(false, true, false);
    private static final NavigationPreferences WHEELCHAIR = new NavigationPreferences(true, false, false);
    private static final NavigationPreferences PREFER_ELEVATOR = new NavigationPreferences(false, false, true);

    private final DijkstraPathfinder dijkstra = new DijkstraPathfinder();
    private final AStarPathfinder aStar = new AStarPathfinder();
    private final CostModel costModel = new CostModel();
    private final EdgeFilter edgeFilter = new EdgeFilter();
    private final EuclideanHeuristic heuristic = new EuclideanHeuristic();

    private static Graph elevatorOutage() {
        return SeedBuildingGraph.withEdges(Map.of(
                SeedBuildingGraph.ELEVATOR_G_F1, SeedBuildingGraph::unavailable,
                SeedBuildingGraph.ELEVATOR_F1_F2, SeedBuildingGraph::unavailable));
    }

    private static Stream<Arguments> scenarios() {
        List<Arguments> scenarios = new ArrayList<>();
        Map<String, Graph> graphs = Map.of(
                "seed", SeedBuildingGraph.graph(),
                "elevator outage", elevatorOutage(),
                "west corridor blocked", SeedBuildingGraph.withEdges(
                        Map.of(SeedBuildingGraph.CORRIDOR_G_WEST, SeedBuildingGraph::blocked)));
        Map<String, NavigationPreferences> preferences = Map.of(
                "defaults", DEFAULTS,
                "avoid stairs", AVOID_STAIRS,
                "wheelchair", WHEELCHAIR,
                "prefer elevator", PREFER_ELEVATOR);
        graphs.forEach((graphName, graph) -> preferences.forEach(
                (preferenceName, preference) -> scenarios.add(
                        Arguments.of(graphName + ", " + preferenceName, graph, preference))));
        return scenarios.stream();
    }

    private static List<long[]> allPairs() {
        List<long[]> pairs = new ArrayList<>();
        for (Node source : SeedBuildingGraph.nodes()) {
            for (Node destination : SeedBuildingGraph.nodes()) {
                if (source.id() != destination.id()) {
                    pairs.add(new long[] {source.id(), destination.id()});
                }
            }
        }
        return pairs;
    }

    @Test
    void seedMatchesTheDocumentedSize() {
        Graph graph = SeedBuildingGraph.graph();
        assertTrue(SeedBuildingGraph.nodes().size() >= 20 && SeedBuildingGraph.nodes().size() <= 30);
        assertTrue(SeedBuildingGraph.LOCATION_NODES.size() >= 10);
        assertTrue(graph.edges().stream().anyMatch(edge -> !edge.bidirectional()), "needs a one-way edge (T9)");
        assertTrue(graph.edges().stream().noneMatch(Edge::blocked), "seed starts with every edge open");
        assertTrue(graph.edges().stream().allMatch(Edge::available), "seed starts with every elevator available");
        assertTrue(graph.edges().stream().filter(edge -> edge.type() == EdgeType.STAIRS)
                .noneMatch(Edge::accessible), "stairs are never accessible");
    }

    /** DATABASE.md §4.5: every edge is at least as long as the straight line between its nodes. */
    @Test
    void everyEdgeMeetsTheStraightLineRuleSoTheHeuristicIsConsistent() {
        Graph graph = SeedBuildingGraph.graph();
        for (Edge edge : graph.edges()) {
            double straightLine = heuristic.estimate(graph.node(edge.sourceNodeId()), graph.node(edge.targetNodeId()));
            assertTrue(edge.distanceMeters() + TOLERANCE >= straightLine,
                    () -> "edge " + edge.id() + " is shorter than its straight line");
        }
        for (Node destination : SeedBuildingGraph.nodes()) {
            for (Node node : SeedBuildingGraph.nodes()) {
                for (Graph.Connection connection : graph.connectionsFrom(node.id())) {
                    for (NavigationPreferences preferences : List.of(DEFAULTS, PREFER_ELEVATOR)) {
                        double here = heuristic.estimate(node, destination);
                        double viaNeighbour = costModel.cost(connection.edge(), preferences)
                                + heuristic.estimate(graph.node(connection.targetNodeId()), destination);
                        assertTrue(here <= viaNeighbour + TOLERANCE);
                    }
                }
            }
        }
    }

    /** SC-2 and path validity: both algorithms agree for every pair, preference and status. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("scenarios")
    void dijkstraAndAStarAgreeForEveryPair(String name, Graph graph, NavigationPreferences preferences) {
        for (long[] pair : allPairs()) {
            RouteResult d = dijkstra.findRoute(graph, pair[0], pair[1], preferences, true);
            RouteResult a = aStar.findRoute(graph, pair[0], pair[1], preferences, true);
            String context = name + " " + pair[0] + "→" + pair[1];

            assertEquals(d.status(), a.status(), context);
            assertEquals(d.noRouteReason(), a.noRouteReason(), context);
            if (d.status() == RouteStatus.FOUND) {
                assertEquals(effectiveCost(graph, d, preferences), effectiveCost(graph, a, preferences), TOLERANCE,
                        context);
                // SC-2 asks for identical distances, including when the stair penalty is applied.
                assertEquals(d.totalDistanceMeters(), a.totalDistanceMeters(), TOLERANCE, context);
                assertValidPath(graph, d, pair[0], pair[1], preferences, context);
                assertValidPath(graph, a, pair[0], pair[1], preferences, context);
                double admissible = heuristic.estimate(graph.node(pair[0]), graph.node(pair[1]));
                assertTrue(admissible <= effectiveCost(graph, d, preferences) + TOLERANCE, context);
            }
            assertEquals(d.exploredNodeCount(), d.searchTrace().orElseThrow().exploredNodeIds().size(), context);
            assertEquals(a.exploredNodeCount(), a.searchTrace().orElseThrow().exploredNodeIds().size(), context);
            assertDiscoveryPrecedesExploration(d, context);
            assertDiscoveryPrecedesExploration(a, context);
        }
    }

    /** SC-3: averaged over all pairs, A* explores fewer nodes than Dijkstra. */
    @Test
    void aStarExploresFewerNodesOnAverage() {
        Graph graph = SeedBuildingGraph.graph();
        long dijkstraTotal = 0;
        long aStarTotal = 0;
        for (long[] pair : allPairs()) {
            RouteResult d = dijkstra.findRoute(graph, pair[0], pair[1], DEFAULTS, false);
            RouteResult a = aStar.findRoute(graph, pair[0], pair[1], DEFAULTS, false);
            assertTrue(a.exploredNodeCount() <= d.exploredNodeCount(), pair[0] + "→" + pair[1]);
            dijkstraTotal += d.exploredNodeCount();
            aStarTotal += a.exploredNodeCount();
        }
        assertTrue(aStarTotal < dijkstraTotal, "A* explored " + aStarTotal + " vs Dijkstra " + dijkstraTotal);
    }

    /** SC-4: wheelchair routes never use stairs, inaccessible edges or unavailable elevators. */
    @Test
    void wheelchairRoutesNeverUseExcludedEdges() {
        for (Graph graph : List.of(SeedBuildingGraph.graph(), elevatorOutage())) {
            for (long[] pair : allPairs()) {
                for (PathfindingAlgorithm algorithm : List.of(dijkstra, aStar)) {
                    RouteResult result = algorithm.findRoute(graph, pair[0], pair[1], WHEELCHAIR, false);
                    for (long edgeId : result.edgeIds()) {
                        Edge edge = edge(graph, edgeId);
                        assertFalse(edge.type() == EdgeType.STAIRS, "stairs on " + pair[0] + "→" + pair[1]);
                        assertTrue(edge.accessible(), "inaccessible edge " + edgeId);
                        assertTrue(edge.available(), "unavailable elevator " + edgeId);
                    }
                }
            }
        }
    }

    @Test
    void crossFloorRouteUsesOnlyTheNeededTransitionsT2() {
        RouteResult result = aStar.findRoute(SeedBuildingGraph.graph(), SeedBuildingGraph.ENTRANCE_MAIN,
                SeedBuildingGraph.DOOR_LAB_201, WHEELCHAIR, false);

        List<Long> vertical = result.edgeIds().stream()
                .filter(id -> edge(SeedBuildingGraph.graph(), id).type() == EdgeType.ELEVATOR
                        || edge(SeedBuildingGraph.graph(), id).type() == EdgeType.STAIRS)
                .toList();
        assertEquals(List.of(SeedBuildingGraph.ELEVATOR_G_F1, SeedBuildingGraph.ELEVATOR_F1_F2), vertical);
    }

    @Test
    void blockingTheWestCorridorForcesALongerRouteT3() {
        Graph blocked = SeedBuildingGraph.withEdges(
                Map.of(SeedBuildingGraph.CORRIDOR_G_WEST, SeedBuildingGraph::blocked));
        for (PathfindingAlgorithm algorithm : List.of(dijkstra, aStar)) {
            RouteResult open = algorithm.findRoute(SeedBuildingGraph.graph(), SeedBuildingGraph.ENTRANCE_MAIN,
                    SeedBuildingGraph.DOOR_WC_G02, DEFAULTS, false);
            RouteResult detour = algorithm.findRoute(blocked, SeedBuildingGraph.ENTRANCE_MAIN,
                    SeedBuildingGraph.DOOR_WC_G02, DEFAULTS, false);

            assertTrue(open.edgeIds().contains(SeedBuildingGraph.CORRIDOR_G_WEST));
            assertEquals(RouteStatus.FOUND, detour.status());
            assertFalse(detour.edgeIds().contains(SeedBuildingGraph.CORRIDOR_G_WEST));
            assertTrue(detour.totalDistanceMeters() > open.totalDistanceMeters());
        }
    }

    @Test
    void blockingTheOnlyDoorMakesTheRestroomUnreachableT4() {
        Graph blocked = SeedBuildingGraph.withEdges(
                Map.of(SeedBuildingGraph.DOOR_WC_G02_EDGE, SeedBuildingGraph::blocked));
        for (long source : SeedBuildingGraph.LOCATION_NODES) {
            if (source == SeedBuildingGraph.DOOR_WC_G02) {
                continue;
            }
            for (PathfindingAlgorithm algorithm : List.of(dijkstra, aStar)) {
                RouteResult result = algorithm.findRoute(blocked, source, SeedBuildingGraph.DOOR_WC_G02, DEFAULTS,
                        false);
                assertEquals(NoRouteReason.UNREACHABLE, result.noRouteReason().orElseThrow());
            }
        }
    }

    @Test
    void elevatorOutageUsesStairsOrReportsNoAccessibleRouteT6T8() {
        Graph outage = elevatorOutage();
        for (PathfindingAlgorithm algorithm : List.of(dijkstra, aStar)) {
            RouteResult walking = algorithm.findRoute(outage, SeedBuildingGraph.ENTRANCE_MAIN,
                    SeedBuildingGraph.DOOR_LAB_201, DEFAULTS, false);
            RouteResult wheelchair = algorithm.findRoute(outage, SeedBuildingGraph.ENTRANCE_MAIN,
                    SeedBuildingGraph.DOOR_LAB_201, WHEELCHAIR, false);
            RouteResult noStairs = algorithm.findRoute(outage, SeedBuildingGraph.ENTRANCE_MAIN,
                    SeedBuildingGraph.DOOR_LAB_201, AVOID_STAIRS, false);

            assertEquals(RouteStatus.FOUND, walking.status());
            assertTrue(walking.edgeIds().containsAll(List.of(501L, 502L)), "uses stairs A to Floor 2");
            assertEquals(NoRouteReason.NO_ACCESSIBLE_ROUTE, wheelchair.noRouteReason().orElseThrow());
            assertEquals(RouteStatus.NO_ROUTE, noStairs.status());
        }
    }

    @Test
    void oneWayTurnstileIsOnlyUsedEastboundT9() {
        for (PathfindingAlgorithm algorithm : List.of(dijkstra, aStar)) {
            RouteResult eastbound = algorithm.findRoute(SeedBuildingGraph.graph(), SeedBuildingGraph.JCT_G_02,
                    SeedBuildingGraph.ENTRANCE_EAST, DEFAULTS, false);
            RouteResult westbound = algorithm.findRoute(SeedBuildingGraph.graph(), SeedBuildingGraph.ENTRANCE_EAST,
                    SeedBuildingGraph.JCT_G_02, DEFAULTS, false);

            assertTrue(eastbound.edgeIds().contains(SeedBuildingGraph.CORRIDOR_G_EAST));
            assertEquals(RouteStatus.FOUND, westbound.status());
            assertFalse(westbound.edgeIds().contains(SeedBuildingGraph.CORRIDOR_G_EAST));
        }
    }

    private void assertValidPath(Graph graph, RouteResult result, long source, long destination,
            NavigationPreferences preferences, String context) {
        List<Long> nodeIds = result.nodeIds();
        assertEquals(source, nodeIds.getFirst(), context);
        assertEquals(destination, nodeIds.getLast(), context);
        assertEquals(nodeIds.size() - 1, result.edgeIds().size(), context);
        double distance = 0;
        for (int index = 0; index < result.edgeIds().size(); index++) {
            long from = nodeIds.get(index);
            long to = nodeIds.get(index + 1);
            long edgeId = result.edgeIds().get(index);
            Graph.Connection connection = graph.connectionsFrom(from).stream()
                    .filter(c -> c.edge().id() == edgeId && c.targetNodeId() == to)
                    .findFirst()
                    .orElseThrow(() -> new AssertionError(context + ": edge " + edgeId + " does not lead " + from
                            + "→" + to));
            assertTrue(edgeFilter.allows(connection.edge(), preferences), context + ": filtered edge " + edgeId);
            distance += connection.edge().distanceMeters();
        }
        assertEquals(distance, result.totalDistanceMeters(), TOLERANCE, context);
    }

    /** Every explored node was discovered first, by an earlier explored node; no repeats. */
    private static void assertDiscoveryPrecedesExploration(RouteResult result, String context) {
        var trace = result.searchTrace().orElseThrow();
        java.util.Map<Long, Integer> stepByNode = new java.util.HashMap<>();
        for (var discovery : trace.discoveredNodes()) {
            assertTrue(stepByNode.put(discovery.nodeId(), discovery.step()) == null, context + " repeat");
            assertTrue(discovery.step() <= trace.exploredNodeIds().size(), context);
        }
        for (int index = 0; index < trace.exploredNodeIds().size(); index++) {
            Integer step = stepByNode.get(trace.exploredNodeIds().get(index));
            assertTrue(step != null && step <= index, context + " explored before discovered");
        }
    }

    private double effectiveCost(Graph graph, RouteResult result, NavigationPreferences preferences) {
        return result.edgeIds().stream().mapToDouble(id -> costModel.cost(edge(graph, id), preferences)).sum();
    }

    private static Edge edge(Graph graph, long edgeId) {
        return graph.edges().stream().filter(edge -> edge.id() == edgeId).findFirst().orElseThrow();
    }
}
