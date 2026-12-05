package com.nexus.navigation.dto;

import com.nexus.routing.model.NoRouteReason;
import com.nexus.routing.model.RouteStatus;
import java.util.List;

/** API.md N3 AlgorithmResult. */
public record AlgorithmResultResponse(
        String algorithm,
        RouteStatus status,
        NoRouteReason reason,
        List<Long> nodeIds,
        List<Long> edgeIds,
        double distanceMeters,
        int pathEdgeCount,
        int exploredNodeCount,
        List<Long> exploredNodeIds,
        List<DiscoveredNodeResponse> discoveredNodes,
        double averageExecutionTimeMicros) {

    public AlgorithmResultResponse {
        nodeIds = List.copyOf(nodeIds);
        edgeIds = List.copyOf(edgeIds);
        exploredNodeIds = List.copyOf(exploredNodeIds);
        discoveredNodes = List.copyOf(discoveredNodes);
    }
}
