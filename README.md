# NEXUS — Indoor Navigation

Monorepo for NEXUS: a Next.js frontend (`frontend/`) and a Spring Boot backend with a pure-Java routing engine (`backend/`). Product and technical documents live in `docs/` (start with `docs/AGENTS.md`).

## Backend: run locally

Requirements: Java 21, Maven 3.9+, PostgreSQL 16 (Docker is the easiest way to get it).

1. Copy `backend/.env.example` to `backend/.env` and fill in local values (never commit `.env`). Required: `SPRING_PROFILES_ACTIVE`, `NEXUS_DB_URL`, `NEXUS_DB_USERNAME`, `NEXUS_DB_PASSWORD`, `NEXUS_DB_MIGRATION_PASSWORD`, `NEXUS_JWT_SECRET` (≥ 32 random bytes, base64), `NEXUS_ALLOWED_ORIGINS`, and on first run `NEXUS_ADMIN_EMAIL` / `NEXUS_ADMIN_PASSWORD`. Set `NEXUS_SEED_SAMPLE_DATA=true` to load the "NEXUS Demo Block" building.

2. Start PostgreSQL from the repository root:

   ```sh
   docker compose --env-file backend/.env -f infrastructure/docker-compose.yml up -d
   ```

   This starts PostgreSQL 16 with separate `nexus_owner` (migration) and `nexus_app` (runtime) roles. The first backend start runs Flyway and grants the runtime role its least-privilege access. For a one-user database, set the migration and runtime username/password values to that same account.

3. Export the variables and start the backend:

   ```sh
   cd backend
   set -a && . ./.env && set +a
   mvn -q install -DskipTests
   mvn -pl app spring-boot:run
   ```

   Flyway creates the schema on startup, the seed loads if enabled, and the admin account is created from the environment. Check `http://localhost:8080/actuator/health` (`{"status":"UP"}`); Swagger UI is at `http://localhost:8080/swagger-ui.html` in the `local` profile.

## Backend: tests

```sh
cd backend
mvn verify
```

Integration tests start PostgreSQL with Testcontainers (Docker required). Without Docker, point them at an empty database instead with `NEXUS_TEST_DB_URL`, `NEXUS_TEST_DB_USERNAME` and `NEXUS_TEST_DB_PASSWORD`.

`docs/openapi.json` must match the code; after changing an endpoint or DTO, regenerate it with `mvn verify -Dnexus.openapi.write=true` and commit it.

## Frontend

See `frontend/` (`npm install`, `npm run dev`). Copy `frontend/.env.example` to `.env.local`: `NEXUS_API_ORIGIN` is the backend the `/api` rewrite targets (`http://localhost:8080`), and `NEXT_PUBLIC_WS_URL` is the backend's `/ws`. End-to-end tests are described in `frontend/e2e/README.md`.

## CI

`.github/workflows/ci.yml` runs on every push and pull request to `main`: backend build and tests (Testcontainers) plus the container image build, frontend checks and build, and then the Playwright + axe journeys against a real backend with the seed building. Dependabot opens weekly update PRs for Maven and npm.

## Deployment

- **Backend (Render):** `infrastructure/render.yaml` defines one always-on Docker service built from `backend/Dockerfile`, health-checked on `/actuator/health`, deploying every push to `main`. Enter every `sync: false` value in the Render dashboard; secrets never go in the repository. `NEXUS_ALLOWED_ORIGINS` must be the Vercel production origin, or the browser's live-update socket is refused.
- **Database:** managed PostgreSQL 16 with TLS (`sslmode=require` in `NEXUS_DB_URL`), the `nexus_owner` / `nexus_app` roles and daily backups (DATABASE.md §8.2, §11). Migrations run on backend start; **take a manual snapshot before deploying a release that adds a migration**. A failed migration stops startup and the previous version keeps serving.
- **Frontend (Vercel):** set `NEXUS_API_ORIGIN` to the Render URL and `NEXT_PUBLIC_WS_URL` to `wss://<render host>/ws`.
- **After the first deploy:** check the real `X-Forwarded-For` chain and adjust `NEXUS_TRUSTED_PROXY_HOPS` if it is not Vercel → Render (2), confirm the session cookie is `Secure`, and change the admin password from its bootstrap value.
- **Rollback:** redeploy the previous image on Render; migrations are forward-only, so each one must work with the previous backend version (DATABASE.md §10.1).
