# AGENTS.md — Rules for Coding Agents Working on NEXUS

These rules apply to every change in this repository, by any coding agent or human contributor. They are mandatory. When a rule here conflicts with a habit, a framework default or a tutorial, **this file wins**.

---

## 0. Source of Truth

| Document | Decides | Location |
|---|---|---|
| `PRD.md` | What the product does (behaviour, scope, acceptance criteria) | `docs/` |
| `DESIGN.md` | How it looks and behaves in the UI (tokens, components, states, accessibility) | `docs/` |
| `ARCHITECTURE.md` | Structure, technology, boundaries, deployment | `docs/` |
| `DATABASE.md` | Tables, columns, constraints, indexes, data lifecycle | `docs/` |
| `API.md` | Endpoints, payloads, errors, auth, limits, events | `docs/` |
| `AGENTS.md` | How code is written and changed (this file) | repo root |

Rules:

1. **Read the relevant documents before starting a task.** Cite the requirement IDs you implement (`FR-32`, `US-10`, `P-02`, `Q3`, `R1`…) in your plan, commit message and PR description.
2. **Behaviour:** PRD wins. **Presentation:** DESIGN wins. **Structure:** ARCHITECTURE wins. **Schema:** DATABASE wins. **Contract:** API wins.
3. **Pending decisions** (`[D-n]`, `[DD-n]`, `[AD-n]`, `[DB-n]`, `[API-n]`): implement the **recommended option** unless a later document or the owner changed it. Never invent a third option.
4. **If documents conflict or are silent** on something that affects behaviour, schema, API shape, security or dependencies: **stop and ask**. Don't guess. Small internal implementation details that no document covers are your call. Follow existing patterns and mention the choice in the PR.
5. **Out of scope stays out.** Never build anything listed under PRD §11.2 "Out of scope", or anything marked COULD or "Later", unless the task explicitly asks for it.
6. If you change behaviour, schema, an API contract or a design token, **update the matching document in the same change**.

---

## 1. Working Method (every task)

### 1.1 Before changing anything

1. **Inspect first.** Read the files you will touch, their callers and their tests. Search the codebase for existing implementations of what you need (components, utilities, DTOs, services, error codes, test fixtures).
2. **Identify the pattern in use** for this kind of code (e.g., how an existing feature package, query hook or form is structured) and follow it exactly.
3. **State a short plan**: files to change, requirement IDs, tests to add, documents to update. For large tasks, split into steps that each leave the build green.

### 1.2 While changing

- Make the **smallest change that fully satisfies the task**.
- **No unrelated changes**: no drive-by refactors, renames, reformatting of untouched code, dependency bumps or "while I'm here" fixes. If you notice a problem elsewhere, report it in the PR description as a follow-up.
- **No rewrites** of working code to suit your style. Refactor only when the task requires it, and keep refactors in their own commit.
- Never delete or weaken an existing test to make a change pass. If a test is wrong, explain why in the PR and fix it deliberately.
- Never leave dead code, commented-out code, debug output or placeholder `TODO`s without an issue reference.

### 1.3 Definition of done

A change is done only when **all** of these hold:

- [ ] Implements the requirement IDs completely, including the loading, empty and error states (PRD §10, DESIGN.md §8).
- [ ] Backend and frontend build with **zero** compiler errors and **zero** new warnings; lint and type-check pass.
- [ ] New and existing tests pass locally (§9); new behaviour has tests.
- [ ] Contract check passes: OpenAPI regenerated, frontend types regenerated, no diff (ARCHITECTURE.md §15.2).
- [ ] UI changes pass the DESIGN.md §13 checklist (tokens only, keyboard path, axe clean, 360/768/1280 px).
- [ ] No secrets, credentials or personal data added anywhere (§7).
- [ ] Documents updated where behaviour, schema, contract or tokens changed.
- [ ] The PR description lists what changed, why, the requirement IDs, how it was tested and any follow-ups.

---

## 2. Project Structure

