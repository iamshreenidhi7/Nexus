/**
 * CONTRACT STUB — hand-copied from API.md §6 (IC4) because `docs/openapi.json` does not exist
 * yet. AGENTS.md §15.4 allows a clearly marked stub that follows the agreed contract.
 *
 * When T2.6 lands, `src/lib/api/generated/` is produced by openapi-typescript and this file
 * must be reduced to re-exports of the generated schemas, keeping the same exported names so
 * callers do not change. Do not add fields that are not in API.md.
 */

/** API.md §6.0 User */
export type UserRole = "USER" | "ADMIN";

export interface User {
  readonly id: number;
  readonly name: string;
  readonly email: string;
  readonly role: UserRole;
}

/** API.md §6.0 Building */
export interface Building {
  readonly id: number;
  readonly name: string;
  readonly description: string | null;
  readonly address: string | null;
}

/** API.md §6.0 Floor */
export interface Floor {
  readonly id: number;
  readonly buildingId: number;
  readonly level: number;
  readonly name: string;
  readonly shortLabel: string;
  readonly elevationMeters: number;
  readonly widthMeters: number;
  readonly depthMeters: number;
}

/** API.md §6.2 P1 — `{ items: Building[] }` */
export interface BuildingListResponse {
  readonly items: readonly Building[];
}

/** API.md §6.0 Node */
export type NodeType = "ENTRANCE" | "JUNCTION" | "CORRIDOR" | "ROOM_DOOR" | "STAIRS" | "ELEVATOR";

export interface Node {
  readonly id: number;
  readonly floorId: number;
  readonly code: string;
  readonly name: string | null;
  readonly type: NodeType;
  readonly x: number;
  readonly y: number;
  readonly selectable: boolean;
}

/** API.md §6.0 Edge */
export type EdgeType = "CORRIDOR" | "DOOR" | "STAIRS" | "ELEVATOR";

export interface Edge {
  readonly id: number;
  readonly sourceNodeId: number;
  readonly targetNodeId: number;
  readonly type: EdgeType;
  readonly label: string | null;
  readonly distanceMeters: number;
  readonly bidirectional: boolean;
  readonly accessible: boolean;
  readonly available: boolean;
  readonly blocked: boolean;
  readonly blockedReason: string | null;
}

/** API.md §6.0 Location */
export type LocationType =
  "ROOM" | "LAB" | "OFFICE" | "CLASSROOM" | "RESTROOM" | "FACILITY" | "ENTRANCE" | "OTHER";

export interface Location {
  readonly id: number;
  readonly floorId: number;
  readonly nodeId: number;
  readonly name: string;
  readonly roomCode: string | null;
  readonly type: LocationType;
  readonly description: string | null;
  readonly rect: {
    readonly x: number;
    readonly y: number;
    readonly width: number;
    readonly depth: number;
  };
}

/** API.md §6.0 Preferences */
export interface Preferences {
  readonly wheelchairAccessible: boolean;
  readonly avoidStairs: boolean;
  readonly preferElevator: boolean;
}

/** API.md §6.2 P2 */
export interface BuildingMap {
  readonly building: Building;
  readonly floors: readonly Floor[];
  readonly nodes: readonly Node[];
  readonly edges: readonly Edge[];
  readonly locations: readonly Location[];
  readonly generatedAt: string;
}

/** API.md §6.2 P3 SearchResult */
export interface SearchResult {
  readonly id: number;
  readonly name: string;
  readonly roomCode: string | null;
  readonly type: LocationType;
  readonly nodeId: number;
  readonly floorId: number;
  readonly floorShortLabel: string;
  readonly floorName: string;
}

export interface SearchResponse {
  readonly items: readonly SearchResult[];
}

/** API.md §6.3 */
export type AlgorithmId = "ASTAR" | "DIJKSTRA";
export type RouteStatus = "FOUND" | "NO_ROUTE";
export type NoRouteReason = "UNREACHABLE" | "NO_ACCESSIBLE_ROUTE";

/** N1 */
export interface AlgorithmInfo {
  readonly id: AlgorithmId;
  readonly name: string;
  readonly default: boolean;
}

export interface AlgorithmListResponse {
  readonly items: readonly AlgorithmInfo[];
}

/** N2 request */
export interface RouteRequest {
  readonly buildingId: number;
  readonly sourceNodeId: number;
  readonly destinationNodeId: number;
  readonly destinationLocationId?: number | null;
  readonly algorithm?: AlgorithmId;
  readonly preferences?: Preferences;
  readonly previousRouteId?: string | null;
}

export type InstructionKind =
  | "START"
  | "STRAIGHT"
  | "LEFT"
  | "RIGHT"
  | "SLIGHT_LEFT"
  | "SLIGHT_RIGHT"
  | "STAIRS_UP"
  | "STAIRS_DOWN"
  | "ELEVATOR_UP"
  | "ELEVATOR_DOWN"
  | "ARRIVE";

export interface Instruction {
  readonly index: number;
  readonly kind: InstructionKind;
  readonly text: string;
  readonly nodeId: number;
  readonly floorId: number;
  readonly targetFloorId: number | null;
  readonly distanceMeters: number;
}

