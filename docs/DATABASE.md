# DATABASE.md — NEXUS Data Model

| Field | Value |
|---|---|
| Product | NEXUS — Indoor Navigation & Path Optimization |
| Document | Database source of truth (schema, constraints, indexes, data lifecycle) |
| Version | 1.0 (Draft for approval) |
| Depends on | `PRD.md` v1.0, `ARCHITECTURE.md` v1.0 |
| Last updated | 2026-11-29 |

### How to use this document

- This document is authoritative for **table and column definitions**. Flyway migrations implement it exactly; any schema change updates this file in the same pull request.
- **[DB-n]** = database decision requiring owner approval. The recommended option applies until changed. Items marked ⚠ refine a detail in `ARCHITECTURE.md` §7.1.
- Rules marked **(DB)** are enforced by the database. Rules marked **(APP)** are enforced by the application (engine validator or services) because they need joins, configuration or business context.

---

## 1. Database Technology

| Item | Choice |
|---|---|
| Engine | **PostgreSQL 16** (managed service) |
| Extensions | **None** in MVP |
| Encoding / collation | UTF-8; default collation of the managed provider |
| Time | All timestamps `timestamptz`, stored and compared in **UTC**; display time zone per building |
| Schema | One schema: `nexus` (keeps application objects separate from `public`) |
| Access | Spring Data JPA (admin CRUD), set-based read queries for graph loading, JDBC batching for import (ARCHITECTURE.md §7.2) |
| Migrations | Flyway |
| Sessions | Spring Session JDBC tables in the same database (ARCHITECTURE.md §8.1) |

**Why PostgreSQL alone is enough:** the data is small (a building is thousands of rows, not millions), strongly relational, and needs strict integrity (foreign keys, check constraints, transactions for all-or-nothing imports). Routing reads come from in-memory snapshots, so the database serves admin writes and occasional full graph loads.

---

## 2. Design Principles

1. **Store facts, derive everything else.** Edge costs, closure status, floor-change counts, accessibility of a route and location floors are computed, not stored.
2. **Integrity in the database first.** Anything expressible as a key, foreign key or check constraint is enforced **(DB)**. Only rules that need joins or configuration are **(APP)**.
3. **No cross-building references.** Composite foreign keys make it impossible for a node, edge, location or closure target to point at an entity in another building.
4. **Stable codes for people, surrogate IDs for joins.** Every graph entity has an immutable-in-practice `code` (unique per building) used by the API, import files and UI; `id` columns are internal.
5. **History survives map edits.** Logs record codes and text snapshots, not foreign keys to map entities that may later be removed.
6. **No speculative tables or columns.** Analytics, operator roles, organisations, multi-campus routing and positioning have no schema until they are built (PRD §11.2).

---

## 3. Entity–Relationship Diagram

```mermaid
erDiagram
    BUILDINGS ||--o{ FLOORS : has
    BUILDINGS ||--o{ ELEVATOR_SHAFTS : has
    BUILDINGS ||--o{ NODES : has
    BUILDINGS ||--o{ EDGES : has
    BUILDINGS ||--o{ LOCATIONS : has
    BUILDINGS ||--o{ CLOSURES : has
    FLOORS ||--o{ NODES : "located on"
    FLOORS ||--o| FLOOR_PLANS : "optional image"
    NODES ||--o{ EDGES : "from"
    NODES ||--o{ EDGES : "to"
    ELEVATOR_SHAFTS ||--o{ EDGES : "groups elevator edges"
    NODES ||--o{ LOCATIONS : "entrance of"
    CLOSURES ||--|{ CLOSURE_TARGETS : targets
    EDGES ||--o{ CLOSURE_TARGETS : "closed by"
    NODES ||--o{ CLOSURE_TARGETS : "closed by"
    ELEVATOR_SHAFTS ||--o{ CLOSURE_TARGETS : "closed by"
    ADMIN_USERS ||--o{ CLOSURES : "created / ended by"
    ADMIN_USERS ||--o{ AUDIT_ENTRIES : "actor of"
    BUILDINGS ||--o{ AUDIT_ENTRIES : "context of"
    BUILDINGS ||--o{ ROUTE_REQUESTS : "logged for"
```

Session tables (`spring_session`, `spring_session_attributes`) are framework-owned and not shown.

### 3.1 Relationship summary

| Relationship | Cardinality | Delete behaviour |
|---|---|---|
| Building → Floors, Shafts, Nodes, Edges, Locations | 1 : N | **RESTRICT** (building deletion is an explicit admin flow that removes children first in one transaction; §7.4) |
| Floor → Nodes | 1 : N | RESTRICT |
| Floor → Floor plan | 1 : 0..1 | **CASCADE** (the image has no meaning without the floor) |
| Node → Edges (from / to) | 1 : N each | RESTRICT |
| Elevator shaft → Edges | 1 : N (elevator edges only) | RESTRICT |
| Node → Locations | 1 : N (a door may serve several rooms) | RESTRICT |
| Closure → Closure targets | 1 : 1..N | CASCADE |
| Edge / Node / Shaft → Closure targets | 1 : N | RESTRICT (PRD FR-65); see §7.3 for removal of ended-closure targets |
| Admin user → Closures, Audit entries | 1 : N | RESTRICT (admins are disabled, not deleted) |
| Building → Audit entries, Route requests | 1 : N | Audit: RESTRICT; Route requests: CASCADE (anonymous operational data) |

---

## 4. Tables

