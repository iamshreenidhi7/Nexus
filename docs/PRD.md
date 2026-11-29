# PRD — NEXUS Indoor Navigation & Path Optimization

| Field | Value |
|---|---|
| Product | NEXUS — Intelligent Indoor Navigation & Path Optimization |
| Document | Product Requirements Document (source of truth for implementation) |
| Version | 1.0 (Draft for approval) |
| Status | **Awaiting approval of decisions in §15** |
| Reference | *NEXUS Complete Project Blueprint* (tech stack, API sketch, DB sketch, roadmap) |
| Last updated | 2026-11-29 |

### How to read this document

- **MUST / SHOULD / COULD** follow RFC 2119 meaning. MVP = all MUST items; SHOULD items are in MVP if time allows; COULD items are post-MVP.
- **[A-n]** = Assumption. Treat as true unless changed.
- **[D-n]** = Decision requiring owner approval. Each has a recommended default; the coding agent uses the default until told otherwise.
- IDs (`US-`, `FR-`, `NFR-`) are stable; reference them in commits, PRs and tests.
- Where this PRD and the Blueprint disagree, **this PRD wins**.

---

## 1. Problem, Value Proposition and Target Users

### 1.1 Problem

Large multi-floor buildings — college campuses, hospitals — are hard to navigate:

- Room numbering is inconsistent; signage is incomplete or out of date.
- Routes that work for most people do not work for wheelchair users, people with prams/trolleys, or patients being moved.
- Conditions change during the day: a corridor is closed for cleaning, an elevator is out of service, a wing is cordoned off. Static maps and signage do not reflect this.
- Staff spend time giving directions; visitors arrive late to classes, exams and appointments.

### 1.2 Value Proposition

NEXUS computes the **optimal valid route** between any two points in a building, across floors, that:

1. Respects the user's mobility needs (e.g., never routes a wheelchair user via stairs).
2. Reflects the building's **current** state (blocked corridors, out-of-service elevators).
3. **Re-routes automatically** when the state changes mid-journey.
4. Explains itself in clear step-by-step instructions on a floor map.

Secondary value (academic/technical): an **Algorithm Lab** that makes the routing engine's behaviour visible by comparing Dijkstra and A* on the same graph.

### 1.3 Target Users

| Persona | Description | Primary need |
|---|---|---|
| **Visitor** | New student, parent, patient, guest. First time in the building. Uses a phone or a kiosk/desktop browser. | "Get me from here to Room X quickly." |
| **Accessibility user** | Wheelchair user, person with limited mobility, person pushing a trolley/pram. | "Give me a route I can actually complete." |
| **Facility Admin** | Facilities/IT/security staff who maintain building data and report closures. | "Keep the map correct and close a corridor in seconds." |
| **Technical evaluator** | Faculty, reviewer, recruiter, or student studying algorithms. | "Show me the routing engine is correct and how the algorithms differ." |

### 1.4 Assumptions about the product context

- **[A-1]** The first deployment is a demonstration/pilot for **one building with 3 floors** (per Blueprint MVP), using seeded sample data — not a live hospital deployment.
- **[A-2]** There is **no indoor positioning** (no GPS, BLE, Wi-Fi). The user selects their start point manually.
- **[A-3]** The application is a **web app**: Java 21 + Spring Boot backend (owns all routing logic) and a Next.js/React/TypeScript frontend, per the Blueprint. See [D-1].
- **[A-4]** Users have a modern browser (latest two versions of Chrome, Edge, Firefox, Safari; mobile Safari/Chrome).

---

## 2. Core User Journeys

### J1 — Visitor finds a room (happy path)
1. Visitor opens NEXUS and selects the building (or lands directly on it if only one exists).
2. Searches "Physics Lab" → selects **Lab 301 (Floor 3)** as destination.
3. Selects start point: "Main Entrance" (search, list, or click on map).
4. Taps **Get Route**.
5. Sees the route highlighted on the floor map, total distance, estimated time, number of floor changes, and step-by-step instructions.
6. Steps through instructions; the map switches floors automatically at the elevator/stair step.

### J2 — Wheelchair user gets an accessible route
1. As J1, but enables **Wheelchair accessible** before requesting the route.
2. Route avoids stairs and any edge/node marked inaccessible, and uses only in-service elevators.
3. If no accessible route exists, the user sees a clear "No accessible route" message explaining why (e.g., "The only elevator to Floor 3 is out of service") — never a silently inaccessible route.

### J3 — Corridor is blocked mid-journey (dynamic rerouting)
1. Visitor is following a route that uses Corridor C on Floor 1.
2. Admin marks Corridor C as blocked.
3. Within seconds, the visitor's screen shows a banner: "Your route was affected by a closure. Updated route shown." The new route is drawn from the visitor's **current step**, and the blocked segment is shown in red.

### J4 — Admin takes an elevator out of service
1. Admin logs in → Obstacles → **New closure** → selects "Elevator A" → reason "Maintenance", optional end time 17:00.
2. All routes computed after this exclude Elevator A. Active routes using it are re-routed (as J3).
3. At 17:00 the closure expires automatically (if an end time was set) or the admin ends it manually.

### J5 — Evaluator compares algorithms
1. Opens **Algorithm Lab**, selects the same start/destination.
2. Runs Dijkstra and A* on the same graph and preferences.
3. Sees both routes (expected to have equal cost), explored nodes highlighted for each, and a metrics table: cost, distance, nodes explored, edges relaxed, execution time.

### J6 — Admin loads and maintains building data
1. Admin imports a building definition file (floors, nodes, edges, locations).
2. System validates it and reports errors (e.g., "Location 'Lab 301' references unknown node N999", "Floor 3 is unreachable from Floor 1").
3. Admin corrects individual attributes (e.g., marks a door as not wheelchair accessible) in the admin screens and sees the change on a 2D preview.

---

## 3. User Stories

Acceptance criteria (AC) are the minimum conditions for "done".

### 3.1 Visitor

