# NEXUS API Contract Companion

**Owner:** Person 4 (Database & API)  
**Canonical contract:** [API.md](API.md) and the generated [openapi.json](openapi.json).  
**Scope:** implementation-facing conventions, seed scenarios, and the STOMP contract that OpenAPI cannot express.

## Contract workflow

- API.md defines REST behaviour; `openapi.json` must represent it exactly.
- Any REST contract change requires the API.md change, an updated OpenAPI export,
  regenerated frontend types, and review from Persons 1 and 2 (IC4).
- STOMP changes require matching updates here and in
  `frontend/src/lib/realtime/types.ts`, plus approval under IC5.
- This document does not introduce endpoints or fields beyond API.md.

### Generated frontend types (T2.6)

1. The backend's `OpenApiContractTest` fails when `docs/openapi.json` differs from the code;
   regenerate it with `mvn verify -Dnexus.openapi.write=true` (needs a test database).
2. In `frontend/`, run `npm run api:generate` to write `src/lib/api/generated/schema.ts`
   with `openapi-typescript` (a dev dependency only). Commit both files together. CI fails
   if the generated file differs from the committed spec.
3. `tests/lib/api/generatedContract.test.ts` checks at type-check time that every type in
   the contract stub `src/lib/api/types.ts` has the same field names and scalar/enum types
   as its generated schema; for responses it also checks which fields are optional and
   which may be `null`.
4. Response rules springdoc cannot infer from Java records are added by
   `OpenApiConfiguration` in the backend: every response field is **required** (always
   present, `null` when empty — §2.1), the fields API.md §6 documents as nullable are
   `T | null` (`NULLABLE_FIELDS`), and algorithm IDs are an enum of `Algorithm` values.
   Response schemas are those not reachable from a request body. When a response field
   becomes nullable, add it to `NULLABLE_FIELDS` in the same PR as the API.md change;
   naming a schema or field that does not exist fails startup and the contract test.
5. Request schemas mark only `@NotNull`/`@NotBlank` fields as required and do not express
   `null`; the stub's explicit `| null` on optional inputs is therefore compared loosely.
6. Request records that share a nested name (`Create`, `Update`) need a unique
   `@Schema(name = "…Request")`, or springdoc merges them into one schema.

## HTTP implementation checklist

| Concern | Required behaviour |
|---|---|
| Base path and JSON | `/api`, `application/json; charset=utf-8`; errors use `application/problem+json` |
| Fields and timestamps | camelCase; ISO-8601 UTC timestamps; optional response fields are present as `null` |
| Request safety | reject unknown fields; limit bodies to 64 KB; trim text before validation |
| Correlation | return `X-Request-Id` for every response, echoing a client UUID when supplied |
| Cache and CSRF | send `Cache-Control: no-store`; require `X-Requested-With: nexus` on every state-changing request |
| Lists | admin lists use `items`, `total`, `limit`, `offset`; default limit 50 and maximum 500 |
| Concurrent updates | admin `PUT` requests include the last-read `version`; conflicts return `409 VERSION_CONFLICT` |

## Error-code contract

| Status | Codes |
|---|---|
| 400 | `MALFORMED_REQUEST`, `INVALID_PARAMETER` |
| 401 | `UNAUTHENTICATED`, `INVALID_CREDENTIALS` |
| 403 | `FORBIDDEN`, `CSRF_HEADER_MISSING` |
| 404 | `NOT_FOUND` |
| 409 | `EMAIL_TAKEN`, `VERSION_CONFLICT`, `HAS_DEPENDENTS`, `DUPLICATE` |
| 422 | `VALIDATION_FAILED`, `GRAPH_RULE_VIOLATION`, `INVALID_ROUTE_REQUEST` |
| 429 | `RATE_LIMITED` |
| 500 | `INTERNAL_ERROR` |
| 503 | `SERVICE_UNAVAILABLE` |

All error responses follow the RFC 9457 Problem Details shape in API.md §4:
`type`, `title`, `status`, `detail`, `code`, and `requestId`, with `errors` or
`details` where that code requires them.

## Seed scenarios

The repeatable seed is intentionally fictional and idempotent. Its scenarios
are defined by the codes below so tests and demos do not rely on database IDs.