### 4.0 Conventions (apply to every table unless stated)

| Convention | Rule |
|---|---|
| Primary key | `id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY` |
| Codes | `code text NOT NULL`, **(DB)** check `code ~ '^[A-Za-z0-9_-]{1,32}$'`, unique per building |
| Names / free text | `text` with **(DB)** length checks (`char_length(...) BETWEEN 1 AND n`); no `varchar(n)` |
| Enumerations | `text` + **(DB)** `CHECK (col IN (...))` (§5) |
| Coordinates / lengths | `double precision`, metres; **(DB)** range checks (these also exclude `NaN` and `Infinity`) |
| Timestamps | `created_at timestamptz NOT NULL DEFAULT now()`, `updated_at timestamptz NOT NULL DEFAULT now()` on mutable tables; `updated_at` maintained by the application |
| Optimistic locking | `lock_version bigint NOT NULL DEFAULT 0` on admin-editable tables (ARCHITECTURE.md §7.2) |
| Same-building integrity | Parent tables expose `UNIQUE (id, building_id)`; children reference `(child_fk, building_id)` |

### 4.1 `buildings`

| Column | Type | Null | Default | Constraints / notes |
|---|---|---|---|---|
| id | bigint identity | no | | PK |
| code | text | no | | **unique**; code pattern |
| name | text | no | | length 1–120 |
| description | text | yes | | length ≤ 1000 |
| time_zone | text | no | `'Asia/Kolkata'` | IANA zone name; **(APP)** validated as a known zone |
| graph_version | bigint | no | `1` | `CHECK (graph_version >= 1)`; incremented in the same transaction as every routing-affecting change (PRD FR-42) |
| lock_version | bigint | no | `0` | optimistic lock |
| created_at / updated_at | timestamptz | no | `now()` | |

Notes: `time_zone` replaces the `NEXUS_BUILDING_TIMEZONE` variable in ARCHITECTURE.md §13.2 (that variable becomes the default for new buildings only). ⚠ [DB-4]

### 4.2 `floors`

| Column | Type | Null | Default | Constraints / notes |
|---|---|---|---|---|
| id | bigint identity | no | | PK; `UNIQUE (id, building_id)` |
| building_id | bigint | no | | FK → `buildings(id)` RESTRICT |
| level | integer | no | | `CHECK (level BETWEEN -10 AND 200)`; **unique (building_id, level)** |
| name | text | no | | length 1–40 ("Ground", "Floor 2") |
| elevation_m | double precision | no | | `CHECK (elevation_m BETWEEN -100 AND 1000)`; **(APP)** strictly increasing with `level` within a building |
| lock_version, created_at, updated_at | | | | |

### 4.3 `floor_plans` (SHOULD — PRD FR-04)

Separate from `floors` so loading floors and graphs never reads image bytes. ⚠ [DB-3]

| Column | Type | Null | Default | Constraints / notes |
|---|---|---|---|---|
| floor_id | bigint | no | | **PK** and FK → `floors(id)` **CASCADE** |
| content_type | text | no | | `CHECK (content_type IN ('image/png','image/jpeg','image/webp'))` |
| image | bytea | no | | `CHECK (octet_length(image) BETWEEN 1 AND 2097152)` (2 MB, ARCHITECTURE.md §9.3) |
| scale_m_per_px | double precision | no | | `CHECK (scale_m_per_px > 0 AND scale_m_per_px <= 10)` |
| offset_x_m / offset_y_m | double precision | no | `0` | range ±100000 |
| rotation_deg | double precision | no | `0` | `CHECK (rotation_deg > -360 AND rotation_deg < 360)` |
| sha256 | text | no | | hex digest; used as the HTTP `ETag` |
| lock_version, created_at, updated_at | | | | |

**(APP)** File signature (magic bytes) must match `content_type` (ARCHITECTURE.md §10.5).

### 4.4 `elevator_shafts`

| Column | Type | Null | Default | Constraints / notes |
|---|---|---|---|---|
| id | bigint identity | no | | PK; `UNIQUE (id, building_id)` |
| building_id | bigint | no | | FK → `buildings(id)` RESTRICT |
| code | text | no | | **unique (building_id, code)** |
| name | text | no | | length 1–60 ("Elevator A") |
| lock_version, created_at, updated_at | | | | |

### 4.5 `nodes`

| Column | Type | Null | Default | Constraints / notes |
|---|---|---|---|---|
| id | bigint identity | no | | PK; `UNIQUE (id, building_id)` |
| building_id | bigint | no | | FK → `buildings(id)` RESTRICT |
| floor_id | bigint | no | | **composite FK `(floor_id, building_id)` → `floors(id, building_id)`** RESTRICT |
| code | text | no | | **unique (building_id, code)** |
| type | text | no | | §5 `node_type` |
| x / y | double precision | no | | metres, building-wide coordinate system (PRD A-5); `CHECK (x BETWEEN -100000 AND 100000)`, same for y |
| name | text | yes | | landmark name, length 1–80 |
| accessible | boolean | no | `true` | |
| lock_version, created_at, updated_at | | | | |

`building_id` duplicates `floors.building_id` on purpose: it is needed for the per-building `code` uniqueness and the composite foreign keys, and the composite FK guarantees the two can never disagree.

**(APP)** No two nodes on the same floor closer than 0.1 m (likely data-entry error — reported as a validation **warning**).

### 4.6 `edges`

