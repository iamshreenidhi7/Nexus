package com.nexus.navigation;

import com.nexus.building.BuildingService;
import com.nexus.building.Floor;
import com.nexus.building.FloorService;
import com.nexus.building.Location;
import com.nexus.building.LocationService;
import com.nexus.common.error.DomainException;
import com.nexus.common.error.ErrorCode;
import com.nexus.common.error.FieldError;
import com.nexus.graph.EdgeService;
import com.nexus.graph.GraphLoader;
import com.nexus.graph.NavigationEdge;
import com.nexus.graph.NavigationNode;
import com.nexus.graph.NodeService;
import com.nexus.navigation.dto.AlgorithmInfoResponse;
import com.nexus.navigation.dto.AlgorithmResultResponse;
import com.nexus.navigation.dto.CompareResponse;
import com.nexus.navigation.dto.DiscoveredNodeResponse;
import com.nexus.navigation.dto.InstructionResponse;
import com.nexus.navigation.dto.PreferencesResponse;
import com.nexus.navigation.dto.RouteResponse;
import com.nexus.routing.PathfindingAlgorithm;
import com.nexus.routing.model.Graph;
import com.nexus.routing.model.NavigationPreferences;
import com.nexus.routing.model.RouteResult;
import com.nexus.routing.model.RouteStatus;
import com.nexus.routing.model.SearchTrace;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Route calculation and algorithm comparison (ARCHITECTURE §5.4, §6.5). Validates the request,
 * loads the building graph per request, runs the engine, and builds instructions, time estimate,
 * active-route registration and history.
 */
@Service
public class NavigationService {

    /** API.md N3: runs per algorithm used for timing. */
    static final int COMPARE_RUNS = 5;
    private static final double SAME_DISTANCE_TOLERANCE = 1e-6;
    private static final Logger LOGGER = LoggerFactory.getLogger(NavigationService.class);

    private final BuildingService buildingService;
    private final FloorService floorService;
    private final LocationService locationService;
    private final NodeService nodeService;
    private final EdgeService edgeService;
    private final GraphLoader graphLoader;
    private final Map<Algorithm, PathfindingAlgorithm> algorithms;
    private final InstructionGenerator instructionGenerator;
    private final TimeEstimator timeEstimator;
    private final ActiveRouteRegistry activeRouteRegistry;
    private final RouteHistoryService routeHistoryService;

    public NavigationService(
            BuildingService buildingService,
            FloorService floorService,
            LocationService locationService,
            NodeService nodeService,
            EdgeService edgeService,
            GraphLoader graphLoader,
            Map<Algorithm, PathfindingAlgorithm> pathfindingAlgorithms,
            InstructionGenerator instructionGenerator,
            TimeEstimator timeEstimator,
            ActiveRouteRegistry activeRouteRegistry,
            RouteHistoryService routeHistoryService) {
        this.buildingService = buildingService;
        this.floorService = floorService;
        this.locationService = locationService;
        this.nodeService = nodeService;
        this.edgeService = edgeService;
        this.graphLoader = graphLoader;
        this.algorithms = pathfindingAlgorithms;
        this.instructionGenerator = instructionGenerator;
        this.timeEstimator = timeEstimator;
        this.activeRouteRegistry = activeRouteRegistry;
        this.routeHistoryService = routeHistoryService;
    }

    /** N1. */
    public List<AlgorithmInfoResponse> algorithms() {
        return Arrays.stream(Algorithm.values()).map(AlgorithmInfoResponse::from).toList();
    }

    /** N2. One read-only transaction so the request's queries share a connection (NFR-PERF-01). */
    @Transactional(readOnly = true)
    public RouteResponse route(RouteCommand command) {
        RouteEndpoints endpoints = validate(command.buildingId(), command.sourceNodeId(), command.destinationNodeId(),
                command.destinationLocationId());
        if (command.previousRouteId() != null) {
            activeRouteRegistry.remove(command.previousRouteId());
        }
        return calculate(endpoints, command.algorithm(), command.preferences(), command.userId(), false);
    }

