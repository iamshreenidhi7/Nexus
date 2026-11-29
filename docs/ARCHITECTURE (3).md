# ARCHITECTURE.md — NEXUS Technical Architecture

| Field | Value |
|---|---|
| Product | NEXUS — Indoor Navigation & Path Optimization |
| Document | Architecture source of truth (how the product is built) |
| Version | 1.0 (Draft for approval) |
| Depends on | `PRD.md` v1.0 (what), `DESIGN.md` v1.0 (look & UX) |
| Last updated | 2026-11-29 |

### How to use this document

- `PRD.md` decides behaviour, `DESIGN.md` decides presentation, and this document decides **structure, technology and boundaries**. If they conflict, flag it; don't silently pick one.
- **MUST / SHOULD / MAY** follow RFC 2119.
- **[AD-n]** = architecture decision requiring owner approval. The recommended option applies until changed. Two of them **change a PRD default** (§16) and are marked ⚠.
- Each section separates **MVP** from **Later** (future scalability). Build nothing from "Later" in the MVP.

---

## 1. Architecture Summary

**One deployable application + one database.**

```
                    Browser (phone / desktop / kiosk)
                 ┌──────────────────────────────────────┐
                 │  Static React app (Next.js export)   │
                 │  2D SVG map · route state machine    │
                 └───────────┬──────────────┬───────────┘
                    HTTPS REST (JSON)   WebSocket (STOMP, receive-only)
                             │              │
                 ┌───────────▼──────────────▼───────────┐
                 │  Spring Boot application (Java 21)   │
                 │  ─ serves the static frontend        │
                 │  ─ REST API  /api/v1/**               │
                 │  ─ WebSocket /ws  (graph-change push) │
                 │  ─ Security (admin session)          │
                 │  ─ GraphRegistry (in-memory snapshots)│
                 │       │                              │
                 │  ┌────▼───────────────────────┐      │
                 │  │ routing-engine (pure Java) │      │
                 │  │ Dijkstra · A* · filters ·  │      │
                 │  │ cost model · instructions  │      │
                 │  └────────────────────────────┘      │
                 └───────────┬──────────────────────────┘
                             │ JDBC (JPA + Flyway)
                     ┌───────▼────────┐
                     │ PostgreSQL 16  │
                     └────────────────┘
```

Core ideas:

1. **Spring Boot is the only server.** It serves the UI, the API, the WebSocket and owns all routing (PRD §12.1).
2. **The routing engine is a separate pure-Java Maven module** with no Spring, JPA or HTTP dependencies (PRD NFR-11).
3. **Graphs live in memory** as immutable snapshots per building, rebuilt from PostgreSQL when data changes. Route requests never query the database for graph data.
4. **The frontend is a static single-page app** built with Next.js static export and bundled into the backend container. Same origin means no CORS, simple cookie auth and same-origin WebSockets.
5. **No other infrastructure** in MVP: no Redis, message broker, object storage, search engine, PostGIS or third-party SaaS.

---

## 2. Tech Stack

### 2.1 Backend

| Concern | Choice | Reasoning |
|---|---|---|
| Language/runtime | **Java 21 (LTS)** | Required by PRD; records, sealed types and pattern matching keep domain code compact |
| Framework | **Spring Boot 3.x** (latest stable 3 line at project start) | Blueprint choice; covers web, security, WebSocket, validation, scheduling and actuator in one stack |
| Build | **Maven**, multi-module (`routing-engine`, `app`) | Blueprint choice; modules enforce the engine's independence at compile time |
| Web | Spring Web MVC (servlet) | Simpler than WebFlux; the workload is CPU-bound routing, not high-concurrency I/O |
| Validation | Jakarta Bean Validation (`spring-boot-starter-validation`) | Declarative request validation |
| Persistence | **Spring Data JPA (Hibernate)** + **Flyway** | Blueprint choice; JPA for admin CRUD, Flyway for versioned schema (NFR-14) |
| Database driver | PostgreSQL JDBC | — |
| Security | **Spring Security** | Session auth, CSRF, password hashing, method security |
| Real-time | **Spring WebSocket + STOMP, simple in-memory broker** | Blueprint choice; topic broadcast per building with no external broker |
| API docs | **springdoc-openapi** | Generates OpenAPI 3 + Swagger UI from controllers (NFR-13); also the source for frontend types |
| Scheduling | Spring `@Scheduled` | Closure activation/expiry check (US-22) |
| Observability | Spring Boot Actuator (health, info, metrics) + JSON console logs | Platform log capture is enough for MVP (NFR-12) |
| Tests | JUnit 5, AssertJ, Spring Boot Test, **Testcontainers (PostgreSQL)** | Real-database integration tests |