Follow the folder structure in ARCHITECTURE.md §6. Do not create new top-level folders, modules or packages without updating ARCHITECTURE.md first.

### 2.1 Backend (`backend/`)

| Rule | Detail |
|---|---|
| Two Maven modules only | `routing-engine` (pure Java) and `app` (Spring Boot) |
| Engine purity | `routing-engine` must not depend on Spring, JPA, Jackson, servlet APIs, logging frameworks or the `app` module. It depends only on the JDK (tests: JUnit 5, AssertJ) |
| Package by feature in `app` | `building`, `mapdata`, `importexport`, `closure`, `graph`, `routing`, `lab`, `realtime`, `auth`, `audit`, `common`. Inside a feature: `controller`, `service`, `repository`, `entity`, `dto` as needed |
| Layering | Controller → Service → Repository. Controllers never use repositories or entities. Entities never leave services |
| Graph access | Only `graph` converts entities into engine graphs. `routing` and `lab` read **only** from `GraphRegistry`, never from repositories |
| Shared code | Goes in `common` only if used by two or more features. Don't create a generic "utils" grab-bag |

### 2.2 Frontend (`frontend/`)

| Rule | Detail |
|---|---|
| Pages | `src/app/` only. Static export: **no dynamic route segments, no API routes, no middleware, no server actions**. Page parameters go in the query string |
| Features | `src/features/{navigation,lab,admin}` hold feature UI and logic |
| Shared | `src/ui` (design-system components), `src/map` (SVG map), `src/map3d` (lazy 3D), `src/realtime`, `src/api` (client, queries, generated types), `src/styles` (tokens), `src/lib` (formatting/utilities) |
| Imports | Features may import shared folders; shared folders never import features; features don't import each other (move shared parts to a shared folder instead) |
| Generated code | `src/api/generated/` is generated from OpenAPI. **Never edit by hand** |

### 2.3 Other locations

- Flyway migrations: `backend/app/src/main/resources/db/migration/`.
- Seed data: `backend/app/src/main/resources/seed/` (JSON import format only).
- Docs: `docs/`. Decisions: `docs/decisions/` (one short ADR per decided `[AD-n]`/`[DB-n]`/etc. when it changes a document).

---

## 3. Code Quality & Naming

### 3.1 General

- Clear over clever. Small functions with one responsibility; files that do one thing.
- Names say **what** something is in domain language from the PRD glossary: *node, edge, elevator shaft, location, closure, graph version, snapshot*. Use **"closure"**, never "obstacle" or "block", in code, API and UI.
- No abbreviations except well-known ones (`id`, `url`, `dto`, `api`). Units in names where a value has one: `lengthMeters`, `durationSeconds`, `costMs`, `executionMicros`.
- No magic numbers or strings: use named constants or configuration (routing constants come only from configuration, PRD §7.3).
- Comments explain **why**, not what. Public engine classes and every non-obvious algorithmic step (heuristic, tie-breaking, exclusion sets) get a short doc comment.
- Formatting is automatic (formatter config committed in the repo). Don't hand-format or reformat files you didn't change.

### 3.2 Java (backend)

| Element | Convention |
|---|---|
| Packages | `com.nexus.<feature>` / `com.nexus.engine.<area>`, lower case |
| Classes | `PascalCase` nouns: `ClosureService`, `RouteController`, `AStarAlgorithm` |
| DTOs | Java **records**, suffix by role: `CreateClosureRequest`, `ClosureResponse`, `PublicClosureDto` |
| Entities | Singular nouns matching the table: `Closure` ↔ `closures` |
| Methods / fields | `camelCase` verbs / nouns |
| Constants | `UPPER_SNAKE_CASE` |
| Enums | `UPPER_SNAKE_CASE` values identical to DATABASE.md §5 and API values |
| Tests | `<ClassUnderTest>Test` (unit), `<Feature>IT` (integration) |

