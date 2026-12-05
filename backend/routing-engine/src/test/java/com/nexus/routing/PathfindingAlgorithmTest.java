package com.nexus.routing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nexus.routing.model.EdgeType;
import com.nexus.routing.model.Graph;
import com.nexus.routing.model.NavigationPreferences;
import com.nexus.routing.model.NoRouteReason;
import com.nexus.routing.model.RouteStatus;
import com.nexus.routing.model.SearchTrace;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.api.Test;

class PathfindingAlgorithmTest {
    private static Stream<PathfindingAlgorithm> algorithms() {
        return Stream.of(new DijkstraPathfinder(), new AStarPathfinder());
    }

    @ParameterizedTest
    @MethodSource("algorithms")
    void returnsTheShortestSameFloorRoute(PathfindingAlgorithm algorithm) {
        Graph graph = new TestGraphBuilder()
                .node(1, 0, 0, 0).node(2, 3, 0, 0).node(3, 6, 0, 0)
                .edge(10, 1, 2, EdgeType.CORRIDOR, 3)
                .edge(11, 2, 3, EdgeType.CORRIDOR, 3)
                .edge(12, 1, 3, EdgeType.CORRIDOR, 10)
                .build();

        var result = algorithm.findRoute(graph, 1, 3, NavigationPreferences.defaults(), true);

        assertEquals(RouteStatus.FOUND, result.status());
        assertEquals(List.of(1L, 2L, 3L), result.nodeIds());
        assertEquals(List.of(10L, 11L), result.edgeIds());
        assertEquals(6, result.totalDistanceMeters());
        assertEquals(List.of(1L, 2L, 3L), result.searchTrace().orElseThrow().exploredNodeIds());
    }

    @ParameterizedTest
    @MethodSource("algorithms")
    void crossesFloorsUsingTheRequiredStairConnection(PathfindingAlgorithm algorithm) {
        Graph graph = new TestGraphBuilder()
                .node(1, 0, 0, 0).node(2, 3, 0, 0).node(3, 3, 0, 4).node(4, 6, 0, 4)
                .edge(10, 1, 2, EdgeType.CORRIDOR, 3)
                .edge(11, 2, 3, EdgeType.STAIRS, 4.5)
                .edge(12, 3, 4, EdgeType.CORRIDOR, 3)
                .build();

        var result = algorithm.findRoute(graph, 1, 4, NavigationPreferences.defaults(), false);

        assertEquals(List.of(10L, 11L, 12L), result.edgeIds());
    }

    @ParameterizedTest
    @MethodSource("algorithms")
    void skipsBlockedEdgesAndUsesTheNextShortestRoute(PathfindingAlgorithm algorithm) {
        Graph graph = new TestGraphBuilder()
                .node(1, 0, 0, 0).node(2, 1, 0, 0).node(3, 0, 2, 0).node(4, 2, 0, 0)
                .edge(10, 1, 2, EdgeType.CORRIDOR, 1, true, true, true, true)
                .edge(11, 2, 4, EdgeType.CORRIDOR, 1)
                .edge(12, 1, 3, EdgeType.CORRIDOR, 2)
                .edge(13, 3, 4, EdgeType.CORRIDOR, 2)
                .build();

        var result = algorithm.findRoute(graph, 1, 4, NavigationPreferences.defaults(), false);

        assertEquals(List.of(12L, 13L), result.edgeIds());
        assertEquals(4, result.totalDistanceMeters());
    }

    @ParameterizedTest
    @MethodSource("algorithms")
    void reportsUnreachableWhenBlockageDisconnectsDestination(PathfindingAlgorithm algorithm) {
        Graph graph = new TestGraphBuilder()
                .node(1, 0, 0, 0).node(2, 2, 0, 0)
                .edge(10, 1, 2, EdgeType.CORRIDOR, 2, true, true, true, true)
                .build();

        var result = algorithm.findRoute(graph, 1, 2, NavigationPreferences.defaults(), false);

        assertEquals(RouteStatus.NO_ROUTE, result.status());
        assertEquals(NoRouteReason.UNREACHABLE, result.noRouteReason().orElseThrow());
    }

    @ParameterizedTest
    @MethodSource("algorithms")
    void wheelchairRouteExcludesStairsAndInaccessibleEdges(PathfindingAlgorithm algorithm) {
        Graph graph = new TestGraphBuilder()
                .node(1, 0, 0, 0).node(2, 2, 0, 0).node(3, 0, 3, 0).node(4, 4, 0, 0)
                .edge(10, 1, 2, EdgeType.STAIRS, 2)
                .edge(11, 2, 4, EdgeType.CORRIDOR, 2)
                .edge(12, 1, 3, EdgeType.CORRIDOR, 3, true, false, false, true)
                .edge(13, 3, 4, EdgeType.CORRIDOR, 3)
                .edge(14, 1, 4, EdgeType.CORRIDOR, 8)
                .build();

        var result = algorithm.findRoute(graph, 1, 4, new NavigationPreferences(true, false, false), false);

        assertEquals(List.of(14L), result.edgeIds());
    }

