package com.nexus.routing.model;

import java.util.List;

/**
 * The deterministic order in which an algorithm finalised ("explored") nodes, and when each node
 * was first reached ("discovered"). Nodes discovered but not yet explored form the search
 * frontier drawn on the Algorithms page (DESIGN.md §9.7).
 */
public record SearchTrace(List<Long> exploredNodeIds, List<Discovery> discoveredNodes) {
    public SearchTrace {
        exploredNodeIds = List.copyOf(exploredNodeIds);
        discoveredNodes = List.copyOf(discoveredNodes);
    }

    /**
     * A node first reached while expanding the {@code step}-th explored node (1-based); the
     * source has step 0. At animation step {@code s}, the frontier is every node discovered at a
     * step ≤ {@code s} that is not among the first {@code s} explored nodes.
     */
    public record Discovery(long nodeId, int step) {
        public Discovery {
            if (step < 0) {
                throw new IllegalArgumentException("step must be non-negative");
            }
        }
    }
}