**Deliberately not used:** Lombok (records replace it), MapStruct (manual mappers are short and explicit), Redis, Kafka/RabbitMQ, PostGIS, Spring Cloud, GraphQL, a graph library such as JGraphT (the engine *is* the project's core work; it must be owned and tested by the team).

### 2.2 Frontend

| Concern | Choice | Reasoning |
|---|---|---|
| Framework | **Next.js (App Router) with `output: 'export'`**, React, TypeScript (strict) | Keeps the PRD/Blueprint framework; static export removes the need for a Node server (§2.4, [AD-1]) |
| Styling | **Tailwind CSS** with DESIGN.md tokens mapped into the theme config | Tokens are enforced at the config level (DESIGN.md "tokens only") |
| Accessible primitives | **Radix UI** primitives (via shadcn/ui source components) | Combobox/listbox, dialog, tabs, switch, popover, tooltip with WAI-ARIA behaviour (DESIGN.md §11) |
| Icons | **Lucide React** + a small custom set of ISO 7001-style wayfinding pictograms (SVG) | DESIGN.md §5.6 |
| Fonts | Atkinson Hyperlegible Next / Mono, self-hosted | DESIGN.md §4.1; no font CDN |
| Server state | **TanStack Query** | Caching, retry, loading/error states for REST calls; avoids hand-written fetch state |
| Client state | React state + a reducer for the **route state machine** (DESIGN.md §8.4) | No global store library needed |
| WebSocket | **@stomp/stompjs** | Small STOMP client with automatic reconnect |
| 2D map | **Custom SVG renderer** with a small pan/zoom implementation | Graphs are small (< 10k elements); SVG is crisp, styleable with tokens, and accessible; the same renderer serves Navigate, Algorithm Lab and the Admin preview |
| 3D view (SHOULD, FR-05) | **Three.js via React Three Fiber + Drei**, lazy-loaded only when the user switches to 3D | Heavy code stays out of the main bundle |
| API types | **openapi-typescript** (dev dependency) generating types from the backend OpenAPI spec | One source for field names (PRD NFR-13, Blueprint §17) |
| Tests | Vitest + React Testing Library; **Playwright** + **@axe-core/playwright** for end-to-end and accessibility | DESIGN.md §11, PRD SC-7 |

**Removed from the Blueprint stack** ([AD-3]): React Flow (the Lab reuses the SVG map because nodes already have coordinates), Motion (CSS transitions meet DESIGN.md §9; the route draw-on is an SVG stroke animation), Zustand (not needed with TanStack Query + a reducer).

### 2.3 Data & infrastructure

| Concern | MVP choice | Later |
|---|---|---|
| Database | **PostgreSQL 16** (managed) | Read replica only if analytics load grows |
| Container | Single Docker image (frontend built into backend) | — |
| Hosting | One container service + managed PostgreSQL on **Render or Railway** ([AD-5]) | Any container platform; CDN for static assets |
| Local dev | **Docker Compose**: PostgreSQL only; backend and frontend run natively for fast reload. Full-stack profile for e2e tests | — |
| CI | **GitHub Actions** | — |

### 2.4 Why a single deployable (and not Vercel + separate backend)

| Concern | Split (Vercel + backend host) | Single deployable (recommended) |
|---|---|---|
| Auth cookies | Cross-site cookies; blocked by Safari/ITP unless a custom domain is set up | Same-origin `HttpOnly` cookie, `SameSite=Lax` |
| CORS | Required and must be maintained | Not needed in production |
| WebSocket | Direct cross-origin connection | Same origin |
| Deployments | Two pipelines, version skew possible | One image; UI and API always match |
| Cost/ops | Two services | One service |
| What we lose | SSR, Vercel preview deployments | NEXUS has no SSR/SEO need: the app is interactive and client-rendered |

Constraint introduced by static export: **no dynamic route segments**. Pages use query parameters (`/admin/data?building=12`) instead of path params. No Next.js API routes, middleware, server actions or image optimisation are used.

---

## 3. Backend Architecture

### 3.1 Modules

```
backend/
├── routing-engine/   (plain Java library: no Spring, no JPA, no Jackson annotations)
└── app/              (Spring Boot application; depends on routing-engine)
```

**`routing-engine`** — the algorithmic core.

| Package | Responsibility |
|---|---|
| `model` | Immutable graph (`Graph`, node/edge types, elevator shafts), coordinates, floors |
| `cost` | Cost model (PRD FR-24) computed from edge type, length, preferences and `RoutingConfig` |
| `constraints` | Building the exclusion set (closures + preferences) as bitsets (PRD FR-32) |
| `search` | `PathfindingAlgorithm` interface (Blueprint §17), `DijkstraAlgorithm`, `AStarAlgorithm`, heuristic, search instrumentation |
| `result` | `RouteResult`, `NoRouteResult` with reason, search statistics |
| `instructions` | Turn-by-turn instruction generator (PRD FR-38) |
| `validation` | Graph validation rules used by import and edits (PRD FR-61), including the heuristic-consistency rule (FR-28) |

**`app`** — package **by feature**, each with `controller`, `service`, `repository`, `entity`, `dto` sub-packages where needed:

| Feature package | Responsibility |
|---|---|
| `building` | Buildings, floors, floor-plan images |
| `mapdata` | Nodes, edges, elevator shafts, locations (admin CRUD) |
| `importexport` | JSON import (validate / commit), export |
| `closure` | Closures, activation/expiry scheduler |
| `graph` | `GraphRegistry` (in-memory snapshots), graph loading from DB, graph-change events |
| `routing` | Route API: maps requests to the engine, maps results to DTOs, location search |
| `lab` | Algorithm comparison API |
| `realtime` | STOMP configuration, event publisher |
| `auth` | Login/logout/me, admin users, bootstrap admin |
| `audit` | Audit entries (SHOULD) and route request log (SHOULD) |
| `common` | Error envelope, exception handler, security config, web config, clock, ID utilities |

Dependency rules (checked in code review; enforced automatically for the engine by the module split):

- Controllers → services → repositories. Controllers never touch repositories or entities directly.
- Entities never leave the service layer; controllers return DTOs (Java records).
- Only the `graph` package converts JPA entities into engine `Graph` objects.
- `routing` and `lab` read graphs **only** from `GraphRegistry`, never from repositories.
- Open-Session-in-View is **disabled**.

### 3.2 Routing engine design

**Graph representation.** On load, each building becomes an immutable, array-based graph (compressed adjacency: integer node indexes, outgoing edge ranges per node). External codes (e.g., `F1-J03`) map to indexes through a lookup table. Undirected edges are stored as two directed arcs sharing one edge ID. This is compact, cache-friendly and thread-safe without locks.

**Costs as integers.** Edge costs are stored and summed as **integer milliseconds** (`long`). This removes floating-point drift so the PRD's "A* cost == Dijkstra cost" (FR-29) can be asserted **exactly**. The heuristic is rounded **down** to whole milliseconds so it stays admissible.

**Cost precomputation.** For each snapshot, base edge costs are precomputed for the two cost profiles (normal, prefer-elevator). Preferences don't change costs at query time other than selecting a profile.

**Constraints.** Each request builds (or reuses from a small per-snapshot cache keyed by preference combination) a **bitset of excluded edges and nodes**: active closures ∪ preference filters. The search skips excluded entries. Base data is never mutated (PRD FR-41).

**Algorithms.**
- Both use a binary-heap priority queue (`java.util.PriorityQueue` with lazy deletion of stale entries) — O((V + E) log V).
- Ordering key: (cost, floor changes, node code) for deterministic tie-breaking (FR-29).
- A* uses `h(n) = horizontal Euclidean distance to goal / max_speed`, in milliseconds, rounded down.
- Validation (import and every edit) rejects any edge where `cost(u,v) < h-distance(u,v)` under **either** cost profile, so the heuristic is consistent and A* never needs to reopen nodes.

**Instrumentation.** Searches accept an optional listener that records settled order, frontier pushes and counters. Navigate calls pass a no-op listener (zero overhead); the Lab passes a recording listener (FR-51, FR-53).

**No-route reasons (FR-36).** When the constrained search fails, the engine runs a second search **without closures** (preferences still applied). If that succeeds → `BLOCKED_BY_CLOSURE` (with the closures on that unconstrained path); otherwise → `NO_CONNECTION`.

**Instructions.** Generated from the node sequence: bearing changes between consecutive horizontal segments are classified with the DESIGN/PRD thresholds; straight runs merge; vertical edges become floor-change steps naming the elevator shaft or stairwell; named nodes become landmarks. Output is structured (type, direction, node, floor, cumulative distance, landmark name); **the final sentence wording is produced by the backend** in one place so web and future clients match.

### 3.3 GraphRegistry (dynamic graph handling)

```
GraphRegistry
  buildingId → AtomicReference<GraphSnapshot>

GraphSnapshot (immutable)
  ├── graphVersion
  ├── baseGraph            (nodes, edges, shafts, locations, precomputed costs)
  ├── activeClosures       (closure IDs → excluded edge/node indexes)
  └── exclusionCache       (lazy, per preference combination)
```

| Change | Rebuild |
|---|---|
| Closure created / ended / activated / expired | New snapshot with the **same baseGraph** and a new closure overlay (cheap) |
| Map data edit or import | Full rebuild of baseGraph from the database |
| Application start | Load all buildings before the app reports healthy |

Rules:

1. Every routing-affecting write increments `buildings.graph_version` **in the same database transaction** as the change (PRD FR-42).
2. After the transaction **commits**, an after-commit event listener rebuilds the snapshot, swaps the `AtomicReference`, then publishes the WebSocket event. A rolled-back change never reaches clients.
3. A route request reads the reference **once** at the start and uses that snapshot for the whole calculation (NFR-04). It returns `graphVersion` in the response.
4. Rebuilds for one building are serialised (one rebuild at a time per building); readers never block.

### 3.4 Real-time events

- Endpoint: `/ws` (STOMP over native WebSocket; no SockJS fallback needed for supported browsers, PRD A-4).
- Topic: `/topic/buildings/{buildingId}/graph`.
- Payload (PRD FR-43): `buildingId`, `graphVersion`, `changeType` (`CLOSURE_STARTED`, `CLOSURE_ENDED`, `MAP_UPDATED`), `affectedEdgeIds`, `affectedNodeIds`, `occurredAt`.
- Server → client only. Client `SEND` frames to any destination are rejected.
- Clients decide whether to reroute (PRD D-4): compare affected IDs with the remaining route (FR-44).
- On reconnect, clients fetch `GET /buildings/{id}/version` and revalidate if the version changed (FR-46).
- Heartbeats every 20 s so idle proxies don't drop connections.

### 3.5 Closure scheduler

Closures with a future `starts_at` or an `ends_at` change state with time. A `@Scheduled` job every **30 s** recalculates the active closure set per building; if it differs from the snapshot, it increments `graph_version` (transaction), rebuilds the overlay and publishes `CLOSURE_STARTED` / `CLOSURE_ENDED`. All time comparisons use an injected `Clock` (testable) and UTC storage; the UI shows building-local time (DESIGN.md §6.16).

---

## 4. Frontend Architecture

### 4.1 Structure

- **Pages** (App Router, static): `/`, `/navigate`, `/algorithms`, `/login`, `/admin`, `/admin/data`, `/admin/closures`, `/admin/activity`. Parameters via query string.
- **Feature folders** hold UI and logic per area; **shared** folders hold design-system components, the map renderer, API client and utilities.
- Every page is a client component tree. Data comes only from the REST API and the WebSocket.

### 4.2 Key frontend modules

| Module | Responsibility |
|---|---|
| `api/` | One typed HTTP client (fetch wrapper): base path `/api/v1`, JSON, error-envelope parsing into a typed `ApiError`, CSRF header on unsafe methods, 401 handling. Types generated from OpenAPI. |
| `api/queries` | TanStack Query hooks per resource; query keys include `buildingId` and, where relevant, `graphVersion` |
| `realtime/` | Single STOMP connection per tab, subscription per building, connection status (connected / reconnecting / offline) exposed to the UI |
| `map/` | SVG renderer: layers (floor-plan image, rooms, corridors, route, markers, closures, Lab overlays), pan/zoom, label collision, keyboard controls, "Places on this floor" list. Pure presentational: receives data via props (PRD FR-06) |
| `map3d/` | Lazy-loaded 3D scene (SHOULD) with the same props contract |
| `navigation/` | Route state machine (Idle, Calculating, Active, Recalculating, Rerouted, NoRoute, Error + Stale overlay; DESIGN.md §8.4), step progression, reroute logic, URL state (building, start, destination, preferences) |
| `lab/` | Comparison request, metrics table, replay player |
| `admin/` | Admin screens, forms, import flow, closure editor |
| `ui/` | Design-system components from DESIGN.md §6 built on Radix primitives and Tailwind tokens |

### 4.3 Route state machine (client)

The reducer is the only place that changes route state. Inputs: user actions (request, change preference, next/previous step, select step), API results, and graph-change events. Rules:

- A graph-change event triggers a reroute only if `affectedEdgeIds ∪ affectedNodeIds` intersects the **remaining** route (from the current step).
- Reroute origin = node of the current step (PRD FR-44).
- `CLOSURE_ENDED` events trigger a background comparison; the UI offers a switch if the saving ≥ 15% (FR-45, SHOULD).
- A response with an older `graphVersion` than the last event seen is discarded and re-requested once.
- Network failure while Active → Stale overlay (DESIGN.md §8.3); never clear the visible route silently.

### 4.4 Performance budgets

| Budget | Target |
|---|---|
| Initial JS for `/navigate` (gzipped, excluding 3D) | ≤ 250 KB |
| Building map bundle response for seed building | ≤ 200 KB uncompressed JSON |
| Map interaction | 60 fps pan/zoom on a mid-range phone for ≤ 2,000 rendered elements |
| 3D chunk | Loaded only when 3D is opened |

---

## 5. Data Flow

### 5.1 App start (visitor)

1. Browser loads static assets from Spring Boot.
2. `GET /api/v1/buildings` → if exactly one, go to Navigate (PRD FR-01).
3. `GET /api/v1/buildings/{id}/map` → one bundle: floors, nodes, edges, elevator shafts, locations, active closures, `graphVersion`. Cached by TanStack Query, keyed by `graphVersion`.
4. STOMP connects and subscribes to `/topic/buildings/{id}/graph`.

### 5.2 Route request (J1, J2)

1. User picks start and destination (location → its node code, in the client) and preferences.
2. `POST /api/v1/routes` with `buildingId`, `startNodeId`, `destinationNodeId`, `preferences`, optional `algorithm`.
3. Controller validates input → `RoutingService` takes the current snapshot → engine builds/reuses the exclusion set → A* (default) → instructions.
4. Response: route (PRD FR-37) with `graphVersion`, or 422 error envelope with `NO_ROUTE` / `START_UNAVAILABLE` / `DESTINATION_UNAVAILABLE`.
5. (SHOULD) A route-request log row is written **asynchronously** after the response so logging never slows routing.

### 5.3 Closure → automatic reroute (J3, J4)

```
Admin UI ── POST /admin/closures ──▶ ClosureService (transaction)
                                       ├─ insert closure + targets
                                       ├─ graph_version += 1
                                       └─ audit entry
                                   ── commit ──▶ after-commit listener
                                       ├─ GraphRegistry: new snapshot (overlay)
                                       └─ publish STOMP event
Visitor tab ◀── /topic/buildings/{id}/graph ── event (version, affected IDs)
   └─ intersects remaining route? ── yes ──▶ POST /routes from current step node
                                           └─ "Route updated" banner, redraw
```

Target timing (PRD NFR-03): snapshot swap ≤ 1 s after commit; event received ≤ 2 s; new route drawn ≤ 5 s.

### 5.4 Import (J6)

1. Admin uploads a JSON file → `POST /api/v1/admin/buildings/import:validate` (dry run): parse, map to the engine model, run all validation rules, return errors/warnings and a summary. Nothing is written.
2. Admin confirms → `POST /api/v1/admin/buildings/import` with the same file: validation runs again, then one transaction replaces or creates the building's map data and increments `graph_version`. All-or-nothing (FR-61).
3. After commit: full snapshot rebuild + `MAP_UPDATED` event.

Import replaces the map data of an existing building only if no active closure references entities that would disappear; otherwise it fails with `CONFLICT` listing them.

### 5.5 Algorithm Lab (J5)

`POST /api/v1/lab/compare` → both algorithms on the **same snapshot**, each run 5 times (median time reported, FR-51), recording listener on one run each → response with both results, statistics, visit order (capped, see §9.3) and an `equalCost` flag.

---

## 6. Folder Structure

Monorepo (Blueprint §5), simplified to what this architecture needs.

```
NEXUS-Indoor-Navigation/
├── backend/
│   ├── pom.xml                         (parent: Java 21, dependency versions)
│   ├── routing-engine/
│   │   ├── pom.xml                     (JUnit/AssertJ test deps only)
│   │   └── src/
│   │       ├── main/java/com/nexus/engine/
│   │       │   ├── model/  cost/  constraints/  search/
│   │       │   ├── result/  instructions/  validation/
│   │       └── test/java/com/nexus/engine/
│   │           ├── fixtures/           (hand-built graphs with known answers)
│   │           └── …                   (unit + randomised equivalence tests)
│   └── app/
│       ├── pom.xml
│       └── src/
│           ├── main/java/com/nexus/
│           │   ├── NexusApplication
│           │   ├── building/  mapdata/  importexport/  closure/
│           │   ├── graph/  routing/  lab/  realtime/
│           │   ├── auth/  audit/  common/
│           ├── main/resources/
│           │   ├── application.yml                 (shared defaults)
│           │   ├── application-dev.yml
│           │   ├── application-test.yml
│           │   ├── application-prod.yml
│           │   ├── db/migration/                   (Flyway V1__…, V2__…)
│           │   ├── seed/demo-building.json         (PRD §8.4, import format)
│           │   └── static/                         (frontend build output — generated, git-ignored)
│           └── test/java/com/nexus/                (integration tests, Testcontainers)
├── frontend/
│   ├── package.json  tsconfig.json  next.config  tailwind config
│   ├── public/fonts/  public/icons/
│   └── src/
│       ├── app/                        (pages: /, navigate, algorithms, login, admin/…)
│       ├── features/
│       │   ├── navigation/  lab/  admin/
│       ├── map/  map3d/  realtime/
│       ├── api/                        (client, queries, generated/ types)
│       ├── ui/                         (design-system components)
│       ├── styles/                     (token definitions from DESIGN.md)
│       └── lib/                        (formatting: time, distance; utilities)
│   └── tests/e2e/                      (Playwright + axe)
├── docs/
│   ├── PRD.md  DESIGN.md  ARCHITECTURE.md
│   ├── import-format.md                (JSON building format + validation rules)
│   ├── api.md                          (link to OpenAPI + conventions)
│   └── decisions/                      (short ADRs when an [AD-n] is decided)
├── tools/
│   └── synthetic-graph/                (test-only generator for NFR-02; may live in engine tests)
├── docker/
│   ├── Dockerfile                      (multi-stage: frontend build → backend build → JRE runtime)
│   └── compose.yaml                    (postgres; optional full-stack profile)
├── .github/workflows/                  (ci.yml, deploy.yml)
├── .env.example
├── .gitignore  README.md  LICENSE
```

Changes from the Blueprint tree: the separate `database/` folder is dropped (Flyway migrations and the seed file live in the backend so there is one source); `infrastructure/` becomes `docker/`; frontend folders are organised by feature.

---

## 7. Database Interaction

### 7.1 Schema (Flyway-managed)

All tables have `id BIGINT GENERATED ALWAYS AS IDENTITY` primary keys, `created_at` / `updated_at` (`TIMESTAMPTZ`, UTC). Graph entities also have a human-readable `code` unique within a building.

| Table | Key columns | Constraints / indexes |
|---|---|---|
| `buildings` | code, name, description, `graph_version BIGINT`, `version` (optimistic lock) | unique(code) |
| `floors` | building_id, level, name, elevation_m, plan_image (bytea, nullable), plan_content_type, plan_scale, plan_offset_x/y, plan_rotation_deg | unique(building_id, level) |
| `elevator_shafts` | building_id, code, name | unique(building_id, code) |
| `nodes` | building_id, floor_id, code, x, y, type, name, accessible | unique(building_id, code); index(floor_id) |
| `edges` | building_id, from_node_id, to_node_id, type, length_m, directed, accessible, shaft_id, name | unique(building_id, code); check(length_m > 0); index(from_node_id), index(to_node_id) |
| `locations` | building_id, floor_id, node_id, code, name, type, keywords (text[]), is_common_start | unique(building_id, code) |
| `closures` | building_id, target_type, reason, starts_at, ends_at, ended_at, created_by | index(building_id, ended_at) |
| `closure_targets` | closure_id, edge_id / node_id / shaft_id (exactly one non-null) | FKs to each; check(exactly one) |
| `admin_users` | username, password_hash, role, enabled, failed_attempts, locked_until, last_login_at | unique(username) |
| `audit_entries` (SHOULD) | actor_id, action, entity_type, entity_id, summary | index(created_at) |
| `route_requests` (SHOULD) | building_id, start/destination code, preferences (jsonb), algorithm, status, cost_ms, distance_m, compute_ms, graph_version | index(building_id, created_at) |

Notes:
- **Enumerations** stored as `TEXT` with `CHECK` constraints (readable, easy to migrate).
- Same-floor/different-floor rules for edge types and the heuristic rule are validated in the **engine validator** (application layer), because they depend on joined data and configuration.
- `closure_targets` uses foreign keys rather than an ID array so deleting a referenced node/edge is blocked by the database (PRD FR-65).
- Floor-plan images are stored in PostgreSQL ([AD-6]); max 2 MB; PNG/JPEG/WebP only (no SVG uploads, §10.5).

### 7.2 Access patterns

| Use | Access |
|---|---|
| Admin CRUD | Spring Data JPA repositories in `@Transactional` services; entities use `@Version` optimistic locking; DTOs carry `version` so stale edits return `409 CONFLICT` |
| Graph load | One read-only transaction per building: four set-based queries (floors, nodes, edges, shafts) plus locations — **no lazy loading, no N+1**. Uses lightweight projections, not full entities |
| Location search | Served **from the in-memory snapshot** (names, codes, keywords are already loaded). No DB query per keystroke |
| Route requests | No database reads. Optional async insert into `route_requests` |
| Import | One transaction; bulk inserts with JDBC batching enabled |

### 7.3 Migrations and seed

- Flyway runs on application start in all environments. Migrations are append-only; never edit an applied migration.
- Demo data is **not** a migration. On startup, if `NEXUS_SEED_DEMO=true` and no buildings exist, the app imports `seed/demo-building.json` through the **same import service** admins use (so seed data is validated by the same rules).
- Tests use Testcontainers PostgreSQL with the real migrations.

### 7.4 Later

- `pg_trgm` index if search moves to the database (many buildings).
- PostGIS only if spatial queries (e.g., polygons, nearest-room) become a real requirement.
- Partitioning/retention for `route_requests` once analytics exist (keep 90 days by default).

---

## 8. Authentication & Authorization

### 8.1 MVP model

| Aspect | Decision |
|---|---|
| Who authenticates | **Admins only** (PRD D-8). Visitor features are anonymous |
| Mechanism | **Server-side session** (Spring Security form-style JSON login) with an `HttpOnly`, `Secure`, `SameSite=Lax` session cookie ([AD-2]) |
| Session store | **Spring Session JDBC** (sessions in PostgreSQL) so restarts and redeploys don't log admins out |
| Session lifetime | 8 h absolute, 60 min idle; DESIGN.md §11.2 warning 2 min before idle expiry via `GET /auth/me` |
| CSRF | Spring Security CSRF with a readable `XSRF-TOKEN` cookie; the frontend client echoes it in `X-XSRF-TOKEN` on unsafe methods |
| Passwords | Spring `DelegatingPasswordEncoder` (bcrypt default); minimum 12 characters for bootstrap admin |
| Brute force | Lock account for 15 min after 5 failed attempts; generic "incorrect username or password" message |
| Admin creation | On startup, if no admin exists and `NEXUS_ADMIN_USERNAME` / `NEXUS_ADMIN_PASSWORD` are set, create one. No signup endpoint. No admin-management UI in MVP |
| Logout | Invalidates the server session and clears cookies |

Why sessions instead of JWT: with a single same-origin deployable, a session cookie is simpler and safer (immediate revocation, no token storage in JavaScript, no signing-key management). JWT was recommended in the PRD only for the split-hosting setup ([AD-1], [AD-2]).

### 8.2 Authorization

- Roles: `ADMIN` (MVP). Permission checks use a named authority per capability (`MAP_EDIT`, `CLOSURE_MANAGE`, `AUDIT_VIEW`) granted to `ADMIN`, so an `OPERATOR` role (PRD D-9) can be added later by mapping authorities, not by rewriting checks.
- URL rules: `/api/v1/admin/**` and `/api/v1/auth/me` require authentication; everything else under `/api/v1/**` that is listed as public in §9 is `permitAll`; anything not listed is **denied by default**.
- Method-level checks (`@PreAuthorize` with the authority) on admin services as a second layer.
- The frontend hides admin UI for unauthenticated users, but **the backend is the only enforcement point**.

### 8.3 Later

- `OPERATOR` role, admin user management UI, password reset by email.
- Institutional SSO (OIDC via Spring Security OAuth2 Login) for campus/hospital staff.

---

## 9. API Architecture

### 9.1 Conventions

| Topic | Rule |
|---|---|
| Base path | `/api/v1` |
| Format | JSON, UTF-8, `camelCase` fields; times as ISO-8601 UTC strings; distances in metres (number), durations in **seconds** (number) at the API boundary (converted from engine milliseconds) |
| IDs | Graph entities referenced by **code** (stable, human-readable) within a building; buildings/floors/closures by numeric ID |
| Verbs | `GET` read, `POST` create/compute, `PATCH` partial update (with `version`), `DELETE` remove |
| Validation | Bean Validation on request DTOs; domain validation in services |
| Pagination | `?page=&size=` (max 100) for admin lists (audit, route requests); map bundles are not paginated |
| Errors | PRD §10.4 envelope: `code`, `message`, `reason?`, `details?`, `timestamp`, `path`, with HTTP status mapping from PRD §10.4 and [PRD D-11] |
| Docs | OpenAPI at `/api/v1/openapi.json`; Swagger UI enabled in dev/test, **admin-only in prod** |
| Compatibility | Additive changes only within v1; breaking changes require `/api/v2` |
| Caching | Public `GET` map bundle sends an `ETag` based on `graphVersion`; clients revalidate cheaply |

### 9.2 Endpoints (MVP)

Refines Blueprint §9 to match the PRD.

**Public**

| Method | Path | Purpose |
|---|---|---|
| GET | `/buildings` | List buildings |
| GET | `/buildings/{id}` | Building details |
| GET | `/buildings/{id}/map` | Map bundle (floors, nodes, edges, shafts, locations, active closures, `graphVersion`) |
| GET | `/buildings/{id}/version` | Current `graphVersion` (cheap check after reconnect) |
| GET | `/buildings/{id}/locations/search?q=` | Destination search (FR-10) |
| GET | `/buildings/{id}/closures?status=active\|scheduled` | Current closures (public fields only: target, reason, ends) |
| GET | `/floors/{id}/plan` | Floor-plan image (SHOULD) |
| POST | `/routes` | Calculate route (FR-37) |
| GET | `/routes/algorithms` | Supported algorithms |
| POST | `/lab/compare` | Compare Dijkstra and A* (FR-50–FR-54) |

**Auth**

| Method | Path | Purpose |
|---|---|---|
| POST | `/auth/login` | Start session |
| POST | `/auth/logout` | End session |
| GET | `/auth/me` | Current admin + session expiry |

**Admin** (`/admin/...`)

| Method | Path | Purpose |
|---|---|---|
| POST / PATCH / DELETE | `/admin/buildings`, `/admin/buildings/{id}` | Building CRUD |
| POST / PATCH / DELETE | `/admin/buildings/{id}/floors`, `/admin/floors/{id}` | Floor CRUD |
| PUT / DELETE | `/admin/floors/{id}/plan` | Upload/remove floor plan image (SHOULD) |
| GET | `/admin/buildings/{id}/nodes\|edges\|locations\|shafts` | Admin tables (full fields) |
| PATCH / DELETE | `/admin/nodes/{id}`, `/admin/edges/{id}`, `/admin/locations/{id}`, `/admin/shafts/{id}` | Edit entities (FR-64, FR-65) |
| POST | `/admin/buildings/import:validate` | Dry-run validation |
| POST | `/admin/buildings/import` | Transactional import (create, or replace with `?buildingId=`) |
| GET | `/admin/buildings/{id}/export` | Export (SHOULD) |
| GET / POST | `/admin/closures` | List (filter by status) / create |
| PATCH | `/admin/closures/{id}` | Edit reason / end time |
| POST | `/admin/closures/{id}/end` | End now |
| GET | `/admin/audit` | Activity log (SHOULD) |

Changes from Blueprint §9: `obstacles` → `closures` (PRD naming), edge block/unblock endpoints are replaced by closures targeting edges (one mechanism, FR-41), `register` and `alternatives` are removed (PRD out of scope), creation of individual nodes/edges is done through import in MVP (PRD D-5).

**WebSocket**: `/ws`, topic `/topic/buildings/{id}/graph` (§3.4).

### 9.3 Limits

| Limit | Value |
|---|---|
| Request body (JSON) | 256 KB, except import |
| Import file | 5 MB |
| Floor plan image | 2 MB |
| Lab visit-order list | First 20,000 events (flag `truncated: true` beyond) |
| Search query | 1–64 characters; max 20 results |
| Rate limits (per client IP, in-memory) | `/routes` 60/min, `/lab/compare` 10/min, `/auth/login` 10/min; return `429` with the error envelope |

---

## 10. Security Boundaries

### 10.1 Trust zones

| Zone | Trust | Controls |
|---|---|---|
| Browser (visitor/admin) | **Untrusted** | All input validated server-side; UI hiding is cosmetic |
| Public API & WebSocket | Exposed to the internet | Read-only + compute endpoints; rate limits; size limits; no sensitive data in responses |
| Admin API | Authenticated admins | Session + CSRF + authority checks + audit |
| Application internals | Trusted | Engine receives only validated, immutable data |
| Database | Private | Reachable only from the app (platform private networking / IP allow-list), TLS, least-privilege DB user (no superuser; Flyway uses the same app user in MVP) |
| Secrets | Platform secret store | Env vars only; never in Git, images or logs |

### 10.2 Input handling

- Bean Validation on every request DTO; codes match `^[A-Za-z0-9_-]{1,32}$`; free text (reason, names) length-limited and stored as plain text.
- JSON import is parsed with Jackson into DTOs (no polymorphic type handling), unknown fields rejected, then validated by the engine validator before any write.
- Queries use JPA parameters only; no string-built SQL.
- Search input is matched in memory; no regex built from user input.

### 10.3 Output and browser security

- React escapes text by default; `dangerouslySetInnerHTML` is forbidden.
- Response headers (set by Spring Security): `Content-Security-Policy` (`default-src 'self'`; `connect-src 'self'` covers `wss` same-origin; `img-src 'self' data: blob:`; `frame-ancestors 'none'`), `Strict-Transport-Security`, `X-Content-Type-Options: nosniff`, `Referrer-Policy: strict-origin-when-cross-origin`, `Permissions-Policy` denying unused features.
- Static export has no inline scripts that need `unsafe-inline`; if Next.js emits any, use hashes, not `unsafe-inline`.

### 10.4 Privacy

- No visitor accounts, cookies or tracking for visitors (PRD NFR-08); the only cookies are admin session and CSRF.
- Route request logs store no IP, user agent or user ID. Rate limiting keeps IPs in memory only, for at most the window length.
- URLs contain building/node codes and preferences only.

### 10.5 Specific risks

| Risk | Mitigation |
|---|---|
| Malicious floor-plan upload | Allow PNG/JPEG/WebP only, verify magic bytes, re-serve with fixed `Content-Type` and `nosniff`; SVG uploads rejected |
| Huge or adversarial import (CPU/memory) | 5 MB limit, max 50 floors / 50,000 nodes / 150,000 edges per building, validation time limit |
| CPU exhaustion via Lab | Rate limit; 5-run cap; graph size caps |
| WebSocket abuse | Receive-only destinations; max frame size 8 KB; max subscriptions per session 5; same-origin check on handshake |
| Lost admin edits | Optimistic locking (`409`) |
| Stale route shown as valid | `graphVersion` in every response and event (PRD principle "never mislead") |
| Forwarded IP spoofing | Trust `X-Forwarded-For` only from the platform proxy (`server.forward-headers-strategy` configured for the host) |
| Dependency vulnerabilities | Dependabot + `npm audit` / OWASP dependency-check in CI (fail on high/critical) |

---

## 11. External Services

| Service | MVP | Notes |
|---|---|---|
| Managed PostgreSQL | ✅ | Render/Railway/Neon-class provider, daily backups enabled |
| Container hosting | ✅ | Render or Railway ([AD-5]) |
| GitHub (repo, Actions, Dependabot) | ✅ | — |
| Email, SMS, maps SaaS, analytics SaaS, error-tracking SaaS, CDN, object storage | ❌ | Not needed for MVP |

**Later:** error tracking (e.g., Sentry) once there are real users; CDN in front of static assets; object storage if floor plans grow beyond database-friendly sizes; SSO provider; indoor-positioning SDKs.

---

## 12. AI Architecture

**Not needed for MVP.** Routing is deterministic graph search; instructions are rule-based and must be exactly reproducible and testable. Adding an LLM would add cost, latency, non-determinism and privacy questions without serving a PRD requirement.

**Later (only if a real need appears):** natural-language destination search ("where do I get an X-ray?") could map free text to existing location IDs. If built, it must (a) only choose from existing locations, never invent places or routes, (b) sit behind the same search endpoint with fallback to normal search, and (c) never influence route calculation.

---

## 13. Environment Configuration

### 13.1 Profiles

| Profile | Use | Differences |
|---|---|---|
| `dev` | Local development | Local PostgreSQL via Compose, Swagger UI on, demo seed on, CORS allowed for the frontend dev server origin, readable logs |
| `test` | Automated tests | Testcontainers, fixed `Clock`, seed off unless a test enables it |
| `prod` | Deployed | Secure cookies, Swagger UI admin-only, JSON logs, no CORS, seed off by default |

Local development: the backend runs on `localhost:8080`, the Next.js dev server on `localhost:3000`. Both hostnames are the same *site*, so `SameSite=Lax` cookies work. In `dev` only, the backend allows CORS with credentials from `http://localhost:3000`, and the frontend uses `NEXT_PUBLIC_API_ORIGIN=http://localhost:8080`. In production the frontend uses relative URLs.

### 13.2 Variables

| Variable | Required | Example / default | Purpose |
|---|---|---|---|
| `SPRING_PROFILES_ACTIVE` | yes | `prod` | Profile |
| `DATABASE_URL` | yes | `jdbc:postgresql://host:5432/nexus?sslmode=require` | DB connection |
| `DATABASE_USERNAME` / `DATABASE_PASSWORD` | yes | — (secret) | DB credentials |
| `NEXUS_ADMIN_USERNAME` / `NEXUS_ADMIN_PASSWORD` | first start | — (secret) | Bootstrap admin (§8.1); ignored if an admin exists |
| `NEXUS_SEED_DEMO` | no | `true` in dev, `false` in prod | Import demo building when DB is empty |
| `NEXUS_PUBLIC_ORIGIN` | prod | `https://nexus.example.app` | WebSocket origin check, absolute links |
| `NEXUS_DEV_CORS_ORIGIN` | dev | `http://localhost:3000` | Dev-only CORS |
| `NEXUS_ROUTING_WALKING_SPEED_MPS` | no | `1.2` | PRD §7.3 |
| `NEXUS_ROUTING_STAIRS_SECONDS_PER_FLOOR` | no | `20` | PRD §7.3 |
| `NEXUS_ROUTING_ELEVATOR_WAIT_SECONDS` | no | `30` | PRD §7.3 |
| `NEXUS_ROUTING_ELEVATOR_SECONDS_PER_FLOOR` | no | `5` | PRD §7.3 |
| `NEXUS_ROUTING_STAIRS_PENALTY_FACTOR` | no | `2.0` | PRD §7.3 |
| `NEXUS_BUILDING_TIMEZONE` | no | `Asia/Kolkata` | Display/scheduling of closure times (building-level field later) |
| `NEXT_PUBLIC_API_ORIGIN` | dev only | `http://localhost:8080` | Frontend dev → backend |

Rules:
- Routing constants are validated at startup (positive values; `max_speed ≥ walking_speed`); invalid config fails fast.
- **Changing routing constants requires re-validating all buildings** against the heuristic rule; the app does this at startup and refuses to start if any building fails.
- `.env.example` lists every variable with safe placeholders; real `.env` files are git-ignored.

---

## 14. Error Handling

### 14.1 Backend

- **Domain exceptions** (typed, one per PRD error code family): `ValidationException`, `NotFoundException`, `ConflictException`, `NoRouteException` (with reason and blocking closures), `UnavailableEndpointException` (start/destination), `ImportInvalidException` (with the validation list), `RateLimitedException`.
- One `@RestControllerAdvice` maps them, plus framework exceptions (bean validation, malformed JSON, auth, optimistic lock), to the PRD §10.4 envelope and status codes. Unknown exceptions → `500` with code `INTERNAL_ERROR`, a generic message and a **correlation ID**; the stack trace goes to logs only.
- Every request gets a correlation ID (incoming `X-Request-Id` or generated), included in logs and in error responses.
- The engine never throws for "no route": it returns a `NoRouteResult`. Exceptions in the engine indicate defects.
- Snapshot rebuild failures (e.g., database unavailable) keep the **previous snapshot** serving, log an error, and retry with backoff; the version is not advanced until a rebuild succeeds. Health reports `DEGRADED` if a building's snapshot is behind the database version for more than 60 s.
- Startup: if any building fails to load or validate, the app fails health checks (doesn't silently serve partial data).

### 14.2 Frontend

- The API client converts every non-2xx response into a typed `ApiError` (`code`, `message`, `reason`, `details`, `status`, `correlationId`).
- Components map `code` values to DESIGN.md §8 states; unknown codes fall back to the generic error state.
- TanStack Query retries **GET** requests up to 2 times with backoff for network errors/5xx; **POST** requests are never retried automatically, except the single reroute re-request after a stale `graphVersion` (§4.3).
- `401` on an admin call → redirect to `/login?expired=1`, keeping unsaved form data in memory where possible.
- A top-level React error boundary per page shows the page-level error state with Retry and the correlation ID in Admin views only.

### 14.3 Logging

| Event | Level | Fields |
|---|---|---|
| Route request | INFO (sampled 100% in MVP) | building, algorithm, status, compute_ms, graph_version, correlation ID — no IP |
| Admin change | INFO | actor, action, entity, graph_version |
| Snapshot rebuild | INFO / ERROR | building, version, duration |
| Auth failure | WARN | username (not password), reason |
| Unexpected exception | ERROR | correlation ID, stack trace |

---

## 15. Testing & Deployment

### 15.1 Test pyramid

| Layer | Scope | Tools | Gate |
|---|---|---|---|
| Engine unit | All PRD §13.3 scenarios on fixture graphs; cost model; filters; tie-breaking; instructions; validator | JUnit 5, AssertJ | ≥ 90% line coverage of `routing-engine` (NFR-11) |
| Engine randomised equivalence | ≥ 1,000 random pairs × several random graphs: A* cost == Dijkstra cost; no excluded edge/node used; wheelchair routes have no stairs; results deterministic across runs | JUnit 5 with seeded `Random` (seed printed on failure) | Must pass |
| Engine performance | Synthetic 10k-node / 30k-edge graph: p95 ≤ 200 ms; seed building p95 ≤ 50 ms (NFR-02) | JUnit test in a separate `perf` Maven profile, run in CI nightly and before release | Must pass before release |
| Backend integration | Controllers + services + real PostgreSQL: route API, error envelope, import validate/commit/rollback, closure → snapshot → STOMP event, scheduler expiry with fixed clock, optimistic locking, security rules (401/403/CSRF), rate limits | Spring Boot Test, Testcontainers, STOMP test client | Must pass |
| API contract | OpenAPI spec generated in CI; frontend types regenerated; CI fails if the committed generated types differ | springdoc, openapi-typescript | Must pass |
| Frontend unit/component | Route state machine reducer (every transition in DESIGN.md §8.4), formatting, search combobox, preference rules (FR-34), error mapping | Vitest, React Testing Library | Must pass |
| End-to-end | Journeys J1, J2, J3 (admin closes corridor in one browser context, visitor reroutes in another), J4, J6 import | Playwright on the full Docker stack with demo seed | Must pass on `integration` and `main` |
| Accessibility | axe on P-01–P-07; keyboard-only path for J1 | @axe-core/playwright | 0 critical/serious (PRD SC-7) |

### 15.2 CI pipeline (GitHub Actions)

On every pull request:
1. **Backend:** build, unit + integration tests, coverage check, dependency check.
2. **Frontend:** install (lockfile), lint, type-check, unit tests, static build, bundle-size check (§4.4).
3. **Contract:** generate OpenAPI → regenerate types → fail on diff.

On merge to `integration` / `main`, additionally:
4. Build the Docker image (multi-stage).
5. Run Playwright e2e + axe against the image with Compose.
6. `main` only: push the image and trigger deployment.

Branching follows Blueprint §16 (`main` ← `integration` ← `feature/*`).

### 15.3 Build & deploy

- **Dockerfile (multi-stage):** stage 1 builds the static frontend; stage 2 builds the backend with the frontend output copied into `static/`; stage 3 runs on a slim Java 21 JRE image as a **non-root** user. One image = one version of UI + API.
- **Environments:**
  - `local` — Compose (PostgreSQL) + native dev servers.
  - `staging` (SHOULD) — deployed from `integration`, separate database, demo seed on.
  - `production` — deployed from `main`.
- **Release:** Flyway migrations run at startup before the app is marked healthy; migrations must be backward-compatible with the previous image for one release (expand → migrate → contract) so rollback is a redeploy of the previous image.
- **Health:** platform health check on `/actuator/health` (liveness + readiness; readiness waits for all snapshots to load).
- **Backups:** managed DB daily backups; export of each building's JSON (FR-63) acts as a portable data backup.
- **Free-tier caveat:** if the host sleeps idle services, the first request after sleep is slow and WebSockets drop; clients reconnect and revalidate (§3.4). Acceptable for a demo; use an always-on instance for a pilot ([AD-5]).

---

## 16. MVP vs Future Scalability

### 16.1 MVP (build this)

- Single application instance, single PostgreSQL database.
- In-memory graph snapshots; in-memory STOMP broker; in-memory rate limiting.
- Full snapshot rebuild on map changes; overlay rebuild on closures; full route recomputation on change (PRD A-6).
- One building in production data; design supports several (target per PRD NFR-05: 5 buildings × 10 floors, 50 concurrent users — comfortably within one instance).

### 16.2 Later (only when a measured need appears)

| Trigger | Change |
|---|---|
| Need more than one app instance (availability or load) | Cross-instance graph invalidation via **PostgreSQL LISTEN/NOTIFY** (no new infrastructure); STOMP via an external broker relay (e.g., RabbitMQ) **or** keep per-instance simple brokers fed by the same NOTIFY events; move rate limiting to the platform edge |
| Very large graphs (≫ 50k nodes) or many concurrent routes | Landmark (ALT) heuristics or contraction hierarchies in the engine; precompute per building |
| Many buildings / campus routing (PRD D-12) | Inter-building edges in one campus graph; per-campus snapshots; possibly `pg_trgm` search |
| Analytics dashboard (PRD D-7) | Aggregation queries / materialised views on `route_requests`; retention policy |
| Operator role, SSO | Authority mapping (§8.2); OIDC login |
| Positioning (BLE/Wi-Fi) | New input that sets the current node; routing unchanged |
| Separate frontend hosting / SSR need | Move the static frontend to a CDN or Vercel; then revisit cookie/CORS setup ([AD-1]) |
| Floor plans grow large | Object storage + signed URLs instead of `bytea` |

Explicitly **not** planned: microservices, a separate routing service (Blueprint §6 rule), event sourcing, Kubernetes.

---

## 17. Architecture Decisions Requiring Approval

| ID | Decision | Options | Recommended | Impact |
|---|---|---|---|---|
| **AD-1** ⚠ | Deployment shape (changes PRD D-10) | (a) **Single container**: Next.js static export served by Spring Boot (b) Vercel frontend + separately hosted backend (Blueprint) | **(a)** | One deploy, no CORS, simple same-origin cookies and WebSocket. Loses SSR and Vercel previews, which NEXUS doesn't need. Requires query-string page parameters. |
| **AD-2** ⚠ | Admin auth mechanism (changes PRD D-8's JWT note) | (a) Server session cookie + CSRF, sessions in PostgreSQL (b) JWT in `HttpOnly` cookie (c) JWT in `Authorization` header | **(a)** | Simplest and safest when same-origin; instant logout/revocation; adds `spring-session-jdbc` |
| **AD-3** | Frontend dependency trim | Drop React Flow, Motion and Zustand; use the shared SVG map, CSS transitions and React state + TanStack Query | **Approve** | Smaller bundle and fewer libraries; one map renderer for Navigate, Lab and Admin |
| **AD-4** | Engine cost unit | (a) Integer milliseconds (b) Floating-point seconds | **(a)** | Exact A*/Dijkstra equality checks; no floating-point drift |
| **AD-5** | Host | (a) Render (b) Railway (c) Other container host | **(a) or (b)** — choose by free-tier limits at the time; always-on plan for any real pilot | Affects cold starts and WebSocket stability |
| **AD-6** | Floor-plan image storage (FR-04, SHOULD) | (a) PostgreSQL `bytea`, 2 MB limit (b) Object storage (c) Static files committed with seed data only | **(a)** | No extra service; fine for a few images per building |
| **AD-7** | Realtime protocol | (a) STOMP over WebSocket (Blueprint) (b) Server-Sent Events | **(a)** | Keeps Blueprint stack; SSE would be slightly simpler (server → client only) and is a valid fallback if STOMP causes issues on the host |