| Column | Type | Null | Default | Constraints / notes |
|---|---|---|---|---|
| id | bigint identity | no | | PK; `UNIQUE (id, building_id)` |
| building_id | bigint | no | | FK → `buildings(id)` RESTRICT |
| code | text | no | | **unique (building_id, code)** |
| from_node_id | bigint | no | | composite FK `(from_node_id, building_id)` → `nodes(id, building_id)` RESTRICT |
| to_node_id | bigint | no | | composite FK `(to_node_id, building_id)` → `nodes(id, building_id)` RESTRICT |
| type | text | no | | §5 `edge_type` |
| length_m | double precision | no | | `CHECK (length_m > 0 AND length_m <= 10000)` (PRD FR-25) |
| directed | boolean | no | `false` | `true` = traversable only from → to (PRD FR-22) |
| accessible | boolean | no | `true` | |
| shaft_id | bigint | yes | | composite FK `(shaft_id, building_id)` → `elevator_shafts(id, building_id)` RESTRICT |
| name | text | yes | | length 1–80 ("Corridor C") |
| lock_version, created_at, updated_at | | | | |

**(DB) checks**
- `CHECK (from_node_id <> to_node_id)` — no self-loops.
- `CHECK ((type = 'ELEVATOR') = (shaft_id IS NOT NULL))` — elevator edges and only elevator edges belong to a shaft.
- `CHECK (type <> 'STAIRS' OR accessible = false)` — stairs are never wheelchair-accessible (PRD FR-23, §8.3), so the flag cannot contradict the rule.
- **Unique pair rule:** unique index on `(building_id, LEAST(from_node_id, to_node_id), GREATEST(from_node_id, to_node_id), type)` — at most one edge of each type between two nodes, regardless of direction. Two-way movement is modelled with `directed = false`, never with two opposite one-way edges of the same type.

**(APP) checks** (engine validator, PRD FR-61, ARCHITECTURE.md §3.2)
- `STAIRS` and `ELEVATOR` edges connect nodes on **different** floors; all other types connect nodes on the **same** floor.
- All elevator edges of one shaft connect `ELEVATOR_STOP` nodes, at most one stop per floor per shaft.
- Heuristic consistency: for both cost profiles, edge cost ≥ horizontal distance between endpoints ÷ `max_speed`.
- For horizontal edges, `length_m` ≥ straight-line distance between endpoints − 0.5 m tolerance (an edge cannot be shorter than the gap it spans).

### 4.7 `locations`

| Column | Type | Null | Default | Constraints / notes |
|---|---|---|---|---|
| id | bigint identity | no | | PK |
| building_id | bigint | no | | FK → `buildings(id)` RESTRICT |
| node_id | bigint | no | | composite FK `(node_id, building_id)` → `nodes(id, building_id)` RESTRICT |
| code | text | no | | **unique (building_id, code)** ("301", "MAIN_ENT") |
| name | text | no | | length 1–120 ("Physics Lab") |
| type | text | no | | §5 `location_type` |
| keywords | text[] | no | `'{}'` | `CHECK (cardinality(keywords) <= 20)`; **(APP)** each keyword 1–40 characters, stored lower-case, no duplicates |
| is_common_start | boolean | no | `false` | shown first as start options (PRD US-02) |
| lock_version, created_at, updated_at | | | | |

The location's floor is **derived from its node** (no `floor_id` column), so the two can never disagree. ⚠ [DB-2]

### 4.8 `closures`

| Column | Type | Null | Default | Constraints / notes |
|---|---|---|---|---|
| id | bigint identity | no | | PK; `UNIQUE (id, building_id)` |
| building_id | bigint | no | | FK → `buildings(id)` RESTRICT |
| reason | text | no | | `CHECK (char_length(btrim(reason)) BETWEEN 1 AND 200)` |
| target_summary | text | no | | Human-readable snapshot of the targets at creation ("Corridor C (F1), Elevator A"), length 1–300; keeps history readable after map edits (§7.3) |
| starts_at | timestamptz | no | `now()` | |
| ends_at | timestamptz | yes | | scheduled end; `NULL` = until further notice; `CHECK (ends_at IS NULL OR ends_at > starts_at)` |
| ended_at | timestamptz | yes | | set when an admin ends it early ("End now"), or cancels a scheduled closure |
| created_by | bigint | no | | FK → `admin_users(id)` RESTRICT |
| ended_by | bigint | yes | | FK → `admin_users(id)` RESTRICT; `CHECK ((ended_at IS NULL) = (ended_by IS NULL))` |
| lock_version, created_at, updated_at | | | | |

**Derived status** (never stored):

| Status | Condition at time `now` |
|---|---|
| `SCHEDULED` | `ended_at IS NULL AND starts_at > now` |
| `ACTIVE` | `ended_at IS NULL AND starts_at <= now AND (ends_at IS NULL OR ends_at > now)` |
| `ENDED` | `ended_at IS NOT NULL OR (ends_at IS NOT NULL AND ends_at <= now)` |

⚠ [DB-5] `closures.target_type` from ARCHITECTURE.md §7.1 is removed: each target row already states its own type (§4.9), so a closure-level type would duplicate it.

**(APP)** `starts_at` may not be more than 5 minutes in the past when created (prevents back-dated closures); `ends_at` no more than 1 year ahead.

### 4.9 `closure_targets`