| ID | Story | Priority | Acceptance criteria |
|---|---|---|---|
| US-01 | As a visitor, I want to search for a destination by name, code or type so I can find it without knowing the room number. | MUST | Search matches name, room code, and keywords; case-insensitive; partial match ("phys" → "Physics Lab"); results show floor and type; ≤ 20 results. |
| US-02 | As a visitor, I want to choose my starting point so the route starts where I am. | MUST | Start can be chosen via search or by clicking a location/node on the map; common entry points (entrances, reception) are listed first. |
| US-03 | As a visitor, I want the best route drawn on the map so I can follow it. | MUST | Route is drawn on the current floor; segments on other floors are indicated; distance, estimated time and floor-change count are shown. |
| US-04 | As a visitor, I want step-by-step instructions so I know where to turn. | MUST | Instructions include turns (left/right/straight), floor transitions ("Take Elevator A to Floor 3"), and arrival. Selecting a step centres the map on it and switches floor if needed. |
| US-05 | As a visitor, I want to switch floors on the map so I can see the whole building. | MUST | Floor selector shows all floors; floors used by the active route are marked. |
| US-06 | As a visitor, I want to be told when my route is affected by a closure and get a new route automatically. | MUST | See FR-40–FR-45. New route appears within 5 s of the admin action (NFR-03). |
| US-07 | As a visitor, I want to see blocked corridors on the map so I understand the detour. | MUST | Blocked edges/nodes are visually distinct on the map with the closure reason on hover/tap. |
| US-08 | As a visitor, I want to see alternative routes so I can choose. | COULD | Post-MVP. See §11. |

### 3.2 Accessibility user

| ID | Story | Priority | Acceptance criteria |
|---|---|---|---|
| US-10 | As a wheelchair user, I want a wheelchair-accessible route so I can complete it. | MUST | Route contains no stairs, no edge or node flagged inaccessible, and no out-of-service elevator. Verified by automated tests over all node pairs of the seed building. |
| US-11 | As a user, I want to avoid stairs without full wheelchair mode. | MUST | Route contains no `STAIRS` edges; other inaccessible flags are not applied. |
| US-12 | As a user, I want to prefer elevators where reasonable. | MUST | Stairs remain allowed but are penalised (FR-24); route may still use stairs if the elevator detour is very long. |
| US-13 | As an accessibility user, I want a clear explanation when no accessible route exists. | MUST | Error message names the reason category (closure vs. no accessible connection in building data) and does not show a partial route. |

### 3.3 Facility Admin

| ID | Story | Priority | Acceptance criteria |
|---|---|---|---|
| US-20 | As an admin, I want to sign in securely so only staff can change the building. | MUST | Admin routes and APIs reject unauthenticated/unauthorised requests (401/403). |
| US-21 | As an admin, I want to block an edge, a node (e.g., a door or junction), or an elevator so routes avoid it. | MUST | Closure takes effect for all route requests within 1 s of save; reason required; optional end time. |
| US-22 | As an admin, I want closures to end automatically at a set time. | SHOULD | Closure with `endsAt` in the past is no longer applied; checked at least every 60 s. |
| US-23 | As an admin, I want to see and end all active closures. | MUST | List of active + scheduled closures with target, reason, creator, start/end; "End now" action. |
| US-24 | As an admin, I want to import a building from a file so I don't enter hundreds of nodes by hand. | MUST | See FR-60–FR-64. |
| US-25 | As an admin, I want to edit attributes of locations, nodes and edges. | MUST | Edit name/type/accessible/directed/length; changes validated; graph version increments. |
| US-26 | As an admin, I want to see who changed what and when. | SHOULD | Closures and data edits record actor and timestamp; viewable in a simple list. |

### 3.4 Technical evaluator

| ID | Story | Priority | Acceptance criteria |
|---|---|---|---|
| US-30 | As an evaluator, I want to run Dijkstra and A* on the same inputs and compare results. | MUST | Both run on the same graph snapshot and preferences; metrics in FR-51. |
| US-31 | As an evaluator, I want to see which nodes each algorithm explored. | MUST | Explored nodes highlighted on the 2D map, distinguishable per algorithm. |
| US-32 | As an evaluator, I want to replay exploration step by step. | SHOULD | Play/pause/step through the visit order with adjustable speed. |

---

## 4. Features and Functional Requirements

### 4.1 Building & Map Display

| ID | Requirement | Priority |
|---|---|---|
| FR-01 | The system MUST display a list of buildings; if exactly one building exists, the user MUST land on it directly. | MUST |
| FR-02 | The Navigate screen MUST render a **2D floor view** per floor: nodes, edges (corridors), locations (labelled), stairs, elevators, and closures. | MUST |
| FR-03 | The 2D view MUST support pan, zoom, floor switching and "fit route". | MUST |
| FR-04 | A floor MAY have a background floor-plan image aligned to the building coordinate system; if none, the view renders the graph only. | SHOULD |
| FR-05 | A basic **3D view** (floors stacked, route drawn across floors) toggleable from the 2D view. See [D-3]. | SHOULD |
| FR-06 | The map component MUST receive building, floor, route and closure data as inputs and MUST NOT fetch navigation data itself (Blueprint §17 contract). | MUST |

### 4.2 Search & Selection

| ID | Requirement | Priority |
|---|---|---|
| FR-10 | Search MUST match `name`, `code` and `keywords` of locations within the selected building, case-insensitive, prefix and substring. | MUST |
| FR-11 | Search results MUST show name, code, type and floor. | MUST |
| FR-12 | User MUST be able to set start and destination from search results or by clicking a location on the map. | MUST |
| FR-13 | Selecting the same start and destination MUST be prevented in the UI and rejected by the API (`SAME_SOURCE_DESTINATION`). | MUST |
| FR-14 | "Swap start/destination" control. | SHOULD |

### 4.3 Routing Engine (core — highest correctness bar)

**Graph model**

