# Ship Risk Radar: project rules

Live vessel risk scoring: ingest AIS and context signals, score each vessel, stream results to a map UI.
Design: `docs/ARCHITECTURE.md`. Decisions: `docs/adr/`. Status: `docs/PROGRESS.md`. API truth: `contracts/`. UI: `docs/UI_GUIDE.md`.

## Stack (verified 2026-12-25; evidence and newer patches in docs/PROGRESS.md)
| Part | Pin |
|---|---|
| backend | Spring Boot 4.2.1, Java 25, Maven 3.9.x, package `com.shipradar` |
| ml | Python 3.13, FastAPI, uv, ruff, pytest |
| web | Angular 22.3.x, TypeScript 6.0.x, Vitest 5.x, Node 24.15 or later in the 24 line |
| db | PostgreSQL 18 + PostGIS 3.6, image `postgis/postgis:18-3.6` |

Before changing a pin, check the official release page and record it in `docs/PROGRESS.md`.
Do not add Kafka or TimescaleDB.

## Ports and prefixes
| Service | Port | Prefix |
|---|---|---|
| web | 4200 | - |
| backend | 8080 | `/api/v1` |
| ml | 8000 | `/v1` (`/health` has no prefix) |
| db | host 5433 -> container 5432 | - |

## Ownership (hard rules)
- ONLY backend writes to the database.
- ONLY Liquibase changes the schema. No `ddl-auto` other than `validate` or `none`, no manual DDL.
- ml is stateless: no database connection, no state kept between requests.
- Training scripts read the database through role `ml_reader` (SELECT only).
- web talks only to backend, never to ml or to providers.

## Migrations
- One file per topic: `db/changelog/changes/NNNN-name.sql`, listed in `db.changelog-master.yaml`.
- Each changeset has `--changeset shipradar:NNNN-n`, `--comment: why` and an explicit `--rollback`.
- Never edit an applied changeset. Demo seed uses `context:demo` and `ON CONFLICT DO NOTHING`.
- Afterwards run `scripts/schema-doc.sh` to regenerate `docs/SCHEMA.md`, with the stack running.
- Changes to audited tables are logged under the current actor: wrap work in `Actor.runAs(name, ...)`, default `system`.

## Data origin (hard rules)
- Every record carries `data_origin`, one of:
  `LIVE_DIGITRAFFIC`, `LIVE_OTHER`, `REPLAY`, `SIMULATED`, `SYNTHETIC`, `PAID_TRIAL`.
- Database: NOT NULL with a CHECK constraint, no default. Backend JSON: `dataOrigin`.
- Reference data (`port`, `anchorage`, `chokepoint`, `sea_route`) has a `source` column instead of `data_origin`.
- `LIVE_OTHER` is live data from any other provider. Those records also store the provider name,
  so tables without a provider column do not allow it.
- A derived record (score, alert) takes the least-real origin among its inputs. See `docs/ARCHITECTURE.md`.
- The UI shows a badge for every non-live record (anything except the two `LIVE_*` values).
- Never present synthetic data as real, in the UI, docs, demos or metrics.

## Spring Boot 4 gotchas
- Use `spring-boot-starter-webmvc`, not `spring-boot-starter-web`.
- Use `spring-boot-starter-liquibase`. Raw `liquibase-core` silently skips migrations.
- Jackson 3: packages are `tools.jackson.*`. Annotations stay in `com.fasterxml.jackson.annotation`.
- Use `RestClient` (`spring-boot-starter-restclient`), not `RestTemplate`.
- springdoc-openapi 3.3.x (`springdoc-openapi-starter-webmvc-ui`).
- Let the Boot BOM choose versions. Do not override Jackson, Hibernate or Liquibase.

## Backend style
- Package by feature: `com.shipradar.<feature>/`
  - `api/`: controllers and record DTOs
  - `application/`: services and ports
  - `domain/`: domain model, no framework types
  - `infrastructure/`: adapters, JPA
