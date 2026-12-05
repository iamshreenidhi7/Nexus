package com.nexus.graph;

import com.nexus.common.error.DomainException;
import com.nexus.common.error.ErrorCode;
import com.nexus.common.error.FieldError;
import com.nexus.common.error.VersionCheck;
import com.nexus.routing.model.EdgeType;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Edges: reads, admin writes with all graph rules (E1–E4), and the status flags used by closures. */
@Service
public class EdgeService {

    private final EdgeRepository edgeRepository;
    private final NodeService nodeService;
    private final Clock clock;

    public EdgeService(EdgeRepository edgeRepository, NodeService nodeService, Clock clock) {
        this.edgeRepository = edgeRepository;
        this.nodeService = nodeService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<NavigationEdge> findByBuilding(long buildingId) {
        return edgeRepository.findByBuildingId(buildingId);
    }

    @Transactional(readOnly = true)
    public List<NavigationEdge> findAllById(java.util.Collection<Long> ids) {
        return edgeRepository.findAllById(ids);
    }

    @Transactional(readOnly = true)
    public List<NavigationEdge> findTouchingNode(long nodeId) {
        return edgeRepository.findTouchingNode(nodeId);
    }

    @Transactional(readOnly = true)
    public Optional<NavigationEdge> find(long id) {
        return edgeRepository.findById(id);
    }

    /** @throws DomainException {@code 404 NOT_FOUND} */
    @Transactional(readOnly = true)
    public NavigationEdge get(long id) {
        return find(id).orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Edge " + id + " does not exist."));
    }

    /** IDs of the edges currently blocked in a building (API.md N2 {@code blockedEdgeIds}). */
    @Transactional(readOnly = true)
    public List<Long> blockedEdgeIds(long buildingId) {
        return edgeRepository.findByBuildingId(buildingId).stream()
                .filter(NavigationEdge::isBlocked)
                .map(NavigationEdge::getId)
                .sorted()
                .toList();
    }

    /** E2: the building is taken from the nodes. */
    @Transactional
    public NavigationEdge create(NavigationEdge.EdgeValues values) {
        long buildingId = validate(values, null, null);
        return edgeRepository.saveAndFlush(new NavigationEdge(buildingId, values, clock.instant()));
    }

    /** E3: {@code blocked} and {@code available} are not changed here (C1–C3 only). */
    @Transactional
    public NavigationEdge update(NavigationEdge edge, long version, NavigationEdge.EdgeValues values) {
        VersionCheck.require(edge.getVersion(), version);
        validate(values, edge.getId(), edge.getBuildingId());
        edge.update(edge.getBuildingId(), values, clock.instant());
        return edgeRepository.saveAndFlush(edge);
    }

    @Transactional
    public void delete(NavigationEdge edge) {
        edgeRepository.delete(edge);
        edgeRepository.flush();
    }

    /** C1/C2 flag change; the closure service keeps the obstacle record in step (DATABASE.md §4.5 rule 4). */
    @Transactional
    public NavigationEdge setBlocked(NavigationEdge edge, boolean blocked) {
        edge.setBlocked(blocked, clock.instant());
        return edgeRepository.saveAndFlush(edge);
    }

    /** C3 flag change; elevators only. */
    @Transactional
    public NavigationEdge setAvailable(NavigationEdge edge, boolean available) {
        if (edge.getType() != EdgeType.ELEVATOR) {
            throw new DomainException(ErrorCode.GRAPH_RULE_VIOLATION, "Only elevator edges can be made unavailable.",
                    List.of(new FieldError("available", "Only elevator edges can be made unavailable.")), Map.of());
        }
        edge.setAvailable(available, clock.instant());
        return edgeRepository.saveAndFlush(edge);
    }

    /** Edges whose straight-line rule would break if the given floor's nodes moved to {@code elevation}. */
    @Transactional(readOnly = true)
    public List<Long> edgesBrokenByFloorElevation(long floorId, double elevation) {
        List<Long> offending = new ArrayList<>();
        Map<Long, NavigationNode> floorNodes = NodeService.indexById(nodeService.findByFloor(floorId), NavigationNode::getId);
        for (NavigationNode node : floorNodes.values()) {
            for (NavigationEdge edge : edgeRepository.findTouchingNode(node.getId())) {
                if (offending.contains(edge.getId())) {
                    continue;
                }
                GraphRules.NodeGeometry source = adjusted(nodeService.geometry(nodeService.get(edge.getSourceNodeId())),
                        floorId, elevation);
                GraphRules.NodeGeometry target = adjusted(nodeService.geometry(nodeService.get(edge.getTargetNodeId())),
                        floorId, elevation);
                if (!GraphRules.checkEdge(edge.getType(), source, target, edge.getDistanceMeters(), edge.isAccessible())
                        .isEmpty()) {
                    offending.add(edge.getId());
                }
            }
        }
        return offending;
    }

    private static GraphRules.NodeGeometry adjusted(GraphRules.NodeGeometry geometry, long floorId, double elevation) {
        return geometry.floorId() != floorId ? geometry
                : new GraphRules.NodeGeometry(geometry.id(), geometry.buildingId(), geometry.floorId(), geometry.type(),
                        geometry.x(), geometry.y(), elevation);
    }

    /** @return the building of the edge */
    private long validate(NavigationEdge.EdgeValues values, Long currentId, Long currentBuildingId) {
        if (values.sourceNodeId() == values.targetNodeId()) {
            throw graphViolation("An edge must connect two different nodes.",
                    List.of(new FieldError("targetNodeId", "Must differ from the source node.")));
        }
        List<FieldError> missing = new ArrayList<>();
        Optional<NavigationNode> source = nodeService.find(values.sourceNodeId());
        Optional<NavigationNode> target = nodeService.find(values.targetNodeId());
        source.ifPresentOrElse(node -> { }, () -> missing.add(new FieldError("sourceNodeId", "This node does not exist.")));
        target.ifPresentOrElse(node -> { }, () -> missing.add(new FieldError("targetNodeId", "This node does not exist.")));
        if (!missing.isEmpty()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "One or more fields are invalid.", missing, Map.of());
        }
        GraphRules.NodeGeometry sourceGeometry = nodeService.geometry(source.orElseThrow());
        GraphRules.NodeGeometry targetGeometry = nodeService.geometry(target.orElseThrow());
        List<FieldError> errors = GraphRules.checkEdge(
                values.type(), sourceGeometry, targetGeometry, values.distanceMeters(), values.accessible());
        if (!errors.isEmpty()) {
            throw graphViolation(errors.get(0).message(), errors);
        }
        long buildingId = sourceGeometry.buildingId();
        if (currentBuildingId != null && currentBuildingId != buildingId) {
            throw graphViolation("An edge cannot move to another building.",
                    List.of(new FieldError("sourceNodeId", "Choose nodes in the edge's building.")));
        }
        edgeRepository.findBetween(buildingId, values.sourceNodeId(), values.targetNodeId())
                .filter(existing -> !existing.getId().equals(currentId))
                .ifPresent(existing -> {
                    String message = "An edge between these two nodes already exists.";
                    throw new DomainException(ErrorCode.DUPLICATE, message,
                            List.of(new FieldError("targetNodeId", message)), Map.of());
                });
        return buildingId;
    }

    private static DomainException graphViolation(String detail, List<FieldError> errors) {
        return new DomainException(ErrorCode.GRAPH_RULE_VIOLATION, detail, errors, Map.of());
    }
}