| ID | Requirement | Priority |
|---|---|---|
| FR-20 | A building is modelled as a weighted graph: **nodes** (points: junctions, doors, room entrances, stair landings, elevator stops) and **edges** (traversable connections). | MUST |
| FR-21 | Stairs and elevators MUST be edges between nodes on different floors (not visual-only). An elevator serving N floors is represented by one elevator node per floor, connected by elevator edges, grouped under one **elevator shaft** identifier. | MUST |
| FR-22 | Edges MUST support `directed = true` (one-way, e.g., a one-way corridor) and `directed = false` (two-way). | MUST |
| FR-23 | Every edge MUST have a type: `CORRIDOR`, `DOOR`, `STAIRS`, `ELEVATOR`, `RAMP`. Every node and edge MUST have an `accessible` flag (default `true`, except `STAIRS` which are always inaccessible for wheelchair routing). | MUST |

**Cost model** — see [D-2]

| ID | Requirement | Priority |
|---|---|---|
| FR-24 | Edge cost MUST be **estimated traversal time in seconds** (recommended default, [D-2]): <br>• Horizontal edges (`CORRIDOR`, `DOOR`, `RAMP`): `length_m / walking_speed`. <br>• `STAIRS`: `floors_traversed × stairs_seconds_per_floor` (and at least horizontal length / walking speed). <br>• `ELEVATOR`: `elevator_wait_seconds + floors_traversed × elevator_seconds_per_floor`. <br>• **Prefer elevator** multiplies `STAIRS` cost by `stairs_penalty_factor`. <br>All constants are configurable (see §7.3 defaults). | MUST |
| FR-25 | All edge costs MUST be strictly positive. Negative or zero costs MUST be rejected at import/edit. | MUST |
| FR-26 | The response MUST report both total **cost (time, s)** and total **distance (m)**. | MUST |

**Algorithms**

| ID | Requirement | Priority |
|---|---|---|
| FR-27 | The engine MUST implement **Dijkstra** (binary-heap priority queue, adjacency list) and **A***. | MUST |
| FR-28 | A* heuristic MUST be **admissible and consistent** for the cost model: `h(n) = horizontal Euclidean distance(n, goal) / max_speed`, where nodes share a building-wide x/y coordinate system [A-5]. Import validation MUST enforce, for every edge, `cost(u,v) ≥ h-distance(u,v)` so the heuristic stays consistent. | MUST |
| FR-29 | For any valid input, A* and Dijkstra MUST return routes of **equal total cost** (paths may differ on ties). Ties MUST be broken deterministically (e.g., fewer floor changes, then lower node ID) so the same request returns the same route. | MUST |
| FR-30 | Default algorithm for user routing is **A***; Dijkstra selectable via API and Algorithm Lab. | MUST |
| FR-31 | Both algorithms MUST be pluggable behind one routing interface (Blueprint §17 `PathfindingAlgorithm` contract). No separate routing service — Spring Boot owns routing. | MUST |

**Constraints (preferences & dynamic state)**

| ID | Requirement | Priority |
|---|---|---|
| FR-32 | Constraints are applied as **hard filters** during search (edge/node is not traversable), never as large costs: <br>• Active closure on edge or node → excluded. <br>• Out-of-service elevator shaft → all its edges excluded. <br>• `wheelchairAccessible` → exclude `STAIRS`, inaccessible edges, inaccessible nodes. <br>• `avoidStairs` → exclude `STAIRS`. | MUST |
| FR-33 | `preferElevator` is a **soft** preference (cost penalty, FR-24), not a filter. | MUST |
| FR-34 | `wheelchairAccessible` implies `avoidStairs`; UI MUST reflect this (checking wheelchair auto-checks and locks "avoid stairs"). | MUST |
| FR-35 | Start and destination nodes themselves MUST be validated against constraints. If either is closed/inaccessible, return a specific error (`START_UNAVAILABLE` / `DESTINATION_UNAVAILABLE`). | MUST |
| FR-36 | If no path exists, return `NO_ROUTE` with a reason: `BLOCKED_BY_CLOSURE` (a path exists if closures are ignored) or `NO_CONNECTION` (no path even without closures, given preferences). | MUST |

**Route output**

| ID | Requirement | Priority |
|---|---|---|
| FR-37 | Route response MUST include: ordered node list, ordered edge list, total cost (s), total distance (m), floor-change count, floors visited, algorithm used, `graphVersion`, and instructions. | MUST |
| FR-38 | Instructions MUST be generated from geometry and node/edge types: start, turn left/right/slight/straight (from bearing change between consecutive segments; thresholds configurable), pass-through landmarks when a node has a name, floor transitions ("Take Elevator A to Floor 3" / "Take Stairs B up 2 floors"), arrival. Consecutive straight segments MUST be merged. | MUST |
| FR-39 | Each instruction MUST reference its node, floor and cumulative distance so the UI can focus the map on it. | MUST |

### 4.4 Dynamic Obstacles & Rerouting

| ID | Requirement | Priority |
|---|---|---|
| FR-40 | Admin MUST be able to create a **closure** targeting one or more edges, a node, or an elevator shaft, with required reason, start time (default now), and optional end time. | MUST |
| FR-41 | Closures are an **overlay** on the base graph: creating/ending a closure MUST NOT modify node/edge records. | MUST |
| FR-42 | Every change that affects routing (closure start/end/expiry, data edit, import) MUST increment the building's `graphVersion`. In-flight route calculations use the snapshot they started with; new requests use the latest version. | MUST |
| FR-43 | On a routing-affecting change, the backend MUST publish a **graph-change event** to subscribed clients for that building: `{buildingId, graphVersion, changeType, affectedEdgeIds, affectedNodeIds}`. See [D-4]. | MUST |
| FR-44 | A client with an active route MUST, on receiving an event whose affected IDs intersect its remaining route, automatically request a new route from its **current step's node** to the same destination with the same preferences, and show a non-blocking "Route updated due to closure" banner. If the new request fails, show the error state (§10) and keep the old route visible but marked invalid. | MUST |
| FR-45 | On a closure **ending**, a client with an active route SHOULD re-check and, if the new route saves ≥ 15% time (configurable), offer "Faster route available — switch?" rather than switching automatically. | SHOULD |
| FR-46 | If the live connection is lost, the client MUST show "Live updates paused" and, on reconnect, compare `graphVersion` and re-validate the active route. | MUST |
| FR-47 | Visitors reporting obstacles (crowd-sourced reports) — see [D-6]. | COULD |