Rules:
- Java 21 features welcome: records, sealed interfaces for result types (`RouteResult` / `NoRouteResult`), switch pattern matching.
- Immutability by default: `final` fields, unmodifiable collections, no setters on engine types.
- Constructor injection only; no field injection.
- No Lombok, no MapStruct (ARCHITECTURE.md §2.1). Mappers are explicit methods.
- `null` is not returned from public methods: use `Optional` for "may be absent" lookups, empty collections for "none".
- Engine costs are `long` milliseconds (ARCHITECTURE.md AD-4). Never use floating point for cost comparison.

### 3.3 TypeScript / React (frontend)

| Element | Convention |
|---|---|
| Components | `PascalCase` file and export: `FloorSelector.tsx` |
| Hooks | `useXxx`: `useRouteState`, `useBuildingMap` |
| Other files | `camelCase.ts` |
| Types | `PascalCase`; prefer generated API types; local types only for UI state |
| Constants | `UPPER_SNAKE_CASE` |
| CSS | Tailwind classes using **DESIGN.md tokens only**; no arbitrary values (`[#2EC5F0]`, `[13px]`) |

Rules:
- Function components and hooks only.
- One component per file for exported components.
- Route state changes go through the route reducer only (ARCHITECTURE.md §4.3).
- Server data comes from TanStack Query hooks in `src/api/queries`, never from ad-hoc `fetch` in components.
- User-visible text follows DESIGN.md §7.3 (sentence case, plain language, "closure").
- No `dangerouslySetInnerHTML`.

---

## 4. Component & Code Reuse

1. **Search before you build.** Before creating a component, hook, utility, DTO, error code or test fixture, search for an existing one. Extend it if it is close; create a new one only when the existing one would need to do something unrelated.
2. **UI components** come from `src/ui` and implement DESIGN.md §6. A new visual pattern needs a DESIGN.md entry first; never style a one-off variant inside a feature.
3. **One map renderer** (`src/map`) for Navigate, Algorithm Lab and Admin previews (ARCHITECTURE.md AD-3). Add layers or props; never fork it.
4. **One API client** (`src/api`) for every HTTP call; **one STOMP connection** (`src/realtime`) per tab.
5. **One error envelope** and one exception handler on the backend (`common`). Add new codes to the shared error-code enumeration and API.md §6.3. Never build ad-hoc error JSON.
6. **One import path**: seed data, tests and admin imports all go through the import service (DATABASE.md §12).
7. **One place for instruction wording**: the engine's instruction generator (ARCHITECTURE.md §3.2). The frontend never builds instruction sentences.
8. **Formatting helpers** (`formatDuration`, `formatDistance`, floor labels) live in `src/lib` and are used everywhere; never re-implement rounding rules inline.
9. Don't copy and paste more than a few lines. If you need the same logic twice, extract it, but only at the second real use, not "in case".

---

## 5. Dependency Management

### 5.1 Approved dependencies

Only these may be used without asking (ARCHITECTURE.md §2):

- **Backend:** Spring Boot starters (web, validation, data-jpa, security, websocket, actuator), Spring Session JDBC, Flyway, PostgreSQL JDBC driver, springdoc-openapi. Tests: JUnit 5, AssertJ, Spring Boot Test, Testcontainers (PostgreSQL), Mockito (only for collaborators that are impractical to construct).
- **Frontend:** Next.js, React, TypeScript, Tailwind CSS, Radix UI primitives (via shadcn/ui source components), Lucide React, TanStack Query, @stomp/stompjs, Three.js / React Three Fiber / Drei (3D view only, lazy-loaded). Dev: openapi-typescript, ESLint, Prettier, Vitest, React Testing Library, Playwright, @axe-core/playwright.

### 5.2 Rules