| Column | Type | Null | Default | Constraints / notes |
|---|---|---|---|---|
| id | bigint identity | no | | PK |
| closure_id | bigint | no | | composite FK `(closure_id, building_id)` → `closures(id, building_id)` **CASCADE** |
| building_id | bigint | no | | (integrity only) |
| edge_id | bigint | yes | | composite FK `(edge_id, building_id)` → `edges(id, building_id)` RESTRICT |
| node_id | bigint | yes | | composite FK `(node_id, building_id)` → `nodes(id, building_id)` RESTRICT |
| shaft_id | bigint | yes | | composite FK `(shaft_id, building_id)` → `elevator_shafts(id, building_id)` RESTRICT |

**(DB) checks**
- `CHECK (num_nonnulls(edge_id, node_id, shaft_id) = 1)` — exactly one target per row.
- Partial unique indexes: `(closure_id, edge_id) WHERE edge_id IS NOT NULL`, same for `node_id` and `shaft_id` — no duplicate targets in one closure.

**(APP)** A closure has at least one target (enforced in the create transaction). Target count ≤ 50 per closure.

### 4.10 `admin_users`

| Column | Type | Null | Default | Constraints / notes |
|---|---|---|---|---|
| id | bigint identity | no | | PK |
| username | text | no | | **unique**; `CHECK (username = lower(username) AND username ~ '^[a-z0-9._-]{3,40}$')` |
| password_hash | text | no | | Spring `DelegatingPasswordEncoder` format (`{bcrypt}…`); `CHECK (char_length(password_hash) BETWEEN 20 AND 255)` |
| role | text | no | `'ADMIN'` | `CHECK (role IN ('ADMIN'))` — extended when `OPERATOR` is added (PRD D-9) |
| enabled | boolean | no | `true` | admins are disabled, never deleted |
| failed_attempts | integer | no | `0` | `CHECK (failed_attempts >= 0)` |
| locked_until | timestamptz | yes | | lockout after 5 failures (ARCHITECTURE.md §8.1) |
| last_login_at | timestamptz | yes | | |
| created_at / updated_at | timestamptz | no | `now()` | |

No email, phone or real name is stored (not needed for MVP).

### 4.11 `audit_entries` (SHOULD — PRD US-26)

Append-only.

| Column | Type | Null | Default | Constraints / notes |
|---|---|---|---|---|
| id | bigint identity | no | | PK |
| actor_id | bigint | no | | FK → `admin_users(id)` RESTRICT |
| building_id | bigint | yes | | FK → `buildings(id)` RESTRICT; `NULL` for non-building actions (e.g., login) |
| action | text | no | | §5 `audit_action` |
| entity_type | text | no | | §5 `audit_entity_type` |
| entity_code | text | yes | | code or numeric ID as text of the affected entity; **no FK** (history survives deletions) |
| summary | text | no | | length 1–300, human-readable ("Ended closure on Elevator A") |
| graph_version | bigint | yes | | building version after the change |
| created_at | timestamptz | no | `now()` | |

No `updated_at` / `lock_version`: rows are never updated (§9.2).

### 4.12 `route_requests` (SHOULD — PRD FR-70)

Anonymous operational log; written asynchronously after a route response (ARCHITECTURE.md §5.2). Append-only.

| Column | Type | Null | Default | Constraints / notes |
|---|---|---|---|---|
| id | bigint identity | no | | PK |
| building_id | bigint | no | | FK → `buildings(id)` **CASCADE** |
| start_node_code | text | no | | code, **no FK** (survives map edits) |
| destination_node_code | text | no | | code, **no FK** |
| wheelchair | boolean | no | | |
| avoid_stairs | boolean | no | | |
| prefer_elevator | boolean | no | | |
| algorithm | text | no | | §5 `algorithm` |
| status | text | no | | §5 `route_status` |
| no_route_reason | text | yes | | §5 `no_route_reason`; `CHECK ((status = 'NO_ROUTE') = (no_route_reason IS NOT NULL))` |
| cost_ms | bigint | yes | | `CHECK (cost_ms IS NULL OR cost_ms > 0)`; set only when `status = 'OK'` |
| distance_m | double precision | yes | | set only when `status = 'OK'` |
| compute_ms | integer | no | | `CHECK (compute_ms >= 0)` |
| graph_version | bigint | no | | |
| created_at | timestamptz | no | `now()` | |

Preferences are three boolean columns rather than JSON: there are exactly three, they are fixed by the PRD, and booleans are type-checked. No IP, user agent, session or user identifier is stored (PRD NFR-08).

Lab comparisons (`/lab/compare`) are **not** logged.

### 4.13 Spring Session tables (framework-owned)

`spring_session` and `spring_session_attributes`, created by a Flyway migration using the official Spring Session JDBC PostgreSQL script for the Spring Session version in use (not by automatic schema initialisation). Expired sessions are removed by Spring Session's cleanup job. Only admin sessions exist; visitors never create sessions.

---

## 5. Enumerations