**[A-6]** Rerouting recomputes the full route (no incremental algorithms such as D* Lite in MVP), per Blueprint §11.

### 4.5 Algorithm Lab

| ID | Requirement | Priority |
|---|---|---|
| FR-50 | User selects building, start, destination, preferences, and runs **both** algorithms on the same graph snapshot. | MUST |
| FR-51 | Show per algorithm: total cost, distance, nodes explored (settled), edges relaxed, path length (nodes), execution time (server-measured, median of 5 runs to reduce noise). | MUST |
| FR-52 | Highlight explored nodes on the 2D map per algorithm (side-by-side or toggle). | MUST |
| FR-53 | Return visit order so the UI can replay exploration (play/pause/step/speed). | SHOULD |
| FR-54 | Clearly state if costs differ (this indicates a defect; FR-29). | MUST |

### 4.6 Administration & Data Management

| ID | Requirement | Priority |
|---|---|---|
| FR-60 | Admin MUST be able to **import** a building (floors, nodes, edges, elevator shafts, locations) from a single structured JSON file. Format defined in `docs/` before implementation. See [D-5]. | MUST |
| FR-61 | Import MUST be **all-or-nothing** (transactional) and MUST validate: unique IDs; references resolve; floors exist; positive lengths/costs; heuristic consistency (FR-28); every location linked to a node; stair/elevator edges connect different floors; elevator shafts consistent; connectivity report (unreachable nodes listed as warnings, not errors). | MUST |
| FR-62 | Validation results MUST list each problem with entity ID and a human-readable message. | MUST |
| FR-63 | Admin MUST be able to export the current building data in the same format (round-trip). | SHOULD |
| FR-64 | Admin MUST be able to create/edit/delete buildings and floors, and edit attributes of nodes, edges and locations via forms. A visual drag-and-drop graph editor is **out of scope** ([D-5]). | MUST |
| FR-65 | Deleting a node or edge referenced by an active closure or a location MUST be blocked with an explanatory error. | MUST |
| FR-66 | Admin screens MUST show a 2D preview of the floor reflecting current data. | MUST |

### 4.7 Analytics

| ID | Requirement | Priority |
|---|---|---|
| FR-70 | Record anonymous route requests (timestamp, building, start, destination, preferences, algorithm, result status, cost, compute time). No personal data. | SHOULD |
| FR-71 | Analytics dashboard (popular destinations, corridor usage, failure rate, algorithm timing). See [D-7]. | COULD |

---

## 5. Non-Functional Requirements

| ID | Category | Requirement |
|---|---|---|
| NFR-01 | Correctness | Routing engine has unit tests for all scenarios in §13.3 and property-based/randomised tests: for ≥ 1,000 random node pairs per test graph, A* cost == Dijkstra cost, no route uses an excluded edge/node, wheelchair routes contain no stairs. |
| NFR-02 | Performance | Server-side route computation p95 ≤ 50 ms for the seed building and ≤ 200 ms for a synthetic graph of 10,000 nodes / 30,000 edges. End-to-end `POST /route` p95 ≤ 500 ms on the deployment target. |
| NFR-03 | Freshness | A closure takes effect for new route requests ≤ 1 s after save; connected clients receive the change event ≤ 2 s after save; affected client shows updated route ≤ 5 s after save. |
| NFR-04 | Concurrency | Route calculations are thread-safe; graph snapshots are immutable once published; concurrent admin edits never produce a partially-updated graph for a request. |
| NFR-05 | Scalability (MVP) | Support 50 concurrent users and 5 buildings × 10 floors without redesign. Graph per building held in memory; no cache server (Redis) required [Blueprint §3]. |
| NFR-06 | Availability | Pilot/demo grade: no formal SLA. Backend restarts rebuild graphs from the database in ≤ 10 s. |
| NFR-07 | Security | Admin auth via Spring Security; passwords hashed (BCrypt or Argon2); stateless token or session per [D-8]; all admin endpoints authorised server-side; input validated on every endpoint; CORS restricted to the frontend origin; no secrets in the repo (env vars only). |
| NFR-08 | Privacy | Visitors are anonymous; no personal data collected for navigation. Analytics records contain no IP addresses or user identifiers. |
| NFR-09 | Accessibility (UI) | Frontend meets **WCAG 2.1 AA**: keyboard-operable, screen-reader labels, route instructions available as text (not map-only), contrast ≥ 4.5:1 (check dark theme colours from Blueprint §10), no information conveyed by colour alone (blocked edges also use a pattern/icon). |
| NFR-10 | Responsiveness | Navigate screen usable at 360 px width (phone) through desktop. |
| NFR-11 | Maintainability | Routing engine has no dependency on Spring, JPA or HTTP (pure Java module/package) so it is unit-testable in isolation. Algorithm package line coverage ≥ 90%. |
| NFR-12 | Observability | Structured logs for route requests (status, compute time, graphVersion) and admin changes. Health endpoint for deployment. |
| NFR-13 | API | REST + JSON, documented with OpenAPI/Swagger; consistent error envelope (§10.4); field names identical between API and frontend types. |
| NFR-14 | Data integrity | Database schema managed by versioned migrations (Flyway); foreign keys enforced; import is transactional. |
| NFR-15 | Portability | Local development runs with one command via Docker Compose (database + backend + frontend). |

---

## 6. Pages / Screens

MVP screens. The Blueprint's separate *Explore* page is merged into *Navigate* (browsing floors is the Navigate screen with no route) — see [D-3].

