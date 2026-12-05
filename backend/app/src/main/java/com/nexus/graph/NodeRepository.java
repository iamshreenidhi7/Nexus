package com.nexus.graph;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface NodeRepository extends JpaRepository<NavigationNode, Long> {

    /** DATABASE.md Q3. */
    List<NavigationNode> findByBuildingId(long buildingId);

    List<NavigationNode> findByFloorId(long floorId);

    long countByFloorId(long floorId);

    /** DATABASE.md Q13. */
    Optional<NavigationNode> findByBuildingIdAndCode(long buildingId, String code);
}
