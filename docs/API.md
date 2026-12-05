# NEXUS — API Specification (API.md)

**Status:** Draft v1.0 — all items in [§15 Decisions Requiring Approval](#15-decisions-requiring-approval) approved by the project owner on 2026-11-29
**Sources of truth:** `PRD.md` (behaviour), `ARCHITECTURE.md` (API architecture §8, security §7/§14), `DATABASE.md` (fields, lengths, constraints)
**Owner:** Person 4 defines and documents; Person 2 implements; Person 1 consumes. Contracts IC4 (REST) and IC5 (real-time) need approval from all three — see `AGENTS.md` §15.

---

## How to read this document

- This document defines **every** API the product needs in MVP. Anything not listed here MUST NOT be built without first adding it here.
- The generated OpenAPI spec (`docs/openapi.json`, ARCHITECTURE §8.1) MUST match this document. If they disagree, fix the code or update this document — never leave them different.
- **[ASSUMPTION]** = default chosen without explicit input. **[DECISION]** = needs approval (§15). **[FUTURE]** = documented, not built.
- Changes relative to earlier documents are listed in §14.

---

## 1. Overview

| Channel | Transport | Used for | Auth |
|---|---|---|---|
| **REST API** | HTTPS, JSON, via the frontend's same-origin `/api` path (Vercel rewrite → backend) | All reads and writes | Session cookie where required |
| **Real-time** | WebSocket + STOMP, direct to backend `wss://…/ws` | Server-to-client pushes: reroutes, edge status, graph changes | None — public data only |
| **Health** | HTTPS `GET /actuator/health` on backend | Hosting platform health checks | None |
| **External APIs** | — | **None in MVP** (§10) | — |
| **Webhooks** | — | **None in MVP** (§11) | — |

The backend is the only component that talks to the database. The frontend never calls the database or any third-party service.

---

## 2. Conventions

### 2.1 General

| Topic | Rule |
|---|---|
| Base path | `/api` (no version prefix in MVP). Breaking changes after launch go to `/api/v2` [FUTURE] |
| Format | Requests and responses `application/json; charset=utf-8`. Errors `application/problem+json` |
| Field names | `camelCase`. Identical to frontend TypeScript types (generated from OpenAPI) |
| IDs | JSON numbers (database `BIGINT`, always below 2⁵³). Human-readable node codes are a separate `code` field |
| Units | Physical quantities carry the unit in the name: `distanceMeters`, `estimatedTimeSeconds`, `elevationMeters`, `averageExecutionTimeMicros`. Plan coordinates `x`, `y` are always metres |
| Enums | Upper-case strings, exactly as in DATABASE.md |
| Timestamps | ISO-8601 UTC with `Z`, e.g. `2026-11-29T12:30:00Z` |
| Nulls | Optional fields are present with `null` (never omitted) in responses |
| Unknown request fields | **Rejected** with `400 MALFORMED_REQUEST` — prevents mass assignment (e.g. sending `role`) and catches contract drift |
| Request body size | Max 64 KB |
| Empty strings | Trimmed; a required text field that is blank after trimming fails validation |
| Caching | All `/api` responses send `Cache-Control: no-store` in MVP [ASSUMPTION] |
| Correlation | Client MAY send `X-Request-Id` (UUID). Backend always returns `X-Request-Id` (echoed or generated) |
| CSRF header | Every `POST`, `PUT`, `PATCH`, `DELETE` MUST include `X-Requested-With: nexus`; otherwise `403 CSRF_HEADER_MISSING` (ARCHITECTURE §7.3) |

### 2.2 Methods and status codes

| Method | Use | Success |
|---|---|---|
| `GET` | Read | `200` |
| `POST` | Create, or run a computation (route, compare, login) | `201` (created, with `Location` header) / `200` (computation) |
| `PUT` | Full update of an admin entity (body includes `version`) | `200` |
| `PATCH` | Single-purpose state change (block, unblock, availability) | `200` |
| `DELETE` | Delete | `204` |

### 2.3 List responses

Admin lists and obstacle history use one envelope:

| Field | Type | Meaning |
|---|---|---|
| `items` | array | Results |
| `total` | number | Total matching rows |
| `limit` | number | Page size used |
| `offset` | number | Offset used |

Query parameters: `limit` (default 50, max 500), `offset` (default 0), `sort` (allowed values listed per endpoint; prefix `-` for descending). Invalid values → `400 INVALID_PARAMETER`.

Public reads (`/buildings`, `/map`, search) return small bounded results and are **not** paginated (§6).

### 2.4 Optimistic locking

Admin entities return `version`. `PUT` requests MUST include the `version` the client last read. If it no longer matches, the backend returns `409 VERSION_CONFLICT` and changes nothing (ARCHITECTURE §5.6).

---

## 3. Authentication and Authorization

### 3.1 Session

| Aspect | Rule |
|---|---|
| Mechanism | Stateless signed JWT (HS256) in cookie `nexus_session` (ARCHITECTURE §7.2) |
| Cookie flags | `HttpOnly`, `Secure` (production), `SameSite=Lax`, `Path=/api`, `Max-Age=28800` (8 h) |
| Token claims | `sub` (user ID), `role`, `iat`, `exp` — no email or name |
| Set by | `POST /api/auth/register`, `POST /api/auth/login` |
| Cleared by | `POST /api/auth/logout` (cookie with `Max-Age=0`) |
| Expiry | 8 h; no refresh. On expiry, protected calls return `401 UNAUTHENTICATED` |
| Bearer header | `Authorization: Bearer <jwt>` accepted **only** in the `local` profile for API tools/tests. Disabled in production |
| JavaScript access | None. The token is never in a response body, URL, or browser storage |

### 3.2 Access levels

| Level | Meaning |
|---|---|
| **Public** | No session needed. Guests and logged-in users get identical responses |
| **Authenticated** | Any valid session (`USER` or `ADMIN`) |
| **Admin** | Valid session with role `ADMIN` |

Enforcement is server-side only: URL rule `/api/admin/**` → Admin, plus a role check in each admin service method (ARCHITECTURE §7.5). Frontend role checks only hide UI.

| Situation | Response |
|---|---|
| No/invalid/expired cookie on Authenticated or Admin endpoint | `401 UNAUTHENTICATED` |
| Valid session, wrong role | `403 FORBIDDEN` |
| Invalid cookie on a Public endpoint | Request is treated as guest (no error); response clears the bad cookie |

---

## 4. Validation and Error Conventions

### 4.1 Error body (RFC 9457 Problem Details)

| Field | Type | Always | Meaning |
|---|---|---|---|
| `type` | string (URI) | ✅ | `https://nexus.app/problems/<code-in-kebab-case>` (documentation URL; need not resolve in MVP) |
| `title` | string | ✅ | Short, human, stable per code |
| `status` | number | ✅ | HTTP status |
| `detail` | string | ✅ | Human-readable explanation safe to show users. For `500`, always the generic text |
| `code` | string | ✅ | Machine code from §4.3 |
| `requestId` | string | ✅ | Same as `X-Request-Id` |
| `errors` | array | Validation only | `[{ "field": "distanceMeters", "message": "Must be at least 12.40 m (straight-line distance)." }]` |
| `details` | object | Some codes | Extra machine-readable data (e.g. dependent counts for `HAS_DEPENDENTS`) |

Example:

```json
{
  "type": "https://nexus.app/problems/graph-rule-violation",
  "title": "Graph rule violated",
  "status": 422,
  "detail": "Stairs must connect nodes on different floors.",
  "code": "GRAPH_RULE_VIOLATION",
  "requestId": "6f1c2a4e-7b0e-4f6a-9a3e-2d1d3a9b8c11",
  "errors": [{ "field": "targetNodeId", "message": "Target node is on the same floor as the source node." }]
}
```

### 4.2 Validation order

1. **Parse** — malformed JSON, wrong types, unknown fields → `400`.
2. **Field rules** — required, lengths, formats, ranges, enums (lengths match DATABASE.md) → `422 VALIDATION_FAILED` with all field errors at once.
3. **Reference checks** — referenced IDs exist and belong to the right building/floor → `404 NOT_FOUND` for the path resource, `422 VALIDATION_FAILED` for body references.
4. **Domain rules** — graph rules (DATABASE §4.5), cross-building route, etc. → `422 GRAPH_RULE_VIOLATION` / `422 INVALID_ROUTE_REQUEST`.
5. **Concurrency / dependency** → `409`.

A database constraint violation that reaches the handler (a missed service check) is mapped by constraint name to the matching `409`/`422` code and logged as a bug — never a `500`.

### 4.3 Error codes (complete)

| HTTP | `code` | When |
|---|---|---|
| 400 | `MALFORMED_REQUEST` | Unparseable JSON, wrong JSON types, unknown fields, body too large |
| 400 | `INVALID_PARAMETER` | Bad query/path parameter (e.g. `limit=0`, unknown `sort`) |
| 401 | `UNAUTHENTICATED` | No valid session for a protected endpoint |
| 401 | `INVALID_CREDENTIALS` | Login failed (same message for unknown email and wrong password) |
| 403 | `FORBIDDEN` | Authenticated but not allowed |
| 403 | `CSRF_HEADER_MISSING` | State-changing request without `X-Requested-With: nexus` |
| 404 | `NOT_FOUND` | Resource in the path doesn't exist |
| 409 | `EMAIL_TAKEN` | Register with an existing email |
| 409 | `VERSION_CONFLICT` | Stale `version` on update |
| 409 | `HAS_DEPENDENTS` | Delete blocked by dependent rows; `details` lists counts |
| 409 | `DUPLICATE` | Unique rule violated (node code, floor level, floor label, building name, room code on floor, edge between same nodes) |
| 422 | `VALIDATION_FAILED` | Field rules failed; see `errors` |
| 422 | `GRAPH_RULE_VIOLATION` | Graph rules (floors, types, straight-line distance, stairs accessibility, availability on non-elevator) |
| 422 | `INVALID_ROUTE_REQUEST` | Route request rule failed (nodes in different buildings, node not selectable and not attached to a location) |
| 429 | `RATE_LIMITED` | Rate limit exceeded; see §9 |
| 500 | `INTERNAL_ERROR` | Unexpected error. Generic `detail` |
| 503 | `SERVICE_UNAVAILABLE` | Database unreachable or startup in progress; `Retry-After` header set |

**Not errors:** "no route found" and "already at destination" are `200` results (§6.3).

### 4.4 Field validation rules (shared)

| Field | Rule |
|---|---|
| `name` (user) | 1–100 chars |
| `email` | 3–254 chars, valid email syntax, trimmed, compared case-insensitively |
| `password` | 8–128 chars (no other composition rules) |
| `buildings.name` | 1–120; `description` ≤ 500; `address` ≤ 250 |
| `floor.level` | Integer −10…200; `name` 1–60; `shortLabel` 1–3 chars, `[A-Z0-9]`; `elevationMeters`, `widthMeters`, `depthMeters` 0.00–999999.99, two decimals, width/depth > 0 |
| `node.code` | `^[A-Z0-9_]{2,40}$`; `name` ≤ 120; `x`, `y` ≥ 0 and within floor size |
| `edge.distanceMeters` | > 0, two decimals, ≥ straight-line 3D distance between nodes; `label` ≤ 80 |
| `location.name` | 1–120; `roomCode` ≤ 20; `description` ≤ 500; `rect` inside floor |
| `reason` (block) | ≤ 200 |
| Search `q` | 1–100 chars after trimming |
| Decimal values | Rejected if more than 2 decimal places |

---

## 5. Endpoint Index

| # | Method | Path | Access | Purpose | PRD ref |
|---|---|---|---|---|---|
| A1 | POST | `/api/auth/register` | Public | Create USER account and start session | FR-AUTH-01/04 |
| A2 | POST | `/api/auth/login` | Public | Start session | FR-AUTH-01 |
| A3 | POST | `/api/auth/logout` | Public | End session (idempotent) | FR-AUTH-05 |
| A4 | GET | `/api/auth/me` | Authenticated | Current user | US-E1 |
| P1 | GET | `/api/buildings` | Public | List buildings | FR-BLD-01 |
| P2 | GET | `/api/buildings/{buildingId}/map` | Public | Everything needed to draw and navigate a building | FR-BLD-02/03 |
| P3 | GET | `/api/locations/search` | Public | Search locations in a building | FR-SRCH-01–04 |
| N1 | GET | `/api/navigation/algorithms` | Public | Supported algorithms | FR-ALG-01 |
| N2 | POST | `/api/navigation/route` | Public | Calculate a route; registers it for live updates | FR-NAV-*, FR-ACC-* |
| N3 | POST | `/api/navigation/compare` | Public | Run Dijkstra and A\* on the same inputs | FR-ALG-02–05 |
| B1 | GET | `/api/admin/buildings` | Admin | List buildings (with versions) | FR-ADM-01 |
| B2 | POST | `/api/admin/buildings` | Admin | Create building | FR-ADM-01 |
| B3 | PUT | `/api/admin/buildings/{id}` | Admin | Update building | FR-ADM-01 |
| B4 | DELETE | `/api/admin/buildings/{id}` | Admin | Delete building (only if it has no floors) | FR-ADM-04 |
| F1 | GET | `/api/admin/floors` | Admin | List floors of a building | FR-ADM-01 |
| F2 | POST | `/api/admin/floors` | Admin | Create floor | FR-ADM-01 |
| F3 | PUT | `/api/admin/floors/{id}` | Admin | Update floor | FR-ADM-01 |
| F4 | DELETE | `/api/admin/floors/{id}` | Admin | Delete floor (only if empty) | FR-ADM-04 |
| L1 | GET | `/api/admin/locations` | Admin | List locations | FR-ADM-01 |
| L2 | POST | `/api/admin/locations` | Admin | Create location | FR-ADM-01 |
| L3 | PUT | `/api/admin/locations/{id}` | Admin | Update location | FR-ADM-01 |
| L4 | DELETE | `/api/admin/locations/{id}` | Admin | Delete location | FR-ADM-01 |
| G1 | GET | `/api/admin/nodes` | Admin | List nodes | FR-ADM-01 |
| G2 | POST | `/api/admin/nodes` | Admin | Create node | FR-ADM-01/03 |
| G3 | PUT | `/api/admin/nodes/{id}` | Admin | Update node | FR-ADM-01/03 |
| G4 | DELETE | `/api/admin/nodes/{id}` | Admin | Delete node (optionally with its edges) | FR-ADM-04 |
| E1 | GET | `/api/admin/edges` | Admin | List edges | FR-ADM-01 |
| E2 | POST | `/api/admin/edges` | Admin | Create edge | FR-ADM-02/03 |
| E3 | PUT | `/api/admin/edges/{id}` | Admin | Update edge | FR-ADM-02/03 |
| E4 | DELETE | `/api/admin/edges/{id}` | Admin | Delete edge | FR-ADM-01 |
| C1 | PATCH | `/api/admin/edges/{id}/block` | Admin | Block corridor; triggers reroutes | FR-OBS-01/05 |
| C2 | PATCH | `/api/admin/edges/{id}/unblock` | Admin | Unblock corridor | FR-OBS-01 |
| C3 | PATCH | `/api/admin/edges/{id}/availability` | Admin | Set elevator available/unavailable; triggers reroutes when unavailable | FR-OBS-02/05 |
| C4 | GET | `/api/admin/closures` | Admin | Current blocked edges and unavailable elevators | FR-ADM-05 |
| C5 | GET | `/api/admin/obstacles` | Admin | Blockage history | DATABASE §4.7 |
| H1 | GET | `/actuator/health` | Public (backend origin) | Liveness/readiness for hosting | ARCH §13.3 |

**Not built** (removed or deferred vs. Blueprint/ARCHITECTURE — see §14): `GET /api/buildings/{id}`, `GET /api/buildings/{id}/floors`, `GET /api/floors/{id}/locations`, `POST/PATCH/DELETE /api/obstacles`, `POST /api/navigation/alternatives` [FUTURE], analytics endpoints [FUTURE], user obstacle reports [FUTURE].

---

## 6. Endpoint Specifications

Shared object shapes are defined once in §6.0 and referenced by name.

### 6.0 Shared objects

**User**

| Field | Type | Notes |
|---|---|---|
| `id` | number | |
| `name` | string | |
| `email` | string | Returned only to the user themselves |
| `role` | `USER` \| `ADMIN` | |

**Building**

| Field | Type |
|---|---|
| `id` | number |
| `name` | string |
| `description` | string \| null |
| `address` | string \| null |

**Floor**

| Field | Type | Notes |
|---|---|---|
| `id` | number | |
| `buildingId` | number | |
| `level` | number | 0 = ground |
| `name` | string | |
| `shortLabel` | string | Floor badge text |
| `elevationMeters` | number | z for 3D and heuristic |
| `widthMeters`, `depthMeters` | number | Plan size |

**Node**

| Field | Type |
|---|---|
| `id` | number |
| `floorId` | number |
| `code` | string |
| `name` | string \| null |
| `type` | `ENTRANCE` \| `JUNCTION` \| `CORRIDOR` \| `ROOM_DOOR` \| `STAIRS` \| `ELEVATOR` |
| `x`, `y` | number (m) |
| `selectable` | boolean |

**Edge**

| Field | Type | Notes |
|---|---|---|
| `id` | number | |
| `sourceNodeId`, `targetNodeId` | number | |
| `type` | `CORRIDOR` \| `DOOR` \| `STAIRS` \| `ELEVATOR` | |
| `label` | string \| null | |
| `distanceMeters` | number | |
| `bidirectional` | boolean | `false` = one-way source → target |
| `accessible` | boolean | |
| `available` | boolean | Only ever `false` for elevators |
| `blocked` | boolean | |
| `blockedReason` | string \| null | From the active obstacle; `null` when not blocked |

**Location**

| Field | Type |
|---|---|
| `id` | number |
| `floorId` | number |
| `nodeId` | number |
| `name` | string |
| `roomCode` | string \| null |
| `type` | `ROOM` \| `LAB` \| `OFFICE` \| `CLASSROOM` \| `RESTROOM` \| `FACILITY` \| `ENTRANCE` \| `OTHER` |
| `description` | string \| null |
| `rect` | `{ x, y, width, depth }` (m) |

**Preferences**

| Field | Type | Default |
|---|---|---|
| `wheelchairAccessible` | boolean | `false` |
| `avoidStairs` | boolean | `false` (forced `true` when `wheelchairAccessible`) |
| `preferElevator` | boolean | `false` |

**Admin variants:** every entity returned by `/api/admin/**` additionally includes `version`, `createdAt`, `updatedAt`. Admin edges also include `buildingId`. Public responses omit these.

---

### 6.1 Auth

#### A1 `POST /api/auth/register`

Request:

| Field | Type | Required |
|---|---|---|
| `name` | string | ✅ |
| `email` | string | ✅ |
| `password` | string | ✅ |

Response `201`: **User** + `Set-Cookie: nexus_session=…`. Role is always `USER`.
Errors: `409 EMAIL_TAKEN`, `422 VALIDATION_FAILED`, `429 RATE_LIMITED`.

#### A2 `POST /api/auth/login`

Request: `email`, `password` (both required).
Response `200`: **User** + `Set-Cookie`.
Errors: `401 INVALID_CREDENTIALS` (identical for unknown email and wrong password, with similar timing), `429 RATE_LIMITED`.

#### A3 `POST /api/auth/logout`

No body. Response `204` and the cookie cleared. Succeeds even with no session.

#### A4 `GET /api/auth/me`

Response `200`: **User**. Guests get `401 UNAUTHENTICATED`; the frontend treats this as "guest" and does **not** redirect for this endpoint (ARCHITECTURE §4.3).

---

### 6.2 Public reads

#### P1 `GET /api/buildings`

Response `200`: `{ "items": [Building, …] }` sorted by name. Unpaginated (MVP has 1 building; cap 100 [ASSUMPTION]).

#### P2 `GET /api/buildings/{buildingId}/map`

The single payload used by Navigate, Explore and Algorithms (PRD FR-BLD-03).

Response `200`:

| Field | Type | Notes |
|---|---|---|
| `building` | Building | |
| `floors` | Floor[] | Sorted by `level` ascending |
| `nodes` | Node[] | |
| `edges` | Edge[] | Includes live `blocked`, `blockedReason`, `available` |
| `locations` | Location[] | |
| `generatedAt` | timestamp | Clients compare with status events received during load |

Errors: `404 NOT_FOUND`.
Size: MVP < 50 KB. If a building exceeds 5,000 nodes this endpoint is split per floor [FUTURE].

#### P3 `GET /api/locations/search`

Query:

| Param | Required | Notes |
|---|---|---|
| `buildingId` | ✅ | |
| `q` | ✅ unless `type` given | 1–100 chars; case-insensitive substring match on name and room code |
| `type` | | One location type; filters results |
| `limit` | | Default 10, max 20 |

Response `200`: `{ "items": [SearchResult, …] }` ordered by: exact room-code match, then name starts with `q`, then name contains `q`, then alphabetical.

SearchResult: `id`, `name`, `roomCode`, `type`, `nodeId`, `floorId`, `floorShortLabel`, `floorName`.

Empty results return `200` with `items: []` (not 404). Errors: `404 NOT_FOUND` (building), `422 VALIDATION_FAILED`.

---

### 6.3 Navigation

#### N1 `GET /api/navigation/algorithms`

Response `200`: `{ "items": [{ "id": "ASTAR", "name": "A*", "default": true }, { "id": "DIJKSTRA", "name": "Dijkstra", "default": false }] }`

#### N2 `POST /api/navigation/route`

Request:

| Field | Type | Required | Notes |
|---|---|---|---|
| `buildingId` | number | ✅ | |
| `sourceNodeId` | number | ✅ | Must be `selectable` or attached to a location (PRD FR-NAV-11) |
| `destinationNodeId` | number | ✅ | Same rule |
| `destinationLocationId` | number | | Names the destination in the final instruction when several locations share a node |
| `algorithm` | `ASTAR` \| `DIJKSTRA` | | Default `ASTAR` |
| `preferences` | Preferences | | Defaults as in §6.0 |
| `previousRouteId` | string (UUID) | | Replaces that active route instead of adding a new one (ARCHITECTURE §6.4) |

Example request:

```json
{
  "buildingId": 1,
  "sourceNodeId": 101,
  "destinationNodeId": 245,
  "destinationLocationId": 31,
  "algorithm": "ASTAR",
  "preferences": { "wheelchairAccessible": false, "avoidStairs": false, "preferElevator": true },
  "previousRouteId": null
}
```

Response `200` — always this shape:

| Field | Type | Notes |
|---|---|---|
| `status` | `FOUND` \| `NO_ROUTE` | |
| `reason` | `UNREACHABLE` \| `NO_ACCESSIBLE_ROUTE` \| null | Set when `NO_ROUTE` |
| `alreadyAtDestination` | boolean | `true` when source = destination (`FOUND`, zero distance, no route registered) |
| `routeId` | string (UUID) \| null | Present when `FOUND` and not `alreadyAtDestination`; use to subscribe to `/topic/routes/{routeId}` |
| `algorithm` | string | |
| `preferences` | Preferences | As applied (e.g. `avoidStairs` forced on) |
| `nodeIds` | number[] | Ordered path |
| `edgeIds` | number[] | Ordered edges, length = `nodeIds.length − 1` |
| `floorIds` | number[] | Floors visited, in order, no repeats in sequence |
| `floorChanges` | number | |
| `distanceMeters` | number | |
| `estimatedTimeSeconds` | number | Integer (PRD D6) |
| `instructions` | Instruction[] | Empty when `NO_ROUTE` |
| `blockedEdgeIds` | number[] | When `NO_ROUTE`, edges currently blocked in the building (helps the UI explain why) |

Instruction:

| Field | Type | Notes |
|---|---|---|
| `index` | number | 0-based |
| `kind` | `START` \| `STRAIGHT` \| `LEFT` \| `RIGHT` \| `SLIGHT_LEFT` \| `SLIGHT_RIGHT` \| `STAIRS_UP` \| `STAIRS_DOWN` \| `ELEVATOR_UP` \| `ELEVATOR_DOWN` \| `ARRIVE` | Drives the icon (DESIGN §6.9) |
| `text` | string | e.g. "Take the elevator to Floor 2" |
| `nodeId` | number | Where the step starts |
| `floorId` | number | Floor of the step |
| `targetFloorId` | number \| null | For stair/elevator steps |
| `distanceMeters` | number | Distance of this step |

Example response (found):

```json
{
  "status": "FOUND",
  "reason": null,
  "alreadyAtDestination": false,
  "routeId": "1b8a0f6e-3c2d-4f7a-8e91-5a4c2b7d9e10",
  "algorithm": "ASTAR",
  "preferences": { "wheelchairAccessible": false, "avoidStairs": false, "preferElevator": true },
  "nodeIds": [101, 102, 110, 210, 245],
  "edgeIds": [501, 502, 520, 530],
  "floorIds": [1, 2],
  "floorChanges": 1,
  "distanceMeters": 42.5,
  "estimatedTimeSeconds": 56,
  "instructions": [
    { "index": 0, "kind": "START", "text": "Start at the Main Entrance", "nodeId": 101, "floorId": 1, "targetFloorId": null, "distanceMeters": 10 },
    { "index": 1, "kind": "RIGHT", "text": "Turn right at the main junction", "nodeId": 102, "floorId": 1, "targetFloorId": null, "distanceMeters": 10 },
    { "index": 2, "kind": "ELEVATOR_UP", "text": "Take the elevator to Floor 1", "nodeId": 110, "floorId": 1, "targetFloorId": 2, "distanceMeters": 4 },
    { "index": 3, "kind": "ARRIVE", "text": "Continue to Computer Networks Lab (201)", "nodeId": 210, "floorId": 2, "targetFloorId": null, "distanceMeters": 18.5 }
  ],
  "blockedEdgeIds": []
}
```

Values are illustrative.

Example response (no accessible route):

```json
{
  "status": "NO_ROUTE",
  "reason": "NO_ACCESSIBLE_ROUTE",
  "alreadyAtDestination": false,
  "routeId": null,
  "algorithm": "ASTAR",
  "preferences": { "wheelchairAccessible": true, "avoidStairs": true, "preferElevator": false },
  "nodeIds": [], "edgeIds": [], "floorIds": [], "floorChanges": 0,
  "distanceMeters": 0, "estimatedTimeSeconds": 0,
  "instructions": [],
  "blockedEdgeIds": [512]
}
```

Errors: `404 NOT_FOUND` (building), `422 VALIDATION_FAILED` (unknown node IDs), `422 INVALID_ROUTE_REQUEST` (nodes in another building or not selectable), `429 RATE_LIMITED`.

Side effects (ARCHITECTURE §5.4): registers the active route; writes `route_history` for `FOUND` with non-zero path. A history write failure does not change the response.

#### N3 `POST /api/navigation/compare`

Request: `buildingId`, `sourceNodeId`, `destinationNodeId`, `preferences` (same rules as N2). No `algorithm`.

Response `200`:

| Field | Type | Notes |
|---|---|---|
| `results` | AlgorithmResult[] | Always two entries: `ASTAR`, then `DIJKSTRA` |
| `sameDistance` | boolean | `true` when both found routes of equal distance (expected always) |
| `runs` | number | Runs per algorithm used for timing (5) |

AlgorithmResult:

| Field | Type |
|---|---|
| `algorithm` | string |
| `status` / `reason` | as N2 |
| `nodeIds`, `edgeIds` | number[] |
| `distanceMeters` | number |
| `pathEdgeCount` | number |
| `exploredNodeCount` | number |
| `exploredNodeIds` | number[] — order of exploration, for animation |
| `discoveredNodes` | DiscoveredNode[] — when each node was first reached, for the frontier outline (DESIGN §9.7) |
| `averageExecutionTimeMicros` | number |

DiscoveredNode: `nodeId` (number), `step` (number) — the node was first reached while expanding the `step`-th explored node (1-based); the source has `step` 0. At animation step *s* (first *s* explored nodes shown), the frontier is every node with `step` ≤ *s* that is not among the first *s* explored nodes. In discovery order.

Not registered as an active route; not recorded in history. Errors as N2.

---

### 6.4 Admin — buildings, floors, locations, nodes, edges

All endpoints in this section: **Admin** access, `X-Requested-With` required on writes, list envelope (§2.3) on `GET`, `version` required on `PUT`.

After every successful write, the backend publishes `GRAPH_CHANGED` to `/topic/buildings/{buildingId}/status` (§7.3).

#### Buildings (B1–B4)

| Endpoint | Request | Response | Notes |
|---|---|---|---|
| B1 `GET /api/admin/buildings` | `sort`: `name` (default), `-updatedAt` | List of admin Building | |
| B2 `POST /api/admin/buildings` | `name`, `description?`, `address?` | `201` admin Building | `409 DUPLICATE` on name |
| B3 `PUT /api/admin/buildings/{id}` | B2 fields + `version` | `200` admin Building | |
| B4 `DELETE /api/admin/buildings/{id}` | — | `204` | `409 HAS_DEPENDENTS` with `details.floors` if floors exist. Deleting a building also deletes its route history (DATABASE §4.8) |

#### Floors (F1–F4)

| Endpoint | Request | Response | Notes |
|---|---|---|---|
| F1 `GET /api/admin/floors?buildingId=` | `buildingId` required; `sort`: `level` (default) | List of admin Floor | |
| F2 `POST /api/admin/floors` | `buildingId`, `level`, `name`, `shortLabel`, `elevationMeters?` (default `level × 4`), `widthMeters`, `depthMeters` | `201` | `409 DUPLICATE` on level/label; `422 GRAPH_RULE_VIOLATION` if elevation order breaks |
| F3 `PUT /api/admin/floors/{id}` | F2 fields except `buildingId` + `version` | `200` | Shrinking width/depth fails `422` if nodes/locations would fall outside |
| F4 `DELETE /api/admin/floors/{id}` | — | `204` | `409 HAS_DEPENDENTS` with `details.nodes`, `details.locations` |

#### Locations (L1–L4)

| Endpoint | Request | Response | Notes |
|---|---|---|---|
| L1 `GET /api/admin/locations?buildingId=&floorId=&type=&q=` | `buildingId` required; `sort`: `name` (default), `roomCode` | List of admin Location | |
| L2 `POST /api/admin/locations` | `floorId`, `nodeId`, `name`, `roomCode?`, `type`, `description?`, `rect` | `201` | Node must be on the same floor (`422`); `409 DUPLICATE` room code on floor |
| L3 `PUT /api/admin/locations/{id}` | L2 fields + `version` | `200` | |
| L4 `DELETE /api/admin/locations/{id}` | — | `204` | No dependents |

#### Nodes (G1–G4)

| Endpoint | Request | Response | Notes |
|---|---|---|---|
| G1 `GET /api/admin/nodes?buildingId=&floorId=&type=&q=` | `buildingId` required; `q` matches code/name; `sort`: `code` (default) | List of admin Node | |
| G2 `POST /api/admin/nodes` | `floorId`, `code`, `name?`, `type`, `x`, `y`, `selectable?` (default `true` for `ENTRANCE`, else `false`) | `201` | `409 DUPLICATE` on code in building |
| G3 `PUT /api/admin/nodes/{id}` | G2 fields + `version` | `200` | Moving a node re-checks distance rules of its edges (`422` lists offending edges in `details.edgeIds`); changing type re-checks stair/elevator edges |
| G4 `DELETE /api/admin/nodes/{id}?deleteEdges=false` | `deleteEdges` boolean, default `false` | `204` | If edges exist and `deleteEdges=false` → `409 HAS_DEPENDENTS` with `details.edges`, `details.locations`. Locations always block deletion. With `deleteEdges=true`, edges (and their obstacle history) are deleted in the same transaction |

#### Edges (E1–E4)

| Endpoint | Request | Response | Notes |
|---|---|---|---|
| E1 `GET /api/admin/edges?buildingId=&floorId=&type=&status=` | `buildingId` required; `floorId` matches edges touching that floor; `status`: `OPEN` \| `BLOCKED` \| `UNAVAILABLE`; `sort`: `id` (default), `label` | List of admin Edge | |
| E2 `POST /api/admin/edges` | `sourceNodeId`, `targetNodeId`, `type`, `label?`, `distanceMeters`, `bidirectional?` (default `true`), `accessible?` (default `true`; must be `false` for `STAIRS`) | `201` | Building is taken from the nodes. All DATABASE §4.5 rules → `422 GRAPH_RULE_VIOLATION`; `409 DUPLICATE` for an existing edge between the pair |
| E3 `PUT /api/admin/edges/{id}` | E2 fields + `version` | `200` | `blocked` and `available` cannot be set here (unknown fields → `400`); use C1–C3 |
| E4 `DELETE /api/admin/edges/{id}` | — | `204` | Active routes using the edge are rerouted as for a block [ASSUMPTION] |

Validation-only calls (dry runs) are not provided; the create/update responses are the validation.

---

### 6.5 Admin — closures

#### C1 `PATCH /api/admin/edges/{id}/block`

Request: `{ "reason": "Floor cleaning until 3 pm" }` (`reason` optional, ≤ 200).

Response `200`:

| Field | Type |
|---|---|
| `edge` | admin Edge (now `blocked: true`) |
| `affectedRouteCount` | number — active routes that will be recalculated |

Behaviour (ARCHITECTURE §6.3): in one transaction set `blocked = true` and create the active obstacle; after commit, publish `EDGE_STATUS_CHANGED` and recalculate affected routes. **Idempotent:** blocking an already-blocked edge returns `200` with `affectedRouteCount: 0` and does not change the existing reason (use unblock + block to change it).

#### C2 `PATCH /api/admin/edges/{id}/unblock`

No body. Response `200`: `{ "edge": admin Edge }`. Resolves the active obstacle (`resolved_at`, `resolved_by`). Publishes `EDGE_STATUS_CHANGED`; does not change active routes. Idempotent.

#### C3 `PATCH /api/admin/edges/{id}/availability`

Request: `{ "available": false }`.
Response `200`: `{ "edge": admin Edge, "affectedRouteCount": n }`.
Only for `ELEVATOR` edges; others → `422 GRAPH_RULE_VIOLATION`. Setting `false` triggers rerouting like C1; setting `true` only publishes the status. Idempotent.

#### C4 `GET /api/admin/closures?buildingId=`

Response `200`:

| Field | Type |
|---|---|
| `blockedEdges` | `[{ edge: admin Edge, reason, blockedAt, blockedBy: { id, name } \| null }]` |
| `unavailableElevators` | `[admin Edge]` |

Unpaginated (bounded by edge count).

#### C5 `GET /api/admin/obstacles?buildingId=&edgeId=&active=`

List envelope. `active`: `true` / `false` / omitted (all). `sort`: `-createdAt` (default).

Item: `id`, `edgeId`, `edgeLabel`, `reason`, `createdAt`, `createdBy: { id, name } | null`, `resolvedAt`, `resolvedBy: { id, name } | null`.

---

### 6.6 Health

#### H1 `GET /actuator/health` (backend origin, not proxied under `/api`)

Response `200 { "status": "UP" }` or `503 { "status": "DOWN" }`. Includes database connectivity. No component details, versions or environment data. All other actuator endpoints are disabled.

---

## 7. Real-Time API (STOMP over WebSocket)

### 7.1 Connection

| Item | Rule |
|---|---|
| URL | `NEXT_PUBLIC_WS_URL` (e.g. `wss://nexus-api.onrender.com/ws`) — native WebSocket, STOMP 1.2, no SockJS |
| Auth | None. Only public data flows over this channel |
| Origin check | Handshake rejected unless `Origin` is in `NEXUS_ALLOWED_ORIGINS` |
| Heartbeats | 10 s in both directions |
| Client → server application messages | **None.** All `SEND` frames are rejected (error frame, connection closed) |
| Allowed subscriptions | Only `/topic/buildings/{id}/status` and `/topic/routes/{uuid}`; any other destination is rejected |
| Limits | Max 20 subscriptions per connection; max 5 connections per IP; max frame 16 KB |
| Reconnect | Client backoff 1 s, 2 s, 5 s, then every 10 s; after reconnect, re-subscribe, re-fetch `/map`, re-request the route with `previousRouteId` (ARCHITECTURE §4.4) |

### 7.2 Active-route lifecycle

- Created by N2. Subscribing to `/topic/routes/{routeId}` keeps it alive.
- Removed on unsubscribe, on disconnect of the subscribing session, on replacement via `previousRouteId`, or 2 hours after creation.
- A route that is never subscribed to is removed after 2 minutes [ASSUMPTION].
- Lost on backend restart; clients recover by reconnecting (§7.1).

### 7.3 Messages

All messages are JSON with a `type` field and a `sentAt` timestamp.

**`/topic/buildings/{buildingId}/status`**

| `type` | Fields | When |
|---|---|---|
| `EDGE_STATUS_CHANGED` | `edgeId`, `blocked`, `available`, `blockedReason` | After C1, C2, C3 |
| `GRAPH_CHANGED` | — | After any admin write in §6.4 for this building; clients re-fetch `/map` |

**`/topic/routes/{routeId}`**

| `type` | Fields | When |
|---|---|---|
| `REROUTED` | `route` (full N2 response, with a **new** `routeId`), `causeEdgeId`, `causeLabel` | Active route affected by a closure and a new route was found. Client unsubscribes from the old ID and subscribes to the new one |
| `NO_ROUTE` | `reason` (`UNREACHABLE` \| `NO_ACCESSIBLE_ROUTE` \| `RECALCULATION_FAILED`), `causeEdgeId`, `causeLabel` | No alternative found, or recalculation failed. The active route is removed |

The STOMP message schemas are not in OpenAPI; they are maintained in this section and mirrored by hand in `frontend/src/lib/realtime/types.ts` (ARCHITECTURE §8.5).

---

## 8. Authorization Matrix

| Endpoint group | Guest | USER | ADMIN |
|---|:-:|:-:|:-:|
| A1–A3 register / login / logout | ✅ | ✅ | ✅ |
| A4 me | 401 | ✅ | ✅ |
| P1–P3 public reads | ✅ | ✅ | ✅ |
| N1–N3 navigation | ✅ | ✅ | ✅ |
| B, F, L, G, E, C admin | 401 | 403 | ✅ |
| STOMP subscriptions | ✅ | ✅ | ✅ |
| H1 health | ✅ | ✅ | ✅ |

Every admin endpoint has an integration test asserting `401` for guests and `403` for `USER` (PRD SC-10).

---

## 9. Rate Limiting

In-memory, per backend instance (single instance in MVP, ARCHITECTURE §17). Fixed 1-minute windows unless stated. [ASSUMPTION — values tuned after the demo]

| Scope | Limit | Key |
|---|---|---|
| A2 login — failures | 5 per 15 min | Account (lower-cased email) |
| A2 login — all attempts | 20 per 15 min | Client IP |
| A1 register | 5 per hour | Client IP |
| P3 search | 120 / min | Client IP |
| N2 route | 30 / min | Client IP |
| N3 compare | 10 / min | Client IP |
| P1, P2 reads | 60 / min | Client IP |
| Admin writes (POST/PUT/PATCH/DELETE under `/api/admin`) | 120 / min | User ID |
| WebSocket connections | 5 concurrent | Client IP |

Responses:
- Every rate-limited endpoint returns `RateLimit-Limit`, `RateLimit-Remaining`, `RateLimit-Reset` headers.
- On exceed: `429 RATE_LIMITED` with `Retry-After` (seconds). The frontend shows the PRD §10.7 message for login and a generic "Please wait a moment" toast elsewhere.

Client IP: taken from `X-Forwarded-For` using only the hops added by trusted proxies (Vercel, then Render), configured by `NEXUS_TRUSTED_PROXY_HOPS`. The left-most, client-supplied value is never trusted blindly → [DECISION AP2].

---

## 10. External APIs and Integrations

### 10.1 Runtime integrations

**None.** In MVP the backend makes no outbound calls except to PostgreSQL, and the frontend makes no third-party calls (fonts are self-hosted, no analytics). This is deliberate (ARCHITECTURE §11).

### 10.2 Platform integrations

| Integration | Direction | Contract | Failure handling |
|---|---|---|---|
| Vercel rewrite `/api/*` → backend | Browser → Vercel → backend | Path, method, body, cookies and headers forwarded unchanged; `X-Forwarded-For` appended | Backend unreachable → Vercel returns 502/504; frontend shows the "Can't reach NEXUS servers" banner (PRD §10.1) |
| Render health check | Render → `/actuator/health` | `200` = healthy | Repeated `503` → Render restarts the instance |
| Managed PostgreSQL | Backend → DB over TLS | JDBC | See §13.2 |
| GitHub → Vercel/Render deploys | Platform Git integrations | No custom webhooks or secrets in the repo | Failed deploy keeps previous version live |

### 10.3 Future integrations [FUTURE]

Any future external API (email for password reset, error tracking, indoor positioning) MUST:
- be called only from the backend, with credentials in backend environment variables;
- have a timeout (≤ 5 s), at most 2 retries with backoff for idempotent calls, and a circuit breaker or simple failure counter;
- never be on the critical path of route calculation; navigation must work when it is down;
- receive only the minimum personal data and be documented in this section before use.

---

## 11. Webhooks

**None in MVP** — NEXUS neither sends nor receives webhooks.

If an inbound webhook is ever added [FUTURE], it MUST:
1. Use a dedicated path `/api/webhooks/{provider}`, outside session auth and CSRF header rules.
2. Verify an HMAC-SHA256 signature over the raw body with a per-provider secret from environment variables, using constant-time comparison.
3. Reject requests older than 5 minutes (signed timestamp) to prevent replay.
4. De-duplicate by the provider's event ID (idempotent processing).
5. Respond `2xx` quickly and process asynchronously; log failures without logging payload personal data.

---

## 12. Environment Variables

### 12.1 Frontend

| Variable | Exposed to browser | Secret | Purpose |
|---|:-:|:-:|---|
| `NEXUS_API_ORIGIN` | ❌ (build/server only) | No | Target of the `/api` rewrite |
| `NEXT_PUBLIC_WS_URL` | ✅ | No | STOMP endpoint URL |

Rule: only variables prefixed `NEXT_PUBLIC_` reach the browser, and **no secret may ever use that prefix**. The frontend holds no secrets at all.

### 12.2 Backend

| Variable | Required | Secret | Default | Purpose |
|---|:-:|:-:|---|---|
| `SPRING_PROFILES_ACTIVE` | ✅ | | — | `local` \| `prod` |
| `NEXUS_DB_URL` | ✅ | | — | JDBC URL incl. TLS mode |
| `NEXUS_DB_USERNAME` / `NEXUS_DB_PASSWORD` | ✅ | ✅ | — | Runtime role (`nexus_app`) |
| `NEXUS_DB_MIGRATION_USERNAME` / `NEXUS_DB_MIGRATION_PASSWORD` | | ✅ | runtime role | Migration role (`nexus_owner`, DATABASE DB2) |
| `NEXUS_JWT_SECRET` | ✅ | ✅ | — | ≥ 32 random bytes, base64 |
| `NEXUS_JWT_TTL` | | | `PT8H` | Session lifetime |
| `NEXUS_COOKIE_SECURE` | | | `true` | `false` only in `local` |
| `NEXUS_ALLOWED_ORIGINS` | ✅ | | — | Frontend origin(s), comma-separated; used for WS origin check and CORS |
| `NEXUS_TRUSTED_PROXY_HOPS` | | | `2` (prod), `0` (local) | Client-IP resolution for rate limiting |
| `NEXUS_ADMIN_EMAIL` / `NEXUS_ADMIN_PASSWORD` | ✅ first run | ✅ | — | Admin bootstrap |
| `NEXUS_DEMO_USER_EMAIL` / `NEXUS_DEMO_USER_PASSWORD` | | ✅ | — | Optional demo user |
| `NEXUS_SEED_SAMPLE_DATA` | | | `false` | Load the demo building |
| `NEXUS_API_DOCS_ENABLED` | | | `false` | Swagger UI / OpenAPI endpoint (on in `local`) |
| `NEXUS_WALKING_SPEED_MPS` | | | `1.2` | PRD D6 |
| `NEXUS_ELEVATOR_PENALTY_S` | | | `20` | PRD D6 |
| `NEXUS_STAIRS_PENALTY_S` | | | `10` | PRD D6 |
| `NEXUS_PREFER_ELEVATOR_STAIR_PENALTY_M` | | | `15` | PRD D4 |
| `NEXUS_ACTIVE_ROUTE_TTL` | | | `PT2H` | §7.2 |

Startup fails with a clear message if a required variable is missing, the JWT secret is too short, or `NEXUS_COOKIE_SECURE=false` in `prod`.

---

## 13. Data Privacy and Failure Handling

### 13.1 Privacy rules per API

| Rule | Application |
|---|---|
| Minimum data out | Public endpoints return building data only. `User` is returned only to its owner. `password_hash` is never mapped to any DTO |
| Minimum data in | No endpoint accepts location, device, or contact data beyond registration fields |
| No personal data in URLs | Emails and names only in request bodies. Query strings carry IDs, search terms and filters |
| No tracking | No cookies other than `nexus_session`; no analytics beacons |
| Route history | Written server-side; no read endpoint in MVP; `user_id` stored only for logged-in users |
| Admin identity exposure | `createdBy` / `blockedBy` names appear only in admin responses |
| Logging | Request logs record method, path template, status, duration, request ID, user ID (if any). Never bodies, cookies, `Authorization`, passwords, emails, or search query text [ASSUMPTION — search text omitted to be safe] |
| Error bodies | Never include stack traces, SQL, entity names or internal IDs of other users |
| API docs | Disabled in production (`NEXUS_API_DOCS_ENABLED=false`) |

### 13.2 Failure handling

| Failure | Backend behaviour | Client behaviour |
|---|---|---|
| Database unreachable / pool exhausted | `503 SERVICE_UNAVAILABLE` with `Retry-After: 5`; connection acquisition timeout 3 s; query timeout 5 s | Banner with Retry; GETs MAY auto-retry once after 2 s |
| Request takes too long | Server work bounded by query timeouts; route calculation bounded by graph size | Client timeout 10 s → "Couldn't reach NEXUS" with Retry |
| Route history insert fails | Logged; response unaffected | — |
| Real-time publish fails | Logged; REST response unaffected | Clients reconcile on next `/map` fetch or reconnect |
| One reroute fails among many | Others continue; failed route gets `NO_ROUTE` with `RECALCULATION_FAILED` | Shows the "route blocked" banner and lets the user request again |
| WebSocket down | REST continues to work fully | Live indicator "Reconnecting…"; on reconnect re-fetch and re-request (§7.1) |
| Backend restart | Active routes lost; in-memory rate counters reset | Reconnect logic restores routes |
| Concurrent admin edits | `409 VERSION_CONFLICT` | "Changed by someone else — reload" (DESIGN §6) |
| Duplicate submit (double click) | Creates are not idempotent | Frontend disables the button while pending (DESIGN §6.1) |
| Retried closure calls | C1–C3 idempotent | Safe to retry |
| Unexpected exception | `500 INTERNAL_ERROR`, generic detail, full trace in logs with request ID | Generic error state showing the request ID |

### 13.3 Retry policy (client)

| Request type | Automatic retry |
|---|---|
| `GET` | Once, after 2 s, on network error / `502` / `503` / `504` |
| `POST /navigation/route`, `/compare` | Once on network error only (safe: a duplicate route is replaced via `previousRouteId` or expires) |
| `PATCH` closures | Once on network error (idempotent) |
| Other `POST` / `PUT` / `DELETE` | Never automatically; user retries |
| `4xx` | Never |

---

## 14. Changes Relative to ARCHITECTURE.md and the Blueprint

| # | Change | Reason |
|---|---|---|
| X1 | Removed `GET /api/buildings/{id}`, `/buildings/{id}/floors`, `/floors/{id}/locations` | Fully covered by `/buildings/{id}/map` and admin lists; fewer endpoints to build and test |
| X2 | Admin lists use query filters (`/api/admin/floors?buildingId=`) instead of nested paths | One consistent pattern for all admin entities |
| X3 | Route request uses numeric `sourceNodeId`/`destinationNodeId` (Blueprint used string codes) plus optional `destinationLocationId` | Matches DATABASE D9 numeric IDs; location ID names the arrival step |
| X4 | Field names spell out units (`distanceMeters`, `estimatedTimeSeconds`) | Matches Blueprint example names; avoids ambiguity |
| X5 | `REROUTED` carries a new `routeId` | Each route version is a distinct active route; simpler registry |
| X6 | `GET /api/auth/me` returns `401` for guests | Standard; frontend treats it as guest state |
| X7 | Edge delete reroutes affected active routes | Otherwise users could follow a deleted corridor |
| X8 | Unknown JSON fields rejected | Mass-assignment protection, contract-drift detection |

---

## 15. Decisions Requiring Approval

| # | Decision | Options | Recommendation | Status |
|---|---|---|---|---|
| **AP1** | Reject unknown JSON fields | (a) Reject (`400`) · (b) Ignore | **(a)** — frontend and backend deploy together; safer | ✅ **Approved** — (a) Reject (`400`) |
| **AP2** | Client IP for rate limiting | (a) Trusted-hop count from `X-Forwarded-For` · (b) Rate-limit by account/route only, ignore IP | **(a)**, verified against the real Vercel → Render header chain during deployment | ✅ **Approved** — (a) Trusted-hop count from `X-Forwarded-For` |
| **AP3** | Rate-limit values | Values in §9 · stricter · looser | Approve §9 for MVP; revisit after the demo | ✅ **Approved** — §9 values for MVP |
| **AP4** | Search ranking | (a) Code match → prefix → contains → alphabetical · (b) Alphabetical only | **(a)** | ✅ **Approved** — (a) |
| **AP5** | Edge delete behaviour for active routes | (a) Reroute like a block · (b) Do nothing | **(a)** | ✅ **Approved** — (a) Reroute like a block |
| **AP6** | Remove the per-floor and per-building detail endpoints (X1) | (a) Remove · (b) Keep as in Blueprint | **(a)** | ✅ **Approved** — (a) Remove |

---

## 16. Change Log

| Version | Date | Change |
|---|---|---|
| 1.1 | 2026-12-06 | N3 AlgorithmResult: added `discoveredNodes` (DiscoveredNode) for the Algorithms-page frontier outline — added by Person 3 with the project owner's go-ahead; **needs Person 4 (owner) and Person 2 review** |
| — | 2026-11-29 | All decisions in §15 approved by the project owner with the recommended options |
| 1.0 | 2026-11-29 | Initial API specification derived from PRD.md, ARCHITECTURE.md and DATABASE.md v1.0 |
| — | 2026-12-01 | §7 real-time contract (IC5, IMPLEMENTATION_PLAN T16.1) approved by Person 1 (consumer); mirrored in `frontend/src/lib/realtime/types.ts` (T16.9) |
| — | 2026-12-02 | All §5 endpoints and §7 STOMP implemented by Person 2; `docs/openapi.json` generated from code and checked by `OpenApiContractTest`. Clarifications for review: N2 instructions end with an `ARRIVE` step at the destination node (`distanceMeters: 0`, "Arrive at …"); after a stair/elevator ride a `STRAIGHT` "Continue on <floor>" step starts at the landing; `alreadyAtDestination` routes carry one `ARRIVE` step. Validation order follows §4.2, so a body that breaks a graph rule gets `422` before a duplicate `409` |
