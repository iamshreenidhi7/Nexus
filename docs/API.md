# API.md — NEXUS API & Integration Contract

| Field | Value |
|---|---|
| Product | NEXUS — Indoor Navigation & Path Optimization |
| Document | API source of truth (REST, WebSocket, auth, errors, limits, integrations) |
| Version | 1.0 (Draft for approval) |
| Depends on | `PRD.md` v1.0, `ARCHITECTURE.md` v1.0, `DATABASE.md` v1.0 |
| Last updated | 2026-11-29 |

### How to use this document

- This file defines the **contract** between the frontend and the backend. The backend's generated OpenAPI spec must match it; frontend types are generated from that spec (ARCHITECTURE.md §2.2). A contract change updates this file, the backend and the regenerated types in one pull request.
- JSON examples show **shape**, not real data.
- **[API-n]** = decision requiring owner approval; the recommended option applies until changed.
- "Public" = no authentication. "Admin" = signed-in admin with the listed authority (ARCHITECTURE.md §8.2).

---

## 1. Communication Overview

| Channel | Direction | Purpose |
|---|---|---|
| **REST over HTTPS** `/api/v1/**` | Browser → backend | All reads, route calculation, Lab comparison, admin changes |
| **WebSocket (STOMP)** `/ws` | Backend → browser (receive-only) | Graph-change events for live rerouting (PRD FR-43) |
| **Health** `/actuator/health` | Platform → backend | Liveness/readiness checks |
| **In-process** (not a network API) | Backend internal | Services → routing engine (`PathfindingAlgorithm` interface); after-commit events → GraphRegistry → WebSocket publisher (ARCHITECTURE.md §3.3) |
| **Database** | Backend → PostgreSQL | JDBC over TLS (DATABASE.md) |

There are **no external third-party APIs, no outbound integrations and no webhooks** in MVP (§11, §12). The frontend and backend are served from **one origin** (ARCHITECTURE.md AD-1), so production needs no CORS.

---

## 2. General Conventions

| Topic | Rule |
|---|---|
| Base URL | `https://{host}/api/v1` (relative `/api/v1` from the frontend) |
| Versioning | Path version `v1`. Within v1 only **additive** changes (new optional fields, new endpoints, new enum values documented as "clients must tolerate unknown values"). Breaking changes → `/api/v2` |
| Content type | `application/json; charset=utf-8` for requests and responses, except floor-plan upload (`multipart/form-data`) and floor-plan download (image) |
| Field naming | `camelCase`. Same names in API, OpenAPI and TypeScript types (PRD NFR-13) |
| Identifiers | **Buildings, floors, closures:** numeric `id` (JSON number). **Graph entities** (nodes, edges, elevator shafts, locations): `code` string, unique within a building (DATABASE.md §2). Floors are also referenced by `level` inside a building |
| Units | Distances in **metres** (`…Meters`), durations in **seconds** (`…Seconds`, integer, rounded half-up), engine cost in **milliseconds** (`costMs`, integer) where exact comparison matters (Lab only) |
| Time | ISO-8601 with `Z` (UTC), e.g. `2026-11-29T10:30:00Z`. Building time zone is provided as `timeZone` for display |
| Booleans | Explicit `true`/`false`; never `0/1` or strings |
| Nulls | Optional fields with no value are **omitted** in responses; in PATCH requests, `null` means "clear this field" where allowed |
| Enums | Upper snake case (`ELEVATOR_STOP`). Values listed in DATABASE.md §5 |
| Unknown request fields | Rejected with `400 VALIDATION_ERROR` (catches client typos) |
| Correlation | Every response carries `X-Request-Id` (echoed from the request if it is a UUID, otherwise generated). Errors include it as `correlationId` |
| Optimistic locking | Editable resources expose `lockVersion`; updates must send it back (§5.4) |
| Graph version | Every response that depends on the routing graph includes `graphVersion` (PRD FR-42) |
| Compression | Responses ≥ 1 KB are gzip-compressed when the client accepts it |

### 2.1 Standard response headers

| Header | Value |
|---|---|
| `X-Request-Id` | Correlation ID |
| `Cache-Control` | `no-store` for admin, auth and route responses; `no-cache` (revalidate) for public GETs (§9) |
| `ETag` | On cacheable public GETs (§9) |
| Security headers | CSP, HSTS, `X-Content-Type-Options`, `Referrer-Policy`, `Permissions-Policy` (ARCHITECTURE.md §10.3) |
| `RateLimit-Limit`, `RateLimit-Remaining`, `RateLimit-Reset` | On rate-limited endpoints (§10) |

---

## 3. Authentication & Authorization

### 3.1 Model

| Actor | How identified | Access |
|---|---|---|
| Visitor | Anonymous — no cookie, no token | Public endpoints only |
| Admin | Server-side session cookie after login (ARCHITECTURE.md §8.1) | Public + admin endpoints, per authority |

There are **no API keys, bearer tokens or client secrets** anywhere in the frontend. The only browser credentials are the `HttpOnly` session cookie (unreadable by JavaScript) and the CSRF token (not a secret from the user; it proves same-origin).

### 3.2 Cookies

| Cookie | Set by | Attributes | Purpose |
|---|---|---|---|
| `NEXUS_SESSION` | `POST /auth/login` | `HttpOnly; Secure; SameSite=Lax; Path=/` (no `Domain`) | Session identifier (Spring Session JDBC) |
| `XSRF-TOKEN` | `GET /auth/csrf` and refreshed after login/logout | `Secure; SameSite=Lax; Path=/` (readable by JS) | CSRF token value |

`Secure` is off only in the `dev` profile (`http://localhost`).

### 3.3 CSRF

- Required on **every unsafe method** (`POST`, `PUT`, `PATCH`, `DELETE`) under `/api/v1/**`, including `POST /auth/login` (prevents login CSRF) and public `POST /routes` and `POST /lab/compare`.
- The client reads `XSRF-TOKEN` and sends it in the `X-XSRF-TOKEN` header.
- The frontend calls `GET /auth/csrf` once on app start to obtain the cookie.
- Missing/invalid token → `403 CSRF_INVALID`; the client refreshes the token once and retries the request.

### 3.4 Authorization

| Authority | Granted to | Covers |
|---|---|---|
| `MAP_EDIT` | ADMIN | Buildings, floors, floor plans, map entities, import/export |
| `CLOSURE_MANAGE` | ADMIN | Create, edit, end closures |
| `AUDIT_VIEW` | ADMIN | Activity log |