    @ParameterizedTest
    @MethodSource("algorithms")
    void reportsNoAccessibleRouteWhenOnlyStairsConnectFloors(PathfindingAlgorithm algorithm) {
        Graph graph = new TestGraphBuilder()
                .node(1, 0, 0, 0).node(2, 0, 0, 4)
                .edge(10, 1, 2, EdgeType.STAIRS, 4.5)
                .build();

        var result = algorithm.findRoute(graph, 1, 2, new NavigationPreferences(true, false, false), false);

        assertEquals(NoRouteReason.NO_ACCESSIBLE_ROUTE, result.noRouteReason().orElseThrow());
    }

    @ParameterizedTest
    @MethodSource("algorithms")
    void avoidStairsDoesNotExcludeOtherInaccessibleEdges(PathfindingAlgorithm algorithm) {
        Graph graph = new TestGraphBuilder()
                .node(1, 0, 0, 0).node(2, 2, 0, 0).node(3, 3, 0, 0)
                .edge(10, 1, 2, EdgeType.STAIRS, 2)
                .edge(11, 1, 3, EdgeType.CORRIDOR, 3, true, false, false, true)
                .build();

        var result = algorithm.findRoute(graph, 1, 3, new NavigationPreferences(false, true, false), false);

        assertEquals(List.of(11L), result.edgeIds());
    }

    @ParameterizedTest
    @MethodSource("algorithms")
    void excludesUnavailableElevators(PathfindingAlgorithm algorithm) {
        Graph graph = new TestGraphBuilder()
                .node(1, 0, 0, 0).node(2, 0, 0, 4).node(3, 3, 0, 0).node(4, 3, 0, 4)
                .edge(10, 1, 2, EdgeType.ELEVATOR, 4.5, true, true, false, false)
                .edge(11, 1, 3, EdgeType.CORRIDOR, 3)
                .edge(12, 3, 4, EdgeType.STAIRS, 4.5)
                .edge(13, 4, 2, EdgeType.CORRIDOR, 3)
                .build();

        var normal = algorithm.findRoute(graph, 1, 2, NavigationPreferences.defaults(), false);
        var wheelchair = algorithm.findRoute(graph, 1, 2, new NavigationPreferences(true, false, false), false);

        assertEquals(List.of(11L, 12L, 13L), normal.edgeIds());
        assertEquals(NoRouteReason.NO_ACCESSIBLE_ROUTE, wheelchair.noRouteReason().orElseThrow());
    }

    @ParameterizedTest
    @MethodSource("algorithms")
    void respectsOneWayEdges(PathfindingAlgorithm algorithm) {
        Graph graph = new TestGraphBuilder()
                .node(1, 0, 0, 0).node(2, 2, 0, 0)
                .edge(10, 1, 2, EdgeType.CORRIDOR, 2, false, true, false, true)
                .build();

        assertEquals(RouteStatus.FOUND, algorithm.findRoute(graph, 1, 2, NavigationPreferences.defaults(), false).status());
        assertEquals(RouteStatus.NO_ROUTE, algorithm.findRoute(graph, 2, 1, NavigationPreferences.defaults(), false).status());
    }

    @ParameterizedTest
    @MethodSource("algorithms")
    void returnsZeroLengthPathForSameNode(PathfindingAlgorithm algorithm) {
        Graph graph = new TestGraphBuilder().node(1, 0, 0, 0).build();

        var result = algorithm.findRoute(graph, 1, 1, NavigationPreferences.defaults(), false);

        assertEquals(List.of(1L), result.nodeIds());
        assertEquals(0, result.totalDistanceMeters());
    }

    @ParameterizedTest
    @MethodSource("algorithms")
    void rejectsUnknownNodes(PathfindingAlgorithm algorithm) {
        Graph graph = new TestGraphBuilder().node(1, 0, 0, 0).build();

        assertThrows(IllegalArgumentException.class,
                () -> algorithm.findRoute(graph, 1, 2, NavigationPreferences.defaults(), false));
    }

    /** PRD D4: the stair penalty steers towards a slightly longer elevator route. */
    @ParameterizedTest
    @MethodSource("algorithms")
    void preferElevatorChoosesTheElevatorWhenWithinTheStairPenalty(PathfindingAlgorithm algorithm) {
        Graph graph = new TestGraphBuilder()
                .node(1, 0, 0, 0).node(2, 0, 0, 4).node(3, 5, 0, 0).node(4, 5, 0, 4)
                .edge(10, 1, 2, EdgeType.STAIRS, 6)
                .edge(11, 1, 3, EdgeType.CORRIDOR, 5)
                .edge(12, 3, 4, EdgeType.ELEVATOR, 4)
                .edge(13, 4, 2, EdgeType.CORRIDOR, 5)
                .build();

        var normal = algorithm.findRoute(graph, 1, 2, NavigationPreferences.defaults(), false);
        var preferElevator = algorithm.findRoute(graph, 1, 2, new NavigationPreferences(false, false, true), false);

        assertEquals(List.of(10L), normal.edgeIds());
        assertEquals(List.of(11L, 12L, 13L), preferElevator.edgeIds());
        assertEquals(14, preferElevator.totalDistanceMeters(), "reports walked distance, not penalised cost");
    }