| Scenario | Setup | Expected result |
|---|---|---|
| Longer detour (T3) | Block `JCT_G_01`–`JCT_G_02` | Main Entrance to Restroom G02 reroutes through the service corridor |
| Unreachable (T4) | Block `JCT_G_02`–`DOOR_WC_G02` | Restroom G02 has no route |
| Elevator outage (T6/T8) | Mark both elevator edges `ELEV_A_G`–`ELEV_A_F1` and `ELEV_A_F1`–`ELEV_A_F2` unavailable | Floor 2 remains reachable only via Stairs A; wheelchair routing finds no accessible route |
| One-way route (T9) | Use `JCT_G_02` → `JCT_G_03` | The security-turnstile corridor is traversable only eastbound |

## STOMP contract

The native WebSocket endpoint is `/ws`, using STOMP 1.2 with no SockJS and no
client-to-server application messages. Permit only subscriptions to
`/topic/buildings/{buildingId}/status` and `/topic/routes/{routeId}`. Every
message is JSON with `type` and `sentAt`.

| Destination | Type | Required fields |
|---|---|---|
| `/topic/buildings/{buildingId}/status` | `EDGE_STATUS_CHANGED` | `edgeId`, `blocked`, `available`, `blockedReason` |
| `/topic/buildings/{buildingId}/status` | `GRAPH_CHANGED` | none beyond the common fields |
| `/topic/routes/{routeId}` | `REROUTED` | `route` (the full N2 response with a new `routeId`), `causeEdgeId`, `causeLabel` |
| `/topic/routes/{routeId}` | `NO_ROUTE` | `reason` (`UNREACHABLE`, `NO_ACCESSIBLE_ROUTE`, or `RECALCULATION_FAILED`), `causeEdgeId`, `causeLabel` |

Connection and enforcement details (origin checks, heartbeats, limits,
reconnection, and lifecycle) remain exactly as specified in API.md §7.

**T16.9 review (Person 4, 2026-12-09):** `backend/…/realtime/RealtimeMessages.java`,
`frontend/src/lib/realtime/types.ts` and API.md §7.3 agree on every message type and
field: names, `sentAt`, the `NO_ROUTE` reasons including `RECALCULATION_FAILED`, and
`blockedReason` / `causeLabel` as nullable strings. `REROUTED.route` reuses the N2
`RouteResponse` type, which `generatedContract.test.ts` checks against the spec.
No changes needed.

## DTO field check (T7.4)

Checked against API.md §6.0 on 2026-12-05: the backend response records use exactly
the documented field names and types. No contract change is needed.

| API.md object | Backend record(s) | Result |
|---|---|---|
| User | `auth/dto/UserResponse` | Match |
| Building / admin Building | `BuildingResponse`, `AdminBuildingResponse` | Match (admin adds `version`, `createdAt`, `updatedAt`) |
| Floor / admin Floor | `FloorResponse`, `AdminFloorResponse` | Match |
| Node / admin Node | `NodeResponse`, `AdminNodeResponse` | Match |
| Edge / admin Edge | `EdgeResponse`, `AdminEdgeResponse` | Match (admin also adds `buildingId`); `blockedReason` is `null` unless `blocked` |
| Location / admin Location | `LocationResponse`, `AdminLocationResponse`, `RectResponse` | Match (`rect` is `{ x, y, width, depth }`) |
| SearchResult | `SearchResultResponse` | Match |
| List envelope (§2.3) | `common/web/ListResponse` | Match |
| Closures (C1–C5) | `EdgeClosureResponse`, `EdgeStatusResponse`, `ClosuresResponse`, `ObstacleResponse`, `user/ActorRef` | Match |

## Request and response examples (T7.4, T14.8)

Examples use the seed building ("NEXUS Demo Block"). **Numeric IDs, timestamps and
UUIDs are illustrative**: databases assign IDs, so tests and demos look entities up by
seed `code` or name, never by a hard-coded ID. Field values that come from the seed
(codes, names, coordinates, distances) are real. Every write needs the session cookie
and `X-Requested-With: nexus`. Every response also carries `X-Request-Id`.

### Public reads

**P1 `GET /api/buildings`** → `200`

```json
{
  "items": [
    { "id": 1, "name": "NEXUS Demo Block", "description": "Fictional three-floor teaching block used for the NEXUS demo.", "address": "1 Demo Way" }
  ]
}
```

**P2 `GET /api/buildings/1/map`** → `200` (arrays abridged to one entry each)