| ID | Screen | Route | Access | Purpose | Key elements |
|---|---|---|---|---|---|
| P-01 | Building Select / Landing | `/` | Public | Choose building; brief intro | Building cards; skipped automatically if one building (FR-01) |
| P-02 | **Navigate** | `/navigate?building={id}` | Public | Main route planner and map | Top bar: building name, floor selector. Left panel: start/destination search, preferences (wheelchair, avoid stairs, prefer elevator), Get Route. Centre: 2D map (3D toggle if FR-05). Right/bottom panel: summary (time, distance, floor changes), step list with Prev/Next, closure banner. Legend. |
| P-03 | Algorithm Lab | `/algorithms` | Public | Dijkstra vs A* comparison | Same selectors as P-02; Run Comparison; dual map or toggle; metrics table; replay controls (SHOULD). |
| P-04 | Admin Login | `/login` | Public | Admin sign-in | Email/username, password, error message |
| P-05 | Admin — Buildings & Floors | `/admin` | Admin | Manage buildings and floors; entry to import/export | Building list, create/edit/delete, floor list per building, import/export buttons |
| P-06 | Admin — Map Data | `/admin/buildings/{id}/data` | Admin | Inspect/edit nodes, edges, locations, elevator shafts | Tabs with searchable tables; edit forms; 2D preview highlighting the selected entity; validation results |
| P-07 | Admin — Closures | `/admin/closures` | Admin | Create/end closures | Active/scheduled/ended lists; New Closure form (pick target by search or by clicking on 2D preview; reason; start; optional end) |
| P-08 | Admin — Activity Log | `/admin/activity` | Admin | Audit trail | SHOULD (US-26) |
| P-09 | Analytics | `/analytics` | Admin | Usage stats | COULD ([D-7]) |

---

## 7. Roles and Permissions

### 7.1 Roles

| Role | Description | Authentication |
|---|---|---|
| **Visitor** | Anyone using navigation and the Algorithm Lab | None (anonymous) — see [D-8] |
| **Admin** | Facility staff managing data and closures | Username + password |

**[D-9]** A separate **Operator** role (can manage closures only, cannot edit building data) is useful for hospital security staff but is not needed for the MVP pilot. Recommended: **not in MVP**; design permission checks so it can be added later.

### 7.2 Permission matrix

| Capability | Visitor | Admin |
|---|:-:|:-:|
| View buildings, floors, map, closures | ✅ | ✅ |
| Search locations | ✅ | ✅ |
| Request routes / use Algorithm Lab | ✅ | ✅ |
| Receive live graph-change events | ✅ | ✅ |
| Create / end closures | ❌ | ✅ |
| Create / edit / delete buildings, floors, nodes, edges, locations | ❌ | ✅ |
| Import / export building data | ❌ | ✅ |
| View activity log / analytics | ❌ | ✅ |
| Manage admin accounts | ❌ | Seeded via config/migration in MVP (no UI) |

### 7.3 Configurable routing defaults

Configured per deployment (not per user) in backend configuration. Values are **[A-7] assumptions** — confirm or adjust.

| Parameter | Default |
|---|---|
| `walking_speed` | 1.2 m/s |
| `max_speed` (for heuristic) | equal to `walking_speed` (must be ≥ every horizontal speed used) |
| `stairs_seconds_per_floor` | 20 s |
| `elevator_wait_seconds` | 30 s |
| `elevator_seconds_per_floor` | 5 s |
| `stairs_penalty_factor` (prefer elevator) | 2.0 |
| Turn thresholds | straight < 20°, slight 20–60°, turn 60–150°, U-turn > 150° |

---

## 8. Data Requirements

Units: **metres** and **seconds**. IDs: human-readable string codes for graph entities (e.g., `F1-J03`) unique within a building, plus internal surrogate keys.

**[A-5]** All floors of a building share one **x/y coordinate system** in metres (same origin and orientation), so the A* heuristic and the 3D view can compare positions across floors. Each floor has an `elevation_m`.

### 8.1 Entities

| Entity | Key fields | Notes |
|---|---|---|
| **Building** | id, code, name, description, `graph_version` (int), created/updated timestamps | |
| **Floor** | id, building_id, level (int, may be negative), name ("Ground", "Floor 2"), elevation_m, optional floor_plan_image_url + alignment (scale, offset, rotation) | Unique (building_id, level) |
| **Node** | id, building_id, floor_id, code, x, y, type (`JUNCTION`, `ENTRANCE`, `ROOM_ENTRANCE`, `DOOR`, `STAIR_LANDING`, `ELEVATOR_STOP`, `RAMP_END`), name (optional landmark), accessible (bool) | |
| **Edge** | id, building_id, from_node_id, to_node_id, type (`CORRIDOR`, `DOOR`, `STAIRS`, `ELEVATOR`, `RAMP`), length_m, directed (bool), accessible (bool), optional elevator_shaft_id, optional name ("Corridor C") | Cost derived from type + length + config (FR-24); not stored |
| **ElevatorShaft** | id, building_id, code, name ("Elevator A") | Groups elevator stop nodes/edges; closure target |
| **Location** | id, building_id, floor_id, node_id, code ("301"), name ("Physics Lab"), type (`ROOM`, `LAB`, `OFFICE`, `RESTROOM`, `ENTRANCE`, `CAFETERIA`, `RECEPTION`, `WARD`, `OTHER`), keywords (list), is_common_start (bool) | The searchable destinations. Exactly one node per location in MVP. |
| **Closure** | id, building_id, target_type (`EDGE`, `NODE`, `ELEVATOR_SHAFT`), target_ids (list), reason, starts_at, ends_at (nullable), ended_at (nullable), created_by, created_at | Active if `starts_at ≤ now` and not ended/expired |
| **AdminUser** | id, username, password_hash, role, created_at, last_login_at | |
| **AuditEntry** | id, actor_id, action, entity_type, entity_id, summary, created_at | SHOULD |
| **RouteRequestLog** | id, building_id, start_node_id, destination_node_id, preferences, algorithm, status, cost_s, distance_m, compute_ms, graph_version, created_at | SHOULD; anonymous |