1. **Adding any dependency not listed above requires owner approval** before you write code that uses it. Your request must state: purpose, why existing code or the standard library isn't enough, size impact (frontend), licence, maintenance status.
2. Explicitly **forbidden** without an ARCHITECTURE.md change: Lombok, MapStruct, JGraphT or any graph/pathfinding library, Redis, message brokers, Kafka, GraphQL, ORMs other than JPA/Hibernate, state-management libraries (Redux, Zustand, MobX), CSS-in-JS libraries, animation libraries (Motion etc.), React Flow, date libraries (use `java.time` / `Intl`), lodash, axios.
3. Pin versions through the Maven parent POM and the frontend lockfile. Commit lockfile changes together with the dependency change.
4. **Don't upgrade dependencies as part of unrelated work.** Upgrades are separate PRs and must pass the full test suite.
5. No dependency fetched at runtime from a CDN (fonts and icons are self-hosted, DESIGN.md §4.1).
6. Remove a dependency in the same PR that removes its last use.

---

## 6. Type Safety

### 6.1 Backend

- Request and response bodies are **typed records** with Bean Validation annotations. Never accept or return `Map<String, Object>` or raw `JsonNode` in controllers (the import document is parsed into typed DTOs too).
- Enums are Java enums whose values match DATABASE.md §5 and API.md exactly.
- Unknown JSON fields are rejected (API.md §2).
- Units are explicit in names and types; conversions (ms ↔ seconds, rounding) happen in one mapper at the API boundary.
- Compiler warnings are errors (`-Werror` or equivalent). No raw types; no unchecked casts without a justified `@SuppressWarnings` on the smallest scope.

### 6.2 Frontend

- TypeScript `strict` mode, plus `noUncheckedIndexedAccess` and `exactOptionalPropertyTypes`.
- **No `any`.** No `as` casts except narrowing after a runtime check; no `!` non-null assertions; no `@ts-ignore` (`@ts-expect-error` only with a comment and issue reference).
- API types come **only** from `src/api/generated`. Don't redeclare API shapes by hand.
- Data from outside the type system (URL query parameters, `localStorage` if ever used, WebSocket payloads) is validated at runtime before use; invalid values fall back to safe defaults.
- Discriminated unions for state machines (route state, request status) so impossible states can't be represented.
- Handle unknown enum values from the API gracefully (API.md §2: additive changes).

---

## 7. Security & Secrets

### 7.1 Secrets

1. **Never commit secrets**: no passwords, connection strings with credentials, keys, tokens, session IDs or real `.env` files. Only `.env.example` with placeholders.
2. Secrets come only from environment variables (API.md §13) read by the backend. **Nothing secret may use the `NEXT_PUBLIC_` prefix** or appear in any frontend file, bundle, log or error message.
3. Never print secrets or full configuration in logs, test output, PR descriptions or chat.
4. If you find a secret in the repo or history: stop, report it, and recommend rotation. Don't try to rewrite history yourself.
5. Test credentials are generated per test run (Testcontainers) or are obvious dummies (`test-password-not-real`).

### 7.2 Enforcement rules

- **Authorization is enforced on the server**: URL rules + method-level authority checks for every admin operation (ARCHITECTURE.md §8.2, API.md §3.4). Hiding UI is never a security control.
- **Deny by default.** Every new endpoint is added to the security configuration explicitly as public or admin-with-authority. An endpoint missing from API.md §4 must not exist.
- CSRF protection stays on for all unsafe methods (API.md §3.3). Never disable it to make a request work.
- Validate every input on the server (API.md §6.1), even if the frontend already validated it.
- Public responses use public DTOs; never return entities or admin fields from public endpoints.
- Uploads: only the types, sizes and checks in API.md §5.4 / ARCHITECTURE.md §10.5. Never accept SVG uploads.
- Don't log request bodies, passwords, session or CSRF values, or IP addresses (except in-memory rate limiting).
- Don't weaken security headers, CSP, cookie attributes, rate limits or lockout rules. Changes to them need owner approval and an ARCHITECTURE.md update.
- Keep personal data out of route logs, URLs and analytics (PRD NFR-08, API.md §14).

---

## 8. Database & API Access

### 8.1 Database

