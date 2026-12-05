/**
 * Rendering model for the map components (IC1, ARCHITECTURE.md §4.5). Each interface is a
 * structural subset of the API.md §6.0 shared object with the same field names, so the P2
 * `/map` payload and N2/N3 route results can be passed in without mapping. These types carry
 * no fetching behaviour.
 */
export interface MapBuilding {
  readonly id: number;
  readonly name: string;
}

export interface MapFloor {
  readonly id: number;
  readonly level: number;
  readonly name: string;
  readonly shortLabel: string;
  readonly elevationMeters: number;
  readonly widthMeters: number;
  readonly depthMeters: number;
}

export type MapNodeType =
  "ENTRANCE" | "JUNCTION" | "CORRIDOR" | "ROOM_DOOR" | "STAIRS" | "ELEVATOR";

export interface MapNode {
  readonly id: number;
  readonly floorId: number;
  readonly code: string;
  readonly name: string | null;
  readonly type: MapNodeType;
  readonly x: number;
  readonly y: number;
  readonly selectable: boolean;
}

export type MapEdgeType = "CORRIDOR" | "DOOR" | "STAIRS" | "ELEVATOR";

export interface MapEdge {
  readonly id: number;
  readonly sourceNodeId: number;
  readonly targetNodeId: number;
  readonly type: MapEdgeType;
  readonly label: string | null;
  readonly available: boolean;
  readonly blocked: boolean;
  readonly blockedReason: string | null;
}

export type MapLocationType =
  "ROOM" | "LAB" | "OFFICE" | "CLASSROOM" | "RESTROOM" | "FACILITY" | "ENTRANCE" | "OTHER";

export interface MapLocation {
  readonly id: number;
  readonly floorId: number;
  readonly nodeId: number;
  readonly name: string;
  readonly roomCode: string | null;
  readonly type: MapLocationType;
  readonly rect: {
    readonly x: number;
    readonly y: number;
    readonly width: number;
    readonly depth: number;
  };
}

/** The path part of an N2 route or an N3 algorithm result. */
export interface MapRoute {
  readonly nodeIds: readonly number[];
  readonly edgeIds: readonly number[];
}

/**
 * How a route line is drawn. `primary` is the Navigate route and the A* result; `comparison`
 * is the Dijkstra result (accent.secondary, long dash) and `inactive` is the previous route
 * during a reroute (DESIGN.md §3.4, §6.23, §9.6).
 */
export type RouteAppearance = "primary" | "comparison" | "inactive";

/** Optional layers for Admin preview and the Algorithms page (IMPLEMENTATION_PLAN T10.5). */
export interface MapLayers {
  /** Navigation nodes and edges. */
  readonly graph?: boolean;
}

/** Explored-node overlay state for the Algorithms page (DESIGN.md §9.7). */
export interface MapExploration {
  /** Nodes visited so far, in exploration order. The last one is the current node. */
  readonly visitedNodeIds: readonly number[];
  /** Nodes discovered but not yet explored — drawn outlined (DESIGN.md §9.7). */
  readonly frontierNodeIds?: readonly number[];
}