| Name | Column(s) | Allowed values |
|---|---|---|
| `node_type` | nodes.type | `JUNCTION`, `ENTRANCE`, `ROOM_ENTRANCE`, `DOOR`, `STAIR_LANDING`, `ELEVATOR_STOP`, `RAMP_END` |
| `edge_type` | edges.type | `CORRIDOR`, `DOOR`, `STAIRS`, `ELEVATOR`, `RAMP` |
| `location_type` | locations.type | `ROOM`, `LAB`, `OFFICE`, `RESTROOM`, `ENTRANCE`, `CAFETERIA`, `RECEPTION`, `WARD`, `OTHER` |
| `admin_role` | admin_users.role | `ADMIN` |
| `algorithm` | route_requests.algorithm | `DIJKSTRA`, `ASTAR` |
| `route_status` | route_requests.status | `OK`, `NO_ROUTE`, `START_UNAVAILABLE`, `DESTINATION_UNAVAILABLE` |
| `no_route_reason` | route_requests.no_route_reason | `BLOCKED_BY_CLOSURE`, `NO_CONNECTION` |
| `audit_action` | audit_entries.action | `LOGIN`, `LOGIN_FAILED_LOCKOUT`, `BUILDING_CREATED`, `BUILDING_UPDATED`, `BUILDING_DELETED`, `FLOOR_CREATED`, `FLOOR_UPDATED`, `FLOOR_DELETED`, `MAP_IMPORTED`, `ENTITY_UPDATED`, `ENTITY_DELETED`, `CLOSURE_CREATED`, `CLOSURE_UPDATED`, `CLOSURE_ENDED` |
| `audit_entity_type` | audit_entries.entity_type | `ADMIN_USER`, `BUILDING`, `FLOOR`, `FLOOR_PLAN`, `NODE`, `EDGE`, `ELEVATOR_SHAFT`, `LOCATION`, `CLOSURE` |

Adding a value is a migration that replaces the check constraint. Values are never renamed; removed values stay allowed while historical rows use them.

---

## 6. Indexes (driven by real queries)

Every index below exists because of a named query. Unique constraints create indexes automatically and are listed where they serve a query.

### 6.1 Query catalogue

| # | Query (caller) | Frequency | Served by |
|---|---|---|---|
| Q1 | List buildings (`GET /buildings`) | Per visit | PK scan (tiny table) |
| Q2 | Load floors, nodes, edges, shafts, locations **of one building** (graph snapshot build, map bundle on cache miss, export) | Startup, each map edit/import | `UNIQUE (building_id, …)` on each table (leading `building_id`) |
| Q3 | Load **open** closures of all buildings / one building (snapshot overlay, scheduler every 30 s, admin "Active" and "Scheduled" tabs) | Every 30 s + each closure change | `ix_closures_open` |
| Q4 | Load targets of given closures | With Q3 | `ix_closure_targets_closure` |
| Q5 | Admin "Ended" closures, newest first, paginated | Admin only | `ix_closures_building_created` |
| Q6 | FK checks when deleting/replacing a node, edge, shaft or floor (RESTRICT) | Admin edits, import | `ix_edges_from`, `ix_edges_to`, `ix_edges_shaft`, `ix_locations_node`, `ix_nodes_floor`, `ix_closure_targets_edge/node/shaft` |
| Q7 | Admin login by username | Per login | `UNIQUE (username)` |
| Q8 | Audit list, newest first (optionally per building), paginated | Admin only | `ix_audit_created`, `ix_audit_building_created` |
| Q9 | Route-request retention delete (older than N days) | Daily | `ix_route_requests_created` |
| Q10 | Floor plan by floor (`GET /floors/{id}/plan`) | Per floor view | PK `floor_id` |
| Q11 | Duplicate-edge prevention | Each edge write | `ux_edges_pair_type` |
| Q12 | Location search | Per keystroke | **In-memory snapshot** (ARCHITECTURE.md §7.2) — no index |

### 6.2 Index list (beyond PKs and unique constraints)

| Index | Table | Definition | Query |
|---|---|---|---|
| `ux_edges_pair_type` | edges | unique `(building_id, LEAST(from_node_id, to_node_id), GREATEST(from_node_id, to_node_id), type)` | Q11 |
| `ix_edges_from` | edges | `(from_node_id)` | Q6 |
| `ix_edges_to` | edges | `(to_node_id)` | Q6 |
| `ix_edges_shaft` | edges | `(shaft_id) WHERE shaft_id IS NOT NULL` | Q6 |
| `ix_nodes_floor` | nodes | `(floor_id)` | Q6 |
| `ix_locations_node` | locations | `(node_id)` | Q6 |
| `ix_closures_open` | closures | `(building_id, starts_at) WHERE ended_at IS NULL` | Q3 |
| `ix_closures_building_created` | closures | `(building_id, created_at DESC)` | Q5 |
| `ix_closure_targets_closure` | closure_targets | `(closure_id)` | Q4 |
| `ix_closure_targets_edge` | closure_targets | `(edge_id) WHERE edge_id IS NOT NULL` | Q6 |
| `ix_closure_targets_node` | closure_targets | `(node_id) WHERE node_id IS NOT NULL` | Q6 |
| `ix_closure_targets_shaft` | closure_targets | `(shaft_id) WHERE shaft_id IS NOT NULL` | Q6 |
| `ix_audit_created` | audit_entries | `(created_at DESC)` | Q8 |
| `ix_audit_building_created` | audit_entries | `(building_id, created_at DESC) WHERE building_id IS NOT NULL` | Q8 |
| `ix_route_requests_created` | route_requests | `(created_at)` | Q9 |

