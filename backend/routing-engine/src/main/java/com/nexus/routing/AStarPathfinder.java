package com.nexus.routing;

import com.nexus.routing.model.Edge;
import com.nexus.routing.model.Graph;
import com.nexus.routing.model.NavigationPreferences;
import com.nexus.routing.model.NoRouteReason;
import com.nexus.routing.model.RouteResult;
import com.nexus.routing.model.SearchTrace;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.Set;

/** A* implementation sharing the same filtering and cost semantics as Dijkstra. */
public final class AStarPathfinder implements PathfindingAlgorithm {
    private static final double EPSILON = 0.000_000_001;

    private final EdgeFilter edgeFilter;
    private final CostModel costModel;
    private final EuclideanHeuristic heuristic;

    public AStarPathfinder() {
        this(new EdgeFilter(), new CostModel(), new EuclideanHeuristic());
    }

    public AStarPathfinder(EdgeFilter edgeFilter, CostModel costModel, EuclideanHeuristic heuristic) {
        this.edgeFilter = edgeFilter;
        this.costModel = costModel;
        this.heuristic = heuristic;
    }

    @Override
    public RouteResult findRoute(Graph graph, long sourceNodeId, long destinationNodeId,
            NavigationPreferences preferences, boolean recordSearchTrace) {
        if (!graph.containsNode(sourceNodeId) || !graph.containsNode(destinationNodeId)) {
            throw new IllegalArgumentException("source and destination must be graph nodes");
        }
        if (preferences == null) {
            throw new IllegalArgumentException("preferences is required");
        }
        if (sourceNodeId == destinationNodeId) {
            return RouteResult.found(List.of(sourceNodeId), List.of(), 0, 1,
                    recordSearchTrace ? Optional.of(new SearchTrace(List.of(sourceNodeId),
                            List.of(new SearchTrace.Discovery(sourceNodeId, 0)))) : Optional.empty());
        }

        Map<Long, Double> distances = new HashMap<>();
        Map<Long, PreviousStep> previous = new HashMap<>();
        Set<Long> settled = new HashSet<>();
        List<Long> explored = new ArrayList<>();
        List<SearchTrace.Discovery> discovered = new ArrayList<>();
        discovered.add(new SearchTrace.Discovery(sourceNodeId, 0));
        PriorityQueue<QueueEntry> queue = new PriorityQueue<>(Comparator
                .comparingDouble(QueueEntry::priority).thenComparingLong(QueueEntry::nodeId));
        distances.put(sourceNodeId, 0.0);
        queue.add(new QueueEntry(sourceNodeId, heuristic.estimate(graph.node(sourceNodeId), graph.node(destinationNodeId))));

        while (!queue.isEmpty()) {
            QueueEntry current = queue.remove();
            if (!settled.add(current.nodeId())) {
                continue;
            }
            explored.add(current.nodeId());
            if (current.nodeId() == destinationNodeId) {
                return buildFound(destinationNodeId, distances.get(destinationNodeId), previous, explored, discovered,
                        recordSearchTrace);
            }
            for (Graph.Connection connection : graph.connectionsFrom(current.nodeId())) {
                Edge edge = connection.edge();
                if (!edgeFilter.allows(edge, preferences) || settled.contains(connection.targetNodeId())) {
                    continue;
                }
                double tentativeDistance = distances.get(current.nodeId()) + costModel.cost(edge, preferences);
                Double knownDistance = distances.get(connection.targetNodeId());
                if (knownDistance == null) {
                    discovered.add(new SearchTrace.Discovery(connection.targetNodeId(), explored.size()));
                }
                if (knownDistance == null || tentativeDistance + EPSILON < knownDistance) {
                    distances.put(connection.targetNodeId(), tentativeDistance);
                    previous.put(connection.targetNodeId(), new PreviousStep(current.nodeId(), edge));
                    double priority = tentativeDistance + heuristic.estimate(graph.node(connection.targetNodeId()), graph.node(destinationNodeId));
                    queue.add(new QueueEntry(connection.targetNodeId(), priority));
                }
            }
        }
        NoRouteReason reason = preferences.wheelchairAccessible()
                && reachableWithoutAccessibilityConstraints(graph, sourceNodeId, destinationNodeId)
                ? NoRouteReason.NO_ACCESSIBLE_ROUTE : NoRouteReason.UNREACHABLE;
        return RouteResult.noRoute(reason, explored.size(),
                recordSearchTrace ? Optional.of(new SearchTrace(explored, discovered)) : Optional.empty());
    }

    private RouteResult buildFound(long destinationNodeId, double distance, Map<Long, PreviousStep> previous,
            List<Long> explored, List<SearchTrace.Discovery> discovered, boolean recordSearchTrace) {
        List<Long> nodeIds = new ArrayList<>();
        List<Long> edgeIds = new ArrayList<>();
        double physicalDistance = 0;
        long currentNodeId = destinationNodeId;
        nodeIds.add(currentNodeId);
        while (previous.containsKey(currentNodeId)) {
            PreviousStep step = previous.get(currentNodeId);
            edgeIds.add(step.edge().id());
            physicalDistance += step.edge().distanceMeters();
            currentNodeId = step.nodeId();
            nodeIds.add(currentNodeId);
        }
        java.util.Collections.reverse(nodeIds);
        java.util.Collections.reverse(edgeIds);
        return RouteResult.found(nodeIds, edgeIds, physicalDistance, explored.size(),
                recordSearchTrace ? Optional.of(new SearchTrace(explored, discovered)) : Optional.empty());
    }

    private boolean reachableWithoutAccessibilityConstraints(Graph graph, long sourceNodeId, long destinationNodeId) {
        Set<Long> visited = new HashSet<>();
        List<Long> pending = new ArrayList<>();
        pending.add(sourceNodeId);
        for (int index = 0; index < pending.size(); index++) {
            long nodeId = pending.get(index);
            if (!visited.add(nodeId)) {
                continue;
            }
            if (nodeId == destinationNodeId) {
                return true;
            }
            for (Graph.Connection connection : graph.connectionsFrom(nodeId)) {
                if (edgeFilter.allowsWithoutAccessibilityConstraints(connection.edge())) {
                    pending.add(connection.targetNodeId());
                }
            }
        }
        return false;
    }

    private record QueueEntry(long nodeId, double priority) {
    }

    private record PreviousStep(long nodeId, Edge edge) {
    }
}
