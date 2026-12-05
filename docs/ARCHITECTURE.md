# NEXUS — Architecture (ARCHITECTURE.md)

**Status:** Draft v1.0 — all items in [§18 Architecture Decisions Requiring Approval](#18-architecture-decisions-requiring-approval) approved by the project owner on 2026-11-29
**Sources of truth:** `PRD.md` (behaviour, requirement IDs such as `FR-NAV-04`), `DESIGN.md` (appearance and interaction, IDs such as `DD4`)
**Owner:** Person 2 (Person 3 reviews routing/map sections, Person 4 database sections) — see `AGENTS.md` §15.
**Audience:** The coding agent and the four-person team. This document says **how** NEXUS is built. If it conflicts with PRD.md on behaviour, PRD.md wins and this document must be updated.

---

## How to read this document

- **MUST / SHOULD / MAY** have their usual meaning.
- **[MVP]** = build now. **[FUTURE]** = do not build now; documented so MVP choices don't block it.
- **[ASSUMPTION]** = default chosen without explicit input. **[DECISION]** = needs approval (§18).
- References like *PRD D3* point to decisions in PRD.md §14; they are treated here as **approved with the recommended option** unless the owner says otherwise. If the owner picks a different option, the affected sections are listed in §18.2.

---

## 1. Architecture Summary

NEXUS is **one frontend, one backend, one database**.

```
 Browser
   │  HTTPS (REST, same origin via proxy)      WSS (STOMP, public topics only)
   ▼                                             │
 Next.js frontend (Vercel) ── rewrites /api/* ──┐│
                                                ▼▼
                              Spring Boot backend (single instance)
                              ├─ REST controllers (feature modules)
                              ├─ Routing engine (pure Java, no framework code)
                              ├─ Active-route registry (in memory)
                              └─ STOMP broker (in-memory, built in)
                                                │ JDBC
                                                ▼
                                      PostgreSQL (managed)
```

Core rules:

1. **Spring Boot is the only backend** and the only place routes are calculated (PRD FR-NAV-01). The frontend never computes routes and never contains business rules beyond input validation for UX.
2. **The routing engine is a plain Java library inside the backend** with no Spring, database or web dependencies. It is called by the navigation service. No separate service.
3. **One backend instance in MVP.** This is what allows the in-memory STOMP broker and in-memory active-route registry. Scaling beyond one instance is a [FUTURE] change documented in §14.
4. **No Redis, message broker, PostGIS, search engine, or microservices** in MVP (PRD NFR-MNT-05).
5. **No AI components.** See §10.

---

## 2. Tech Stack and Reasoning

### 2.1 Chosen stack [MVP]

| Layer | Choice | Why |
|---|---|---|
| Frontend framework | **Next.js (App Router) + React + TypeScript** | Agreed in Blueprint; file-based routing matches the page list; first-class Vercel hosting; TypeScript catches contract drift |
| Styling | **Tailwind CSS** (v4) with DESIGN.md tokens defined as the Tailwind theme in `src/styles/tokens.css` (`@theme`; v4 has no `tailwind.config.ts`) | Tokens become the only available values, enforcing DESIGN.md "no raw values" |
| UI primitives | **shadcn/ui** (copied into the repo, built on Radix) | Accessible combobox, dialog, switch, tabs, toast out of the box (DESIGN §11.4); copied source = no heavy runtime dependency |
| Icons | **Lucide React** + small set of custom SVG map glyphs | DESIGN DD3 |
| Motion | **Motion** (Framer Motion successor) | Panel/sheet/toast transitions; respects reduced motion |
| 2D map | **Plain SVG rendered by React** — no map library | Floor plans are simple shapes (PRD A5); SVG gives crisp lines, hit-testing, keyboard focus and accessibility for free; zoom/pan handled by a small internal transform utility |
| 3D map | **Three.js + React Three Fiber + Drei** | Agreed in Blueprint; R3F keeps 3D inside React's data flow (props-only, PRD FR-MAP-07) |
| Graph view (Algorithms) | **Reuse the 2D SVG map** with nodes/edges layer (DESIGN DD5 option a). **React Flow only if DD5 = b.** | Avoids a second rendering library |
| Real-time client | **@stomp/stompjs** | Small, maintained STOMP client over native WebSocket; no SockJS |
| Client state | **React state + URL search params + one React context for the Navigate session** | Navigate state lives in the URL (DESIGN §7.1); no global store library needed. Zustand MAY replace the context if it grows unwieldy |
| Data fetching | **Typed fetch wrapper + small custom hooks** | Few endpoints, little caching need; avoids a data-fetching library |
| API types | **Generated from the backend's OpenAPI spec** (openapi-typescript, dev-only) | Guarantees identical field names across backend and frontend (PRD NFR-MNT-02) |
| Backend | **Java 21, Spring Boot 3.x, Maven** | Agreed in Blueprint; team skill; mature security and WebSocket support |
| Backend modules | Spring Web, Spring Security, Spring Data JPA, Spring WebSocket (STOMP), Spring Validation, Spring Boot Actuator (health only) | All first-party; no extra frameworks |
| Password hashing | **BCrypt** via Spring Security (cost 12) | Standard, built in |
| JWT | **Spring Security OAuth2 Resource Server's JWT support (Nimbus)** with an HMAC secret | First-party; no separate JWT library |
| DTOs / mapping | **Java records + hand-written mappers** | No Lombok, no MapStruct — fewer build-time surprises, explicit code |
| API docs | **springdoc-openapi** | Generates the OpenAPI spec and Swagger UI from code |
| Database | **PostgreSQL 16** | Agreed; relational graph data fits tables well |
| Migrations | **Flyway** | Agreed; versioned, plain SQL |
| Backend tests | **JUnit 5, Spring Boot Test, Testcontainers (PostgreSQL)** | Tests run against a real Postgres, not an in-memory substitute |
| Frontend tests | **Vitest + React Testing Library** (+ `@testing-library/jest-dom` matchers, dev only) | Fast unit/component tests; jest-dom gives readable accessibility assertions (`toBeChecked`, `toHaveAccessibleDescription`) |
| End-to-end + a11y | **Playwright + @axe-core/playwright** | Covers PRD success criteria SC-5/6/9 and DESIGN §11.6 |
| CI | **GitHub Actions** | Same place as the repo |
| Hosting | **Vercel** (frontend), **Render** (backend, Docker), **managed PostgreSQL** (Render Postgres or Neon) | Blueprint; see PRD D11 / §18 AD3 |
| Local dev | **Docker Compose** for PostgreSQL only | Backend and frontend run natively for fast reloads |

### 2.2 Explicitly not used in MVP

| Not used | Reason |
|---|---|
| Redis / caching layer | 20–30 node graph; nothing to cache (PRD D12) |
| External message broker (RabbitMQ, ActiveMQ) | Single backend instance; built-in simple broker is sufficient |
| PostGIS | No spatial queries needed; coordinates are plain numbers |
| Elasticsearch / full-text engine | Case-insensitive substring search in PostgreSQL is enough for a few hundred locations |
| Next.js API routes / server actions for business logic | Would create a second backend (Blueprint rule) |
| GraphQL, gRPC | REST covers every PRD use case |
| Lombok, MapStruct | See above |
| Global state library, data-fetching library | See above |
| Third-party analytics, error-tracking SaaS | Privacy (PRD NFR-PRV) and simplicity; logs suffice for MVP — see §9.4 |
| Kubernetes, service mesh | One container |

---

## 3. Repository and Folder Structure

One monorepo: `NEXUS-Indoor-Navigation` (Blueprint §5). Structure below refines the Blueprint in three ways, each marked ✱:

- ✱ Backend uses **package-by-feature** instead of global `controller/ service/ repository/` folders, so each team member's area is one folder and features stay self-contained.
- ✱ **Migrations live only in the backend** (`db/migration`). The top-level `database/` folder holds documentation, not a second copy of the schema.
- ✱ Frontend map code is split into `map2d/` and `map3d/`, with shared map data types, so the 2D map (MVP default) never imports Three.js.

```
NEXUS-Indoor-Navigation/
├── frontend/
│   ├── public/
│   │   ├── fonts/                  Self-hosted IBM Plex (DESIGN DD2)
│   │   └── icons/                  Custom map glyphs (SVG)
│   ├── src/
│   │   ├── app/                    Next.js routes (one folder per page in PRD §6)
│   │   │   ├── layout.tsx            Root layout: fonts, top bar, toaster, skip link
│   │   │   ├── page.tsx              Landing
│   │   │   ├── navigate/
│   │   │   ├── explore/
│   │   │   ├── algorithms/
│   │   │   ├── login/
│   │   │   ├── admin/
│   │   │   ├── analytics/            [FUTURE]
│   │   │   └── not-found.tsx
│   │   ├── components/
│   │   │   ├── ui/                 shadcn/ui primitives (button, dialog, switch, …)
│   │   │   ├── layout/             TopBar, AccountMenu, PageShell, AppShell
│   │   │   ├── feedback/           Skeleton, EmptyState, Banner, StatusChip, LiveIndicator
│   │   │   ├── floor/              FloorBadge, FloorSelector
│   │   │   ├── navigation/         EndpointsBlock, LocationSearch, PreferenceToggles,
│   │   │   │                       RouteSummary, InstructionList
│   │   │   ├── map2d/              FloorPlanMap, layers (rooms, edges, nodes, route,
│   │   │   │                       blocked, markers), MapControls, Legend
│   │   │   ├── map3d/              BuildingScene, FloorModel, RoutePath3D, CameraControls
│   │   │   ├── algorithms/         AlgorithmResultPanel, ComparisonTable, ExplorationPlayer
│   │   │   └── admin/              Entity tables, entity forms, ClosuresPanel
│   │   ├── lib/
│   │   │   ├── api/                Fetch wrapper, error parsing, one file per resource
│   │   │   │   └── generated/        OpenAPI-generated types (committed, never hand-edited)
│   │   │   ├── realtime/           STOMP connection manager + subscription helpers
│   │   │   ├── map/                Geometry helpers, view transform (zoom/pan), fit-to-route
│   │   │   ├── format/             Distance, time, floor label formatting (DESIGN §13)
│   │   │   └── auth/               Current-user context, role checks for UI
│   │   ├── hooks/                  useBuildingMap, useLocationSearch, useRoute,
│   │   │                           useRouteUpdates, useCurrentUser, useReducedMotion
│   │   ├── state/                  NavigateSessionContext (URL-synced)
│   │   └── styles/                 globals.css (token CSS variables only)
│   ├── tests/                      Vitest unit/component tests
│   ├── e2e/                        Playwright tests (journeys J1–J6, a11y)
│   ├── src/styles/tokens.css       DESIGN.md tokens (Tailwind v4 @theme) — the only colour/spacing/type source
│   ├── next.config.ts              /api rewrite to backend (§6.1)
│   ├── .env.example
│   └── package.json
│
├── backend/
│   ├── src/main/java/com/nexus/
│   │   ├── NexusApplication.java
│   │   ├── common/                 Error model, exception handler, validation helpers,
│   │   │                           request-ID filter, time/clock provider
│   │   ├── config/                 Security, WebSocket, OpenAPI, CORS, properties
│   │   ├── auth/                   Register, login, logout, current user, JWT issuing,
│   │   │                           login rate limiter, admin bootstrap
│   │   ├── user/                   User entity + repository
│   │   ├── building/               Buildings, floors, locations: entities, repositories,
│   │   │                           services, public read controllers, search
│   │   ├── graph/                  Nodes, edges: entities, repositories, validation
│   │   │                           (FR-ADM-03), GraphLoader (DB → engine Graph)
│   │   ├── closure/                Block/unblock edges, elevator availability,
│   │   │                           obstacle records (PRD D3), closure events
│   │   ├── navigation/             Route + compare controllers, NavigationService,
│   │   │                           InstructionGenerator, TimeEstimator,
│   │   │                           ActiveRouteRegistry, RerouteService, RouteHistory
│   │   ├── admin/                  Admin write controllers for building/graph data
│   │   ├── realtime/               STOMP config helpers, topic names, publishers
│   │   └── routing/                ★ Routing engine — pure Java, no Spring imports
│   │       ├── model/                Graph, Node, Edge, EdgeType, NavigationPreferences,
│   │       │                         RouteResult, SearchTrace
│   │       ├── filter/               EdgeFilter (blocked, availability, accessibility)
│   │       ├── cost/                 CostModel (distance + prefer-elevator rule, PRD D4)
│   │       ├── heuristic/            EuclideanHeuristic (3D)
│   │       ├── dijkstra/
│   │       ├── astar/
│   │       └── PathfindingAlgorithm  The Blueprint §17 interface
│   ├── src/main/resources/
│   │   ├── application.yml         Shared config; all secrets via env vars
│   │   ├── application-local.yml   Local profile
│   │   ├── application-prod.yml    Production profile
│   │   ├── db/migration/           Flyway versioned migrations (V1__…, V2__…)
│   │   └── db/seed/                Sample building seed (loaded only when enabled, §5.5)
│   ├── src/test/java/com/nexus/
│   │   ├── routing/                Engine unit tests (PRD §12.3 T1–T13, all-pairs tests)
│   │   ├── <feature>/              Service and controller tests per feature
│   │   └── support/                Testcontainers base, fixtures, test graph builders
│   ├── Dockerfile
│   └── pom.xml
│
├── database/
│   ├── er-diagram.png              Generated/maintained by Person 4
│   └── README.md                   Points to backend/src/main/resources/db/migration
│
├── docs/
│   ├── PRD.md
│   ├── DESIGN.md
│   ├── ARCHITECTURE.md
│   ├── api-contracts.md            Human-readable contract notes; OpenAPI is authoritative
│   ├── openapi.json                Exported spec (committed; CI checks it is current)
│   └── decisions/                  Short ADRs for any change to this document
│
├── infrastructure/
│   ├── docker-compose.yml          Local PostgreSQL
│   └── render.yaml                 Backend + database service definition [ASSUMPTION AD3]
│
├── .github/workflows/              ci.yml, deploy.yml
├── .gitignore                      Includes all .env files
├── README.md                       Setup in ≤ 10 steps
└── LICENSE
```

### 3.1 Ownership (summary — `AGENTS.md` §15 is authoritative)

Full ownership, reviewers and the integration contracts IC1–IC6 between owners are in `AGENTS.md` §15. The summary below must stay consistent with it.

| Folder | Owner |
|---|---|
| `frontend/src/app`, `components/{ui,layout,feedback,floor,navigation,admin}`, `lib/api`, `lib/realtime`, `hooks`, `state` | Person 1 |
| `backend/…/{common,config,auth,user,building,graph,closure,navigation,admin,realtime}` | Person 2 |
| `backend/…/routing`, `frontend/src/components/{map2d,map3d,algorithms}`, `lib/map` | Person 3 |
| `backend/…/db/migration`, `db/seed`, `docs/api-contracts.md`, `database/` | Person 4 (Person 2 reviews) |

### 3.2 Dependency rules (enforced in code review; a test MAY enforce them)

- `routing` MUST NOT import anything from Spring, JPA, `com.nexus` feature packages, or any web/DB library.
- Feature packages talk to each other only through their **service** classes, never through another feature's repository.
- Controllers contain no business logic: validate → call service → map to DTO.
- Entities never leave the service layer; controllers return DTOs (records).
- Frontend map components (`map2d`, `map3d`, `algorithms`) MUST NOT call the API; they receive data via props (PRD FR-MAP-07).
- `map3d` MUST be loaded lazily (dynamic import) so Three.js is downloaded only when the user switches to 3D.

---

## 4. Frontend Architecture

### 4.1 Rendering model

| Page | Rendering | Notes |
|---|---|---|
| Landing | Static at build time, building list fetched on the client | Fast first load; no secrets needed |
| Navigate, Explore, Algorithms | Client-rendered within a static shell | Highly interactive; all data from REST |
| Login | Client-rendered | |
| Admin, Analytics | Client-rendered; shows nothing until `/api/auth/me` confirms Admin role | UI gate is for UX only — the backend enforces authorization (§7) |

Next.js server features are used only for layout, routing and static rendering. **No server-side data fetching with credentials**, no server actions, no API route handlers.

### 4.2 State

| State | Where it lives |
|---|---|
| Building ID, From, To, current floor, preferences, algorithm, view mode (2D/3D) | URL search params (shareable, Back button works) mirrored into `NavigateSessionContext` |
| Building map data (floors, locations, nodes, edges, statuses) | Fetched once per building by `useBuildingMap`; patched in memory by real-time status events |
| Current route + route ID | `useRoute` hook state; replaced by reroute events |
| Current user | `CurrentUserContext`, loaded from `/api/auth/me` on app start |
| Admin form state | Local component state |
| Session-only preferences (PRD FR-ACC-06) | URL + `sessionStorage` |

### 4.3 API client

- One fetch wrapper used by every call: base path `/api`, `credentials: 'include'`, JSON in/out, request timeout (10 s), and parsing of the standard error body (§8.2) into a typed `ApiError`.
- One module per resource in `lib/api/` exposing typed functions that use the **generated** request/response types.
- Hooks expose `{ data, status: 'idle' | 'loading' | 'success' | 'error', error, retry }` so every component can render DESIGN §8 states consistently.
- 401 responses on protected calls clear the current user and redirect to `/login?next=…` (PRD §10.1).

### 4.4 Real-time client

- A single STOMP connection per browser tab, opened lazily when a page needs it (Navigate, Explore, Algorithms, Admin Closures).
- Auto-reconnect with backoff (1 s, 2 s, 5 s, then every 10 s). Connection status feeds the Live indicator (DESIGN §6.22).
- On reconnect: re-subscribe, re-fetch building statuses, and **re-request the current route** (PRD NFR-REL-03), which also re-registers it as active.

### 4.5 Map rendering

- **2D (`map2d`)**: one SVG per visible floor. Layers in order: grid → floor slab → rooms → edges (admin/algorithms only) → blocked edges → route → nodes/markers → labels. Zoom/pan is an SVG transform. Each location is a focusable element with an accessible name. Label visibility depends on zoom (DESIGN §6.11).
- **3D (`map3d`)**: floors are extruded slabs at `floor.height × level`; rooms are low boxes; route is a tube/line through node coordinates. Uses the same input data shape as 2D. Falls back to 2D if WebGL is unavailable or rendering throws (PRD NFR-REL-04).
- Both components receive: building, floors, locations, nodes, edges, statuses, route, selected floor, and callbacks. Their prop contract is the Blueprint §17 `BuildingScene` contract, extended with `nodes`, `edges` and `locations`.
- **IC1 prop list** (`frontend/src/components/map2d/FloorPlanMap.tsx`, `map3d/BuildingScene.tsx`; data shapes in `lib/map/types.ts` are field-for-field subsets of API.md §6.0, so `/map` and N2/N3 payloads pass in unchanged):

  | Prop | 2D | 3D | Purpose |
  |---|---|---|---|
  | `building`, `floors`, `nodes`, `edges`, `locations` | ✅ | ✅ | `/map` payload; edge `blocked`/`blockedReason`/`available` are the statuses |
  | `selectedFloorId` | ✅ | ✅ | Floor drawn (2D) or focused (3D); the page owns floor switching |
  | `route` | ✅ | ✅ | N2 route or N3 A\* result (`nodeIds`, `edgeIds`) |
  | `comparisonRoute` | ✅ | — | Dijkstra result (dashed) |
  | `previousRoute` | ✅ | ✅ | Reroute ghost (inactive) |
  | `focusNodeIds` | ✅ | — | Frame an instruction step instead of the whole route |
  | `selectedLocationId`, `selectedNodeId`, `selectedEdgeId` | ✅ | location only | Selection highlight (node/edge: Admin preview) |
  | `layers.graph`, `exploration.visitedNodeIds` | ✅ | — | Admin/Algorithms graph layer and explored-node overlay |
  | `pulseEdgeIds` | ✅ | ✅ | Blocked badges (2D) / markers (3D) that pulse once (reroute) |
  | `pickMode` + `onNodePick` | ✅ | — | Map-pick for From/To |
  | `onLocationSelect`, `onFloorChange` | ✅ | ✅ | Room chosen; "To 2 ↑" badge (2D) or floor label (3D) activated |
  | `overlays` | ✅ | — | Page-owned overlays (FloorSelector, 2D/3D toggle) |
  | `fitInsets` | ✅ | ✅ | Pixels on each edge covered by page UI (drawer, sheet peek); the view is framed in the rest. Pages use `lib/map/layoutInsets.ts` |
  | `decorative` | ✅ | — | Landing illustration: hidden from assistive technology, no controls or focus stops |

  The 3D view is used through `map3d/BuildingScene3D` (lazy import, WebGL check, error boundary) with a `fallback` (the 2D map) and `onFallback(reason)`. Pages decide whether to offer 3D with `lib/map/webgl.ts` `isWebGLAvailable()`, which does not load Three.js. React Three Fiber is used without Drei; orbit controls come from `three/examples`.

### 4.6 Styling rules

- DESIGN.md tokens are defined once as CSS variables in `globals.css` and exposed through the Tailwind theme. Tailwind's default colour palette is disabled so raw colours cannot be used.
- Components get variants (size, intent) through a single variant helper pattern consistent with shadcn/ui.

---

## 5. Backend Architecture

### 5.1 Layers inside each feature

```
Controller (HTTP / STOMP) → Service (rules, transactions) → Repository (JPA) → PostgreSQL
                                   │
                                   └→ routing engine (pure Java) for navigation features
```

- **Controllers**: request DTO validation (Bean Validation annotations), authorization annotations, call one service method, return a response DTO.
- **Services**: own transactions and business rules; the only layer that calls repositories or the engine.
- **Repositories**: Spring Data JPA interfaces; custom queries only where needed (search, map load).

### 5.2 Routing engine

**Contract (from Blueprint §17, extended):**
- Input: an immutable `Graph`, source node ID, destination node ID, `NavigationPreferences`, and a flag to record a `SearchTrace`.
- Output: `RouteResult` — status (`FOUND` / `NO_ROUTE`), no-route reason (`UNREACHABLE` / `NO_ACCESSIBLE_ROUTE`), ordered node IDs, ordered edge IDs, total distance, explored-node count, and (if requested) a `SearchTrace`: the ordered explored node IDs and, for each node reached, the step at which it was first discovered — used for the exploration animation and its frontier (PRD FR-ALG-03, DESIGN §9.7).

**Behaviour:**
- `EdgeFilter` removes edges before search: blocked, unavailable elevators, stairs when avoid-stairs, inaccessible when wheelchair (PRD FR-ACC-01/02/04). One-way edges are only added in their allowed direction (FR-NAV-07).
- `CostModel`: cost = distance; when prefer-elevator is on, stair edges get a fixed added penalty (PRD D4 option a). Costs therefore stay ≥ straight-line distance.
- `EuclideanHeuristic` uses 3D straight-line distance (x, y, floor height). Admissible because every edge's distance is validated to be ≥ its straight-line length (PRD §8.1).
- Dijkstra and A\* share the filter, cost model and result type; only the priority function differs. Ties are broken deterministically (by node ID) so tests are stable.
- Execution time is measured by the **service**, not the engine, using a monotonic clock, averaged over 5 runs for `/compare` only (PRD FR-ALG-05).
- The engine is stateless and thread-safe; the `Graph` is immutable.

**When two results differ in cost**, it is a bug. The all-pairs test (§15.1) guards this.

### 5.3 Graph loading (PRD D12 option a)

- `GraphLoader` builds an immutable `Graph` for a building **per request** from two queries (nodes with floor heights, edges with status).
- MVP graph size makes this cheap (< 5 ms expected). If NFR-PERF-01 is ever missed, switch to an in-memory graph cache invalidated on any admin write or closure change [FUTURE].

### 5.4 Navigation service flow

1. Validate source/destination exist, belong to the same building, and are selectable or attached to a location (PRD FR-NAV-11, T10/T12).
2. If source = destination → return `FOUND` with zero distance and the "already there" flag (PRD T11).
3. Load graph → call engine → if `FOUND`, generate instructions (`InstructionGenerator`: turn detection from node coordinates and angle thresholds, floor-change steps naming target floor, arrival step), estimate time (`TimeEstimator`: PRD D6 values from configuration).
4. Register the route in `ActiveRouteRegistry` (route ID → building, source, destination, preferences, algorithm, edge IDs, created time). Route ID is a random UUID.
5. Write a `route_history` row (PRD FR-HIST-01). History write failures are logged and never fail the user's request.
6. Return the route DTO including `routeId`.

### 5.5 Seed data and admin bootstrap

- Seed SQL for the sample building lives in `db/seed` and is added to Flyway's locations **only when `NEXUS_SEED_SAMPLE_DATA=true`** (local, demo). Production may enable it for the MVP demo deployment. [ASSUMPTION]
- Accounts are **not** inserted by SQL. On startup, an `AdminBootstrap` component creates the admin (and optional demo user) from environment variables if no user with that email exists. No passwords or password hashes in the repository (PRD §8.3).

### 5.6 Concurrency

- Admin entities carry a `version` column for optimistic locking; a conflicting edit returns `409 CONFLICT` ("This item was changed by someone else. Reload and try again.").
- Block/unblock is idempotent (blocking an already-blocked edge returns success with no new obstacle record).
- Rerouting runs **after the closure transaction commits** (transaction-bound event), so recalculations always see the new status.

---

## 6. Data Flow

### 6.1 Network topology

- **REST**: the browser calls `https://<frontend-domain>/api/*`. Next.js (Vercel) **rewrites** these to the backend. To the browser, the API is same-origin, which allows an `HttpOnly`, `SameSite=Lax` auth cookie with no cross-site cookie issues (§7.2). [DECISION AD1]
- **WebSocket**: Vercel rewrites do not proxy WebSockets, so the browser connects **directly** to `wss://<backend-domain>/ws`. WebSocket traffic carries **public data only** (route updates for an unguessable route ID, building status). No authentication is needed on the socket, and no admin action is possible over it.

### 6.2 Find a route (J1)

```
User sets From/To → Navigate page
  → GET  /api/buildings/{id}/map              (once per building; floors, locations, nodes, edges, statuses)
  → GET  /api/locations/search?buildingId&q    (as user types, debounced 250 ms)
  → POST /api/navigation/route                 (source, destination, preferences, algorithm)
        Backend: validate → load graph → engine → instructions/time → register active route → history
  ← 200 { status: FOUND, routeId, path, edges, distance, time, floorChanges, instructions }
  → STOMP SUBSCRIBE /topic/routes/{routeId}
  → STOMP SUBSCRIBE /topic/buildings/{id}/status
Frontend draws route, instructions, summary.
```

### 6.3 Block a corridor and reroute (J3)

```
Admin → PATCH /api/admin/edges/{id}/block { reason }
  Backend (transaction): set edge.blocked=true, create obstacle record, bump version → commit
  After commit:
    1. Publish /topic/buildings/{id}/status { edgeId, blocked:true, reason }
    2. ActiveRouteRegistry.findByEdge(edgeId) → for each affected route:
         recompute from original source with original preferences/algorithm
         → update registry entry → write history (wasReroute=true)
         → publish /topic/routes/{routeId} { type: REROUTED | NO_ROUTE, route?, reason, blockedEdgeId }
  ← 200 to admin { edge, affectedRouteCount }
User's browser: receives events → updates map statuses → shows reroute sequence (DESIGN §9.6)
```

Target: event delivered < 3 s after commit (PRD NFR-PERF-05). With MVP volumes, expected < 200 ms.

Elevator unavailable follows the identical flow. Unblock publishes the status event only (PRD US-C1).

### 6.4 Active-route lifecycle

- Created on every successful `POST /route` (the client includes the previous `routeId`, if any, so it is replaced, not duplicated).
- Removed when the client sends a STOMP `UNSUBSCRIBE` / disconnects (session disconnect listener), or after **2 hours** of age as a safety net. [ASSUMPTION]
- Lost on backend restart; clients re-request on reconnect (§4.4).

### 6.5 Compare algorithms (J6)

`POST /api/navigation/compare` → service loads graph once → runs each algorithm 5× with trace on the first run → returns both results with explored-node order, metrics and average time. Not registered as an active route; recorded in history only if PRD owner wants it [ASSUMPTION: not recorded].

### 6.6 Admin data edit (J5)

`POST/PUT/DELETE /api/admin/...` → validation (Bean Validation + graph rules FR-ADM-03 in `graph` service) → transaction → `200/201` with the saved DTO → publish `/topic/buildings/{id}/status { type: GRAPH_CHANGED }` so open maps re-fetch map data. Active routes are **not** recomputed on general edits (only on closures). [ASSUMPTION]

---

## 7. Authentication and Authorization

### 7.1 Model (PRD D1, D2)

- Roles: `USER`, `ADMIN`. Guests are unauthenticated.
- All navigation, search, map, explore and compare endpoints are **public**.
- All `/api/admin/**` endpoints require `ADMIN`.
- `/api/auth/me` and `/api/auth/logout` require any authenticated user.

### 7.2 Sessions: stateless JWT in an HttpOnly cookie

| Aspect | Rule |
|---|---|
| Issued by | Backend on successful login (and register, which logs the user in) |
| Contents | Subject (user ID), role, issued-at, expiry. No email or name. |
| Signing | HMAC-SHA256 with `NEXUS_JWT_SECRET` (≥ 32 random bytes) |
| Lifetime | 8 hours; no refresh tokens in MVP — the user logs in again [ASSUMPTION] |
| Transport | Cookie `nexus_session`: `HttpOnly`, `Secure` (prod), `SameSite=Lax`, `Path=/api` |
| Never | Stored in `localStorage`/`sessionStorage`, put in URLs, or readable by JavaScript |
| Logout | Backend clears the cookie. Tokens are not revoked server-side (accepted MVP trade-off given 8 h expiry) |
| Role changes | Take effect at next login (accepted MVP trade-off) |

The backend reads the JWT from the cookie (custom bearer-token resolver) and also accepts an `Authorization: Bearer` header **only in tests and API tools** (local profile).

### 7.3 CSRF

Because authentication uses a cookie:
- `SameSite=Lax` blocks the cookie on cross-site POST/PATCH/DELETE.
- Additionally, every state-changing request MUST carry the header `X-Requested-With: nexus` (set by the fetch wrapper); the backend rejects state-changing requests without it. Browsers cannot add custom headers cross-origin without a CORS preflight, which the backend denies. [ASSUMPTION — simpler than synchronizer tokens and sufficient with Lax cookies]

### 7.4 Password and login protection

- BCrypt cost 12. Minimum length 8 (PRD A13), maximum 128. No other composition rules.
- Login rate limit: 5 failed attempts per account per 15 minutes, plus 20 per IP per 15 minutes, held in memory (single instance). Responds `429` (PRD §10.7).
- Identical error and similar timing for unknown email vs wrong password.
- Registration always creates `USER`; role in the request body is ignored.

### 7.5 Enforcement points

- URL-level rules in the security configuration (`/api/admin/**` → ADMIN).
- Method-level checks on admin services as a second layer.
- Frontend role checks only decide what to show; they are never relied on.

---

## 8. API Architecture

### 8.1 Style and conventions

- REST over JSON, base path `/api`. No version prefix in MVP; a breaking change after launch introduces `/api/v2` [FUTURE]. [ASSUMPTION]
- Resource names plural, kebab-case paths; JSON fields camelCase.
- IDs: numeric internal IDs in URLs; human-readable `code` fields for nodes and locations in payloads and UI (PRD D9).
- Timestamps: ISO-8601 UTC. Distances in metres, times in seconds, as numbers (formatting is the frontend's job).
- Lists in MVP return full arrays (small data). Admin list endpoints accept `limit` (default 200, max 500) so pagination can be added later without breaking callers.
- **OpenAPI generated by springdoc is the authoritative contract.** CI exports it to `docs/openapi.json` and regenerates frontend types; a diff fails the build (§15.2). `docs/api-contracts.md` holds human notes and examples.

### 8.2 Error format

All errors use **RFC 9457 Problem Details** (built into Spring), with two extension fields:

| Field | Meaning |
|---|---|
| `type`, `title`, `status`, `detail` | Standard |
| `code` | Stable machine code, e.g. `VALIDATION_FAILED`, `NOT_FOUND`, `CONFLICT`, `UNAUTHENTICATED`, `FORBIDDEN`, `RATE_LIMITED`, `GRAPH_RULE_VIOLATION`, `INTERNAL_ERROR` |
| `errors` | For validation: list of `{ field, message }` |
| `requestId` | Echo of the request ID for support (DESIGN §8.2 reference code) |

**No-route is not an error.** `POST /api/navigation/route` returns `200` with `status: NO_ROUTE` and a `reason`, because it is a valid answer (PRD FR-NAV-08).

### 8.3 Status codes

| Code | When |
|---|---|
| 200 / 201 / 204 | Success / created / deleted |
| 400 | Malformed JSON, invalid parameter types |
| 401 | Missing or expired session on a protected endpoint |
| 403 | Authenticated but not ADMIN; missing CSRF header |
| 404 | Unknown resource |
| 409 | Optimistic-lock conflict; deleting something still referenced (PRD FR-ADM-04) |
| 422 | Valid JSON that breaks a rule (field validation, graph rules, cross-building route) |
| 429 | Login rate limit |
| 500 | Unexpected error (generic message only) |

### 8.4 Endpoint groups

Blueprint §9 endpoints, adjusted to PRD and this document. Full request/response shapes live in OpenAPI.

| Group | Endpoints | Access |
|---|---|---|
| Auth | `POST /api/auth/register`, `POST /api/auth/login`, `POST /api/auth/logout`, `GET /api/auth/me` | Public / authenticated |
| Read | `GET /api/buildings`, `GET /api/buildings/{id}`, `GET /api/buildings/{id}/floors`, `GET /api/floors/{id}/locations`, `GET /api/buildings/{id}/map`, `GET /api/locations/search?buildingId=&q=` | Public |
| Navigation | `POST /api/navigation/route`, `GET /api/navigation/algorithms`, `POST /api/navigation/compare` | Public |
| Admin data | `POST/PUT/DELETE /api/admin/{buildings,floors,locations,nodes,edges}[/{id}]`, `GET /api/admin/{…}` lists | ADMIN |
| Closures | `PATCH /api/admin/edges/{id}/block`, `PATCH /api/admin/edges/{id}/unblock`, `PATCH /api/admin/edges/{id}/availability`, `GET /api/admin/closures` (active blocks + unavailable elevators), `GET /api/admin/obstacles` (history) | ADMIN |
| Ops | `GET /actuator/health` | Public (status only, no details) |
| [FUTURE] | `POST /api/navigation/alternatives`, user obstacle reports, analytics endpoints | — |

Changes vs Blueprint:
- Block/unblock moved under `/api/admin/` so one URL rule protects all writes.
- Separate `POST/DELETE /api/obstacles` endpoints are dropped; obstacles are created/resolved by block/unblock (PRD D3 a). Obstacle history is read-only.
- `logout` and `availability` added; update/delete for admin entities added (PRD §9.2).

### 8.5 Real-time (STOMP) contract

| Destination | Direction | Payload |
|---|---|---|
| `/ws` | Connect endpoint (native WebSocket) | — |
| `/topic/buildings/{buildingId}/status` | Server → clients | `EDGE_STATUS_CHANGED { edgeId, blocked, available, reason }` or `GRAPH_CHANGED` |
| `/topic/routes/{routeId}` | Server → client | `REROUTED { route }` or `NO_ROUTE { reason, blockedEdgeId }` |

- Clients cannot send application messages (no `@MessageMapping` handlers in MVP). Inbound SEND frames are rejected.
- Subscriptions are allowed only to destinations matching the two patterns above.
- Payloads are versionless JSON with a `type` field; their schemas are documented in `docs/api-contracts.md` and mirrored in a hand-written TypeScript file (OpenAPI doesn't cover STOMP).

---

## 9. Database Interaction

### 9.1 Schema ownership and migrations

- Schema is created **only** by Flyway migrations in `backend/src/main/resources/db/migration`.
- JPA runs with schema validation only (`ddl-auto=validate`): Hibernate never creates or alters tables.
- Migrations are append-only once pushed to `main`. Fixes are new migrations.
- Naming: `V{n}__{description}.sql`, one logical change per file.

### 9.2 Tables (from PRD §8)

`users`, `buildings`, `floors`, `locations`, `navigation_nodes`, `navigation_edges`, `obstacles`, `route_history`.

Key physical rules:

| Rule | Implementation |
|---|---|
| Node/location codes unique per building | Unique index on `(building_id, code)` (building via floor) |
| Floor level unique per building | Unique index `(building_id, level)` |
| Email unique, case-insensitive | Unique index on lower-cased email |
| No self-loops, distance > 0 | CHECK constraints |
| No duplicate directed edge | Unique index `(source_node_id, target_node_id)`; for bidirectional edges, the service also rejects the reverse pair |
| Stairs never accessible | CHECK `NOT (type = 'STAIRS' AND accessible)` |
| One active obstacle per edge | Partial unique index on `edge_id WHERE resolved_at IS NULL` |
| Enumerations | `VARCHAR` + CHECK constraint (simpler to migrate than PG enums) |
| Route path storage | `route_history.path_node_ids` as `BIGINT[]` (needed for corridor analytics, PRD FR-HIST-01) |
| Preferences in history | Three boolean columns (queryable) |
| Optimistic locking | `version` column on buildings, floors, locations, nodes, edges |
| Timestamps | `TIMESTAMPTZ`, set by the application clock |
| Foreign keys | Always declared; `ON DELETE RESTRICT` by default (deletes are guarded by services, PRD FR-ADM-04); `route_history.user_id ON DELETE SET NULL` (PRD §8.4) |

Cross-row graph rules (corridors same floor, stairs/elevators different floors of same building, distance ≥ straight-line) are enforced in the `graph` service, because they span multiple rows.

### 9.3 Access patterns

| Use | Query approach |
|---|---|
| Map load | 4 queries: floors, locations, nodes, edges (+ active obstacle reasons) for one building. No N+1: use fetch joins or projection queries |
| Search | `ILIKE '%q%'` on name and code, plus type match, limited to 20 results. `pg_trgm` index added only if search exceeds NFR-PERF-04 [FUTURE] |
| Graph build | 2 projection queries (nodes with floor height; edges with status) → immutable engine `Graph` |
| Admin lists | Simple queries with `limit` |
| History | Insert only in MVP |

### 9.4 Transactions

- Service methods that write are transactional; read-only services are marked read-only.
- Publishing real-time events and rerouting happen **after commit**.
- Connection pool: HikariCP defaults, max 10 connections (fits small managed Postgres plans).

### 9.5 Data retention job

A scheduled task (daily, Spring scheduling) deletes `route_history` rows older than 12 months (PRD §8.4). Single instance makes this safe without distributed locking.

---

## 10. AI Architecture

**Not needed.** No PRD requirement calls for machine learning or generative AI. Routing is deterministic graph search; instructions are generated by rules; search is substring matching. Adding AI would increase cost, latency and unpredictability with no user benefit.

[FUTURE] candidates, only if a requirement appears: natural-language destination search ("where can I print?"), predictive congestion (PRD out-of-scope). Any such feature would be a separate, optional service call from the backend with a non-AI fallback.

---

## 11. External Services

| Service | Purpose | MVP | Notes |
|---|---|---|---|
| Vercel | Frontend hosting, CDN, `/api` rewrite | ✅ | Preview deployments per PR |
| Render (or Railway) | Backend container hosting | ✅ | Must be an **always-on** plan: free tiers sleep, which breaks WebSockets and adds cold starts [DECISION AD3] |
| Managed PostgreSQL | Database | ✅ | Daily automatic backups required |
| GitHub / GitHub Actions | Source, CI, deploy triggers | ✅ | |
| Email provider | Password reset/verification | [FUTURE] | |
| Error tracking (e.g. Sentry) | Crash reporting | [FUTURE] | Only with PII scrubbing |
| Fonts | IBM Plex | Self-hosted | No Google Fonts calls (privacy, reliability) |
| Third-party analytics | — | Never | PRD NFR-PRV |

No other external calls are made by the frontend or backend.

---

## 12. Environment Configuration

### 12.1 Environments

| Environment | Frontend | Backend | Database | Seed data |
|---|---|---|---|---|
| **local** | `next dev` | Spring `local` profile | Docker Compose PostgreSQL | On |
| **preview** | Vercel preview per PR | Shared staging backend [FUTURE — MVP previews point to production backend read-only use, or are frontend-only] | — | — |
| **production** | Vercel production | Render, `prod` profile | Managed PostgreSQL | On for the MVP demo building [ASSUMPTION] |

[ASSUMPTION] MVP has **local + production only**. A staging backend is added when the team needs to test migrations before production (§14).

### 12.2 Variables

**Frontend** (`frontend/.env.example`)

| Variable | Example | Exposed to browser | Purpose |
|---|---|---|---|
| `NEXUS_API_ORIGIN` | `https://nexus-api.onrender.com` | No (build/server only) | Target of the `/api` rewrite |
| `NEXT_PUBLIC_WS_URL` | `wss://nexus-api.onrender.com/ws` | Yes | STOMP endpoint |

**Backend** (`backend/.env.example`, read via Spring properties)

| Variable | Required | Purpose |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | ✅ | `local` or `prod` |
| `NEXUS_DB_URL`, `NEXUS_DB_USERNAME`, `NEXUS_DB_PASSWORD` | ✅ | Database |
| `NEXUS_JWT_SECRET` | ✅ | ≥ 32 random bytes, base64; different per environment |
| `NEXUS_JWT_TTL` | | Default `PT8H` |
| `NEXUS_ALLOWED_ORIGINS` | ✅ | Frontend origin(s) for WebSocket origin check and CORS |
| `NEXUS_COOKIE_SECURE` | | `true` in prod |
| `NEXUS_ADMIN_EMAIL`, `NEXUS_ADMIN_PASSWORD` | ✅ first run | Admin bootstrap (§5.5) |
| `NEXUS_DEMO_USER_EMAIL`, `NEXUS_DEMO_USER_PASSWORD` | | Optional demo user |
| `NEXUS_SEED_SAMPLE_DATA` | | `true`/`false` |
| `NEXUS_WALKING_SPEED_MPS`, `NEXUS_ELEVATOR_PENALTY_S`, `NEXUS_STAIRS_PENALTY_S`, `NEXUS_PREFER_ELEVATOR_STAIR_PENALTY_M` | | PRD D4/D6 values (defaults 1.2, 20, 10, 15) |
| `NEXUS_API_DOCS_ENABLED` | | `true` local, `false` prod (PRD A14) |

### 12.3 Rules

- Startup MUST fail fast with a clear message if a required variable is missing or the JWT secret is too short.
- `.env*` files are git-ignored; only `.env.example` files are committed (Blueprint §16).
- Secrets are set in Vercel/Render dashboards, never in `render.yaml` or workflow files.
- Configuration values are bound to typed, validated property classes, not read ad hoc.

---

## 13. Error Handling

### 13.1 Backend

- One global exception handler maps exceptions to Problem Details (§8.2):
  - validation → 422 with `errors[]`
  - domain rule violation (custom exception with code) → 422/409
  - not found → 404
  - optimistic lock → 409
  - access denied → 403; unauthenticated → 401
  - anything else → 500 with a generic message; full stack trace **only in logs**
- Every request gets a `requestId` (from `X-Request-Id` or generated), included in logs and error bodies.
- Failures in secondary work never fail the primary action: history write, event publishing, and individual reroute failures are logged; the admin's block still succeeds, and the failing route receives a `NO_ROUTE` event with reason `RECALCULATION_FAILED` if possible.

### 13.2 Frontend

- The fetch wrapper converts every failure into `ApiError { status, code, message, fieldErrors, requestId, isNetworkError, isTimeout }`.
- Components map errors to DESIGN §8 patterns; they never display raw `detail` text from 500 responses.
- Field errors from 422 are attached to form fields by `field` name.
- A route-level error boundary per page shows the page-level error state with Retry; the 3D map has its own boundary that falls back to 2D (PRD NFR-REL-04).
- Network loss → global offline banner (PRD §10.1).

### 13.3 Logging and monitoring [MVP minimum]

- Backend: structured JSON logs to stdout (captured by Render), level INFO in prod. Log route calculations with building, algorithm, status and duration — **never** emails, passwords, tokens or cookies.
- Health check: `/actuator/health` used by Render for restarts.
- Frontend: errors logged to the console only in MVP.

---

## 14. Security Boundaries

### 14.1 Trust zones

| Zone | Trusted? | Notes |
|---|---|---|
| Browser (any user, guest or admin) | **Untrusted** | All input validated server-side; UI gating is cosmetic |
| Vercel edge (rewrite) | Transport only | Passes cookies and headers through; holds no secrets except the API origin |
| Backend | Trusted | Single enforcement point for authentication, authorization, validation |
| PostgreSQL | Trusted, private | Reachable only from the backend (private network / IP allowlist); credentials only in backend env |
| CI | Trusted for build | Has no production DB credentials; deploys via platform integrations |

### 14.2 Controls checklist

| Threat | Control |
|---|---|
| Unauthorized admin actions | URL + method-level ADMIN checks; integration tests for every admin endpoint as guest and USER (PRD SC-10) |
| Token theft via XSS | HttpOnly cookie; React output escaping; no `dangerouslySetInnerHTML`; Content-Security-Policy (self + WS origin) |
| CSRF | SameSite=Lax + required custom header + CORS denies other origins |
| Brute-force login | Rate limiting (§7.4) |
| Injection | JPA parameter binding only; no string-built SQL; search input length-limited (100 chars) |
| Mass assignment | Request DTOs contain only allowed fields; role never accepted from clients |
| WebSocket abuse | No inbound application messages; subscription destination allowlist; origin check; route IDs are random UUIDs; message size and connection limits set |
| Info leakage | Generic 500 messages; API docs disabled in prod; actuator exposes health status only |
| Secrets in repo | `.gitignore`, `.env.example` only; CI secret scanning (GitHub push protection) |
| Dependency vulnerabilities | Dependabot for npm and Maven; CI fails on critical advisories |
| Transport | HTTPS/WSS only in prod; HSTS on frontend |
| Privacy | No location tracking; history has no IP/device data (PRD FR-HIST-02); aggregate analytics only |

Security headers (frontend via Next.js config, backend via Spring Security): CSP, HSTS, `X-Content-Type-Options: nosniff`, `Referrer-Policy: strict-origin-when-cross-origin`, `frame-ancestors 'none'`.

---

## 15. Testing Approach

### 15.1 Test pyramid

| Level | Tool | What | Owner |
|---|---|---|---|
| Engine unit | JUnit 5 | PRD §12.3 T1–T13 on small hand-built graphs; heuristic admissibility; filter rules; tie-breaking | Person 3 |
| Engine property | JUnit 5 | **All-pairs on seed building**: Dijkstra cost = A\* cost (SC-2); A\* explores ≤ Dijkstra on average (SC-3); wheelchair routes contain no stairs/inaccessible/unavailable edges (SC-4) | Person 3 |
| Service | JUnit 5 + Testcontainers | Graph rules (FR-ADM-03), instruction generation, time estimate, reroute selection, history writing, delete guards | Person 2 / 4 |
| API | Spring Boot Test + Testcontainers | Every endpoint: success, validation, 401/403, 404, 409; Problem Details shape; no-route response | Person 2 / 4 |
| Migration | Testcontainers | All migrations apply cleanly to an empty DB; seed loads | Person 4 |
| Frontend unit/component | Vitest + RTL | Formatters, API error parsing, hooks state machines, components' loading/empty/error states | Person 1 / 3 |
| End-to-end | Playwright (against local stack) | J1 cross-floor route; J2 accessible + no-accessible-route; J3 two-browser reroute < 3 s (SC-5); J5 admin add room → routable (SC-8); login flows | All |
| Accessibility | axe in Playwright + manual (DESIGN §11.6) | Every page, zero serious/critical violations | Person 1 |
| Performance | Simple timing assertions in API tests + one manual Lighthouse run per release | NFR-PERF-01/02/03 | Person 2 / 1 |

Coverage target: **≥ 90% line coverage for `routing`**, no hard target elsewhere — test the rules, not the getters. [ASSUMPTION]

### 15.2 Contract checks

- CI starts the backend, exports OpenAPI, regenerates frontend types; any diff in `docs/openapi.json` or `lib/api/generated` fails the build until committed. This is how backend and frontend stay in sync (PRD NFR-MNT-02).

### 15.3 CI pipeline (`ci.yml`, on every push to `main` and every PR into `main`)

1. Backend: build, unit + integration tests (Testcontainers), OpenAPI export.
2. Frontend: install, type-check, lint, unit tests, contract diff check, production build.
3. E2E + axe: start Postgres + backend + frontend, run Playwright on every push and PR to `main`. [ASSUMPTION]
4. Dependency audit.

Everyone works on `main` — no feature or `integration` branches (AGENTS.md §12.2). Pull before pushing and keep CI green on `main`.

---

## 16. Deployment Approach

### 16.1 MVP pipeline

| Step | How |
|---|---|
| Branches | Single branch: everyone works on `main`; no feature or `integration` branches (AGENTS.md §12.2) |
| Frontend | Vercel Git integration: every PR gets a preview; `main` deploys to production |
| Backend | Render builds the `backend/Dockerfile` (multi-stage: Maven build → slim Java 21 runtime, non-root user) on push to `main`; health check `/actuator/health` |
| Database migrations | Flyway runs automatically on backend startup; a failed migration stops startup, so the previous version keeps serving |
| Backups | Managed Postgres daily backups; take a manual snapshot before any release that contains a migration |
| Rollback | Frontend: Vercel instant rollback. Backend: redeploy previous image. Migrations are forward-only, so every migration MUST be backward-compatible with the previous backend version (add columns before using them; remove columns one release later) |
| Release check | Manual smoke test of J1 and J3 on production after each deploy |

### 16.2 Backend container rules

- Runs as a non-root user; exposes one port; memory limits set via JVM flags for the plan size.
- Graceful shutdown enabled so in-flight requests finish; WebSocket clients reconnect to the new instance.
- Exactly **one** instance (in-memory broker and registry). Zero-downtime deploys are not guaranteed in MVP; a short reconnect is acceptable and handled by the client (§4.4).

---

## 17. MVP vs Future Scalability

| Concern | MVP (now) | Trigger to change | Future change |
|---|---|---|---|
| Backend instances | 1 | Need for zero-downtime deploys or > ~1,000 concurrent live users | Multiple instances behind a load balancer; STOMP broker relay to an external broker (e.g. RabbitMQ) or Redis pub/sub; active-route registry in Redis; sticky sessions not required |
| Graph loading | Per request from DB | NFR-PERF-01 missed, or graphs > ~5,000 nodes | In-memory graph cache per building, invalidated by admin/closure events |
| Rerouting | Full recompute (PRD FR-OBS-06) | Many active routes per closure causing delay | Batch recompute in a worker pool; incremental algorithms only if measured need |
| Search | `ILIKE` | Search > 500 ms or fuzzy search needed | `pg_trgm` index; full-text search |
| Spatial data | Plain x/y + floor height | Real CAD imports, outdoor/indoor linking | PostGIS |
| Auth | JWT cookie, 8 h, no revocation | Need for forced logout, longer sessions, SSO | Refresh tokens with server-side store; SSO via OAuth2/OIDC |
| Rate limiting | In-memory | Multiple instances | Shared store (Redis) or gateway rate limiting |
| Environments | local + prod | First migration that risks data | Staging backend + DB, preview frontends pointed at it |
| Observability | Logs + health check | Production users beyond demo | Error tracking with PII scrubbing, metrics dashboard |
| Multi-building / multi-tenant | Admins manage all buildings | Separate organisations | `organization_id` scoping on buildings and users; per-building admin role |
| Positioning (BLE/Wi-Fi) | Not supported | PRD scope change | New positioning module feeding "current node" into the same route API |
| Analytics | History recorded only | PRD D8 approved for build | Read-only aggregate queries over `route_history`; materialised views if slow |

MVP choices that keep these doors open: the engine is isolated and stateless; all real-time traffic goes through two topic patterns; history stores full paths; IDs and enums are stable; config is externalised.

---

## 18. Architecture Decisions Requiring Approval

### 18.1 New decisions

| # | Decision | Options | Recommendation | Status |
|---|---|---|---|---|
| **AD1** | How the browser reaches the REST API | (a) Through Vercel `/api` rewrites (same-origin cookie) · (b) Directly to the backend domain with CORS and cross-site cookies · (c) Custom domains on the same site (`app.` / `api.`) | **(a)** for MVP — avoids cross-site cookie problems (Safari) with no extra cost; (c) when the team owns a domain | ✅ **Approved** — (a) Vercel `/api` rewrites |
| **AD2** | Package structure | (a) Package-by-feature (this document) · (b) Layered as in Blueprint | **(a)** — clearer ownership and fewer cross-module edits | ✅ **Approved** — (a) Package-by-feature |
| **AD3** | Backend hosting tier | (a) Render paid always-on instance · (b) Free tier (sleeps after inactivity) | **(a)** — free tier breaks live rerouting and fails NFR-PERF-02 after sleep. Confirm budget | ✅ **Approved** — (a) Render paid always-on instance |
| **AD4** | Session expiry behaviour | (a) 8 h, re-login, no refresh token · (b) Refresh tokens | **(a)** for MVP | ✅ **Approved** — (a) 8 h, no refresh token |
| **AD5** | Seed data in production | (a) Enabled for the MVP demo deployment · (b) Production starts empty; admin enters data | **(a)** | ✅ **Approved** — (a) Seed enabled for demo |
| **AD6** | When E2E tests run | (a) On every push and PR to `main` · (b) Nightly only | **(a)** — `main` is the only branch, so it must stay green | ✅ **Approved** — (a) Every push and PR to `main` |

### 18.2 PRD/DESIGN decisions this document assumes (recommended options)

| Decision | Assumed | Sections affected if changed |
|---|---|---|
| PRD D1 Public navigation | Public | §7.1, §8.4, §14.2 |
| PRD D2 Token sessions | JWT in HttpOnly cookie | §7.2–7.3 |
| PRD D3 Blockage source of truth | Edge flag + obstacle history | §6.3, §8.4, §9.2 |
| PRD D4 Prefer elevator | Stair penalty | §5.2, §12.2 (env vars) |
| PRD D7 Alternatives | Post-MVP | §8.4 |
| PRD D9 Node IDs | Numeric ID + code | §8.1, §9.2 |
| PRD D11 Host | Render | §11, §16 (Deployment) |
| PRD D12 Graph loading | Per request | §5.3, §17 |
| DESIGN DD5 Algorithms graph | On floor plan (no React Flow) | §2.1, §3 |

---

## 19. Change Log

| Version | Date | Change |
|---|---|---|
| — | 2026-11-29 | All decisions in §18.1 approved by the project owner with the recommended options |
| 1.1 | 2026-11-29 | Added the backend foundation: typed environment configuration, health-only Actuator, RFC 9457 error handling, request correlation, stateless endpoint security, CORS, and local-only OpenAPI documentation. |
| 1.0 | 2026-11-29 | Initial architecture derived from PRD.md v1.0, DESIGN.md v1.0 and the NEXUS Blueprint |
| 1.1 | 2026-11-29 | Frontend: Tailwind v4 theme lives in `src/styles/tokens.css`; added `@testing-library/jest-dom` (dev) — approved by the project owner (Person 3), 2026-11-29 |
| 1.6 | 2026-12-06 | §5.2 IC2: `SearchTrace` adds `discoveredNodes` (node, step) so N3 can return `discoveredNodes` and the Algorithms map can outline the frontier — by Person 3 with the project owner's go-ahead, **needs Person 2 review** (consumer). NFR-PERF-06 measured: 3D view 56 fps (p95 frame 17 ms) on Intel UHD integrated graphics in Edge at 1440×900 while orbiting |
| 1.5 | 2026-12-05 | §4.5 IC1: `BuildingScene` gains `previousRoute` and `pulseEdgeIds` so the reroute sequence (DESIGN §9.6) also shows in 3D; 3D routes draw on (§9.4) — by Person 3, **needs Person 1's approval** |
| 1.4 | 2026-12-03 | §4.5 IC1: added `fitInsets` (2D and 3D) and `decorative` (2D) — by Person 3, **needs Person 1's approval**. Routing engine: JaCoCo (build-only plugin) enforces the AGENTS.md §11 90 % line-coverage rule in `mvn verify`; all-pairs tests now also run on the seed loaded through `GraphLoader` (T5.6) |
| 1.3 | 2026-11-30 | §4.5: IC1 prop list for `FloorPlanMap` and `BuildingScene` written by Person 3 — ✅ **approved by Person 1** (IC1 consumer), 2026-12-01. Installed the approved `three` and `@react-three/fiber` (Drei not needed) |
| 1.2 | 2026-11-29 | Branching: everyone works on `main`; removed `feature/*` and `integration` branches (§9.1, §15.3, §16.1, AD6), matching AGENTS.md §12.2 — approved by the project owner (Person 3), 2026-11-29 |
| 1.4 | 2026-12-02 | Backend features implemented by Person 2 (IMPLEMENTATION_PLAN T3.1, T3.7, T5.2, T5.4, T5.7, Phases 6, 7, 8, 14, 16, T20.3): JPA entities/repositories, graph rules, `GraphLoader`, admin bootstrap, JWT cookie auth with per-account login lockout, API.md §9 rate limits, public reads, route/compare, active-route registry, route history + daily retention, admin CRUD, closures, STOMP `/ws` with origin/SEND/destination/subscription/frame/connection guards, after-commit status publishing and rerouting. Deviations for review: (1) springdoc pinned to **2.8.9** — 2.10.1 fails to start on Spring Boot 3.5 (invalid Swagger UI path pattern); (2) `NEXUS_PREFER_ELEVATOR_STAIR_PENALTY_M` is validated but not passed to the engine, whose `CostModel` hard-codes the same 15 m (needs Person 3 if it should be configurable); (3) time estimate adds the D6 penalty per elevator edge and per stair flight; (4) integration tests use Testcontainers, or an existing empty database via `NEXUS_TEST_DB_URL`/`_USERNAME`/`_PASSWORD`; (5) `OpenApiContractTest` keeps `docs/openapi.json` equal to the code (§15.2) |
| 1.5 | 2026-12-05 | Hardening and deployment by Person 2 (T20.2, T20.7, T20.8, T20.9, T21.2, T21.9, T1.7): API responses send `Content-Security-Policy: default-src 'none'; frame-ancestors 'none'` (Swagger UI excepted) on top of Spring Security's nosniff / X-Frame-Options / no-store / HSTS; request logs record the route template and user ID instead of the raw URL; `GraphLoader` reads its two projection queries with plain JDBC and route/compare run in one read-only transaction — a 1,000-node route now takes about 100 ms (NFR-PERF-01, asserted by `HardeningApiTest`); CI gains an `e2e` job running the Playwright + axe journeys against a real backend with the seed (AD6); Dependabot for Maven, npm and Actions; `infrastructure/render.yaml` (one always-on instance, secrets entered in the dashboard); graceful shutdown and container-sized heap (§16.2) |