```json
{
  "building": { "id": 1, "name": "NEXUS Demo Block", "description": "Fictional three-floor teaching block used for the NEXUS demo.", "address": "1 Demo Way" },
  "floors": [
    { "id": 1, "buildingId": 1, "level": 0, "name": "Ground", "shortLabel": "G", "elevationMeters": 0.00, "widthMeters": 60.00, "depthMeters": 30.00 }
  ],
  "nodes": [
    { "id": 1, "floorId": 1, "code": "ENTRANCE_MAIN", "name": "Main Entrance", "type": "ENTRANCE", "x": 5.00, "y": 15.00, "selectable": true }
  ],
  "edges": [
    { "id": 2, "sourceNodeId": 3, "targetNodeId": 4, "type": "CORRIDOR", "label": "Corridor G West", "distanceMeters": 18.00,
      "bidirectional": true, "accessible": true, "available": true, "blocked": true, "blockedReason": "Floor cleaning until 3 pm" }
  ],
  "locations": [
    { "id": 4, "floorId": 1, "nodeId": 10, "name": "Restroom G02", "roomCode": "G02", "type": "RESTROOM",
      "description": "Accessible restroom.", "rect": { "x": 35.00, "y": 0.00, "width": 10.00, "depth": 8.00 } }
  ],
  "generatedAt": "2026-12-05T10:15:30.120Z"
}
```

**P3 `GET /api/locations/search?buildingId=1&q=lab&limit=10`** → `200`

```json
{
  "items": [
    { "id": 5, "name": "Computer Networks Lab", "roomCode": "101", "type": "LAB", "nodeId": 17, "floorId": 2, "floorShortLabel": "1", "floorName": "Floor 1" },
    { "id": 9, "name": "Electronics Lab", "roomCode": "202", "type": "LAB", "nodeId": 25, "floorId": 3, "floorShortLabel": "2", "floorName": "Floor 2" },
    { "id": 8, "name": "Robotics Lab", "roomCode": "201", "type": "LAB", "nodeId": 24, "floorId": 3, "floorShortLabel": "2", "floorName": "Floor 2" }
  ]
}
```

No match returns `200` with `"items": []`. Missing both `q` and `type` returns
`422 VALIDATION_FAILED`.

### Navigation

**N1 `GET /api/navigation/algorithms`** and **N2 `POST /api/navigation/route`** are
shown in full in API.md §6.3. For N2 on the seed, Main Entrance → Restroom G02 with
default preferences is a `FOUND` route over `ENTRANCE_MAIN → JCT_G_01 → JCT_G_02 →
DOOR_WC_G02` (7.00 + 18.00 + 12.30 = 37.30 m).

**N3 `POST /api/navigation/compare`**

```json
{ "buildingId": 1, "sourceNodeId": 1, "destinationNodeId": 10,
  "preferences": { "wheelchairAccessible": false, "avoidStairs": false, "preferElevator": false } }
```

→ `200` (explored counts, exploration order and timings are illustrative)

```json
{
  "results": [
    { "algorithm": "ASTAR", "status": "FOUND", "reason": null, "nodeIds": [1, 3, 4, 10], "edgeIds": [1, 2, 9],
      "distanceMeters": 37.30, "pathEdgeCount": 3, "exploredNodeCount": 5, "exploredNodeIds": [1, 3, 4, 10, 7],
      "averageExecutionTimeMicros": 41 },
    { "algorithm": "DIJKSTRA", "status": "FOUND", "reason": null, "nodeIds": [1, 3, 4, 10], "edgeIds": [1, 2, 9],
      "distanceMeters": 37.30, "pathEdgeCount": 3, "exploredNodeCount": 9, "exploredNodeIds": [1, 3, 6, 9, 4, 7, 10, 5, 8],
      "averageExecutionTimeMicros": 58 }
  ],
  "sameDistance": true,
  "runs": 5
}
```

### Admin — list envelope

Every admin `GET` list (B1, F1, L1, G1, E1, C5) uses the same envelope.
**G1 `GET /api/admin/nodes?buildingId=1&floorId=1&type=STAIRS&limit=50&offset=0`** → `200`

```json
{
  "items": [
    { "id": 6, "floorId": 1, "code": "STAIRS_A_G", "name": "Stairs A", "type": "STAIRS", "x": 12.00, "y": 25.00,
      "selectable": false, "version": 0, "createdAt": "2026-12-01T09:00:00Z", "updatedAt": "2026-12-01T09:00:00Z" },
    { "id": 8, "floorId": 1, "code": "STAIRS_B_G", "name": "Stairs B", "type": "STAIRS", "x": 48.00, "y": 25.00,
      "selectable": false, "version": 0, "createdAt": "2026-12-01T09:00:00Z", "updatedAt": "2026-12-01T09:00:00Z" }
  ],
  "total": 2,
  "limit": 50,
  "offset": 0
}
```

An unknown `sort` value or `limit` above 500 returns `400 INVALID_PARAMETER`.