### 8.2 Relationships

- Building 1—N Floor, Node, Edge, ElevatorShaft, Location, Closure
- Floor 1—N Node, Location
- Edge N—1 Node (from), N—1 Node (to); N—0..1 ElevatorShaft
- Location N—1 Node
- Closure targets Edge(s) / a Node / an ElevatorShaft (by ID list; validated)

### 8.3 Data rules

- `STAIRS` and `ELEVATOR` edges MUST connect nodes on different floors; all other edge types MUST connect nodes on the same floor.
- `STAIRS` edges are always treated as inaccessible for wheelchair routing regardless of flag.
- Edge `length_m > 0`; for vertical edges, length is the walking length (used for distance reporting).
- Deleting a floor/building cascades to its graph only after confirmation and only if no active closures reference it.

### 8.4 Seed data (MVP)

- One sample building ("NEXUS Demo Block"), **3 floors**, **≈ 30–60 nodes** (Blueprint suggests 20–30; slightly more is recommended so A* vs Dijkstra differences are visible), ≥ 15 named locations, 2 stairwells, 1–2 elevator shafts, at least one one-way corridor, at least one ramp, at least one inaccessible door.
- Seed must include scenarios used in demo/tests: a corridor whose closure forces a detour; an elevator whose closure makes a floor wheelchair-unreachable.
- A larger **synthetic** graph generator (test-only) for NFR-02.
- **[A-8]** Seed data is fictional; no real building plans are required for MVP.

---

## 9. Integrations

| Integration | Purpose | MVP? |
|---|---|---|
| PostgreSQL | Primary data store | ✅ |
| WebSocket (STOMP over Spring) | Push graph-change events to clients ([D-4]) | ✅ |
| OpenAPI/Swagger UI | API documentation | ✅ |
| Hosting: Vercel (frontend), Render/Railway (backend), managed PostgreSQL | Demo deployment (Blueprint §3) — see [D-10] | ✅ (deployment target) |
| PostGIS, Redis | Not needed for MVP; add only on concrete need | ❌ |
| Indoor positioning (BLE/Wi-Fi), CAD/BIM/IFC import, hospital/campus SSO, timetable/room-booking systems | Future | ❌ |

No third-party map, email or SMS services in MVP.

---

## 10. Loading, Empty and Error States

### 10.1 Loading states

| Context | Behaviour |
|---|---|
| Building list / map data | Skeleton cards / map placeholder; if > 10 s, show "Still loading… Retry" |
| Search | Inline spinner after 300 ms debounce; previous results remain until new ones arrive |
| Route calculation | "Get Route" button shows spinner and is disabled; previous route dimmed |
| Rerouting after closure | Banner "Closure detected — updating your route…" while request runs |
| Algorithm Lab | Per-algorithm progress indicator; results appear as each completes |
| Admin import | Progress state "Validating…" → "Importing…"; UI locked until result |

### 10.2 Empty states

| Context | Message / action |
|---|---|
| No buildings | Visitor: "No buildings are available yet." Admin: "Create or import your first building" + buttons |
| Building has no floors / graph | "This building has no map data yet." (Admin: link to import) |
| Search no results | "No places match '…'. Try a room number or a different word." |
| No route requested yet | Map shows floor; panel prompt "Choose a start and destination" + list of common starts |
| No active closures | Admin: "No active closures. All routes are open." |
| Floor not on route | Floor selector indicates which floors the route uses; current floor shows "Your route doesn't pass this floor." |
| Analytics with no data | "No route requests recorded yet." |

### 10.3 Error states (user-facing)

| Error code | When | User message (indicative) | UI behaviour |
|---|---|---|---|
| `VALIDATION_ERROR` | Missing/invalid fields | Field-level messages | Highlight fields |
| `SAME_SOURCE_DESTINATION` | Start = destination | "You're already there." | Prevented in UI |
| `LOCATION_NOT_FOUND` / `NODE_NOT_FOUND` | Unknown ID (stale link) | "That place no longer exists. Please search again." | Clear selection |
| `START_UNAVAILABLE` / `DESTINATION_UNAVAILABLE` | Closed or inaccessible under preferences | "Your destination is currently closed (reason)." | Show closure on map |
| `NO_ROUTE` + `BLOCKED_BY_CLOSURE` | Path exists only through closures | "No route available right now due to closures: Elevator A (maintenance, until 17:00)." | Show closures; suggest relaxing preferences if relevant |
| `NO_ROUTE` + `NO_CONNECTION` | No path in building data under preferences | "No wheelchair-accessible route exists to this location. Please contact reception." | Do not draw any partial route |
| `GRAPH_CHANGED` | Rare: request raced with a change and client requested a specific `graphVersion` | Silent retry once, then normal flow | — |
| Network / 5xx | Backend unreachable | "Can't reach NEXUS. Check your connection." + Retry | Keep last route visible, marked "may be outdated" |
| Live connection lost | WebSocket down | Persistent small banner "Live updates paused — reconnecting…" | FR-46 on reconnect |
| `UNAUTHORIZED` / `FORBIDDEN` | Admin session missing/expired | Redirect to login with "Please sign in again." | Preserve unsaved form input where possible |
| `IMPORT_INVALID` | Import validation failed | List of errors with entity IDs | Nothing is imported |
| `CONFLICT` | Delete entity referenced by closure/location | "Can't delete N012: used by Location 301 and Closure #7." | — |

### 10.4 API error envelope

All errors MUST use one JSON shape containing: `code` (from table above), `message` (human-readable), optional `reason`, optional `details` (field errors or validation list), `timestamp`, `path`. HTTP status: 400 validation, 401/403 auth, 404 not found, 409 conflict, 422 no route / unavailable, 500 unexpected.

**[D-11]** `NO_ROUTE` as HTTP **422** (recommended) vs 200 with `status: NO_ROUTE`. Recommended: 422 with the envelope above.

