# Ship Risk Radar

Live vessel risk scoring: ingest AIS and context signals, score each vessel, stream the results to a map.

The map shows vessels moving live, with ports and chokepoints: simulated by default, or real ones from Digitraffic. It
also works without internet access. Every vessel gets a risk score once a minute, and a
predicted arrival when its destination is known. The arrival model is trained on synthetic voyages.
The dashboard shows ships at risk per port, congestion and delays, and the page "Ask" answers questions in plain language.
See [docs/PROGRESS.md](docs/PROGRESS.md) for status and [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the design.

## Quick start

You need [Docker Desktop](https://www.docker.com/products/docker-desktop/) and about 10 GB of free disk space.

| | Windows | Mac | Linux |
|---|---|---|---|
| Start | double-click `start.bat` | double-click `start.command` | `./start.sh` |
| Stop | `stop.bat` | `./stop.sh` | `./stop.sh` |
| Delete all data, also of Metabase, and start again | `reset.bat` | `./reset.sh` | `./reset.sh` |

The first start downloads images and takes several minutes. When everything is healthy, the browser opens.

| What | Address |
|---|---|
| UI | http://localhost:4200 |
| API docs | http://localhost:8080/swagger-ui.html |
| Backend health | http://localhost:8080/actuator/health |
| ML docs | http://localhost:8000/docs |
| Database | `localhost:5433`, user and password from `.env` |

Running start again is safe: it rebuilds what changed and keeps the data. Everything listens on this computer only.

## Settings

The first start creates `.env` from `.env.example`. Edit `.env` to change ports or add keys, then run start again.

- **Vessel data:** `AIS_PROVIDER` is `simulator` (offline), `replay` or `digitraffic` (live, Finland). Set your team name in
  `DIGITRAFFIC_USER` first. See [docs/DATA_SOURCES.md](docs/DATA_SOURCES.md).
- **Without internet:** `DEMO_MODE=offline` uses the bundled map and recorded risk signals, and contacts nobody. Keep
  `AIS_PROVIDER=simulator` with it.
- **AI texts and free questions** are off (`LLM_PROVIDER=none`): eight known questions and fixed sentences work without them. To use Claude, set
  `LLM_PROVIDER=anthropic` and your `ANTHROPIC_API_KEY`. This costs money and sends data to Anthropic: see
  [docs/SECURITY.md](docs/SECURITY.md).
- **Admin endpoints and training on real voyages** are off until you set `ADMIN_TOKEN` and `ML_READER_PASSWORD`.
- **Power BI, Metabase and CSV files:** see [docs/BI.md](docs/BI.md). The database login for them is off until you set `BI_READER_PASSWORD`.
- **Port already in use:** start names the program that uses it. Stop that program, or change the port in `.env`.
- **Changed `POSTGRES_PASSWORD`:** the database keeps its first password, so run reset. This deletes the data.

## If Docker is not available

The start scripts stop with a clear message and change nothing. You can run the services by hand instead. This needs JDK 25,
Node 24.15 or later in the 24 line, [uv](https://docs.astral.sh/uv/), and PostgreSQL 18 with PostGIS 3.6 on port 5433
with a database and superuser both named `shipradar` (the first migration enables PostGIS).

Run each service in its own terminal, starting from the project folder:

```
cd ml && uv run uvicorn app.main:app --port 8000
```

```
cd backend && POSTGRES_PASSWORD=<your password> ./mvnw spring-boot:run
```

In PowerShell, set `$env:POSTGRES_PASSWORD` first, then run `.\mvnw.cmd spring-boot:run`.

```
cd web && npm ci && npm start
```

Then open http://localhost:4200.

## Tests

```
cd ml && uv run ruff check . && uv run ruff format --check . && uv run pytest
cd backend && ./mvnw verify
cd web && npm test -- --watch=false
npx @redocly/cli lint contracts/*.yaml
```

The backend tests start their own PostGIS container, so they need Docker.