- Constructor injection only. No field injection. No Lombok.
- Configuration through `@ConfigurationProperties` records.
- Bean Validation on every request DTO.
- Errors are RFC 9457 `ProblemDetail` from one `@RestControllerAdvice`.
- No logic in controllers. JPA entities never leave `infrastructure/`.
- Every outbound call has connect and read timeouts.

## Python style (ml)
- `app/api` routers, `app/core` (pydantic-settings, logging), `app/services`, `app/features`,
  `app/models` (request and response schemas), `app/llm`.
- Type hints everywhere. `ruff check` and `ruff format --check` are clean.

## Angular style (web)
- Standalone components, signals, zoneless, `ChangeDetectionStrategy.OnPush`, `@if` / `@for`. No NgModules.
- `core/` (api clients, interceptors, config), `shared/` (ui, pipes), lazy `features/*`.
- Typed models live in `core/api/models.ts` and match `contracts/backend-api.yaml`.
- State lives in signals inside services.
- TypeScript stays on 6.0.x: Angular 22 does not accept 7.x.
- UI: Optimus UI (`@openng/optimus-ui`, MIT) and native HTML with our classes. Never add `primeng` or `@angular/material`. Keep `@angular/cdk`.
- Colours, fonts and sizes come only from `src/styles/tokens.scss`. Risk colours are only for risk, always with the word or an icon.
- Every page has loading, empty and error states, works with a keyboard and at 390 px. Nothing loads from the internet except map tiles.
  See `docs/UI_GUIDE.md`.

## Contracts
- `contracts/ml-api.yaml` (snake_case) and `contracts/backend-api.yaml` (camelCase) are the source of truth.
- Change the contract first, then the code on both sides, in the same slice.
- `ContractTest` compares the backend contract with the running API. Mark what is not built yet with `x-planned: true`.
- Risk rules exist in ml (`rules.py`) and backend (`JavaRuleScorer`). Change both, `docs/RISK_MODEL.md` and
  `contracts/test-vectors/` together. Weights are design choices, not validated.
- The reporting views never contain a position from Open Waters AIS (`LIVE_OTHER`): it may be shown, but not passed on.
- List vessels through the view `v_vessel_latest`. Never read `vessel_position` without a time limit.

## Security
- Secrets only in `.env` (git-ignored). `.env.example` holds names, plus a placeholder
  password for the local database only.
- Treat AIS text, news text, LLM output and user questions as untrusted input.
- LLM-generated SQL runs only in backend: single SELECT, allow-listed views, SELECT-only role,
  read-only transaction, statement timeout, row limit.
- No scraping against site terms. Use official APIs and licensed feeds, and credit them.
- Digitraffic: send the `Digitraffic-User` header (app name only, no personal data) and show in the UI
  "Source: Fintraffic / digitraffic.fi, license CC 4.0 BY" with a link to the licence.
- Open Waters AIS: one token at most, no calls in offline mode or without `OPENWATERS_CONTACT`, all calls through `OpenWatersApi`. Show its credits
  wherever its ships are shown (`open-waters-credit.ts`).

## Startup (keep working in every phase)
- `start.bat`, `start.command` and `start.sh` must take a clean checkout to a healthy stack. `scripts/start.ps1` and
  `start.sh` do the same steps: change both together.
- Every compose service has a healthcheck and publishes its port on 127.0.0.1 only.
- Migrations and demo seed data run through Liquibase when backend starts. The scripts never touch the database.
- Compose v2 only (`docker compose`).

## Workflow
1. Plan first, then small vertical slices. Each slice ships with its tests.
2. Run the verification commands before claiming anything is done. Report failures as they are.
3. End each phase by updating `docs/PROGRESS.md` and `CHANGELOG.md` (Keep a Changelog),
   then make one commit: `phase-N: <summary>`. Do not push unless asked.

## Verification commands
Run a line only once its project exists. Independent lines can run in parallel.
```
npx @redocly/cli lint contracts/*.yaml
cd backend && ./mvnw verify
cd ml && uv run ruff check . && uv run ruff format --check . && uv run pytest
cd web && npm run lint && npm run build && npm test -- --watch=false
```
`scripts/check-all.ps1` and `scripts/check-all.sh` run all of them and a secret scan, in Docker. Change both together.