1. The schema is exactly DATABASE.md. **Every schema change is a new Flyway migration** plus a DATABASE.md update in the same PR. Never edit an applied migration; never use Hibernate auto-DDL (`ddl-auto` stays `validate` or `none`).
2. Follow expand → migrate → contract for changes that affect running code (DATABASE.md §11.1).
3. Respect the integrity design: composite same-building foreign keys, check constraints, `lock_version` optimistic locking, derived (not stored) closure status and edge costs. Never add columns that duplicate derivable data.
4. Every routing-affecting write increments `buildings.graph_version` **in the same transaction** (DATABASE.md §7.1), and publishes snapshot/WebSocket updates **after commit** only.
5. Queries use JPA/Spring Data or parameterised queries. **Never build SQL from strings with user input.**
6. Graph loading uses set-based queries per building: no lazy-loading loops, no N+1 (DATABASE.md §6, ARCHITECTURE.md §7.2). Open-Session-in-View stays disabled.
7. Add an index only for a query listed in DATABASE.md §6.1. Add the query to the catalogue when you add the index.
8. Transactions are on service methods, not controllers or repositories. Imports are a single all-or-nothing transaction.
9. Seed data only through the import service; never insert demo data in migrations.
10. Tests use real PostgreSQL via Testcontainers. No H2 or other substitute databases.

### 8.2 API

1. Implement endpoints **exactly** as API.md defines them: paths, methods, field names, units, status codes, error codes, pagination envelope. An endpoint, field or code not in API.md requires updating API.md first.
2. Request DTO → validation → service → response DTO. Controllers contain no business logic.
3. All errors go through the shared exception handler and the API.md §6.2 envelope with a correlation ID. Never return stack traces, SQL or class names.
4. Every graph-dependent response includes `graphVersion`. Every admin update requires `lockVersion`.
5. Routing and Lab endpoints read only the in-memory snapshot. They never query the database (route logging is asynchronous and must never block or fail a route response).
6. Keep v1 backward compatible: additive changes only (API.md §2).
7. WebSocket: server → client only; destinations exactly as API.md §7. Never accept client `SEND` frames.
8. Frontend: call the API only through `src/api`; handle every documented error code for the endpoint; never retry non-idempotent POSTs automatically (API.md §15.2).

---

## 9. Error Handling

### 9.1 Backend

- Throw **typed domain exceptions** (ARCHITECTURE.md §14.1) and let the single `@RestControllerAdvice` map them. Don't catch exceptions only to rethrow generic ones, and never swallow them silently.
- "No route" is a **result**, not an exception, inside the engine (`NoRouteResult`).
- Catch an exception only where you can handle it meaningfully (retry, fallback, translate to a domain error). Log once, at the boundary where it's handled, with the correlation ID.
- Failing to rebuild a snapshot keeps the previous snapshot serving and retries (ARCHITECTURE.md §14.1). Never serve a partial graph.
- Fail fast at startup on invalid configuration or invalid building data.

### 9.2 Frontend

- Every data-driven view implements **loading, empty and error** states as DESIGN.md §8 specifies, using the shared state components.
- Map API errors by `code` (API.md §6.3); unknown codes fall back to the generic error for that HTTP status.
- Never show raw error codes, HTTP statuses or stack traces to visitors. Admin views may show the code and correlation ID.
- Never silently clear a visible route on failure: mark it stale (DESIGN.md §8.4).
- Each page has an error boundary.

---

## 10. Testing

Follow ARCHITECTURE.md §15 and PRD §13.

| Change type | Required tests |
|---|---|
| Routing engine | Unit tests for the scenario (PRD §13.3 IDs); keep randomised A*/Dijkstra equivalence passing; deterministic results; coverage of `routing-engine` stays ≥ 90% |
| Backend endpoint or service | Integration test with Testcontainers covering success, validation error, auth (401/403/CSRF) and each documented error code for that endpoint |
| Schema / migration | Integration test that migrations apply cleanly and the new constraint/index behaves as documented |
| Closure / graph change | Test that `graph_version` increments in the same transaction and the event is published after commit (and not on rollback) |
| Frontend logic | Unit tests (Vitest) for reducers, formatters and preference rules |
| Frontend component | React Testing Library tests for behaviour and accessible names, not implementation details |
| User journey changes | Update or add the Playwright test for the affected journey (J1–J6) and keep axe at zero critical/serious violations |