Rules (enforced server-side only):
1. **Deny by default.** Any path not listed in §4 returns `404` (unknown) or `403` (known but not permitted).
2. URL-level: `/api/v1/admin/**` and `GET /auth/me` require an authenticated session.
3. Method-level: each admin service operation checks its authority — a second layer independent of URL rules.
4. Unauthenticated → `401 UNAUTHORIZED`; authenticated without authority → `403 FORBIDDEN`.
5. Public responses use **public DTOs** that never contain admin-only fields (DATABASE.md §8.1).

### 3.5 Session lifetime

Absolute 8 h, idle 60 min (ARCHITECTURE.md §8.1). Any authenticated request resets the idle timer. `GET /auth/me` returns both expiry times so the UI can warn 2 minutes before idle expiry (DESIGN.md §11.2); choosing "Stay signed in" simply calls `GET /auth/me`.

---

## 4. Endpoint Catalogue

| # | Method | Path | Auth | Purpose | PRD |
|---|---|---|---|---|---|
| **Auth** |
| A1 | GET | `/auth/csrf` | Public | Issue CSRF cookie; `204` | — |
| A2 | POST | `/auth/login` | Public | Sign in; start session | US-20 |
| A3 | POST | `/auth/logout` | Admin | End session; `204` | US-20 |
| A4 | GET | `/auth/me` | Admin | Current admin, authorities, session expiry | US-20 |
| **Public read** |
| P1 | GET | `/buildings` | Public | List buildings | FR-01 |
| P2 | GET | `/buildings/{buildingId}` | Public | Building details | FR-01 |
| P3 | GET | `/buildings/{buildingId}/map` | Public | Map bundle for rendering and client-side lookup | FR-02 |
| P4 | GET | `/buildings/{buildingId}/version` | Public | Current `graphVersion` (reconnect check) | FR-46 |
| P5 | GET | `/buildings/{buildingId}/locations/search` | Public | Destination search | FR-10, FR-11 |
| P6 | GET | `/buildings/{buildingId}/closures` | Public | Active / scheduled closures (public fields) | US-07 |
| P7 | GET | `/floors/{floorId}/plan` | Public | Floor-plan image (SHOULD) | FR-04 |
| **Routing** |
| R1 | POST | `/routes` | Public | Calculate a route | FR-27–FR-39 |
| R2 | GET | `/routes/algorithms` | Public | Supported algorithms and default | FR-30 |
| R3 | POST | `/lab/compare` | Public | Run Dijkstra and A* on the same input | FR-50–FR-54 |
| **Admin — buildings & floors** (`MAP_EDIT`) |
| B1 | POST | `/admin/buildings` | Admin | Create empty building | FR-64 |
| B2 | PATCH | `/admin/buildings/{buildingId}` | Admin | Edit building | FR-64 |
| B3 | DELETE | `/admin/buildings/{buildingId}` | Admin | Delete building (DATABASE.md §7.4) | FR-64 |
| B4 | POST | `/admin/buildings/{buildingId}/floors` | Admin | Create floor | FR-64 |
| B5 | PATCH | `/admin/floors/{floorId}` | Admin | Edit floor | FR-64 |
| B6 | DELETE | `/admin/floors/{floorId}` | Admin | Delete floor (only if it has no nodes) | FR-64 |
| B7 | PUT | `/admin/floors/{floorId}/plan` | Admin | Upload / replace floor-plan image and alignment (SHOULD) | FR-04 |
| B8 | DELETE | `/admin/floors/{floorId}/plan` | Admin | Remove floor plan (SHOULD) | FR-04 |
| **Admin — map data** (`MAP_EDIT`) |
| M1 | GET | `/admin/buildings/{buildingId}/nodes` | Admin | List nodes (paginated, filterable) | FR-64, FR-66 |
| M2 | GET | `/admin/buildings/{buildingId}/edges` | Admin | List edges | FR-64 |
| M3 | GET | `/admin/buildings/{buildingId}/locations` | Admin | List locations | FR-64 |
| M4 | GET | `/admin/buildings/{buildingId}/shafts` | Admin | List elevator shafts | FR-64 |
| M5 | PATCH | `/admin/buildings/{buildingId}/nodes/{code}` | Admin | Edit node | FR-64 |
| M6 | PATCH | `/admin/buildings/{buildingId}/edges/{code}` | Admin | Edit edge | FR-64 |
| M7 | PATCH | `/admin/buildings/{buildingId}/locations/{code}` | Admin | Edit location | FR-64 |
| M8 | PATCH | `/admin/buildings/{buildingId}/shafts/{code}` | Admin | Edit shaft | FR-64 |
| M9 | DELETE | `/admin/buildings/{buildingId}/{nodes\|edges\|locations\|shafts}/{code}` | Admin | Delete entity | FR-65 |
| **Admin — import / export** (`MAP_EDIT`) |
| I1 | POST | `/admin/buildings/import:validate` | Admin | Dry-run validation; writes nothing | FR-61, FR-62 |
| I2 | POST | `/admin/buildings/import` | Admin | Transactional import (create, or replace with `?buildingId=`) | FR-60, FR-61 |
| I3 | GET | `/admin/buildings/{buildingId}/export` | Admin | Export in import format (SHOULD) | FR-63 |
| **Admin — closures** (`CLOSURE_MANAGE`) |
| C1 | GET | `/admin/closures` | Admin | List closures (filter by building, status; paginated) | US-23 |
| C2 | POST | `/admin/closures` | Admin | Create closure | US-21, FR-40 |
| C3 | GET | `/admin/closures/{closureId}` | Admin | Closure details | US-23 |
| C4 | PATCH | `/admin/closures/{closureId}` | Admin | Edit reason / end time | US-22 |
| C5 | POST | `/admin/closures/{closureId}/end` | Admin | End now (or cancel a scheduled closure) | US-23 |
| **Admin — activity** (`AUDIT_VIEW`) |
| L1 | GET | `/admin/audit` | Admin | Activity log (SHOULD) | US-26 |
| **Operational** |
| O1 | GET | `/actuator/health` | Public | Status only (`UP`/`DOWN`), no details | NFR-12 |
| O2 | GET | `/api/v1/openapi.json`, `/swagger-ui` | Public in dev/test; **Admin in prod** | API documentation | NFR-13 |

Deliberately **not** provided (PRD scope): visitor registration, alternative routes, visitor obstacle reports, analytics endpoints, admin-user management, individual node/edge **creation** (done via import — PRD D-5).

---

## 5. Request & Response Formats

### 5.1 Auth

**A2 `POST /auth/login`**

Request:
```json
{ "username": "facility.admin", "password": "••••••••••••" }
```

| Field | Rules |
|---|---|
| username | required; trimmed and lower-cased; 3–40 chars `[a-z0-9._-]` |
| password | required; 1–128 chars (length not otherwise validated at login) |

