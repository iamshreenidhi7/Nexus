# NEXUS — Data Model (DATABASE.md)

**Status:** Draft v1.0 — all items in [§14 Decisions Requiring Approval](#14-decisions-requiring-approval) approved by the project owner on 2026-11-29
**Sources of truth:** `PRD.md` (data requirements §8, journeys §2), `ARCHITECTURE.md` (database interaction §9, security §14)
**Owner:** Person 4 (Database & API). Person 2 reviews every migration; Person 3 reviews the seed graph. Full ownership and contracts IC3/IC6: `AGENTS.md` §15.

---

## How to read this document

- This document is the **authoritative schema definition**. Flyway migrations MUST implement exactly what is written here; any change to the schema starts as a change to this file.
- **[ASSUMPTION]** = default chosen without explicit input. **[DECISION]** = needs approval (§14).
- **[MVP]** = create now. **[FUTURE]** = documented only, do not create.
- "Service-enforced" means the rule spans rows or needs coordinates, so the backend service checks it (ARCHITECTURE §9.2). Everything else is enforced by the database itself.
- Where this document refines ARCHITECTURE.md or PRD.md, the change is listed in §13.

---

## 1. Database Technology

| Item | Choice | Reason |
|---|---|---|
| Engine | **PostgreSQL 16** | Agreed stack; strong constraints (CHECK, partial and expression indexes, composite foreign keys) let the database guarantee most graph rules |
| Hosting | Managed PostgreSQL (Render Postgres or Neon — ARCHITECTURE AD3) | Automatic backups, encryption at rest, TLS |
| Extensions | **None in MVP** | `pg_trgm` and PostGIS are [FUTURE] (ARCHITECTURE §17) |
| Schema | Single schema `nexus` | Keeps application objects separate from `public`; simple grants |
| Migrations | Flyway, plain SQL | ARCHITECTURE §9.1 |
| Access | Backend only, over TLS, via a least-privilege role (§8.2) | Frontend and browsers never connect to the database |
| Time zone | All timestamps `TIMESTAMPTZ`; server and app run in UTC | |
| Encoding / collation | UTF-8, default collation | Case-insensitive matching uses `lower()` (no `citext` extension needed) |

---

## 2. Design Conventions

| Convention | Rule |
|---|---|
| Table names | Plural `snake_case` (`navigation_nodes`) |
| Column names | `snake_case`; units in the name for physical quantities (`distance_m`, `estimated_time_s`) |
| Primary keys | `id BIGINT GENERATED ALWAYS AS IDENTITY` on every table |
| Human-readable identifiers | `code` columns for nodes (PRD D9). Never used as primary or foreign keys |
| Foreign keys | Always declared, always indexed when used for lookups or deletes; `ON DELETE RESTRICT` unless stated |
| Enumerations | `VARCHAR(n)` + `CHECK (col IN (...))`, upper-case values. Adding a value = one migration that replaces the CHECK |
| Booleans | `NOT NULL` with an explicit default |
| Text | `VARCHAR(n)` with the limits below; `NOT NULL` unless optional; empty strings rejected with `CHECK (length(trim(col)) > 0)` on required text |
| Physical quantities | `NUMERIC(8,2)` metres — exact to the centimetre as the admin typed it. The backend converts to `double` when it builds the routing graph |
| Audit columns | `created_at`, `updated_at` (`TIMESTAMPTZ NOT NULL DEFAULT now()`) on every editable table; `updated_at` set by the application on update |
| Optimistic locking | `version BIGINT NOT NULL DEFAULT 0` on admin-editable tables (ARCHITECTURE §5.6) |
| Soft delete | **Not used.** Deletes are real and guarded (PRD FR-ADM-04) |
| Coordinate system | Per building: origin (0, 0) at the same corner on every floor, x to the right, y downward on the plan, metres. Vertical position comes from `floors.elevation_m` |

---

## 3. Entity Overview

Eight tables — exactly the entities in PRD §8.1. No lookup tables, join tables or audit tables are needed.

| Table | Purpose | Written by | Approx. MVP rows |
|---|---|---|---|
| `users` | Accounts and roles | Register, admin bootstrap | < 50 |
| `buildings` | Buildings | Admin | 1 |
| `floors` | Floors of a building, with plan size and elevation | Admin | 3 |
| `navigation_nodes` | Graph vertices with coordinates | Admin | 20–30 |
| `navigation_edges` | Graph connections, with type, direction, accessibility and live status | Admin | 30–50 |
| `locations` | Searchable named places, each attached to a node | Admin | 10–30 |
| `obstacles` | History of corridor blockages (who, why, when) | Admin block/unblock | Tens |
| `route_history` | Log of calculated routes (for future analytics) | Navigation service | Thousands per month |

---

## 4. Tables

Legend: **PK** primary key · **FK** foreign key · **UQ** part of a unique constraint · **NN** not null.

### 4.1 `users`

| Column | Type | Null | Default | Notes |
|---|---|---|---|---|
| `id` | `BIGINT` identity | NN | | **PK** |
| `name` | `VARCHAR(100)` | NN | | Display name; non-blank |
| `email` | `VARCHAR(254)` | NN | | Stored as entered (trimmed); uniqueness on `lower(email)` |
| `password_hash` | `VARCHAR(100)` | NN | | BCrypt hash, cost 12 (ARCHITECTURE §7.4). Never a plain password |
| `role` | `VARCHAR(10)` | NN | `'USER'` | `USER` \| `ADMIN` |
| `created_at` | `TIMESTAMPTZ` | NN | `now()` | |
| `updated_at` | `TIMESTAMPTZ` | NN | `now()` | |

Constraints:
- `users_email_lower_uq` — UNIQUE on `lower(email)`.
- `users_email_format_ck` — `email LIKE '%_@_%'` (basic shape; full validation in the API layer).
- `users_role_ck` — `role IN ('USER','ADMIN')`.
- `users_password_hash_ck` — `password_hash LIKE '$2%'` (BCrypt prefix) — guards against storing a plain password by mistake.

Not stored (by design): login attempt counters (in memory, ARCHITECTURE §7.4), sessions/tokens (stateless JWT), last login, phone, avatar.

### 4.2 `buildings`

| Column | Type | Null | Default | Notes |
|---|---|---|---|---|
| `id` | `BIGINT` identity | NN | | **PK** |
| `name` | `VARCHAR(120)` | NN | | **UQ** (case-insensitive) — prevents two identical buildings in the selector; also the seed's idempotency key (§10.4) |
| `description` | `VARCHAR(500)` | | | |
| `address` | `VARCHAR(250)` | | | Free text |
| `version` | `BIGINT` | NN | `0` | |
| `created_at`, `updated_at` | `TIMESTAMPTZ` | NN | `now()` | |

Constraints: `buildings_name_lower_uq` UNIQUE on `lower(name)`; `name` non-blank.

### 4.3 `floors`

| Column | Type | Null | Default | Notes |
|---|---|---|---|---|
| `id` | `BIGINT` identity | NN | | **PK** |
| `building_id` | `BIGINT` | NN | | **FK** → `buildings.id` ON DELETE RESTRICT |
| `level` | `SMALLINT` | NN | | Ordering; 0 = ground, negatives = basements. **UQ** with `building_id` |
| `name` | `VARCHAR(60)` | NN | | e.g. "Ground", "Floor 1" |
| `short_label` | `VARCHAR(3)` | NN | | Floor badge text: "G", "1", "B1" (DESIGN §6.2). **UQ** with `building_id` |
| `elevation_m` | `NUMERIC(8,2)` | NN | | Height of the floor surface above ground level; z-coordinate for 3D and the A\* heuristic. Default when creating: `level × 4.00` [ASSUMPTION, PRD A8] |
| `width_m` | `NUMERIC(8,2)` | NN | | Floor plan extent along x |
| `depth_m` | `NUMERIC(8,2)` | NN | | Floor plan extent along y |
| `version` | `BIGINT` | NN | `0` | |
| `created_at`, `updated_at` | `TIMESTAMPTZ` | NN | `now()` | |

Constraints:
- `floors_building_level_uq` UNIQUE (`building_id`, `level`)
- `floors_building_label_uq` UNIQUE (`building_id`, `short_label`)
- `floors_id_building_uq` UNIQUE (`id`, `building_id`) — target for composite FKs that keep nodes in the right building (§5.2)
- `floors_level_ck` — `level BETWEEN -10 AND 200`
- `floors_size_ck` — `width_m > 0 AND depth_m > 0`
- Service-enforced: elevation increases with level within a building (a higher level never has a lower elevation).

The floor outline is a rectangle `(0,0)–(width_m, depth_m)`. Non-rectangular outlines are [FUTURE] → [DECISION DB1].

### 4.4 `navigation_nodes`

| Column | Type | Null | Default | Notes |
|---|---|---|---|---|
| `id` | `BIGINT` identity | NN | | **PK** |
| `building_id` | `BIGINT` | NN | | Part of composite **FK** (`floor_id`, `building_id`) → `floors (id, building_id)`. Stored so codes can be unique per building and edges can be checked for same-building in the database |
| `floor_id` | `BIGINT` | NN | | See above |
| `code` | `VARCHAR(40)` | NN | | Human-readable ID, e.g. `ENTRANCE_01`, `ELEV_A_F2`. **UQ** with `building_id` |
| `name` | `VARCHAR(120)` | | | Optional landmark name used in instructions ("main junction") |
| `type` | `VARCHAR(12)` | NN | | `ENTRANCE` \| `JUNCTION` \| `CORRIDOR` \| `ROOM_DOOR` \| `STAIRS` \| `ELEVATOR` |
| `x_m` | `NUMERIC(8,2)` | NN | | |
| `y_m` | `NUMERIC(8,2)` | NN | | |
| `selectable` | `BOOLEAN` | NN | `false` | Can be picked directly as a route start/end (PRD FR-NAV-11). Default true for `ENTRANCE` is applied by the service |
| `version` | `BIGINT` | NN | `0` | |
| `created_at`, `updated_at` | `TIMESTAMPTZ` | NN | `now()` | |

Constraints:
- `nodes_floor_fk` — FOREIGN KEY (`floor_id`, `building_id`) → `floors (id, building_id)` ON DELETE RESTRICT
- `nodes_building_code_uq` — UNIQUE (`building_id`, `code`)
- `nodes_id_building_uq` — UNIQUE (`id`, `building_id`) — composite FK target for edges
- `nodes_id_floor_uq` — UNIQUE (`id`, `floor_id`) — composite FK target for locations
- `nodes_type_ck` — type in list
- `nodes_code_format_ck` — `code ~ '^[A-Z0-9_]{2,40}$'`
- `nodes_coords_ck` — `x_m >= 0 AND y_m >= 0`
- Service-enforced: `x_m <= floor.width_m`, `y_m <= floor.depth_m`.

### 4.5 `navigation_edges`

| Column | Type | Null | Default | Notes |
|---|---|---|---|---|
| `id` | `BIGINT` identity | NN | | **PK** |
| `building_id` | `BIGINT` | NN | | Shared by both endpoint FKs → both nodes must be in this building |
| `source_node_id` | `BIGINT` | NN | | Composite **FK** (`source_node_id`, `building_id`) → `navigation_nodes (id, building_id)` |
| `target_node_id` | `BIGINT` | NN | | Composite **FK** (`target_node_id`, `building_id`) → `navigation_nodes (id, building_id)` |
| `type` | `VARCHAR(10)` | NN | | `CORRIDOR` \| `DOOR` \| `STAIRS` \| `ELEVATOR` |
| `label` | `VARCHAR(80)` | | | Human name used in admin lists, map tooltips and reroute messages ("Corridor C") — DESIGN §11.3 |
| `distance_m` | `NUMERIC(8,2)` | NN | | Travel distance; > 0 |
| `bidirectional` | `BOOLEAN` | NN | `true` | `false` = one-way source → target (PRD FR-NAV-07) |
| `accessible` | `BOOLEAN` | NN | `true` | Wheelchair accessible |
| `available` | `BOOLEAN` | NN | `true` | Elevator operating status. Always `true` for non-elevators |
| `blocked` | `BOOLEAN` | NN | `false` | Current closure flag (PRD D3 a). Reason lives in the active `obstacles` row |
| `version` | `BIGINT` | NN | `0` | |
| `created_at`, `updated_at` | `TIMESTAMPTZ` | NN | `now()` | |

Constraints:
- `edges_source_fk`, `edges_target_fk` — composite FKs above, ON DELETE RESTRICT
- `edges_no_self_loop_ck` — `source_node_id <> target_node_id`
- `edges_distance_ck` — `distance_m > 0`
- `edges_type_ck` — type in list
- `edges_stairs_inaccessible_ck` — `NOT (type = 'STAIRS' AND accessible)` (PRD §8.1)
- `edges_available_only_elevator_ck` — `type = 'ELEVATOR' OR available` (only elevators can be unavailable)
- `edges_pair_uq` — UNIQUE on (`building_id`, `LEAST(source_node_id, target_node_id)`, `GREATEST(source_node_id, target_node_id)`) — at most **one** edge between any two nodes, whichever direction. A two-way connection is one row with `bidirectional = true`, never two one-way rows.
- Service-enforced (FR-ADM-03, need other rows or coordinates):
  1. `CORRIDOR`/`DOOR` edges connect nodes on the **same** floor.
  2. `STAIRS`/`ELEVATOR` edges connect nodes on **different** floors, and both nodes have the matching node type.
  3. `distance_m` ≥ straight-line 3D distance between the two nodes (keeps A\* admissible, ARCHITECTURE §5.2), with 0.01 m tolerance for rounding.
  4. `blocked = true` ⇔ exactly one active `obstacles` row exists for the edge (invariant maintained in one transaction; tested — §11).

### 4.6 `locations`

| Column | Type | Null | Default | Notes |
|---|---|---|---|---|
| `id` | `BIGINT` identity | NN | | **PK** |
| `floor_id` | `BIGINT` | NN | | Part of composite **FK** (`node_id`, `floor_id`) → `navigation_nodes (id, floor_id)` and simple **FK** → `floors.id` |
| `node_id` | `BIGINT` | NN | | The node used to route to/from this place. Composite FK guarantees the node is on the same floor |
| `name` | `VARCHAR(120)` | NN | | Searchable, e.g. "Computer Networks Lab" |
| `room_code` | `VARCHAR(20)` | | | Searchable, e.g. "301" |
| `type` | `VARCHAR(10)` | NN | | `ROOM` \| `LAB` \| `OFFICE` \| `CLASSROOM` \| `RESTROOM` \| `FACILITY` \| `ENTRANCE` \| `OTHER` (PRD A9) |
| `description` | `VARCHAR(500)` | | | |
| `rect_x_m` | `NUMERIC(8,2)` | NN | | Room rectangle on the plan: top-left corner x |
| `rect_y_m` | `NUMERIC(8,2)` | NN | | top-left corner y |
| `rect_width_m` | `NUMERIC(8,2)` | NN | | > 0 |
| `rect_depth_m` | `NUMERIC(8,2)` | NN | | > 0 |
| `version` | `BIGINT` | NN | `0` | |
| `created_at`, `updated_at` | `TIMESTAMPTZ` | NN | `now()` | |

Constraints:
- `locations_floor_fk` — FK `floor_id` → `floors.id` ON DELETE RESTRICT
- `locations_node_fk` — FK (`node_id`, `floor_id`) → `navigation_nodes (id, floor_id)` ON DELETE RESTRICT
- `locations_type_ck` — type in list
- `locations_rect_ck` — `rect_x_m >= 0 AND rect_y_m >= 0 AND rect_width_m > 0 AND rect_depth_m > 0`
- `locations_floor_room_code_uq` — UNIQUE (`floor_id`, `room_code`) — NULLs allowed multiple times (facilities without codes)
- Service-enforced: rectangle lies within the floor's width/depth.

Several locations MAY share one node (two rooms off the same door). A location's building is derived through its floor; it is not stored again.

Rooms are rectangles in MVP (PRD A5 "simple shapes") → [DECISION DB1].

### 4.7 `obstacles`

Closure history. One row per blockage period of one edge.

| Column | Type | Null | Default | Notes |
|---|---|---|---|---|
| `id` | `BIGINT` identity | NN | | **PK** |
| `edge_id` | `BIGINT` | NN | | **FK** → `navigation_edges.id` ON DELETE CASCADE (history of a deleted edge is meaningless) |
| `reason` | `VARCHAR(200)` | | | Shown to users in tooltips/reroute messages |
| `created_by` | `BIGINT` | | | **FK** → `users.id` ON DELETE SET NULL. Admin who blocked |
| `created_at` | `TIMESTAMPTZ` | NN | `now()` | Block time |
| `resolved_by` | `BIGINT` | | | **FK** → `users.id` ON DELETE SET NULL. Admin who unblocked |
| `resolved_at` | `TIMESTAMPTZ` | | | `NULL` while active |

Constraints:
- `obstacles_one_active_uq` — partial UNIQUE (`edge_id`) WHERE `resolved_at IS NULL`
- `obstacles_resolved_order_ck` — `resolved_at IS NULL OR resolved_at >= created_at`
- `obstacles_resolver_ck` — `resolved_by IS NULL OR resolved_at IS NOT NULL`

Elevator availability is **not** recorded here: it is a single flag on the edge with no reason or history requirement in the PRD. [ASSUMPTION — see DB3]

User-submitted obstacle reports (PRD FR-OBS-09) are [FUTURE]; they would add a `status` column and allow `created_by` to be a USER, without a new table.

### 4.8 `route_history`

Append-only log written after each successful route calculation or reroute (PRD FR-HIST-01). No UI in MVP.

| Column | Type | Null | Default | Notes |
|---|---|---|---|---|
| `id` | `BIGINT` identity | NN | | **PK** |
| `building_id` | `BIGINT` | NN | | **FK** → `buildings.id` ON DELETE CASCADE |
| `user_id` | `BIGINT` | | | **FK** → `users.id` ON DELETE SET NULL. `NULL` for guests and for deleted users (PRD §8.4) |
| `source_node_id` | `BIGINT` | NN | | **No FK** (log semantics — see below) |
| `destination_node_id` | `BIGINT` | NN | | **No FK** |
| `path_node_ids` | `BIGINT[]` | NN | | Ordered node IDs of the route; needed for corridor-usage analytics (PRD D8) |
| `algorithm` | `VARCHAR(10)` | NN | | `DIJKSTRA` \| `ASTAR` |
| `wheelchair_accessible` | `BOOLEAN` | NN | | Preference used |
| `avoid_stairs` | `BOOLEAN` | NN | | |
| `prefer_elevator` | `BOOLEAN` | NN | | |
| `distance_m` | `NUMERIC(8,2)` | NN | | |
| `estimated_time_s` | `INTEGER` | NN | | |
| `execution_time_us` | `INTEGER` | NN | | Engine time in microseconds |
| `was_reroute` | `BOOLEAN` | NN | `false` | True when produced by automatic recalculation |
| `created_at` | `TIMESTAMPTZ` | NN | `now()` | |

Constraints:
- `history_algorithm_ck` — algorithm in list
- `history_path_ck` — `cardinality(path_node_ids) >= 1`
- `history_values_ck` — `distance_m >= 0 AND estimated_time_s >= 0 AND execution_time_us >= 0`

Why no node FKs: history must not prevent admins from deleting or restructuring nodes, and array elements cannot have foreign keys anyway. Analytics joins tolerate missing nodes. The building FK cascades because history of a deleted building has no use.

Not recorded: no-route results, compare-page runs (ARCHITECTURE §6.5), IP addresses, user agents, device IDs (PRD FR-HIST-02).

---

## 5. Relationships and ER Diagram

### 5.1 ER diagram

```mermaid
erDiagram
    BUILDINGS ||--o{ FLOORS : has
    BUILDINGS ||--o{ NAVIGATION_NODES : "scopes (via floor)"
    BUILDINGS ||--o{ NAVIGATION_EDGES : scopes
    BUILDINGS ||--o{ ROUTE_HISTORY : "logged in"
    FLOORS ||--o{ NAVIGATION_NODES : contains
    FLOORS ||--o{ LOCATIONS : contains
    NAVIGATION_NODES ||--o{ LOCATIONS : "routing point for"
    NAVIGATION_NODES ||--o{ NAVIGATION_EDGES : "source of"
    NAVIGATION_NODES ||--o{ NAVIGATION_EDGES : "target of"
    NAVIGATION_EDGES ||--o{ OBSTACLES : "closure history"
    USERS ||--o{ OBSTACLES : "blocked / resolved by"
    USERS |o--o{ ROUTE_HISTORY : requested

    USERS {
        bigint id PK
        varchar name
        varchar email UK
        varchar password_hash
        varchar role
    }
    BUILDINGS {
        bigint id PK
        varchar name UK
        varchar description
        varchar address
    }
    FLOORS {
        bigint id PK
        bigint building_id FK
        smallint level
        varchar name
        varchar short_label
        numeric elevation_m
        numeric width_m
        numeric depth_m
    }
    NAVIGATION_NODES {
        bigint id PK
        bigint building_id FK
        bigint floor_id FK
        varchar code
        varchar name
        varchar type
        numeric x_m
        numeric y_m
        boolean selectable
    }
    NAVIGATION_EDGES {
        bigint id PK
        bigint building_id FK
        bigint source_node_id FK
        bigint target_node_id FK
        varchar type
        varchar label
        numeric distance_m
        boolean bidirectional
        boolean accessible
        boolean available
        boolean blocked
    }
    LOCATIONS {
        bigint id PK
        bigint floor_id FK
        bigint node_id FK
        varchar name
        varchar room_code
        varchar type
        numeric rect_x_m
        numeric rect_y_m
        numeric rect_width_m
        numeric rect_depth_m
    }
    OBSTACLES {
        bigint id PK
        bigint edge_id FK
        varchar reason
        bigint created_by FK
        timestamptz created_at
        bigint resolved_by FK
        timestamptz resolved_at
    }
    ROUTE_HISTORY {
        bigint id PK
        bigint building_id FK
        bigint user_id FK
        bigint source_node_id
        bigint destination_node_id
        bigint_array path_node_ids
        varchar algorithm
        numeric distance_m
        boolean was_reroute
    }
```

### 5.2 How the schema keeps the graph consistent

| Guarantee | Mechanism |
|---|---|
| A node's `building_id` matches its floor's building | Composite FK (`floor_id`, `building_id`) → `floors (id, building_id)` |
| Both ends of an edge are in the edge's building (no cross-building edges) | Composite FKs (`source_node_id`, `building_id`) and (`target_node_id`, `building_id`) → `navigation_nodes (id, building_id)` |
| A location's node is on the location's floor | Composite FK (`node_id`, `floor_id`) → `navigation_nodes (id, floor_id)` |
| No duplicate or mirrored edges | Expression unique index on the unordered pair |
| Stairs are never accessible; only elevators can be unavailable | CHECK constraints |
| At most one active blockage per edge | Partial unique index |
| Can't delete a node used by an edge or location; can't delete a floor with nodes/locations; can't delete a building with floors | `ON DELETE RESTRICT`. The service shows the PRD FR-ADM-04 message, or (after explicit confirmation) deletes dependent edges first in the same transaction |

### 5.3 Cardinalities

| Relationship | Cardinality | On delete of parent |
|---|---|---|
| building → floors | 1 : 0..n | RESTRICT |
| floor → nodes | 1 : 0..n | RESTRICT |
| floor → locations | 1 : 0..n | RESTRICT |
| node → locations | 1 : 0..n | RESTRICT |
| node → edges (as source or target) | 1 : 0..n | RESTRICT |
| edge → obstacles | 1 : 0..n (≤ 1 active) | CASCADE |
| user → obstacles (created/resolved) | 1 : 0..n | SET NULL |
| user → route_history | 0..1 : 0..n | SET NULL |
| building → route_history | 1 : 0..n | CASCADE |

---

## 6. Queries and Indexes

Indexes exist only for queries the application actually runs (ARCHITECTURE §9.3) or for foreign keys checked on delete. At MVP size (tens of rows), most queries would be fast without indexes; the ones below are still created because they are either required by uniqueness, required to make `RESTRICT` checks cheap, or protect the one table that grows (`route_history`).

### 6.1 Query catalogue

| # | Query (journey) | Shape | Served by |
|---|---|---|---|
| Q1 | List buildings (Landing) | all buildings ordered by name | Seq scan (tiny) |
| Q2 | Floors of a building (map load, J1/J4) | `floors WHERE building_id = ? ORDER BY level` | `floors_building_level_uq` |
| Q3 | Nodes of a building (map load, graph build) | `navigation_nodes WHERE building_id = ?` | `nodes_building_code_uq` (leading column) |
| Q4 | Edges of a building with status (map load, graph build) | `navigation_edges WHERE building_id = ?` | `edges_pair_uq` (leading column) |
| Q5 | Locations of a building (map load) | `locations JOIN floors ON … WHERE floors.building_id = ?` | `locations_floor_id_idx` |
| Q6 | Locations of a floor (Explore, `/floors/{id}/locations`) | `locations WHERE floor_id = ?` | `locations_floor_id_idx` |
| Q7 | Search (J1) | `locations JOIN floors WHERE building_id = ? AND (lower(name) LIKE '%q%' OR lower(room_code) LIKE '%q%' OR type = ?) LIMIT 20` | Seq scan on locations of one building — acceptable at MVP size (< 1,000 rows). `pg_trgm` GIN index is [FUTURE] if NFR-PERF-04 is missed |
| Q8 | Active obstacle reasons for a building (map load) | `obstacles JOIN navigation_edges … WHERE building_id = ? AND resolved_at IS NULL` | `obstacles_one_active_uq` |
| Q9 | Closures list (Admin) | edges `WHERE building_id = ? AND (blocked OR NOT available)` + active obstacle | Q4 index; tiny result |
| Q10 | Obstacle history (Admin) | `obstacles ORDER BY created_at DESC LIMIT n` | Seq scan + sort (small table) |
| Q11 | Login | `users WHERE lower(email) = lower(?)` | `users_email_lower_uq` |
| Q12 | Node delete guard (J5) | edges `WHERE source_node_id = ? OR target_node_id = ?`; locations `WHERE node_id = ?` | `edges_source_idx`, `edges_target_idx`, `locations_node_idx` |
| Q13 | Edge lookup by node code within building (seed, admin forms) | `navigation_nodes WHERE building_id = ? AND code = ?` | `nodes_building_code_uq` |
| Q14 | History insert (every route) | INSERT | Only the PK and `history_created_at_idx` are maintained — keep inserts cheap |
| Q15 | Retention purge (daily) | `DELETE FROM route_history WHERE created_at < now() - interval '12 months'` | `history_created_at_idx` |
| Q16 | Delete user → null their history | FK `ON DELETE SET NULL` scan | Rare admin/maintenance operation; no index in MVP [ASSUMPTION] |

### 6.2 Index list (complete)

| Index | Table | Definition | Type | Reason |
|---|---|---|---|---|
| PKs | all | `id` | B-tree (implicit) | |
| `users_email_lower_uq` | users | `lower(email)` | Unique | Q11, uniqueness |
| `buildings_name_lower_uq` | buildings | `lower(name)` | Unique | Uniqueness, seed key |
| `floors_building_level_uq` | floors | (`building_id`, `level`) | Unique | Q2, uniqueness, FK from floors to buildings |
| `floors_building_label_uq` | floors | (`building_id`, `short_label`) | Unique | Uniqueness |
| `floors_id_building_uq` | floors | (`id`, `building_id`) | Unique | Composite FK target |
| `nodes_building_code_uq` | navigation_nodes | (`building_id`, `code`) | Unique | Q3, Q13, uniqueness |
| `nodes_id_building_uq` | navigation_nodes | (`id`, `building_id`) | Unique | Composite FK target |
| `nodes_id_floor_uq` | navigation_nodes | (`id`, `floor_id`) | Unique | Composite FK target |
| `nodes_floor_idx` | navigation_nodes | (`floor_id`) | B-tree | Floor delete guard (RESTRICT check) |
| `edges_pair_uq` | navigation_edges | (`building_id`, `LEAST(source,target)`, `GREATEST(source,target)`) | Unique (expression) | Q4, no duplicate edges |
| `edges_source_idx` | navigation_edges | (`source_node_id`) | B-tree | Q12, RESTRICT check |
| `edges_target_idx` | navigation_edges | (`target_node_id`) | B-tree | Q12, RESTRICT check |
| `locations_floor_id_idx` | locations | (`floor_id`) | B-tree | Q5, Q6 |
| `locations_node_idx` | locations | (`node_id`) | B-tree | Q12, RESTRICT check |
| `locations_floor_room_code_uq` | locations | (`floor_id`, `room_code`) | Unique | Uniqueness |
| `obstacles_one_active_uq` | obstacles | (`edge_id`) WHERE `resolved_at IS NULL` | Unique partial | Q8, one active block |
| `obstacles_edge_idx` | obstacles | (`edge_id`) | B-tree | Cascade on edge delete |
| `history_created_at_idx` | route_history | (`created_at`) | B-tree | Q15 |

**Deliberately not created:** trigram/full-text indexes, indexes on `route_history.user_id`, `building_id`, `path_node_ids` (GIN), and covering indexes. Add them only when the analytics feature (PRD D8) or measured slowness requires it — see §12.

---

## 7. Validation Summary

Three layers, each with a clear job:

| Layer | Validates | Example |
|---|---|---|
| **API (request DTOs)** | Shape, required fields, lengths, formats, enum values | Email format, password 8–128 chars, `distance_m` is a positive number |
| **Service** | Rules across rows or needing coordinates (§4 "Service-enforced") | Stairs connect different floors; distance ≥ straight line; node inside floor; blocked ⇔ active obstacle |
| **Database** | Everything expressible in one row or by key, as a last line of defence | CHECKs, unique indexes, composite FKs, RESTRICT |

Rules:
- Every DB constraint has a stable name (as listed) so the backend can map a violation to a clear `422`/`409` Problem Details response (ARCHITECTURE §8.2) instead of a 500.
- The service validates first so users get friendly messages; database constraints catching something means a service rule is missing (log it as a bug).
- Lengths in the API layer MUST match column lengths in this document.

---

## 8. Ownership and Authorization

### 8.1 Application-level ownership

The backend is the only client and enforces roles (ARCHITECTURE §7). Data is **building-scoped**, not user-owned: in MVP every admin manages every building (PRD A7).

| Table | Guest | USER | ADMIN | Backend-internal |
|---|---|---|---|---|
| `users` | Create own (register) | Read own (`/auth/me`) | Read own | Admin bootstrap creates/updates admin from env |
| `buildings`, `floors`, `locations`, `navigation_nodes` | Read | Read | Create / update / delete | Seed |
| `navigation_edges` | Read (incl. `blocked`, `available`) | Read | Create / update / delete; block/unblock; set availability | Seed |
| `obstacles` | Read **active reason only** (via map payload) | Same as guest | Read all; created/resolved through block/unblock only | — |
| `route_history` | No access | No access (own history is [FUTURE]) | No direct access; aggregate analytics [FUTURE] | Insert; retention delete |

Columns never returned by any API: `users.password_hash`; `obstacles.created_by` / `resolved_by` to non-admins; `route_history` rows to anyone in MVP.

### 8.2 Database roles (least privilege)

| Role | Used by | Privileges |
|---|---|---|
| `nexus_owner` | Flyway migrations only (startup) | Owns schema `nexus`; DDL |
| `nexus_app` | Backend at runtime | `USAGE` on schema; `SELECT, INSERT, UPDATE, DELETE` on all tables; `USAGE` on identity sequences. **No DDL, no TRUNCATE**, cannot create objects |
| `nexus_readonly` | [FUTURE] analytics / support queries | `SELECT` on all tables except `users.password_hash` (column-level grant) |

[ASSUMPTION] If the managed provider allows only one database user on the chosen plan, MVP runs migrations and the app with the same user, and the split is applied when the plan allows → [DECISION DB2].

Further restrictions for `nexus_app` (MVP):
- `route_history`: `SELECT, INSERT, DELETE` only (no `UPDATE`) — history is append-only.
- `obstacles`: no `DELETE` grant needed (rows are removed only by cascade from an edge delete, which runs with the table owner's FK privileges).

### 8.3 Row-level security

**Not used in MVP.** Reasons:
- There is a single application role, and the backend is the only client; RLS would duplicate the authorization already enforced in the backend.
- No table holds per-user private rows that the app reads on a user's behalf (`route_history` has no read path in MVP).
- Data is shared per building with no tenant separation yet.

**When RLS becomes applicable [FUTURE]:**
- Multi-organisation tenancy (ARCHITECTURE §17): add `organization_id` to `buildings` and `users`, propagate through floors/nodes/edges via existing composite keys, and enable RLS policies keyed on a per-request setting (`app.current_org_id`) set by the backend at transaction start.
- User-visible personal route history: RLS policy on `route_history` restricting `SELECT` to `user_id = app.current_user_id`.

---

## 9. Sensitive-Data Handling

### 9.1 Classification

| Data | Class | Location | Handling |
|---|---|---|---|
| Password | Secret | Never stored | Only BCrypt hash in `users.password_hash` |
| Password hash | Restricted | `users.password_hash` | Selected only by the login query; never mapped to any response DTO; excluded from logs and from any future read-only role |
| Email, name | Personal data | `users` | Returned only to the account owner; not logged |
| Route history linked to a user | Personal behavioural data | `route_history.user_id` + path | No API exposure in MVP; aggregate-only analytics later (PRD NFR-PRV-02); 12-month retention |
| Obstacle authors | Internal | `obstacles.created_by/resolved_by` | Admin-only |
| Building layout | Public within deployment | Map tables | If a real building is used, confirm publication is permitted (PRD D10) |
| Location of users | **Not collected** | — | PRD NFR-PRV-01 |
| IP, device, user agent | **Not stored** | — | PRD FR-HIST-02 |

### 9.2 Controls

- **Encryption in transit:** backend connects with TLS (`sslmode=require` or stricter) in production.
- **Encryption at rest:** provided by the managed PostgreSQL service (disk and backups). No application-level column encryption in MVP — no field is sensitive enough to justify the complexity once passwords are hashed.
- **Network:** database reachable only from the backend (private networking or IP allowlist). No public admin tools in production; pgAdmin connects only to local databases.
- **Logging:** SQL logging with bound parameters is disabled in production; application logs never include emails, hashes, or tokens (ARCHITECTURE §13.3).
- **Account deletion [FUTURE UI, but schema-ready]:** deleting a `users` row sets `route_history.user_id` and obstacle author columns to `NULL`, leaving only anonymous records.
- **Retention:** daily job deletes `route_history` rows older than 12 months (PRD §8.4). Backups age out on the provider's schedule (§11), so deleted rows disappear from backups within the backup retention window.
- **Non-production data:** local and test databases use seed data only. Production data MUST NOT be copied to local machines.

---

## 10. Migration and Seed Strategy

### 10.1 Rules

- Flyway, plain SQL, files in `backend/src/main/resources/db/migration`.
- Naming: `V{n}__{snake_case_description}.sql` with `n` a sequential integer.
- One logical change per file. Migrations are **immutable** once pushed to `main`; fixes are new migrations.
- Migrations run on backend startup as `nexus_owner` (ARCHITECTURE §16). Hibernate runs `ddl-auto=validate` only.
- Every migration MUST be backward-compatible with the previous backend release (**expand → migrate → contract**):
  1. Add new nullable column / new table (expand).
  2. Deploy code that writes both and reads new.
  3. Backfill.
  4. In a later release, add `NOT NULL` / drop the old column (contract).
- No migration may contain environment-specific data, credentials, or user accounts.

### 10.2 Initial migration set [MVP]

| File | Contents |
|---|---|
| `V1__create_schema_and_roles_grants.sql` | Schema `nexus`; grants to `nexus_app` (if roles exist — DB2) |
| `V2__create_users.sql` | `users` + constraints + index |
| `V3__create_buildings_floors.sql` | `buildings`, `floors` + constraints + indexes |
| `V4__create_navigation_graph.sql` | `navigation_nodes`, `navigation_edges` + composite FKs, checks, indexes |
| `V5__create_locations.sql` | `locations` + constraints + indexes |
| `V6__create_obstacles.sql` | `obstacles` + partial unique index |
| `V7__create_route_history.sql` | `route_history` + index |

Order follows FK dependencies so each file applies cleanly on its own.

### 10.3 Testing migrations

- CI applies all migrations to an empty PostgreSQL 16 container (Testcontainers), then runs the seed, then runs the schema-validation start-up of the backend (ARCHITECTURE §15.1).
- A test asserts every constraint named in this document exists (protects against accidental drops).
- Before a production release with migrations: take a manual snapshot (§11).

### 10.4 Seed data

**Location:** `backend/src/main/resources/db/seed/R__sample_building.sql` — a Flyway **repeatable** migration, included in Flyway's locations only when `NEXUS_SEED_SAMPLE_DATA=true` (ARCHITECTURE §5.5).

Why repeatable and not versioned: a versioned seed numbered after the schema would break ordering when later schema migrations are added; a repeatable script runs after all versioned migrations and can be enabled in any environment at any time.

**Idempotency:** the script first checks whether a building named "NEXUS Demo Block" [ASSUMPTION] exists (case-insensitive unique name, §4.2). If it exists, it does nothing. Editing the seed therefore does not modify an existing database; to refresh demo data, reset the local database. Production demo data is changed through the Admin UI after first load.

**Seed contents** (must satisfy PRD §8.3 and enable every test in PRD §12.3):

| Item | Requirement |
|---|---|
| Building | 1, "NEXUS Demo Block", fictional (PRD D10) |
| Floors | 3: level 0 "Ground" `G` (elev 0.00), level 1 "Floor 1" `1` (4.00), level 2 "Floor 2" `2` (8.00); same width/depth |
| Nodes | 20–30 with codes like `ENTRANCE_MAIN`, `JCT_G_01`, `STAIRS_A_G`, `ELEV_A_F1`, `DOOR_LAB_201` |
| Entrances | 2 (`selectable = true`) |
| Elevator | 1 shaft: one `ELEVATOR` node per floor; elevator edges G↔1 and 1↔2 |
| Stairs | 2 staircases: one `STAIRS` node per floor each; stair edges between consecutive floors (`accessible = false`) |
| Locations | ≥ 10 named, including ≥ 2 restrooms, ≥ 2 labs, 1 office, 1 facility (e.g. library) |
| One-way edge | ≥ 1 (`bidirectional = false`) — supports T9 |
| Blocking scenarios | ≥ 1 corridor whose block forces a longer route (T3); ≥ 1 corridor whose block makes a destination unreachable (T4) — documented with their codes in a comment header |
| Accessibility scenario | ≥ 1 destination reachable only by stairs once the elevator is unavailable (T6, T8) |
| Initial status | All edges open and available |
| Users | **None** — created by the admin bootstrap from environment variables (ARCHITECTURE §5.5) |

Edge distances in the seed MUST satisfy the straight-line rule; the CI seed test runs the graph validator over the seed and fails on any violation.

**Test fixtures:** unit and integration tests build their own small graphs in code (ARCHITECTURE §15); they do not depend on the seed except for the all-pairs tests (PRD SC-2/3/4), which intentionally run on the seed.

---

## 11. Backup and Recovery

| Item | MVP target |
|---|---|
| Automated backups | Daily, provided by the managed PostgreSQL service; retention ≥ 7 days |
| Point-in-time recovery | Use if the chosen plan includes it → [DECISION DB4] |
| RPO (max data loss) | 24 h without PITR; ≤ 5 min with PITR |
| RTO (max downtime to restore) | 4 h |
| Pre-release snapshot | Manual snapshot before every production deploy that contains a migration |
| Off-platform copy | Weekly logical dump (`pg_dump`, custom format) stored encrypted in a separate storage location with restricted access [ASSUMPTION] → [DECISION DB4] |
| Restore test | Restore the latest backup into a scratch database once before the MVP demo and once per quarter after; run the backend's schema validation and the all-pairs routing test against it |
| What matters most | Building and graph data (manually entered by admins) and `users`. `route_history` loss is tolerable |

### 11.1 Recovery procedures

| Scenario | Procedure |
|---|---|
| Bad migration fails on startup | Flyway aborts; previous backend keeps serving. Fix with a new migration; no restore needed |
| Bad migration succeeded but broke data | Stop the backend → restore pre-release snapshot → redeploy previous backend version |
| Admin deleted or corrupted building data | Restore from backup into a scratch database → copy back the affected building's rows (floors, nodes, edges, locations) using their IDs → verify with the graph validator |
| Database provider outage | Wait for provider recovery; if prolonged, create a new instance from the off-platform dump and repoint `NEXUS_DB_URL` |
| Lost in-memory state (active routes) | Not a database concern; clients re-register on reconnect (ARCHITECTURE §6.4) |

---

## 12. Journey Coverage Check

Confirms the schema supports every PRD journey and nothing more.

| Journey / requirement | Tables used | Supported by |
|---|---|---|
| J1 Find a route | floors, nodes, edges, locations, obstacles (active reason), route_history | Q2–Q8, Q14 |
| J2 Accessible route | edges.`accessible`, `type`, `available` | CHECKs + engine filter |
| J3 Reroute after blockage | edges.`blocked`, obstacles | Partial unique index; invariant in §4.5 |
| J4 Explore | floors, locations | Q6 |
| J5 Admin maintenance | all map tables; `version` for conflicts | Composite FKs, RESTRICT, Q12 |
| J6 Compare algorithms | nodes, edges | Q3–Q4 (no writes) |
| J7 Analytics [FUTURE] | route_history (path, preferences, algorithm, times) | Data already recorded; add indexes when built |
| Auth (FR-AUTH) | users | Q11 |
| Retention (PRD §8.4) | route_history | Q15 |
| Privacy (NFR-PRV) | — | No location/IP/device columns |

Future indexes to add **only with J7**: `route_history (building_id, created_at)`; GIN on `path_node_ids` if corridor-usage queries need it; `route_history (user_id)` if personal history is built.

---

## 13. Changes Relative to PRD.md and ARCHITECTURE.md

These refine earlier documents; update them when this file is approved.

| # | Change | Reason |
|---|---|---|
| C1 | Floor vertical position is `elevation_m` (absolute), not `height × level` (ARCHITECTURE §4.5) | Supports uneven floor heights; avoids computing z differently in 3D and the heuristic |
| C2 | Added `floors.short_label` | DESIGN §6.2 floor badges need a stable short label |
| C3 | Added `navigation_edges.label` | Reroute messages and admin lists name corridors (DESIGN §11.3) |
| C4 | Added `navigation_nodes.name` (optional) | Instructions use landmarks (DESIGN §11.3, PRD FR-NAV-10) |
| C5 | Block reason stored only in `obstacles`, not also on the edge (PRD §8.1 listed "blocked reason" on the edge) | Avoids storing the same fact twice |
| C6 | `route_history` source/destination have **no FK** | History must not block node deletion |
| C7 | Location and floor shapes are rectangles (PRD "rectangle/polygon") | Fully constrainable without JSON; see DB1 |
| C8 | `navigation_nodes` and `navigation_edges` carry `building_id` | Enables composite FKs that guarantee same-building graphs in the database |
| C9 | Only one edge allowed between two nodes regardless of direction | Removes the "mirrored one-way pair" ambiguity; two-way = `bidirectional = true` |
| C10 | `buildings.name` unique | Clear selector; seed idempotency |
| C11 | Execution time stored in microseconds | Millisecond resolution would show 0 for the MVP graph |

---

## 14. Decisions Requiring Approval

| # | Decision | Options | Recommendation | Status |
|---|---|---|---|---|
| **DB1** | Room and floor shapes | (a) Rectangles (4 numeric columns) · (b) Polygons as a JSONB array of points, validated by the service · (c) PostGIS geometry | **(a)** for MVP; move to (b) only if real floor plans need L-shaped rooms | ✅ **Approved** — (a) Rectangles |
| **DB2** | Separate migration and runtime DB roles | (a) Two roles (`nexus_owner`, `nexus_app`) · (b) One role for both | **(a)** if the hosting plan allows multiple users; otherwise (b) for MVP with a planned switch | ✅ **Approved** — (a) Two roles if plan allows; else (b) with planned switch |
| **DB3** | Elevator outage history | (a) Flag only, no history · (b) Record outages in `obstacles` with a `kind` column | **(a)** — PRD has no requirement for outage reasons or history | ✅ **Approved** — (a) Flag only |
| **DB4** | Backup level | (a) Provider daily backups + weekly off-platform dump · (b) Add point-in-time recovery (paid tier) · (c) Provider daily backups only | **(a)** for MVP; **(b)** before real users depend on it | ✅ **Approved** — (a) Daily backups + weekly off-platform dump |
| **DB5** | Seed building name and whether it loads in production | (a) "NEXUS Demo Block", loaded in production for the demo (ARCHITECTURE AD5) · (b) Different name / not in production | **(a)** | ✅ **Approved** — (a) "NEXUS Demo Block", loaded in production |
| **DB6** | Route history retention | (a) 12 months (PRD A11) · (b) Shorter, e.g. 90 days | **(a)** unless the institution has a stricter policy | ✅ **Approved** — (a) 12 months |

---

## 15. Change Log

| Version | Date | Change |
|---|---|---|
| — | 2026-11-29 | All decisions in §14 approved by the project owner with the recommended options |
| 1.0 | 2026-11-29 | Initial data model derived from PRD.md v1.0 and ARCHITECTURE.md v1.0 |
| 1.1 | 2026-11-29 | Migration immutability now applies once pushed to `main` (single-branch workflow, AGENTS.md §12.2) — approved by the project owner (Person 3), 2026-11-29 |
| 1.2 | 2026-12-02 | Migrations `V1`–`V7` and `db/seed/R__sample_building.sql` written by **Person 2** exactly from §4–§6 and §10.4 (seed implements Person 3's IC6 design in `SeedBuildingGraph`) because they blocked all backend work — **reviewed by Person 4** (AGENTS.md §15.5). Additions not named in this document: primary keys named `<table>_pk`, simple FKs `floors_building_fk`, `obstacles_edge_fk`, `obstacles_created_by_fk`, `obstacles_resolved_by_fk`, `history_building_fk`, `history_user_fk`, and non-blank checks `*_not_blank_ck` (§2 convention). Runtime grants/revokes run only if role `nexus_app` exists (DB2). `DatabaseSchemaTest` now guards all named constraints and indexes. |
| 1.3 | 2026-12-05 | **Person 4**, no schema change: ER diagram rendered to `database/er-diagram.png`/`.svg` from §5.1 (T3.8). `SeedDataTest` covers T5.5 (seed loads, Flyway and direct re-runs are no-ops, every seeded node, edge and location passes `GraphRules`). The Testcontainers base class now creates `nexus_app` before migrating, and `DatabaseSchemaTest` verifies the §8.2 runtime grants. Provisioning, encrypted weekly backup and restore-test scripts for §11 added under `database/scripts/` (T21.1, T21.7) — needs review by Person 2 (AGENTS.md §15.3). |