/** N2 response — always this shape, `FOUND` or `NO_ROUTE`. */
export interface RouteResponse {
  readonly status: RouteStatus;
  readonly reason: NoRouteReason | null;
  readonly alreadyAtDestination: boolean;
  readonly routeId: string | null;
  readonly algorithm: string;
  readonly preferences: Preferences;
  readonly nodeIds: readonly number[];
  readonly edgeIds: readonly number[];
  readonly floorIds: readonly number[];
  readonly floorChanges: number;
  readonly distanceMeters: number;
  readonly estimatedTimeSeconds: number;
  readonly instructions: readonly Instruction[];
  readonly blockedEdgeIds: readonly number[];
}

/** N3 request */
export interface CompareRequest {
  readonly buildingId: number;
  readonly sourceNodeId: number;
  readonly destinationNodeId: number;
  readonly preferences?: Preferences;
}

/** N3 AlgorithmResult */
export interface AlgorithmResult {
  readonly algorithm: string;
  readonly status: RouteStatus;
  readonly reason: NoRouteReason | null;
  readonly nodeIds: readonly number[];
  readonly edgeIds: readonly number[];
  readonly distanceMeters: number;
  readonly pathEdgeCount: number;
  readonly exploredNodeCount: number;
  readonly exploredNodeIds: readonly number[];
  readonly discoveredNodes: readonly DiscoveredNode[];
  readonly averageExecutionTimeMicros: number;
}

/** N3 DiscoveredNode — first reached while expanding the `step`-th explored node (source: 0). */
export interface DiscoveredNode {
  readonly nodeId: number;
  readonly step: number;
}

/** N3 response — `results` is always `[ASTAR, DIJKSTRA]`. */
export interface CompareResponse {
  readonly results: readonly AlgorithmResult[];
  readonly sameDistance: boolean;
  readonly runs: number;
}

/* ----------------------------------- Admin (API.md §6.4, §6.5) ---------------------------------- */

/** API.md §2.3 list envelope. */
export interface ListResponse<T> {
  readonly items: readonly T[];
  readonly total: number;
  readonly limit: number;
  readonly offset: number;
}

/** API.md §6.0 "Admin variants": every admin entity adds these. */
export interface AdminMeta {
  readonly version: number;
  readonly createdAt: string;
  readonly updatedAt: string;
}

export type AdminBuilding = Building & AdminMeta;
export type AdminFloor = Floor & AdminMeta;
export type AdminLocation = Location & AdminMeta;
export type AdminNode = Node & AdminMeta;
/** Admin edges also carry `buildingId`. */
export type AdminEdge = Edge & AdminMeta & { readonly buildingId: number };

/** B2 / B3 (B3 adds `version`). */
export interface BuildingInput {
  readonly name: string;
  readonly description: string | null;
  readonly address: string | null;
}

/** F2 / F3 (F3 omits `buildingId` and adds `version`). */
export interface FloorInput {
  readonly buildingId: number;
  readonly level: number;
  readonly name: string;
  readonly shortLabel: string;
  readonly elevationMeters: number | null;
  readonly widthMeters: number;
  readonly depthMeters: number;
}

/** L2 / L3. */
export interface LocationInput {
  readonly floorId: number;
  readonly nodeId: number;
  readonly name: string;
  readonly roomCode: string | null;
  readonly type: LocationType;
  readonly description: string | null;
  readonly rect: Location["rect"];
}

/** G2 / G3. */
export interface NodeInput {
  readonly floorId: number;
  readonly code: string;
  readonly name: string | null;
  readonly type: NodeType;
  readonly x: number;
  readonly y: number;
  readonly selectable: boolean;
}

/** E2 / E3. `blocked` and `available` are never sent here (C1–C3 only). */
export interface EdgeInput {
  readonly sourceNodeId: number;
  readonly targetNodeId: number;
  readonly type: EdgeType;
  readonly label: string | null;
  readonly distanceMeters: number;
  readonly bidirectional: boolean;
  readonly accessible: boolean;
}

/** `{ id, name }` of the admin who acted (admin responses only). */
export interface ActorRef {
  readonly id: number;
  readonly name: string;
}

/** C1 / C3 response. */
export interface EdgeClosureResponse {
  readonly edge: AdminEdge;
  readonly affectedRouteCount: number;
}

/** C2 response. */
export interface EdgeResponse {
  readonly edge: AdminEdge;
}

/** C4 response. */
export interface ClosuresResponse {
  readonly blockedEdges: readonly {
    readonly edge: AdminEdge;
    readonly reason: string | null;
    readonly blockedAt: string;
    readonly blockedBy: ActorRef | null;
  }[];
  readonly unavailableElevators: readonly AdminEdge[];
}

/** C5 item. */
export interface ObstacleRecord {
  readonly id: number;
  readonly edgeId: number;
  readonly edgeLabel: string | null;
  readonly reason: string | null;
  readonly createdAt: string;
  readonly createdBy: ActorRef | null;
  readonly resolvedAt: string | null;
  readonly resolvedBy: ActorRef | null;
}

/** API.md §6.1 A1 */
export interface RegisterRequest {
  readonly name: string;
  readonly email: string;
  readonly password: string;
}

/** API.md §6.1 A2 */
export interface LoginRequest {
  readonly email: string;
  readonly password: string;
}