Responses:
- `200` — body as A4; new `NEXUS_SESSION` cookie (session ID rotated to prevent fixation); new `XSRF-TOKEN`.
- `401 INVALID_CREDENTIALS` — same message for unknown user, wrong password and disabled account.
- `423 ACCOUNT_LOCKED` — after 5 failures; `details.retryAfterSeconds`. (Returned only after a correct-format attempt on a locked account; does not reveal whether the username exists beyond what lockout implies.)

**A4 `GET /auth/me`** → `200`
```json
{
  "username": "facility.admin",
  "role": "ADMIN",
  "authorities": ["MAP_EDIT", "CLOSURE_MANAGE", "AUDIT_VIEW"],
  "sessionExpiresAt": "2026-11-29T18:30:00Z",
  "idleExpiresAt": "2026-11-29T11:30:00Z"
}
```

### 5.2 Public read

**P1 `GET /buildings`** → `200`
```json
{
  "items": [
    { "id": 1, "code": "DEMO", "name": "NEXUS Demo Block", "description": "…",
      "floorCount": 3, "timeZone": "Asia/Kolkata", "graphVersion": 14 }
  ]
}
```
Not paginated (small, bounded set).

**P2 `GET /buildings/{buildingId}`** → `200` one item of the shape above, plus `floors` summary (`id`, `level`, `name`).

**P3 `GET /buildings/{buildingId}/map`** → `200` — everything the map and route UI need, served from the in-memory snapshot.

```json
{
  "building": { "id": 1, "code": "DEMO", "name": "NEXUS Demo Block", "timeZone": "Asia/Kolkata" },
  "graphVersion": 14,
  "floors": [
    { "id": 10, "level": 1, "name": "Ground", "elevationMeters": 0,
      "plan": { "url": "/api/v1/floors/10/plan", "scaleMetersPerPixel": 0.05,
                "offsetXMeters": 0, "offsetYMeters": 0, "rotationDegrees": 0 } }
  ],
  "elevatorShafts": [ { "code": "ELEV_A", "name": "Elevator A" } ],
  "nodes": [
    { "code": "F1-J03", "floorLevel": 1, "x": 20.0, "y": 20.0,
      "type": "JUNCTION", "name": "Main junction", "accessible": true }
  ],
  "edges": [
    { "code": "F1-C01", "from": "F1-J03", "to": "F1-E01", "type": "CORRIDOR",
      "lengthMeters": 10.0, "directed": false, "accessible": true, "name": "Corridor C" },
    { "code": "EA-12", "from": "F1-E01", "to": "F2-E01", "type": "ELEVATOR",
      "lengthMeters": 4.0, "directed": false, "accessible": true, "shaftCode": "ELEV_A" }
  ],
  "locations": [
    { "code": "301", "name": "Physics Lab", "type": "LAB", "nodeCode": "F3-R301",
      "floorLevel": 3, "keywords": ["physics"], "isCommonStart": false }
  ],
  "closures": [ { "…": "public closure object, §5.6" } ]
}
```

- `plan` is omitted when the floor has no image.
- `closures` contains **active** closures only (scheduled ones via P6).
- Edge costs are **not** exposed (derived server-side).
- Caching: `ETag: W/"g14"`; `If-None-Match` → `304` (§9).

**P4 `GET /buildings/{buildingId}/version`** → `200 { "buildingId": 1, "graphVersion": 14 }`

**P5 `GET /buildings/{buildingId}/locations/search?q=phys&limit=20`**

| Param | Rules |
|---|---|
| q | required; trimmed; 1–64 chars |
| limit | optional; 1–20; default 20 |
| floorLevel | optional; restricts to one floor |

→ `200`
```json
{
  "query": "phys",
  "items": [
    { "code": "301", "name": "Physics Lab", "type": "LAB", "floorLevel": 3,
      "nodeCode": "F3-R301", "match": { "field": "name", "start": 0, "length": 4 } }
  ],
  "graphVersion": 14
}
```
Matching is case-insensitive prefix/substring on name, code and keywords; ranking: exact code → name prefix → keyword → substring; ties by name. `match` lets the UI bold the matched text (DESIGN.md §6.3). Zero results → `200` with empty `items`.

**P6 `GET /buildings/{buildingId}/closures?status=active|scheduled`** (default `active`; both allowed as `status=active,scheduled`) → `200 { "items": [public closure…], "graphVersion": 14 }`.

**P7 `GET /floors/{floorId}/plan`** → `200` image bytes with the stored `Content-Type`, `ETag: "<sha256>"`, `X-Content-Type-Options: nosniff`, `Content-Disposition: inline`. `404 NOT_FOUND` if no plan.

### 5.3 Routing

**R1 `POST /routes`**

Request:
```json
{
  "buildingId": 1,
  "startNodeCode": "F1-ENT01",
  "destinationNodeCode": "F3-R301",
  "preferences": { "wheelchairAccessible": false, "avoidStairs": false, "preferElevator": true },
  "algorithm": "ASTAR"
}
```

| Field | Rules |
|---|---|
| buildingId | required; existing building |
| startNodeCode, destinationNodeCode | required; code pattern; must exist in the building; must differ |
| preferences | optional object; each flag defaults to `false`; `wheelchairAccessible: true` implies `avoidStairs: true` (server applies it; echo shows the effective value) |
| algorithm | optional; `ASTAR` (default) or `DIJKSTRA` |

Field names use `start…`/`destination…Code` instead of the Blueprint's `sourceNodeId` because values are codes, not database IDs.

Response `200`:
```json
{
  "buildingId": 1,
  "graphVersion": 14,
  "algorithm": "ASTAR",
  "preferences": { "wheelchairAccessible": false, "avoidStairs": false, "preferElevator": true },
  "summary": {
    "durationSeconds": 130,
    "distanceMeters": 142,
    "floorChanges": 1,
    "floorsVisited": [1, 3]
  },
  "nodes": [ { "code": "F1-ENT01", "floorLevel": 1 }, { "code": "F1-J03", "floorLevel": 1 } ],
  "edges": ["F1-C00", "F1-C01", "EA-13"],
  "instructions": [
    {
      "index": 0,
      "type": "START",
      "text": "Start at the Main Entrance",
      "nodeCode": "F1-ENT01",
      "floorLevel": 1,
      "distanceFromStartMeters": 0
    },
    {
      "index": 2,
      "type": "TURN",
      "direction": "RIGHT",
      "text": "Turn right at the Main junction, then continue 20 m",
      "nodeCode": "F1-J03",
      "floorLevel": 1,
      "landmark": "Main junction",
      "segmentDistanceMeters": 20,
      "distanceFromStartMeters": 30
    },
    {
      "index": 3,
      "type": "FLOOR_CHANGE",
      "via": "ELEVATOR",
      "shaftCode": "ELEV_A",
      "toFloorLevel": 3,
      "text": "Take Elevator A to Floor 3",
      "nodeCode": "F1-E01",
      "floorLevel": 1,
      "distanceFromStartMeters": 40
    }
  ],
  "computedAt": "2026-11-29T10:30:01Z"
}
```