---

## 11. MVP Scope, Out of Scope, and Success Criteria

### 11.1 MVP scope (MUST)

1. One seeded building, 3 floors, stairs, elevators, ramp, one-way corridor (§8.4).
2. JSON import with validation; admin attribute editing; buildings/floors CRUD.
3. Routing engine: Dijkstra + A*, time-based cost, hard-filter constraints, deterministic tie-breaking, instructions.
4. Preferences: wheelchair accessible, avoid stairs, prefer elevator.
5. Navigate screen with 2D multi-floor map, search, route summary, step-by-step instructions.
6. Closures on edges/nodes/elevator shafts; live change events; automatic client rerouting.
7. Algorithm Lab: side-by-side metrics + explored-node highlighting.
8. Admin authentication.
9. OpenAPI docs, Docker Compose local setup, test suite per §13.

**SHOULD (in MVP if time permits):** basic 3D view (FR-05), floor-plan background images (FR-04), closure auto-expiry (US-22), exploration replay (FR-53), "faster route available" on unblock (FR-45), export (FR-63), audit log (US-26), anonymous route logging (FR-70), swap control (FR-14).

### 11.2 Out of scope (MVP)

- Indoor positioning (BLE beacons, Wi-Fi, GPS), live "blue dot" tracking, AR navigation.
- Alternative / k-shortest routes (US-08).
- Multi-building or outdoor campus routing between buildings ([D-12]).
- Visual drag-and-drop graph editor; CAD/DWG/IFC/BIM import.
- Visitor accounts, saved routes, favourites, history.
- Crowd-sourced obstacle reports ([D-6]).
- Analytics dashboard ([D-7]).
- Crowd/occupancy-aware or predictive routing; digital twin integration.
- Incremental/dynamic shortest-path algorithms (D* Lite, LPA*).
- Native mobile apps, offline mode, voice guidance, multi-language UI.
- Operator role ([D-9]), admin user management UI.
- Redis, PostGIS, microservices, message brokers.

### 11.3 Success criteria (MVP acceptance)

| # | Criterion | Measure |
|---|---|---|
| SC-1 | Routing correctness | 100% of §13.3 scenarios pass; randomised tests (NFR-01) show 0 cost mismatches between A* and Dijkstra and 0 constraint violations |
| SC-2 | A* efficiency | On the seed building, A* explores fewer nodes than Dijkstra on average across all location pairs (expected ≥ 30% fewer; report actual) |
| SC-3 | Performance | NFR-02 targets met (measured and recorded) |
| SC-4 | Dynamic rerouting | Demo J3 and J4 complete end-to-end; updated route visible ≤ 5 s after admin action (NFR-03) |
| SC-5 | Accessibility routing | For every location pair in seed data, wheelchair route is either valid or a correct `NO_ROUTE` with reason |
| SC-6 | Usability | 5 first-time users each complete J1 without help in ≤ 60 s from opening the app |
| SC-7 | UI accessibility | Automated audit (e.g., axe) shows 0 critical/serious violations on P-02 and P-03; Navigate usable by keyboard only |
| SC-8 | Data onboarding | A new 3-floor building can be imported from a JSON file and routed on, with validation catching seeded faulty files |
| SC-9 | Deployability | `docker compose up` runs the full stack locally; demo deployment reachable via public URL ([D-10]) |

---

## 12. Key Domain Rules (summary for the coding agent)

1. **Spring Boot is the only routing authority.** The frontend never computes routes.
2. **Routing engine is pure Java**, independent of Spring/JPA/HTTP, with immutable graph snapshots per building and `graphVersion`.
3. **Constraints are filters; preferences are costs.** Wheelchair/avoid-stairs/closures exclude; prefer-elevator penalises.
4. **Never return a route that violates a hard constraint.** Prefer a clear `NO_ROUTE` over a wrong route.
5. **Vertical movement is part of the graph** (stairs/elevator edges), not just visuals.
6. **A* must be admissible and consistent**; validation enforces the edge-cost ≥ heuristic rule.
7. **Closures overlay the graph**; they never mutate base data.
8. **Keep it simple:** full recomputation on change; in-memory graphs; no extra infrastructure.

---

## 13. Testing Requirements

### 13.1 Levels

- **Unit:** routing engine (graph building, filters, cost, Dijkstra, A*, heuristic, tie-breaking, instruction generation), import validation.
- **Integration:** REST endpoints against a real PostgreSQL (e.g., Testcontainers), closure → event publication, auth on admin endpoints.
- **Frontend:** component tests for search, preferences, route panel states; one end-to-end test each for J1, J2, J3.

### 13.2 Test graphs

Small hand-built graphs with known answers; the seed building; synthetic large graphs (NFR-02).

### 13.3 Required scenarios

| # | Scenario | Expected |
|---|---|---|
| T-01 | Same-floor shortest route | Known optimal cost |
| T-02 | Cross-floor via elevator vs stairs | Chooses lower cost; respects `preferElevator` penalty |
| T-03 | Corridor closure on optimal path | Route avoids it; cost ≥ original |
| T-04 | Closure removes all paths | `NO_ROUTE` / `BLOCKED_BY_CLOSURE` |
| T-05 | Wheelchair, stairs-only floor | `NO_ROUTE` / `NO_CONNECTION` |
| T-06 | Wheelchair, elevator out of service | Other elevator used, or `NO_ROUTE` / `BLOCKED_BY_CLOSURE` |
| T-07 | Avoid stairs (not wheelchair), inaccessible door on path | Door allowed |
| T-08 | One-way corridor | Never traversed backwards |
| T-09 | Disconnected node | `NO_ROUTE` / `NO_CONNECTION` |
| T-10 | Invalid / unknown node | `NODE_NOT_FOUND` |
| T-11 | Start = destination | `SAME_SOURCE_DESTINATION` |
| T-12 | Destination closed | `DESTINATION_UNAVAILABLE` |
| T-13 | Ties | Same request returns identical route every time |
| T-14 | A* vs Dijkstra on random pairs | Equal cost (NFR-01) |
| T-15 | Instructions | Correct left/right on known geometry; floor-change step present; straight segments merged |
| T-16 | Concurrent closure during calculation | Request completes on its snapshot; next request reflects closure |
| T-17 | Import with faulty data (bad reference, negative length, inconsistent heuristic, same-floor stairs) | Rejected with specific errors, nothing persisted |
| T-18 | Closure auto-expiry (if SHOULD implemented) | Not applied after `ends_at` |