### Admin — buildings (B2–B4)

**B2 `POST /api/admin/buildings`**

```json
{ "name": "Science Annex", "description": "Two-floor annex.", "address": null }
```

→ `201`

```json
{ "id": 2, "name": "Science Annex", "description": "Two-floor annex.", "address": null,
  "version": 0, "createdAt": "2026-12-05T10:20:00Z", "updatedAt": "2026-12-05T10:20:00Z" }
```

**B3 `PUT /api/admin/buildings/2`** sends all B2 fields plus the last-read `version`:

```json
{ "name": "Science Annex", "description": "Two-floor annex, opened 2026.", "address": "2 Demo Way", "version": 0 }
```

→ `200` with `"version": 1`. Replaying the same body (stale `version: 0`) → `409`:

```json
{
  "type": "https://nexus.app/problems/version-conflict",
  "title": "Version conflict",
  "status": 409,
  "detail": "This item was changed by someone else. Reload and try again.",
  "code": "VERSION_CONFLICT",
  "requestId": "6f1c2a4e-7b0e-4f6a-9a3e-2d1d3a9b8c11"
}
```

**B4 `DELETE /api/admin/buildings/1`** on the seed building → `409`:

```json
{
  "type": "https://nexus.app/problems/has-dependents",
  "title": "Resource has dependents",
  "status": 409,
  "detail": "This building still has 3 floor(s). Delete them first.",
  "code": "HAS_DEPENDENTS",
  "requestId": "0d7c5a91-2f4e-4b6b-9c55-7e1a3f2b4c80",
  "details": { "floors": 3 }
}
```

### Admin — floors (F2)

**F2 `POST /api/admin/floors`** (`elevationMeters` omitted → `level × 4`)

```json
{ "buildingId": 2, "level": 0, "name": "Ground", "shortLabel": "G", "widthMeters": 40.00, "depthMeters": 20.00 }
```

→ `201`

```json
{ "id": 4, "buildingId": 2, "level": 0, "name": "Ground", "shortLabel": "G", "elevationMeters": 0.00,
  "widthMeters": 40.00, "depthMeters": 20.00, "version": 0,
  "createdAt": "2026-12-05T10:21:00Z", "updatedAt": "2026-12-05T10:21:00Z" }
```

A second floor with `level: 0` or `shortLabel: "G"` in the same building → `409 DUPLICATE`
with an `errors` entry for that field. `shortLabel` must match `^[A-Z0-9]{1,3}$`.

### Admin — nodes (G2–G4)

**G2 `POST /api/admin/nodes`** (`selectable` omitted → `true` only for `ENTRANCE`)

```json
{ "floorId": 4, "code": "ENTRANCE_ANNEX", "name": "Annex Entrance", "type": "ENTRANCE", "x": 2.00, "y": 10.00 }
```

→ `201` admin Node with `"selectable": true`. A `code` already used in the building →
`409 DUPLICATE`; `x` beyond the floor width → `422 GRAPH_RULE_VIOLATION` with
`errors[0].field = "x"`.

**G4 `DELETE /api/admin/nodes/{id}`** for a node with edges and `deleteEdges=false` → `409`:

```json
{
  "type": "https://nexus.app/problems/has-dependents",
  "title": "Resource has dependents",
  "status": 409,
  "detail": "Edges connect to this node. Delete them first, or confirm deleting them with the node.",
  "code": "HAS_DEPENDENTS",
  "requestId": "a3e4f1c0-58d2-4b7e-9f61-2c0b8d7e5a19",
  "details": { "edges": 3, "locations": 0 }
}
```

Retry with `?deleteEdges=true` → `204` (edges and their obstacle history removed in the
same transaction). A node with locations cannot be deleted either way.

### Admin — locations (L2)

**L2 `POST /api/admin/locations`**

```json
{ "floorId": 4, "nodeId": 30, "name": "Chemistry Store", "roomCode": "A01", "type": "ROOM",
  "description": null, "rect": { "x": 10.00, "y": 0.00, "width": 8.00, "depth": 6.00 } }
```

→ `201` admin Location. A node on a different floor → `422`; a rectangle that leaves
the floor → `422 GRAPH_RULE_VIOLATION` with `errors[0].field = "rect.width"` or
`"rect.depth"`; a repeated `roomCode` on the floor → `409 DUPLICATE`.

### Admin — edges (E2–E4)

**E2 `POST /api/admin/edges`** (`bidirectional` and `accessible` default to `true`)

```json
{ "sourceNodeId": 30, "targetNodeId": 31, "type": "CORRIDOR", "label": "Annex corridor", "distanceMeters": 12.50 }
```