| Instruction field | Values |
|---|---|
| type | `START`, `CONTINUE`, `TURN`, `FLOOR_CHANGE`, `ARRIVE` |
| direction (TURN) | `SLIGHT_LEFT`, `LEFT`, `SHARP_LEFT`, `SLIGHT_RIGHT`, `RIGHT`, `SHARP_RIGHT`, `U_TURN` |
| via (FLOOR_CHANGE) | `ELEVATOR`, `STAIRS` (+ `stairsDirection`: `UP`/`DOWN`, `floorsCount`) |
| text | Final English sentence produced by the backend (ARCHITECTURE.md §3.2) |

Errors (§6): `400 VALIDATION_ERROR`, `400 SAME_SOURCE_DESTINATION`, `404 BUILDING_NOT_FOUND`, `404 NODE_NOT_FOUND` (`details.field`), `422 START_UNAVAILABLE` / `DESTINATION_UNAVAILABLE`, `422 NO_ROUTE`, `503 ROUTING_TIMEOUT`, `429 RATE_LIMITED`.

`422 NO_ROUTE` example:
```json
{
  "code": "NO_ROUTE",
  "reason": "BLOCKED_BY_CLOSURE",
  "message": "No route is available right now because of closures.",
  "details": {
    "graphVersion": 14,
    "blockingClosures": [
      { "id": 7, "targetSummary": "Elevator A", "reason": "Maintenance", "endsAt": "2026-11-29T11:30:00Z" }
    ]
  },
  "timestamp": "2026-11-29T10:30:01Z",
  "path": "/api/v1/routes",
  "correlationId": "5b0c…"
}
```
`reason` is `BLOCKED_BY_CLOSURE` (with `blockingClosures`) or `NO_CONNECTION` (no `blockingClosures`). For `START_UNAVAILABLE` / `DESTINATION_UNAVAILABLE`, `reason` is `CLOSED` (with `blockingClosures`) or `INACCESSIBLE`.

**R2 `GET /routes/algorithms`** → `200 { "items": [ {"code":"ASTAR","name":"A*","default":true}, {"code":"DIJKSTRA","name":"Dijkstra","default":false} ] }`

**R3 `POST /lab/compare`**

Request: same fields as R1 **without** `algorithm`, plus optional `"includeVisitOrder": true` (default `true`).

Response `200`:
```json
{
  "buildingId": 1,
  "graphVersion": 14,
  "preferences": { "…": "effective preferences" },
  "equalCost": true,
  "results": [
    {
      "algorithm": "DIJKSTRA",
      "status": "OK",
      "costMs": 130250,
      "durationSeconds": 130,
      "distanceMeters": 142,
      "nodesExplored": 41,
      "edgesRelaxed": 77,
      "pathNodeCount": 12,
      "executionMicrosMedian": 210,
      "path": ["F1-ENT01", "…"],
      "visitOrder": ["F1-ENT01", "F1-J01", "…"],
      "visitOrderTruncated": false
    },
    { "algorithm": "ASTAR", "…": "same fields" }
  ]
}
```
- Both run on the same snapshot; time is the median of 5 runs in microseconds (FR-51).
- `equalCost` compares `costMs` exactly; `false` indicates a defect (FR-54) and is also logged as an error.
- If no route exists, each result has `status: "NO_ROUTE"` with `reason`, and the response is still `200` (the comparison itself succeeded).
- `visitOrder` is capped at 20,000 entries (ARCHITECTURE.md §9.3).

### 5.4 Admin — common rules

- **Create** (`POST`) returns `201` with the resource and a `Location` header.
- **Update** (`PATCH`) sends only the fields to change **plus the current `lockVersion`** (required). Response `200` with the full updated resource, new `lockVersion` and the building's new `graphVersion`. Stale `lockVersion` → `409 CONFLICT` with `reason: STALE_VERSION`.
- **Delete** (`DELETE`) requires `?lockVersion=` and returns `204`. Referenced entity → `409 CONFLICT` with `reason: REFERENCED` and `details.references` (DATABASE.md §7.3).
- **Codes are immutable** after creation; renaming a code is done by re-import.
- Every successful routing-affecting change returns `graphVersion` and triggers a WebSocket event (§7).

**B1 `POST /admin/buildings`**

| Field | Rules |
|---|---|
| code | required; code pattern; unique |
| name | required; 1–120 |
| description | optional; ≤ 1000 |
| timeZone | optional; IANA zone; default from `NEXUS_DEFAULT_TIME_ZONE` |

Response `201`: building with `id`, `lockVersion`, `graphVersion`, `createdAt`, `updatedAt`.

**B4 `POST /admin/buildings/{buildingId}/floors`** — `level` (−10…200, unique), `name` (1–40), `elevationMeters` (−100…1000; must keep elevation increasing with level).

**B7 `PUT /admin/floors/{floorId}/plan`** — `multipart/form-data`:

| Part | Rules |
|---|---|
| image | required; PNG/JPEG/WebP; ≤ 2 MB; magic bytes must match type |
| alignment | required JSON part: `scaleMetersPerPixel` (0 < x ≤ 10), `offsetXMeters`, `offsetYMeters` (±100000), `rotationDegrees` (−360 < x < 360) |
| lockVersion | required if a plan exists |

Errors: `415 UNSUPPORTED_MEDIA_TYPE`, `413 PAYLOAD_TOO_LARGE`.

**M1–M4 admin lists** — paginated (§8). Filters:

| Endpoint | Filters |
|---|---|
| nodes | `floorLevel`, `type`, `accessible`, `q` (code or name contains) |
| edges | `floorLevel` (either endpoint), `type`, `accessible`, `directed`, `q` |
| locations | `floorLevel`, `type`, `q` (code, name, keyword) |
| shafts | `q` |

Admin item shapes = public shapes **plus** `lockVersion`, `createdAt`, `updatedAt`, and, for nodes, `referencedBy` counts (`edges`, `locations`, `openClosures`).

**M5–M8 editable fields**

