package com.nexus.graph;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface EdgeRepository extends JpaRepository<NavigationEdge, Long> {

    /** DATABASE.md Q4. */
    List<NavigationEdge> findByBuildingId(long buildingId);

    /** DATABASE.md Q12. */
    @Query("select e from NavigationEdge e where e.sourceNodeId = :nodeId or e.targetNodeId = :nodeId")
    List<NavigationEdge> findTouchingNode(@Param("nodeId") long nodeId);

    /** The edge between two nodes in either direction ({@code edges_pair_uq}). */
    @Query("select e from NavigationEdge e where e.buildingId = :buildingId and "
            + "((e.sourceNodeId = :first and e.targetNodeId = :second) "
            + "or (e.sourceNodeId = :second and e.targetNodeId = :first))")
    Optional<NavigationEdge> findBetween(
            @Param("buildingId") long buildingId, @Param("first") long first, @Param("second") long second);
}
