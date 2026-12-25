# Progress

## Done

**Phase 1: compose and one-click startup (2026-12-25).** Four containers and no business tables.
- backend: `/api/v1/system/ping`, `/api/v1/system/status` (asks ml, 2 second timeout), `/actuator/health` with db,
  Swagger UI. The first Liquibase changeset enables PostGIS.
- ml: `/health`. web: a home page that shows the state of backend and ml, refreshed every 5 seconds.
- `docker-compose.yml`, and start, stop and reset scripts for Windows, Mac and Linux.
- Contracts: added `/system/ping`. ml `/health` now returns `ok`. `SystemStatus` requires only `mlAvailable` for now.

**Phase 0: rules, architecture, contracts (2026-12-25).** Documents and contracts only.
- `CLAUDE.md`, `docs/ARCHITECTURE.md`, ADRs 0001 to 0004
- `contracts/ml-api.yaml`, `contracts/backend-api.yaml` (planned stubs)
- `data_origin` includes `LIVE_OTHER` for live data from providers other than Digitraffic
- Folder READMEs, `.gitignore`, `.editorconfig`, `.env.example`, `CHANGELOG.md`

## Next (proposed order)

1. Ingest: business tables with `data_origin` checks, the `ml_reader` role, demo seed changesets, the simulator and replay
   adapters, then Digitraffic behind the same port, then `/vessels` and `/stream`.
2. Scoring: rules in ml and backend against a shared fixture, then the ml-down fallback.
3. Web: map, origin badges, vessel detail, live updates.
4. Trained model, explanations, news tagging, questions.

## Versions (checked 2026-12-25)

| Item | Pin | Newest seen | Note |
|---|---|---|---|
| Spring Boot | 4.2.1 | 4.2.1 (2026-12-18) | Supports Java 17 to 27 |
| Java | 25 (LTS) | 25.0.5.1+2 | Temurin |
| Maven | 3.9.16 (wrapper) | 4.0.0 is still a release candidate | |
| springdoc-openapi | 3.3.1 | 3.3.1 | Built against Boot 4.2.0 |
| Jackson | from Boot: 3.1.9 | 3.3.1 | Do not override |
| Liquibase | from Boot: 5.0.5 | not checked | FSL-1.1-ALv2 licence, see ADR 0002 |
| Python | 3.13 | 3.13.18 | 3.15 is the newest line |
| FastAPI, uvicorn, ruff, pytest | `ml/uv.lock` | 0.168.4, 0.58.0, 0.17.8, 9.2.0 | Tests use `httpx2`: Starlette deprecated `httpx` |
| uv | 0.14.0 | 0.14.0 | Pinned in `ml/Dockerfile` |
| Angular | 22.3.x, `web/package-lock.json` | core 22.3.4, cli 22.3.2, Material 22.3.5 | |
| TypeScript | 6.0.x | 6.0.3 in range, 7.1.2 overall | Angular 22 needs `>=6.0 <6.1` |
| Vitest | 5.x | 5.1.2 | Angular accepts 4.0.8+ or 5 |
| Node | 24.15 or later in the 24 line | 24.24.0 | Angular CLI needs `^22.22.3`, `^24.15.0` or `>=26` |
| PostgreSQL | 18 | 18.7 | The pinned image ships 18.6. PostgreSQL 19 is out |
| PostGIS | 3.6 | 3.6.5 | The pinned image ships 3.6.4. PostGIS 3.7 is out |

Sources: Maven Central, npm, PyPI, nodejs.org, postgresql.org, download.osgeo.org, the Adoptium API, GitHub releases, the
Docker Hub registry, docs.spring.io. Python versions came from endoflife.date.

## Known issues

**This machine:**
- [ ] Drive C: is almost full (about 12 GB free). Docker stopped working when it ran out. Free some space before the next
  phase.
- Java 21, Node 24.13.0 and no `uv` are fine for Docker, but too old or missing for running the services by hand.

**Not tested:**
- [ ] The scripts on a real Mac, including the arm64 database image, and on Linux. `start.sh`, `stop.sh`, `reset.sh` and
  `start.command` were run in Git Bash on Windows only.
- [ ] The manual (no Docker) steps in the README.
- [ ] Waiting out the full 300 second health timeout. The faster path, a container that exits, was tested.
- [ ] nginx passing on Server-Sent Events, because `/api/v1/stream` does not exist yet.

**Open decisions:**
- [ ] Rule weights and the LOW / MEDIUM / HIGH thresholds.
- [ ] Weather, news and disaster providers, each with its terms of use checked.
- [ ] LLM use for news tagging and questions. `.env.example` has settings for Claude, turned off (`LLM_PROVIDER=none`).
- [ ] Project licence.

**Watch out for:**
- No authentication is planned. Keep services bound to localhost.
- PostgreSQL 18 images keep data in `/var/lib/postgresql/18/docker`, so mount the volume at `/var/lib/postgresql`, not at
  `/var/lib/postgresql/data`.
- Settings under "Not read by any service yet" in `.env.example` do nothing so far.
- PostgreSQL keeps its first password. After changing `POSTGRES_PASSWORD`, run reset.
- The demo seed step has no data yet, because there are no business tables to fill.
- Contract lint passes with 11 warnings: no licence, localhost servers, and operations with no 4XX response.

## How to verify

1. Run `start.bat` (Windows), `start.command` (Mac) or `./start.sh`. It ends with "all healthy" and opens the UI.
2. http://localhost:4200 shows "Backend: up" and "ML service: up", both green.
3. http://localhost:8080/actuator/health shows `UP`, including `db`.
4. Run start again: it finishes in seconds and recreates nothing.
5. `docker compose stop ml`: the UI shows ml as down and backend stays up. Start brings ml back.
6. stop removes the containers and keeps the data. reset asks first, then deletes the data and starts again.

Tests and lint: see "Tests" in the [README](../README.md). Expected: ml 1, backend 9 and web 5 tests pass, and contract
lint exits with code 0.