| Entity | Editable fields |
|---|---|
| Node | `name`, `type`, `accessible`, `x`, `y` (floor cannot change — re-import) |
| Edge | `name`, `accessible`, `directed`, `lengthMeters` (type and endpoints cannot change — re-import) |
| Location | `name`, `type`, `keywords`, `isCommonStart`, `nodeCode` |
| Elevator shaft | `name` |

Every edit runs the engine validator for the affected building (PRD FR-61); failures return `422 GRAPH_INVALID` with the validation list (§5.5 format), and nothing is saved.

### 5.5 Import / export

**Import document** (`application/json`; full specification in `docs/import-format.md`; export returns the same format):

```json
{
  "formatVersion": 1,
  "building": { "code": "DEMO", "name": "NEXUS Demo Block", "description": "…", "timeZone": "Asia/Kolkata" },
  "floors": [ { "level": 1, "name": "Ground", "elevationMeters": 0 } ],
  "elevatorShafts": [ { "code": "ELEV_A", "name": "Elevator A" } ],
  "nodes": [ { "code": "F1-J03", "floorLevel": 1, "x": 20, "y": 20, "type": "JUNCTION", "name": "Main junction", "accessible": true } ],
  "edges": [ { "code": "F1-C01", "from": "F1-J03", "to": "F1-E01", "type": "CORRIDOR", "lengthMeters": 10, "directed": false, "accessible": true, "name": "Corridor C" } ],
  "locations": [ { "code": "301", "name": "Physics Lab", "type": "LAB", "nodeCode": "F3-R301", "keywords": ["physics"], "isCommonStart": false } ]
}
```

Floor-plan images are not part of the import document (uploaded separately, B7).

**I1 `POST /admin/buildings/import:validate`** (optional `?buildingId=` to validate as a replacement) → `200` always when the JSON parses:
```json
{
  "valid": false,
  "summary": { "floors": 3, "nodes": 48, "edges": 61, "elevatorShafts": 1, "locations": 17 },
  "changes": { "created": 2, "updated": 40, "deleted": 1 },
  "errors": [
    { "rule": "LOCATION_NODE_MISSING", "entityType": "LOCATION", "code": "301",
      "message": "Location '301' references unknown node 'N999'." }
  ],
  "warnings": [
    { "rule": "UNREACHABLE_NODE", "entityType": "NODE", "code": "F2-J09",
      "message": "Node F2-J09 cannot be reached from any entrance." }
  ]
}
```
`changes` appears only in replace mode. Invalid JSON or wrong shape → `400 VALIDATION_ERROR`.

**I2 `POST /admin/buildings/import`** (`?buildingId=` for replace mode; the document's `building.code` must match that building's code) →
- `201` (create) / `200` (replace): building summary + `graphVersion` + `summary` + `warnings`.
- `422 IMPORT_INVALID` with the same `errors`/`warnings` as I1; nothing is written.
- `409 CONFLICT` — create with an existing building code (`reason: CODE_EXISTS`), or replace would delete entities referenced by open closures (`reason: REFERENCED`, `details.references`).

**I3 `GET /admin/buildings/{buildingId}/export`** → `200` import document, `Content-Disposition: attachment; filename="<code>-v<graphVersion>.json"`.

### 5.6 Closures

**Public closure object** (P3, P6, and inside errors):
```json
{
  "id": 7,
  "status": "ACTIVE",
  "targets": [ { "type": "ELEVATOR_SHAFT", "code": "ELEV_A", "name": "Elevator A" } ],
  "affectedEdgeCodes": ["EA-12", "EA-13", "EA-23"],
  "affectedNodeCodes": [],
  "targetSummary": "Elevator A",
  "reason": "Maintenance",
  "startsAt": "2026-11-29T09:00:00Z",
  "endsAt": "2026-11-29T11:30:00Z"
}
```
- `affectedEdgeCodes` / `affectedNodeCodes` are the resolved exclusions (a shaft expands to its edges; a node stays a node) so clients can draw and compare without re-deriving.
- `endsAt` omitted = "until further notice".

**Admin closure object** = public object + `createdBy` (username), `createdAt`, `endedAt`, `endedBy`, `lockVersion`, `buildingId`.

**C1 `GET /admin/closures`** — filters: `buildingId` (required), `status` (`active`, `scheduled`, `ended`; comma-separated; default `active,scheduled`), `q` (target summary or reason contains). Sorted: active/scheduled by `startsAt` ascending; ended by `endedAt`/`endsAt` descending. Paginated (§8).

**C2 `POST /admin/closures`**

Request:
```json
{
  "buildingId": 1,
  "targets": [ { "type": "EDGE", "code": "F1-C01" } ],
  "reason": "Floor cleaning",
  "startsAt": "2026-11-29T10:30:00Z",
  "endsAt": "2026-11-29T12:00:00Z"
}
```

| Field | Rules |
|---|---|
| buildingId | required |
| targets | required; 1–50 items; `type` ∈ `EDGE`, `NODE`, `ELEVATOR_SHAFT`; `code` must exist in the building; no duplicates |
| reason | required; trimmed 1–200 chars; **publicly visible** (UI warns: no personal or patient details) |
| startsAt | optional; default now; not more than 5 min in the past |
| endsAt | optional; after `startsAt`; ≤ 1 year ahead |

Responses: `201` admin closure + `graphVersion` (incremented only if the closure is active immediately). `409 CONFLICT` with `reason: DUPLICATE_CLOSURE` if an open closure already has exactly the same target set (prevents double-submits without idempotency storage).

**C4 `PATCH /admin/closures/{closureId}`** — editable: `reason`, `endsAt` (`null` = no end time). Targets and `startsAt` of an active closure can't change (end it and create a new one). `lockVersion` required. Ended closures → `409 CONFLICT` (`reason: CLOSURE_ENDED`).

**C5 `POST /admin/closures/{closureId}/end`** — body `{ "lockVersion": 3 }` → `200` admin closure with `status: ENDED`, `graphVersion`. Already ended → `409 CONFLICT` (`reason: CLOSURE_ENDED`).

### 5.7 Activity log

**L1 `GET /admin/audit`** — filters: `buildingId`, `action` (comma-separated), `from`, `to` (ISO timestamps). Sorted newest first. Paginated.

Item:
```json
{ "id": 912, "createdAt": "2026-11-29T10:31:00Z", "actor": "facility.admin",
  "buildingId": 1, "action": "CLOSURE_ENDED", "entityType": "CLOSURE",
  "entityCode": "7", "summary": "Ended closure on Elevator A", "graphVersion": 15 }
```

---

## 6. Validation & Error Conventions

### 6.1 Validation layers