---

## 14. Delivery Notes (non-binding)

- Follow the Blueprint's monorepo layout, branch strategy and phase order, with one adjustment: **routing engine + seed data + route API are the first milestone** (Blueprint §18), before UI polish or 3D.
- API endpoints in Blueprint §9 are the starting contract; this PRD adds: elevator-shaft closures, closure (rather than "obstacle") naming, graph-change events, import/export, and the error envelope. Contracts must be written in `docs/` and agreed before frontend integration.
- Blueprint endpoints for `/api/auth/register` and `/api/navigation/alternatives` are **not** in MVP.

---

## 15. Decisions Requiring Approval

The coding agent proceeds with the **Recommended** option unless the owner changes it.

| ID | Decision | Options | Recommended | Why |
|---|---|---|---|---|
| **D-1** | Application form: you asked for "a Java application" | (a) Java Spring Boot backend + Next.js web frontend (Blueprint) (b) Pure-Java desktop app (JavaFX) | **(a)** | Matches Blueprint and team split; works on phones/kiosks; all hard logic still in Java |
| **D-2** | What "optimal" means | (a) Shortest **time** (distance + stair/elevator time model) (b) Shortest **distance** only | **(a)** | Distance-only makes a 4 m elevator ride look "cheaper" than a short walk and ignores waiting; time is what users care about. Distance still reported. |
| **D-3** | 3D view in MVP | (a) 2D required, basic 3D as SHOULD (b) 3D required in MVP (Blueprint lists "one basic 3D visualization") (c) No 3D | **(a)** | 3D is high effort and doesn't affect routing correctness; Explore page merged into Navigate |
| **D-4** | Live update mechanism | (a) WebSocket/STOMP broadcast of change events; client decides whether to reroute (b) Server tracks each active route and pushes new routes (c) Client polling every N s | **(a)** | Blueprint uses WebSocket; broadcasting changes avoids server-side session tracking; client already knows its route |
| **D-5** | How building data is created | (a) JSON import + form editing; no visual editor (b) Full visual graph editor in admin | **(a)** | Visual editor is a large project; import keeps MVP focused on routing |
| **D-6** | Visitor obstacle reporting (Blueprint `POST /api/obstacles` "report") | (a) Admin-only closures in MVP (b) Visitors can report; admin approves before it affects routing | **(a)** | Unmoderated reports could block valid routes; moderation adds a workflow |
| **D-7** | Analytics | (a) Log anonymous route requests only (SHOULD); dashboard post-MVP (b) Full analytics dashboard in MVP | **(a)** | Not in Blueprint MVP list; no value until real usage exists |
| **D-8** | Authentication scope | (a) Admin login only; visitors anonymous (b) Accounts for all users (Blueprint has register endpoint) | **(a)** | Navigation needs no account; reduces privacy and security surface. Token vs session: JWT recommended for separate frontend/backend hosts |
| **D-9** | Operator role (closures only) | (a) Not in MVP (b) Include | **(a)** | Single admin role is enough for a pilot |
| **D-10** | Deployment target | (a) Vercel + Render/Railway + managed PostgreSQL (Blueprint) (b) Local/college server only | **(a)** | Public demo URL; confirm free-tier limits (e.g., backend sleep on idle) are acceptable |
| **D-11** | HTTP status for no-route | (a) 422 + error envelope (b) 200 with status field | **(a)** | Consistent error handling on the client |
| **D-12** | Scope: single building vs campus | (a) Single building per route in MVP (b) Multi-building campus with outdoor connections | **(a)** | Outdoor/inter-building routing can later be modelled as more edges without redesign |
| **D-13** | Routing constants (§7.3) | Confirm or supply values | Use §7.3 defaults | Affect route choice between stairs and elevators |
| **D-14** | Target building type for seed/demo | (a) College block (b) Hospital wing | **(a)** | Easier to author realistic sample data; model is identical |

---

## 16. Assumptions Register

| ID | Assumption |
|---|---|
| A-1 | First release is a single-building, 3-floor demo/pilot with seeded fictional data |
| A-2 | No indoor positioning; start point chosen manually |
| A-3 | Web app: Spring Boot (Java 21) backend + Next.js frontend |
| A-4 | Modern browsers only |
| A-5 | All floors share one metre-based x/y coordinate system; floors have elevations |
| A-6 | Full route recomputation on change (no incremental algorithms) |
| A-7 | Routing constants in §7.3 are reasonable starting values |
| A-8 | No real building plans are required for MVP |
| A-9 | Elevators are modelled as always available unless closed; no live elevator status feed |
| A-10 | One node per location; large rooms with multiple doors are post-MVP |

---

## 17. Glossary

| Term | Meaning |
|---|---|
| Node | A point in the navigation graph (junction, door, room entrance, stair landing, elevator stop) |
| Edge | A traversable connection between two nodes |
| Elevator shaft | Group of elevator stop nodes/edges forming one physical elevator |
| Closure | A temporary, admin-created block on edges, a node, or an elevator shaft (Blueprint: "obstacle") |
| Graph version | Integer incremented on every routing-affecting change in a building |
| Hard constraint | Rule that makes an edge/node untraversable |
| Soft preference | Rule that changes cost but never forbids |
| Admissible heuristic | Never overestimates remaining cost; guarantees A* optimality |
| Consistent heuristic | `h(u) ≤ cost(u,v) + h(v)` for every edge; implies admissible |