Notes:
- `ix_closures_open` deliberately ignores `ends_at`: closures past their scheduled end but not manually ended are few, and the scheduler filters them in the query. This keeps the index stable (no `now()` in index predicates, which PostgreSQL doesn't allow anyway).
- `ix_closures_building_created` is the one admin-list index kept despite low volume, because the Ended list grows without bound.
- **Not added:** text-search/trigram indexes (search is in memory), indexes on `type` columns (never filtered in SQL), indexes on `route_requests.building_id` beyond the FK (analytics is post-MVP; add with the dashboard).

---

## 7. Data Integrity Rules for Key Journeys

### 7.1 Routing-affecting writes (PRD FR-42)

Every transaction that inserts, updates or deletes rows in `floors`, `elevator_shafts`, `nodes`, `edges`, `locations`, `closures`, `closure_targets` (and `floor_plans` alignment changes) MUST also increment `buildings.graph_version` for that building **in the same transaction**, using a single atomic increment. This row update also serialises concurrent routing-affecting writes per building, so two admins cannot produce interleaved versions. **(APP)**, verified by integration tests.

Scheduler-driven status changes (a closure reaching `starts_at` or `ends_at`) change no closure row but still increment `graph_version` (ARCHITECTURE.md §3.5).

### 7.2 Import (PRD FR-60–FR-62, J6)

- One transaction per import. Order: building/floors → shafts → nodes → edges → locations.
- **Replace mode is an upsert by `code`**: entities whose codes still exist are updated in place (their `id` and closure references are kept); entities missing from the file are deleted; new codes are inserted. This minimises churn and keeps closures on unchanged corridors valid.
- If a deleted entity is referenced by an **active or scheduled** closure → the import fails with `CONFLICT` (ARCHITECTURE.md §5.4).
- Any database constraint violation aborts the whole import; the API maps it to `IMPORT_INVALID` with the offending entity code.

### 7.3 Deleting map entities that ended closures reference

Foreign keys from `closure_targets` are RESTRICT so a **live** closure can never point to a missing corridor (PRD FR-65). For entities referenced only by **ended** closures, the deleting transaction first removes those `closure_targets` rows; the closure keeps its `target_summary` text, so the Ended list and audit trail stay readable. A closure left with zero targets is valid only when ended. **(APP)**

### 7.4 Building deletion

Allowed only when the building has no active or scheduled closures. One transaction deletes, in order: closure targets → closures → locations → edges → nodes → shafts → floor plans → floors → building. Audit entries are kept (their `building_id` FK is RESTRICT), so **a building with audit history cannot be hard-deleted**; instead the admin UI "delete" becomes an archive in a later release, and in MVP the delete fails with `CONFLICT` once audit rows exist. ⚠ [DB-6]

### 7.5 Admin edits

Every update statement includes the client's `lock_version`; zero rows updated → `409 CONFLICT` (stale edit). **(APP)**

### 7.6 Summary of where each rule lives

| Rule | Where |
|---|---|
| Keys, uniqueness, same-building references, positive lengths, enum values, stairs not accessible, elevator ⇔ shaft, closure target exactly-one, timestamp ordering | **(DB)** |
| Vertical vs horizontal edge floor rules, heuristic consistency, elevation order, edge length vs geometry, keyword format, closure time windows, graph_version increment, upsert-by-code import, ended-target cleanup | **(APP)** |

---

## 8. Ownership and Authorization

### 8.1 Data ownership

There is **one tenant**: the deploying institution. All buildings are owned by that institution and managed by any `ADMIN`. There is no per-row owner and no per-building permission in MVP (PRD §7).

| Table | Owning feature (ARCHITECTURE.md §3.1) | Written by | Read by (via API) |
|---|---|---|---|
| buildings, floors | `building` | Admin | Public (public fields) |
| floor_plans | `building` | Admin | Public |
| elevator_shafts, nodes, edges, locations | `mapdata`, `importexport` | Admin (import, edits) | Public (map bundle) |
| closures, closure_targets | `closure` | Admin; scheduler (status is derived, no writes) | Public: active/scheduled closures with `reason`, `target_summary`, `starts_at`, `ends_at` only. Admin: all fields |
| admin_users | `auth` | Bootstrap runner; auth service (attempt counters, last login) | Admin (own record via `/auth/me`) |
| audit_entries | `audit` | Services (insert only) | Admin |
| route_requests | `audit` / `routing` | Routing service (insert only) | Nobody via API in MVP |
| spring_session* | Spring Session | Framework | Framework |

**Public projections never include:** `created_by`, `ended_by`, `lock_version`, `admin_users.*`, audit data, route request data.

### 8.2 Database roles (least privilege) — [DB-1]

| Role | Used by | Privileges |
|---|---|---|
| `nexus_owner` | Flyway migrations only (separate credentials in Spring's Flyway configuration) | Owns schema `nexus` and all objects; DDL |
| `nexus_app` | Running application | `USAGE` on schema; `SELECT, INSERT, UPDATE, DELETE` on map, closure, admin and session tables; **`SELECT, INSERT` only** on `audit_entries`; `SELECT, INSERT, DELETE` on `route_requests` (DELETE for retention); `USAGE` on identity sequences; **no DDL, no TRUNCATE, no superuser** |

Effect: application code (or an injection bug) cannot alter the schema or rewrite audit history. Default privileges are set so tables created by future migrations grant the same pattern to `nexus_app`.

If the managed provider cannot create extra roles, fall back to one role (as stated in ARCHITECTURE.md §10.1) and record that limitation.

---

## 9. Row-Level Security

### 9.1 Decision: not used in MVP

Row-level security (RLS) restricts **which rows** a database identity may see. NEXUS MVP has:

- a single tenant,
- a single database identity for the application (`nexus_app`),
- anonymous visitors who never reach the database directly,
- one admin role with access to all rows.

There is no row-level distinction to enforce, so RLS would add policy complexity and performance overhead with no security benefit. Authorization is enforced in the API layer (ARCHITECTURE.md §8.2) and by the least-privilege role (§8.2 above).

### 9.2 Where database-level protection *is* applied

- **Append-only tables:** `audit_entries` (no UPDATE/DELETE grants) and `route_requests` (no UPDATE grant).
- **No direct database access** for any client; the database accepts connections only from the application network (ARCHITECTURE.md §10.1).

### 9.3 When to introduce RLS (later)

Introduce RLS when **either** condition appears:

1. **Multiple institutions** share one deployment → add an `organizations` table and `organization_id` on `buildings` (children inherit through `building_id`), enable RLS on building-scoped tables with policies comparing `organization_id` to a per-transaction setting set by the application from the authenticated admin.
2. **Per-building admins / operators** (PRD D-9 extended) → policies keyed on an admin-to-building assignment table.

Until then, these columns and tables are deliberately not created.

---

## 10. Sensitive-Data Handling

### 10.1 Classification

| Data | Classification | Handling |
|---|---|---|
| `admin_users.password_hash` | **Secret** | bcrypt via Spring encoder; never returned by any API, never logged; bootstrap password only from env var (ARCHITECTURE.md §13.2) |
| `spring_session_attributes` | **Secret** (session security context) | Never logged; expires automatically; contains no password |
| `admin_users.username`, `audit_entries.actor_id`, `closures.created_by/ended_by` | **Personal data (staff)** | Shown to admins only; not in public projections |
| `closures.reason`, `target_summary` | Internal, **publicly displayed** | Shown to visitors (PRD US-07). Admin UI helper text: "Visible to the public — don't include names or patient details." |
| Map data (nodes, edges, locations, floor plans) | Internal, public by design | Public via the map bundle |
| `route_requests` | Anonymous operational | No identifiers; retention-limited (§10.3) |

**Not stored anywhere:** visitor identity, IP address, user agent, precise visitor position history, email, phone.

### 10.2 Protection measures

- **In transit:** TLS required between application and database (`sslmode=require`; `verify-full` where the provider supplies a CA certificate).
- **At rest:** provider-managed disk encryption (confirm it is enabled on the chosen plan); backups inherit encryption.
- **Credentials:** database passwords only in the hosting platform's secret store; rotated if a team member leaves or a leak is suspected.
- **Logs:** SQL parameter logging is **off** outside `dev`; never enable it in production.
- **Exports:** building JSON export (FR-63) contains map data only, never admin, audit or session data.
- **Development data:** demo data is fictional (PRD A-8); production dumps are never copied to developer machines.

### 10.3 Retention

| Data | Retention | Mechanism |
|---|---|---|
| Sessions | 8 h absolute / 60 min idle | Spring Session cleanup |
| `route_requests` | **90 days** | Daily scheduled delete in batches |
| `audit_entries` | **Indefinite in MVP** (small volume) | Review when the pilot ends |
| Ended closures | **Indefinite in MVP** | Review when the pilot ends |

Retention periods are a decision: [DB-7].

---

## 11. Migration Strategy

### 11.1 Rules

1. **Flyway versioned migrations** in `backend/app/src/main/resources/db/migration`, named `V<number>__<description>.sql` (e.g., `V3__closures.sql`). No repeatable migrations in MVP.
2. **Never edit an applied migration.** Fixes are new migrations. Flyway `validate` runs on startup; checksum mismatches stop the app.
3. **`clean` is disabled** in all non-test environments.
4. **Expand → migrate → contract** for any change that affects running code, so the previous release keeps working during rollout and rollback (ARCHITECTURE.md §15.3):
   - *Expand:* add nullable columns / new tables / widened checks.
   - *Migrate:* backfill in the same or a following release.
   - *Contract:* add `NOT NULL`, drop old columns — only after no deployed version uses them.
5. Migrations run as `nexus_owner`; the app runs as `nexus_app` ([DB-1]).
6. Every migration is exercised in CI by Testcontainers integration tests on PostgreSQL 16 (same major version as production).
7. Long-running operations (large index builds) are not expected in MVP; if needed later, use `CREATE INDEX CONCURRENTLY` in a migration marked non-transactional.

### 11.2 Initial migration set (MVP)

Before the first production deployment, migrations may be reorganised freely. From the first production deploy onward, rule 2 applies.

| Migration | Contents |
|---|---|
| `V1__schema_and_grants` | Schema `nexus`, grants and default privileges for `nexus_app`. The two roles themselves are created once when the database is provisioned (roles are cluster-level and need provider admin rights), not by Flyway |
| `V2__buildings_floors` | `buildings`, `floors`, `floor_plans` |
| `V3__map_graph` | `elevator_shafts`, `nodes`, `edges`, `locations` + indexes |
| `V4__admin_and_sessions` | `admin_users`, Spring Session tables |
| `V5__closures` | `closures`, `closure_targets` + indexes |
| `V6__audit_and_route_log` | `audit_entries`, `route_requests` + indexes (SHOULD features; table creation is cheap and avoids a later migration) |

---

## 12. Seed Strategy

| Data | Environment | How |
|---|---|---|
| Demo building (3 floors, PRD §8.4) | dev, staging; prod only if `NEXUS_SEED_DEMO=true` | On startup, if **no buildings exist**, import `seed/demo-building.json` through the normal import service (same validation and transaction rules as admins). Never via SQL migration. |
| Bootstrap admin | All | On startup, if **no admin users exist** and `NEXUS_ADMIN_USERNAME` / `NEXUS_ADMIN_PASSWORD` are set, create one with a hashed password. Audit entries for this admin start at their first login. Never in a migration (no password hashes in Git). |
| Test fixtures | test | Each integration test imports its own small JSON fixture or uses the demo file; tests clean up by truncating within the test container, never by Flyway `clean` in shared environments. |
| Synthetic large graph | test (perf profile) | Generated in memory by the test tool (ARCHITECTURE.md §15.1); not persisted unless an integration perf test needs it. |

Seed runs are **idempotent by condition** ("if empty"), so restarts never duplicate data.

---

## 13. Backup and Recovery

### 13.1 Targets

| Stage | RPO (max data loss) | RTO (max downtime) |
|---|---|---|
| Demo / development | 24 h | Best effort |
| Pilot in a real building | **≤ 15 min** (requires point-in-time recovery on the hosting plan) | **≤ 1 h** |

What matters most to lose: map data (hours of admin work) and active closures (safety-relevant). Sessions and route logs are expendable.

### 13.2 Mechanisms

1. **Managed daily backups** with ≥ 7 days retention (all stages).
2. **Point-in-time recovery** enabled for a pilot ([DB-8]).
3. **Logical map backup:** after every successful import and at least weekly, keep the building JSON export (FR-63) in a private location controlled by the team. It restores map data into any NEXUS database through the normal import, independent of the provider.
4. **Before every production migration:** take an on-demand snapshot if the provider supports it.

### 13.3 Restore procedure (runbook outline)

1. Stop the application (prevents writes during restore).
2. Restore the database (snapshot or point in time) into a new instance; verify Flyway history matches the release being deployed.
3. Point the application at the restored instance and start it. Snapshots rebuild from the database on start (ARCHITECTURE.md §3.3); readiness waits until all buildings load.
4. **Advance every building's `graph_version`** by a large step (e.g., +1,000,000) as an operator action, so connected clients that saw a newer version before the restore detect a change and re-validate their routes instead of trusting stale data.
5. **Review closures:** closures created after the restore point are lost; admins re-enter any still-relevant closures (the audit log in the lost window is also gone — record this in the incident note).
6. Admin sessions created after the restore point are invalid; admins sign in again.
7. Smoke test: route J1 and J2 on each building; create and end a test closure.

### 13.4 Testing recovery

Before the pilot: perform one full restore drill into a staging instance and one JSON re-import of the demo building, and record the measured RTO.

---

## 14. Journey Coverage Check

| Journey (PRD §2) | Tables involved | Supported by |
|---|---|---|
| J1 Find a room | buildings, floors, nodes, edges, locations (via in-memory snapshot) | Q2, Q12; codes as stable API IDs |
| J2 Accessible route | nodes.accessible, edges.accessible, edges.type, elevator_shafts, closures | Stairs check, elevator ⇔ shaft check, shaft closures |
| J3 Corridor blocked mid-journey | closures, closure_targets (edge), buildings.graph_version | §7.1 version increment in the same transaction; Q3/Q4 |
| J4 Elevator out of service, auto-expiry | closures (`ends_at`), closure_targets (shaft) | Derived status; `ix_closures_open`; scheduler version bump |
| J5 Compare algorithms | Same as J1 (snapshot); nothing written | — |
| J6 Import and maintain data | All map tables, floor_plans, audit_entries | §7.2 upsert-by-code transaction; RESTRICT FKs; `lock_version` |
| Admin sign-in & session (US-20) | admin_users, spring_session* | Lockout columns; framework session tables |
| Audit trail (US-26) | audit_entries | Append-only grants; `ix_audit_*` |

---

## 15. Decisions Requiring Approval

| ID | Decision | Options | Recommended |
|---|---|---|---|
| **DB-1** | Database roles | (a) Separate `nexus_owner` (migrations) and `nexus_app` (runtime, no DDL, append-only audit) (b) Single role (ARCHITECTURE.md §10.1 MVP note) | **(a)** if the provider allows creating roles; otherwise (b) with the limitation recorded |
| **DB-2** ⚠ | `locations.floor_id` (listed in ARCHITECTURE.md §7.1) | (a) Remove; derive floor from the location's node (b) Keep and validate equality | **(a)** — removes a duplicated fact that could disagree |
| **DB-3** ⚠ | Floor-plan image placement | (a) Separate `floor_plans` table (b) Columns on `floors` | **(a)** — graph and floor loads never read image bytes |
| **DB-4** ⚠ | Building time zone | (a) `buildings.time_zone` column (b) Global env variable only | **(a)** — needed for correct closure times once there is more than one building; one column |
| **DB-5** ⚠ | `closures.target_type` | (a) Remove; type is per target row (b) Keep | **(a)** — avoids duplication; allows a closure to cover mixed targets |
| **DB-6** | Deleting buildings that have audit history | (a) Block in MVP (archive feature later) (b) Delete audit rows with the building (c) Make `audit_entries.building_id` nullable on delete | **(a)** — protects the audit trail; building deletion is rare |
| **DB-7** | Retention | Route requests 90 days; audit and ended closures indefinite during MVP | **Approve**, review at end of pilot |
| **DB-8** | Point-in-time recovery | (a) Enable for pilot (paid plan) (b) Daily backups only | **(b)** for the demo; **(a)** before any real-building pilot |
