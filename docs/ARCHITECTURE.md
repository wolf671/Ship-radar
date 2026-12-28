# Architecture

Status: everything described here exists; see
[PROGRESS.md](PROGRESS.md).

## Services

| Service | Tech | Responsibility | Does not |
|---|---|---|---|
| web | Angular 22 | Map, vessel detail, alerts, questions, origin badges | Call ml or providers |
| backend | Spring Boot 4.2 | Ingest, normalise, persist, build features, orchestrate scoring, REST and SSE | Train models |
| ml | FastAPI | Score, detect anomalies, predict ETA, explain, tag news, draft SQL | Touch the database or keep state |
| db | PostgreSQL 18 + PostGIS 3.6 | Positions, vessels, ports, signals, scores, alerts | Accept writes from anything but backend |

## Data flow

```mermaid
flowchart LR
  subgraph Providers
    DT["Digitraffic AIS (live)"]
    OW["Open Waters AIS (live)"]
    CTX["Weather, news and disaster feeds"]
    RP["data/replay files"]
  end

  subgraph Backend["backend :8080"]
    ING["Ingest adapters"]
    FE["Feature builder"]
    SC["Scoring orchestrator"]
    RULE["Local rule scorer"]
    SSE["SSE stream"]
    REST["REST /api/v1"]
  end

  ML["ml :8000 (stateless)"]
  DB[("PostgreSQL + PostGIS :5433")]
  TR["Training scripts"]
  WEB["web :4200"]

  DT --> ING
  OW --> ING
  CTX --> ING
  RP --> ING
  ING -->|"write with data_origin"| DB
  DB --> FE
  FE --> SC
  SC -->|"POST /v1/score/batch"| ML
  SC -.->|"ml down"| RULE
  SC -->|"write scores and alerts"| DB
  SC --> SSE
  DB --> REST
  SSE -->|"text/event-stream"| WEB
  REST -->|"JSON"| WEB
  DB -->|"role ml_reader, SELECT only"| TR
  TR -->|"model artifact"| ML
```

1. **Ingest.** Provider adapters in backend fetch or replay data, validate it, normalise units and stamp `data_origin`.
2. **Persist.** Backend writes the rows. The schema comes from Liquibase only.
3. **Features.** Backend builds a `VesselFeatures` record per vessel from recent positions and signals.
4. **Score.** Backend sends a batch to ml, or uses its own rule scorer if ml is unavailable.
5. **Publish.** Backend stores the score, then emits an SSE event after the transaction commits.
6. **Display.** web loads a snapshot over REST, then applies SSE updates.

### Normalising Digitraffic AIS

Seen in live responses on 2026-12-25 from `meri.digitraffic.fi/api/ais/v1/locations` and `/vessels`:

| Raw field | Handling |
|---|---|
| `draught: 50` | Tenths of a metre, so 5.0 m |
| `eta: 836446` | Packed AIS bits (month, day, hour, minute). No year, so take the one nearest to the message time |
| `destination: "EGDAM"`, `"SE HAH"` | Free text typed by the crew. Best-effort match to a UN/LOCODE, otherwise null |
| `referencePointA` + `referencePointB` | Vessel length in metres |
| `timestampExternal` (locations) | Epoch milliseconds. The field called `timestamp` is only the second of the minute |

AIS "not available" values (sog 102.3, cog 360, heading 511) become null. A report without a position (lat 91, lon 181) is
dropped.

Backend loads the current state over REST once, then receives changes over MQTT. Endpoints, limits and licence:
[DATA_SOURCES.md](DATA_SOURCES.md).

### How ingest works

`com.shipradar.ingest` has one `AisProvider` per source. `AIS_PROVIDER` selects them.

1. A provider converts its format to `PositionReport` and `VesselStatic`, and hands them to an `AisSink`. It never waits:
   when the queue is full, messages are dropped and counted in the log.
2. Every 2 seconds `IngestService` normalises the batch, skips positions already stored (`mmsi`, `ts`), and writes
   positions, vessels, voyages and `data_source_status` in one transaction, with `ingest` as audit actor.
3. After the commit it publishes `PositionsUpdated`, which scoring and streaming will use.

If the database is unavailable, the batch goes back into the queue.

