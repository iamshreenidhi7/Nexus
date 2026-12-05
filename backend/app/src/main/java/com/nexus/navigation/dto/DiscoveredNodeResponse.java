package com.nexus.navigation.dto;

import com.nexus.routing.model.SearchTrace;

/**
 * API.md N3 DiscoveredNode: a node first reached while expanding the {@code step}-th explored node
 * (1-based; the source has step 0). Used to draw the search frontier (DESIGN.md §9.7).
 */
public record DiscoveredNodeResponse(long nodeId, int step) {

    public static DiscoveredNodeResponse from(SearchTrace.Discovery discovery) {
        return new DiscoveredNodeResponse(discovery.nodeId(), discovery.step());
    }
}