| Layer | What it checks | Error |
|---|---|---|
| Transport | Content type, body size, JSON syntax, unknown fields | `415`, `413`, `400 VALIDATION_ERROR` |
| Field (Bean Validation) | Required, types, lengths, patterns, ranges, enum values | `400 VALIDATION_ERROR` with `details.fields` |
| Domain | Existence, same source/destination, time windows, references, graph rules | Specific codes below |
| Database | Constraint violations that slip past domain checks (DATABASE.md §7.6) | Mapped to `409 CONFLICT` or `422 GRAPH_INVALID`; never a raw `500` |

All string inputs are trimmed before validation. Validation reports **all** field errors at once, not only the first.

### 6.2 Error envelope

Every non-2xx response (except `304` and image `404`s) uses this body (PRD §10.4):

| Field | Type | Always | Description |
|---|---|---|---|
| code | string | yes | Machine-readable code (§6.3) |
| message | string | yes | Human-readable, safe to show; no internals |
| reason | string | no | Sub-code (e.g., `BLOCKED_BY_CLOSURE`, `STALE_VERSION`) |
| details | object | no | Structured extras: `fields`, `blockingClosures`, `references`, `errors`, `warnings`, `retryAfterSeconds`, `graphVersion` |
| timestamp | string | yes | ISO-8601 UTC |
| path | string | yes | Request path (no query string) |
| correlationId | string | yes | Same as `X-Request-Id` |

`details.fields` format: `[{ "field": "preferences.avoidStairs", "message": "must be a boolean" }]` (dotted paths).

### 6.3 Error codes

| HTTP | code | reason(s) | When |
|---|---|---|---|
| 400 | `VALIDATION_ERROR` | — | Malformed JSON, unknown field, field rule failed |
| 400 | `SAME_SOURCE_DESTINATION` | — | Start equals destination |
| 401 | `UNAUTHORIZED` | `SESSION_EXPIRED`, `NOT_SIGNED_IN` | No valid session on admin endpoint |
| 401 | `INVALID_CREDENTIALS` | — | Login failed |
| 403 | `FORBIDDEN` | — | Missing authority |
| 403 | `CSRF_INVALID` | — | Missing/invalid CSRF token |
| 404 | `BUILDING_NOT_FOUND`, `NODE_NOT_FOUND`, `LOCATION_NOT_FOUND`, `CLOSURE_NOT_FOUND`, `NOT_FOUND` | — | Unknown resource (`details.field` names the input) |
| 405 | `METHOD_NOT_ALLOWED` | — | Wrong method |
| 409 | `CONFLICT` | `STALE_VERSION`, `REFERENCED`, `CODE_EXISTS`, `DUPLICATE_CLOSURE`, `CLOSURE_ENDED` | State conflicts |
| 413 | `PAYLOAD_TOO_LARGE` | — | Over size limits (§10.2) |
| 415 | `UNSUPPORTED_MEDIA_TYPE` | — | Wrong content type / image type |
| 422 | `NO_ROUTE` | `BLOCKED_BY_CLOSURE`, `NO_CONNECTION` | No valid path |
| 422 | `START_UNAVAILABLE`, `DESTINATION_UNAVAILABLE` | `CLOSED`, `INACCESSIBLE` | Endpoint excluded by closures/preferences |
| 422 | `IMPORT_INVALID` | — | Import validation failed |
| 422 | `GRAPH_INVALID` | — | Admin edit would break graph rules |
| 423 | `ACCOUNT_LOCKED` | — | Too many failed logins |
| 429 | `RATE_LIMITED` | — | Rate limit exceeded; `Retry-After` header |
| 500 | `INTERNAL_ERROR` | — | Unexpected; generic message only |
| 503 | `SERVICE_UNAVAILABLE` | `DATABASE`, `STARTING` | Dependency down or snapshots not loaded |
| 503 | `ROUTING_TIMEOUT` | — | Route/Lab computation exceeded its time budget |

Clients must treat unknown `code`/`reason` values as the generic error for that HTTP status (DESIGN.md §8.3).

---

## 7. WebSocket (Real-time Events)

### 7.1 Connection

| Item | Value |
|---|---|
| URL | `wss://{host}/ws` (same origin) |
| Protocol | STOMP 1.2 over native WebSocket |
| Authentication | None — events contain only public data |
| Origin check | Handshake accepted only from `NEXUS_PUBLIC_ORIGIN` (and the dev origin in `dev`) |
| Heartbeats | `20000,20000` ms (server and client) |
| Limits | Max frame 8 KB; max 5 subscriptions per connection; idle connections without a subscription closed after 60 s |
| Client frames allowed | `CONNECT`, `SUBSCRIBE`, `UNSUBSCRIBE`, `DISCONNECT`. `SEND` is rejected with an `ERROR` frame and the connection closed |

### 7.2 Destination

`/topic/buildings/{buildingId}/graph` — subscribing to any other destination is rejected.

### 7.3 Event payload

```json
{
  "eventId": "c9a1…",
  "buildingId": 1,
  "graphVersion": 15,
  "changeType": "CLOSURE_STARTED",
  "closureId": 7,
  "affectedEdgeCodes": ["EA-12", "EA-13", "EA-23"],
  "affectedNodeCodes": [],
  "occurredAt": "2026-11-29T10:31:00Z"
}
```

| changeType | Meaning | Affected codes |
|---|---|---|
| `CLOSURE_STARTED` | Closure became active (created now, or scheduled start reached) | Resolved exclusions |
| `CLOSURE_ENDED` | Closure ended (manually or at `endsAt`) | Resolved exclusions that are now open again |
| `CLOSURE_UPDATED` | Reason/end time changed; routing unaffected | Same as closure; clients refresh closure display only |
| `MAP_UPDATED` | Map data edit or import | Changed codes if ≤ 500, otherwise empty with `"fullRefresh": true` |

### 7.4 Delivery guarantees and client duties

- **At-most-once, best effort.** Events are hints; `graphVersion` is the truth.
- Events are published **only after the database commit** (ARCHITECTURE.md §3.3).
- Clients must: (1) ignore events with `graphVersion` ≤ the last applied version; (2) on `MAP_UPDATED` refetch the map bundle (P3, revalidated by `ETag`); (3) on reconnect call P4 and, if the version differs **in either direction** (covers restores, DATABASE.md §13.3), refetch the map bundle and revalidate the active route.
- Reconnect backoff: 1 s, 2 s, 4 s … capped at 30 s, with ±20% jitter.

---

## 8. Pagination, Filtering & Sorting

Applies to admin list endpoints M1–M4, C1, L1. Public lists are small and bounded and are not paginated.