Rules:
- Write the test with the change; for bug fixes, first add a test that reproduces the bug.
- Tests are deterministic: fixed seeds (print them on failure), injected `Clock`, no real network calls, no sleeps (wait for conditions).
- Test names describe behaviour: `returnsNoRouteWhenOnlyElevatorIsClosedInWheelchairMode`.
- Don't mock what you own when a real instance is cheap (engine, mappers). Don't mock the database: use Testcontainers.
- Run the relevant test suites locally before declaring a task done; report what you ran.

---

## 11. Documentation

1. Update the source-of-truth document in the **same PR** when you change:
   - behaviour or scope → `PRD.md`
   - a token, component or UI pattern → `DESIGN.md`
   - structure, dependencies, infrastructure or boundaries → `ARCHITECTURE.md`
   - schema, constraints, indexes, retention → `DATABASE.md`
   - endpoints, payloads, errors, limits, env variables → `API.md`
2. Keep `docs/import-format.md` in sync with the import DTOs and validation rules.
3. Keep `.env.example` in sync with every variable the app reads.
4. When an `[X-n]` decision is resolved, record it in `docs/decisions/NNNN-title.md` (context, decision, consequences: a few lines) and update the affected document's decision table.
5. The `README.md` covers only: what NEXUS is, prerequisites, how to run locally, how to run tests, where the docs are. Keep commands current.
6. Public engine classes and non-obvious algorithms have doc comments. No essay comments elsewhere.

---

## 12. Git & Change Discipline

### 12.1 Branches

Follow Blueprint §16: `main` (stable releases) ← `integration` (combined work) ← `feature/<area>-<short-description>` (e.g., `feature/closures-auto-expiry`). Fixes: `fix/<short-description>`. Never commit directly to `main` or `integration`.

### 12.2 Commits

- **Conventional Commits**: `feat:`, `fix:`, `refactor:`, `test:`, `docs:`, `chore:`, `build:`, `ci:`, with an optional scope: `feat(routing): exclude out-of-service elevator shafts (FR-32)`.
- One logical change per commit; the build passes at every commit.
- Imperative mood, ≤ 72 characters in the subject; the body explains **why** and references requirement IDs.
- Never commit generated build output (`static/` frontend build, `target/`, `.next/`, `out/`), IDE files, logs or `.env` files. The generated API types under `src/api/generated/` **are** committed (the contract check depends on them).

### 12.3 Pull requests

- Small and focused: one task or requirement group. If a PR grows beyond about 400 changed lines of hand-written code, split it.
- PR description: summary, requirement IDs, documents updated, how it was tested, screenshots for UI (mobile and desktop), follow-ups noticed but not done.
- Merging needs green CI (ARCHITECTURE.md §15.2) and a review.
- Don't modify another area's code without coordination (Blueprint §16): frontend, backend, mapping/algorithms, and database/API owners agree on shared interfaces first.

### 12.4 Never

- Force-push to shared branches, rewrite published history, or bypass CI checks.
- Mix formatting-only changes with functional changes.
- Change files unrelated to the task.
- Leave the build or tests broken.

---

## 13. When to Stop and Ask

Stop and ask the owner, explaining the options, **before** you:

- add, remove or upgrade a dependency;
- change the database schema in a way not described in DATABASE.md, or delete/alter data;
- add, remove or change an endpoint, field, error code or event not described in API.md;
- change security settings, authentication, authorization, CSRF, CSP, cookies or rate limits;
- implement something marked out of scope, COULD or "Later";
- resolve a conflict between two source-of-truth documents;
- make a change you can't verify with tests or run locally;
- touch more than one area owner's code in ways that change a shared interface.

Everything else: follow the documents and existing patterns, make the change, and explain your choices in the PR.
