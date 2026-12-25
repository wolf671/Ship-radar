# Progress

## Done

**Phase 0: rules, architecture, contracts (2026-12-25).** Documents and contracts only. No application code exists.
- `CLAUDE.md`, `docs/ARCHITECTURE.md`, ADRs 0001 to 0004
- `contracts/ml-api.yaml`, `contracts/backend-api.yaml` (planned stubs)
- Folder READMEs, `.gitignore`, `.editorconfig`, `.env.example`, `CHANGELOG.md`

## Next (proposed order)

1. Database and backend skeleton: Compose file, Spring Boot project, Liquibase baseline with `data_origin` checks and the
   `ml_reader` role, a test that the migrations really ran.
2. Ingest: replay adapter first, then Digitraffic behind the same port, then `/vessels` and `/stream`.
3. Scoring: rules in ml and backend against a shared fixture, then the ml-down fallback.
4. Web: map, origin badges, vessel detail, live updates.
5. Trained model, explanations, news tagging, questions.

## Versions (checked 2026-12-25)

| Item | Pin | Newest seen | Note |
|---|---|---|---|
| Spring Boot | 4.2.1 | 4.2.1 (2026-12-18) | Supports Java 17 to 27 |
| Java | 25 (LTS) | 25.0.5.1+2 | Temurin |
| Maven | 3.9.x | 4.0.0 is still a release candidate | |
| springdoc-openapi | 3.3.1 | 3.3.1 | Built against Boot 4.2.0 |
| Jackson | from Boot: 3.1.9 | 3.3.1 | Do not override |
| Liquibase | from Boot: 5.0.5 | not checked | FSL-1.1-ALv2 licence, see ADR 0002 |
| Python | 3.13 | 3.13.18 | 3.15 is the newest line |
| FastAPI / pydantic | set by `uv.lock` in the ml phase | 0.168.4 / 2.14.4 | |
| uv / ruff / pytest | set in the ml phase | 0.14.0 / 0.17.8 / 9.2.0 | |
| Angular | 22.3.x | core 22.3.4, cli 22.3.2 | |
| TypeScript | 6.0.x | 6.0.3 in range, 7.1.2 overall | Angular 22 needs `>=6.0 <6.1` |
| Vitest | 5.x | 5.1.2 | Angular accepts 4.0.8+ or 5 |
| Node | 24.15 or later in the 24 line | 24.24.0 | Angular CLI needs `^22.22.3`, `^24.15.0` or `>=26` |
| PostgreSQL | 18 | 18.7 | The pinned image ships 18.6. PostgreSQL 19 is out |
| PostGIS | 3.6 | 3.6.5 | The pinned image ships 3.6.4. PostGIS 3.7 is out |

Sources: Maven Central, npm, PyPI, nodejs.org, postgresql.org, download.osgeo.org, the Adoptium API, GitHub releases, the
Docker Hub registry, docs.spring.io. Python versions came from endoflife.date.

## Known issues

**This machine is behind the pinned stack:**
- [ ] Java 21 is installed, 25 is needed (backend).
- [ ] Node 24.13.0 is installed, Angular CLI 22 needs 24.15 or later (web).
- [ ] `uv` is not installed. It can also fetch Python 3.13, as only 3.12 is present (ml).
- [ ] The Docker daemon was not running when checked (database).

**Open decisions:**
- [ ] `data_origin` has no value for live data from providers other than Digitraffic, such as weather and news. Settle
  this before building those adapters.
- [ ] Rule weights and the LOW / MEDIUM / HIGH thresholds.
- [ ] Weather, news and disaster providers, each with its terms of use checked.
- [ ] LLM provider for news tagging and questions.
- [ ] Project licence.

**Watch out for:**
- No authentication is planned. Keep services bound to localhost.
- PostgreSQL 18 images keep data in `/var/lib/postgresql/18/docker`, so mount the volume at `/var/lib/postgresql`, not at
  `/var/lib/postgresql/data`.
- Contract lint passes with 10 warnings: no licence, localhost servers, and operations with no 4XX response.

## How to verify

```
npx @redocly/cli lint contracts/*.yaml
```
Expected: exit code 0, both files valid. `CLAUDE.md` must stay under 150 lines.
