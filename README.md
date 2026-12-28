# Ship Risk Radar

Shows ships on a live map and gives each one a risk score from 0 to 100, with the reasons. It reads ship positions, weather, disasters, news,
straits and port queues, predicts late arrivals, and answers questions in plain language. It also works without internet.

**A demo project. Not for navigation, and not checked against real accidents or delays.**

![The map with a ship that turned HIGH at Bab el-Mandeb, and the reasons for its score](docs/images/map.jpg)

| Insights | Risk signals |
|---|---|
| ![Key figures, ships at risk by port and late ships](docs/images/dashboard.jpg) | ![List of signals with severity, source and origin](docs/images/signals.jpg) |

The screenshots show the offline demo: every ship named SIM and every incident in them is made up.

## Why it matters

A trading company buys, finances and often hedges a cargo while it is still at sea. A late ship can then mean extra port fees (demurrage), a hedge that
ends before the cargo arrives, cash that comes later, or a missed delivery window. The warning signs exist, but in separate places: ship positions,
weather, news, straits, port queues and the arrival time that the crew enters. Ship Risk Radar joins them for each ship and answers three questions:

| Question | Answer in the app |
|---|---|
| Which ship is in trouble? | A score from 0 to 100, shown as LOW, MEDIUM or HIGH, and an alert when it turns HIGH |
| How late will it be? | A predicted arrival next to the one that the crew reported |
| Why? | One plain sentence, and the points of each of the seven factors |

Problem, rationale, demo script and slides: [docs/HACKATHON_SUBMISSION.md](docs/HACKATHON_SUBMISSION.md).

## Technology

| Part | Built with |
|---|---|
| Web app | Angular 22, TypeScript 6, MapLibre, ECharts, Optimus UI |
| Backend | Java 25, Spring Boot 4.2, Liquibase |
| ML service | Python 3.13, FastAPI, LightGBM, scikit-learn, SHAP |
| Database | PostgreSQL 18, PostGIS 3.6 |
| Running and testing | Docker Compose, JUnit, Testcontainers, pytest, Vitest, OpenAPI contracts, GitHub Actions |

Rules set the score. LightGBM predicts the arrival, and SHAP names the inputs that moved the prediction most.

## Quick start

**Never done this before?** Follow [START_HERE.md](START_HERE.md). It explains every step, from installing Docker to opening the map.

```
git clone https://github.com/wolf671/Ship-radar.git
```