| Param | Rules |
|---|---|
| page | 0-based; default 0 |
| size | 1–100; default 25 |
| sort | `field,asc` or `field,desc`; only allowlisted fields per endpoint (nodes/edges/locations: `code`, `name`, `type`, `floorLevel`, `updatedAt`; closures: `startsAt`, `endsAt`, `createdAt`; audit: `createdAt`). Unknown field → `400` |
| q | 1–64 chars; case-insensitive "contains" on documented fields |
| Other filters | As listed per endpoint; multiple values comma-separated |

Response envelope:
```json
{ "items": [ … ], "page": 0, "size": 25, "totalItems": 61, "totalPages": 3 }
```

Offset pagination is sufficient: admin lists are bounded per building (≤ 150,000 edges by import limits) and audit volume is low. Keyset pagination is a "Later" item for the audit log if it grows large.

---

## 9. Caching

| Resource | Policy |
|---|---|
| P1, P2, P3, P6 | `Cache-Control: no-cache`; `ETag: W/"g{graphVersion}"` (P1 uses the max version across buildings); `If-None-Match` → `304` |
| P4, R1, R3 | `Cache-Control: no-store` |
| P7 floor plan | `Cache-Control: no-cache`; `ETag` = image SHA-256 |
| All `/admin/**`, `/auth/**` | `Cache-Control: no-store` |
| Static frontend assets | Content-hashed file names; `Cache-Control: public, max-age=31536000, immutable`; `index.html` and page HTML `no-cache` |

---

## 10. Rate Limiting & Limits

### 10.1 Rate limits (ARCHITECTURE.md §9.3)