    @ParameterizedTest
    @MethodSource("algorithms")
    void preferElevatorStillUsesStairsWhenTheElevatorIsFarLonger(PathfindingAlgorithm algorithm) {
        Graph graph = new TestGraphBuilder()
                .node(1, 0, 0, 0).node(2, 0, 0, 4).node(3, 20, 0, 0).node(4, 20, 0, 4)
                .edge(10, 1, 2, EdgeType.STAIRS, 6)
                .edge(11, 1, 3, EdgeType.CORRIDOR, 20)
                .edge(12, 3, 4, EdgeType.ELEVATOR, 4)
                .edge(13, 4, 2, EdgeType.CORRIDOR, 20)
                .build();

        var result = algorithm.findRoute(graph, 1, 2, new NavigationPreferences(false, false, true), false);

        assertEquals(List.of(10L), result.edgeIds());
        assertEquals(6, result.totalDistanceMeters());
    }

    /** DESIGN.md §9.7 frontier: when each node was first reached, by explored-node count. */
    @ParameterizedTest
    @MethodSource("algorithms")
    void recordsWhenEachNodeIsFirstDiscovered(PathfindingAlgorithm algorithm) {
        Graph graph = new TestGraphBuilder()
                .node(1, 0, 0, 0).node(2, 3, 0, 0).node(3, 6, 0, 0).node(4, 3, 4, 0)
                .edge(10, 1, 2, EdgeType.CORRIDOR, 3)
                .edge(11, 2, 3, EdgeType.CORRIDOR, 3)
                .edge(12, 1, 4, EdgeType.CORRIDOR, 8)
                .build();

        var trace = algorithm.findRoute(graph, 1, 3, NavigationPreferences.defaults(), true)
                .searchTrace().orElseThrow();

        assertEquals(List.of(1L, 2L, 3L), trace.exploredNodeIds());
        assertEquals(List.of(new SearchTrace.Discovery(1, 0), new SearchTrace.Discovery(2, 1),
                new SearchTrace.Discovery(4, 1), new SearchTrace.Discovery(3, 2)), trace.discoveredNodes());
    }

    @Test
    void sameNodeTraceDiscoversOnlyTheSource() {
        Graph graph = new TestGraphBuilder().node(1, 0, 0, 0).build();
        var trace = new DijkstraPathfinder().findRoute(graph, 1, 1, NavigationPreferences.defaults(), true)
                .searchTrace().orElseThrow();
        assertEquals(List.of(new SearchTrace.Discovery(1, 0)), trace.discoveredNodes());
        assertThrows(IllegalArgumentException.class, () -> new SearchTrace.Discovery(1, -1));
    }

    @Test
    void wheelchairModeAlwaysAvoidsStairs() {
        assertTrue(new NavigationPreferences(true, false, false).avoidsStairs());
        assertFalse(NavigationPreferences.defaults().avoidsStairs());
    }

    @Test
    void graphRejectsDuplicateNodesAndDanglingEdges() {
        assertThrows(IllegalArgumentException.class,
                () -> new TestGraphBuilder().node(1, 0, 0, 0).node(1, 1, 0, 0).build());
        assertThrows(IllegalArgumentException.class,
                () -> new TestGraphBuilder().node(1, 0, 0, 0).edge(10, 1, 2, EdgeType.CORRIDOR, 1).build());
    }

    @Test
    void astarAndDijkstraReturnTheSameDistanceAndAStarUsesAdmissibleHeuristic() {
        Graph graph = new TestGraphBuilder()
                .node(1, 0, 0, 0).node(2, 3, 0, 0).node(3, 6, 0, 0).node(4, 3, 4, 0)
                .edge(10, 1, 2, EdgeType.CORRIDOR, 3)
                .edge(11, 2, 3, EdgeType.CORRIDOR, 3)
                .edge(12, 1, 4, EdgeType.CORRIDOR, 5)
                .edge(13, 4, 3, EdgeType.CORRIDOR, 5)
                .build();

        var dijkstra = new DijkstraPathfinder().findRoute(graph, 1, 3, NavigationPreferences.defaults(), false);
        var aStar = new AStarPathfinder().findRoute(graph, 1, 3, NavigationPreferences.defaults(), false);
        double heuristic = new EuclideanHeuristic().estimate(graph.node(1), graph.node(3));

        assertEquals(dijkstra.totalDistanceMeters(), aStar.totalDistanceMeters());
        assertTrue(heuristic <= dijkstra.totalDistanceMeters());
        assertFalse(aStar.searchTrace().isPresent());
    }
}