You need [Docker Desktop](https://www.docker.com/products/docker-desktop/) and about 10 GB of free disk space.

| | Windows | Mac | Linux |
|---|---|---|---|
| Start | double-click `start.bat` | double-click `start.command` | `./start.sh` |
| Demo without internet | `start.bat --offline` | `./start.sh --offline` | `./start.sh --offline` |
| Real ships, live | `start.bat --live` | `./start.sh --live` | `./start.sh --live` |
| Stop | `stop.bat` | `./stop.sh` | `./stop.sh` |
| Delete all data, also of Metabase, and start again | `reset.bat` | `./reset.sh` | `./reset.sh` |

The first start downloads images and takes several minutes (5 minutes when we measured it, on a fast connection). Later starts take about a minute. When everything is healthy, the browser opens.
Details of every start are in `logs/`.

- `--offline` tells a story of five minutes: see [docs/DEMO_SCRIPT.md](docs/DEMO_SCRIPT.md). It uses a database of its own, which it empties each
  time, and the images that are already there. So run start once with internet first, and again after a change to the code.
- `--live` shows real ships around Finland. For real ships near India and the main chokepoints too, first set `OPENWATERS_CONTACT` in `.env`: see
  Settings. Simulated ships fill areas where almost no real ship is heard, always with a badge.
- Without an option, `.env` decides. The default is 12 simulated ships with live weather, disasters and news.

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

- **Vessel data:** `AIS_PROVIDER` is `simulator` (offline), `replay`, `digitraffic` (live, Finland) or `openwaters` (live, India and the main
  chokepoints). Set your team name in `DIGITRAFFIC_USER` first. See [docs/DATA_SOURCES.md](docs/DATA_SOURCES.md).
- **Open Waters AIS** is off until you put an email or web address in `OPENWATERS_CONTACT`. It is sent to ais.openwaters.io with every request. A
  token is optional.
- **AI texts and free questions** are off (`LLM_PROVIDER=none`): eight known questions and fixed sentences work without them. To use Claude, set
  `LLM_PROVIDER=anthropic` and your `ANTHROPIC_API_KEY`. This costs money and sends data to Anthropic: see
  [docs/SECURITY.md](docs/SECURITY.md).
- **Admin endpoints and training on real voyages** are off until you set `ADMIN_TOKEN` and `ML_READER_PASSWORD`.
- **Power BI, Metabase and CSV files:** see [docs/BI.md](docs/BI.md). The database login for them is off until you set `BI_READER_PASSWORD`.
- **Port already in use:** start names the program that uses it. Stop that program, or change the port in `.env`.
- **Changed `POSTGRES_PASSWORD`:** the database keeps its first password, so run reset. This deletes the data.

## How it works

```mermaid
flowchart LR
  AIS["Ship positions: live, replayed or simulated"] --> B
  SIG["Weather, disasters, news, straits"] --> B
  B["backend (Spring Boot)"] <--> DB[("PostgreSQL + PostGIS")]
  B <-->|"scores, arrival, texts"| ML["ml (FastAPI, keeps no data)"]
  B -->|"REST and live stream"| W["web (Angular)"]
```

Only backend writes to the database. When ml is down, backend scores with the same rules itself. More: [architecture](docs/ARCHITECTURE.md),
[risk model](docs/RISK_MODEL.md), [security](docs/SECURITY.md), [decisions](docs/adr).

## Data, licences and what is not real

| Data | Source | Licence or terms |
|---|---|---|
| Ship positions and port calls around Finland | Source: [Fintraffic / digitraffic.fi](https://www.digitraffic.fi/en/), license CC 4.0 BY | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) |
| Ship positions near India and the main chokepoints | [Open Waters AIS](https://openwaters.io/ais/), [AISHub](https://www.aishub.net), BarentsWatch (NLOD), volunteers (ODbL) | Free for non-commercial use with this credit. Do not pass the positions on |
| Waves and wind | [Weather data by Open-Meteo.com](https://open-meteo.com/) | CC BY 4.0, free service for non-commercial use only |
| Disasters | [GDACS](https://www.gdacs.org/) | No clear licence found |
| News titles | [The GDELT Project](https://www.gdeltproject.org/) | Free with this credit |
| Ship counts, ports, straits | Source: [International Monetary Fund, PortWatch](https://portwatch.imf.org) | [IMF terms](https://www.imf.org/en/About/copyright-and-terms). Ask before commercial use |
| Online map | [© OpenFreeMap](https://openfreemap.org) [© OpenMapTiles](https://www.openmaptiles.org/) Data from [OpenStreetMap](https://www.openstreetmap.org/copyright) | ODbL for the data of OpenStreetMap |
| Offline map | [Natural Earth](https://www.naturalearthdata.com/) | Public domain |

Details: [docs/DATA_SOURCES.md](docs/DATA_SOURCES.md). Every record says where it comes from, and the app shows a badge for all data that is not live. The
page "About" explains the badges.

This app shows ships heard by free shore receivers. It is not every ship at sea: see the page "Coverage" and [docs/COVERAGE.md](docs/COVERAGE.md).

**Not real:**
- **Simulated:** ships named SIM, with their voyages, delays and queues, and every signal that starts with "[Simulated]".
- **Synthetic:** the voyages that the arrival model learned from, and the headlines that start with "[Demo]" in the offline demo.
- **Recorded, not live:** the other signals of the offline demo, and ships marked REPLAY.

**Limits:**
- The weights of the score are our own choice. Nobody knows how accurate the arrival model is for real ships.
- Live ships come from Finland, and with Open Waters AIS from India and the main chokepoints. Shore receivers do not hear every ship, and only 13 ports
  are known.
- There is no login. Everything listens on this computer only, so keep it there.
- It runs on one computer. We tried it with about 2,500 live ships at once.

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

`scripts\check-all.ps1` (Mac and Linux: `scripts/check-all.sh`) runs everything in Docker: all tests and linters, and a search for secrets in the Git
history. `.github/workflows/check-all.yml` does the same on GitHub.

With the tools installed, each part also runs by itself:

```
cd ml && uv run ruff check . && uv run ruff format --check . && uv run pytest
cd backend && ./mvnw verify
cd web && npm run lint && npm test -- --watch=false && npm run build
npx @redocly/cli lint contracts/*.yaml
```

The backend tests start their own PostGIS container, so they need Docker.

## Project licence

None yet. Until there is one, nobody else may use or copy the code.