    /**
     * Recomputes an active route from its original source with its original preferences and
     * algorithm (PRD FR-OBS-06). The old route is removed; a found route is registered under a
     * new ID and logged with {@code was_reroute = true}.
     */
    @Transactional(readOnly = true)
    public RouteResponse recalculate(ActiveRoute route) {
        activeRouteRegistry.remove(route.routeId());
        RouteEndpoints endpoints = validate(route.buildingId(), route.sourceNodeId(), route.destinationNodeId(),
                route.destinationLocationId());
        return calculate(endpoints, route.algorithm(), route.preferences(), route.userId(), true);
    }

    /** N3: both algorithms on one graph, 5 timed runs each, trace from the first run. */
    @Transactional(readOnly = true)
    public CompareResponse compare(long buildingId, long sourceNodeId, long destinationNodeId,
            NavigationPreferences preferences) {
        validate(buildingId, sourceNodeId, destinationNodeId, null);
        Graph graph = graphLoader.load(buildingId);
        List<AlgorithmResultResponse> results = new ArrayList<>();
        for (Algorithm algorithm : List.of(Algorithm.ASTAR, Algorithm.DIJKSTRA)) {
            PathfindingAlgorithm engine = algorithms.get(algorithm);
            RouteResult traced = null;
            long totalNanos = 0;
            for (int run = 0; run < COMPARE_RUNS; run++) {
                long started = System.nanoTime();
                RouteResult result = engine.findRoute(graph, sourceNodeId, destinationNodeId, preferences, run == 0);
                totalNanos += System.nanoTime() - started;
                if (run == 0) {
                    traced = result;
                }
            }
            RouteResult first = Objects.requireNonNull(traced);
            List<Long> explored = first.searchTrace().map(SearchTrace::exploredNodeIds).orElse(List.of());
            List<DiscoveredNodeResponse> discovered = first.searchTrace()
                    .map(trace -> trace.discoveredNodes().stream().map(DiscoveredNodeResponse::from).toList())
                    .orElse(List.of());
            results.add(new AlgorithmResultResponse(algorithm.name(), first.status(),
                    first.noRouteReason().orElse(null), first.nodeIds(), first.edgeIds(),
                    roundMeters(first.totalDistanceMeters()), first.edgeIds().size(), first.exploredNodeCount(),
                    explored, discovered, Math.round(totalNanos / (double) COMPARE_RUNS / 1000.0 * 10) / 10.0));
        }
        AlgorithmResultResponse aStar = results.get(0);
        AlgorithmResultResponse dijkstra = results.get(1);
        boolean sameDistance = aStar.status() == dijkstra.status()
                && Math.abs(aStar.distanceMeters() - dijkstra.distanceMeters()) < SAME_DISTANCE_TOLERANCE;
        return new CompareResponse(results, sameDistance, COMPARE_RUNS);
    }