In-memory token buckets in the single app instance. Key = client IP for public endpoints (resolved from the platform proxy's `X-Forwarded-For` only), admin username for admin endpoints. IPs are held in memory only for the window length.

| Endpoint(s) | Key | Limit |
|---|---|---|
| R1 `POST /routes` | IP | 60 / min |
| R3 `POST /lab/compare` | IP | 10 / min |
| P5 search | IP | 120 / min |
| Other public GETs | IP | 300 / min |
| A2 login | IP **and** username | 10 / min per IP; lockout after 5 failures per username (§5.1) |
| I1, I2 import | Admin | 5 / min |
| Other admin endpoints | Admin | 120 / min |
| WebSocket connects | IP | 20 / min |

Exceeded → `429 RATE_LIMITED`, `Retry-After` (seconds) and `RateLimit-*` headers. Limits are configurable (§13).

### 10.2 Size and time limits

| Limit | Value |
|---|---|
| JSON body (general) | 256 KB |
| Import document | 5 MB; ≤ 50 floors, 50,000 nodes, 150,000 edges per building |
| Floor-plan image | 2 MB |
| Closure targets | 50 per closure |
| Route computation time budget | 2 s → `503 ROUTING_TIMEOUT` |
| Lab comparison time budget | 10 s total |
| Import validation time budget | 30 s |
| Server request timeout | 30 s (import), 10 s (others) |

---

## 11. External APIs & Integrations

| Integration | MVP | Notes |
|---|---|---|
| PostgreSQL (managed) | ✅ | The only external dependency at runtime (DATABASE.md) |
| Hosting platform | ✅ | Health checks via O1; secrets via platform secret store; TLS terminated by platform |
| GitHub Actions / Dependabot | ✅ (build-time only) | No runtime calls |
| Third-party APIs (maps, email, SMS, analytics, error tracking, positioning, SSO) | ❌ | None in MVP (ARCHITECTURE.md §11) |

**Rules for adding any future integration** (so integrations stay fault-tolerant):
1. Called **only from the backend**; credentials only in backend env vars; never `NEXT_PUBLIC_*`.
2. Wrapped behind an interface in its feature package with explicit connect/read timeouts (≤ 5 s), bounded retries with exponential backoff and jitter for idempotent calls only, and a circuit breaker or "disable on repeated failure" switch.
3. **Never on the routing path.** Routing must keep working when any integration is down.
4. Data sent out is minimised and documented in this file before release.

---

## 12. Webhooks

**None in MVP** — NEXUS neither receives nor sends webhooks. No endpoint accepts unauthenticated server-to-server calls.

If a future integration requires inbound webhooks (e.g., a facilities-management system reporting elevator outages, which would map to closures), it must:
- use a dedicated path `/api/v1/integrations/{provider}/webhook`, excluded from CSRF but **only** that path;
- verify an **HMAC-SHA256 signature** over the raw body with a per-provider secret (`NEXUS_<PROVIDER>_WEBHOOK_SECRET`), using constant-time comparison;
- reject requests whose signed timestamp is older than 5 minutes (replay protection) and de-duplicate by the provider's event ID;
- respond `2xx` quickly and process asynchronously; failures are retried by the provider;
- create closures through the same `ClosureService` as admins, attributed to a system actor and audited.

---

## 13. Environment Variables

All variables are **backend-only** unless marked. Values in the frontend bundle are public by definition; **no secret may ever use the `NEXT_PUBLIC_` prefix**.

| Variable | Required | Secret | Default / example | Used for |
|---|---|---|---|---|
| `SPRING_PROFILES_ACTIVE` | yes | no | `prod` | Profile (ARCHITECTURE.md §13.1) |
| `DATABASE_URL` | yes | no | `jdbc:postgresql://host:5432/nexus?sslmode=require` | App DB connection |
| `DATABASE_USERNAME` / `DATABASE_PASSWORD` | yes | **yes** | — | Runtime role `nexus_app` (DATABASE.md §8.2) |
| `FLYWAY_USERNAME` / `FLYWAY_PASSWORD` | yes if [DB-1] (a) | **yes** | — | Migration role `nexus_owner` |
| `NEXUS_PUBLIC_ORIGIN` | prod | no | `https://nexus.example.app` | WebSocket origin check, CSRF origin check, absolute URLs |
| `NEXUS_DEV_CORS_ORIGIN` | dev only | no | `http://localhost:3000` | Dev-only CORS |
| `NEXUS_ADMIN_USERNAME` / `NEXUS_ADMIN_PASSWORD` | first start | **yes** | — | Bootstrap admin (remove after first start) |
| `NEXUS_SEED_DEMO` | no | no | `false` (prod) | Demo building import when empty |
| `NEXUS_DEFAULT_TIME_ZONE` | no | no | `Asia/Kolkata` | Default `timeZone` for new buildings (DATABASE.md [DB-4]) |
| `NEXUS_ROUTING_WALKING_SPEED_MPS` | no | no | `1.2` | Cost model (PRD §7.3) |
| `NEXUS_ROUTING_STAIRS_SECONDS_PER_FLOOR` | no | no | `20` | Cost model |
| `NEXUS_ROUTING_ELEVATOR_WAIT_SECONDS` | no | no | `30` | Cost model |
| `NEXUS_ROUTING_ELEVATOR_SECONDS_PER_FLOOR` | no | no | `5` | Cost model |
| `NEXUS_ROUTING_STAIRS_PENALTY_FACTOR` | no | no | `2.0` | Cost model |
| `NEXUS_ROUTING_TIMEOUT_MS` | no | no | `2000` | §10.2 |
| `NEXUS_RATE_LIMIT_ROUTES_PER_MIN` (and siblings per §10.1) | no | no | `60` … | Rate limits |
| `NEXUS_SESSION_IDLE_MINUTES` / `NEXUS_SESSION_MAX_HOURS` | no | no | `60` / `8` | Session lifetime |
| `NEXUS_ROUTE_LOG_ENABLED` | no | no | `true` | Anonymous route logging (PRD FR-70) |
| `NEXUS_ROUTE_LOG_RETENTION_DAYS` | no | no | `90` | DATABASE.md §10.3 |
| `NEXT_PUBLIC_API_ORIGIN` | dev only (**frontend**) | no | `http://localhost:8080` | Dev server → backend; unset in prod (relative URLs) |

Startup fails fast if a required variable is missing or a value is out of range (ARCHITECTURE.md §13.2). `.env.example` lists every variable with placeholders only.

---

## 14. Data Privacy

| Rule | Applies to |
|---|---|
| Visitors are anonymous: no accounts, cookies, device IDs or tracking | All public endpoints |
| No personal data in URLs or query strings (codes and preferences only) | All endpoints |
| Route logs store no IP, user agent or session (DATABASE.md §4.12); Lab requests are not logged | R1, R3 |
| IPs used for rate limiting live only in memory for the window length | §10 |
| Admin usernames appear only in admin responses (`createdBy`, `actor`) | C*, L1 |
| `password`, `passwordHash`, session IDs and CSRF tokens never appear in any response body or log | A*, logs |
| Closure `reason` is public; the API documents this and the UI warns before saving | C2, C4 |
| Request/response bodies are not logged in production; logs contain codes, status, timings and correlation IDs | All |
| Error messages never contain stack traces, SQL, class names or file paths | §6 |
| Swagger/OpenAPI is admin-only in production | O2 |

---

## 15. Failure Handling

### 15.1 Server-side behaviour by dependency failure

| Failure | Public read & routing (P1–P7, R1–R3) | Admin & auth | Real-time |
|---|---|---|---|
| **Database unavailable** | **Keep working** from the in-memory snapshots (map bundle, search, closures list, routing). P7 floor plans and route logging fail softly (plan → `503`; log writes dropped and counted) | `503 SERVICE_UNAVAILABLE` (`reason: DATABASE`); no partial writes | Existing connections stay up; no new events (no changes can commit) |
| **App starting** (snapshots not loaded) | `503 SERVICE_UNAVAILABLE` (`reason: STARTING`); readiness `DOWN` so the platform doesn't route traffic | Same | Handshake refused |
| **Snapshot rebuild fails** after a commit | Serve the previous snapshot; health `DEGRADED`; retry with backoff (ARCHITECTURE.md §14.1) | Write already committed; response still `200`; rebuild retried | Event delayed until rebuild succeeds |
| **Routing exceeds time budget** | `503 ROUTING_TIMEOUT`; logged with inputs (codes only) | — | — |
| **WebSocket broker issue** | Unaffected | Unaffected | Clients reconnect; P4 check catches missed changes |
| **Unexpected exception** | `500 INTERNAL_ERROR` with correlation ID | Same; transaction rolled back | — |

Route-log writes use a bounded in-memory queue (1,000 items); when full, new log entries are dropped (never block routing).

### 15.2 Client-side behaviour (summary of ARCHITECTURE.md §14.2, DESIGN.md §8)

| Situation | Client action |
|---|---|
| Network error / `5xx` on GET | Retry up to 2× with backoff, then show error state with Retry |
| Network error / `5xx` on POST | No automatic retry (except the one stale-version reroute); show error; keep last route visible marked stale |
| `429` | Wait `Retry-After`, then allow retry; show a short notice |
| `401` on admin | Redirect to login (`?expired=1`), keep unsaved form data in memory |
| `403 CSRF_INVALID` | Refresh token (A1) and retry once |
| `409 STALE_VERSION` | Show "This item was changed by someone else", reload it, keep the user's input for comparison |
| `422 NO_ROUTE` / `*_UNAVAILABLE` | Show the no-route error block; draw closures from `details.blockingClosures` |
| WebSocket down | "Live updates paused" banner; on reconnect apply §7.4 |
| Unknown `code` | Generic error for that status |

### 15.3 Idempotency

| Operation | Safe to retry? | Mechanism |
|---|---|---|
| All GETs, R1, R3, I1 | Yes | Read-only / pure computation |
| C2 create closure | Effectively yes | `DUPLICATE_CLOSURE` conflict on identical open target set |
| C5 end closure | Yes | Second call → `409 CLOSURE_ENDED` (client treats as success) |
| PATCH / DELETE | Yes | `lockVersion` makes a replay a `409 STALE_VERSION` instead of a double change |
| I2 import (create) | Yes | Second call → `409 CODE_EXISTS` |
| I2 import (replace) | Yes | Same document produces the same final state (upsert by code) |

---

## 16. Decisions Requiring Approval

| ID | Decision | Options | Recommended |
|---|---|---|---|
| **API-1** | Request field names for route endpoints | (a) `startNodeCode` / `destinationNodeCode` (b) Blueprint's `sourceNodeId` / `destinationNodeId` | **(a)** — values are codes, not DB IDs; avoids the mismatch Blueprint §17 warns about |
| **API-2** | CSRF on public POSTs (`/routes`, `/lab/compare`) | (a) Required (b) Exempt public POSTs | **(a)** — one consistent rule; the app fetches the token at start anyway |
| **API-3** | Duplicate-closure protection | (a) Reject identical open target set (`DUPLICATE_CLOSURE`) (b) `Idempotency-Key` header with stored keys | **(a)** — no extra table; covers double-submit |
| **API-4** | Single-entity creation (nodes/edges/locations) | (a) Import only in MVP (PRD D-5) (b) Add POST endpoints now | **(a)** |
| **API-5** | Login status for locked account | (a) `423 ACCOUNT_LOCKED` with retry time (b) Always `401` | **(a)** — clearer for staff; risk is low with a small admin set. Choose (b) if username enumeration is a concern |
| **API-6** | Public serving during DB outage | (a) Serve public reads and routing from snapshots (b) Return `503` for everything | **(a)** — navigation stays available; closures can't change during the outage anyway |
