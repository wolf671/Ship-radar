# Progress

## Done

**Real ships near India and the main chokepoints (2026-12-26).** Open Waters AIS is a new source, beside Digitraffic. Details, limits and terms:
[DATA_SOURCES.md](DATA_SOURCES.md#open-waters-ais). First measurement: [COVERAGE.md](COVERAGE.md).

- **Off until you name a contact:** `OPENWATERS_CONTACT` in `.env`. The page "Coverage" says why the source is off. Token optional.
- `start.bat --live` and `DEMO_MODE=live` run Digitraffic, Open Waters and the simulator together.
- One row per ship and 5 minutes, kept for 72 hours. Digitraffic keeps its 48 hours, and training its samples.
- The newest position wins when two providers hear the same ship. Records that Open Waters has from Digitraffic or aisstream.io are dropped.
- Destination, ETA and particulars are fetched when a user opens a ship, then not for 24 hours. **There is no watchlist in this app**, so that part of the
  request is left out.
- The map loads the ships of the visible area only, without a limit on their number. Fleet and search ask backend page by page.
- New page "Coverage" under Insights, credits on the map, "Coverage" and "About".
- Simulated ships stay where fewer than 10 live ships are heard.
- **Positions are not passed on:** they are empty in the reporting views, so in CSV files, BI tools and "Ask" too.

**Checked with a stand-in for Open Waters, 10,000 generated ships, on a laptop:**

| Check | Result |
|---|---|
| All 10,864 ships from `/vessels/map` | 70 to 100 ms, 424 kB compressed |
| Moving and zooming the map | 17 ms per frame, none over 50 ms |
| One scoring run over all ships | about 15 seconds, every 5 minutes |
| Area calls in any 60 seconds, without a token | 11 of 20 |
| HTTP 429 with `Retry-After` | no call until the time had passed, then normal again |
| Opening one ship 3 times | 1 call |
| `DEMO_MODE=offline`, also with `openwaters` in `AIS_PROVIDER` | 0 calls |
| No contact | 0 calls, all pages work |
| `start.bat`, `--live` (without a contact), `--offline` | healthy after 42, 33 and 50 seconds |

**Checked against the real service (2026-12-26, 14:39 UTC, without a token):** `start.bat --live` showed 1,958 ships outside the Baltic within a minute, and 852 from
Digitraffic. India west 177, India east and Sri Lanka 29, Malacca 1,352, Hormuz 342, Suez 49, Aden none. No ship twice, no HTTP 429, one row
per ship and 5 minutes, and no position in the CSV file. Opening a ship took 0.8 seconds the first time.
From 14:43 to 14:46 the internet connection of the test computer failed: Digitraffic and Open Waters were both unreachable. The ships stayed on the map, the health dot
showed the problem, and both sources came back without a restart.
**Unverified:** a run of several hours, the calls with a token, and `start.sh` on Mac and Linux.

- A ship without a score was last heard more than 10 minutes ago. It gets one when it is heard again.
- After a start, simulated ships stay in areas with many live ships for up to 6 minutes, which is an hour on their clock.

**Risks:** receivers go on and off, and Aden had no ship at all when measured. With 2,000 ships heard all the time, 72 hours are about 1.7 million positions, roughly
0.5 GB, and as many scores, roughly 0.8 GB (estimated from the row sizes of the test). To switch the source off, empty `OPENWATERS_CONTACT` and run start again.

Changed files:
- `contracts/backend-api.yaml` (0.8.0), `db/changelog/changes/0024-open-waters.sql` (new) and `db.changelog-master.yaml`, `application.yaml`
- `backend/` `ingest`: `api/` `CoverageController`, `CoverageArea`, `CoverageSource` (new), `application/` `CoverageQueries`, `LiveAreas` (new), `IngestProperties`, `IngestService`,
  `PositionPurge`, `domain/` `Area` (new), `AisEta`, `AisNormalizer`, `PositionReport`, `VesselStatic`, `infrastructure/` `CallLimit`, `OpenWatersApi`, `OpenWatersMessages`,
  `OpenWatersParticulars`, `OpenWatersProvider`, `JdbcCoverageQueries` (new), `JdbcIngestStore`, `SimulatorProvider`
- `backend/` others: `port/JdbcPortQueries`, `report/JdbcReportQueries`, `risk/` `JdbcFeatureBuilder`, `JdbcRiskStore`, `system/SystemProperties`, `vessel/` `MapVessel`,
  `VesselDetails`, `VesselParticulars` (new), `Position`, `VesselController`, `VesselFilter`, `VesselQueries`, `JdbcVesselQueries`
- `backend/` tests: `AreaTest`, `CallLimitTest`, `OpenWatersTest`, `LiveAreasTest`, `openwaters/vessels.json` (new) and 10 changed ones
- `web/src/app/`: `app.routes`, `core/api/` `area` (new), `api-client`, `models`, `vessel-store`, `core/layout/` `alert-store`, `command-palette`, `data-origin-pill`, `pages`, `search`,
  `features/` `coverage/` (new), `about/`, `map/` `filter-bar`, `map-credits`, `map-page`, `map-view`, `regions`, `vessel-voyage`, `vessels/`, `shared/` `signals`, `ui/`
  `open-waters-credit` (new), `signal-credits`, and the tests of these
- `scripts/` `measure-coverage.py` (new), `start.ps1`, `README.md`, and `start.sh`, `docker-compose.yml`, `.env.example`, `web/nginx.conf`
- `docs/`: `COVERAGE` (new), `ARCHITECTURE`, `BI`, `DATA_SOURCES`, `DEMO_SCRIPT`, `PROGRESS`, `SCHEMA`, `SECURITY`. Also `README.md`, `CLAUDE.md`, `CHANGELOG.md`

**New look: a dark control room (2026-12-26).** The interface only: no change to the API or the database. Tokens, components and rules: [UI_GUIDE.md](UI_GUIDE.md).
Screenshots: [screenshots](screenshots).

- The map fills the page. Over it float the top bar, filters with a count, a dock for the layers, and a drawer for the ship with four tabs.
- A label in the top bar, "DEMO: some ships are simulated", replaces the orange strip. It stays on every page while such ships are on screen.
- Search with Ctrl+K, a bell with alerts, one health dot with details, and a light theme.
- Fleet, Ports, Risk, Signals, Insights, Ask and About use the same cards and tables, with loading, empty and error states. All addresses stayed the same.
- Optimus UI replaces Angular Material, which is gone from `package.json`. The font and the icons come with the app.
- On a phone the origin badge is now among the first columns of every list, so it is visible without scrolling sideways.
- **Checked in the offline demo:** 7 pages, dark and light, at 1440 and 390 px: no text below a contrast of 4.5 to 1, no page wider than the screen, no request to
  another host. Keyboard: menus, dock, search, filters, tables and the port list.
- **Choice:** tables, selects and inputs are plain HTML with our classes, not Optimus components. That keeps them small and usable on a phone.
- The first download is 640 kB (155 kB compressed). That is over the warning limit of 500 kB, as before, and below the error limit of 1 MB.

Changed files:
- `web/`: `package.json`, `package-lock.json`, `angular.json`, `public/assets/config.json`, `public/assets/icons/` (new), `src/styles.scss`, `src/styles/` (new)
- `web/src/app/`: `app.config`, `app.routes`, `app` (html, scss, ts, spec), `testing/fakes`
- `web/src/app/core/`: `layout/` and `theme/` (new), `api/` `api-client`, `signal-store`, `vessel-store`, `config/app-config`, `interceptors/error-interceptor`,
  `sse/sse-service`
- `web/src/app/shared/`: `echarts` (moved from the dashboard), `toggle`, `ui/` `bar-popover`, `error-state`, `pager` (new), `risk-colors`, `signals`, `ui/` `empty-state`,
  `loading`, `risk-badge`, `status-dot`
- `web/src/app/features/`: every page. New: `map/` `icons`, `vessel-drawer`, `vessel-overview`, `vessel-why`, `vessel-voyage`, `vessel-history`, `vessel-etas`, `voyage`,
  `dashboard/system-health`, `risk/top-risk`, `load-states.spec`. Removed: `map/vessel-panel`, `map/layer-toggles`
- `docs/`: `UI_GUIDE` and `screenshots/` (new), `ARCHITECTURE`, `DATA_SOURCES`, `DEMO_SCRIPT`, `PROGRESS`, `images/`. Also `README.md`, `CLAUDE.md`, `CHANGELOG.md`

**Real distances and a simulated clock (2026-12-26).** The vessel panel said "312 nm left to sail" for a ship 3,121 nm from Colombo.

- **Cause:** the simulator let ships cover `SIM_SPEEDUP` times the distance their speed allows and gave their ETAs in real time. To make both fit,
  `JdbcFeatureBuilder` divided every distance of simulated vessels by `SIM_SPEEDUP`. ml and `make_synthetic.py` were correct: they use real nautical miles.
- **Second fault, also for live ships:** the distance mixed two different points of the lane, so it could be below the straight line. 6 of 22
  live ships were affected, by up to 6.6 nm. The distance is now unknown when it is impossible.
- Now `remaining_nm` is always real nautical miles along the sea route and `sog` the real speed. Only the clock of simulated vessels runs faster: `SimClock`, and
  `fn_vessel_time()` for the views. See "Simulator" in [ARCHITECTURE.md](ARCHITECTURE.md) and "Remaining distance" in [RISK_MODEL.md](RISK_MODEL.md).
- Panel: "Distance left" or "Distance unknown", the simulated date with "Simulated clock, 10x speed", and the new note about the model.
- Port of Suez, because SIM CEYLON EXPRESS goes there next and had no known destination. 13 ports now.
- Migration 0023 empties the reported ETAs and predicted hours of simulated ships from before, because they were on the old clock. Live data is not touched:
  tested on a copy of a database with 85,000 live scores, with equal checksums before and after.
- New tests: `SimClockTest` compares Java and SQL. `DistanceSanityTest` checks every demo voyage, the demo story, and recorded real ships.
- ETA model trained again: `20261226-1049`. **The errors are the same as before**, because the training data never had the fault. The version no longer ends in a Git hash.

Offline demo, first minutes. Great circle and distance left in nm, speed in knots, hours on the simulated clock:

| Ship | Position | Destination | Great circle | Distance left | Speed | Distance / speed | Reported hours left | Predicted hours left |
|---|---|---|---|---|---|---|---|---|
| SIM ARABIAN STAR | 17.07, 56.16 | OMSLL | 124 | 181 | 16.6 | 11 | 11 | 13 |
| SIM KUTCH TRADER | 23.08, 68.07 | INMUN | 88 | 105 | 16.3 | 6 | 6 | 10 |
| SIM BENGAL CARRIER | 2.34, 101.61 | INMAA | 1421 | 1458 | 12.2 | 119 | 118 | 119 |
| SIM CEYLON EXPRESS | 12.30, 56.35 | EGSUZ | 1697 | 1992 | 14.2 | 140 | 137 | 147 |
| SIM NORDIC LIGHT (slowed down by the story) | 12.96, 43.10 | LKCMB | 2200 | 2260 | 3.1 | 729 | 148 | 161 |
| SIM BALTIC TIMBER | 6.89, 79.49 | LKCMB | 21 | 24 | 16.3 | 2 | 1 | 4 |
| SIM GULF OF FINLAND | 18.87, 72.74 | INNSA | 12 | 14 | 13.8 | 1 | 0 | 3 |
| SIM ARCHIPELAGO | 18.86, 72.75 | INNSA | 11 | 14 | 12.9 | 1 | 0 | 3 |
| SIM BOTHNIA PAPER | 18.91, 72.79 | INNSA | 8 | 8 | 14.7 | 1 | 0 | 3 |
| SIM STRAITS PIONEER | 11.83, 83.41 | SGSIN | 1365 | 1413 | 15.6 | 91 | 90 | 100 |
| SIM HORMUZ SPIRIT | 25.15, 59.51 | AEJEA | 241 | 337 | 15.6 | 22 | 21 | 31 |
| SIM DHOFAR WIND | 16.29, 54.40 | INNSA | 1072 | 1159 | 17.0 | 68 | 69 | 79 |

Changed files:
- `backend/src/main/java/com/shipradar/`: `ingest/domain/SimClock` (new), `ingest/domain/VoyageState`, `ingest/application/IngestProperties`,
  `ingest/infrastructure/` `IngestConfiguration`, `JdbcIngestStore`, `Simulation`, `SimulatorProvider`, `risk/application/` `FeatureBuilder`, `RiskStore`,
  `ScoringJob`, `risk/infrastructure/` `JdbcFeatureBuilder`, `JdbcRiskStore`, `RiskScoreEntity`, `vessel/api/SimulatedClock` (new), `vessel/api/VesselDetail`,
  `vessel/infrastructure/JdbcVesselQueries`
- `backend/src/main/resources/`: `db/changelog/changes/0023-simulated-clock.sql` (new), `db/changelog/db.changelog-master.yaml`, `ingest/destinations.properties`
- `backend/src/test/java/com/shipradar/`: `SimClockTest` and `DistanceSanityTest` (new), `MigrationTest`, `AskServiceTest`, `ControllersTest`,
  `LanguageControllersTest`, `SimulationTest`, `AnchorageRepositoryTest`, `JdbcPortQueriesTest`, `ReportsTest`, `JdbcFeatureBuilderTest`, `SignalPollerTest`,
  `ExplanationServiceTest`, `JdbcVesselQueriesTest`
- `contracts/`: `backend-api.yaml`, `ml-api.yaml` (descriptions only)
- `ml/`: `training/train_eta.py`, `tests/test_eta.py`, `models/eta_lgbm/20261226-1049/` (new), `models/eta_lgbm/20261225-1535-6db33e0/` (removed)
- `web/src/app/`: `core/api/models.ts`, `features/map/vessel-panel` (html, ts, scss, spec), `features/dashboard/dashboard-page` (html, ts, spec),
  `features/about/about-page.html`
- `docs/`: `ARCHITECTURE`, `BI`, `DATA_SOURCES`, `DEMO_SCRIPT`, `PROGRESS`, `RISK_MODEL`, `SCHEMA`. Also `README.md`, `CHANGELOG.md`, `.env.example`,
  `scripts/check-all.yml`

**Version 1.0.0. Phase 11: hardening and demo (2026-12-26).** An offline demo with a script, better start scripts, one command for all checks. See
[DEMO_SCRIPT.md](DEMO_SCRIPT.md).

**Not verified: the demo with Wi-Fi really switched off.** It ran in containers without any network route out, but this computer stayed online. To
check: run start once, switch Wi-Fi off, run `start.bat --offline`, and watch the map for six minutes.

- Offline demo: slowdown at minute 1 (LOW to HIGH, 74), queue at Nhava Sheva at minute 3 (congestion 100%), cyclone near Colombo at minute 5. Signals
  and scores are calculated again right after each event.
- Start times, measured here: first start of a fresh copy with nothing cached 238 s, plus 60 s for the database
  image, measured on its own because it was already here. Second start 37 s, after stop 69 s, `--offline` 35 to 43 s.
- Start scripts: `--offline`, `--live`, colours, logs. Each error message was provoked: unknown option, Docker missing, daemon off (`start.sh` only),
  port busy, disk full, download failed, build failed.
- Security: no secret in 12 commits or the files. Tests now fix what actuator shows, CORS and the rights of the three read-only roles.
- Speed with 874 live ships, 265,000 positions and 36,000 scores, in ms: live positions 3, new scores 2, ship list 6, track 1, scoring 1,815.
  Scoring spent 1,500 of that on JIT compilation, which is now off: about 0.3 seconds, once a minute.
- Old data: a position of 49 hours and a score of 8 days ago were deleted by the running jobs. The stream sends only ships that changed.
- Every page was checked for badges in the offline demo.

Differences from the phase brief:
- The cyclone is not called a GDACS alert, because it is made up. It is marked "[Simulated]" like the other incidents.
- `--offline` starts the images that exist, because a new build can need internet. It has its own database, emptied at every start.
- check-all runs in Docker, so that nothing else must be installed.

**Predicted against actual arrivals (2026-12-26).** A check of the arrival model on the dashboard. See "Predicted arrival" in [RISK_MODEL.md](RISK_MODEL.md).

**Not verified: a real arrival.** No live ship with a prediction has arrived here yet, so "Real ships" is empty. The live path is only tested with
made-up port calls. To check: set `AIS_PROVIDER=digitraffic`, run start, and leave it running until ships have arrived in a Finnish port.

- Database: view `v_eta_accuracy`. Also readable by "Ask", CSV and BI tools. Backend: `/api/v1/reports/eta-accuracy`. Web: a section on the dashboard.
- First result, simulated ships only: 3 hours before arrival the model was 7 hours too late on average (6 arrivals), the crew's ETA exact. The
  simulator has no queues or storms that slow ships down, and the training voyages do. This is not the accuracy for real ships.

**Phase 10: BI views and dashboard (2026-12-26).** Reports for the dashboard, CSV files and BI tools, all from the same views. See [BI.md](BI.md).

**Not verified: Power BI Desktop.** It was not available here. The login it needs, `bi_reader`, works with `psql` through `localhost:5433` and with
Metabase. To check: follow "Power BI Desktop" in [BI.md](BI.md).

- Database: new columns in four `reporting` views, `v_score_history_daily`, table `risk_daily`, role `bi_reader`. The rollback restores the old views.
- Backend: `/api/v1/reports/*` with summary, ports at risk, late ships, congestion trend, delay by route, score history and CSV files.
- Web: dashboard with key figures and charts. A port leads to its late ships, a ship to its panel on the map. Each chart has a table and a CSV link.
- Metabase in the Compose profile `bi`, off by default. stop and reset cover it.
- Tests: views and CSV on a real PostGIS, rollback to the old views, refused names and formulas, what `bi_reader` may not do, and the drill-down
  with real charts.
- Checked on two temporary stacks: offline (12 simulated ships) and live from Digitraffic (786 ships). All six views returned rows on both. Dashboard in
  light, dark and phone width. Also the migration of an existing database with the start script, and the eight questions of "Ask" after it.

Differences from the phase brief:
- The views replace those of phase 9 with the column names of the brief, and "Ask" uses the new names.
- Two more endpoints: `/summary` for the key figures and `/late-ships` for the drill-down.
- `v_score_history_daily` needs its own table, because scores are deleted after 7 days. It has no days from before this phase.
- `median_wait_hours` is empty: nothing calculates it yet.
- Waiting ships and PortWatch calls are two charts, because their scales differ.

**Phase 9: LLM and safe questions (2026-12-26).** Questions in plain language, one-sentence explanations and better news tags. All of it also
works with `LLM_PROVIDER=none`. See [SECURITY.md](SECURITY.md) and "Questions in plain language" in [ARCHITECTURE.md](ARCHITECTURE.md).

**Not verified: the features with a real key.** `ANTHROPIC_API_KEY` was empty, so Claude itself has never answered here. The tests run the real SDK
against made-up answers. To check: set the key and `LLM_PROVIDER=anthropic`, run start, open a MEDIUM or HIGH vessel ("Written by AI" appears), and
ask a question that is not suggested.

- ml: `/v1/explain`, `/v1/news/tag` and `/v1/ask/sql`, with templates for every failure of the LLM.
- Backend: `SqlGuard`, five `reporting` views, the login `app_readonly`, `POST /api/v1/ask`, `GET /api/v1/vessels/{mmsi}/explanation`, news tagging.
- Web: page "Ask" with suggestions, table, bar chart and SQL, and the sentence in the vessel panel.
- Tests: over 100 dangerous queries refused by `SqlGuard`, 26 statements refused by the database itself, 7 answers of an LLM that follows an injected
  headline, and 9 kinds of LLM failure.
- Checked in the running app without a key: migration of an existing database, all 8 questions, a refused question, the log, the panel, and an outage
  of ml (questions 503, explanations from the main reason).
- Checked on a new database with `DEMO_MODE=offline`: ml tags the recorded headlines.

Differences from the phase brief:
- No `temperature`: the model refuses it. Thinking is off, and answers must fit a schema.
- `max_tokens` is 200 for explanations, 600 for SQL and 1,500 for up to 10 headlines, which do not fit in 200.
- The 15 minute cache is in backend, because ml keeps no state. It holds only sentences of an LLM.
- The LLM has 8 seconds, ml 10 and backend 12, so that a template still arrives in time.
- Functions are allowed by a list instead of refused by one. UNION is refused completely.
- `app_readonly` logs in by itself with a random password. The explanation of a LOW score never uses an LLM.
- The five views are in the schema `reporting`, also `v_vessel_latest`, which has fewer columns there than the one in `public`.

**Phase 8: ETA model and SHAP reasons (2026-12-25).** ml predicts when a vessel arrives, says why, and the delay counts in the score. See
[RISK_MODEL.md](RISK_MODEL.md#predicted-arrival).

**The model is trained on synthetic voyages. The table shows that the training works. It is not an accuracy for real ships.** There were 0 usable
real arrivals, and 300 are needed. Mean absolute error / error that 90% stay below, in hours, for 530 test voyages that arrived after all training
voyages (model `20261225-1535-6db33e0`, since replaced by `20261226-1049` with the same errors):

| Test samples | n | Model | Distance / mean speed | Reported ETA |
|---|---|---|---|---|
| all | 4240 | 5.6 / 14.5 | 8.9 / 18.8 | 8.8 / 20.8 |
| 0-50 nm | 872 | 2.8 / 7.2 | 4.4 / 10.2 | 6.2 / 14.3 |
| 50-200 nm | 1011 | 1.8 / 4.5 | 4.1 / 9.5 | 5.6 / 10.6 |
| 200-1000 nm | 951 | 2.6 / 6.5 | 5.0 / 9.6 | 5.6 / 10.8 |
| over 1000 nm | 1406 | 12.2 / 26.3 | 17.8 / 31.1 | 14.9 / 31.6 |
| with a reported ETA | 4037 | 5.5 / 14.4 | 9.0 / 18.7 | 8.8 / 20.8 |

- ml: LightGBM model with model card, three reasons per prediction, `ETA_MODEL_VERSION` to pin one.
- Backend: seventh component `predicted_delay`, `POST /api/v1/admin/models`, model registry, hourly training data of live vessels.
- Web: predicted next to reported ETA, the delay in words, the reasons, and a note that the model is trained on synthetic data.
- Checked in the running app: the migration of an existing database, the model in `model_registry`, the vessel panel, and an outage of ml
  (`RULE_FALLBACK` after 6 seconds, `ML` again 58 seconds after the restart).

Differences from the phase brief:
- The score stays the weighted sum. `scorer` is `ML` only for vessels with a prediction of the model. Moored vessels and vessels without a known
  destination keep `RULE`.
- Reasons come from LightGBM's own SHAP values, which are faster. A test compares them with `shap.TreeExplainer`.
- Without the model, the delay is estimated from distance and mean speed, also in backend's fallback. Fallback scores can therefore differ.
- An ETA that passed more than 24 hours ago gives no delay.
- Backend also records the model that ml uses by itself, because the admin endpoint is off without `ADMIN_TOKEN`.
- The slow simulated vessel reports an ETA from before its problems: normal speed, minus 8 hours that it lost already.
- The remaining distance of simulated vessels was divided by `SIM_SPEEDUP`. This was a fault, see "Real distances" above.
- `voyage.predicted_eta` stays empty. The API computes it from the latest score, because an update every minute would fill `audit_log`.

**Phase 7: scoring and fallback (2026-12-25).** Every active vessel gets a score, a reason and a level once a minute. See
[RISK_MODEL.md](RISK_MODEL.md) and "Scoring" in [ARCHITECTURE.md](ARCHITECTURE.md). **The weights are design choices, not validated.**
- ml: scores and anomaly rules for up to 1,000 vessels per request, an IsolationForest trained on recorded live positions, model info.
- Backend: features from one query, one retry, circuit breaker, the same rules in Java, weights from `app_config`, scores kept 7 days.
- Web: what adds to the score, unusual behaviour, and who scored it.
- Python and Java pass the same 33 shared cases.
- Checked in the running app: with ml stopped, scores continued as `RULE_FALLBACK`, and the open vessel panel changed by
  itself. After a restart ml scored again within 14 seconds.
- Checked on a new database: the slow vessel at Bab el-Mandeb reached 75 (HIGH) and raised an alert on the stream, the queue at Nhava Sheva
  51 or 52 (MEDIUM).

Differences from the phase brief:
- ml says `RULE`, because the formula is a set of rules. `ML` is reserved for a trained risk model. After an outage `RULE` comes back.
- With live signals only, the simulated incidents reach about 50. The simulator therefore also makes up a storm, a cyclone, a closure and
  news, marked `SIMULATED`. They count only for simulated vessels.
- `speed_drop` is 0 at anchor, moored and within 20 nm of the destination. Otherwise every arrival would look like a problem.
- Forest fires and droughts do not count: 126 of 188 current disasters, and none concerns ships.
- Loitering also needs a mean speed of 0.5 knots. Without it, moored ships that still report "under way" are flagged.
- Distances of simulated vessels were divided by `SIM_SPEEDUP`. This was a fault, see "Real distances" above.
- `/score/batch` also returns the anomalies, so backend makes one call. `/anomaly/batch` exists too. Anomalies never change the score.
- The slow simulated vessel now changes speed every hour instead of 1.5 and 2.5 hours, and the simulator starts with 6 hours of history.

**Phase 6: risk signals (2026-12-25).** Weather, disasters, news, chokepoints and port congestion are collected and shown. See
[DATA_SOURCES.md](DATA_SOURCES.md#risk-signals) and "Risk signals" in [ARCHITECTURE.md](ARCHITECTURE.md).
- Signals page, signal layers on the map, "as of" dates, and the state of every source on the dashboard.
- Tests: parsers on the fixtures, and timeout, retry, refusal and offline tests with WireMock for the four outside sources.
- Checked offline in a container network without internet: all 5 types present, no error. Checked online: weather, disasters and chokepoints
  arrive live. GDELT refused 4 of 5 requests in 25 minutes, and the fifth had no articles. A real GDELT answer saved earlier
  that day was read and stored correctly.

Differences from the phase brief:
- `CHOKEPOINT` also compares with the same weeks of last year. With the brief's formula, Hormuz would score 0.
- GDELT has a 30 second timeout, and sends one query every 5 minutes instead of six in a row. Refusals are not retried.
- Open-Meteo is asked for at most 150 cells. Cells with a port use the port's position, or they often have no waves.
- GDACS is read page by page. Without that, only 100 of about 400 events arrive.
- `port_congestion_daily` has one row per source, so simulated counts and real port calls never share an origin.
- The package is `com.shipradar.signal`, which existed already, not `signals`.

**Phase 5: Angular shell and live map (2026-12-25).** http://localhost:4200 opens a live map. See "Web app" in
[ARCHITECTURE.md](ARCHITECTURE.md).
- Map with vessels, ports, chokepoints, filters and a vessel panel. Pages for vessels, ports, risk and service status.
- Checked in a browser: 12 simulated vessels moving every 4 seconds, 823 live Digitraffic vessels, a restart of backend
  while the page was open, and phone size.
- Checked without network: with every address except localhost blocked in the browser, with a map server that never
  answers (bundled map after 5.0 seconds), and with `DEMO_MODE=offline` (no outside request).

Differences from the phase brief:
- `DEMO_MODE=auto` is new and the default. With `offline` as the default, the online map would never have appeared.
- The region chips are buttons that move the map. They hide nothing.
- Badges also for `SYNTHETIC` and `PAID_TRIAL`, a credit for IMF PortWatch, and the demo banner also for `SYNTHETIC`.
- Chokepoint circles have a fixed size, because the API has no radius.

**Phase 4: REST API and live stream (2026-12-25).** The data can be read over HTTP. See
[ARCHITECTURE.md](ARCHITECTURE.md) and the [contract](../contracts/backend-api.yaml).
- Vessels with track and scores, ports with waiting vessels and congestion, chokepoints, top risk, signals, system status.
- `GET /api/v1/stream/vessels`: positions every 2 seconds, alerts, heartbeat. At most 50 clients.
- `GET /vessels?limit=2000` with 2,000 vessels, 600,000 positions and 200,000 scores: 91 ms median, 128 ms at most.
- Fixed from phase 3: outside Docker, backend did not start with the default `data-dir`.

Differences from the phase brief:
- `v_vessel_latest` uses lateral lookups instead of `DISTINCT ON`, which took about 650 ms.
- The contract is written by hand and a test compares it with `/v3/api-docs`, so planned endpoints stay in it.
- The JSON field is `dataOrigin` everywhere, also in stream events. The filter is `origin`.
- The track is a GeoJSON `Feature` with times and speeds, at most one point per minute and 48 hours.
- `ingestMode` left the contract: `providers` says the same and covers the simulator.

**Phase 3: AIS ingest (2026-12-25).** Backend fills the database with positions, vessels, voyages and port calls.
- Providers: simulator (default, works offline), replay, Digitraffic (MQTT and REST) and a Datalastic placeholder.
- Normalisation, batches every 2 seconds, voyage tracking, provider status and an hourly purge. See
  [ARCHITECTURE.md](ARCHITECTURE.md) and [DATA_SOURCES.md](DATA_SOURCES.md).
- Checked live: 825 vessels and 130 port calls within 2 minutes, and a reconnect after the network was cut.

Differences from the phase brief:
- The ETA year is the one nearest to the message time, not the next occurrence. Reason in DATA_SOURCES.md.
- `sog` 102.2 also becomes null. `VesselStatic` has a width.
- The AIS gap lasts 40 real minutes. The simulator fills in recent history when it starts.
- Replay gives messages current timestamps, and cannot run together with Digitraffic.
- Port calls run only with Digitraffic, and names of ship masters are not stored.

**Phase 2: schema, Liquibase, audit, seed (2026-12-25).** The database is ready. No endpoint uses it yet.
- 14 tables, listed in [SCHEMA.md](SCHEMA.md), which `scripts/schema-doc.sh` generates.
- `audit_log` records who changed what. `Actor.runAs(name, ...)` sets the name, `system` by default.
- Demo seed: 12 ports, 6 chokepoints, 12 approximate anchorages, 12 simulated vessels and the risk weights.
  Sources and terms: [DATA_SOURCES.md](DATA_SOURCES.md).
- JPA entities and repositories for every table except `audit_log`.
- Contract: `Port` and `Chokepoint` have a `source`. Their `dataOrigin` now describes the index and may be null.

Differences from the phase brief:
- `port_call`, `signal_event` and `port_congestion_daily` also have `data_origin`. Reference tables have `source`.
- `LIVE_OTHER` is allowed only in tables with a provider column.
- `risk_score` and `audit_log` have no `created_at` or `updated_at`, because their rows never change.
- `001-postgis.sql` was already applied, so the new files start at `0001-extensions.sql` beside it.
- The actor is set with `set_config(..., true)`. `SET LOCAL app.user` is a syntax error in PostgreSQL.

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

1. Run the demo once with Wi-Fi switched off, on the computer that will be used.
2. Choose a project licence, and push to GitHub so that the workflow runs.
3. Try the LLM features with a real key, and `bi_reader` in Power BI Desktop.
4. Train the ETA model on real arrivals, after about 10 days with `AIS_PROVIDER=digitraffic`.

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
| scikit-learn, joblib | `ml/uv.lock` | 1.10.0, 1.6.x | The saved anomaly model needs the scikit-learn version it was made with |
| anthropic (Python SDK) | `ml/uv.lock` | 2.25.0 (2026-12-25) | Model `claude-haiku-5-5`, checked in Anthropic's model list. No `temperature` |
| JSqlParser | 5.4 | 5.4 (2026-12-25) | Apache 2.0 or LGPL 2.1 |
| LightGBM | `ml/uv.lock` | 4.7.0 | Needs `libgomp1` in the image |
| shap, psycopg | `ml/uv.lock` | 0.54.1, 3.3.x | Only for tests and training, not in the ml image |
| uv | 0.14.0 | 0.14.0 | Pinned in `ml/Dockerfile` |
| Angular | 22.3.x, `web/package-lock.json` | core 22.3.4, cli 22.3.2, cdk 22.3.5 | Optimus UI needs the cdk |
| Optimus UI and its themes | 2.2.x, `web/package-lock.json` | 2.2.3 (2026-12-26) | MIT, fork of PrimeNG 21. `primeng` 22 needs a licence key, 21 does not support Angular 22 |
| @openng/icons | 1.x, `web/package-lock.json` | 1.0.0 (2026-12-26) | Icon font, part of the app |
| Inter Variable, `@fontsource-variable/inter` | 5.3.x, `web/package-lock.json` | 5.3.2 (2026-12-26) | OFL-1.1, part of the app |
| TypeScript | 6.0.x | 6.0.3 in range, 7.1.2 overall | Angular 22 needs `>=6.0 <6.1` |
| Vitest | 5.x | 5.1.2 | Angular accepts 4.0.8+ or 5 |
| MapLibre GL JS | 6.x, `web/package-lock.json` | 6.23.1 | BSD-3-Clause. ES modules only, needs WebGL 2 |
| ECharts, ngx-echarts | `web/package-lock.json` | 6.1.0, 22.0.0 | Apache-2.0, MIT. ngx-echarts needs Angular 22 and ECharts 5 or later |
| ESLint, angular-eslint | `web/package-lock.json` | 10.17.0, 22.9.0 | Only for `npm run lint` |
| gitleaks | v8.30.1 | v8.30.1 | MIT. Only in check-all |
| Metabase (optional) | v0.66.3.4 | v0.66.3.4 | Open source edition, AGPL. 866 MB download |
| Node | 24.15 or later in the 24 line | 24.24.0 | Angular CLI needs `^22.22.3`, `^24.15.0` or `>=26` |
| WireMock (tests) | 3.13.3 standalone | 3.13.3, 4.0.0 is still a beta | |
| Eclipse Paho MQTT v3 | 1.2.5 | 1.2.5 (2020) | No newer release. Works on Java 25. HiveMQ client 1.4.2 is the alternative |
| searoute | `ml/uv.lock` | 1.7.1 | Only for the route scripts, not in the ml image |
| PostgreSQL | 18 | 18.7 | The pinned image ships 18.6. PostgreSQL 19 is out |
| PostGIS | 3.6 | 3.6.5 | The pinned image ships 3.6.4. PostGIS 3.7 is out |

Sources: Maven Central, npm, PyPI, nodejs.org, postgresql.org, download.osgeo.org, the Adoptium API, GitHub releases, the
Docker Hub registry, docs.spring.io. Python versions came from endoflife.date.

## Known issues

**This machine:**
- [ ] Drive C: has about 37 GB free. Docker stopped working when it ran out earlier.
- Java 21, Node 24.13.0 and no `uv` are fine for Docker, but too old or missing for running the services by hand.

**Not tested:**
- [ ] Power BI Desktop with `bi_reader`, and `reset` with Metabase running. The command that reset uses was tested on a temporary stack.
- [ ] Explanations, news tags and SQL from the real Claude, and what they cost.
- [ ] The GitHub workflow: there is no remote repository yet.
- [ ] Starting Docker Desktop from `start.bat` when it is off: tested in phase 1, not again.
- [ ] The scripts on a real Mac, including the arm64 database image, and on Linux. `start.sh`, `stop.sh`, `reset.sh` and
  `start.command` were run in Git Bash on Windows only.
- [ ] The manual (no Docker) steps in the README.
- [ ] Waiting out the full 300 second health timeout. The faster path, a container that exits, was tested.
- [ ] A live GDELT headline in the running app: none had arrived by the end of phase 6.
- [ ] Signal polling for longer than an hour.
- [ ] Accuracy of the ETA model on real ships.
- [ ] Collecting and training with real arrivals from start to end: only tested with made-up rows.
- [ ] `RECORD_REPLAY=true` on Linux: the container user may not be allowed to write to `data/replay`.
- [ ] Digitraffic for longer than a few minutes, including the size of the database after 48 hours.

- [ ] The web app in a browser other than the Chromium based one built into the development tool, and with a screen reader.
- [ ] Whether the scores say anything about real delays or incidents. There is no data to compare them with yet.
- [ ] Scoring for more than 1,000 vessels, and for longer than an hour.

**Open decisions:**
- [ ] Validate the weights and the LOW / MEDIUM / HIGH thresholds, or keep them as design choices.
- [ ] Whether IMF PortWatch has terms of its own. Check before any commercial use.
- [ ] GDACS has no clear licence, and the free Open-Meteo API is for non-commercial use only. Settle both before any commercial use.
- [ ] Whether to switch the LLM on. It is off by default, costs money and sends data to Anthropic.
- [ ] How long `audit_log` keeps questions. Nothing deletes them.
- [ ] Project licence.

**Watch out for:**
- The clock of simulated ships runs on while the app is off, 10 days a day. Run reset, or `--offline`, to set it back to today.
- In the offline demo the slow ship goes back to MEDIUM after about 20 minutes. See [DEMO_SCRIPT.md](DEMO_SCRIPT.md).
- 31 training samples of live ships from 2026-12-26 were stored before the distance was corrected. They can be a few nautical miles off.
- Averages on the dashboard can rest on very few ships. Live, 5 of 786 had a predicted delay, and one with 94 hours made the average 22. The number of
  ships or voyages is shown next to each average.
- The dashboard history starts thin: one count of waiting ships per day, and only for days on which the app ran.
- `MlLanguageClientTest` and `ScoringJobTest` allow 1 second for a local request. Each failed once in phase 10 and passed in the four runs after that.
  The short limit is the likely cause.
- At country level a vessel moves less than a pixel in 10 seconds:
  zoom in, or set `SIM_SPEEDUP=60` for a demo.
- The message about a ship that turned HIGH closes after 15 seconds. The bell keeps it, with ships that are HIGH now, until the page is closed.
- `--offline` replaces the running app, so live data is not collected until you run start again.
- reset can leave the volume `demo-data` behind. It holds only made-up and recorded data, and `--offline` empties it at every start.
- The search for secrets in check-all covers commits, not files that are not committed yet.
- The web app loads at most 2,000 vessels.
- On a phone, the drawer of a ship covers the lower part of the map.
- Digitraffic also sends rescue aircraft (MMSI 111...), which appear as vessels with speeds near 100 knots.
- A vessel without data gets a low score, because unknown counts as 0.
- A database from before phase 7 still holds the old rhythm of the slow vessel. For up to 6 hours it can stay at MEDIUM and show one false
  position jump. Run reset for a clean start.
- The anomaly model flags about 2% of ordinary movements by design. It was trained on vessels around Finland only.
- The made-up closure replaces the live value of Bab el-Mandeb while the simulator runs.
- In the demo, scores of simulated vessels say `SIMULATED`, or `SYNTHETIC` when made-up headlines count.
- GDELT refuses most requests (429), so live news can be missing for hours. The dashboard then shows `gdelt: down`.
- Without an LLM, news severity is a rough keyword rule.
- `/ask` has no rate limit. Add one before others can reach the services.
- Views with predicted delays always show the origin `SYNTHETIC` while the arrival model is trained on synthetic data.
- With `DEMO_MODE=auto`, signals are live while the default vessels are simulated. Congestion at the Indian ports is simulated.
- A database that is frozen, not just stopped, can hang a request: JDBC has no read timeout. Stopped is handled within 5
  seconds.
- Without vessel traffic, a stream slot stays taken for up to 30 seconds after the browser closes.
- `DIGITRAFFIC_USER` still says `YourTeam`. Set your team name in `.env` before using live data.
- After switching `AIS_PROVIDER`, vessels of the old provider stay in the database with their origin. Run reset for a clean start.
- Most live vessels have no voyage: only 13 ports are known, and destination text is never guessed.
- No authentication is planned. Keep services bound to localhost.
- PostgreSQL 18 images keep data in `/var/lib/postgresql/18/docker`, so mount the volume at `/var/lib/postgresql`, not at
  `/var/lib/postgresql/data`.
- PostgreSQL keeps its first password. After changing `POSTGRES_PASSWORD`, run reset.
- Ports, chokepoints and risk weights are demo seed. Without the `demo` context these tables are empty.
- Anchorages are made-up rectangles and chokepoint radii are estimates. `danish_straits` covers only the Oresund.
- Contract lint passes with 16 warnings: no licence, localhost servers, and operations with no 4XX response.

## How to verify

1. Run `start.bat` (Windows), `start.command` (Mac) or `./start.sh`. It ends with "all healthy" and opens the UI.
2. http://localhost:4200 shows the map with 12 vessels and one blue health dot. Click a vessel: its details and track appear, with a score
   after half a minute.
3. http://localhost:8080/actuator/health shows `UP`, including `db`.
4. Run start again: it finishes in seconds and recreates nothing.
5. `docker compose stop ml`: the health dot in the top bar turns into a warning, and its list shows ml as down. Within 2 minutes the vessel panel says `RULE_FALLBACK`. `docker compose start ml`:
   within 2 minutes it says `RULE` again.
6. `docker compose exec db psql -U shipradar -d shipradar -c "select count(*) from port"` returns 13.
7. `select count(*) from vessel_position` grows every 4 seconds, also without internet access.
8. For live data set `AIS_PROVIDER=digitraffic` in `.env` and run start: over 100 vessels within 2 minutes.
9. `curl -N http://localhost:8080/api/v1/stream/vessels` prints events. Swagger lists 24 paths.
10. Click a suggestion on http://localhost:4200/ask: a table and the SQL appear, and a chart for most questions.
11. http://localhost:4200/dashboard: click a port in the first chart, then a ship in the list. Its panel opens on the map.
12. stop removes the containers and keeps the data. reset asks first, then deletes the data and starts again.

13. `start.bat --offline`: a message "High risk" after about a minute, and a 1 on the bell. See [DEMO_SCRIPT.md](DEMO_SCRIPT.md).

All tests and linters: `scripts\check-all.ps1`. Expected: five times "ok", with ml 139, backend 544 and web 169 tests.