    private RouteResponse calculate(RouteEndpoints endpoints, Algorithm algorithm, NavigationPreferences preferences,
            Long userId, boolean wasReroute) {
        long buildingId = endpoints.buildingId();
        NavigationNode source = endpoints.source();
        NavigationNode destination = endpoints.destination();
        Map<Long, Floor> floors = floorService.findByBuilding(buildingId).stream()
                .collect(Collectors.toMap(Floor::getId, Function.identity()));

        if (source.getId().equals(destination.getId())) {
            List<InstructionResponse> instructions = instructionGenerator.generate(
                    List.of(pathNode(source, endpoints.locationNames())), List.of(), floorInfos(floors),
                    endpoints.destinationName());
            return new RouteResponse(RouteStatus.FOUND, null, true, null, algorithm.name(),
                    PreferencesResponse.from(preferences), List.of(source.getId()), List.of(),
                    List.of(source.getFloorId()), 0, 0, 0, instructions, List.of());
        }

        Graph graph = graphLoader.load(buildingId);
        long started = System.nanoTime();
        RouteResult result = algorithms.get(algorithm)
                .findRoute(graph, source.getId(), destination.getId(), preferences, false);
        long executionMicros = (System.nanoTime() - started) / 1000;
        LOGGER.info("route_calculated buildingId={} algorithm={} status={} durationUs={}", buildingId, algorithm,
                result.status(), executionMicros);

        if (result.status() == RouteStatus.NO_ROUTE) {
            return new RouteResponse(RouteStatus.NO_ROUTE, result.noRouteReason().orElse(null), false, null,
                    algorithm.name(), PreferencesResponse.from(preferences), List.of(), List.of(), List.of(), 0, 0, 0,
                    List.of(), edgeService.blockedEdgeIds(buildingId));
        }

        Map<Long, NavigationNode> pathNodes = nodeService.findAllById(result.nodeIds());
        Map<Long, NavigationEdge> pathEdges = edgeService.findAllById(result.edgeIds()).stream()
                .collect(Collectors.toMap(NavigationEdge::getId, Function.identity()));
        Map<Long, String> locationNames = new java.util.HashMap<>(endpoints.locationNames());
        locationNames.putAll(locationNamesByNode(locationService.findByNodes(result.nodeIds())));

        List<InstructionGenerator.PathNode> nodes = result.nodeIds().stream()
                .map(id -> pathNode(pathNodes.get(id), locationNames))
                .toList();
        List<InstructionGenerator.PathEdge> edges = result.edgeIds().stream()
                .map(pathEdges::get)
                .map(edge -> new InstructionGenerator.PathEdge(edge.getId(), edge.getType(),
                        edge.getDistanceMeters().doubleValue()))
                .toList();
        List<InstructionResponse> instructions = instructionGenerator.generate(nodes, edges, floorInfos(floors),
                endpoints.destinationName());
        int estimatedSeconds = timeEstimator.estimateSeconds(edges.stream()
                .map(edge -> new TimeEstimator.RouteEdge(edge.type(), edge.distanceMeters()))
                .toList());
        List<Long> floorIds = floorSequence(nodes);
        double distance = roundMeters(result.totalDistanceMeters());

        ActiveRoute active = activeRouteRegistry.register(buildingId, source.getId(), destination.getId(),
                endpoints.destinationLocationId(), algorithm, preferences, result.edgeIds(), userId);
        recordHistory(new RouteHistoryService.Entry(buildingId, userId, source.getId(), destination.getId(),
                result.nodeIds(), algorithm, preferences, distance, estimatedSeconds, executionMicros, wasReroute));

        return new RouteResponse(RouteStatus.FOUND, null, false, active.routeId(), algorithm.name(),
                PreferencesResponse.from(preferences), result.nodeIds(), result.edgeIds(), floorIds,
                floorIds.size() - 1, distance, estimatedSeconds, instructions, List.of());
    }