→ `201`

```json
{ "id": 31, "buildingId": 2, "sourceNodeId": 30, "targetNodeId": 31, "type": "CORRIDOR", "label": "Annex corridor",
  "distanceMeters": 12.50, "bidirectional": true, "accessible": true, "available": true, "blocked": false,
  "blockedReason": null, "version": 0, "createdAt": "2026-12-05T10:25:00Z", "updatedAt": "2026-12-05T10:25:00Z" }
```

A distance shorter than the straight line between the nodes → `422`:

```json
{
  "type": "https://nexus.app/problems/graph-rule-violation",
  "title": "Graph rule violated",
  "status": 422,
  "detail": "Must be at least 36.00 m (straight-line distance).",
  "code": "GRAPH_RULE_VIOLATION",
  "requestId": "c81f0e2a-6d3b-4a59-8e17-5b9d2f4c7a03",
  "errors": [{ "field": "distanceMeters", "message": "Must be at least 36.00 m (straight-line distance)." }]
}
```

Other E2 outcomes: `STAIRS` with `accessible: true` → `422` (`field: "accessible"`); an
edge already joining the pair in either direction → `409 DUPLICATE`; sending `blocked`
or `available` → `400 MALFORMED_REQUEST` (unknown field — use C1–C3).

**E3 `PUT /api/admin/edges/31`** sends all E2 fields plus `version`; **E4 `DELETE`** → `204`.

### Admin — closures (C1–C5)

**C1 `PATCH /api/admin/edges/2/block`** with `{ "reason": "Floor cleaning until 3 pm" }` → `200`

```json
{
  "edge": { "id": 2, "buildingId": 1, "sourceNodeId": 3, "targetNodeId": 4, "type": "CORRIDOR", "label": "Corridor G West",
            "distanceMeters": 18.00, "bidirectional": true, "accessible": true, "available": true, "blocked": true,
            "blockedReason": "Floor cleaning until 3 pm", "version": 1,
            "createdAt": "2026-12-01T09:00:00Z", "updatedAt": "2026-12-05T10:30:00Z" },
  "affectedRouteCount": 2
}
```

Blocking it again → `200` with `"affectedRouteCount": 0` and the original reason.

**C2 `PATCH /api/admin/edges/2/unblock`** (no body) → `200 { "edge": { …, "blocked": false, "blockedReason": null } }`.

**C3 `PATCH /api/admin/edges/27/availability`** with `{ "available": false }` on the
`Elevator G-1` edge → `200 { "edge": { …, "available": false }, "affectedRouteCount": 1 }`.
On a non-elevator edge → `422 GRAPH_RULE_VIOLATION`.

**C4 `GET /api/admin/closures?buildingId=1`** → `200`

```json
{
  "blockedEdges": [
    { "edge": { "id": 2, "label": "Corridor G West", "blocked": true, "blockedReason": "Floor cleaning until 3 pm", "…": "admin Edge fields" },
      "reason": "Floor cleaning until 3 pm", "blockedAt": "2026-12-05T10:30:00Z", "blockedBy": { "id": 1, "name": "Admin" } }
  ],
  "unavailableElevators": [
    { "id": 27, "label": "Elevator G-1", "available": false, "…": "admin Edge fields" }
  ]
}
```

**C5 `GET /api/admin/obstacles?buildingId=1&edgeId=2&active=false&sort=-createdAt`** → `200`

```json
{
  "items": [
    { "id": 7, "edgeId": 2, "edgeLabel": "Corridor G West", "reason": "Floor cleaning until 3 pm",
      "createdAt": "2026-12-05T10:30:00Z", "createdBy": { "id": 1, "name": "Admin" },
      "resolvedAt": "2026-12-05T15:02:11Z", "resolvedBy": { "id": 1, "name": "Admin" } }
  ],
  "total": 1,
  "limit": 50,
  "offset": 0
}
```

`createdBy` / `resolvedBy` become `null` if that admin account is deleted (DATABASE.md §4.7).

### Shared error cases for every admin endpoint

| Situation | Response |
|---|---|
| No session | `401 UNAUTHENTICATED` |
| Signed in as `USER` | `403 FORBIDDEN` |
| Write without `X-Requested-With: nexus` | `403 CSRF_HEADER_MISSING` |
| Unknown ID in the path | `404 NOT_FOUND` |
| Unknown JSON field or malformed JSON | `400 MALFORMED_REQUEST` |
| Field fails validation (§4.4) | `422 VALIDATION_FAILED` with `errors[]` |