**Open Waters AIS:** `OpenWatersProvider` asks for one part of an area after the other. `OpenWatersApi` is the only class that calls the service, so all
calls share one `CallLimit`. Its positions are stored once per ship and 5 minutes and kept for 72 hours: `JdbcIngestStore.savePerFiveMinutes`.
`OpenWatersParticulars` asks for the details of a ship when a user opens it. `LiveAreas` counts the live ships per area, and the simulator leaves an
area with 10 or more to them. Limits and terms: [DATA_SOURCES.md](DATA_SOURCES.md#open-waters-ais).

**Voyages:** `ingest/destinations.properties` maps destination text to the 13 known ports. Unknown text gives no voyage. A
voyage becomes `ARRIVED` when the vessel is slower than 0.5 knots within 5 km of the port or inside its anchorage, so
waiting at anchor counts as arrived. A vessel already lying in port when first seen gets no voyage, because its arrival
time is unknown. A voyage becomes `UNKNOWN` when the destination changes before arrival.

**Simulator:** speeds and distances are those of real ships. Only the clock of the simulated vessels (`SimClock`) runs
`SIM_SPEEDUP` times faster, which is why they move faster on the map.
- **On the simulated clock:** ETAs, hours to arrival, AIS gaps, the "last 3 and 6 hours" of a vessel, and the implied speed.
- **In real time:** the stored timestamps of positions, scores and arrivals.
- `app_config` keeps the start of the clock (`sim.clock`), so a restart does not set it back. `fn_vessel_time(origin, time)` is the
  same formula in the database, for the views. For all other origins it returns the time unchanged.
- After `SIM_SPEEDUP` changes, the clock continues from the same moment. Older records are then read with the new speed.

Incidents, on the simulated clock: a slowdown to 3 knots near Bab el-Mandeb, three vessels waiting off Nhava Sheva, and a
40-minute AIS gap every 2 hours. The simulator fills in the last 6 real hours at the start, so all of them are visible at once and
a slowdown has a mean speed to compare with. `SimulatedIncidents` adds made-up signals (storm,
cyclone, closure, news) at both places. They are marked `SIMULATED` and count only for simulated vessels.

## Running locally

`docker-compose.yml` runs db, ml, backend and web. All ports are published on 127.0.0.1 only.

- backend waits for a healthy db, and runs the Liquibase migrations at startup.
- backend does not wait for ml, because it must work without it.
- web is nginx. It serves the Angular build and passes `/api/` to backend, so the browser sees one origin and needs no
  CORS. Buffering is off for `/api/v1/stream`. Only the `dev` profile allows `http://localhost:4200` through CORS.
- `/actuator/info` shows the version. All other actuator endpoints are closed.
- `/actuator/health` covers backend and db. ml is reported by `GET /api/v1/system/status` instead, so an ml outage never
  marks backend as unhealthy.

## Risk signals

- **Sources** implement `SignalProvider`: weather, disasters, news and chokepoints. `CongestionService` counts vessels in our own
  data. Endpoints, limits and severity rules: [DATA_SOURCES.md](DATA_SOURCES.md#risk-signals).
- **`SignalPoller`** gives each source its own virtual thread, so a slow one delays nothing else. It stores a run and its
  result in `data_source_status` in one transaction.
- **`SignalHttp`** is the only way out: timeouts, retries, a size limit, and an exception when `DEMO_MODE=offline`.
- **Validity:** a signal counts until `valid_to`. A run that lists every current event ends the ones that are gone. Any run
  ends signals of the other mode, so recorded and live data of one source are never valid together.

## Scoring

`com.shipradar.risk`. The formula, the anomaly rules and their limits: [RISK_MODEL.md](RISK_MODEL.md).

1. `ScoringJob` runs every 60 seconds. `JdbcFeatureBuilder` collects the features of all active vessels with one query. 614 vessels
   with 622,000 positions in 6 hours took about 3 seconds.
2. `MlScoringClient` sends them to ml in groups of 1,000, with the weights from `app_config`. An answer with a wrong vessel, count, level
   or range is refused as a whole.
3. When ml gives no usable answer, `JavaRuleScorer` scores that group.
4. `JdbcRiskStore` stores the scores. `StreamPublisher` finds them within 2 seconds. Scores older than 7 days are deleted every hour.

## REST API and live stream

[backend-api.yaml](../contracts/backend-api.yaml) describes every endpoint. `ContractTest` fails when it differs from the
running API.

- **Vessel reads** go through the view `v_vessel_latest`: one row per vessel with its latest position and score, both at
  most 24 hours old. It uses one index lookup per vessel. `DISTINCT ON` gave the same rows but read the whole day: 650 ms
  instead of 30 ms for 2,000 vessels and 2.4 million positions.
- **Indexes** (`congestionIdx`, `riskIdx`) are the severity of the newest `signal_event` that is valid now.
- **Errors** are problem details from `ApiExceptionHandler`. Unexpected ones are logged and hide their cause.
- **Stream:** `StreamPublisher` collects changed vessels from `PositionsUpdated` and new rows in `risk_score`, and sends
  them every 2 seconds. A vessel raises an alert when its new score is `HIGH` and its previous one was not. web shows a new alert
  on every page for 15 seconds, and the bell in the top bar keeps the list until the page is closed.
- **Clients:** `StreamHub` gives each client its own queue and virtual thread. When 16 events are waiting, that client is
  closed and the others are not affected. A closed browser is noticed at the second write after it left.

A page should open the stream first and then load the snapshot, so it misses nothing in between.

## Web app

- **Look:** Optimus UI with our own tokens, see [UI_GUIDE.md](UI_GUIDE.md). `core/layout` holds the top bar, the dock, the search and the data label,
  `core/theme` the themes, and `shared/ui` the parts that pages share.
- **Vessels:** `VesselStore` asks `/vessels/map` for the ships of the visible area, with half as much room again on every side, and merges them with
  the stream. It loads another area when the map leaves this one or zooms far in, and the same area again when the stream reconnects or a vessel
  appears that has no name yet, at most every 30 seconds. There is no limit on the number of ships.
- **Stream:** `SseService` reconnects after an error, or after 40 seconds without an event (backend sends a heartbeat every
  15), and waits 2 to 30 seconds in between.
- **Map style:** the page starts with the bundled map (Natural Earth land). Unless `DEMO_MODE=offline`, it then asks for
  the OpenFreeMap style, the tile index and one tile, and switches when all arrive within 5 seconds. Both maps get the colours of the theme. It does not try again until the
  page is reloaded.
- **Map data:** only `MapView` talks to MapLibre. It draws vessels at most once per second. The build does not bundle
  MapLibre's worker, so `angular.json` copies it to `/assets`, and nginx serves `.mjs` as JavaScript.
- **Signals:** `SignalStore` loads the valid signals once a minute, at most the 1,000 most severe. The layer switches only filter
  what is loaded. Titles are shown as text, on the map through `setText`.
- **Settings:** `/assets/config.json` holds the style address and the timeout. A deployment can replace that file without a
  new build. If it changes the map provider, the credit in `map-credits.ts` must change too.
- **Selected vessel:** kept in the address, `/?mmsi=999000004`, so a link opens it.

## Why ingest lives in Spring

One writer keeps ownership of the database simple and puts validation, origin stamping and scoring in one transaction
boundary. ml stays stateless and can restart or fail without losing data. See [ADR 0004](adr/0004-ingest-in-spring.md).

## Why SSE

Updates only flow from server to browser. SSE is plain HTTP, and `EventSource` reconnects after a dropped connection. It
gives up after an HTTP error, so `SseService` in web handles that case.
See [ADR 0003](adr/0003-sse.md).

## When ml is down

ml is an enhancement, never a requirement: the map, the stream and the scores keep working without it.

| `scorer` | Set by | Meaning |
|---|---|---|
| `ML` | ml | The rules, with the arrival predicted by the ETA model |
| `RULE` | ml | The rules, without a prediction: no model is loaded, or the vessel is moored or has no known destination |
| `RULE_FALLBACK` | backend | ml timed out, failed or returned an invalid body, so backend used its local rules |

- Calls to ml have 1 second to connect and 3 to answer, and one retry after a timeout or a server error. After 3 failures in a row
  backend stops calling for 30 seconds, then lets one call try. ml gives up after its own timeout, which is shorter.
- With one run per minute, scores come from ml again at the first or second run after it is back.
- A fallback score has the anomaly rules, but not the anomaly model. Its `eta_hours` is the remaining distance at the mean speed.
- The UI shows which scorer was used, and `GET /api/v1/system/status` reports ml as down.
- An explanation is then the main reason of the score, and news keep the keyword tags of backend. Questions return 503 as a `ProblemDetail`.
- When ml runs but the LLM fails, or takes longer than 8 seconds, ml answers with its templates.
- The rules exist twice (Python and Java). Both test suites check the same cases in
  `contracts/test-vectors`.

## Models

ml reads its models from `ml/models` in the image when it starts. The ETA model is the newest folder in `ml/models/eta_lgbm`, or the one
that `ETA_MODEL_VERSION` names. See [RISK_MODEL.md](RISK_MODEL.md#predicted-arrival).

- **Registry:** backend asks ml every 5 minutes which ETA model it uses and records it in `model_registry`. `POST /api/v1/admin/models` records
  one by hand. ml never writes to the database.
- **Admin endpoints** need `Authorization: Bearer <ADMIN_TOKEN>`. They answer 403 while `ADMIN_TOKEN` is empty, which is the default.
- **Training data:** backend writes `eta_sample` once an hour, for live vessels only. The training scripts read it as `ml_reader`, which can
  log in only while `ML_READER_PASSWORD` is set, and can read only the columns that training needs.

## data_origin rules

| Value | Meaning | Badge |
|---|---|---|
| `LIVE_DIGITRAFFIC` | Received live from Digitraffic | none |
| `LIVE_OTHER` | Received live from any other provider, such as Open Waters AIS, weather or news | none |
| `PAID_TRIAL` | Real data from a commercial provider's trial | yes |
| `REPLAY` | Real data recorded earlier and played back | yes |
| `SIMULATED` | Produced by a scenario simulator | yes |
| `SYNTHETIC` | Generated, for example for training or empty states | yes |

1. The column is NOT NULL, has a CHECK constraint and has no default. A writer that forgets it fails.
2. The ingest adapter sets the origin. It never changes afterwards, except in `vessel`, which shows the origin of its
   latest data.
3. A derived record takes the least-real origin among its inputs, in the order of the table above, `SYNTHETIC` being the
   least real. One simulated input is enough to make a score `SIMULATED`. The two live
   values rank equally: a score whose inputs are all live keeps the origin of its vessel position.
4. ml requests carry no origin, because it must not affect a score. Backend matches results by `mmsi` and re-attaches it.
5. A model trained on synthetic data says so in `GET /v1/model/info` (`training_data_origins`).
6. A `LIVE_OTHER` record also stores the provider name in its own column, so the source can be credited and traced.
   In `vessel`, `vessel_position`, `voyage` and `risk_score` that is `position_source`. Tables without such a column (`model_registry`) do not
   allow it. An alert is a change between two rows of `risk_score`, so it has the source of its score.
7. Reference data (`port`, `anchorage`, `chokepoint`, `sea_route`) has a `source` column instead. Operational tables (`app_config`,
   `data_source_status`, `audit_log`) have neither.

## Database

Tables are listed in [SCHEMA.md](SCHEMA.md), and the origin of the seed data in [DATA_SOURCES.md](DATA_SOURCES.md).

- **Audit:** `fn_audit` copies changes to `voyage`, `port`, `chokepoint`, `app_config` and the meaningful fields of `vessel`
  into `audit_log`. Backend sets the actor at the start of each writing transaction. Changes made outside backend are
  logged under the database user.
- **Retention:** `fn_purge_old_positions(hours)` trims `vessel_position`, 48 hours by default. Backend calls it every hour.
- **Read-only roles:** `ml_reader` reads training data. `app_readonly` reads the seven views in the schema `reporting` for `/ask`, and
  `bi_reader` reads the same views for BI tools. Backend switches their logins on. A session can turn `default_transaction_read_only` off, so grant these roles nothing but SELECT.

## Reports

The dashboard reads `/api/v1/reports/*`, which reads the views in the schema `reporting`. BI tools read these views directly: see [BI.md](BI.md).

- **History:** `risk_score` keeps 7 days. Every 10 minutes backend therefore adds the current scores to `risk_daily`, one row per port and day.
- **Origin:** a total has the least-real `data_origin` of its records, and `origin_mix` says how many come from each origin.
- **Delay by chokepoint:** a ship at sea counts for a chokepoint that is still ahead on the nearest shipping lane to its destination, as in the
  score. A voyage that arrived counts when the lane from its origin is known.

## Questions in plain language (`/ask`)

```mermaid
sequenceDiagram
    web->>backend: POST /api/v1/ask {question}
    backend->>ml: POST /v1/ask/sql {question, views, functions}
    Note over ml: one of 8 known questions, or an LLM
    ml-->>backend: {sql, explanation}
    Note over backend: SqlGuard: one SELECT over 6 views
    backend->>db: as app_readonly, read-only, 5 s, 500 rows
    backend->>db: audit_log (also when refused)
    backend-->>web: {sql, columns, rows, dataOrigins, ...}
```

ml never runs the SQL, and backend treats it as untrusted: see [SECURITY.md](SECURITY.md). Backend tells ml the views, their columns and the
allowed functions, so they are defined in one place. The answer names every origin in the views that were read, also for totals.

## Texts from an LLM

`ml/app/llm` has one interface with two clients: Anthropic, and one that never answers. Without a usable answer each caller uses its template.

| Endpoint of ml | Template | Used by backend |
|---|---|---|
| `/v1/explain` | Main reason, and what makes the voyage longer | When a vessel panel opens. Sentences of an LLM are kept 15 minutes per vessel, model and level |
| `/v1/news/tag` | Keywords | After each GDELT run. Tags of an LLM are kept in the payload of the event, so it sees each headline once |
| `/v1/ask/sql` | 8 known questions | `/ask` |

## Security notes

- [SECURITY.md](SECURITY.md) covers the API key, generated SQL and prompt injection.
- No authentication is planned yet. Services should bind to localhost until that changes.
- web and the API share one origin through nginx, so CORS stays off.
- AIS and news text is untrusted. Angular's default escaping stays on, and none of it is treated as instructions to an LLM.