    /**
     * PRD FR-NAV-11 / API.md §4.2: nodes exist (422 VALIDATION_FAILED), are in the requested
     * building and are selectable or attached to a location (422 INVALID_ROUTE_REQUEST).
     */
    private RouteEndpoints validate(long buildingId, long sourceNodeId, long destinationNodeId,
            Long destinationLocationId) {
        buildingService.get(buildingId);
        Set<Long> endpointIds = new HashSet<>(List.of(sourceNodeId, destinationNodeId));
        Map<Long, NavigationNode> nodes = nodeService.findAllById(endpointIds);
        List<FieldError> missing = new ArrayList<>();
        if (!nodes.containsKey(sourceNodeId)) {
            missing.add(new FieldError("sourceNodeId", "This node does not exist."));
        }
        if (!nodes.containsKey(destinationNodeId)) {
            missing.add(new FieldError("destinationNodeId", "This node does not exist."));
        }
        Optional<Location> destinationLocation = Optional.ofNullable(destinationLocationId)
                .flatMap(locationService::find);
        if (destinationLocationId != null
                && (destinationLocation.isEmpty() || destinationLocation.get().getNodeId() != destinationNodeId)) {
            missing.add(new FieldError("destinationLocationId", "This location is not at the destination node."));
        }
        if (!missing.isEmpty()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "One or more fields are invalid.", missing, Map.of());
        }
        NavigationNode source = nodes.get(sourceNodeId);
        NavigationNode destination = nodes.get(destinationNodeId);
        if (source.getBuildingId() != buildingId || destination.getBuildingId() != buildingId) {
            throw new DomainException(ErrorCode.INVALID_ROUTE_REQUEST,
                    "The start and destination must both be in the selected building.");
        }
        List<Location> endpointLocations = locationService.findByNodes(endpointIds);
        Set<Long> nodesWithLocations = new HashSet<>();
        endpointLocations.forEach(location -> nodesWithLocations.add(location.getNodeId()));
        for (NavigationNode node : List.of(source, destination)) {
            if (!node.isSelectable() && !nodesWithLocations.contains(node.getId())) {
                throw new DomainException(ErrorCode.INVALID_ROUTE_REQUEST,
                        "Routes can only start or end at a location or a selectable point.");
            }
        }
        Map<Long, String> locationNames = locationNamesByNode(endpointLocations);
        String destinationName = destinationLocation.map(NavigationService::displayName)
                .orElseGet(() -> locationNames.getOrDefault(destination.getId(),
                        InstructionGenerator.landmark(pathNode(destination, Map.of()))));
        return new RouteEndpoints(buildingId, source, destination, destinationLocationId, destinationName,
                locationNames);
    }

    private void recordHistory(RouteHistoryService.Entry entry) {
        try {
            routeHistoryService.record(entry);
        } catch (RuntimeException exception) {
            // ARCHITECTURE §13.1: history is secondary and never fails the route.
            LOGGER.error("route_history_write_failed buildingId={}", entry.buildingId(), exception);
        }
    }

    private static Map<Long, String> locationNamesByNode(List<Location> locations) {
        return locations.stream()
                .sorted(Comparator.comparing(Location::getName, String.CASE_INSENSITIVE_ORDER))
                .collect(Collectors.toMap(Location::getNodeId, NavigationService::displayName, (first, second) -> first));
    }

    /** "Computer Networks Lab (101)", or just the name when there is no room code. */
    static String displayName(Location location) {
        return location.getRoomCode() == null ? location.getName()
                : location.getName() + " (" + location.getRoomCode() + ")";
    }

    private static InstructionGenerator.PathNode pathNode(NavigationNode node, Map<Long, String> locationNames) {
        String name = node.getName() != null ? node.getName() : locationNames.get(node.getId());
        return new InstructionGenerator.PathNode(node.getId(), node.getFloorId(), node.getType(),
                node.getX().doubleValue(), node.getY().doubleValue(), name);
    }

    private static Map<Long, InstructionGenerator.FloorInfo> floorInfos(Map<Long, Floor> floors) {
        return floors.values().stream().collect(Collectors.toMap(Floor::getId,
                floor -> new InstructionGenerator.FloorInfo(floor.getId(), floor.getLevel(), floor.getName())));
    }

    /** Floors visited in order, without repeats in sequence (API.md N2 {@code floorIds}). */
    static List<Long> floorSequence(List<InstructionGenerator.PathNode> nodes) {
        List<Long> floorIds = new ArrayList<>();
        for (InstructionGenerator.PathNode node : nodes) {
            if (floorIds.isEmpty() || !floorIds.get(floorIds.size() - 1).equals(node.floorId())) {
                floorIds.add(node.floorId());
            }
        }
        return floorIds;
    }

    private static double roundMeters(double meters) {
        return Math.round(meters * 100) / 100.0;
    }

    /** A validated N2 request. {@code userId} is null for guests. */
    public record RouteCommand(
            long buildingId,
            long sourceNodeId,
            long destinationNodeId,
            Long destinationLocationId,
            Algorithm algorithm,
            NavigationPreferences preferences,
            UUID previousRouteId,
            Long userId) {
    }

    private record RouteEndpoints(
            long buildingId,
            NavigationNode source,
            NavigationNode destination,
            Long destinationLocationId,
            String destinationName,
            Map<Long, String> locationNames) {
    }
}
